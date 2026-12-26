/*
 * Dezzy Project Original (2026)
 * Dezzy (github.com/dezzy-music)
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.mochyy.mochymusic.assistant.ear

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import com.mochyy.mochymusic.assistant.AssistantStore
import com.mochyy.mochymusic.assistant.phrases.PhraseShelf
import java.util.Locale
import kotlin.coroutines.resume
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

sealed interface EarResult {
    /** what was heard, the likeliest first */
    class Text(val guesses: List<String>) : EarResult
    data object Silence : EarResult
    /** only inside the phone was chosen and there's no voice for it */
    data object NeedsPack : EarResult
    data object NoInternet : EarResult
    data object Busy : EarResult
}

/** Picks who listens: the phone's dictation, or only what stays inside the phone when the user asked for that. */
internal object Ears {
    fun dictation(context: Context) = SpeechRecognizer.isRecognitionAvailable(context)

    private fun inside(context: Context) =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && SpeechRecognizer.isOnDeviceRecognitionAvailable(context)

    suspend fun hear(context: Context, onPartial: (String) -> Unit, onLevel: (Float) -> Unit): EarResult {
        val onlyPhone = AssistantStore.load(context).onlyPhone
        val pack = VoicePacks.current(context)
        if (!onlyPhone && dictation(context)) {
            val heard = dictate(context, insidePhone = false, onPartial, onLevel)
            if (heard != EarResult.NoInternet || pack == null) return heard
        }
        if (inside(context)) {
            val heard = dictate(context, insidePhone = true, onPartial, onLevel)
            // the phone may not have that language downloaded: then the voice pack
            if (heard is EarResult.Text || heard == EarResult.Silence) return heard
        }
        if (pack == null) return EarResult.NeedsPack
        return try {
            val text = VoskEar.hear(context, pack, onPartial, onLevel)
            if (text.isBlank()) EarResult.Silence else EarResult.Text(listOf(text))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            timber.log.Timber.tag("Assistant").w(e, "couldn't listen")
            EarResult.Busy
        }
    }

    private suspend fun dictate(context: Context, insidePhone: Boolean, onPartial: (String) -> Unit, onLevel: (Float) -> Unit): EarResult = withContext(Dispatchers.Main) {
        val recognizer = if (insidePhone && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
        else SpeechRecognizer.createSpeechRecognizer(context)
        try {
            suspendCancellableCoroutine { waiting ->
                var last = ""
                fun end(result: EarResult) { if (waiting.isActive) waiting.resume(result) }
                recognizer.setRecognitionListener(object : RecognitionListener {
                    private fun texts(bundle: Bundle?) = bundle?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty().filter { it.isNotBlank() }
                    override fun onReadyForSpeech(params: Bundle?) = Unit
                    override fun onBeginningOfSpeech() = Unit
                    override fun onRmsChanged(rmsdB: Float) = onLevel(((rmsdB + 2) / 12).coerceIn(0f, 1f))
                    override fun onBufferReceived(buffer: ByteArray?) = Unit
                    override fun onEndOfSpeech() = onLevel(0f)
                    override fun onEvent(eventType: Int, params: Bundle?) = Unit
                    override fun onPartialResults(partialResults: Bundle?) {
                        texts(partialResults).firstOrNull()?.let { last = it; onPartial(it) }
                    }
                    override fun onResults(results: Bundle?) {
                        val found = texts(results).ifEmpty { listOf(last).filter { it.isNotBlank() } }
                        end(if (found.isEmpty()) EarResult.Silence else EarResult.Text(found))
                    }
                    override fun onError(error: Int) = end(
                        when (error) {
                            SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT ->
                                if (last.isNotBlank()) EarResult.Text(listOf(last)) else EarResult.Silence
                            SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT, SpeechRecognizer.ERROR_SERVER -> EarResult.NoInternet
                            else -> EarResult.Busy
                        },
                    )
                })
                val spoken = PhraseShelf.spoken(context)
                val here = context.resources.configuration.locales[0]
                // es-MX and not just es when the phone says so, it understands accents better
                val tag = if (here.language == spoken) here.toLanguageTag() else Locale(spoken).toLanguageTag()
                recognizer.startListening(
                    Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_WEB_SEARCH)
                        .putExtra(RecognizerIntent.EXTRA_LANGUAGE, tag)
                        .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                        .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
                        .putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName),
                )
                waiting.invokeOnCancellation { runCatching { recognizer.cancel() } }
            }
        } finally {
            recognizer.destroy()
        }
    }
}
