/*
 * Dezzy Project Original (2026)
 * Dezzy (github.com/dezzy-music)
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.mochyy.mochymusic.assistant.ear

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.mochyy.mochymusic.assistant.AssistantHost
import com.mochyy.mochymusic.assistant.phrases.PhraseShelf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull

/** Answers out loud with the phone's own voice, turning the music down while it talks. Main thread. */
internal object Speaker {
    private var voice: TextToSpeech? = null

    suspend fun say(context: Context, text: String) {
        val ready = CompletableDeferred<Boolean>()
        val speech = voice ?: TextToSpeech(context.applicationContext) { ready.complete(it == TextToSpeech.SUCCESS) }.also { voice = it }
        if (!ready.isCompleted && speech !== started && withTimeoutOrNull(4000) { ready.await() } != true) {
            stop()
            return
        }
        started = speech
        speech.language = context.resources.configuration.locales[0].takeIf { it.language == PhraseShelf.spoken(context) } ?: java.util.Locale(PhraseShelf.spoken(context))
        val done = CompletableDeferred<Unit>()
        speech.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) = Unit
            override fun onDone(utteranceId: String?) { done.complete(Unit) }
            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) { done.complete(Unit) }
        })
        val service = AssistantHost.connection?.service
        service?.setDjDucked(true)
        try {
            if (speech.speak(text, TextToSpeech.QUEUE_FLUSH, null, "dezzy") == TextToSpeech.SUCCESS) withTimeoutOrNull(12_000) { done.await() }
        } finally {
            runCatching { speech.stop() }
            service?.setDjDucked(false)
        }
    }

    private var started: TextToSpeech? = null

    fun stop() {
        voice?.shutdown()
        voice = null
        started = null
    }
}
