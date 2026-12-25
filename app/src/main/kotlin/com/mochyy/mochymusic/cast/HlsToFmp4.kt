// HlsToFmp4.kt

package com.mochyy.mochymusic.cast

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.net.URI
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

// Repackages an HLS film made of MPEG-TS segments into fragmented MP4 segments (picture and sound together) for a Chromecast,
// without re-encoding. The network is not touched here: the caller passes a fetch function, so headers and cookies stay with it.

private fun castLog(msg: String) {
    try { android.util.Log.w("DezzyCast", msg) } catch (_: Throwable) { }
}

/** gets the bytes of [url]; [range] is an inclusive byte range (first..last) or null for the whole body */
typealias HlsFetch = suspend (url: String, range: LongRange?) -> ByteArray

enum class HlsUnsupported {
    NOT_HLS, NO_VARIANT, NO_SEGMENTS, DRM, HEVC, VP9_AV1, OTHER_VIDEO, TEN_BIT, TOO_BIG, TOO_FAST, NO_VIDEO, AUDIO_CODEC, FMP4_SPLIT_AUDIO, BROKEN,
}

class HlsFmp4Exception(message: String, val reason: HlsUnsupported = HlsUnsupported.BROKEN) : Exception(message)

enum class HlsAudioCodec { NONE, AAC, MP3, AC3, EAC3, DTS, OPUS, OTHER }

sealed interface HlsOpenResult {
    class Ready(val info: HlsStreamInfo) : HlsOpenResult

    /** the source already is fMP4 with picture and sound together: only rewrite its playlist (see [HlsText.rewriteUris]) and serve it */
    class Passthrough(val mediaPlaylistUrl: String) : HlsOpenResult

    class Unsupported(val reason: HlsUnsupported, val detail: String) : HlsOpenResult
}

/** what was found in the stream, reported so the caller can warn or pick another source before the tv goes silent */
class HlsStreamInfo(
    val videoCodec: String,
    val width: Int,
    val height: Int,
    val fps: Double,
    /** the audio of the source (AC3, DTS... shows here even when it is converted) */
    val sourceAudio: HlsAudioCodec,
    /** the audio inside the produced segments: AAC, MP3 or NONE */
    val outputAudio: HlsAudioCodec,
    val audioChannels: Int,
    val audioSampleRate: Int,
    val audioConverted: Boolean,
    /** every audio codec seen in the first segment's tables, for logs and the "no audio you can hear" warning */
    val detectedAudio: List<HlsAudioCodec>,
    val hasSeparateAudio: Boolean,
    val live: Boolean,
    val durationSec: Double,
    val segmentCount: Int,
)

/** decodes AC3 / E-AC3 / DTS and encodes stereo AAC-LC; supplied by the app (MediaCodec), the repackager never talks to Android */
interface AudioToAacTranscoder : AutoCloseable {
    /** false when this phone cannot decode that codec */
    fun start(codec: HlsAudioCodec, sampleRate: Int, channels: Int): Boolean

    /** sample rate of the AAC it produces (stereo) */
    val outputSampleRate: Int

    /** one chunk of source audio in, raw 1024-sample AAC-LC frames (no ADTS header) out */
    fun convert(accessUnit: ByteArray): List<ByteArray>

    /** forget decoder state, called after a jump */
    fun reset()
}

class HlsOptions(
    val maxWidth: Int = 1920,
    val maxHeight: Int = 1080,
    val maxFps: Double = 30.5,
    val preferredLanguage: String? = null,
    val prefetchAhead: Int = 3,
    val maxSegmentBytes: Int = 48 * 1024 * 1024,
    val maxProbeTries: Int = 4,
)

// ------------------------------------------------------------------------------------------------ playlists

internal class HlsVariant(
    val uri: String, val bandwidth: Long, val width: Int, val height: Int, val frameRate: Double,
    val codecs: String, val audioGroup: String?,
)

internal class HlsRendition(
    val type: String, val group: String, val uri: String?, val language: String?, val name: String,
    val isDefault: Boolean, val autoSelect: Boolean,
)

internal class HlsMaster(val variants: List<HlsVariant>, val renditions: List<HlsRendition>)

internal class HlsKey(val method: String, val uri: String?, val iv: ByteArray?, val keyFormat: String?)

internal class HlsMapInfo(val uri: String, val range: LongRange?)

internal class HlsSegment(
    val seq: Long, val uri: String, val durationSec: Double, val range: LongRange?, val key: HlsKey?, val map: HlsMapInfo?,
    val discontinuity: Boolean, val startSec: Double,
) {
    fun shifted(by: Double) = HlsSegment(seq, uri, durationSec, range, key, map, discontinuity, startSec + by)
}

internal class HlsMedia(val segments: List<HlsSegment>, val targetDuration: Int, val endList: Boolean)

internal object HlsParser {
    private const val MaxSegments = 60_000

    fun isMaster(text: String) = text.contains("#EXT-X-STREAM-INF")

    fun resolve(base: String, ref: String): String {
        val r = ref.trim()
        return try {
            URI(base.replace(" ", "%20")).resolve(r.replace(" ", "%20")).toString()
        } catch (e: Exception) {
            if (r.startsWith("http://") || r.startsWith("https://")) r else base.substringBeforeLast('/', "") + "/" + r
        }
    }

    fun attrs(s: String): Map<String, String> {
        val m = LinkedHashMap<String, String>()
        var i = 0
        while (i < s.length) {
            val eq = s.indexOf('=', i)
            if (eq < 0) break
            val key = s.substring(i, eq).trim().uppercase(Locale.ROOT)
            var j = eq + 1
            if (j < s.length && s[j] == '"') {
                var end = s.indexOf('"', j + 1)
                if (end < 0) end = s.length
                m[key] = s.substring(j + 1, end)
                i = end + 2
            } else {
                var end = s.indexOf(',', j)
                if (end < 0) end = s.length
                m[key] = s.substring(j, end).trim()
                i = end + 1
            }
        }
        return m
    }

    fun parseMaster(text: String, base: String): HlsMaster {
        val variants = ArrayList<HlsVariant>()
        val rens = ArrayList<HlsRendition>()
        var pending: Map<String, String>? = null
        for (raw in text.lineSequence()) {
            val line = raw.trim()
            if (line.startsWith("#EXT-X-STREAM-INF:")) {
                pending = attrs(line.substringAfter(':'))
            } else if (line.startsWith("#EXT-X-MEDIA:")) {
                val a = attrs(line.substringAfter(':'))
                rens.add(
                    HlsRendition(
                        a["TYPE"].orEmpty().uppercase(Locale.ROOT), a["GROUP-ID"].orEmpty(),
                        a["URI"]?.takeIf { it.isNotBlank() }?.let { resolve(base, it) },
                        a["LANGUAGE"]?.lowercase(Locale.ROOT), a["NAME"].orEmpty(),
                        a["DEFAULT"].equals("YES", true), a["AUTOSELECT"].equals("YES", true),
                    ),
                )
            } else if (line.isNotEmpty() && !line.startsWith("#") && pending != null) {
                val a = pending
                pending = null
                val res = a["RESOLUTION"].orEmpty().lowercase(Locale.ROOT).split('x')
                variants.add(
                    HlsVariant(
                        resolve(base, line), a["BANDWIDTH"]?.toLongOrNull() ?: a["AVERAGE-BANDWIDTH"]?.toLongOrNull() ?: 0L,
                        res.getOrNull(0)?.toIntOrNull() ?: 0, res.getOrNull(1)?.toIntOrNull() ?: 0,
                        a["FRAME-RATE"]?.toDoubleOrNull() ?: 0.0, a["CODECS"].orEmpty(), a["AUDIO"],
                    ),
                )
            }
            if (variants.size > 500) break
        }
        return HlsMaster(variants, rens)
    }

