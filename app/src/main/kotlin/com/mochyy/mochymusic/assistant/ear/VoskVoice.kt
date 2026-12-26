/*
 * Dezzy Project Original (2026)
 * Dezzy (github.com/dezzy-music)
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.mochyy.mochymusic.assistant.ear

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import java.io.IOException
import kotlin.math.log10
import kotlin.math.sqrt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.vosk.LibVosk
import org.vosk.LogLevel
import org.vosk.Model
import org.vosk.Recognizer

internal const val VoiceRate = 16000

/** The downloaded voice, opened once and shared. It takes a good piece of memory, so it's closed when nobody uses it. */
internal object VoskVoice {
    private val lock = Mutex()
    private var model: Model? = null
    private var lang: String? = null
    private var users = 0
    @Volatile private var stale = false

    suspend fun <T> use(context: Context, wanted: String, block: suspend (Model) -> T): T {
        val opened = lock.withLock {
            if (model != null && (lang != wanted || stale) && users == 0) close()
            if (model != null && lang != wanted) throw IOException("another voice is in use")
            val ready = model ?: withContext(Dispatchers.IO) {
                val folder = VoicePacks.folder(context, wanted) ?: throw IOException("no voice")
                LibVosk.setLogLevel(LogLevel.WARNINGS)
                Model(folder.path)
            }.also { model = it; lang = wanted; stale = false }
            users++
            ready
        }
        try {
            return block(opened)
        } finally {
            withContext(kotlinx.coroutines.NonCancellable) { lock.withLock { if (--users == 0) close() } }
        }
    }

    fun forget(which: String) { if (lang == which) stale = true }

    private fun close() {
        runCatching { model?.close() }
        model = null
        lang = null
    }
}

/** The microphone as a stream of small pieces, with the phone's own echo and noise cleaning. */
internal class Microphone : AutoCloseable {
    private val size = AudioRecord.getMinBufferSize(VoiceRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT).coerceAtLeast(VoiceRate / 2)
    private val record = open()
    private val cleaners = buildList {
        runCatching { if (AcousticEchoCanceler.isAvailable()) add(AcousticEchoCanceler.create(record.audioSessionId)?.apply { enabled = true }) }
        runCatching { if (NoiseSuppressor.isAvailable()) add(NoiseSuppressor.create(record.audioSessionId)?.apply { enabled = true }) }
    }
    val session: Int get() = record.audioSessionId

    @SuppressLint("MissingPermission")
    private fun open(): AudioRecord {
        for (source in intArrayOf(MediaRecorder.AudioSource.VOICE_COMMUNICATION, MediaRecorder.AudioSource.VOICE_RECOGNITION)) {
            val made = AudioRecord(source, VoiceRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, size * 2)
            if (made.state == AudioRecord.STATE_INITIALIZED) {
                runCatching { made.startRecording() }
                if (made.recordingState == AudioRecord.RECORDSTATE_RECORDING) return made
            }
            made.release()
        }
        throw IOException("the microphone is busy")
    }

    fun read(into: ShortArray): Int = record.read(into, 0, into.size)

    override fun close() {
        cleaners.forEach { runCatching { it?.release() } }
        runCatching { record.stop() }
        record.release()
    }
}

/** how loud a piece is, 0 to 1, for the waves */
internal fun loudness(samples: ShortArray, count: Int): Float {
    if (count <= 0) return 0f
    var sum = 0.0
    for (i in 0 until count) sum += samples[i].toDouble() * samples[i]
    val db = 20 * log10(sqrt(sum / count).coerceAtLeast(1.0) / 32768.0)
    return ((db + 55) / 45).toFloat().coerceIn(0f, 1f)
}

internal fun Recognizer.textOf(json: String): String = JSONObject(json).optString("text")

/** One order heard entirely inside the phone. */
internal object VoskEar {
    suspend fun hear(context: Context, lang: String, onPartial: (String) -> Unit, onLevel: (Float) -> Unit): String = VoskVoice.use(context, lang) { model ->
        withContext(Dispatchers.IO) {
            Recognizer(model, VoiceRate.toFloat()).use { ear ->
                Microphone().use { mic ->
                    val piece = ShortArray(VoiceRate / 10)
                    var spent = 0
                    var spoke = false
                    while (currentCoroutineContext().isActive) {
                        val read = mic.read(piece)
                        if (read <= 0) throw IOException("the microphone stopped")
                        spent += read
                        onLevel(loudness(piece, read))
                        if (ear.acceptWaveForm(piece, read)) {
                            val text = ear.textOf(ear.result)
                            if (text.isNotBlank()) return@withContext text
                        } else {
                            val partial = JSONObject(ear.partialResult).optString("partial")
                            if (partial.isNotBlank()) { spoke = true; onPartial(partial) }
                        }
                        if (spent > VoiceRate * (if (spoke) 15 else 7)) return@withContext ear.textOf(ear.finalResult)
                    }
                    ""
                }
            }
        }
    }
}
