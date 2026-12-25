package com.mochyy.mochymusic.cast

import java.util.Locale
import kotlin.math.ceil
import kotlin.math.floor

internal object LocalVideoRules {
    data class Video(
        val codec: String, val width: Int, val height: Int, val fps: Double,
        val pixelFormat: String, val hdr: Boolean, val rotation: Int = 0, val level: Int = 0,
    ) {
        val portraitRotation get() = rotation % 180 != 0
        val displayWidth get() = if (portraitRotation) height else width
        val displayHeight get() = if (portraitRotation) width else height
    }

    data class Audio(val index: Int, val codec: String, val channels: Int, val language: String)
    enum class Plan { DIRECT, TRY_DIRECT, REMUX, AUDIO, VIDEO }

    fun choose(
        video: Video, audio: Audio?, container: String, multipleAudio: Boolean,
        measured: Boolean, rememberedFailure: Boolean,
        maxLongSide: Int = 1920, maxShortSide: Int = 1080, allowMkv: Boolean = true,
    ): Plan {
        val long = maxOf(video.width, video.height)
        val short = minOf(video.width, video.height)
        val picture = video.codec == "h264" && video.pixelFormat in setOf("yuv420p", "yuvj420p") && !video.hdr &&
            video.level <= 42 && long in 1..maxLongSide && short in 1..maxShortSide &&
            (video.fps in 1.0..30.5 || (long <= 1280 && short <= 720 && video.fps in 1.0..60.5))
        val sound = audio == null || (audio.codec in setOf("aac", "mp3") && audio.channels in 1..2)
        val direct = container == "mp4" || (allowMkv && container == "mkv")
        return when {
            !picture && sound && direct && !multipleAudio && !measured && !rememberedFailure -> Plan.TRY_DIRECT
            !picture -> Plan.VIDEO
            !sound -> Plan.AUDIO
            !direct || multipleAudio -> Plan.REMUX
            else -> Plan.DIRECT
        }
    }

    fun audio(tracks: List<Audio>, chosenOrdinal: Int?, language: Locale): Audio? {
        chosenOrdinal?.let { tracks.getOrNull(it) }?.let { return it }
        val tags = setOf(language.language, runCatching { language.isO3Language }.getOrDefault(language.language))
        return tracks.firstOrNull { it.language.lowercase(Locale.ROOT).substringBefore('-') in tags }
            ?: tracks.firstOrNull()
    }

    enum class Level(val shortSide: Int, val fps: Int, val bitrate: Int) {
        HD1080(1080, 30, 5_000_000), HD720_FAST(720, 60, 3_000_000),
        HD720(720, 30, 3_000_000), SD480(480, 30, 1_500_000);

        fun size(video: Video): Pair<Int, Int> {
            val w = video.displayWidth
            val h = video.displayHeight
            val factor = minOf(1.0, shortSide.toDouble() / minOf(w, h), shortSide * (16.0 / 9) / maxOf(w, h))
            return (floor(w * factor / 2).toInt() * 2).coerceAtLeast(2) to
                (floor(h * factor / 2).toInt() * 2).coerceAtLeast(2)
        }
    }

    fun levels(video: Video, maxShortSide: Int = 1080, maxLongSide: Int = 1920): List<Level> {
        val short = minOf(video.width, video.height).coerceAtMost(maxShortSide)
        val long = maxOf(video.width, video.height).coerceAtMost(maxLongSide)
        return buildList {
            if (maxShortSide >= 1080 && (short > 720 || long > 1280)) add(Level.HD1080)
            if (short <= 720 && long <= 1280 && video.fps > 30.5) add(Level.HD720_FAST)
            if (short > 480 || long > 854) add(Level.HD720)
            add(Level.SD480)
        }
    }

    fun speed(durationMs: Long, elapsedMs: Long): Double = durationMs.toDouble() / elapsedMs.coerceAtLeast(1L)

    fun needsLower(speed: Double, hot: Boolean): Boolean = speed < 1.2 || hot

    const val DiskLimit = 300_000_000L
    const val PieceLimit = 20_000_000L
    private const val SpaceToKeep = 64_000_000L
    fun budget(free: Long, alreadyUsed: Long): Long =
        minOf(DiskLimit, (free + alreadyUsed - SpaceToKeep).coerceAtLeast(0L))

    fun aheadSeconds(free: Long, slow: Boolean): Int = when {
        free < 512_000_000L -> 16
        slow -> 60
        else -> 40
    }

    fun keepPiece(index: Int, current: Int, lastAhead: Int): Boolean = index in (current - 1)..lastAhead
}

/** Boundaries are in media time and stay the same when an old piece is regenerated. */
internal class LocalVideoTimeline(val durationMs: Long, private val syncStarts: LongArray? = null) {
    init {
        require(durationMs in 1..(7 * 24 * 60 * 60 * 1000L))
        require(syncStarts == null || (syncStarts.isNotEmpty() && syncStarts[0] == 0L && syncStarts.last() < durationMs))
    }

    val count = syncStarts?.size ?: ((durationMs + PieceMs - 1) / PieceMs).toInt()
    fun start(index: Int): Long = if (index == count) durationMs else syncStarts?.get(index) ?: index * PieceMs
    fun length(index: Int): Long = start(index + 1) - start(index)
    fun pieceAt(ms: Long): Int {
        val time = ms.coerceIn(0L, durationMs - 1)
        val found = syncStarts?.binarySearch(time) ?: return (time / PieceMs).toInt()
        return if (found >= 0) found else -found - 2
    }

    fun playlist(segmentFormat: LocalSegmentFormat = LocalSegmentFormat.FMP4): ByteArray = buildString {
        val target = (0 until count).maxOf { ceil(length(it) / 1000.0).toInt() }
        if (segmentFormat == LocalSegmentFormat.TS) {
            append("#EXTM3U\n#EXT-X-VERSION:3\n#EXT-X-TARGETDURATION:$target\n")
            append("#EXT-X-PLAYLIST-TYPE:VOD\n#EXT-X-MEDIA-SEQUENCE:0\n")
            repeat(count) { index ->
                append("#EXTINF:${seconds(length(index))},\nseg$index.ts\n")
            }
            append("#EXT-X-ENDLIST\n")
        } else {
            append("#EXTM3U\n#EXT-X-VERSION:7\n#EXT-X-TARGETDURATION:$target\n")
            append("#EXT-X-PLAYLIST-TYPE:VOD\n#EXT-X-MEDIA-SEQUENCE:0\n#EXT-X-INDEPENDENT-SEGMENTS\n")
            append("#EXT-X-MAP:URI=\"init.mp4\"\n")
            repeat(count) { index ->
                append("#EXTINF:${seconds(length(index))},\nseg$index.m4s\n")
            }
            append("#EXT-X-ENDLIST\n")
        }
    }.toByteArray()

    companion object {
        const val PieceMs = 4000L
        fun seconds(ms: Long): String = String.format(Locale.ROOT, "%.3f", ms / 1000.0)
    }
}

