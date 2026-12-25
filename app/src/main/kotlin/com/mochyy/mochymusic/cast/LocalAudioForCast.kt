// LocalAudioForCast.kt

package com.mochyy.mochymusic.cast

import android.content.Context
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.nio.ByteOrder

private fun castLog(msg: String) {
    try { android.util.Log.w("DezzyCast", msg) } catch (_: Throwable) { }
}

/** what to do with a file on the phone before the tv gets it */
sealed interface LocalAudioPlan {
    /** serve the file as it is with this Content-Type */
    class AsIs(val mime: String) : LocalAudioPlan

    /** the tv rejects this format but the phone can decode it: [LocalAudioForCast.convert] makes an m4a */
    class Convert(val sourceMime: String?, val durationMs: Long) : LocalAudioPlan

    class Unsupported(val reason: String) : LocalAudioPlan
}

class LocalAudioConversion(val file: File, val mime: String, val durationMs: Long)

internal enum class LocalContainer { MP3, AAC_ADTS, MP4, FLAC, WAV, OGG, WEBM, UNKNOWN }

/** the pure rules, no Android classes: the real codec (from MediaExtractor) decides, never the extension */
internal object LocalAudioRules {
    fun sniff(h: ByteArray, n: Int = h.size): LocalContainer {
        val len = minOf(n, h.size)
        fun at(i: Int) = if (i < len) h[i].toInt() and 0xFF else -1
        fun str(o: Int, s: String) = s.indices.all { at(o + it) == s[it].code }
        return when {
            str(0, "fLaC") -> LocalContainer.FLAC
            str(0, "OggS") -> LocalContainer.OGG
            str(0, "RIFF") && str(8, "WAVE") -> LocalContainer.WAV
            at(0) == 0x1A && at(1) == 0x45 && at(2) == 0xDF && at(3) == 0xA3 -> LocalContainer.WEBM
            str(4, "ftyp") -> LocalContainer.MP4
            str(0, "ID3") -> LocalContainer.MP3
            at(0) == 0xFF && at(1) >= 0 && (at(1) and 0xF6) == 0xF0 -> LocalContainer.AAC_ADTS
            at(0) == 0xFF && at(1) >= 0 && (at(1) and 0xE0) == 0xE0 -> LocalContainer.MP3
            else -> LocalContainer.UNKNOWN
        }
    }

    fun decide(container: LocalContainer, trackMime: String?, sampleRate: Int, canDecode: Boolean, durationMs: Long): LocalAudioPlan {
        val convert = if (canDecode) LocalAudioPlan.Convert(trackMime, durationMs) else LocalAudioPlan.Unsupported("this phone has no decoder for ${trackMime ?: "this file"}")
        val m = trackMime?.lowercase()
        return when (m) {
            "audio/mpeg" -> if (container == LocalContainer.MP3) LocalAudioPlan.AsIs("audio/mpeg") else convert
            "audio/mp4a-latm" -> when (container) {
                LocalContainer.MP4 -> LocalAudioPlan.AsIs("audio/mp4")
                LocalContainer.AAC_ADTS, LocalContainer.MP3 -> LocalAudioPlan.AsIs("audio/aac")
                else -> convert
            }
            "audio/flac" -> if (container == LocalContainer.FLAC && (sampleRate <= 0 || sampleRate <= 96000)) LocalAudioPlan.AsIs("audio/flac") else convert
            "audio/raw" -> if (container == LocalContainer.WAV) LocalAudioPlan.AsIs("audio/wav") else convert
            "audio/vorbis", "audio/opus" -> when (container) {
                LocalContainer.OGG -> LocalAudioPlan.AsIs("audio/ogg")
                LocalContainer.WEBM -> LocalAudioPlan.AsIs("audio/webm")
                else -> convert
            }
            else -> convert // audio/alac and everything else
        }
    }
}

