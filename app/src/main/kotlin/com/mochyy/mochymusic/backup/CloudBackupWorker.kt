// CloudBackupWorker.kt

package com.mochyy.mochymusic.backup

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.mochyy.mochymusic.MainActivity
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.constants.CloudBackupAutoKey
import com.mochyy.mochymusic.constants.CloudBackupDownloadsKey
import com.mochyy.mochymusic.constants.CloudBackupEveryMinutesKey
import com.mochyy.mochymusic.constants.CloudBackupWifiChargingKey
import com.mochyy.mochymusic.di.CloudBackupEntryPoint
import com.mochyy.mochymusic.ui.screens.settings.storage.formatSize
import com.mochyy.mochymusic.utils.AppIcons
import com.mochyy.mochymusic.utils.dataStore
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit

/** the automatic + manual backup & downloads restore worker; runs in foreground for large transfers even when closed */
class CloudBackupWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    private var lastNotificationAt = 0L

    override suspend fun doWork(): Result {
        val manager = EntryPointAccessors.fromApplication(applicationContext, CloudBackupEntryPoint::class.java).cloudBackupManager()
        val mode = inputData.getString(ModeInput) ?: ModeScheduled
        val prefs = applicationContext.dataStore.data.first()

        if (mode == ModeRestoreDownloads) {
            runCatching { setForeground(buildForeground(applicationContext.getString(R.string.backup_downloads_notif_download), null, 0, 0)) }
            val stagedSongs = manager.restoreDownloads { step ->
                if (step is CloudBackupStep.DownloadingDownloads) {
                    notifyThrottled(
                        title = applicationContext.getString(R.string.backup_downloads_notif_download),
                        text = applicationContext.getString(R.string.backup_downloads_progress, step.doneFiles, step.totalFiles),
                        done = step.doneBytes,
                        total = step.totalBytes,
                    )
                }
            }
            if (stagedSongs) postRestartNotice()
            return Result.success()
        }

        if (mode == ModeManual) {
            runCatching { setForeground(buildForeground(applicationContext.getString(R.string.backup_now), null, 0, 0)) }
            return when (manager.backUpNow { step -> updateProgressNotification(step) }) {
                BackupOutcome.Retry -> if (runAttemptCount < MaxRetries) Result.retry() else Result.success()
                BackupOutcome.Done, BackupOutcome.Skipped, BackupOutcome.Stopped -> Result.success()
            }
        }

        val on = prefs[CloudBackupAutoKey] ?: false
        val everyMinutes = prefs[CloudBackupEveryMinutesKey] ?: CloudBackupSchedule.DefaultEveryMinutes
        val wifiCharging = prefs[CloudBackupWifiChargingKey] ?: true
        // a restore can bring other settings than the ones this run was scheduled with, so it puts the schedule right itself
        if (!on ||
            everyMinutes != inputData.getInt(EveryMinutesInput, everyMinutes) ||
            wifiCharging != inputData.getBoolean(WifiChargingInput, wifiCharging)
        ) {
            CloudBackupSchedule.apply(applicationContext, on, everyMinutes, wifiCharging)
            if (!on) return Result.success()
        }
        if (prefs[CloudBackupDownloadsKey] == true) {
            runCatching { setForeground(buildForeground(applicationContext.getString(R.string.backup_downloads_notif_upload), null, 0, 0)) }
        }
        val outcome = manager.backUpOnSchedule { step -> updateProgressNotification(step) }
        runCatching { EntryPointAccessors.fromApplication(applicationContext, CloudBackupEntryPoint::class.java).phoneLinkHost().catchUpFromCloud() }
        return when (outcome) {
            BackupOutcome.Retry -> if (runAttemptCount < MaxRetries) Result.retry() else Result.success()
            // signed out or nothing to do: the next run comes around on its own, after the user signs in again
            BackupOutcome.Done, BackupOutcome.Skipped, BackupOutcome.Stopped -> Result.success()
        }
    }

    private fun updateProgressNotification(step: CloudBackupStep) {
        when (step) {
            is CloudBackupStep.UploadingDownloads -> notifyThrottled(
                title = applicationContext.getString(R.string.backup_downloads_notif_upload),
                text = "${formatSize(step.doneBytes)} / ${formatSize(step.totalBytes)} · ${
                    applicationContext.getString(R.string.backup_downloads_progress, step.doneFiles, step.totalFiles)
                }",
                done = step.doneBytes,
                total = step.totalBytes,
            )
            is CloudBackupStep.Uploading -> notifyThrottled(
                title = applicationContext.getString(R.string.backup_now),
                text = applicationContext.getString(R.string.backup_uploading, (step.progress * 100).toInt().coerceIn(0, 100)),
                done = (step.progress * 100).toLong(),
                total = 100L,
            )
            else -> Unit
        }
    }

    private fun notifyThrottled(title: String, text: String, done: Long, total: Long) {
        val now = System.currentTimeMillis()
        if (now - lastNotificationAt < 500 && done < total) return
        lastNotificationAt = now
        val max = 1_000
        val progress = if (total > 0L) ((done * max) / total).toInt().coerceIn(0, max) else 0
        CoroutineScope(Dispatchers.Main.immediate).launch {
            runCatching { setForeground(buildForeground(title, text, progress, max)) }
        }
    }

    private fun buildForeground(title: String, text: String?, progress: Int, max: Int): ForegroundInfo {
        ensureChannel()
        val builder = NotificationCompat.Builder(applicationContext, NotificationChannelId)
            .setContentTitle(title)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
        if (!text.isNullOrBlank()) builder.setContentText(text)
        if (max > 0) builder.setProgress(max, progress, false) else builder.setProgress(0, 0, true)
        val notification = AppIcons.applySmallIcon(builder, applicationContext).build()
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(NotificationId, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(NotificationId, notification)
        }
    }

    private fun postRestartNotice() {
        ensureChannel()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(applicationContext, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val intent = Intent(applicationContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pending = PendingIntent.getActivity(
            applicationContext,
            RestartNoticeId,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val builder = NotificationCompat.Builder(applicationContext, NotificationChannelId)
            .setContentTitle(applicationContext.getString(R.string.backup_downloads_notif_download))
            .setContentText(applicationContext.getString(R.string.backup_downloads_notif_restart))
            .setContentIntent(pending)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
        val nm = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        nm.notify(RestartNoticeId, AppIcons.applySmallIcon(builder, applicationContext).build())
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        nm.createNotificationChannel(
            NotificationChannel(
                NotificationChannelId,
                applicationContext.getString(R.string.backup_downloads_notif_channel),
                NotificationManager.IMPORTANCE_LOW,
            ),
        )
    }

    internal companion object {
        const val EveryMinutesInput = "everyMinutes"
        const val WifiChargingInput = "wifiCharging"
        const val ModeInput = "mode"
        const val ModeScheduled = "scheduled"
        const val ModeManual = "manual"
        const val ModeRestoreDownloads = "restore_downloads"
        const val MaxRetries = 3
        private const val NotificationChannelId = "cloud_backup_downloads"
        private const val NotificationId = 4812
        private const val RestartNoticeId = 4813
    }
}

/** turns the backup page's switch and slider into a workmanager schedule and one-off foreground jobs */
object CloudBackupSchedule {
    private const val WorkName = "cloud_backup"
    private const val ManualWorkName = "cloud_backup_manual"
    private const val RestoreDownloadsWorkName = "cloud_backup_restore_downloads"

    const val DefaultEveryMinutes = 24 * 60
    const val DefaultKeep = 5

    // 30 minutes up to a week, the steps the "how often" slider snaps to
    val EveryMinutesSteps = listOf(30, 60, 3 * 60, 6 * 60, 12 * 60, 24 * 60, 3 * 24 * 60, 7 * 24 * 60)
    val KeepSteps = (1..10).toList()

    /** on starts or moves the schedule (the next run keeps its place where it can), off stops it */
    fun apply(context: Context, on: Boolean, everyMinutes: Int, wifiCharging: Boolean = true) {
        val work = WorkManager.getInstance(context)
        if (!on) {
            work.cancelUniqueWork(WorkName)
            return
        }
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(if (wifiCharging) NetworkType.UNMETERED else NetworkType.CONNECTED)
            .apply {
                if (wifiCharging) setRequiresCharging(true) else setRequiresBatteryNotLow(true)
            }
            .build()
        val request = PeriodicWorkRequestBuilder<CloudBackupWorker>(everyMinutes.toLong(), TimeUnit.MINUTES)
            .setConstraints(constraints)
            .setInputData(
                workDataOf(
                    CloudBackupWorker.EveryMinutesInput to everyMinutes,
                    CloudBackupWorker.WifiChargingInput to wifiCharging,
                    CloudBackupWorker.ModeInput to CloudBackupWorker.ModeScheduled,
                ),
            )
            .build()
        work.enqueueUniquePeriodicWork(WorkName, ExistingPeriodicWorkPolicy.UPDATE, request)
    }

    /** runs the same foreground worker once when the user taps "Back up now" */
    fun enqueueBackUpNow(context: Context) {
        val request = OneTimeWorkRequestBuilder<CloudBackupWorker>()
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setInputData(workDataOf(CloudBackupWorker.ModeInput to CloudBackupWorker.ModeManual))
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(ManualWorkName, ExistingWorkPolicy.KEEP, request)
    }

    /** restores backed-up songs and videos from WebDAV in a foreground worker */
    fun enqueueRestoreDownloads(context: Context) {
        val request = OneTimeWorkRequestBuilder<CloudBackupWorker>()
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setInputData(workDataOf(CloudBackupWorker.ModeInput to CloudBackupWorker.ModeRestoreDownloads))
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(RestoreDownloadsWorkName, ExistingWorkPolicy.KEEP, request)
    }
}
