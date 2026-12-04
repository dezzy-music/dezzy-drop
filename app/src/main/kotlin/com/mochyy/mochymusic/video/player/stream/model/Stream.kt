// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.player.stream.model

data class ItagInfo(
    val id: Int = 0,
    val initEnd: Int = 0,
    val indexStart: Int = 0,
    val indexEnd: Int = 0,
)

sealed class Stream {
    abstract val url: String?
    abstract val itag: Int
    abstract val mimeType: String?
    abstract val bitrate: Int
    open val averageBitrate: Int get() = bitrate
    open val content: String? get() = url
    open val itagItem: ItagInfo? get() = null

    data class VideoStream(
        override val url: String? = null,
        override val itag: Int = 0,
        override val mimeType: String? = null,
        override val bitrate: Int = 0,
        val width: Int = 0,
        val height: Int = 0,
        val fps: Int = 30,
        val isVideoOnly: Boolean = false,
        val qualityLabel: String = "",
        val codec: String? = null,
    ) : Stream()

    data class AudioStream(
        override val url: String? = null,
        override val itag: Int = 0,
        override val mimeType: String? = null,
        override val bitrate: Int = 0,
        val codec: String? = null,
        val audioTrackId: String? = null,
        val isOriginal: Boolean = true,
        val audioTrack: String? = null,
    ) : Stream()
}
