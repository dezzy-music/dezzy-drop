package com.mochyy.mochymusic.cast

import com.mochyy.mochymusic.module.catalog.BackendVideoFormat
import java.util.Locale

enum class CastDeviceKind {
    CHROMECAST,
    ROKU,
    DLNA,
    /** Dezzy on a computer that said `media:1`; it plays what mpv plays */
    COMPUTER,
}

enum class LocalSegmentFormat {
    FMP4,
    TS,
}

enum class YouTubeCastMode {
    DASH_TWO_TRACK,
    HLS_SPLIT_AUDIO,
    MUXED_MP4,
}

data class SidxSegment(
    val offset: Long,
    val size: Int,
    val durationSec: Double,
)

data class DeviceFormatProfile(
    val kind: CastDeviceKind,
    val maxWidth: Int,
    val maxHeight: Int,
    val maxFps: Double,
    val allowMuxedFmp4: Boolean,
    val allowFmp4SplitAudio: Boolean,
    val useRokuHls: Boolean,
    val supportsFilmDash: Boolean,
    val youTubeMode: YouTubeCastMode,
    val localConvertedSegmentFormat: LocalSegmentFormat,
    val preferDashTwoTrackYouTube: Boolean,
    val allowLiveDash: Boolean,
    val trimLiveHlsWindow: Int?,
    val allowVp9Webm: Boolean,
    val allowMkvDirect: Boolean,
    val allowAc3: Boolean,
    val allowEac3: Boolean,
    val supportsVolumeControl: Boolean,
    val remuxAudioMp4: Boolean,
    val supportsTvScreens: Boolean,
    val convertedHlsSegmentFormatTag: String,
)

/**
 * Single decision point for per-device media capabilities, container formats, resolution limits,
 * and live HLS rules so Chromecast, Roku, and DLNA differences live in one testable module.
 */
object CastDeviceFormat {
    const val ROKU_LIVE_SEGMENT_WINDOW = 8

