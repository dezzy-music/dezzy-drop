/*
 * Dezzy Project Original (2026)
 * Dezzy (github.com/dezzy-music)
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.mochyy.mochymusic.assistant.ear

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.ServiceInfo
import android.media.AudioManager
import android.media.AudioRecordingConfiguration
import android.media.ToneGenerator
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.core.content.getSystemService
import com.mochyy.mochymusic.MainActivity
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.assistant.AssistantHost
import com.mochyy.mochymusic.assistant.AssistantSession
import com.mochyy.mochymusic.assistant.AssistantStore
import com.mochyy.mochymusic.assistant.Stage
import com.mochyy.mochymusic.assistant.actions.Reply
import com.mochyy.mochymusic.assistant.phrases.PhraseShelf
import com.mochyy.mochymusic.db.MusicDatabase
import com.mochyy.mochymusic.playback.MusicService
import com.mochyy.mochymusic.playback.PlayerConnection
import com.mochyy.mochymusic.utils.AppIcons
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import timber.log.Timber

/** Waits for its name while music plays. Nothing it hears is written down or leaves the phone, and it always shows its notification. */
@AndroidEntryPoint
class HandsFreeService : Service() {
    @Inject lateinit var database: MusicDatabase

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var connection: PlayerConnection? = null
    private var bound = false
    private var note: String? = null

    /** the microphone session of ours, so another app's can be told apart */
    @Volatile private var ownSession = 0
    @Volatile private var othersRecord = false
    private val audio by lazy { getSystemService<AudioManager>()!! }
    private val recordings = object : AudioManager.AudioRecordingCallback() {
        override fun onRecordingConfigChanged(configs: MutableList<AudioRecordingConfiguration>) {
            othersRecord = configs.any { it.clientAudioSessionId != ownSession }
        }
    }

