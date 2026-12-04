// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.data.video

import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import com.mochyy.mochymusic.video.innertube.models.response.PlayerResponse.StreamingData.Format
import com.mochyy.mochymusic.video.player.quality.VideoDecoderSupport
import com.mochyy.mochymusic.video.player.stream.VideoCodecUtils

/**
 * Whether this device plays a video format smoothly: the test playback's Auto uses. A download is
 * kept to formats that pass unless the user picks one that doesn't.
 */
@OptIn(UnstableApi::class)
internal fun Format.playsSmoothlyHere(): Boolean =
    VideoDecoderSupport.canDecode(
        codecs = VideoCodecUtils.codecStringFromMimeType(mimeType).ifEmpty { null },
        width = width ?: 0,
        height = height ?: 0,
        fps = fps ?: 0,
    )
