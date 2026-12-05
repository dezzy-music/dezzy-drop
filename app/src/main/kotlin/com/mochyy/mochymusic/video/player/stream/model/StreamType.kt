// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.player.stream.model

/** What the player response says the video is: `videoDetails.isLive` and `isLiveContent` read together. */
enum class StreamType {
    VIDEO_STREAM,
    LIVE_STREAM,
    POST_LIVE_STREAM,
}
