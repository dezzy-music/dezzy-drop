// FilmCastRules.kt

package com.mochyy.mochymusic.cast

import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * The pure rules for sending a film or a video to the tv (docs: design/transmitir-pruebas.md): which codecs go, which headers go to
 * which host, how a playlist or manifest is rewritten towards the bridge, and how many other sources are tried. No Android here, so
 * every rule has a plain unit test.
 */
object FilmCastRules {
    /** why something can't go to the tv; each one has its own plain-words warning */
    enum class Reason {
        DRM, TORRENT, NO_LINK, HEVC, VP9_AV1, OTHER_VIDEO, TEN_BIT, TOO_BIG, TOO_FAST, UNSAFE_AUDIO, SPLIT_AUDIO, NOT_SIMPLE, NOT_SERVABLE, BROKEN, MISSING_INIT,
    }

    /** what was read from the first bytes of a video; zero or null means "not known" and is never held against it */
    class Probe(
        val videoMime: String?,
        val width: Int = 0,
        val height: Int = 0,
        val fps: Double = 0.0,
        val highBitDepth: Boolean = false,
        val audioMime: String? = null,
        val durationMs: Long = 0L,
    )

    private const val MaxLongSide = 1920
    private const val MaxShortSide = 1080
    private const val MaxFps = 30.5

    /** null = this tv can take it; else the first reason it can't */
    fun verdict(
        p: Probe,
        maxLongSide: Int = MaxLongSide,
        maxShortSide: Int = MaxShortSide,
        maxFps: Double = MaxFps,
        allowAc3: Boolean = false,
        allowEac3: Boolean = false,
    ): Reason? {
        val video = p.videoMime?.lowercase(Locale.ROOT)
        if (video != null) {
            when {
                video == "video/avc" -> Unit
                video == "video/hevc" || video.contains("dolby-vision") -> return Reason.HEVC
                video.contains("vp9") || video.contains("vp8") || video.contains("av01") || video.contains("av1") -> return Reason.VP9_AV1
                else -> return Reason.OTHER_VIDEO
            }
        }
        if (p.highBitDepth) return Reason.TEN_BIT
        if (p.width > 0 && p.height > 0 && (maxOf(p.width, p.height) > maxLongSide || minOf(p.width, p.height) > maxShortSide)) return Reason.TOO_BIG
        if (p.fps > maxFps) return Reason.TOO_FAST
        if (audioIsUnsafe(p.audioMime, allowAc3, allowEac3)) return Reason.UNSAFE_AUDIO
        return null
    }

    /** AC3, E-AC3, DTS and friends report playing on this tv and come out silent, so they are never sent as they are */
    fun audioIsUnsafe(mime: String?, allowAc3: Boolean = false, allowEac3: Boolean = false): Boolean {
        val m = mime?.lowercase(Locale.ROOT) ?: return false
        if (m.contains("ec-3") || m.contains("eac3")) return !allowEac3
        if (m.contains("ac3") || m.contains("ac-3")) return !allowAc3
        return m.contains("dts") || m.contains("truehd") || m.contains("true-hd") || m.contains("ac4") || m.contains("ac-4")
    }

    /** the same for a codecs="..." string of a manifest */
    fun codecReason(codecs: String): Reason? {
        val c = codecs.lowercase(Locale.ROOT)
        for (part in c.split(',')) {
            val p = part.trim()
            when {
                p.startsWith("hvc1") || p.startsWith("hev1") || p.startsWith("dvh1") || p.startsWith("dvhe") -> return Reason.HEVC
                p.startsWith("vp09") || p.startsWith("vp9") || p.startsWith("vp08") || p.startsWith("av01") -> return Reason.VP9_AV1
                (p.startsWith("avc1") || p.startsWith("avc3")) && p.length >= 7 -> {
                    val profile = p.substring(5, 7).toIntOrNull(16)
                    if (profile != null && profile in HighProfiles) return Reason.TEN_BIT
                }
                p.startsWith("ac-3") || p.startsWith("ec-3") || p.startsWith("dts") || p.startsWith("ac-4") || p.startsWith("mlpa") -> return Reason.UNSAFE_AUDIO
            }
        }
        return null
    }

    // H.264 High 10, High 4:2:2 and High 4:4:4 (and the CAVLC 4:4:4 one): more than 8 bits or more than 4:2:0
    private val HighProfiles = setOf(110, 122, 244, 44)

