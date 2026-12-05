// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.ui.screens.player

import com.mochyy.mochymusic.video.data.local.PlayerPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Saves a speed the viewer picked on the player, from the speed sheet or a speed swipe, everywhere the
 * settings keep one: the remembered speed and the channel's own speed.
 */
internal fun CoroutineScope.saveChosenPlaybackSpeed(
    playerPreferences: PlayerPreferences,
    speed: Float,
    rememberPlaybackSpeed: Boolean,
    channelId: String?,
) {
    launch {
        if (rememberPlaybackSpeed) playerPreferences.setPlaybackSpeed(speed)
        if (!channelId.isNullOrBlank() && playerPreferences.speedPerChannel.first()) {
            playerPreferences.setChannelPlaybackSpeed(channelId, speed)
        }
    }
}
