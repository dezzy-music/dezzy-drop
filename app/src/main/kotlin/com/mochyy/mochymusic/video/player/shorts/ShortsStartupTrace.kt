// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.player.shorts

object ShortsStartupTrace {
    fun mark(event: String, detail: String? = null) = Unit
    fun onRequested(videoId: String) = Unit
    fun onStreamsResolved(videoId: String, cached: Boolean = false, strategy: String? = null) = Unit
}