    /** the H.264 profile number found at the start of an SPS in Annex B form (what MediaExtractor keeps in csd-0), or null */
    fun spsProfile(csd0: ByteArray): Int? {
        var i = 0
        while (i + 4 < csd0.size) {
            if (csd0[i].toInt() == 0 && csd0[i + 1].toInt() == 0 && (csd0[i + 2].toInt() == 1 || (csd0[i + 2].toInt() == 0 && csd0[i + 3].toInt() == 1))) {
                val nal = if (csd0[i + 2].toInt() == 1) i + 3 else i + 4
                if (nal + 1 < csd0.size && (csd0[nal].toInt() and 0x1F) == 7) return csd0[nal + 1].toInt() and 0xFF
            }
            i++
        }
        return null
    }

    fun isHighProfile(profileIdc: Int): Boolean = profileIdc in HighProfiles

    // ---------------------------------------------------------------- headers

    /**
     * What may go to [targetHost] of the headers a source handed us: all of them to the source's own host; to any other host
     * (a redirect, a piece on another server, a subtitle) only User-Agent and Referer, never cookies or authorization.
     */
    fun headersForHost(headers: Map<String, String>, sourceHost: String?, targetHost: String?): Map<String, String> {
        if (sourceHost != null && targetHost != null && sourceHost.equals(targetHost, ignoreCase = true)) return headers
        return headers.filterKeys { it.equals("User-Agent", ignoreCase = true) || it.equals("Referer", ignoreCase = true) }
    }

    fun hostOf(url: String): String? =
        runCatching { java.net.URI(url.trim()).host }.getOrNull()?.takeIf { it.isNotBlank() }

    fun isHttp(url: String): Boolean = url.startsWith("http://", ignoreCase = true) || url.startsWith("https://", ignoreCase = true)

    // ---------------------------------------------------------------- dash

    class DashAnalysis(val reason: Reason?, val baseUrls: List<String> = emptyList(), val rawBaseUrls: List<String> = emptyList())

