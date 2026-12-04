// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.notification

import android.content.Context
import com.mochyy.mochymusic.video.data.local.LocalDataManager
import com.mochyy.mochymusic.video.data.model.Video

object UpcomingVideoReminderWorker {
    fun restore(context: Context, reminder: UpcomingReminder) = Unit
}

object WellbeingAlarms {
    fun arm(context: Context, settings: LocalDataManager) = Unit
    fun cancel(context: Context) = Unit
}

object NotificationHelper {
    fun cancelProfileNotifications(context: Context) = Unit
    fun showBackupNotification(context: Context, title: String, text: String) = Unit
    fun hasNotificationPermission(context: Context): Boolean = false
    fun cancelImportNotification(context: Context) = Unit
    fun showImportComplete(context: Context, title: String = "", iconRes: Int = 0, message: String = "") = Unit
    fun showImportProgress(context: Context, title: String = "", current: Int = 0, total: Int = 0) = Unit
}

object AutoBackupWorker {
    fun applySchedule(context: Context) = Unit
}

@javax.inject.Singleton
class SubscriptionInbox
    @javax.inject.Inject
    constructor() {
        suspend fun onNewUploads(videos: List<Video>) = Unit
        suspend fun notifyNewUploads(videos: List<Video>) = Unit
        suspend fun record(vararg args: Any?) = Unit
    }