    fun profileFor(
        kind: CastDeviceKind,
        rokuCaps: RokuProtocol.Capabilities? = null,
    ): DeviceFormatProfile =
        when (kind) {
            CastDeviceKind.CHROMECAST ->
                DeviceFormatProfile(
                    kind = kind,
                    maxWidth = 1920,
                    maxHeight = 1080,
                    maxFps = 30.5,
                    allowMuxedFmp4 = true,
                    allowFmp4SplitAudio = false,
                    useRokuHls = false,
                    supportsFilmDash = true,
                    youTubeMode = YouTubeCastMode.DASH_TWO_TRACK,
                    localConvertedSegmentFormat = LocalSegmentFormat.FMP4,
                    preferDashTwoTrackYouTube = true,
                    allowLiveDash = true,
                    trimLiveHlsWindow = null,
                    allowVp9Webm = true,
                    allowMkvDirect = true,
                    allowAc3 = false,
                    allowEac3 = false,
                    supportsVolumeControl = true,
                    remuxAudioMp4 = false,
                    supportsTvScreens = true,
                    convertedHlsSegmentFormatTag = "fmp4",
                )

            CastDeviceKind.ROKU ->
                DeviceFormatProfile(
                    kind = kind,
                    maxWidth = 1280,
                    maxHeight = 720,
                    maxFps = 60.5,
                    // Roku rejects muxed fMP4 (video+audio in one .m4s); use TS or separate EXT-X-MEDIA audio.
                    allowMuxedFmp4 = false,
                    allowFmp4SplitAudio = true,
                    useRokuHls = true,
                    supportsFilmDash = false,
                    youTubeMode = YouTubeCastMode.HLS_SPLIT_AUDIO,
                    localConvertedSegmentFormat = LocalSegmentFormat.TS,
                    preferDashTwoTrackYouTube = false,
                    allowLiveDash = false,
                    trimLiveHlsWindow = ROKU_LIVE_SEGMENT_WINDOW,
                    allowVp9Webm = rokuCaps?.vp9 == true,
                    allowMkvDirect = false,
                    allowAc3 = rokuCaps?.ac3 == true,
                    allowEac3 = rokuCaps?.eac3 == true,
                    supportsVolumeControl = false,
                    // youtube gives audio in many fragments that the roku rejects (code 5); it is joined first, as for dlna
                    remuxAudioMp4 = true,
                    supportsTvScreens = true,
                    convertedHlsSegmentFormatTag = "ts",
                )

            CastDeviceKind.DLNA ->
                DeviceFormatProfile(
                    kind = kind,
                    maxWidth = 1920,
                    maxHeight = 1080,
                    maxFps = 30.5,
                    allowMuxedFmp4 = true,
                    allowFmp4SplitAudio = false,
                    useRokuHls = false,
                    supportsFilmDash = true,
                    youTubeMode = YouTubeCastMode.MUXED_MP4,
                    localConvertedSegmentFormat = LocalSegmentFormat.FMP4,
                    preferDashTwoTrackYouTube = false,
                    allowLiveDash = true,
                    trimLiveHlsWindow = null,
                    allowVp9Webm = false,
                    allowMkvDirect = true,
                    allowAc3 = false,
                    allowEac3 = false,
                    supportsVolumeControl = true,
                    remuxAudioMp4 = true,
                    supportsTvScreens = false,
                    convertedHlsSegmentFormatTag = "fmp4",
                )

            // mpv on the computer opens almost anything straight from the phone: no converting for 4K, 60 fps, vp9 or mkv
            CastDeviceKind.COMPUTER ->
                DeviceFormatProfile(
                    kind = kind,
                    maxWidth = 3840,
                    maxHeight = 2160,
                    maxFps = 60.5,
                    allowMuxedFmp4 = true,
                    allowFmp4SplitAudio = false,
                    useRokuHls = false,
                    supportsFilmDash = false,
                    youTubeMode = YouTubeCastMode.MUXED_MP4,
                    localConvertedSegmentFormat = LocalSegmentFormat.FMP4,
                    preferDashTwoTrackYouTube = false,
                    allowLiveDash = false,
                    trimLiveHlsWindow = null,
                    allowVp9Webm = true,
                    allowMkvDirect = true,
                    allowAc3 = true,
                    allowEac3 = true,
                    supportsVolumeControl = false,
                    remuxAudioMp4 = false,
                    supportsTvScreens = false,
                    convertedHlsSegmentFormatTag = "fmp4",
                )
        }

    fun pickYouTubeMp4Format(
        formats: List<BackendVideoFormat>,
        profile: DeviceFormatProfile,
    ): BackendVideoFormat? =
        formats
            .filter { f ->
                val shortSide = minOf(f.width, f.height)
                val longSide = maxOf(f.width, f.height)
                !f.isAudioOnly &&
                    f.url.isNotBlank() &&
                    f.mimeType.contains("avc1", ignoreCase = true) &&
                    f.mimeType.contains("mp4a", ignoreCase = true) &&
                    shortSide in 1..profile.maxHeight &&
                    longSide in 1..profile.maxWidth &&
                    (f.fps ?: 30) <= profile.maxFps.toInt()
            }.maxByOrNull { minOf(it.width, it.height) }

    fun stripTsLeadingBytes(bytes: ByteArray): ByteArray? {
        if (bytes.isEmpty()) return null
        val syncOffset = TsPacketSync.find(bytes, 0, bytes.size)
        if (syncOffset < 0) return null
        return if (syncOffset == 0) bytes else bytes.copyOfRange(syncOffset, bytes.size)
    }

    fun isHlsLivePlaylist(playlist: String): Boolean {
        val trimmed = playlist.trimStart('\uFEFF', ' ', '\t', '\r', '\n')
        if (!trimmed.startsWith("#EXTM3U")) return false
        var hasSegments = false
        for (raw in trimmed.lineSequence()) {
            val line = raw.trim()
            when {
                line.startsWith("#EXT-X-STREAM-INF") -> return false
                line.startsWith("#EXT-X-ENDLIST") -> return false
                line.equals("#EXT-X-PLAYLIST-TYPE:VOD", ignoreCase = true) -> return false
                line.startsWith("#EXTINF:") -> hasSegments = true
            }
        }
        return hasSegments
    }