    fun parseMedia(text: String, base: String): HlsMedia {
        val segs = ArrayList<HlsSegment>()
        var seq = 0L
        var target = 0
        var end = false
        var key: HlsKey? = null
        var map: HlsMapInfo? = null
        var dur: Double? = null
        var pendingRange: Pair<Long, Long?>? = null
        var disc = false
        var lastRangeUri: String? = null
        var lastRangeEnd = 0L
        var t = 0.0
        for (raw in text.lineSequence()) {
            val line = raw.trim()
            if (line.isEmpty()) continue
            if (line.startsWith("#")) {
                when {
                    line.startsWith("#EXT-X-MEDIA-SEQUENCE:") -> seq = line.substringAfter(':').trim().toLongOrNull() ?: 0L
                    line.startsWith("#EXT-X-TARGETDURATION:") -> target = line.substringAfter(':').trim().toIntOrNull() ?: 0
                    line.startsWith("#EXT-X-ENDLIST") -> end = true
                    line.startsWith("#EXT-X-DISCONTINUITY") && !line.startsWith("#EXT-X-DISCONTINUITY-SEQUENCE") -> disc = true
                    line.startsWith("#EXTINF:") -> dur = line.substringAfter(':').substringBefore(',').trim().toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0 } ?: 0.0
                    line.startsWith("#EXT-X-BYTERANGE:") -> {
                        val v = line.substringAfter(':').trim()
                        val len = v.substringBefore('@').toLongOrNull()
                        if (len != null && len > 0) pendingRange = Pair(len, v.substringAfter('@', "").toLongOrNull())
                    }
                    line.startsWith("#EXT-X-KEY:") -> {
                        val a = attrs(line.substringAfter(':'))
                        val method = a["METHOD"].orEmpty().uppercase(Locale.ROOT)
                        key = if (method == "NONE" || method.isEmpty()) null else HlsKey(method, a["URI"]?.let { resolve(base, it) }, parseIv(a["IV"]), a["KEYFORMAT"])
                    }
                    line.startsWith("#EXT-X-MAP:") -> {
                        val a = attrs(line.substringAfter(':'))
                        val u = a["URI"]
                        map = if (u == null) null else {
                            val br = a["BYTERANGE"]
                            val len = br?.substringBefore('@')?.toLongOrNull()
                            val off = br?.substringAfter('@', "0")?.toLongOrNull() ?: 0L
                            HlsMapInfo(resolve(base, u), if (len != null && len > 0) off..(off + len - 1) else null)
                        }
                    }
                }
            } else if (dur != null) {
                val uri = resolve(base, line)
                var range: LongRange? = null
                pendingRange?.let { (len, off) ->
                    val start = off ?: if (lastRangeUri == uri) lastRangeEnd else 0L
                    range = start..(start + len - 1)
                    lastRangeUri = uri
                    lastRangeEnd = start + len
                }
                segs.add(HlsSegment(seq, uri, dur, range, key, map, disc, t))
                t += dur
                seq++
                dur = null
                pendingRange = null
                disc = false
                if (segs.size >= MaxSegments) break
            }
        }
        if (target <= 0) target = Math.ceil(segs.maxOfOrNull { it.durationSec } ?: 0.0).toInt()
        return HlsMedia(segs, target, end)
    }

    private fun parseIv(s: String?): ByteArray? {
        if (s == null) return null
        val h = s.trim().removePrefix("0x").removePrefix("0X")
        if (h.isEmpty() || h.length > 32 || !h.all { it.isDigit() || it.lowercaseChar() in 'a'..'f' }) return null
        val p = h.padStart(32, '0')
        return ByteArray(16) { p.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
    }
}

object HlsText {
    private val uriAttr = Regex("""URI="([^"]*)"""")

    /**
     * Rewrites every address of a playlist (segment lines and URI="..." attributes) after resolving it against [baseUrl];
     * used for stations or films that are already in a shape the tv accepts, so only the address changes.
     */
    fun rewriteUris(text: String, baseUrl: String, map: (absoluteUrl: String) -> String): String {
        val sb = StringBuilder(text.length + 256)
        for (raw in text.lineSequence()) {
            val line = raw.trimEnd()
            when {
                line.isBlank() -> sb.append('\n')
                line.startsWith("#") -> sb.append(uriAttr.replace(line) { m -> "URI=\"" + map(HlsParser.resolve(baseUrl, m.groupValues[1])) + "\"" }).append('\n')
                else -> sb.append(map(HlsParser.resolve(baseUrl, line))).append('\n')
            }
        }
        return sb.toString()
    }
}

/** picks which variants of a master playlist this tv can take, best first */
internal object HlsVariantPicker {
    private val badVideo = listOf("hvc1", "hev1", "dvh1", "dvhe", "vp09", "vp9", "vp08", "av01")

    fun unsafeAudio(codecs: String): Boolean {
        val c = codecs.lowercase(Locale.ROOT)
        return c.contains("ac-3") || c.contains("ec-3") || c.contains("dts") || c.contains("ac-4") || c.contains("mlpa")
    }

    /** empty list with the reason that fits best when nothing is eligible */
    fun pick(master: HlsMaster, o: HlsOptions, canTranscode: Boolean): Pair<List<HlsVariant>, HlsUnsupported?> {
        if (master.variants.isEmpty()) return Pair(emptyList(), HlsUnsupported.NO_VARIANT)
        var sawHevc = false
        var sawVp = false
        var sawBig = false
        var sawFast = false
        val ok = ArrayList<HlsVariant>()
        for (v in master.variants) {
            val c = v.codecs.lowercase(Locale.ROOT)
            if (c.isNotEmpty()) {
                if (c.contains("hvc1") || c.contains("hev1") || c.contains("dvh1") || c.contains("dvhe")) { sawHevc = true; continue }
                if (badVideo.any { c.contains(it) }) { sawVp = true; continue }
                if (!c.contains("avc1") && !c.contains("avc3")) continue // audio only
            }
            if (v.width > o.maxWidth || v.height > o.maxHeight) { sawBig = true; continue }
            if (v.frameRate > o.maxFps) { sawFast = true; continue }
            ok.add(v)
        }
        if (ok.isEmpty()) {
            val why = when {
                sawHevc -> HlsUnsupported.HEVC
                sawVp -> HlsUnsupported.VP9_AV1
                sawBig -> HlsUnsupported.TOO_BIG
                sawFast -> HlsUnsupported.TOO_FAST
                else -> HlsUnsupported.NO_VARIANT
            }
            return Pair(emptyList(), why)
        }
        val sorted = ok.sortedWith(
            compareBy<HlsVariant> { if (!canTranscode && unsafeAudio(it.codecs)) 1 else 0 }
                .thenByDescending { it.height }
                .thenBy { if (unsafeAudio(it.codecs)) 1 else 0 }
                .thenByDescending { it.bandwidth },
        )
        return Pair(sorted, null)
    }

    /** audio renditions of the variant's group, the person's language and default first; only those of the first one's language */
    fun audioRenditions(master: HlsMaster, v: HlsVariant, preferredLanguage: String?): List<HlsRendition> {
        val g = v.audioGroup ?: return emptyList()
        val all = master.renditions.filter { it.type == "AUDIO" && it.group == g && it.uri != null }
        if (all.isEmpty()) return emptyList()
        val pref = preferredLanguage?.lowercase(Locale.ROOT)?.take(2)
        val sorted = all.sortedWith(
            compareBy<HlsRendition> { if (pref != null && it.language?.take(2) == pref) 0 else 1 }
                .thenBy { if (it.isDefault) 0 else 1 }
                .thenBy { if (it.autoSelect) 0 else 1 },
        )
        val lang = sorted.first().language
        return if (lang == null) sorted else sorted.filter { it.language == lang }
    }
}

// ------------------------------------------------------------------------------------------------ transport stream reading

internal enum class TsCodec { H264, HEVC, MPEG2_VIDEO, OTHER_VIDEO, AAC, AAC_LATM, MP3, AC3, EAC3, DTS, OPUS, OTHER_AUDIO, OTHER }

internal class TsStream(val pid: Int, val streamType: Int, val codec: TsCodec, val language: String?) {
    val isVideo get() = codec == TsCodec.H264 || codec == TsCodec.HEVC || codec == TsCodec.MPEG2_VIDEO || codec == TsCodec.OTHER_VIDEO
    val isAudio get() = codec == TsCodec.AAC || codec == TsCodec.AAC_LATM || codec == TsCodec.MP3 || codec == TsCodec.AC3 ||
        codec == TsCodec.EAC3 || codec == TsCodec.DTS || codec == TsCodec.OPUS || codec == TsCodec.OTHER_AUDIO
}

/** [data] is in AVCC form (4-byte lengths) for video, a raw AAC frame, an MP3 frame, or a whole PES payload for AC3/DTS; times are raw 33-bit 90 kHz */
internal class TsSample(val data: ByteArray, val pts: Long, val dts: Long, val sync: Boolean, val packetOffset: Int = 0)

internal class TsParsed(
    val streams: List<TsStream>,
    val video: TsStream?,
    val audio: TsStream?,
    val videoSamples: List<TsSample>,
    val audioSamples: List<TsSample>,
    val sps: ByteArray?,
    val pps: ByteArray?,
    val spsInfo: SpsInfo?,
    val adts: AdtsHeader?,
    val mp3Rate: Int,
    val mp3Channels: Int,
    val nextVideoDts: Long? = null,
)

internal class SpsInfo(val profile: Int, val compat: Int, val level: Int, val width: Int, val height: Int, val chroma: Int, val bitDepth: Int) {
    val codecString: String get() = String.format(Locale.US, "avc1.%02X%02X%02X", profile, compat, level)
}

internal const val Mask33 = (1L shl 33) - 1

/** difference of two 33-bit clock values with the wrap folded in, range -2^32..2^32 */
internal fun signed33(d: Long): Long {
    val x = d and Mask33
    return if (x >= (1L shl 32)) x - (1L shl 33) else x
}

private class BitReader(val d: ByteArray) {
    var pos = 0
    var overrun = false
    fun bit(): Int {
        if (pos >= d.size * 8) { overrun = true; return 0 }
        val v = (d[pos shr 3].toInt() shr (7 - (pos and 7))) and 1
        pos++
        return v
    }
    fun bits(n: Int): Int { var v = 0; repeat(n) { v = (v shl 1) or bit() }; return v }
    fun ue(): Int {
        var z = 0
        while (bit() == 0 && !overrun) { z++; if (z > 30) { overrun = true; return 0 } }
        if (overrun) return 0
        return (1 shl z) - 1 + bits(z)
    }
    fun se(): Int { val k = ue(); return if (k and 1 == 1) (k + 1) / 2 else -(k / 2) }
}

internal object TsDemuxer {
    private const val MaxPesBytes = 24 * 1024 * 1024

