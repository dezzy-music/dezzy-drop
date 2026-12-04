// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.notification

import kotlinx.serialization.Serializable

@Serializable
data class UpcomingReminder(
    val videoId: String = "",
    val title: String = "",
    val channelName: String = "",
    val releaseTimeMs: Long = 0L,
)
