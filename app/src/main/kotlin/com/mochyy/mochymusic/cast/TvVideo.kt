// TvVideo.kt

package com.mochyy.mochymusic.cast

import com.mochyy.mochymusic.module.catalog.BackendVideoFormat
import com.mochyy.mochymusic.module.catalog.BackendVideoStreams
import com.mochyy.mochymusic.ui.player.video.VideoDash
import com.mochyy.mochymusic.utils.VideoTrack

/** The official video as the tv's player takes it: one h.264 picture and one aac sound, each its own file (docs: design/transmitir-pruebas.md). */
internal object TvVideo {
    class Pick(val video: VideoTrack, val sound: VideoDash.Sound, val soundUrl: String, val soundLength: Long?, val durationMs: Long)

    private val CodecsPattern = Regex("codecs=\"([^\"]+)\"")

    // a first-generation chromecast plays 1080p at 30 frames; 60 frames, vp9, av1 and anything above 1080p fail or stutter on it
    private const val MaxShortSide = 1080
    private const val MaxLongSide = 1920
    private const val MaxFps = 30

    /**
     * Picks from the raw formats, not from the phone-filtered tracks, since what plays is the tv's decoder, not the phone's.
     * Falls down in quality until a picture has both ranges; null when no picture or no sound qualifies.
     */
    fun choose(
        streams: BackendVideoStreams,
        maxLongSide: Int = MaxLongSide,
        maxShortSide: Int = MaxShortSide,
        maxFps: Int = MaxFps,
    ): Pick? {
        val picture = streams.formats
            .filter { !it.isAudioOnly && it.fitsTv(maxLongSide, maxShortSide, maxFps) }
            .maxWithOrNull(compareBy<BackendVideoFormat>({ minOf(it.width, it.height) }, { it.bitrate })) ?: return null
        val sound = (listOfNotNull(streams.audioFormat) + streams.formats.filter { it.isAudioOnly })
            .filter { it.isAac() }
            .let { all -> all.firstOrNull { it.itag == StereoAacItag } ?: all.minByOrNull { it.bitrate } } ?: return null
        val init = picture.initRange() ?: return null
        val index = picture.indexRange() ?: return null
        val soundInit = sound.initRange() ?: return null
        val soundIndex = sound.indexRange() ?: return null
        val duration = picture.durationMs?.takeIf { it > 0L } ?: sound.durationMs?.takeIf { it > 0L } ?: 0L
        return Pick(
            video = VideoTrack(
                itag = picture.itag,
                url = picture.url,
                mimeType = "video/mp4",
                codecs = picture.codecs(),
                width = picture.width,
                height = picture.height,
                fps = picture.fps ?: 30,
                bitrate = picture.bitrate,
                initRange = init,
                indexRange = index,
                contentLength = picture.contentLength,
            ),
            sound = VideoDash.Sound(sound.itag, sound.codecs(), sound.bitrate.coerceAtLeast(1), soundInit, soundIndex),
            soundUrl = sound.url,
            soundLength = sound.contentLength,
            durationMs = duration,
        )
    }

    /** The best picture the tv's decoder takes, whether or not its ranges are known yet. */
    fun bestPicture(
        streams: BackendVideoStreams,
        maxLongSide: Int = MaxLongSide,
        maxShortSide: Int = MaxShortSide,
        maxFps: Int = MaxFps,
    ): BackendVideoFormat? = streams.formats
        .filter { !it.isAudioOnly && it.decodable(maxLongSide, maxShortSide, maxFps) && !it.mimeType.contains("mp4a") }
        .maxWithOrNull(compareBy({ minOf(it.width, it.height) }, { it.bitrate }))

    private fun BackendVideoFormat.codecs(): String = CodecsPattern.find(mimeType)?.groupValues?.get(1).orEmpty()

    private fun BackendVideoFormat.fitsTv(maxLongSide: Int, maxShortSide: Int, maxFps: Int): Boolean =
        decodable(maxLongSide, maxShortSide, maxFps) && initRange() != null && indexRange() != null

    private fun BackendVideoFormat.decodable(maxLongSide: Int, maxShortSide: Int, maxFps: Int): Boolean =
        url.isNotBlank() && codecs().startsWith("avc1") && width > 0 && height > 0 &&
            minOf(width, height) <= maxShortSide && maxOf(width, height) <= maxLongSide &&
            (fps ?: 30) <= maxFps

    // ac-3 and e-ac-3 report playing on this tv and come out silent, so only aac counts
    private fun BackendVideoFormat.isAac(): Boolean = url.isNotBlank() && codecs().startsWith("mp4a") && initRange() != null && indexRange() != null

    private fun BackendVideoFormat.initRange(): LongRange? = range(initRangeStart, initRangeEnd)
    private fun BackendVideoFormat.indexRange(): LongRange? = range(indexRangeStart, indexRangeEnd)

    private fun range(start: Long?, end: Long?): LongRange? =
        if (start != null && end != null && start >= 0L && end >= start) start..end else null

    // itag 140 is youtube's 128 kbps stereo aac
    const val StereoAacItag = 140
}
