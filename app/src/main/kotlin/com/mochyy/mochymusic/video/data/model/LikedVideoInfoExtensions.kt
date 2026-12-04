// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.data.model

import com.mochyy.mochymusic.video.data.local.LikedVideoInfo

internal fun LikedVideoInfo.toVideo(): Video =
    Video(
        id = videoId,
        title = title,
        channelName = channelName,
        channelId = channelId.orEmpty(),
        thumbnailUrl = thumbnail,
        duration = durationSeconds,
        viewCount = 0L,
        uploadDate = "",
    )
