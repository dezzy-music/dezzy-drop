// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.service

import androidx.media3.common.Player

internal fun keepsPlayingOnTaskRemoved(
    keepPlayingAfterSwipe: Boolean,
    playbackOngoing: Boolean,
    playWhenReady: Boolean,
    playbackState: Int,
    hasMedia: Boolean,
): Boolean =
    keepPlayingAfterSwipe &&
        playbackOngoing &&
        hasMedia &&
        playWhenReady &&
        playbackState != Player.STATE_IDLE &&
        playbackState != Player.STATE_ENDED

internal fun Player.keepsPlayingOnTaskRemoved(
    keepPlayingAfterSwipe: Boolean,
    playbackOngoing: Boolean,
): Boolean =
    keepsPlayingOnTaskRemoved(
        keepPlayingAfterSwipe = keepPlayingAfterSwipe,
        playbackOngoing = playbackOngoing,
        playWhenReady = playWhenReady,
        playbackState = playbackState,
        hasMedia = mediaItemCount > 0,
    )

private val sideTaskRoots = emptySet<String>()

internal fun isSideTaskRemoval(rootClassName: String?): Boolean = rootClassName in sideTaskRoots
