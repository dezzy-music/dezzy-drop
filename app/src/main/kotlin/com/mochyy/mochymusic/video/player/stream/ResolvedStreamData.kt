// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.player.stream

import com.mochyy.mochymusic.video.data.model.Video
import com.mochyy.mochymusic.video.innertube.models.response.PlayerResponse
import com.mochyy.mochymusic.video.player.stream.model.AudioStream
import com.mochyy.mochymusic.video.player.stream.model.StreamType
import com.mochyy.mochymusic.video.player.stream.model.VideoStream

/**
 * Everything resolving one video's streams produced: enough to start playback, build a preloaded
 * media source, or fill in the player state, without going back to the network.
 */
internal data class ResolvedStreamData(
    val enrichedVideo: Video,
    val videoStream: VideoStream?,
    val audioStream: AudioStream?,
    val videoStreams: List<VideoStream>,
    val audioStreams: List<AudioStream>,
    val subtitles: List<ResolvedCaption>,
    val durationSeconds: Long,
    val dashManifestUrl: String?,
    val streamType: StreamType?,
    val preferredCodec: String,
    val itVideoFormats: List<PlayerResponse.StreamingData.Format>,
    val itAudioFormats: List<PlayerResponse.StreamingData.Format>,
    val extraction: InnerTubeVideoStreamExtractor.VideoExtractionResult? = null,
)