    /**
     * Trims a live HLS media playlist down to the latest [maxSegments] entries while updating
     * `#EXT-X-MEDIA-SEQUENCE` and `#EXT-X-DISCONTINUITY-SEQUENCE` and carrying forward the
     * active `#EXT-X-KEY` / `#EXT-X-MAP` in effect at the first kept segment.
     */
    fun trimLiveHlsPlaylist(
        playlist: String,
        maxSegments: Int = ROKU_LIVE_SEGMENT_WINDOW,
    ): String {
        if (maxSegments <= 0 || !isHlsLivePlaylist(playlist)) return playlist

        data class SegmentBlock(
            val lines: List<String>,
            val keyAtStart: String?,
            val mapAtStart: String?,
            val hadDiscontinuity: Boolean,
        )

        val headerLines = ArrayList<String>()
        var initialMediaSeq = 0L
        var initialDiscSeq = 0L
        var sawFirstSegmentTag = false

        var activeKey: String? = null
        var activeMap: String? = null
        val pendingTags = ArrayList<String>()
        var pendingDisc = false
        val segments = ArrayList<SegmentBlock>()

        for (raw in playlist.lineSequence()) {
            val line = raw.trimEnd()
            if (line.isBlank()) continue
            val trimmed = line.trim()
            if (trimmed.startsWith("#")) {
                when {
                    trimmed.startsWith("#EXT-X-MEDIA-SEQUENCE:") -> {
                        initialMediaSeq = trimmed.substringAfter(':').trim().toLongOrNull() ?: 0L
                    }
                    trimmed.startsWith("#EXT-X-DISCONTINUITY-SEQUENCE:") -> {
                        initialDiscSeq = trimmed.substringAfter(':').trim().toLongOrNull() ?: 0L
                    }
                    trimmed.startsWith("#EXT-X-KEY:") -> {
                        activeKey = if (trimmed.contains("METHOD=NONE", ignoreCase = true)) null else trimmed
                        pendingTags += trimmed
                        sawFirstSegmentTag = true
                    }
                    trimmed.startsWith("#EXT-X-MAP:") -> {
                        activeMap = trimmed
                        pendingTags += trimmed
                        sawFirstSegmentTag = true
                    }
                    trimmed == "#EXT-X-DISCONTINUITY" -> {
                        pendingDisc = true
                        pendingTags += trimmed
                        sawFirstSegmentTag = true
                    }
                    trimmed.startsWith("#EXTINF:") ||
                        trimmed.startsWith("#EXT-X-BYTERANGE:") ||
                        trimmed.startsWith("#EXT-X-PROGRAM-DATE-TIME:") -> {
                        pendingTags += trimmed
                        sawFirstSegmentTag = true
                    }
                    !sawFirstSegmentTag -> {
                        headerLines += trimmed
                    }
                    else -> {
                        pendingTags += trimmed
                    }
                }
            } else if (pendingTags.any { it.startsWith("#EXTINF:") }) {
                val blockLines = ArrayList<String>(pendingTags.size + 1)
                blockLines.addAll(pendingTags)
                blockLines.add(trimmed)
                segments +=
                    SegmentBlock(
                        lines = blockLines,
                        keyAtStart = activeKey,
                        mapAtStart = activeMap,
                        hadDiscontinuity = pendingDisc,
                    )
                pendingTags.clear()
                pendingDisc = false
            }
        }

        if (segments.size <= maxSegments) return playlist

        val dropCount = segments.size - maxSegments
        var keptDiscCount = initialDiscSeq
        for (i in 0 until dropCount) {
            if (segments[i].hadDiscontinuity) keptDiscCount++
        }
        val firstKept = segments[dropCount]
        val firstKeptHasKey = firstKept.lines.any { it.startsWith("#EXT-X-KEY:") }
        val firstKeptHasMap = firstKept.lines.any { it.startsWith("#EXT-X-MAP:") }

        return buildString {
            if (headerLines.none { it == "#EXTM3U" }) append("#EXTM3U\n")
            headerLines.forEach { append(it).append('\n') }
            append("#EXT-X-MEDIA-SEQUENCE:").append(initialMediaSeq + dropCount).append('\n')
            if (keptDiscCount > 0L) {
                append("#EXT-X-DISCONTINUITY-SEQUENCE:").append(keptDiscCount).append('\n')
            }
            if (!firstKeptHasKey && firstKept.keyAtStart != null) {
                append(firstKept.keyAtStart).append('\n')
            }
            if (!firstKeptHasMap && firstKept.mapAtStart != null) {
                append(firstKept.mapAtStart).append('\n')
            }
            for (i in dropCount until segments.size) {
                segments[i].lines.forEach { append(it).append('\n') }
            }
        }
    }

