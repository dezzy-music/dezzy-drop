// TsAudioWriter.kt

package com.mochyy.mochymusic.cast

import java.io.OutputStream

enum class AudioCodec { MP3, AAC }

/** one compressed audio frame; pts and durationTicks are on the 90 kHz clock the transport stream uses */
class AudioFrame(
    val data: ByteArray,
    val samples: Int,
    val sampleRate: Int,
    val channels: Int,
    val pts: Long,
    val durationTicks: Long,
)

/** the parts of an ADTS header the cast code needs; null when the bytes are not a valid header */
class AdtsHeader(val headerLen: Int, val frameLen: Int, val profile: Int, val sfIndex: Int, val sampleRate: Int, val channelConfig: Int) {
    /** audio object type as the AudioSpecificConfig writes it (2 = AAC-LC) */
    val objectType: Int get() = profile + 1

    companion object {
        val SampleRates = intArrayOf(96000, 88200, 64000, 48000, 44100, 32000, 24000, 22050, 16000, 12000, 11025, 8000, 7350)

        /** parses the header at [pos]; returns null if invalid, and null also when fewer than 7 bytes remain */
        fun parse(b: ByteArray, pos: Int, limit: Int): AdtsHeader? {
            if (pos < 0 || limit > b.size || pos + 7 > limit) return null
            val b0 = b[pos].toInt() and 0xFF
            val b1 = b[pos + 1].toInt() and 0xFF
            if (b0 != 0xFF || (b1 and 0xF6) != 0xF0) return null
            val protectionAbsent = (b1 and 1) == 1
            val profile = (b[pos + 2].toInt() and 0xC0) shr 6
            val sf = (b[pos + 2].toInt() and 0x3C) shr 2
            if (sf >= SampleRates.size) return null
            val chan = ((b[pos + 2].toInt() and 1) shl 2) or ((b[pos + 3].toInt() and 0xC0) shr 6)
            val frameLen = ((b[pos + 3].toInt() and 3) shl 11) or ((b[pos + 4].toInt() and 0xFF) shl 3) or ((b[pos + 5].toInt() and 0xE0) shr 5)
            val headerLen = if (protectionAbsent) 7 else 9
            if (frameLen < headerLen) return null
            return AdtsHeader(headerLen, frameLen, profile, sf, SampleRates[sf], chan)
        }
    }
}

/** MPEG audio layer 1/2/3 frame header */
internal class Mp3Header(val frameLen: Int, val samples: Int, val sampleRate: Int, val channels: Int) {
    companion object {
        private val br1l1 = intArrayOf(0, 32, 64, 96, 128, 160, 192, 224, 256, 288, 320, 352, 384, 416, 448)
        private val br1l2 = intArrayOf(0, 32, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320, 384)
        private val br1l3 = intArrayOf(0, 32, 40, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320)
        private val br2l1 = intArrayOf(0, 32, 48, 56, 64, 80, 96, 112, 128, 144, 160, 176, 192, 224, 256)
        private val br2l23 = intArrayOf(0, 8, 16, 24, 32, 40, 48, 56, 64, 80, 96, 112, 128, 144, 160)
        private val rates1 = intArrayOf(44100, 48000, 32000)

        fun parse(b: ByteArray, pos: Int, limit: Int): Mp3Header? {
            if (pos < 0 || limit > b.size || pos + 4 > limit) return null
            val b0 = b[pos].toInt() and 0xFF
            val b1 = b[pos + 1].toInt() and 0xFF
            val b2 = b[pos + 2].toInt() and 0xFF
            val b3 = b[pos + 3].toInt() and 0xFF
            if (b0 != 0xFF || (b1 and 0xE0) != 0xE0) return null
            val version = (b1 shr 3) and 3 // 3 = MPEG1, 2 = MPEG2, 0 = MPEG2.5, 1 reserved
            val layer = (b1 shr 1) and 3 // 1 = layer III, 2 = II, 3 = I
            if (version == 1 || layer == 0) return null
            val brIdx = (b2 shr 4) and 0xF
            val srIdx = (b2 shr 2) and 3
            if (brIdx == 0 || brIdx == 15 || srIdx == 3) return null
            val pad = (b2 shr 1) and 1
            val mpeg1 = version == 3
            val rate = if (mpeg1) rates1[srIdx] else if (version == 2) rates1[srIdx] / 2 else rates1[srIdx] / 4
            val kbps = when {
                mpeg1 && layer == 3 -> br1l1[brIdx]
                mpeg1 && layer == 2 -> br1l2[brIdx]
                mpeg1 -> br1l3[brIdx]
                layer == 3 -> br2l1[brIdx]
                else -> br2l23[brIdx]
            }
            val samples: Int
            val len: Int
            if (layer == 3) {
                samples = 384
                len = (12 * kbps * 1000 / rate + pad) * 4
            } else {
                samples = if (layer == 2 || mpeg1) 1152 else 576
                val coef = if (layer == 1 && !mpeg1) 72 else 144
                len = coef * kbps * 1000 / rate + pad
            }
            if (len < 4) return null
            val channels = if (((b3 shr 6) and 3) == 3) 1 else 2
            return Mp3Header(len, samples, rate, channels)
        }
    }
}

