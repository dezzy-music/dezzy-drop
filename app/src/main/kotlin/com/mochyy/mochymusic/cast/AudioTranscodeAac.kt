// AudioTranscodeAac.kt

package com.mochyy.mochymusic.cast

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import java.nio.ByteOrder

private fun castLog(msg: String) {
    try { android.util.Log.w("DezzyCast", msg) } catch (_: Throwable) { }
}

/** Mixes surround sound down to two channels without ever going past full scale, so nothing clips. */
object StereoMix {
    // output = sum of weight * input per channel, every row sums to 1 or less, so the result can never be louder than the loudest input
    private const val C = 0.707f
    private const val S = 0.5f

    /** [left] and [right] hold one weight per input channel, in the order Android decodes (FL FR FC LFE BL BR SL SR) */
    private fun weights(channels: Int): Pair<FloatArray, FloatArray> = when (channels) {
        1 -> floatArrayOf(1f) to floatArrayOf(1f)
        2 -> floatArrayOf(1f, 0f) to floatArrayOf(0f, 1f)
        3 -> normal(floatArrayOf(1f, 0f, C), floatArrayOf(0f, 1f, C))
        4 -> normal(floatArrayOf(1f, 0f, S, 0f), floatArrayOf(0f, 1f, 0f, S))
        5 -> normal(floatArrayOf(1f, 0f, C, S, 0f), floatArrayOf(0f, 1f, C, 0f, S))
        6 -> normal(floatArrayOf(1f, 0f, C, 0f, S, 0f), floatArrayOf(0f, 1f, C, 0f, 0f, S))
        else -> {
            // 7, 8 and more: the 5.1 mix of the first six, plus the side channels on their side
            val l = FloatArray(channels)
            val r = FloatArray(channels)
            l[0] = 1f; r[1] = 1f
            if (channels > 2) { l[2] = C; r[2] = C }
            if (channels > 4) l[4] = S
            if (channels > 5) r[5] = S
            if (channels > 6) l[6] = S
            if (channels > 7) r[7] = S
            normal(l, r)
        }
    }

    private fun normal(l: FloatArray, r: FloatArray): Pair<FloatArray, FloatArray> {
        val sum = maxOf(l.sum(), r.sum()).coerceAtLeast(1f)
        return FloatArray(l.size) { l[it] / sum } to FloatArray(r.size) { r[it] / sum }
    }

    /** [pcm] is interleaved 16-bit with [channels] channels; the answer is interleaved stereo with the same number of frames */
    fun mix(pcm: ShortArray, channels: Int, frames: Int): ShortArray {
        val out = ShortArray(frames * 2)
        if (channels <= 0 || frames <= 0) return out
        val usable = minOf(frames, pcm.size / channels)
        if (channels == 1) {
            for (i in 0 until usable) { out[2 * i] = pcm[i]; out[2 * i + 1] = pcm[i] }
            return out
        }
        if (channels == 2) {
            System.arraycopy(pcm, 0, out, 0, usable * 2)
            return out
        }
        val (wl, wr) = weights(channels)
        for (i in 0 until usable) {
            var l = 0f
            var r = 0f
            val base = i * channels
            for (c in 0 until channels) {
                val v = pcm[base + c].toFloat()
                l += v * wl[c]
                r += v * wr[c]
            }
            out[2 * i] = l.toInt().coerceIn(-32768, 32767).toShort()
            out[2 * i + 1] = r.toInt().coerceIn(-32768, 32767).toShort()
        }
        return out
    }

    /** 32-bit float samples (-1..1) to 16-bit, clamped */
    fun floatToShort(f: FloatArray): ShortArray = ShortArray(f.size) { (f[it] * 32767f).toInt().coerceIn(-32768, 32767).toShort() }

