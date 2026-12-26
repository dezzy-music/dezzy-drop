/*
 * Dezzy Project Original (2026)
 * Dezzy (github.com/dezzy-music)
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.mochyy.mochymusic.assistant

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.assistant.actions.AssistantActions
import com.mochyy.mochymusic.assistant.actions.Choice
import com.mochyy.mochymusic.assistant.actions.Reply
import com.mochyy.mochymusic.assistant.ear.EarResult
import com.mochyy.mochymusic.assistant.ear.Ears
import com.mochyy.mochymusic.assistant.ear.Speaker
import com.mochyy.mochymusic.assistant.phrases.Heard
import com.mochyy.mochymusic.assistant.phrases.Numbers
import com.mochyy.mochymusic.assistant.phrases.PhraseShelf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface Stage {
    data object Idle : Stage
    /** first time ever: who turns the voice into text */
    data object ChooseEar : Stage
    data object NeedsMicrophone : Stage
    class Listening(val heard: String) : Stage
    class Working(val heard: String) : Stage
    class Answer(val heard: String, val reply: Reply) : Stage
}

/** One conversation: it listens, understands, acts and answers. The sheet draws it and hands-free uses it too. */
object AssistantSession {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val flow = MutableStateFlow<Stage>(Stage.Idle)
    val stage: StateFlow<Stage> = flow.asStateFlow()
    private val loud = MutableStateFlow(0f)
    val level: StateFlow<Float> = loud.asStateFlow()

    private var job: Job? = null
    private var choices: List<Choice> = emptyList()
    private var undo: (suspend () -> Unit)? = null

    fun mayListen(context: Context) =
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    fun listen(context: Context) {
        val app = context.applicationContext
        val state = AssistantStore.load(app)
        PhraseShelf.refresh(app)
        if (!mayListen(app)) { flow.value = Stage.NeedsMicrophone; return }
        if (!state.earChosen) { flow.value = Stage.ChooseEar; return }
        job?.cancel()
        job = scope.launch {
            Speaker.stop()
            flow.value = Stage.Listening("")
            // the hands-free ear lets go of the microphone when it sees the line above
            delay(180)
            val service = AssistantHost.connection?.service
            service?.setDjDucked(true)
            val heard = try {
                Ears.hear(
                    app,
                    onPartial = { text -> scope.launch { if (flow.value is Stage.Listening) flow.value = Stage.Listening(text) } },
                    onLevel = { loud.value = it },
                )
            } finally {
                loud.value = 0f
                service?.setDjDucked(false)
            }
            when (heard) {
                is EarResult.Text -> understand(app, heard.guesses)
                EarResult.Silence -> flow.value = Stage.Idle
                EarResult.NoInternet -> show(app, "", Reply.Failed(app.getString(R.string.asst_no_net), app.getString(R.string.asst_voice_hint), app.getString(R.string.asst_voices)) { open("assistant/voices") })
                EarResult.NeedsPack -> show(app, "", Reply.Failed(app.getString(R.string.asst_needs_pack), app.getString(R.string.asst_voice_hint), app.getString(R.string.asst_voices)) { open("assistant/voices") })
                EarResult.Busy -> show(app, "", Reply.Failed(app.getString(R.string.asst_mic_busy), app.getString(R.string.asst_mic_busy_hint)))
            }
        }
    }

    /** an order already turned into text, from hands-free or from trying a phrase */
    fun order(context: Context, guesses: List<String>) {
        val app = context.applicationContext
        job?.cancel()
        job = scope.launch { understand(app, guesses) }
    }

    fun run(context: Context, heard: String, orders: List<Heard>) {
        val app = context.applicationContext
        job?.cancel()
        job = scope.launch { act(app, heard, orders) }
    }

    private suspend fun understand(app: Context, guesses: List<String>) {
        val first = withoutName(app, guesses.first())
        flow.value = Stage.Working(first)
        for (guess in guesses) {
            val text = withoutName(app, guess)
            val orders = PhraseShelf.understand(app, text)
            if (orders.isNotEmpty()) return act(app, text, orders)
        }
        AssistantStore.missed(app, first)
        show(app, first, Reply.NotUnderstood)
    }