    internal fun hlsAudioAllowed(
        codec: TsCodec,
        profile: DeviceFormatProfile,
    ): Boolean =
        when (codec) {
            TsCodec.AAC, TsCodec.AAC_LATM, TsCodec.MP3 -> true
            TsCodec.AC3 -> profile.allowAc3
            TsCodec.EAC3 -> profile.allowEac3
            else -> false
        }

    fun hlsPassthroughSegmentFormat(mediaPlaylistText: String): String =
        if (mediaPlaylistText.contains("#EXT-X-MAP", ignoreCase = true)) "fmp4" else "ts"

    fun hasDisallowedAudioForDirectManifest(
        codecs: String,
        profile: DeviceFormatProfile,
    ): Boolean {
        val lower = codecs.lowercase(Locale.ROOT)
        if (lower.contains("dts") || lower.contains("ac-4") || lower.contains("mlpa") || lower.contains("opus")) {
            return true
        }
        if ((lower.contains("ac-3") || lower.contains("ac3")) && !profile.allowAc3) return true
        if ((lower.contains("ec-3") || lower.contains("eac3")) && !profile.allowEac3) return true
        return false
    }

    data class YouTubeRokuPlaylists(
        val master: String,
        val video: String,
        val audio: String,
    )

    /**
     * Parses an ISO BMFF `sidx` box starting at [sidxStartOffset] in the media file and returns
     * exact byte ranges and durations for each media subsegment (`reference_type == 0`).
     */
    fun parseSidxSegments(bytes: ByteArray, sidxStartOffset: Long): List<SidxSegment>? {
        if (bytes.size < 32) return null
        fun u16(at: Int): Int = ((bytes[at].toInt() and 0xFF) shl 8) or (bytes[at + 1].toInt() and 0xFF)
        fun u32(at: Int): Long =
            ((bytes[at].toLong() and 0xFF) shl 24) or
                ((bytes[at + 1].toLong() and 0xFF) shl 16) or
                ((bytes[at + 2].toLong() and 0xFF) shl 8) or
                (bytes[at + 3].toLong() and 0xFF)
        fun u64(at: Int): Long = (u32(at) shl 32) or u32(at + 4)

        val boxSize = u32(0)
        if (boxSize < 32L || boxSize > bytes.size.toLong()) return null
        if (bytes[4] != 's'.code.toByte() || bytes[5] != 'i'.code.toByte() || bytes[6] != 'd'.code.toByte() || bytes[7] != 'x'.code.toByte()) {
            return null
        }
        val version = bytes[8].toInt() and 0xFF
        if (version != 0 && version != 1) return null
        val timescale = u32(16)
        if (timescale <= 0L) return null
        val firstOffset: Long
        var pos: Int
        if (version == 0) {
            firstOffset = u32(24)
            pos = 28
        } else {
            if (bytes.size < 40) return null
            firstOffset = u64(28)
            pos = 36
        }
        if (pos + 4 > bytes.size) return null
        val refCount = u16(pos + 2)
        pos += 4
        if (refCount <= 0 || pos + refCount * 12 > bytes.size) return null

        var cursor = sidxStartOffset + boxSize + firstOffset
        val out = ArrayList<SidxSegment>(refCount)
        repeat(refCount) {
            val word0 = u32(pos)
            val word1 = u32(pos + 4)
            pos += 12
            val refType = (word0 ushr 31) and 1L
            val refSize = (word0 and 0x7FFF_FFFFL).toInt()
            if (refType != 0L || refSize <= 0) return null
            val durSec = word1.toDouble() / timescale.toDouble()
            out.add(SidxSegment(cursor, refSize, durSec))
            cursor += refSize.toLong()
        }
        return out.takeIf { it.isNotEmpty() }
    }