    /** stereo from [from] Hz to [to] Hz by straight lines between samples; only used for the rare source that is not 48 kHz */
    fun resample(stereo: ShortArray, from: Int, to: Int): ShortArray {
        if (from == to || from <= 0 || to <= 0 || stereo.size < 4) return stereo
        val inFrames = stereo.size / 2
        val outFrames = (inFrames.toLong() * to / from).toInt()
        val out = ShortArray(outFrames * 2)
        val step = from.toDouble() / to
        for (i in 0 until outFrames) {
            val pos = i * step
            val a = pos.toInt().coerceAtMost(inFrames - 1)
            val b = (a + 1).coerceAtMost(inFrames - 1)
            val t = (pos - a).toFloat()
            for (c in 0..1) {
                val x = stereo[2 * a + c] * (1f - t) + stereo[2 * b + c] * t
                out[2 * i + c] = x.toInt().coerceIn(-32768, 32767).toShort()
            }
        }
        return out
    }
}

/**
 * AC3, E-AC3 and DTS to stereo AAC-LC at 48 kHz with the phone's own codecs (MediaCodec). [start] says false when the phone has no decoder
 * for it. The pieces of one film go through the same instance in order; the encoder keeps its place between them, so no sound is lost or
 * repeated at a seam. The media3 ffmpeg decoder the app carries can't be used from here: its decoder class is reachable only from inside
 * its own package (see androidx/media3/decoder/ffmpeg/FfmpegFallbackRenderer.kt), so phones without a decoder for these get no conversion.
 */
class MediaCodecAacTranscoder : AudioToAacTranscoder {
    override val outputSampleRate: Int = OutRate

    private var decoder: MediaCodec? = null
    private var encoder: MediaCodec? = null
    private var inChannels = 6
    private var inRate = OutRate
    private var floatPcm = false
    private var fedFrames = 0L
    private var broken = false