    private val repRe = Regex("""<Representation\b([^>]*)>""")
    private val attrRe = Regex("""([A-Za-z:]+)\s*=\s*"([^"]*)"""")
    private val baseRe = Regex("""<BaseURL>([^<]*)</BaseURL>""")
    private val codecsRe = Regex("""codecs\s*=\s*"([^"]*)"""")
    private val notSimpleRe = Regex("""<SegmentTemplate|<SegmentList|type\s*=\s*"dynamic"|<Location|xlink:href|<EssentialProperty|<SupplementalProperty""")

    /** a manifest with one or two pieces, each its own BaseURL with a SegmentBase (what youtube-like sources give); anything else is "not simple" */
    fun analyzeDash(xml: String, manifestUrl: String): DashAnalysis {
        if (xml.length > 512 * 1024 || !xml.contains("<MPD")) return DashAnalysis(Reason.NOT_SIMPLE)
        if (xml.contains("<ContentProtection")) return DashAnalysis(Reason.DRM)
        if (notSimpleRe.containsMatchIn(xml)) return DashAnalysis(Reason.NOT_SIMPLE)
        val reps = repRe.findAll(xml).toList()
        val rawBases = baseRe.findAll(xml).map { unescape(it.groupValues[1].trim()) }.toList()
        if (reps.isEmpty() || reps.size > 2 || rawBases.size != reps.size) return DashAnalysis(Reason.NOT_SIMPLE)
        for (m in codecsRe.findAll(xml)) codecReason(m.groupValues[1])?.let { return DashAnalysis(it) }
        for (rep in reps) {
            val attrs = attrRe.findAll(rep.groupValues[1]).associate { it.groupValues[1] to it.groupValues[2] }
            val w = attrs["width"]?.toIntOrNull() ?: 0
            val h = attrs["height"]?.toIntOrNull() ?: 0
            if (w > 0 && h > 0 && (maxOf(w, h) > MaxLongSide || minOf(w, h) > MaxShortSide)) return DashAnalysis(Reason.TOO_BIG)
            val fps = parseFrameRate(attrs["frameRate"])
            if (fps > MaxFps) return DashAnalysis(Reason.TOO_FAST)
        }
        val resolved = rawBases.map { HlsParser.resolve(manifestUrl, it) }
        if (resolved.any { !isHttp(it) }) return DashAnalysis(Reason.NOT_SIMPLE)
        return DashAnalysis(null, resolved, rawBases)
    }

    private fun parseFrameRate(text: String?): Double {
        if (text.isNullOrBlank()) return 0.0
        val parts = text.split('/')
        val top = parts[0].trim().toDoubleOrNull() ?: return 0.0
        val bottom = parts.getOrNull(1)?.trim()?.toDoubleOrNull() ?: 1.0
        return if (bottom > 0.0) top / bottom else 0.0
    }

    /** puts the bridge's address in each BaseURL; [served] maps what the manifest had (the raw text) to the new address */
    fun rewriteDash(xml: String, served: Map<String, String>): String =
        baseRe.replace(xml) { m ->
            val old = unescape(m.groupValues[1].trim())
            val fresh = served[old]
            if (fresh == null) m.value else "<BaseURL>" + escape(fresh) + "</BaseURL>"
        }

    private fun unescape(s: String) = s.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&apos;", "'").replace("&amp;", "&")
    private fun escape(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

    // ---------------------------------------------------------------- hls that already is fmp4

    /** names for the pieces of a playlist the bridge hands out: only addresses that came out of that playlist can ever be asked for */
    class PassthroughNames {
        private val byName = ConcurrentHashMap<String, String>()
        private val byUrl = ConcurrentHashMap<String, String>()
        private val counter = AtomicInteger()

        fun nameFor(absoluteUrl: String): String {
            byUrl[absoluteUrl]?.let { return it }
            if (byName.size >= MaxNames) return "gone"
            val last = absoluteUrl.substringBefore('?').substringBefore('#').substringAfterLast('/')
            val ext = last.substringAfterLast('.', "").lowercase(Locale.ROOT).takeIf { it.length in 1..5 && it.all { c -> c in 'a'..'z' || c in '0'..'9' } }
            val name = "p" + counter.incrementAndGet() + (ext?.let { ".$it" } ?: "")
            val known = byUrl.putIfAbsent(absoluteUrl, name)
            if (known != null) return known
            byName[name] = absoluteUrl
            return name
        }

        fun urlFor(name: String): String? = byName[name]

        private companion object {
            const val MaxNames = 20_000
        }
    }

    /**
     * The media playlist with every address pointing at the bridge. Null when it can't be done that way (pieces cut out of one file with
     * byte ranges), since a tv asking for "p1" could not tell which part is meant.
     */
    fun rewritePassthrough(text: String, baseUrl: String, names: PassthroughNames): String? {
        if (text.contains("BYTERANGE", ignoreCase = true)) return null
        return HlsText.rewriteUris(text, baseUrl) { abs -> if (isHttp(abs)) names.nameFor(abs) else "gone" }
    }

    /** sum of the #EXTINF lines, in ms; 0 when there are none */
    fun playlistDurationMs(text: String): Long {
        var total = 0.0
        for (line in text.lineSequence()) {
            if (!line.startsWith("#EXTINF:")) continue
            total += line.removePrefix("#EXTINF:").substringBefore(',').trim().toDoubleOrNull() ?: 0.0
        }
        return (total * 1000.0).toLong()
    }

    fun mimeForPiece(name: String): String = when (name.substringAfterLast('.', "").lowercase(Locale.ROOT)) {
        "m4s", "mp4", "cmfv" -> "video/mp4"
        "m4a", "cmfa" -> "audio/mp4"
        "ts" -> "video/mp2t"
        "m3u8" -> Fmp4HlsRoute.PlaylistMime
        "aac" -> "audio/aac"
        "mp3" -> "audio/mpeg"
        "vtt" -> "text/vtt"
        else -> "application/octet-stream"
    }

    // ---------------------------------------------------------------- other sources

    /** how many other sources are tried before the film goes back to the phone */
    class SourceRetries(private val max: Int = 3) {
        private var used = 0

        /** true while there are tries left (and uses one) */
        @Synchronized
        fun tryNext(): Boolean {
            if (used >= max) return false
            used++
            return true
        }

        @Synchronized
        fun reset() {
            used = 0
        }
    }

    /** the subtitles to fetch: the chosen one first, then others, never more than [max] in all */
    fun <T> subtitleOrder(all: List<T>, chosen: T?, max: Int = 6): List<T> {
        val rest = all.filter { it != chosen }
        return (listOfNotNull(chosen) + rest).take(max)
    }

    /** True when an internet video source was rejected only by codecs/dimensions/audio that local conversion can fix after other mirrors fail. */
    fun isConvertibleFormatReason(reason: Reason): Boolean = reason in setOf(
        Reason.HEVC,
        Reason.VP9_AV1,
        Reason.OTHER_VIDEO,
        Reason.TEN_BIT,
        Reason.TOO_BIG,
        Reason.TOO_FAST,
        Reason.UNSAFE_AUDIO,
        Reason.SPLIT_AUDIO,
    )
}
