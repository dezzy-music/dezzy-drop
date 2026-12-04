// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.player

import android.content.Context
import androidx.media3.common.PriorityTaskManager

object PlaybackPriority {
    val tasks: PriorityTaskManager? = null
}

object PlaybackShutdown {
    suspend fun stopForSwitch(context: Context) = Unit
}

object PlaybackStartupPolicy {
    fun shouldPreload(): Boolean = false
    fun shouldDelaySecondaryContent(
        isPlaybackLoading: Boolean,
        currentVideoId: String?,
        requestedVideoId: String,
    ): Boolean = false
}