    override fun start(codec: HlsAudioCodec, sampleRate: Int, channels: Int): Boolean {
        val mime = when (codec) {
            HlsAudioCodec.AC3 -> "audio/ac3"
            HlsAudioCodec.EAC3 -> "audio/eac3"
            HlsAudioCodec.DTS -> "audio/vnd.dts"
            else -> return false
        }
        inRate = sampleRate.takeIf { it > 0 } ?: OutRate
        inChannels = channels.coerceIn(1, 8)
        return try {
            val inFormat = MediaFormat.createAudioFormat(mime, inRate, inChannels)
            if (MediaCodecList(MediaCodecList.REGULAR_CODECS).findDecoderForFormat(inFormat) == null) return false
            val dec = MediaCodec.createDecoderByType(mime)
            decoder = dec
            dec.configure(inFormat, null, null, 0)
            dec.start()
            val outFormat = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, OutRate, 2).apply {
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                setInteger(MediaFormat.KEY_BIT_RATE, 160_000)
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 64 * 1024)
            }
            val enc = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
            encoder = enc
            enc.configure(outFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            enc.start()
            true
        } catch (e: Exception) {
            castLog("transcoder start failed: " + e.javaClass.simpleName)
            close()
            false
        }
    }

    override fun convert(accessUnit: ByteArray): List<ByteArray> {
        val dec = decoder
        val enc = encoder
        if (dec == null || enc == null || broken) return emptyList()
        val frames = ArrayList<ByteArray>()
        try {
            var offset = 0
            var waits = 0
            while (offset < accessUnit.size) {
                val i = dec.dequeueInputBuffer(TimeoutUs)
                if (i < 0) {
                    drainDecoder(dec, enc, frames)
                    if (++waits > MaxWaits) throw IllegalStateException("decoder stuck")
                    continue
                }
                waits = 0
                val buf = dec.getInputBuffer(i) ?: throw IllegalStateException("no input buffer")
                buf.clear()
                val n = minOf(buf.capacity(), accessUnit.size - offset)
                buf.put(accessUnit, offset, n)
                dec.queueInputBuffer(i, 0, n, 0L, 0)
                offset += n
                drainDecoder(dec, enc, frames)
            }
            drainDecoder(dec, enc, frames)
            drainEncoder(enc, frames)
        } catch (e: Exception) {
            castLog("transcode failed: " + e.javaClass.simpleName)
            broken = true
        }
        return frames
    }

    override fun reset() {
        val dec = decoder
        val enc = encoder
        try {
            dec?.flush()
            enc?.flush()
            fedFrames = 0L
        } catch (e: Exception) {
            castLog("transcoder reset failed: " + e.javaClass.simpleName)
            broken = true
        }
    }

    override fun close() {
        val dec = decoder
        val enc = encoder
        decoder = null
        encoder = null
        if (dec != null) {
            try { dec.stop() } catch (_: Exception) { }
            try { dec.release() } catch (_: Exception) { }
        }
        if (enc != null) {
            try { enc.stop() } catch (_: Exception) { }
            try { enc.release() } catch (_: Exception) { }
        }
    }

    private fun drainDecoder(dec: MediaCodec, enc: MediaCodec, frames: MutableList<ByteArray>) {
        val info = MediaCodec.BufferInfo()
        while (true) {
            val o = dec.dequeueOutputBuffer(info, 0L)
            when {
                o == MediaCodec.INFO_TRY_AGAIN_LATER -> return
                o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    val f = dec.outputFormat
                    if (f.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) inChannels = f.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceIn(1, 8)
                    if (f.containsKey(MediaFormat.KEY_SAMPLE_RATE)) inRate = f.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                    floatPcm = f.containsKey(MediaFormat.KEY_PCM_ENCODING) &&
                        f.getInteger(MediaFormat.KEY_PCM_ENCODING) == android.media.AudioFormat.ENCODING_PCM_FLOAT
                }
                o >= 0 -> {
                    try {
                        if (info.size > 0) {
                            val src = dec.getOutputBuffer(o)
                            if (src != null) {
                                src.position(info.offset)
                                src.limit(info.offset + info.size)
                                src.order(ByteOrder.nativeOrder())
                                feedEncoder(enc, toStereo(src, info.size), frames)
                            }
                        }
                    } finally {
                        dec.releaseOutputBuffer(o, false)
                    }
                }
            }
        }
    }

    private fun toStereo(src: java.nio.ByteBuffer, size: Int): ShortArray {
        val pcm: ShortArray
        val count: Int
        if (floatPcm) {
            val fb = FloatArray(size / 4)
            src.asFloatBuffer().get(fb)
            pcm = StereoMix.floatToShort(fb)
            count = fb.size
        } else {
            val sb = ShortArray(size / 2)
            src.asShortBuffer().get(sb)
            pcm = sb
            count = sb.size
        }
        val channels = inChannels
        val stereo = StereoMix.mix(pcm, channels, count / channels)
        return StereoMix.resample(stereo, inRate, OutRate)
    }

    private fun feedEncoder(enc: MediaCodec, stereo: ShortArray, frames: MutableList<ByteArray>) {
        var pos = 0
        var waits = 0
        while (pos < stereo.size) {
            val i = enc.dequeueInputBuffer(TimeoutUs)
            if (i < 0) {
                drainEncoder(enc, frames)
                if (++waits > MaxWaits) throw IllegalStateException("encoder stuck")
                continue
            }
            waits = 0
            val dst = enc.getInputBuffer(i) ?: throw IllegalStateException("no input buffer")
            dst.clear()
            dst.order(ByteOrder.nativeOrder())
            val n = minOf(stereo.size - pos, dst.capacity() / 2) and 1.inv()
            if (n <= 0) { enc.queueInputBuffer(i, 0, 0, 0L, 0); return }
            dst.asShortBuffer().put(stereo, pos, n)
            enc.queueInputBuffer(i, 0, n * 2, fedFrames * 1_000_000L / OutRate, 0)
            fedFrames += n / 2
            pos += n
            drainEncoder(enc, frames)
        }
    }

    private fun drainEncoder(enc: MediaCodec, frames: MutableList<ByteArray>) {
        val info = MediaCodec.BufferInfo()
        while (true) {
            val o = enc.dequeueOutputBuffer(info, 0L)
            when {
                o == MediaCodec.INFO_TRY_AGAIN_LATER -> return
                o >= 0 -> {
                    try {
                        if (info.size > 0 && (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                            val out = enc.getOutputBuffer(o)
                            if (out != null) {
                                out.position(info.offset)
                                out.limit(info.offset + info.size)
                                val bytes = ByteArray(info.size)
                                out.get(bytes)
                                frames.add(bytes)
                            }
                        }
                    } finally {
                        enc.releaseOutputBuffer(o, false)
                    }
                }
            }
        }
    }

    private companion object {
        const val OutRate = 48_000
        const val TimeoutUs = 10_000L
        const val MaxWaits = 500
    }
}
