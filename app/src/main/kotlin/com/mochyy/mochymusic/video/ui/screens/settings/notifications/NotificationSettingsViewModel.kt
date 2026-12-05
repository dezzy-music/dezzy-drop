// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.ui.screens.settings.notifications

import android.content.Context
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import com.mochyy.mochymusic.video.data.local.InboxSource
import com.mochyy.mochymusic.video.data.local.PlayerPreferences
import com.mochyy.mochymusic.video.notification.BackgroundWorkPolicy
import com.mochyy.mochymusic.video.notification.SubscriptionCheckWorker
import com.mochyy.mochymusic.video.ui.screens.settings.SettingsViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject

@HiltViewModel
class NotificationSettingsViewModel
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val preferences: PlayerPreferences,
    ) : SettingsViewModel() {
        val enabled = preferences.notificationsEnabled.asState(true)
        val newVideos = preferences.notifNewVideosEnabled.asState(true)
        val shorts = preferences.notifShortsEnabled.asState(true)
        val downloads = preferences.notifDownloadsEnabled.asState(true)
        val reminders = preferences.notifRemindersEnabled.asState(true)
        val updates = preferences.notifUpdatesEnabled.asState(true)
        val updatePageOnLaunch = preferences.updatePageOnLaunch.asState(true)
        val general = preferences.notifGeneralEnabled.asState(true)
        val inboxSource = preferences.inboxSource.asState(InboxSource.ALL)
        val intervalMinutes = preferences.subscriptionCheckIntervalMinutes.asState(DEFAULT_INTERVAL_MINUTES)

        private val _backgroundAllowed = MutableStateFlow(BackgroundWorkPolicy.isBackgroundWorkUnrestricted(context))
        val backgroundAllowed: StateFlow<Boolean> = _backgroundAllowed.asStateFlow()

        /** Re-reads the battery exemption; a newly granted one runs the check the restriction held back. */
        fun refreshBackgroundWork() {
            val allowed = BackgroundWorkPolicy.isBackgroundWorkUnrestricted(context)
            if (allowed && !_backgroundAllowed.value) SubscriptionCheckWorker.runImmediateCheck(context)
            _backgroundAllowed.value = allowed
        }

        fun setEnabled(value: Boolean) = write { preferences.setNotificationsEnabled(value) }

        fun setInterval(minutes: Int) = write { preferences.setSubscriptionCheckIntervalMinutes(minutes) }

        fun setNewVideos(value: Boolean) = write { preferences.setNotifNewVideosEnabled(value) }

        fun setInboxSource(source: InboxSource) = write { preferences.setInboxSource(source) }

        fun setShorts(value: Boolean) = write { preferences.setNotifShortsEnabled(value) }

        fun setDownloads(value: Boolean) = write { preferences.setNotifDownloadsEnabled(value) }

        fun setReminders(value: Boolean) = write { preferences.setNotifRemindersEnabled(value) }

        fun setUpdates(value: Boolean) = write { preferences.setNotifUpdatesEnabled(value) }

        fun setUpdatePageOnLaunch(value: Boolean) = write { preferences.setUpdatePageOnLaunch(value) }

        fun setGeneral(value: Boolean) = write { preferences.setNotifGeneralEnabled(value) }

        companion object {
            const val DEFAULT_INTERVAL_MINUTES = 360
        }
    }
