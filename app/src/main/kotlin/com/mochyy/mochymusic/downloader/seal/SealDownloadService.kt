// Ported from Seal (github.com/JunkFood02/Seal), GPL-3.0, adapted for Dezzy.
// Improvements marked "Seal Plus" are adapted from Seal Plus (github.com/MaheshTechnicals/Sealplus), GPL-3.0.
// Seal's DownloadService: a foreground service that keeps the process alive while tasks are running and
// shows one progress notification. It stops itself when nothing is active.
package com.mochyy.mochymusic.downloader.seal

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.mochyy.mochymusic.MainActivity
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.utils.AppIcons
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class SealDownloadService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var watcher: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        SealDownloader.init(this)
        if (intent?.action == ACTION_CANCEL_ALL) SealDownloader.cancelAll()
        // A foreground service has to show its notification within seconds of being started.
        show(SealDownloader.items.value)
        if (watcher == null) {
            watcher = scope.launch {
                SealDownloader.items.collect { list ->
                    if (list.none { it.state.active }) {
                        stopForeground(STOP_FOREGROUND_REMOVE)
                        stopSelf()
                    } else {
                        show(list)
                        // Seal Plus: too many updates per second make the system stutter; only the newest state counts.
                        delay(750)
                    }
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun show(list: List<SealItem>) {
        val active = list.filter { it.state.active }
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, getString(R.string.seal_downloads), NotificationManager.IMPORTANCE_LOW),
        )
        val running = active.mapNotNull { (it.state as? SealState.Running) }
        val average = if (running.isEmpty()) -1f else running.map { it.progress.coerceAtLeast(0f) }.average().toFloat()
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val cancel = PendingIntent.getService(
            this, 1, Intent(this, SealDownloadService::class.java).setAction(ACTION_CANCEL_ALL),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val title = if (active.size == 1) active.first().title else getString(R.string.seal_notification_count, active.size)
        val notification = AppIcons.applySmallIcon(NotificationCompat.Builder(this, CHANNEL), this)
            .setContentTitle(title)
            .setContentText((running.firstOrNull()?.detail).orEmpty())
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(100, (average * 100).toInt(), average < 0f)
            .addAction(0, getString(R.string.seal_cancel), cancel)
            .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    /** Android 15 gives this kind of service six hours a day; what is left can be resumed later. */
    override fun onTimeout(startId: Int, fgsType: Int) {
        SealDownloader.cancelAll()
        stopSelf()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private companion object {
        const val CHANNEL = "seal-download"
        const val NOTIFICATION_ID = 0x5EA1
        const val ACTION_CANCEL_ALL = "com.mochyy.mochymusic.downloader.seal.CANCEL_ALL"
    }
}