    private val link = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            val music = binder as? MusicService.MusicBinder ?: return stopSelf()
            connection = runCatching { PlayerConnection(this@HandsFreeService, music, database, scope) }.getOrNull()?.also { it.isUiVisible.value = false }
            AssistantHost.background = connection
            if (connection == null) stopSelf()
        }

        // the music's service ended, so there's nothing left to control
        override fun onServiceDisconnected(name: ComponentName?) = stopSelf()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ActionOff) {
            AssistantStore.change(this) { it.copy(handsFree = false) }
            stopSelf()
            return START_NOT_STICKY
        }
        val shown = runCatching {
            ServiceCompat.startForeground(this, NoteId, notification(), if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else 0)
        }
        if (shown.isFailure || !AssistantSession.mayListen(this)) {
            Timber.tag("Assistant").w(shown.exceptionOrNull(), "hands-free couldn't start")
            stopSelf()
            return START_NOT_STICKY
        }
        if (!bound) {
            // no "create": it only joins the music that's already playing
            bound = bindService(Intent(this, MusicService::class.java), link, 0)
            if (!bound) { stopSelf(); return START_NOT_STICKY }
            audio.registerAudioRecordingCallback(recordings, null)
            running = true
            scope.launch { watchAnswers() }
            scope.launch { watch() }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        running = false
        runCatching { audio.unregisterAudioRecordingCallback(recordings) }
        if (AssistantHost.background === connection) AssistantHost.background = null
        connection?.service?.setDjDucked(false)
        connection?.dispose()
        connection = null
        if (bound) runCatching { unbindService(link) }
        scope.cancel()
        super.onDestroy()
    }

    /** with the app closed there's no sheet, so the notification says what was done */
    private suspend fun watchAnswers() {
        AssistantSession.stage.collect { stage ->
            val text = when (stage) {
                is Stage.Listening -> getString(R.string.asst_listening)
                is Stage.Answer -> when (val reply = stage.reply) {
                    is Reply.Done -> listOfNotNull(reply.title, reply.subtitle).joinToString(" · ")
                    is Reply.Failed -> reply.title
                    is Reply.Confirm, is Reply.Choices -> getString(R.string.asst_confirm_screen)
                    else -> getString(R.string.asst_dont_know)
                }
                else -> null
            }
            if (text != note) {
                note = text
                if (NotificationManagerCompat.from(this).areNotificationsEnabled()) runCatching { getSystemService<android.app.NotificationManager>()?.notify(NoteId, notification()) }
            }
        }
    }

    private fun mayHear(): Boolean =
        connection?.isEffectivelyPlaying?.value == true && !othersRecord && audio.mode == AudioManager.MODE_NORMAL &&
            AssistantSession.stage.value.let { it is Stage.Idle || it is Stage.Answer }

    private suspend fun watch() {
        var quietSince = System.currentTimeMillis()
        var failures = 0
        while (currentCoroutineContext().isActive) {
            val state = AssistantStore.load(this)
            val lang = VoicePacks.current(this)
            if (!state.handsFree || lang == null) return stopSelf()
            if (connection?.isEffectivelyPlaying?.value == true) quietSince = System.currentTimeMillis()
            if (System.currentTimeMillis() - quietSince > QuietMs) return stopSelf()
            if (!mayHear()) { delay(600); continue }
            try {
                VoskVoice.use(this, lang) { model -> withContext(Dispatchers.IO) { wait(model, lang) } }
                failures = 0
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                Timber.tag("Assistant").w(e, "hands-free")
                if (++failures > 5) return stopSelf()
                delay(3000)
            }
        }
    }

    /** listens until something asks it to let go of the microphone, or an order was given */
    private suspend fun wait(model: Model, lang: String) {
        val state = AssistantStore.load(this)
        val names = NameSounds.of(state, lang)
        val orders = FixedOrders.of(lang)
        val grammar = JSONArray()
        names.forEach { name -> grammar.put(name); orders.forEach { grammar.put("$name $it") } }
        grammar.put("[unk]")
        val sure = when (state.sensitivity) { 0 -> 0.92; 2 -> 0.55; else -> 0.75 }
        Recognizer(model, VoiceRate.toFloat(), grammar.toString()).use { ear ->
            ear.setWords(true)
            Microphone().use { mic ->
                ownSession = mic.session
                val piece = ShortArray(VoiceRate / 10)
                val memory = ShortArray(VoiceRate * 10)
                var total = 0L
                var ducked = false
                fun duck(on: Boolean) {
                    if (ducked == on) return
                    ducked = on
                    scope.launch { connection?.service?.setDjDucked(on) }
                }
                try {
                    while (currentCoroutineContext().isActive && mayHear()) {
                        val read = mic.read(piece)
                        if (read <= 0) throw java.io.IOException("the microphone stopped")
                        for (i in 0 until read) memory[((total + i) % memory.size).toInt()] = piece[i]
                        total += read
                        if (!ear.acceptWaveForm(piece, read)) {
                            val partial = " " + JSONObject(ear.partialResult).optString("partial") + " "
                            // the music steps down as soon as its name is heard, so the rest is heard better
                            if (names.any { " $it " in partial }) duck(true)
                            continue
                        }
                        val words = JSONObject(ear.result).optJSONArray("result")
                        val end = nameEnd(words, names, sure)
                        if (end == null) { duck(false); continue }
                        val rest = (end.second until words!!.length()).map { words.getJSONObject(it).optString("word") }
                        val clean = rest.isNotEmpty() && "[unk]" !in rest
                        var said = rest.joinToString(" ")
                        var found = if (clean) PhraseShelf.understand(this@HandsFreeService, said) else emptyList()
                        if (found.isEmpty()) {
                            // not one of the fixed orders: the same sound again, now with every word it knows
                            val from = ((end.first - 0.05) * VoiceRate).toLong().coerceIn((total - memory.size).coerceAtLeast(0), total)
                            said = again(model, memory, from, total)
                            found = if (said.isBlank()) emptyList() else PhraseShelf.understand(this@HandsFreeService, said)
                        }
                        duck(false)
                        val heard = said
                        val understood = found
                        withContext(Dispatchers.Main) {
                            if (understood.isNotEmpty()) {
                                AssistantSession.run(this@HandsFreeService, heard, understood)
                            } else {
                                runCatching { ToneGenerator(AudioManager.STREAM_MUSIC, 60).run { startTone(ToneGenerator.TONE_PROP_BEEP, 120); scope.launch { delay(300); release() } } }
                                AssistantSession.listen(this@HandsFreeService)
                            }
                        }
                        // the order works with the microphone free
                        delay(400)
                        return
                    }
                } finally {
                    duck(false)
                    ownSession = 0
                }
            }
        }
    }

    /** where the name ends, in seconds, and which word comes after it; null when it wasn't said clearly enough */
    private fun nameEnd(words: JSONArray?, names: List<String>, sure: Double): Pair<Double, Int>? {
        words ?: return null
        for (at in 0 until words.length()) {
            for (name in names) {
                val parts = name.split(' ')
                if (at + parts.size > words.length()) continue
                val run = parts.indices.map { words.getJSONObject(at + it) }
                if (run.indices.all { run[it].optString("word") == parts[it] && run[it].optDouble("conf", 0.0) >= sure }) {
                    return run.last().optDouble("end") to at + parts.size
                }
            }
        }
        return null
    }

    private fun again(model: Model, memory: ShortArray, from: Long, to: Long): String {
        val count = (to - from).toInt()
        if (count < VoiceRate / 3) return ""
        val part = ShortArray(count) { memory[((from + it) % memory.size).toInt()] }
        return Recognizer(model, VoiceRate.toFloat()).use { free ->
            val said = StringBuilder()
            var at = 0
            while (at < count) {
                val piece = part.copyOfRange(at, (at + VoiceRate / 5).coerceAtMost(count))
                if (free.acceptWaveForm(piece, piece.size)) said.append(free.textOf(free.result)).append(' ')
                at += piece.size
            }
            said.append(free.textOf(free.finalResult)).toString().trim()
        }
    }

    private fun notification(): Notification {
        val manager = NotificationManagerCompat.from(this)
        manager.createNotificationChannel(
            NotificationChannelCompat.Builder(Channel, NotificationManagerCompat.IMPORTANCE_LOW).setName(getString(R.string.asst_hands_free)).setShowBadge(false).build(),
        )
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        val off = PendingIntent.getService(this, 1, Intent(this, HandsFreeService::class.java).setAction(ActionOff), flags)
        val settings = PendingIntent.getActivity(this, 2, Intent(this, MainActivity::class.java).setAction(ActionSettings).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), flags)
        val builder = NotificationCompat.Builder(this, Channel)
            .setContentTitle(getString(R.string.asst_is_listening, AssistantStore.load(this).name))
            .setContentText(note ?: getString(R.string.asst_is_listening_hint))
            .setContentIntent(settings)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .addAction(0, getString(R.string.asst_turn_off), off)
            .addAction(0, getString(R.string.settings), settings)
        return AppIcons.applySmallIcon(builder, this).build()
    }

    companion object {
        const val ActionSettings = "com.mochyy.mochymusic.assistant.SETTINGS"
        private const val ActionOff = "com.mochyy.mochymusic.assistant.OFF"
        private const val Channel = "assistant_hands_free"
        private const val NoteId = 8741
        private const val QuietMs = 10 * 60 * 1000L

        @Volatile var running = false
            private set

        /** android only lets it start with the app in sight */
        fun start(context: Context) {
            if (running || !AssistantSession.mayListen(context)) return
            runCatching { ContextCompat.startForegroundService(context, Intent(context, HandsFreeService::class.java)) }
                .onFailure { Timber.tag("Assistant").w(it, "hands-free") }
        }

        fun stop(context: Context) { context.stopService(Intent(context, HandsFreeService::class.java)) }
    }
}