/** thin Android layer: opens the file, reads the real codec, converts when the tv would refuse it; call everything from a background thread */
object LocalAudioForCast {
    private const val TimeoutUs = 10_000L
    private const val Bitrate = 256_000

    /** [source] is a content://, file:// or plain path */
    fun inspect(context: Context, source: String): LocalAudioPlan {
        var ex: MediaExtractor? = null
        return try {
            val head = readHead(context, source)
            val container = LocalAudioRules.sniff(head, head.size)
            ex = open(context, source)
            val idx = audioTrack(ex) ?: return LocalAudioPlan.Unsupported("no audio track")
            val f = ex.getTrackFormat(idx)
            val mime = f.getString(MediaFormat.KEY_MIME)
            val rate = if (f.containsKey(MediaFormat.KEY_SAMPLE_RATE)) f.getInteger(MediaFormat.KEY_SAMPLE_RATE) else 0
            val durMs = if (f.containsKey(MediaFormat.KEY_DURATION)) f.getLong(MediaFormat.KEY_DURATION) / 1000L else 0L
            val canDecode = try { MediaCodecList(MediaCodecList.REGULAR_CODECS).findDecoderForFormat(f) != null } catch (e: Exception) { false }
            LocalAudioRules.decide(container, mime, rate, canDecode, durMs)
        } catch (e: Exception) {
            castLog("inspect failed: " + e.javaClass.simpleName)
            LocalAudioPlan.Unsupported("the file cannot be read")
        } finally {
            try { ex?.release() } catch (_: Exception) { }
        }
    }

    /**
     * Decodes to PCM and encodes AAC-LC into an m4a in [cacheDir]; memory stays at a few buffers, and a cancelled or failed run deletes its file.
     * @param maxBytes upper limit for the output; the run fails when passed or when the folder has no room for it
     * @return the finished file (plain m4a, plays and seeks everywhere) or null when it failed, with the reason logged
     */
    suspend fun convert(context: Context, source: String, cacheDir: File, maxBytes: Long = 300L * 1024 * 1024, onProgress: (Float) -> Unit = {}): LocalAudioConversion? =
        withContext(Dispatchers.IO) {
            val out = File(cacheDir, "cast_" + System.nanoTime() + ".m4a")
            var ok = false
            try {
                cacheDir.mkdirs()
                val r = convertInto(context, source, out, maxBytes, onProgress)
                ok = r != null
                r
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                castLog("convert failed: " + e.javaClass.simpleName)
                null
            } finally {
                if (!ok) try { out.delete() } catch (_: Exception) { }
            }
        }

