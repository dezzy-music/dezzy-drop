// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.player.stream

import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import com.mochyy.mochymusic.video.data.local.VideoQuality
import com.mochyy.mochymusic.video.innertube.models.response.PlayerResponse
import com.mochyy.mochymusic.video.player.quality.VideoDecoderSupport
import com.mochyy.mochymusic.video.player.stream.model.AudioStream
import com.mochyy.mochymusic.video.player.stream.model.VideoStream

object MergedPlaybackAssembly {
    /**
     * Re-picks the streams for [quality] from a result that is already on screen, over the InnerTube
     * formats the screen kept from the load.
     */
    @OptIn(UnstableApi::class)
    fun selectQualityStreams(
        innerTubeVideoFormats: List<PlayerResponse.StreamingData.Format>,
        innerTubeAudioFormats: List<PlayerResponse.StreamingData.Format>,
        quality: VideoQuality,
        preferredAudioLanguage: String,
        preferredCodecKey: String,
    ): Pair<VideoStream?, AudioStream?> {
        val innerTubeVideoStreams = InnerTubeStreamBridge.convertVideoFormats(innerTubeVideoFormats)
        val innerTubeAudioStreams = InnerTubeStreamBridge.convertAudioFormats(innerTubeAudioFormats)
        return ServicePlaybackStreamSelector.selectStreams(
            videoCandidates = innerTubeVideoStreams,
            audioCandidatesAll = innerTubeAudioStreams,
            preferredQuality = quality,
            preferredAudioLanguage = preferredAudioLanguage,
            preferredCodecKey = preferredCodecKey,
            offered = VideoDecoderSupport::offers,
        )
    }
}
