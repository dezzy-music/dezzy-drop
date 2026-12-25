// SoundTap.kt: keeps the last seconds of what is heard, from the microphone or from the other apps of this phone, ready to be searched
// while it is still listening. Everything stays in memory.

package com.mochyy.mochymusic.recognition

import android.annotation.SuppressLint
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.projection.MediaProjection
import android.os.Build
import android.os.Process
import android.os.SystemClock
import androidx.annotation.RequiresApi
import com.mochyy.mochymusic.lyrics.StereoResampler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.nio.ShortBuffer

/** Samples at 16 kHz, one channel; [startedAt] is when the first one was heard ([SystemClock.elapsedRealtime]). */
internal class HeardSound(val samples: ShortArray, val startedAt: Long) {
    val durationMs: Long get() = samples.size * 1000L / SoundTap.SampleRate
}

internal class SoundTap {
    private val heard = ShortArray(MaxSeconds * SampleRate)

    @Volatile
    private var count = 0

    @Volatile
    private var startedAt = 0L

    val heardMs: Long get() = count * 1000L / SampleRate

    /** The seconds from [fromMs] on, at most the last [maxMs] of them. */
    fun take(maxMs: Long, fromMs: Long = 0): HeardSound {
        val end = count
        val from = maxOf((fromMs * SampleRate / 1000).toInt(), end - (maxMs * SampleRate / 1000).toInt(), 0).coerceAtMost(end)
        return HeardSound(heard.copyOfRange(from, end), startedAt + from * 1000L / SampleRate)
    }

    /** Listens until it is cancelled or [forMs] have been heard, then lets go of the microphone. [onLevel] gets the loudness about ten times a second. */
    suspend fun listen(projection: MediaProjection?, forMs: Long, onLevel: (Float) -> Unit) = withContext(Dispatchers.IO) {
        val record = if (projection != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) otherApps(projection) else microphone()
        try {
            val resampler = StereoResampler(InputRate, SampleRate, CutoffHz)
            val block = ShortArray(InputRate / 10)
            val wanted = minOf(heard.size, (forMs * SampleRate / 1000).toInt())
            record.startRecording()
            check(record.recordingState == AudioRecord.RECORDSTATE_RECORDING) { "Microphone is unavailable" }
            count = 0
            startedAt = SystemClock.elapsedRealtime()
            while (isActive && count < wanted) {
                val read = record.read(block, 0, block.size)
                if (read < 0) error("Microphone is unavailable")
                var at = count
                resampler.push(ShortBuffer.wrap(block, 0, read), 1) { mid, _ ->
                    if (at < heard.size) heard[at++] = (mid * 32_767f).toInt().coerceIn(-32_768, 32_767).toShort()
                }
                // the start is worked out again from the newest sample, since the microphone takes a moment to wake up
                startedAt = SystemClock.elapsedRealtime() - at * 1000L / SampleRate
                count = at
                var sum = 0.0
                for (i in 0 until read) sum += block[i].toDouble() * block[i]
                if (read > 0) onLevel((kotlin.math.sqrt(sum / read) / 32_768.0).toFloat())
            }
        } finally {
            runCatching { record.stop() }
            record.release()
        }
    }

    @SuppressLint("MissingPermission")
    private fun microphone(): AudioRecord {
        // meant for voice commands, but it is the one phones must leave without noise filters, which take music for noise
        for (source in intArrayOf(MediaRecorder.AudioSource.VOICE_RECOGNITION, MediaRecorder.AudioSource.MIC)) {
            val record = runCatching {
                AudioRecord(source, InputRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, bufferBytes())
            }.getOrNull() ?: continue
            if (record.state == AudioRecord.STATE_INITIALIZED) return record
            record.release()
        }
        error("Microphone is unavailable")
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    @SuppressLint("MissingPermission")
    private fun otherApps(projection: MediaProjection): AudioRecord {
        val capture = AudioPlaybackCaptureConfiguration.Builder(projection)
            .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
            .addMatchingUsage(AudioAttributes.USAGE_GAME)
            .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
            .excludeUid(Process.myUid())
            .build()
        val format = AudioFormat.Builder()
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setSampleRate(InputRate)
            .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
            .build()
        return AudioRecord.Builder()
            .setAudioFormat(format)
            .setBufferSizeInBytes(bufferBytes())
            .setAudioPlaybackCaptureConfig(capture)
            .build()
    }

    private fun bufferBytes(): Int =
        maxOf(AudioRecord.getMinBufferSize(InputRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT), InputRate / 2)

    companion object {
        const val SampleRate = 16_000

        // the one rate every phone records at
        private const val InputRate = 44_100
        private const val CutoffHz = 7_000.0
        private const val MaxSeconds = 24
    }
}