/**
 * Cuts a byte stream of MP3 or ADTS AAC into whole frames without touching the audio. It skips ID3 tags, resyncs after garbage,
 * trusts a header only when the next frame also starts with a valid one, and stamps each frame with a continuous 90 kHz pts
 * counted from the number of samples (so HE-AAC, whose header holds the core rate, still gets its real frame duration).
 */
class AudioFrameSplitter(val codec: AudioCodec, startPts: Long = 0L) {
    private var buf = ByteArray(8192)
    private var len = 0
    private var id3Skip = 0L
    private var ptsTicks = startPts
    private var remainder = 0L
    private var lastRate = 0

    /** the pts the next frame will get */
    val nextPts: Long get() = ptsTicks

    /** forgets half a frame left over, used when the source reconnects and the byte stream starts again */
    fun reset() {
        len = 0
        id3Skip = 0
    }

    fun feed(src: ByteArray, off: Int, n: Int, out: MutableList<AudioFrame>) {
        if (n <= 0 || off < 0 || off + n > src.size) return
        if (len + n > MaxBuffer) {
            // no frame found in a quarter of a megabyte: it is not audio, start over
            len = 0
        }
        if (len + n > buf.size) buf = buf.copyOf(maxOf(buf.size * 2, len + n))
        System.arraycopy(src, off, buf, len, n)
        len += n
        scan(out, false)
    }

    /** emits the last frame once the stream ends, without waiting for a look-ahead header */
    fun flush(out: MutableList<AudioFrame>) {
        scan(out, true)
        len = 0
    }

    private fun scan(out: MutableList<AudioFrame>, flushing: Boolean) {
        var pos = 0
        while (true) {
            if (id3Skip > 0) {
                val s = minOf(id3Skip, (len - pos).toLong()).toInt()
                pos += s
                id3Skip -= s
                if (id3Skip > 0) break
            }
            if (len - pos < 4) break
            if (buf[pos] == 'I'.code.toByte() && buf[pos + 1] == 'D'.code.toByte() && buf[pos + 2] == '3'.code.toByte()) {
                if (len - pos < 10) break
                val sizeOk = (6..9).all { (buf[pos + it].toInt() and 0x80) == 0 }
                val ver = buf[pos + 3].toInt() and 0xFF
                if (sizeOk && ver != 0xFF) {
                    val size = ((buf[pos + 6].toInt() and 0x7F) shl 21) or ((buf[pos + 7].toInt() and 0x7F) shl 14) or
                        ((buf[pos + 8].toInt() and 0x7F) shl 7) or (buf[pos + 9].toInt() and 0x7F)
                    val footer = if ((buf[pos + 5].toInt() and 0x10) != 0) 10 else 0
                    id3Skip = (size + footer).toLong().coerceAtMost(2L * 1024 * 1024)
                    pos += 10
                    continue
                }
            }
            val h = frameLength(pos)
            if (h == Invalid) { pos++; continue }
            if (h == NeedMore) break
            if (pos + h > len) break
            if (pos + h + 7 <= len || (pos + h + 4 <= len && codec == AudioCodec.MP3)) {
                if (frameLength(pos + h) == Invalid) { pos++; continue }
            } else if (!flushing) {
                break
            }
            emit(pos, h, out)
            pos += h
        }
        if (pos > 0) {
            System.arraycopy(buf, pos, buf, 0, len - pos)
            len -= pos
        }
    }

    private fun frameLength(pos: Int): Int {
        if (codec == AudioCodec.AAC) {
            if (len - pos < 7) return if (buf[pos].toInt() == -1) NeedMore else Invalid
            return AdtsHeader.parse(buf, pos, len)?.frameLen ?: Invalid
        }
        if (len - pos < 4) return NeedMore
        return Mp3Header.parse(buf, pos, len)?.frameLen ?: Invalid
    }