    private class Pes(val stream: TsStream) {
        val bytes = ByteArrayOutputStream()
        var rai = false
        var started = false
        var packetOffset = 0
    }

    private data class PayloadMark(val offset: Int, val pts: Long, val dts: Long, val sync: Boolean, val packetOffset: Int)

    fun codecOf(streamType: Int, descTags: Set<Int>, regs: Set<String>): TsCodec = when (streamType) {
        0x1B -> TsCodec.H264
        0x24 -> TsCodec.HEVC
        0x01, 0x02 -> TsCodec.MPEG2_VIDEO
        0x0F -> TsCodec.AAC
        0x11 -> TsCodec.AAC_LATM
        0x03, 0x04 -> TsCodec.MP3
        0x81 -> TsCodec.AC3
        0x87 -> TsCodec.EAC3
        0x82, 0x85, 0x86, 0x8A -> TsCodec.DTS
        0x06 -> when {
            0x6A in descTags || "AC-3" in regs -> TsCodec.AC3
            0x7A in descTags || "EAC3" in regs -> TsCodec.EAC3
            0x7B in descTags || regs.any { it.startsWith("DTS") } -> TsCodec.DTS
            "Opus" in regs -> TsCodec.OPUS
            "VP09" in regs || "AV01" in regs -> TsCodec.OTHER_VIDEO
            "HEVC" in regs -> TsCodec.HEVC
            else -> TsCodec.OTHER
        }
        else -> TsCodec.OTHER
    }

    private fun audioRank(c: TsCodec) = when (c) {
        TsCodec.AAC -> 0; TsCodec.MP3 -> 1; TsCodec.AC3 -> 2; TsCodec.EAC3 -> 3; TsCodec.DTS -> 4; else -> 5
    }

    /** reads one TS segment; tolerant of cut or damaged data, throws only when [data] is far too big */
    fun parse(data: ByteArray, preferredLanguage: String? = null, firstAligned: Boolean = false): TsParsed {
        var pmtPid = -1
        var streams: List<TsStream> = emptyList()
        var video: TsStream? = null
        var audio: TsStream? = null
        val patBuf = ByteArrayOutputStream()
        val pmtBuf = ByteArrayOutputStream()
        var patDone = false
        var pmtDone = false
        val pes = HashMap<Int, Pes>()
        val vSamples = ArrayList<TsSample>()
        val aSamples = ArrayList<TsSample>()
        val videoPayload = ByteArrayOutputStream()
        val audioPayload = ByteArrayOutputStream()
        val videoMarks = ArrayList<PayloadMark>()
        val audioMarks = ArrayList<PayloadMark>()
        var sps: ByteArray? = null
        var pps: ByteArray? = null
        var mp3Rate = 0
        var mp3Ch = 0

        fun finishPes(p: Pes) {
            val raw = p.bytes.toByteArray()
            p.bytes.reset()
            if (raw.size < 9 || raw[0].toInt() != 0 || raw[1].toInt() != 0 || raw[2].toInt() != 1) return
            val flags = raw[7].toInt() and 0xFF
            val hdr = raw[8].toInt() and 0xFF
            val start = 9 + hdr
            if (start > raw.size) return
            var end = raw.size
            val plen = ((raw[4].toInt() and 0xFF) shl 8) or (raw[5].toInt() and 0xFF)
            if (plen > 0 && 6 + plen <= raw.size && 6 + plen >= start) end = 6 + plen
            fun ts(o: Int): Long =
                ((raw[o].toLong() and 0x0E) shl 29) or ((raw[o + 1].toLong() and 0xFF) shl 22) or ((raw[o + 2].toLong() and 0xFE) shl 14) or
                    ((raw[o + 3].toLong() and 0xFF) shl 7) or ((raw[o + 4].toLong() and 0xFF) shr 1)
            var pts = -1L
            var dts = -1L
            if ((flags and 0x80) != 0 && hdr >= 5) pts = ts(9)
            if ((flags and 0x40) != 0 && hdr >= 10) dts = ts(14)
            if (pts < 0) return
            if (dts < 0) dts = pts
            val st = p.stream
            if (st.codec == TsCodec.H264 || st.codec == TsCodec.AAC) {
                // The PES timestamp refers to the first access unit that starts in this payload.
                // Bytes before it can complete a unit whose header was in the previous PES.
                val payload = if (st.codec == TsCodec.H264) videoPayload else audioPayload
                val marks = if (st.codec == TsCodec.H264) videoMarks else audioMarks
                marks.add(PayloadMark(payload.size(), pts, dts, p.rai, p.packetOffset))
                payload.write(raw, start, end - start)
            } else if (st.codec == TsCodec.MP3) {
                var i = start
                var acc = pts
                var rem = 0L
                while (i + 4 <= end) {
                    val h = Mp3Header.parse(raw, i, end)
                    if (h == null) { i++; continue }
                    if (i + h.frameLen > end) break
                    if (mp3Rate == 0) { mp3Rate = h.sampleRate; mp3Ch = h.channels }
                    aSamples.add(TsSample(raw.copyOfRange(i, i + h.frameLen), acc, acc, true, p.packetOffset))
                    val total = h.samples * 90000L + rem
                    acc += total / h.sampleRate
                    rem = total % h.sampleRate
                    i += h.frameLen
                }
            } else if (st.isAudio) {
                if (end > start) aSamples.add(TsSample(raw.copyOfRange(start, end), pts, dts, true, p.packetOffset))
            }
        }

        fun handleSection(buf: ByteArrayOutputStream, isPat: Boolean): Boolean {
            val b = buf.toByteArray()
            if (b.size < 3) return false
            val secLen = ((b[1].toInt() and 0x0F) shl 8) or (b[2].toInt() and 0xFF)
            if (b.size < 3 + secLen || secLen < 9) return false
            if (isPat) {
                var o = 8
                while (o + 4 <= 3 + secLen - 4) {
                    val prog = ((b[o].toInt() and 0xFF) shl 8) or (b[o + 1].toInt() and 0xFF)
                    val pid = ((b[o + 2].toInt() and 0x1F) shl 8) or (b[o + 3].toInt() and 0xFF)
                    if (prog != 0) { pmtPid = pid; break }
                    o += 4
                }
                return true
            }
            val progInfo = ((b[10].toInt() and 0x0F) shl 8) or (b[11].toInt() and 0xFF)
            var o = 12 + progInfo
            val end = 3 + secLen - 4
            val list = ArrayList<TsStream>()
            while (o + 5 <= end) {
                val type = b[o].toInt() and 0xFF
                val pid = ((b[o + 1].toInt() and 0x1F) shl 8) or (b[o + 2].toInt() and 0xFF)
                val esLen = ((b[o + 3].toInt() and 0x0F) shl 8) or (b[o + 4].toInt() and 0xFF)
                val tags = HashSet<Int>()
                val regs = HashSet<String>()
                var lang: String? = null
                var d = o + 5
                val dEnd = minOf(o + 5 + esLen, end)
                while (d + 2 <= dEnd) {
                    val tag = b[d].toInt() and 0xFF
                    val dl = b[d + 1].toInt() and 0xFF
                    if (d + 2 + dl > dEnd) break
                    tags.add(tag)
                    if (tag == 0x05 && dl >= 4) regs.add(String(b, d + 2, 4, Charsets.ISO_8859_1))
                    if (tag == 0x0A && dl >= 3) lang = String(b, d + 2, 3, Charsets.ISO_8859_1).lowercase(Locale.ROOT)
                    d += 2 + dl
                }
                list.add(TsStream(pid, type, codecOf(type, tags, regs), lang))
                o += 5 + esLen
            }
            streams = list
            video = list.firstOrNull { it.isVideo }
            val auds = list.filter { it.isAudio }
            val lang = preferredLanguage?.lowercase(Locale.ROOT)?.take(2) ?: auds.firstOrNull()?.language?.take(2)
            audio = auds.sortedWith(compareBy<TsStream> { if (lang != null && it.language?.take(2) != lang) 1 else 0 }.thenBy { audioRank(it.codec) }).firstOrNull()
            for (s in list) {
                val wanted = (s === video && s.codec == TsCodec.H264) || (s === audio)
                if (wanted) pes[s.pid] = Pes(s)
            }
            return true
        }

        var p = if (firstAligned) 0 else TsPacketSync.find(data, 0, data.size)
        while (p >= 0 && p + TsPacketSync.Packet <= data.size) {
            p = TsPacketSync.next(data, p, data.size)
            if (p < 0) break
            val tei = (data[p + 1].toInt() and 0x80) != 0
            val pusi = (data[p + 1].toInt() and 0x40) != 0
            val pid = ((data[p + 1].toInt() and 0x1F) shl 8) or (data[p + 2].toInt() and 0xFF)
            val afc = (data[p + 3].toInt() shr 4) and 3
            var off = p + 4
            var rai = false
            if ((afc and 2) != 0) {
                val afLen = data[off].toInt() and 0xFF
                if (afLen > 0 && off + 1 < p + 188) rai = (data[off + 1].toInt() and 0x40) != 0
                off += 1 + afLen
            }
            val pend = p + 188
            if ((afc and 1) != 0 && off < pend && !tei) {
                if (pid == 0 && !patDone) {
                    if (pusi) { patBuf.reset(); val ptr = data[off].toInt() and 0xFF; off += 1 + ptr }
                    if (off < pend && patBuf.size() < 4096) patBuf.write(data, off, pend - off)
                    if (handleSection(patBuf, true)) patDone = true
                } else if (pid == pmtPid && !pmtDone) {
                    if (pusi) { pmtBuf.reset(); val ptr = data[off].toInt() and 0xFF; off += 1 + ptr }
                    if (off < pend && pmtBuf.size() < 8192) pmtBuf.write(data, off, pend - off)
                    if (handleSection(pmtBuf, false)) pmtDone = true
                } else {
                    val q = pes[pid]
                    if (q != null) {
                        if (pusi) {
                            if (q.started) finishPes(q)
                            q.started = true
                            q.rai = rai
                            q.packetOffset = p
                        }
                        if (q.started && q.bytes.size() < MaxPesBytes && off < pend) q.bytes.write(data, off, pend - off)
                    }
                }
            }
            p += 188
        }
        for (q in pes.values) if (q.started) finishPes(q)
        readVideo(videoPayload.toByteArray(), videoMarks, vSamples, { sps = it }, { pps = it })
        val adts = readAac(audioPayload.toByteArray(), audioMarks, aSamples)
        val spsB = sps
        return TsParsed(streams, video, audio, vSamples, aSamples, spsB, pps, spsB?.let { parseSps(it) }, adts, mp3Rate, mp3Ch)
    }

