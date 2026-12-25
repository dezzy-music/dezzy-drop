// RemoteRenderer.kt

package com.mochyy.mochymusic.cast

import kotlinx.coroutines.flow.StateFlow

/** the song as a receiver gets it */
data class RemoteMedia(
    val url: String,
    val mimeType: String,
    val title: String,
    val artist: String,
    val album: String?,
    val artworkUrl: String?,
    val durationMs: Long,
    val contentLength: Long = -1L,
    val dlnaFeatures: String = CastMediaProxy.DefaultDlnaFeatures,
    val loadId: Long = 0L,
    val autoplay: Boolean = true,
    /** what kind of thing this is to the receiver: BUFFERED for a song or a film, LIVE for a radio station */
    val streamType: String = "BUFFERED",
    /** always sent, since a receiver keeps the speed of the last thing it played (1.5x for a podcast) */
    val playbackRate: Double = 1.0,
    /** extra data for the receiver's own page, as json text (the chromecast LOAD's customData) */
    val customData: String? = null,
    val subtitles: List<RemoteSubtitle> = emptyList(),
    /** for hls: the format of its segments, "fmp4" or "ts" (the tv needs it spelled out) */
    val hlsSegmentFormat: String? = null,
    val hlsVideoSegmentFormat: String? = null,
    val extendedLoadTimeout: Boolean = false,
)

/** a subtitle file the receiver shows with the picture, a webvtt one by default */
data class RemoteSubtitle(
    val url: String,
    val language: String,
    val name: String,
    val mimeType: String = "text/vtt",
)

/** a cast receiver mochy drives itself, without google play services: a chromecast or a dlna renderer */
interface RemoteRenderer {
    val state: StateFlow<RemoteState>

    /** opens the connection; throws when the receiver can't be reached */
    suspend fun connect()

    suspend fun load(media: RemoteMedia, startMs: Long)
    suspend fun play()
    suspend fun pause()
    suspend fun seek(positionMs: Long)
    suspend fun setVolume(volume: Float)

    /** True for receivers without readable/absolute volume (Roku ECP VolumeUp/VolumeDown/VolumeMute). */
    val supportsRelativeVolume: Boolean get() = false

    /** Steps volume up or down via relative receiver commands (Roku ECP). Returns false if unsupported/rejected. */
    suspend fun volumeStep(up: Boolean): Boolean = false

    /** Toggles mute via relative receiver commands (Roku ECP). Returns false if unsupported/rejected. */
    suspend fun toggleMute(): Boolean = false

    /** changes the speed of what plays (an audiobook at 1.5x) without loading it again; a receiver that can't do it ignores this */
    suspend fun setPlaybackRate(rate: Double) = Unit

    /** tells the receiver's own page something (only a Dezzy chromecast page listens); [key] names the latest message of its kind, which is sent again after a reconnection */
    suspend fun tvMessage(key: String, json: String) = Unit

    /** where it is right now, moved on from its last report while it plays */
    fun positionNow(): Long

    /** lets go of the receiver, stopping what it plays unless it was lost or taken over (stopping then could stop someone else's) */
    suspend fun close(stopPlayback: Boolean = true)
}

internal fun RemoteRenderer.deviceFormatProfile(): DeviceFormatProfile =
    when (this) {
        is ChromecastRenderer -> CastDeviceFormat.profileFor(CastDeviceKind.CHROMECAST)
        is RokuRenderer -> CastDeviceFormat.profileFor(CastDeviceKind.ROKU, capabilities)
        is DlnaRenderer -> CastDeviceFormat.profileFor(CastDeviceKind.DLNA)
        is ComputerRenderer -> ComputerCast.profile(formats)
        else -> CastDeviceFormat.profileFor(CastDeviceKind.DLNA)
    }