    private fun emit(pos: Int, frameLen: Int, out: MutableList<AudioFrame>) {
        val samples: Int
        val rate: Int
        val channels: Int
        if (codec == AudioCodec.AAC) {
            val a = AdtsHeader.parse(buf, pos, len) ?: return
            samples = 1024; rate = a.sampleRate; channels = if (a.channelConfig == 7) 8 else a.channelConfig.coerceAtLeast(1)
        } else {
            val m = Mp3Header.parse(buf, pos, len) ?: return
            samples = m.samples; rate = m.sampleRate; channels = m.channels
        }
        if (rate != lastRate) { remainder = 0; lastRate = rate }
        val total = samples * 90000L + remainder
        val dur = total / rate
        remainder = total % rate
        out.add(AudioFrame(buf.copyOfRange(pos, pos + frameLen), samples, rate, channels, ptsTicks, dur))
        ptsTicks += dur
    }

    companion object {
        private const val Invalid = 0
        private const val NeedMore = -1
        private const val MaxBuffer = 256 * 1024

        /** looks at the first bytes of a stream (past an ID3 tag) and says whether it is ADTS AAC or MP3; null if neither */
        fun detect(head: ByteArray, n: Int = head.size): AudioCodec? {
            val limit = minOf(n, head.size)
            var start = 0
            if (limit >= 10 && head[0] == 'I'.code.toByte() && head[1] == 'D'.code.toByte() && head[2] == '3'.code.toByte()) {
                val size = ((head[6].toInt() and 0x7F) shl 21) or ((head[7].toInt() and 0x7F) shl 14) or ((head[8].toInt() and 0x7F) shl 7) or (head[9].toInt() and 0x7F)
                start = 10 + size
            }
            var i = start
            while (i + 4 <= limit) {
                if (AdtsHeader.parse(head, i, limit) != null) return AudioCodec.AAC
                if (Mp3Header.parse(head, i, limit) != null) return AudioCodec.MP3
                i++
            }
            return null
        }
    }
}

/** packs audio frames into MPEG-TS segments (PAT, PMT, PES) without re-encoding; continuity counters run across segments */
class TsAudioWriter(private val codec: AudioCodec) {
    private var ccPat = 0
    private var ccPmt = 0
    private var ccAudio = 0

    /**
     * writes one standalone segment (starts with PAT and PMT) and returns nothing; pts values come from the frames
     * @param ptsShift added to every frame pts (ticks), masked to 33 bits
     */
    fun writeSegment(out: OutputStream, frames: List<AudioFrame>, ptsShift: Long = 0L) {
        if (frames.isEmpty()) return
        val streamType = when {
            codec == AudioCodec.AAC -> 0x0F
            frames[0].sampleRate < 32000 -> 0x04 // MPEG-2 audio at half rates
            else -> 0x03
        }
        writeTable(out, PatPid, patSection(), true)
        writeTable(out, PmtPid, pmtSection(streamType), false)
        var i = 0
        while (i < frames.size) {
            // group a few frames in one PES so the packet padding stays small
            var bytes = 0
            var j = i
            while (j < frames.size && (j - i) < MaxFramesPerPes && bytes + frames[j].data.size <= MaxPesPayload) {
                bytes += frames[j].data.size
                j++
            }
            if (j == i) j = i + 1 // a frame can never be above 8 KB, but never loop forever
            val payload = ByteArray(bytes)
            var p = 0
            for (k in i until j) { System.arraycopy(frames[k].data, 0, payload, p, frames[k].data.size); p += frames[k].data.size }
            writePes(out, payload, (frames[i].pts + ptsShift) and Mask33)
            i = j
        }
    }

    private fun writePes(out: OutputStream, payload: ByteArray, pts: Long) {
        val pes = ByteArray(14 + payload.size)
        pes[0] = 0; pes[1] = 0; pes[2] = 1; pes[3] = 0xC0.toByte()
        val lenField = 8 + payload.size
        pes[4] = (if (lenField > 0xFFFF) 0 else lenField shr 8).toByte()
        pes[5] = (if (lenField > 0xFFFF) 0 else lenField and 0xFF).toByte()
        pes[6] = 0x84.toByte() // marker, data alignment
        pes[7] = 0x80.toByte() // pts only
        pes[8] = 5
        pes[9] = (0x21 or (((pts shr 30) and 7).toInt() shl 1)).toByte()
        pes[10] = ((pts shr 22) and 0xFF).toByte()
        pes[11] = ((((pts shr 15) and 0x7F).toInt() shl 1) or 1).toByte()
        pes[12] = ((pts shr 7) and 0xFF).toByte()
        pes[13] = ((((pts and 0x7F).toInt()) shl 1) or 1).toByte()
        System.arraycopy(payload, 0, pes, 14, payload.size)
        var off = 0
        var first = true
        while (off < pes.size) {
            val pkt = ByteArray(188)
            val pcr = if (first) pts else -1L
            val n = fillPacket(pkt, AudioPid, first, ccAudio, pcr, pes, off, pes.size - off)
            ccAudio = (ccAudio + 1) and 0xF
            out.write(pkt)
            off += n
            first = false
        }
    }