    private fun readVideo(
        payload: ByteArray, marks: List<PayloadMark>, samples: MutableList<TsSample>,
        onSps: (ByteArray) -> Unit, onPps: (ByteArray) -> Unit,
    ) {
        val starts = marks.mapIndexedNotNull { index, mark ->
            val end = marks.getOrNull(index + 1)?.offset ?: payload.size
            // The start-code prefix itself can cross the PES boundary.
            val at = firstStartCode(payload, (mark.offset - 2).coerceAtLeast(0), end)
            if (at < 0 || at + 2 < mark.offset) null else at to mark
        }.distinctBy { it.first }
        for ((index, entry) in starts.withIndex()) {
            val (at, mark) = entry
            val end = starts.getOrNull(index + 1)?.first ?: payload.size
            val out = ByteArrayOutputStream(end - at + 16)
            var idr = false
            var nal = at + 3
            while (nal < end) {
                val next = firstStartCode(payload, nal, end)
                emitNal(payload, nal, if (next < 0) end else next, out, { idr = true }, onSps, onPps)
                if (next < 0) break
                nal = next + 3
            }
            if (out.size() > 0) samples.add(TsSample(out.toByteArray(), mark.pts, mark.dts, idr || mark.sync, mark.packetOffset))
        }
    }

    private fun firstStartCode(bytes: ByteArray, start: Int, end: Int): Int {
        for (at in start until end - 2) {
            if (bytes[at].toInt() == 0 && bytes[at + 1].toInt() == 0 && bytes[at + 2].toInt() == 1) return at
        }
        return -1
    }

    private fun readAac(payload: ByteArray, marks: List<PayloadMark>, samples: MutableList<TsSample>): AdtsHeader? {
        var config: AdtsHeader? = null
        var mark = -1
        var at = 0
        var pts = 0L
        var remainder = 0L
        while (at + 7 <= payload.size) {
            val h = AdtsHeader.parse(payload, at, payload.size)
            if (h == null) { at++; continue }
            if (at + h.frameLen > payload.size) break
            var nextMark = mark
            while (nextMark + 1 < marks.size && marks[nextMark + 1].offset <= at) nextMark++
            if (nextMark != mark) {
                mark = nextMark
                pts = marks[mark].pts
                remainder = 0
            }
            if (config == null) config = h
            samples.add(TsSample(payload.copyOfRange(at + h.headerLen, at + h.frameLen), pts, pts, true, marks[mark].packetOffset))
            val ticks = 1024L * 90000L + remainder
            pts += ticks / h.sampleRate
            remainder = ticks % h.sampleRate
            at += h.frameLen
        }
        return config
    }

    private fun emitNal(raw: ByteArray, from: Int, toExclusive: Int, out: ByteArrayOutputStream, onIdr: () -> Unit, onSps: (ByteArray) -> Unit, onPps: (ByteArray) -> Unit) {
        var end = toExclusive
        while (end > from && raw[end - 1].toInt() == 0) end--
        val len = end - from
        if (len <= 0) return
        when (raw[from].toInt() and 0x1F) {
            9, 12, 10, 11 -> return // access unit delimiter, filler, end of sequence, end of stream
            5 -> onIdr()
            7 -> onSps(raw.copyOfRange(from, end))
            8 -> onPps(raw.copyOfRange(from, end))
        }
        out.write(len shr 24); out.write(len shr 16); out.write(len shr 8); out.write(len)
        out.write(raw, from, len)
    }

    /** width, height, profile and bit depth from an SPS NAL (with its header byte); null when unreadable */
    fun parseSps(nal: ByteArray): SpsInfo? {
        if (nal.size < 5) return null
        // remove emulation prevention bytes
        val rbsp = ByteArrayOutputStream(nal.size)
        var zeros = 0
        for (i in 1 until nal.size) {
            val b = nal[i].toInt() and 0xFF
            if (zeros >= 2 && b == 3) { zeros = 0; continue }
            rbsp.write(b)
            zeros = if (b == 0) zeros + 1 else 0
        }
        val r = BitReader(rbsp.toByteArray())
        val profile = r.bits(8)
        val compat = r.bits(8)
        val level = r.bits(8)
        r.ue()
        var chroma = 1
        var bitDepth = 8
        if (profile in intArrayOf(100, 110, 122, 244, 44, 83, 86, 118, 128, 138, 139, 134, 135)) {
            chroma = r.ue()
            if (chroma == 3) r.bit()
            bitDepth = 8 + r.ue()
            r.ue()
            r.bit()
            if (r.bit() == 1) {
                val n = if (chroma != 3) 8 else 12
                for (i in 0 until n) if (r.bit() == 1) {
                    val size = if (i < 6) 16 else 64
                    var last = 8
                    var next = 8
                    for (j in 0 until size) {
                        if (next != 0) { next = (last + r.se() + 256) % 256 }
                        last = if (next == 0) last else next
                        if (r.overrun) break
                    }
                }
            }
        }
        r.ue()
        val poc = r.ue()
        if (poc == 0) r.ue() else if (poc == 1) {
            r.bit(); r.se(); r.se()
            val n = r.ue()
            if (n > 255) return null
            repeat(n) { r.se() }
        }
        r.ue()
        r.bit()
        val wMbs = r.ue() + 1
        val hMap = r.ue() + 1
        val frameMbsOnly = r.bit()
        if (frameMbsOnly == 0) r.bit()
        r.bit()
        var cl = 0; var cr = 0; var ct = 0; var cb = 0
        if (r.bit() == 1) { cl = r.ue(); cr = r.ue(); ct = r.ue(); cb = r.ue() }
        if (r.overrun || wMbs <= 0 || hMap <= 0 || wMbs > 1000 || hMap > 1000) return null
        val cux = if (chroma == 1 || chroma == 2) 2 else 1
        val cuy = (if (chroma == 1) 2 else 1) * (2 - frameMbsOnly)
        val w = wMbs * 16 - cux * (cl + cr)
        val h = (2 - frameMbsOnly) * hMap * 16 - cuy * (ct + cb)
        if (w <= 0 || h <= 0) return null
        return SpsInfo(profile, compat, level, w, h, chroma, bitDepth)
    }
}

// ------------------------------------------------------------------------------------------------ fragmented MP4 writing

internal class VideoConfig(val sps: ByteArray, val pps: ByteArray, val info: SpsInfo)

/** aac or mp3 audio inside the mp4; [asc] is the 2 byte AudioSpecificConfig for AAC and null for MP3 */
internal class AudioConfig(val mp3: Boolean, val sampleRate: Int, val channels: Int, val asc: ByteArray?)

internal class FSample(val data: ByteArray, val duration: Long, val flags: Int, val cts: Int)

internal class FTrack(val trackId: Int, val baseTime: Long, val samples: List<FSample>)

internal object Fmp4 {
    const val VideoTrack = 1
    const val AudioTrack = 2
    const val VideoTimescale = 90000
    const val SyncFlags = 0x02000000
    const val NonSyncFlags = 0x01010000

