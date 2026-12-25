package com.mochyy.mochymusic.playback

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkManager
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.podcast.PodcastNetwork
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.File

internal enum class SpokenDownloadResult { Complete, Retry, Unavailable }

internal suspend fun downloadSpokenAudio(
    url: String, temporary: File, canTransfer: () -> Boolean,
): SpokenDownloadResult = PodcastNetwork.request(url).use responseBlock@ { response ->
    if (!response.isSuccessful) {
        return@responseBlock if (response.code >= 500 || response.code == 429) {
            SpokenDownloadResult.Retry
        } else SpokenDownloadResult.Unavailable
    }
    val job = currentCoroutineContext()
    val body = response.body
    var written = 0L
    body.byteStream().use { input ->
        temporary.outputStream().buffered().use { output ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                job.ensureActive()
                val count = input.read(buffer)
                if (count < 0) break
                if (!canTransfer()) return@responseBlock SpokenDownloadResult.Retry
                output.write(buffer, 0, count)
                written += count
            }
        }
    }
    if (body.contentLength() >= 0 && written != body.contentLength()) SpokenDownloadResult.Retry else SpokenDownloadResult.Complete
}

internal fun Context.spokenAudioOnWifi(): Boolean {
    val manager = getSystemService(ConnectivityManager::class.java) ?: return false
    return manager.getNetworkCapabilities(manager.activeNetwork)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
}

internal fun CoroutineWorker.spokenDownloadNotification(
    channel: String, channelLabel: Int, statusLabel: Int, title: String, cancelLabel: Int, notificationOffset: Int,
): ForegroundInfo {
    val context = applicationContext
    val manager = requireNotNull(context.getSystemService(NotificationManager::class.java))
    manager.createNotificationChannel(NotificationChannel(channel, context.getString(channelLabel),
        NotificationManager.IMPORTANCE_LOW))
    val notification = com.mochyy.mochymusic.utils.AppIcons.applySmallIcon(
        NotificationCompat.Builder(context, channel),
        context,
    )
        .setContentTitle(context.getString(statusLabel))
        .setContentText(title)
        .setProgress(0, 0, true)
        .setOngoing(true)
        .addAction(0, context.getString(cancelLabel), WorkManager.getInstance(context).createCancelPendingIntent(id))
        .build()
    val notificationId = (id.hashCode() and 0x3fffffff) + notificationOffset
    return if (Build.VERSION.SDK_INT >= 29) {
        ForegroundInfo(notificationId, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
    } else ForegroundInfo(notificationId, notification)
}