    /** fills [pkt] with up to 184 payload bytes (less when stuffing or a PCR is needed) and returns how many were used */
    private fun fillPacket(pkt: ByteArray, pid: Int, pusi: Boolean, cc: Int, pcr: Long, src: ByteArray, off: Int, count: Int): Int {
        pkt[0] = 0x47
        pkt[1] = (((if (pusi) 0x40 else 0) or (pid shr 8))).toByte()
        pkt[2] = (pid and 0xFF).toByte()
        val cap = if (pcr >= 0) 176 else 184
        val n = minOf(count, cap)
        val hasAf = pcr >= 0 || n < 184
        pkt[3] = (((if (hasAf) 0x30 else 0x10)) or cc).toByte()
        var p = 4
        if (hasAf) {
            val afLen = 183 - n
            pkt[p++] = afLen.toByte()
            if (afLen >= 1) {
                pkt[p++] = (if (pcr >= 0) 0x50 else 0).toByte() // random access + pcr
                var used = 1
                if (pcr >= 0) {
                    val base = (pcr - 4500).coerceAtLeast(0L) and Mask33
                    pkt[p++] = (base shr 25).toByte()
                    pkt[p++] = (base shr 17).toByte()
                    pkt[p++] = (base shr 9).toByte()
                    pkt[p++] = (base shr 1).toByte()
                    pkt[p++] = ((((base and 1).toInt()) shl 7) or 0x7E).toByte()
                    pkt[p++] = 0
                    used += 6
                }
                while (used < afLen) { pkt[p++] = 0xFF.toByte(); used++ }
            }
        }
        System.arraycopy(src, off, pkt, p, n)
        return n
    }

    private fun writeTable(out: OutputStream, pid: Int, section: ByteArray, isPat: Boolean) {
        val pkt = ByteArray(188) { 0xFF.toByte() }
        val cc = if (isPat) ccPat else ccPmt
        if (isPat) ccPat = (ccPat + 1) and 0xF else ccPmt = (ccPmt + 1) and 0xF
        pkt[0] = 0x47
        pkt[1] = (0x40 or (pid shr 8)).toByte()
        pkt[2] = (pid and 0xFF).toByte()
        pkt[3] = (0x10 or cc).toByte()
        pkt[4] = 0 // pointer field
        System.arraycopy(section, 0, pkt, 5, section.size)
        out.write(pkt)
    }

    private fun patSection(): ByteArray {
        val s = byteArrayOf(
            0x00, 0xB0.toByte(), 0x0D, 0x00, 0x01, 0xC1.toByte(), 0x00, 0x00,
            0x00, 0x01, (0xE0 or (PmtPid shr 8)).toByte(), (PmtPid and 0xFF).toByte(),
        )
        return withCrc(s)
    }

    private fun pmtSection(streamType: Int): ByteArray {
        val s = byteArrayOf(
            0x02, 0xB0.toByte(), 0x12, 0x00, 0x01, 0xC1.toByte(), 0x00, 0x00,
            (0xE0 or (AudioPid shr 8)).toByte(), (AudioPid and 0xFF).toByte(), 0xF0.toByte(), 0x00,
            streamType.toByte(), (0xE0 or (AudioPid shr 8)).toByte(), (AudioPid and 0xFF).toByte(), 0xF0.toByte(), 0x00,
        )
        return withCrc(s)
    }

    private fun withCrc(body: ByteArray): ByteArray {
        val crc = crc32Mpeg(body, 0, body.size)
        return body + byteArrayOf((crc shr 24).toByte(), (crc shr 16).toByte(), (crc shr 8).toByte(), crc.toByte())
    }

    companion object {
        const val PatPid = 0
        const val PmtPid = 0x1000
        const val AudioPid = 0x100
        const val Mask33 = (1L shl 33) - 1
        private const val MaxFramesPerPes = 6
        private const val MaxPesPayload = 60000

        /** the CRC-32/MPEG-2 that PAT and PMT sections end with */
        fun crc32Mpeg(b: ByteArray, off: Int, len: Int): Int {
            var crc = -1
            for (i in off until off + len) {
                crc = crc xor ((b[i].toInt() and 0xFF) shl 24)
                repeat(8) { crc = if (crc < 0) (crc shl 1) xor 0x04C11DB7 else crc shl 1 }
            }
            return crc
        }
    }
}