    private fun box(type: String, body: (DataOutputStream) -> Unit): ByteArray {
        val bo = ByteArrayOutputStream()
        val o = DataOutputStream(bo)
        body(o)
        o.flush()
        val payload = bo.toByteArray()
        val res = ByteArrayOutputStream(payload.size + 8)
        val ro = DataOutputStream(res)
        ro.writeInt(payload.size + 8)
        ro.write(type.toByteArray(Charsets.ISO_8859_1))
        ro.write(payload)
        return res.toByteArray()
    }

    private fun full(type: String, version: Int, flags: Int, body: (DataOutputStream) -> Unit) =
        box(type) { it.writeInt((version shl 24) or flags); body(it) }

    private fun concat(vararg parts: ByteArray): ByteArray {
        val bo = ByteArrayOutputStream(parts.sumOf { it.size })
        for (p in parts) bo.write(p)
        return bo.toByteArray()
    }

    private val matrix = intArrayOf(0x00010000, 0, 0, 0, 0x00010000, 0, 0, 0, 0x40000000)

    fun initSegment(video: VideoConfig?, audio: AudioConfig?): ByteArray {
        val ftyp = box("ftyp") {
            it.write("iso5".toByteArray()); it.writeInt(512)
            for (b in listOf("iso5", "iso6", "mp41", "avc1")) it.write(b.toByteArray())
        }
        val traks = ArrayList<ByteArray>()
        if (video != null) traks.add(videoTrak(video))
        if (audio != null) traks.add(audioTrak(audio))
        val nextId = (if (audio != null) AudioTrack else VideoTrack) + 1
        val mvhd = full("mvhd", 0, 0) {
            it.writeInt(0); it.writeInt(0); it.writeInt(1000); it.writeInt(0)
            it.writeInt(0x00010000); it.writeShort(0x0100); it.writeShort(0); it.writeInt(0); it.writeInt(0)
            for (m in matrix) it.writeInt(m)
            repeat(6) { _ -> it.writeInt(0) }
            it.writeInt(nextId)
        }
        val trexes = ArrayList<ByteArray>()
        if (video != null) trexes.add(trex(VideoTrack))
        if (audio != null) trexes.add(trex(AudioTrack))
        val mvex = box("mvex") { o -> for (t in trexes) o.write(t) }
        val moov = box("moov") { o -> o.write(mvhd); for (t in traks) o.write(t); o.write(mvex) }
        return concat(ftyp, moov)
    }

    private fun trex(id: Int) = full("trex", 0, 0) { it.writeInt(id); it.writeInt(1); it.writeInt(0); it.writeInt(0); it.writeInt(0) }

    private fun tkhd(id: Int, audio: Boolean, w: Int, h: Int) = full("tkhd", 0, 7) {
        it.writeInt(0); it.writeInt(0); it.writeInt(id); it.writeInt(0); it.writeInt(0)
        it.writeInt(0); it.writeInt(0); it.writeShort(0); it.writeShort(0)
        it.writeShort(if (audio) 0x0100 else 0); it.writeShort(0)
        for (m in matrix) it.writeInt(m)
        it.writeInt(w shl 16); it.writeInt(h shl 16)
    }

    private fun mdhd(timescale: Int) = full("mdhd", 0, 0) {
        it.writeInt(0); it.writeInt(0); it.writeInt(timescale); it.writeInt(0); it.writeShort(0x55C4); it.writeShort(0)
    }

    private fun hdlr(type: String, name: String) = full("hdlr", 0, 0) {
        it.writeInt(0); it.write(type.toByteArray()); it.writeInt(0); it.writeInt(0); it.writeInt(0)
        it.write(name.toByteArray()); it.writeByte(0)
    }

    private fun dinf() = box("dinf") { o -> o.write(full("dref", 0, 0) { d -> d.writeInt(1); d.write(full("url ", 0, 1) { }) }) }

    private fun emptyStbl(stsd: ByteArray) = box("stbl") { o ->
        o.write(stsd)
        o.write(full("stts", 0, 0) { it.writeInt(0) })
        o.write(full("stsc", 0, 0) { it.writeInt(0) })
        o.write(full("stsz", 0, 0) { it.writeInt(0); it.writeInt(0) })
        o.write(full("stco", 0, 0) { it.writeInt(0) })
    }

    private fun videoTrak(v: VideoConfig): ByteArray {
        val i = v.info
        val avcC = box("avcC") {
            it.writeByte(1); it.writeByte(i.profile); it.writeByte(i.compat); it.writeByte(i.level)
            it.writeByte(0xFF); it.writeByte(0xE1); it.writeShort(v.sps.size); it.write(v.sps)
            it.writeByte(1); it.writeShort(v.pps.size); it.write(v.pps)
            if (i.profile in intArrayOf(100, 110, 122, 144)) {
                it.writeByte(0xFC or i.chroma); it.writeByte(0xF8 or (i.bitDepth - 8)); it.writeByte(0xF8 or (i.bitDepth - 8)); it.writeByte(0)
            }
        }
        val avc1 = box("avc1") {
            it.write(ByteArray(6)); it.writeShort(1); it.writeShort(0); it.writeShort(0); repeat(3) { _ -> it.writeInt(0) }
            it.writeShort(i.width); it.writeShort(i.height); it.writeInt(0x00480000); it.writeInt(0x00480000); it.writeInt(0)
            it.writeShort(1); it.write(ByteArray(32)); it.writeShort(0x0018); it.writeShort(0xFFFF)
            it.write(avcC)
        }
        val stsd = full("stsd", 0, 0) { it.writeInt(1); it.write(avc1) }
        return box("trak") { t ->
            t.write(tkhd(VideoTrack, false, i.width, i.height))
            t.write(box("mdia") { m ->
                m.write(mdhd(VideoTimescale)); m.write(hdlr("vide", "VideoHandler"))
                m.write(box("minf") { n ->
                    n.write(full("vmhd", 0, 1) { it.writeShort(0); it.writeShort(0); it.writeShort(0); it.writeShort(0) })
                    n.write(dinf()); n.write(emptyStbl(stsd))
                })
            })
        }
    }

    private fun audioTrak(a: AudioConfig): ByteArray {
        val esds = full("esds", 0, 0) {
            val dsi = a.asc
            val dsiPart = if (dsi != null) 2 + dsi.size else 0
            val dcdLen = 13 + dsiPart
            val esLen = 3 + 2 + dcdLen + 3
            it.writeByte(3); it.writeByte(esLen); it.writeShort(0); it.writeByte(0)
            it.writeByte(4); it.writeByte(dcdLen)
            it.writeByte(if (a.mp3) 0x6B else 0x40); it.writeByte(0x15); it.writeByte(0); it.writeShort(0)
            it.writeInt(0); it.writeInt(0)
            if (dsi != null) { it.writeByte(5); it.writeByte(dsi.size); it.write(dsi) }
            it.writeByte(6); it.writeByte(1); it.writeByte(2)
        }
        val mp4a = box("mp4a") {
            it.write(ByteArray(6)); it.writeShort(1); it.writeInt(0); it.writeInt(0)
            it.writeShort(a.channels.coerceIn(1, 8)); it.writeShort(16); it.writeShort(0); it.writeShort(0)
            it.writeInt(a.sampleRate shl 16)
            it.write(esds)
        }
        val stsd = full("stsd", 0, 0) { it.writeInt(1); it.write(mp4a) }
        return box("trak") { t ->
            t.write(tkhd(AudioTrack, true, 0, 0))
            t.write(box("mdia") { m ->
                m.write(mdhd(a.sampleRate)); m.write(hdlr("soun", "SoundHandler"))
                m.write(box("minf") { n ->
                    n.write(full("smhd", 0, 0) { it.writeShort(0); it.writeShort(0) })
                    n.write(dinf()); n.write(emptyStbl(stsd))
                })
            })
        }
    }