    /**
     * Builds HLS v7 master, video, and separate audio playlists for Roku from `sidx` byte ranges
     * (EXT-X-MEDIA audio + fMP4 video/audio segments up to 720p60).
     */
    fun buildYouTubeRokuPlaylists(
        videoUrl: String,
        videoInit: LongRange,
        videoCodecs: String,
        width: Int,
        height: Int,
        fps: Int,
        videoBitrate: Int,
        videoSegments: List<SidxSegment>,
        audioUrl: String,
        audioInit: LongRange,
        audioCodecs: String,
        audioBitrate: Int,
        audioSegments: List<SidxSegment>,
    ): YouTubeRokuPlaylists? {
        if (videoSegments.isEmpty() || audioSegments.isEmpty()) return null

        fun mediaPlaylist(trackUrl: String, initRange: LongRange, segments: List<SidxSegment>): String {
            val maxSec = kotlin.math.ceil(segments.maxOf { it.durationSec }.coerceAtLeast(1.0)).toInt().coerceAtLeast(1)
            val initLen = initRange.last - initRange.first + 1L
            return buildString {
                append("#EXTM3U\n#EXT-X-VERSION:7\n#EXT-X-TARGETDURATION:").append(maxSec)
                append("\n#EXT-X-PLAYLIST-TYPE:VOD\n#EXT-X-MAP:URI=\"").append(trackUrl)
                append("\",BYTERANGE=\"").append(initLen).append('@').append(initRange.first).append("\"\n")
                for (seg in segments) {
                    append("#EXTINF:").append(String.format(Locale.ROOT, "%.6f", seg.durationSec)).append(",\n")
                    append("#EXT-X-BYTERANGE:").append(seg.size).append('@').append(seg.offset).append('\n')
                    append(trackUrl).append('\n')
                }
                append("#EXT-X-ENDLIST\n")
            }
        }

        val combinedBw = (videoBitrate.coerceAtLeast(250_000) + audioBitrate.coerceAtLeast(64_000))
        val codecs = listOf(videoCodecs.trim(), audioCodecs.trim()).filter { it.isNotEmpty() }.joinToString(",")
        val master = buildString {
            append("#EXTM3U\n#EXT-X-VERSION:7\n#EXT-X-INDEPENDENT-SEGMENTS\n")
            append("#EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID=\"aud\",NAME=\"Audio\",DEFAULT=YES,AUTOSELECT=YES,URI=\"audio.m3u8\"\n")
            append("#EXT-X-STREAM-INF:BANDWIDTH=").append(combinedBw)
            if (width > 0 && height > 0) append(",RESOLUTION=").append(width).append('x').append(height)
            if (fps > 0) append(",FRAME-RATE=").append(fps)
            if (codecs.isNotEmpty()) append(",CODECS=\"").append(codecs).append("\"")
            append(",AUDIO=\"aud\"\n")
            append("video.m3u8\n")
        }
        return YouTubeRokuPlaylists(
            master = master,
            video = mediaPlaylist(videoUrl, videoInit, videoSegments),
            audio = mediaPlaylist(audioUrl, audioInit, audioSegments),
        )
    }
}
