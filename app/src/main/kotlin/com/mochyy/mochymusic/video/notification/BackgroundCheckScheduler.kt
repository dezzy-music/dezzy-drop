// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.notification

import android.content.Context
import com.mochyy.mochymusic.BuildConfig
import com.mochyy.mochymusic.video.data.local.PlayerPreferences
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.collectIndexed
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/**
 * Keeps the periodic background checks in step with the notification and automatic download
 * switches, wherever they are changed (settings, onboarding, a restored backup). A check nothing
 * wants is cancelled, so Flow is never woken for a result it would throw away.
 */
internal object BackgroundCheckScheduler {
    fun alertsWanted(
        notificationsEnabled: Boolean,
        newVideosEnabled: Boolean,
    ): Boolean = notificationsEnabled && newVideosEnabled

    fun autoDownloadWanted(
        enabled: Boolean,
        channels: Set<String>,
    ): Boolean = enabled && channels.isNotEmpty()

    /** The subscription check runs for new video alerts, for automatic channel downloads, or both. */
    fun subscriptionCheckWanted(
        alertsWanted: Boolean,
        autoDownloadWanted: Boolean,
    ): Boolean = alertsWanted || autoDownloadWanted

    fun updateCheckWanted(
        notificationsEnabled: Boolean,
        updatesEnabled: Boolean,
    ): Boolean = notificationsEnabled && updatesEnabled

    /**
     * Runs for the life of the process. The first value only confirms the schedule a previous
     * process left (KEEP, so its timer is not reset); later changes replace it.
     */
    suspend fun follow(
        context: Context,
        preferences: PlayerPreferences,
    ) = coroutineScope {
        launch {
            combine(
                preferences.notificationsEnabled,
                preferences.notifNewVideosEnabled,
                preferences.subscriptionCheckIntervalMinutes,
                preferences.channelAutoDownloadEnabled,
                preferences.autoDownloadChannels,
            ) { enabled, newVideos, minutes, autoEnabled, autoChannels ->
                val wanted = subscriptionCheckWanted(alertsWanted(enabled, newVideos), autoDownloadWanted(autoEnabled, autoChannels))
                if (wanted) minutes else null
            }.distinctUntilChanged()
                .collectIndexed { index, minutes ->
                    if (minutes == null) {
                        SubscriptionCheckWorker.cancelScheduledChecks(context)
                    } else {
                        SubscriptionCheckWorker.schedulePeriodicCheck(context, minutes.toLong(), reschedule = index > 0)
                    }
                }
        }
    }
}