    /** one moof + mdat holding every track's samples; [seqNo] starts at 1 */
    fun fragment(seqNo: Int, tracks: List<FTrack>): ByteArray {
        val live = tracks.filter { it.samples.isNotEmpty() }
        fun trafs(firstOffset: Int): List<ByteArray> {
            var off = firstOffset
            return live.map { t ->
                val traf = box("traf") { o ->
                    o.write(full("tfhd", 0, 0x020000) { it.writeInt(t.trackId) })
                    o.write(full("tfdt", 1, 0) { it.writeLong(t.baseTime.coerceAtLeast(0L)) })
                    o.write(full("trun", 1, 0x000F01) {
                        it.writeInt(t.samples.size); it.writeInt(off)
                        for (s in t.samples) { it.writeInt(s.duration.toInt()); it.writeInt(s.data.size); it.writeInt(s.flags); it.writeInt(s.cts) }
                    })
                }
                off += t.samples.sumOf { it.data.size }
                traf
            }
        }
        val probe = trafs(0)
        val moofSize = 8 + 16 + probe.sumOf { it.size }
        val mdatPayload = live.sumOf { t -> t.samples.sumOf { it.data.size } }
        val moof = box("moof") { o ->
            o.write(full("mfhd", 0, 0) { it.writeInt(seqNo) })
            for (t in trafs(moofSize + 8)) o.write(t)
        }
        val out = ByteArrayOutputStream(moof.size + 8 + mdatPayload)
        val d = DataOutputStream(out)
        d.write(moof)
        d.writeInt(mdatPayload + 8)
        d.write("mdat".toByteArray())
        for (t in live) for (s in t.samples) d.write(s.data)
        d.flush()
        return out.toByteArray()
    }
}

// ------------------------------------------------------------------------------------------------ the session

/**
 * One film: [open] reads the playlists and probes the first segment, then [playlist], [initSegment] and [segment] feed the tv.
 * [scope] runs the look-ahead work; the caller cancels it (or calls [close]) when the cast ends.
 */
class HlsToFmp4(
    private val sourceUrl: String,
    private val fetch: HlsFetch,
    private val scope: CoroutineScope,
    private val options: HlsOptions = HlsOptions(),
    private val transcoderFactory: (() -> AudioToAacTranscoder)? = null,
) {
    internal var localFilm: LocalTsFilm? = null
    private var videoUrl = sourceUrl
    private var audioUrl: String? = null
    private var media: HlsMedia = HlsMedia(emptyList(), 0, true)
    private var audioMedia: HlsMedia? = null
    private var videoConfig: VideoConfig? = null
    private var audioConfig: AudioConfig? = null
    private var convertAudio: HlsAudioCodec? = null
    private var transcoder: AudioToAacTranscoder? = null
    private var lastTranscoded = -2L
    private var initBytes: ByteArray? = null
    private var lastRefreshMs = 0L
    private val knownStart = HashMap<Long, Double>()
    private val stateLock = Mutex()
    private val buildLock = Mutex()
    private val transcodeLock = Mutex()
    private val keys = ConcurrentHashMap<String, ByteArray>()
    private val periodRefs = ConcurrentHashMap<Long, Long>()
    private val prepared = LinkedHashMap<Long, Deferred<ByteArray>>()
    private val preparedLock = Any()

    /** the init segment for EXT-X-MAP, available after [open] returned Ready */
    val initSegment: ByteArray? get() = initBytes

    // ---------------------------------------------------------------- open

    suspend fun open(): HlsOpenResult {
        return try {
            openInner()
        } catch (e: CancellationException) {
            throw e
        } catch (e: HlsFmp4Exception) {
            HlsOpenResult.Unsupported(e.reason, e.message.orEmpty())
        } catch (e: Exception) {
            castLog("open failed: " + e.javaClass.simpleName)
            HlsOpenResult.Unsupported(HlsUnsupported.BROKEN, e.javaClass.simpleName)
        }
    }

    private suspend fun fetchText(url: String): String {
        val b = fetch(url, null)
        if (b.size > 4 * 1024 * 1024) throw HlsFmp4Exception("playlist too big", HlsUnsupported.NOT_HLS)
        return String(b, Charsets.UTF_8).removePrefix("﻿")
    }

    private suspend fun openInner(): HlsOpenResult {
        val text = fetchText(sourceUrl)
        if (!text.trimStart().startsWith("#EXTM3U")) return HlsOpenResult.Unsupported(HlsUnsupported.NOT_HLS, "not a playlist")
        if (!HlsParser.isMaster(text)) {
            return tryVariant(sourceUrl, HlsParser.parseMedia(text, sourceUrl), emptyList())
        }
        val master = HlsParser.parseMaster(text, sourceUrl)
        val (candidates, why) = HlsVariantPicker.pick(master, options, transcoderFactory != null)
        if (candidates.isEmpty()) return HlsOpenResult.Unsupported(why ?: HlsUnsupported.NO_VARIANT, "no variant H.264 up to 1080p30")
        var firstFail: HlsOpenResult.Unsupported? = null
        for (v in candidates.take(options.maxProbeTries)) {
            val mediaText = try { fetchText(v.uri) } catch (e: CancellationException) { throw e } catch (e: Exception) { continue }
            val m = HlsParser.parseMedia(mediaText, v.uri)
            val auds = HlsVariantPicker.audioRenditions(master, v, options.preferredLanguage)
            when (val r = tryVariant(v.uri, m, auds)) {
                is HlsOpenResult.Unsupported -> if (firstFail == null) firstFail = r
                else -> return r
            }
        }
        return firstFail ?: HlsOpenResult.Unsupported(HlsUnsupported.NO_VARIANT, "no variant could be read")
    }

    private fun unsupported(r: HlsUnsupported, d: String) = HlsOpenResult.Unsupported(r, d)

    private suspend fun tryVariant(url: String, m: HlsMedia, audios: List<HlsRendition>): HlsOpenResult {
        if (m.segments.isEmpty()) return unsupported(HlsUnsupported.NO_SEGMENTS, "playlist without segments")
        for (s in m.segments) {
            val k = s.key ?: continue
            if (k.method != "AES-128" || (k.keyFormat != null && !k.keyFormat.equals("identity", true)) || k.uri == null) {
                return unsupported(HlsUnsupported.DRM, "protected stream (${k.method})")
            }
        }
        val first = m.segments.first()
        if (first.map != null) {
            return if (audios.isNotEmpty()) unsupported(HlsUnsupported.FMP4_SPLIT_AUDIO, "fMP4 with separate audio") else HlsOpenResult.Passthrough(url)
        }
        val parsed = readVideoSegment(first)
        val v = parsed.video ?: return unsupported(HlsUnsupported.NO_VIDEO, "no picture in the first segment")
        when (v.codec) {
            TsCodec.H264 -> Unit
            TsCodec.HEVC -> return unsupported(HlsUnsupported.HEVC, "HEVC video")
            TsCodec.OTHER_VIDEO -> return unsupported(HlsUnsupported.VP9_AV1, "VP9 or AV1 video")
            else -> return unsupported(HlsUnsupported.OTHER_VIDEO, "video codec not accepted")
        }
        val info = parsed.spsInfo
        val sps = parsed.sps
        val pps = parsed.pps
        if (info == null || sps == null || pps == null) return unsupported(HlsUnsupported.BROKEN, "no readable H.264 headers")
        if (info.bitDepth > 8) return unsupported(HlsUnsupported.TEN_BIT, "10-bit video")
        if (info.chroma != 1) return unsupported(HlsUnsupported.OTHER_VIDEO, "video is not 4:2:0")
        if (info.width > options.maxWidth || info.height > options.maxHeight) return unsupported(HlsUnsupported.TOO_BIG, "${info.width}x${info.height}")
        val fps = frameRate(parsed.videoSamples)
        if (fps > options.maxFps) return unsupported(HlsUnsupported.TOO_FAST, "%.1f fps".format(Locale.US, fps))

        // the sound: muxed, or a separate playlist of the group; AC3 and friends need another track or a conversion
        var audioParsed: TsParsed = parsed
        var chosenAudioUrl: String? = null
        var audioMedia0: HlsMedia? = null
        val detected = ArrayList<HlsAudioCodec>()
        fun note(p: TsParsed) { for (s in p.streams) if (s.isAudio) toAudio(s.codec).let { if (it !in detected) detected.add(it) } }
        note(parsed)
        if (audios.isNotEmpty()) {
            var tries = 0
            var best: Triple<TsParsed, String, HlsMedia>? = null
            for (a in audios) {
                if (tries++ >= options.maxProbeTries) break
                val au = a.uri ?: continue
                val am = try { HlsParser.parseMedia(fetchText(au), au) } catch (e: CancellationException) { throw e } catch (e: Exception) { continue }
                val asg = am.segments.firstOrNull() ?: continue
                if (asg.key != null && (asg.key.method != "AES-128" || asg.key.uri == null)) return unsupported(HlsUnsupported.DRM, "protected audio")
                if (asg.map != null) return unsupported(HlsUnsupported.FMP4_SPLIT_AUDIO, "fMP4 audio")
                val ap = try { TsDemuxer.parse(loadSegment(asg), options.preferredLanguage) } catch (e: CancellationException) { throw e } catch (e: Exception) { continue }
                note(ap)
                if (best == null) best = Triple(ap, au, am)
                val codec = ap.audio?.codec
                if (codec == TsCodec.AAC || codec == TsCodec.MP3) { best = Triple(ap, au, am); break }
            }
            if (best != null) { audioParsed = best.first; chosenAudioUrl = best.second; audioMedia0 = best.third }
        }
        val aStream = audioParsed.audio
        var aConfig: AudioConfig? = null
        var convert: HlsAudioCodec? = null
        var outAudio = HlsAudioCodec.NONE
        var channels = 0
        var rate = 0
        val sourceAudio = if (aStream == null) HlsAudioCodec.NONE else toAudio(aStream.codec)
        if (aStream != null) {
            when (aStream.codec) {
                TsCodec.AAC -> {
                    val h = audioParsed.adts ?: return unsupported(HlsUnsupported.BROKEN, "no readable AAC headers")
                    val ch = if (h.channelConfig == 7) 8 else h.channelConfig
                    if (ch == 0) return unsupported(HlsUnsupported.AUDIO_CODEC, "AAC with a custom channel layout")
                    aConfig = AudioConfig(false, h.sampleRate, ch, ascOf(h.objectType, h.sfIndex, h.channelConfig))
                    outAudio = HlsAudioCodec.AAC; channels = ch; rate = h.sampleRate
                }
                TsCodec.MP3 -> {
                    if (audioParsed.mp3Rate == 0) return unsupported(HlsUnsupported.BROKEN, "no readable MP3 headers")
                    aConfig = AudioConfig(true, audioParsed.mp3Rate, audioParsed.mp3Channels, null)
                    outAudio = HlsAudioCodec.MP3; channels = audioParsed.mp3Channels; rate = audioParsed.mp3Rate
                }
                TsCodec.AC3, TsCodec.EAC3, TsCodec.DTS -> {
                    val factory = transcoderFactory
                        ?: return unsupported(HlsUnsupported.AUDIO_CODEC, "only ${sourceAudio.name} sound, the tv would stay silent")
                    val tc = factory()
                    if (!tc.start(sourceAudio, 48000, 6)) {
                        try { tc.close() } catch (_: Exception) { }
                        return unsupported(HlsUnsupported.AUDIO_CODEC, "this phone cannot convert ${sourceAudio.name} to AAC")
                    }
                    transcoder = tc
                    convert = sourceAudio
                    val sfi = AdtsHeader.SampleRates.indexOf(tc.outputSampleRate)
                    if (sfi < 0) return unsupported(HlsUnsupported.AUDIO_CODEC, "unusable converted sample rate")
                    aConfig = AudioConfig(false, tc.outputSampleRate, 2, ascOf(2, sfi, 2))
                    outAudio = HlsAudioCodec.AAC; channels = 2; rate = tc.outputSampleRate
                }
                else -> return unsupported(HlsUnsupported.AUDIO_CODEC, "audio codec ${sourceAudio.name} not accepted")
            }
        }
        videoUrl = url
        media = m
        audioUrl = chosenAudioUrl
        audioMedia = audioMedia0
        videoConfig = VideoConfig(sps, pps, info)
        audioConfig = aConfig
        convertAudio = convert
        initBytes = Fmp4.initSegment(videoConfig, aConfig)
        rememberStarts(m)
        lastRefreshMs = System.currentTimeMillis()
        val duration = m.segments.sumOf { it.durationSec }
        return HlsOpenResult.Ready(
            HlsStreamInfo(
                info.codecString, info.width, info.height, fps, sourceAudio, outAudio, channels, rate, convert != null,
                detected, chosenAudioUrl != null, !m.endList, duration, m.segments.size,
            ),
        )
    }

    private fun toAudio(c: TsCodec) = when (c) {
        TsCodec.AAC, TsCodec.AAC_LATM -> HlsAudioCodec.AAC
        TsCodec.MP3 -> HlsAudioCodec.MP3
        TsCodec.AC3 -> HlsAudioCodec.AC3
        TsCodec.EAC3 -> HlsAudioCodec.EAC3
        TsCodec.DTS -> HlsAudioCodec.DTS
        TsCodec.OPUS -> HlsAudioCodec.OPUS
        else -> HlsAudioCodec.OTHER
    }

    private fun ascOf(objectType: Int, sfIndex: Int, channelConfig: Int): ByteArray {
        val v = (objectType shl 11) or (sfIndex shl 7) or (channelConfig shl 3)
        return byteArrayOf((v shr 8).toByte(), v.toByte())
    }

    private fun frameRate(s: List<TsSample>): Double {
        if (s.size < 3) return 0.0
        val deltas = ArrayList<Long>()
        for (i in 1 until s.size) { val d = signed33(s[i].dts - s[i - 1].dts); if (d > 0) deltas.add(d) }
        if (deltas.isEmpty()) return 0.0
        deltas.sort()
        return 90000.0 / deltas[deltas.size / 2]
    }

    // ---------------------------------------------------------------- playlist

    /**
     * The playlist for the tv, with [initUrl] as EXT-X-MAP and [segmentUrl] (given the media sequence number) for each segment.
     * For a live source it refreshes the source list first (at most every half target duration).
     */
    suspend fun playlist(initUrl: String, segmentUrl: (Long) -> String): String {
        if (!media.endList) refreshLive()
        val m = media
        val target = maxOf(m.targetDuration, Math.ceil(m.segments.maxOfOrNull { it.durationSec } ?: 0.0).toInt(), 1)
        val sb = StringBuilder("#EXTM3U\n#EXT-X-VERSION:7\n")
        sb.append("#EXT-X-TARGETDURATION:").append(target).append('\n')
        sb.append("#EXT-X-MEDIA-SEQUENCE:").append(m.segments.firstOrNull()?.seq ?: 0L).append('\n')
        if (m.endList) sb.append("#EXT-X-PLAYLIST-TYPE:VOD\n")
        sb.append("#EXT-X-INDEPENDENT-SEGMENTS\n#EXT-X-MAP:URI=\"").append(initUrl).append("\"\n")
        for (s in m.segments) {
            sb.append("#EXTINF:").append(String.format(Locale.US, "%.3f", s.durationSec)).append(",\n").append(segmentUrl(s.seq)).append('\n')
        }
        if (m.endList) sb.append("#EXT-X-ENDLIST\n")
        return sb.toString()
    }

    private suspend fun refreshLive() {
        stateLock.withLock {
            val now = System.currentTimeMillis()
            if (now - lastRefreshMs < media.targetDuration * 500L) return
            try {
                val m = HlsParser.parseMedia(fetchText(videoUrl), videoUrl)
                if (m.segments.isNotEmpty()) { media = align(m); rememberStarts(media) }
                val au = audioUrl
                if (au != null) {
                    val am = HlsParser.parseMedia(fetchText(au), au)
                    if (am.segments.isNotEmpty()) audioMedia = am
                }
                lastRefreshMs = now
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                castLog("live refresh failed: " + e.javaClass.simpleName)
            }
        }
    }

    /** a refreshed live list restarts its clock at zero, so its start times are moved to keep the ones we already gave out */
    private fun align(m: HlsMedia): HlsMedia {
        val anchor = m.segments.firstOrNull { knownStart.containsKey(it.seq) }
        val shift = if (anchor != null) (knownStart[anchor.seq] ?: 0.0) - anchor.startSec
        else (knownStart.values.maxOrNull() ?: 0.0) + (media.segments.lastOrNull()?.durationSec ?: 0.0) - (m.segments.first().startSec)
        return HlsMedia(m.segments.map { it.shifted(shift) }, m.targetDuration, m.endList)
    }

    private fun rememberStarts(m: HlsMedia) {
        for (s in m.segments) knownStart[s.seq] = s.startSec
        if (knownStart.size > 2000) {
            val min = (m.segments.firstOrNull()?.seq ?: 0L) - 200
            knownStart.keys.removeAll { it < min }
        }
    }

    // ---------------------------------------------------------------- segments

    /** the fMP4 segment with this media sequence number; throws [HlsFmp4Exception] or an IO error when the source fails */
    suspend fun segment(seq: Long): ByteArray {
        val job: Deferred<ByteArray>
        synchronized(preparedLock) {
            job = prepared.getOrPut(seq) { scope.async { build(seq) } }
            // a jump: drop what was being prepared for somewhere else
            val keep = seq - 1..seq + options.prefetchAhead
            val it = prepared.entries.iterator()
            while (it.hasNext()) {
                val e = it.next()
                if (e.key !in keep) { if (!e.value.isCompleted) e.value.cancel(); it.remove() }
            }
            for (n in seq + 1..seq + options.prefetchAhead) {
                if (!prepared.containsKey(n) && segmentExists(n)) prepared[n] = scope.async { build(n) }
            }
        }
        try {
            return job.await()
        } catch (e: CancellationException) {
            synchronized(preparedLock) { if (prepared[seq] === job && job.isCancelled) prepared.remove(seq) }
            throw e
        } catch (e: Exception) {
            synchronized(preparedLock) { if (prepared[seq] === job) prepared.remove(seq) }
            throw e
        }
    }

    private fun segmentExists(seq: Long) = media.segments.any { it.seq == seq }

    fun close() {
        synchronized(preparedLock) {
            for (d in prepared.values) d.cancel()
            prepared.clear()
        }
        try { transcoder?.close() } catch (_: Exception) { }
        transcoder = null
    }

    private suspend fun loadSegment(s: HlsSegment): ByteArray {
        val raw = fetch(s.uri, s.range)
        if (raw.size > options.maxSegmentBytes) throw HlsFmp4Exception("segment too big")
        val k = s.key ?: return raw
        val keyUrl = k.uri ?: throw HlsFmp4Exception("no key address", HlsUnsupported.DRM)
        val key = keys[keyUrl] ?: fetch(keyUrl, null).also {
            if (it.size != 16) throw HlsFmp4Exception("bad key size", HlsUnsupported.DRM)
            keys[keyUrl] = it
        }
        val iv = k.iv ?: ByteArray(16).also { b -> var v = s.seq; for (i in 15 downTo 8) { b[i] = (v and 0xFF).toByte(); v = v shr 8 } }
        return decrypt(raw, key, iv)
    }

    private fun decrypt(data: ByteArray, key: ByteArray, iv: ByteArray): ByteArray {
        val usable = data.size - data.size % 16
        if (usable <= 0) return ByteArray(0)
        val spec = SecretKeySpec(key, "AES")
        return try {
            val c = Cipher.getInstance("AES/CBC/PKCS5Padding")
            c.init(Cipher.DECRYPT_MODE, spec, IvParameterSpec(iv))
            c.doFinal(data, 0, usable)
        } catch (e: java.security.GeneralSecurityException) {
            // a bad or missing padding block: keep the whole blocks as they are
            val c = Cipher.getInstance("AES/CBC/NoPadding")
            c.init(Cipher.DECRYPT_MODE, spec, IvParameterSpec(iv))
            c.doFinal(data, 0, usable)
        }
    }

    private fun periodFirst(seq: Long): HlsSegment? {
        val segs = media.segments
        var i = segs.indexOfFirst { it.seq == seq }
        if (i < 0) return null
        while (i > 0 && !segs[i].discontinuity) i--
        return segs[i]
    }

    private fun audioSegmentFor(v: HlsSegment): HlsSegment? {
        val am = audioMedia ?: return null
        if (am.segments.isEmpty()) return null
        if (am.segments.size == media.segments.size) {
            val idx = media.segments.indexOfFirst { it.seq == v.seq }
            if (idx >= 0 && Math.abs(am.segments[idx].startSec - v.startSec) < 1.0) return am.segments[idx]
        }
        return am.segments.lastOrNull { it.startSec <= v.startSec + 0.001 } ?: am.segments.first()
    }

    private suspend fun build(seq: Long): ByteArray = buildLock.withLock {
        val v = media.segments.firstOrNull { it.seq == seq } ?: throw HlsFmp4Exception("segment not in the list")
        val vcfg = videoConfig ?: throw HlsFmp4Exception("not opened")
        val vp = readVideoSegment(v)
        val aSeg = audioSegmentFor(v)
        val ap = if (aSeg != null) TsDemuxer.parse(loadSegment(aSeg), options.preferredLanguage) else vp
        val first = periodFirst(seq) ?: v
        val ref = if (first.seq == v.seq) mergedRef(vp, ap.takeIf { aSeg != null }) else periodRefs.getOrPut(first.seq) { probeRef(first) }
        if (first.seq == v.seq) periodRefs[first.seq] = ref
        val base = Math.round(first.startSec * 90000.0)
        fun out(t: Long) = (base + signed33(t - ref)).coerceAtLeast(0L)

        val vs = vp.videoSamples
        if (vs.isEmpty()) throw HlsFmp4Exception("no picture in segment")
        val vSamples = ArrayList<FSample>(vs.size)
        val outDts = LongArray(vs.size) { out(vs[it].dts) }
        var lastDur = 3003L
        for (i in vs.indices) {
            val nextDts = outDts.getOrNull(i + 1) ?: vp.nextVideoDts?.let(::out)
            val dur = nextDts?.let { (it - outDts[i]).coerceAtLeast(1L) } ?: lastDur
            lastDur = dur
            val cts = signed33(vs[i].pts - vs[i].dts).coerceIn(-0x7FFFFFFFL, 0x7FFFFFFFL).toInt()
            vSamples.add(FSample(vs[i].data, dur, if (vs[i].sync) Fmp4.SyncFlags else Fmp4.NonSyncFlags, cts))
        }
        val tracks = ArrayList<FTrack>(2)
        tracks.add(FTrack(Fmp4.VideoTrack, outDts[0], vSamples))
        val acfg = audioConfig
        if (acfg != null) {
            val aTs = ap.audioSamples
            if (aTs.isNotEmpty()) {
                val frames: List<ByteArray>
                if (convertAudio != null) {
                    frames = transcodeLock.withLock {
                        val tc = transcoder ?: throw HlsFmp4Exception("converter closed", HlsUnsupported.AUDIO_CODEC)
                        if (lastTranscoded != seq - 1) tc.reset()
                        val list = ArrayList<ByteArray>()
                        for (s in aTs) list.addAll(tc.convert(s.data))
                        lastTranscoded = seq
                        list
                    }
                } else frames = aTs.map { it.data }
                if (frames.isNotEmpty()) {
                    val startTicks = out(aTs[0].pts)
                    val baseA = (startTicks * acfg.sampleRate + 45_000L) / 90_000L
                    val samples = ArrayList<FSample>(frames.size)
                    for (i in frames.indices) {
                        val dur = if (acfg.mp3) mp3Duration(aTs, i, acfg.sampleRate) else 1024L
                        samples.add(FSample(frames[i], dur, Fmp4.SyncFlags, 0))
                    }
                    tracks.add(FTrack(Fmp4.AudioTrack, baseA, samples))
                }
            }
        }
        Fmp4.fragment((seq and 0x7FFFFFFF).toInt() + 1, tracks)
    }

    private fun mp3Duration(s: List<TsSample>, i: Int, rate: Int): Long {
        val ticks = if (i + 1 < s.size) signed33(s[i + 1].pts - s[i].pts) else if (i > 0) signed33(s[i].pts - s[i - 1].pts) else 2351L
        return (ticks * rate / 90000L).coerceAtLeast(1L)
    }

    private fun mergedRef(vp: TsParsed, ap: TsParsed?): Long {
        val vf = vp.videoSamples.firstOrNull()?.dts
        val af = (ap ?: vp).audioSamples.firstOrNull()?.pts
        return when {
            vf != null && af != null -> vf + minOf(0L, signed33(af - vf))
            vf != null -> vf
            af != null -> af
            else -> 0L
        }
    }

    private suspend fun probeRef(first: HlsSegment): Long {
        val vp = readVideoSegment(first)
        val aSeg = audioSegmentFor(first)
        val ap = if (aSeg != null) TsDemuxer.parse(loadSegment(aSeg), options.preferredLanguage) else null
        return mergedRef(vp, ap)
    }

    private suspend fun readVideoSegment(segment: HlsSegment): TsParsed {
        val film = localFilm ?: return TsDemuxer.parse(loadSegment(segment), options.preferredLanguage)
        val index = segment.seq.toInt()
        val window = film.window(index)
        val parsed = TsDemuxer.parse(window.data, options.preferredLanguage)
        val video = parsed.videoSamples.takeWhile { it.packetOffset < window.endOfPiece }
        val start = video.firstOrNull()?.dts ?: return parsed
        val nextDts = parsed.videoSamples.getOrNull(video.size)?.dts
        val end = nextDts
            ?: (start + Math.round(segment.durationSec * 90_000)).takeIf { index + 1 < film.pieceCount }
        val audio = parsed.audioSamples.filter { sample ->
            (index == 0 || segment.discontinuity || signed33(sample.pts - start) >= 0) &&
                (end == null || signed33(sample.pts - end) < 0)
        }
        return TsParsed(
            parsed.streams, parsed.video, parsed.audio, video, audio, parsed.sps, parsed.pps,
            parsed.spsInfo, parsed.adts, parsed.mp3Rate, parsed.mp3Channels, nextDts,
        )
    }
}
