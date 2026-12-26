/*
 * Dezzy Project Original (2026)
 * Dezzy (github.com/dezzy-music)
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.mochyy.mochymusic.assistant

import android.content.Context
import android.util.AtomicFile
import java.io.File
import java.security.SecureRandom
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** One phrase the user taught. [fixed] are the values that never change ("ya duérmete" is always 30 minutes), and those never leave the phone. */
@Serializable
data class Taught(
    val text: String,
    val action: String,
    val lang: String,
    val fixed: Map<String, String> = emptyMap(),
    /** what the fixed value is called on screen, the name of a playlist for example */
    val label: String? = null,
)

@Serializable
data class AssistantState(
    val name: String = "Dezzy",
    /** what the voice pack hears when that name is said, learned by saying it three times */
    val nameHeard: List<String> = emptyList(),
    val handsFree: Boolean = false,
    /** false until the user chose who turns the voice into text */
    val earChosen: Boolean = false,
    val onlyPhone: Boolean = false,
    val talkBack: Boolean = false,
    /** 0 strict, 1 normal, 2 easy */
    val sensitivity: Int = 1,
    /** language it is spoken to in; null follows the app */
    val lang: String? = null,
    val share: Boolean = false,
    val taught: List<Taught> = emptyList(),
    val missed: List<String> = emptyList(),
    val code: String = "",
    /** what was last sent and when, so nothing is sent twice */
    val sentMark: String = "",
    val sentAt: Long = 0L,
    /** the switch was turned off while there was no internet: what was sent is still to be deleted */
    val eraseSent: Boolean = false,
    val booksAt: Long = 0L,
)

/** The assistant's settings and what it learned, in one small file of its own. */
object AssistantStore {
    private const val MaxMissed = 30
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))
    private val flow = MutableStateFlow(AssistantState())
    val state: StateFlow<AssistantState> = flow.asStateFlow()
    @Volatile private var file: File? = null

    @Synchronized
    fun load(context: Context): AssistantState {
        if (file == null) {
            val target = File(context.applicationContext.filesDir, "assistant/state.json")
            runCatching { AtomicFile(target).readFully().decodeToString() }.getOrNull()
                ?.let { text -> runCatching { json.decodeFromString(AssistantState.serializer(), text) }.getOrNull() }
                ?.let { flow.value = it }
            if (flow.value.code.isEmpty()) flow.update { it.copy(code = newCode()) }
            file = target
        }
        return flow.value
    }

    fun change(context: Context, block: (AssistantState) -> AssistantState) {
        load(context)
        flow.update(block)
        val target = file ?: return
        scope.launch {
            runCatching {
                target.parentFile?.mkdirs()
                val atomic = AtomicFile(target)
                val out = atomic.startWrite()
                try {
                    out.write(json.encodeToString(AssistantState.serializer(), flow.value).encodeToByteArray())
                    atomic.finishWrite(out)
                } catch (e: Exception) {
                    atomic.failWrite(out)
                }
            }
        }
    }

    fun missed(context: Context, text: String) {
        val clean = text.trim().take(80)
        if (clean.length < 3) return
        change(context) { it.copy(missed = (listOf(clean) + it.missed.filterNot { old -> old.equals(clean, true) }).take(MaxMissed)) }
    }

    fun teach(context: Context, phrase: Taught) = change(context) { state ->
        state.copy(
            taught = listOf(phrase) + state.taught.filterNot { it.text == phrase.text && it.lang == phrase.lang },
            missed = state.missed.filterNot { it.equals(phrase.text, true) },
        )
    }

    fun newCode(): String = ByteArray(16).also(SecureRandom()::nextBytes).joinToString("") { "%02x".format(it) }
}
