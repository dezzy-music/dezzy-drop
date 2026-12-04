// VoiceEnvelope.kt: how loud the DJ's voice is every 50 ms, read from its audio file, so the girl's mouth can follow it

package com.mochyy.mochymusic.dj

import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.os.SystemClock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteOrder
import kotlin.math.sqrt

object VoiceEnvelope {
    const val WINDOW_MS = 50
    private const val BUDGET_MS = 8_000L
    private const val WAIT_US = 10_000L

    /** Volume between 0 and 1 for each 50 ms of an mp3 or wav file, or null if it can't be read in time. */
    suspend fun compute(file: File): FloatArray? = withContext(Dispatchers.IO) {
        try {
            decode(file)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }

    private suspend fun decode(file: File): FloatArray? {
        val deadline = SystemClock.elapsedRealtime() + BUDGET_MS
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(file.absolutePath)
            val track = (0 until extractor.trackCount).firstOrNull {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: return null
            extractor.selectTrack(track)
            val format = extractor.getTrackFormat(track)
            val mime = format.getString(MediaFormat.KEY_MIME) ?: return null
            val decoder = MediaCodec.createDecoderByType(mime)
            codec = decoder
            decoder.configure(format, null, null, 0)
            decoder.start()

            var sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            var encoding = AudioFormat.ENCODING_PCM_16BIT
            var windowSize = sampleRate * channels * WINDOW_MS / 1000
            var sum = 0.0
            var count = 0
            val rms = ArrayList<Float>()
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false

            while (!outputDone) {
                currentCoroutineContext().ensureActive()
                if (SystemClock.elapsedRealtime() > deadline) return null
                if (!inputDone) {
                    val i = decoder.dequeueInputBuffer(WAIT_US)
                    if (i >= 0) {
                        val buffer = decoder.getInputBuffer(i)
                        val size = if (buffer != null) extractor.readSampleData(buffer, 0) else -1
                        if (size < 0) {
                            decoder.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            decoder.queueInputBuffer(i, 0, size, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }
                val out = decoder.dequeueOutputBuffer(info, WAIT_US)
                when {
                    out == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val f = decoder.outputFormat
                        sampleRate = f.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        channels = f.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        encoding = if (f.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                            f.getInteger(MediaFormat.KEY_PCM_ENCODING)
                        } else AudioFormat.ENCODING_PCM_16BIT
                        windowSize = sampleRate * channels * WINDOW_MS / 1000
                    }
                    out >= 0 -> {
                        val buffer = decoder.getOutputBuffer(out)
                        if (buffer != null && info.size > 0) {
                            buffer.position(info.offset)
                            buffer.limit(info.offset + info.size)
                            val ordered = buffer.order(ByteOrder.LITTLE_ENDIAN)
                            when (encoding) {
                                AudioFormat.ENCODING_PCM_FLOAT -> {
                                    val floats = ordered.asFloatBuffer()
                                    while (floats.hasRemaining()) {
                                        val v = floats.get()
                                        sum += v * v
                                        if (++count >= windowSize) {
                                            rms.add(sqrt(sum / count).toFloat())
                                            sum = 0.0
                                            count = 0
                                        }
                                    }
                                }
                                AudioFormat.ENCODING_PCM_16BIT -> {
                                    val shorts = ordered.asShortBuffer()
                                    while (shorts.hasRemaining()) {
                                        val v = shorts.get() / 32768f
                                        sum += v * v
                                        if (++count >= windowSize) {
                                            rms.add(sqrt(sum / count).toFloat())
                                            sum = 0.0
                                            count = 0
                                        }
                                    }
                                }
                                else -> return null
                            }
                        }
                        decoder.releaseOutputBuffer(out, false)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
                    }
                }
            }
            if (count > windowSize / 2) rms.add(sqrt(sum / count).toFloat())
            return normalize(rms)
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
        }
    }

    /** Scales by a loud-but-not-the-loudest value so one click doesn't flatten the rest; null for silence. */
    private fun normalize(rms: List<Float>): FloatArray? {
        if (rms.isEmpty()) return null
        val ref = rms.sorted()[(rms.size * 9 / 10).coerceAtMost(rms.lastIndex)]
        if (ref < 1e-4f) return null
        return FloatArray(rms.size) { sqrt((rms[it] / ref).coerceIn(0f, 1f)) }
    }
}