    private suspend fun act(app: Context, heard: String, orders: List<Heard>) {
        flow.value = Stage.Working(heard)
        val actions = AssistantActions(app)
        var reply: Reply = Reply.Quiet
        for (order in orders) {
            reply = when (order.action) {
                "pick" -> (Numbers.parse(order["numero"].orEmpty()) ?: 0).let { choices.getOrNull(it - 1) }?.let { pick -> guarded(app) { pick.run() } } ?: Reply.NotUnderstood
                "cancel" -> { choices = emptyList(); close(); return }
                "undo" -> undo?.let { back -> guarded(app) { back(); undo = null; Reply.Done(app.getString(R.string.asst_undone), icon = R.drawable.undo) } }
                    ?: Reply.Failed(app.getString(R.string.asst_nothing_to_undo))
                else -> actions.run(order)
            }
            (reply as? Reply.Done)?.let { did ->
                undo = did.undo
                if (did.subtitle == null && order[PhraseShelf.Learned] != null) reply = Reply.Done(did.title, app.getString(R.string.asst_learned), did.cover, did.icon, did.speech, did.undo)
            }
            // something to pick, to confirm or that failed stops the rest
            if (reply is Reply.Choices || reply is Reply.Confirm || reply is Reply.Failed || reply is Reply.NotUnderstood) break
        }
        show(app, heard, reply)
    }

    private suspend fun guarded(app: Context, block: suspend () -> Reply): Reply = try {
        block()
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: Exception) {
        timber.log.Timber.tag("Assistant").w(e, "action")
        Reply.Failed(app.getString(R.string.asst_failed), app.getString(R.string.asst_failed_net))
    }

    private suspend fun show(app: Context, heard: String, reply: Reply) {
        choices = (reply as? Reply.Choices)?.items.orEmpty()
        if (reply is Reply.Quiet) { flow.value = Stage.Idle; return }
        flow.value = Stage.Answer(heard, reply)
        if (AssistantStore.load(app).talkBack) {
            when (reply) {
                is Reply.Done -> reply.speech ?: reply.title
                is Reply.Failed -> reply.title
                is Reply.Choices -> app.getString(R.string.asst_which)
                is Reply.Confirm -> app.getString(R.string.asst_confirm_screen)
                Reply.NotUnderstood -> app.getString(R.string.asst_dont_know)
                Reply.Quiet -> null
            }?.let { Speaker.say(app, it) }
        }
        // what needs an answer waits for it, the rest leaves on its own
        if (reply is Reply.Done) {
            delay(if (reply.undo != null) 6000 else 4000)
            flow.value = Stage.Idle
        }
    }

    /** a tap on something in the sheet */
    fun tap(context: Context, block: suspend () -> Reply) {
        val app = context.applicationContext
        val heard = (flow.value as? Stage.Answer)?.heard.orEmpty()
        job?.cancel()
        job = scope.launch {
            flow.value = Stage.Working(heard)
            val reply = guarded(app, block)
            if (reply is Reply.Done) undo = reply.undo
            show(app, heard, reply)
        }
    }

    fun undoNow(context: Context) = tap(context) {
        undo?.invoke()
        undo = null
        Reply.Quiet
    }

    fun close() {
        flow.value = Stage.Idle
        val running = job
        job = null
        running?.cancel()
        loud.value = 0f
    }

    private fun open(route: String) {
        close()
        AssistantHost.navigate?.invoke(route, false)
    }

    /** "Dezzy, pon rock" is "pon rock" */
    fun withoutName(context: Context, text: String): String {
        val state = AssistantStore.load(context)
        val names = (listOf(state.name) + state.nameHeard).filter { it.isNotBlank() }
        for (name in names) {
            val cut = Regex("^\\s*(?:(?:hey|ok|okay|oye|hola)\\s+)?${Regex.escape(name)}\\b[\\s,.:]*", RegexOption.IGNORE_CASE).find(text) ?: continue
            return text.substring(cut.range.last + 1).trim().ifEmpty { text.trim() }
        }
        return text.trim()
    }
}
