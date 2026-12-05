// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.notification

internal object SubscriptionNotificationPolicy {
    fun shouldAnnounce(
        videoId: String,
        reelVideoIds: Set<String>,
        announceReelsInFeed: Boolean,
        notifyShorts: Boolean,
    ): Boolean {
        if (videoId !in reelVideoIds) return true
        return announceReelsInFeed && notifyShorts
    }
}