    private suspend fun convertInto(context: Context, source: String, out: File, maxBytes: Long, onProgress: (Float) -> Unit): LocalAudioConversion? {
        var ex: MediaExtractor? = null
        var dec: MediaCodec? = null
        var enc: MediaCodec? = null
        var mux: MediaMuxer? = null
        var muxStarted = false
        try {
            ex = open(context, source)
            val idx = audioTrack(ex) ?: return null
            ex.selectTrack(idx)
            val inFmt = ex.getTrackFormat(idx)
            val mime = inFmt.getString(MediaFormat.KEY_MIME) ?: return null
            val durUs = if (inFmt.containsKey(MediaFormat.KEY_DURATION)) inFmt.getLong(MediaFormat.KEY_DURATION) else 0L
            val estimate = if (durUs > 0) durUs / 1_000_000L * Bitrate / 8 else 0L
            if (estimate > maxBytes || (out.parentFile?.usableSpace ?: 0L) < estimate * 2 + 8L * 1024 * 1024) {
                castLog("convert skipped: not enough room")
                return null
            }
            dec = MediaCodec.createDecoderByType(mime)
            dec.configure(inFmt, null, null, 0)
            dec.start()
            mux = MediaMuxer(out.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)

            var track = -1
            var rate = 0
            var channels = 0
            var float = false
            var inDone = false
            var decDone = false
            var encEosSent = false
            var encDone = false
            var pcmFrames = 0L
            val di = MediaCodec.BufferInfo()
            val ei = MediaCodec.BufferInfo()
            var written = 0L

            while (!encDone) {
                currentCoroutineContext().ensureActive()
                if (!inDone) {
                    val i = dec.dequeueInputBuffer(TimeoutUs)
                    if (i >= 0) {
                        val buf = dec.getInputBuffer(i)
                        val n = if (buf == null) -1 else ex.readSampleData(buf, 0)
                        if (n < 0) {
                            dec.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inDone = true
                        } else {
                            dec.queueInputBuffer(i, 0, n, ex.sampleTime.coerceAtLeast(0L), 0)
                            ex.advance()
                        }
                    }
                }
                if (!decDone && !encEosSent) {
                    val o = dec.dequeueOutputBuffer(di, TimeoutUs)
                    when {
                        o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED || (o >= 0 && enc == null) -> {
                            val f = dec.outputFormat
                            rate = f.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                            channels = f.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                            float = isFloatPcm(f)
                            if (channels !in 1..2 || rate !in intArrayOf(8000, 11025, 12000, 16000, 22050, 24000, 32000, 44100, 48000)) {
                                castLog("convert skipped: unusable pcm ${rate}Hz ${channels}ch")
                                if (o >= 0) dec.releaseOutputBuffer(o, false)
                                return null
                            }
                            if (enc == null) {
                                val ef = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, rate, channels)
                                ef.setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                                ef.setInteger(MediaFormat.KEY_BIT_RATE, if (channels == 1) Bitrate / 2 else Bitrate)
                                ef.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 64 * 1024)
                                enc = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
                                enc.configure(ef, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                                enc.start()
                            }
                            if (o >= 0) {
                                // the first buffer came together with the format: handle it below by looping again is not possible, so feed it here
                                feedEncoder(enc, dec, o, di, channels, rate, float, pcmFrames).let { pcmFrames = it }
                                if ((di.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) decDone = true
                            }
                        }
                        o >= 0 -> {
                            val e = enc ?: return null
                            pcmFrames = feedEncoder(e, dec, o, di, channels, rate, float, pcmFrames)
                            if ((di.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) decDone = true
                        }
                    }
                }
                val e = enc
                if (e != null) {
                    if (decDone && !encEosSent) {
                        val i = e.dequeueInputBuffer(TimeoutUs)
                        if (i >= 0) {
                            e.queueInputBuffer(i, 0, 0, pcmFrames * 1_000_000L / rate, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            encEosSent = true
                        }
                    }
                    val o = e.dequeueOutputBuffer(ei, TimeoutUs)
                    if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED && !muxStarted) {
                        track = mux.addTrack(e.outputFormat)
                        mux.start()
                        muxStarted = true
                    } else if (o >= 0) {
                        val data = e.getOutputBuffer(o)
                        if (data != null && ei.size > 0 && (ei.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0 && muxStarted) {
                            data.position(ei.offset)
                            data.limit(ei.offset + ei.size)
                            mux.writeSampleData(track, data, ei)
                            written += ei.size
                            if (written > maxBytes) { castLog("convert stopped: output too big"); return null }
                            if (durUs > 0) onProgress((ei.presentationTimeUs.toFloat() / durUs).coerceIn(0f, 1f))
                        }
                        e.releaseOutputBuffer(o, false)
                        if ((ei.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) encDone = true
                    }
                }
            }
            if (!muxStarted) return null
            mux.stop()
            muxStarted = false
            onProgress(1f)
            return LocalAudioConversion(out, "audio/mp4", durUs / 1000L)
        } finally {
            try { if (muxStarted) mux?.stop() } catch (_: Exception) { }
            try { mux?.release() } catch (_: Exception) { }
            try { dec?.stop() } catch (_: Exception) { }
            try { dec?.release() } catch (_: Exception) { }
            try { enc?.stop() } catch (_: Exception) { }
            try { enc?.release() } catch (_: Exception) { }
            try { ex?.release() } catch (_: Exception) { }
        }
    }

    private fun isFloatPcm(f: MediaFormat): Boolean =
        f.containsKey(MediaFormat.KEY_PCM_ENCODING) && f.getInteger(MediaFormat.KEY_PCM_ENCODING) == android.media.AudioFormat.ENCODING_PCM_FLOAT

    /** moves one decoded PCM buffer into the encoder in 16-bit form, in as many pieces as its input buffers need; returns the frames counted so far */
    private fun feedEncoder(enc: MediaCodec, dec: MediaCodec, outIdx: Int, info: MediaCodec.BufferInfo, channels: Int, rate: Int, float: Boolean, framesSoFar: Long): Long {
        var frames = framesSoFar
        try {
            val src = dec.getOutputBuffer(outIdx) ?: return frames
            src.position(info.offset)
            src.limit(info.offset + info.size)
            src.order(ByteOrder.nativeOrder())
            val bytesPerSample = if (float) 4 else 2
            var remaining = info.size / (bytesPerSample * channels) * (bytesPerSample * channels)
            var waits = 0
            while (remaining > 0) {
                val i = enc.dequeueInputBuffer(TimeoutUs)
                if (i < 0) {
                    // the encoder is not taking input; about 10 seconds of waiting means it is stuck
                    if (++waits > 1000) throw IllegalStateException("encoder stuck")
                    continue
                }
                waits = 0
                val dst = enc.getInputBuffer(i) ?: return frames
                dst.clear()
                val outBytesPerFrame = 2 * channels
                val frameCount = minOf(remaining / (bytesPerSample * channels), dst.capacity() / outBytesPerFrame)
                if (frameCount <= 0) { enc.queueInputBuffer(i, 0, 0, 0, 0); return frames }
                dst.order(ByteOrder.nativeOrder())
                if (float) {
                    for (k in 0 until frameCount * channels) {
                        val v = (src.float * 32767f).toInt().coerceIn(-32768, 32767)
                        dst.putShort(v.toShort())
                    }
                } else {
                    val limit = src.limit()
                    src.limit(src.position() + frameCount * outBytesPerFrame)
                    dst.put(src)
                    src.limit(limit)
                }
                enc.queueInputBuffer(i, 0, frameCount * outBytesPerFrame, frames * 1_000_000L / rate, 0)
                frames += frameCount
                remaining -= frameCount * bytesPerSample * channels
            }
        } finally {
            dec.releaseOutputBuffer(outIdx, false)
        }
        return frames
    }

    private fun audioTrack(ex: MediaExtractor): Int? {
        for (i in 0 until ex.trackCount) {
            if (ex.getTrackFormat(i).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true) return i
        }
        return null
    }

    private fun open(context: Context, source: String): MediaExtractor {
        val ex = MediaExtractor()
        try {
            when {
                source.startsWith("content://", true) -> ex.setDataSource(context, Uri.parse(source), null)
                source.startsWith("file://", true) -> ex.setDataSource(Uri.parse(source).path ?: throw IllegalArgumentException("no path"))
                else -> ex.setDataSource(source)
            }
        } catch (e: Exception) {
            ex.release()
            throw e
        }
        return ex
    }

    private fun readHead(context: Context, source: String): ByteArray {
        val stream: InputStream? = when {
            source.startsWith("content://", true) -> context.contentResolver.openInputStream(Uri.parse(source))
            source.startsWith("file://", true) -> Uri.parse(source).path?.let { File(it).inputStream() }
            else -> File(source).inputStream()
        }
        stream.use { s ->
            if (s == null) return ByteArray(0)
            val b = ByteArray(16)
            var got = 0
            while (got < b.size) {
                val n = s.read(b, got, b.size - got)
                if (n < 0) break
                got += n
            }
            return b.copyOf(got)
        }
    }
}
