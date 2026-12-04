// RecognitionForegroundService.kt

package com.mochyy.mochymusic.recognition

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.size.Size
import coil3.toBitmap
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.utils.AppIcons
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber
import javax.inject.Inject

// listens with the microphone while the app is closed (started from the quick settings button), shows the bubble and the notifications, then stops itself
@AndroidEntryPoint
class RecognitionForegroundService : Service() {
    @Inject
    lateinit var controller: RecognitionController

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var watching: Job? = null

    // which of the two listening notifications is up, so it is only redrawn when it changes
    private var shownSearching: Boolean? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == RecognizeIntents.ActionCancel) {
            controller.cancel()
            if (watching?.isActive != true) {
                ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
            return START_NOT_STICKY
        }
        val started = runCatching {
            ServiceCompat.startForeground(
                this,
                ListeningId,
                listeningNotification(searching = false),
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else 0,
            )
        }
        if (started.isFailure) {
            Timber.tag("Recognize").w(started.exceptionOrNull(), "couldn't start listening")
            stopSelf()
            return START_NOT_STICKY
        }
        controller.start()
        if (watching?.isActive != true) {
            shownSearching = null
            watching = scope.launch { watch() }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        // a system kill mid-listen must not leave the microphone recording with nothing on screen
        if (controller.isBusy) controller.cancel()
        scope.cancel()
        super.onDestroy()
    }

    private suspend fun watch() {
        val progress = scope.launch {
            controller.state.collect { ui ->
                when (ui) {
                    is RecognizeUi.Listening -> showProgress(searching = false)
                    RecognizeUi.Processing -> showProgress(searching = true)
                    else -> Unit
                }
            }
        }
        val last = controller.state.first { it !is RecognizeUi.Listening && it !is RecognizeUi.Processing }
        progress.cancel()
        finish(last)
    }

    private fun showProgress(searching: Boolean) {
        if (shownSearching == searching) return
        shownSearching = searching
        RecognizeBubble.show(this, if (searching) BubbleUi.Searching else BubbleUi.Listening) { controller.cancel() }
        post(ListeningId, listeningNotification(searching))
    }

    private suspend fun finish(last: RecognizeUi) {
        val cover = (last as? RecognizeUi.Found)?.let { loadCover(it.coverUrl) }
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        when (last) {
            is RecognizeUi.Found -> {
                RecognizeBubble.show(this, BubbleUi.Found(last.historyId, last.title, last.artist, last.coverUrl)) { controller.cancel() }
                post(ResultId, foundNotification(last, cover))
            }
            RecognizeUi.Idle -> RecognizeBubble.hide()
            RecognizeUi.NotFound -> message(R.string.recognize_not_found, retry = true)
            RecognizeUi.Offline -> message(R.string.recognize_offline, retry = true)
            RecognizeUi.NeedsPermission -> message(R.string.recognize_needs_permission, retry = false)
            is RecognizeUi.Error -> message(R.string.recognize_error, retry = true)
            else -> Unit
        }
        stopSelf()
    }

    private fun message(textRes: Int, retry: Boolean) {
        ensureChannels()
        val text = getString(textRes)
        RecognizeBubble.show(this, BubbleUi.Message(text)) { controller.cancel() }
        val builder = NotificationCompat.Builder(this, ResultChannelId)
            .setContentTitle(text)
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
        if (retry) {
            builder.addAction(0, getString(R.string.recognize_action_again), activity(RequestAgain, RecognizeIntents.again(this)))
        } else {
            builder.setContentIntent(activity(RequestOpen, RecognizeIntents.permission(this)))
        }
        post(ResultId, AppIcons.applySmallIcon(builder, this).build())
    }

    private fun foundNotification(found: RecognizeUi.Found, cover: Bitmap?): Notification {
        ensureChannels()
        val open = activity(RequestOpen, RecognizeIntents.open(this, found.historyId))
        val play = activity(
            RequestPlay,
            RecognizeIntents.play(this, controller.lastResult?.youtubeVideoId, "${found.title} ${found.artist}"),
        )
        val builder = NotificationCompat.Builder(this, ResultChannelId)
            .setContentTitle(found.title)
            .setContentText(found.artist)
            .setContentIntent(open)
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .addAction(0, getString(R.string.recognize_action_open), open)
            .addAction(0, getString(R.string.recognize_action_play), play)
            .addAction(0, getString(R.string.recognize_action_again), activity(RequestAgain, RecognizeIntents.again(this)))
        if (cover != null) builder.setLargeIcon(cover)
        return AppIcons.applySmallIcon(builder, this).build()
    }

    private fun listeningNotification(searching: Boolean): Notification {
        ensureChannels()
        val cancel = PendingIntent.getService(
            this,
            RequestCancel,
            RecognizeIntents.cancelService(this),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val builder = NotificationCompat.Builder(this, ListeningChannelId)
            .setContentTitle(getString(if (searching) R.string.recognize_searching else R.string.recognize_listening))
            .setContentText(getString(R.string.recognize_listening_hint))
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .addAction(0, getString(R.string.recognize_action_cancel), cancel)
        return AppIcons.applySmallIcon(builder, this).build()
    }

    private fun activity(request: Int, intent: Intent): PendingIntent =
        PendingIntent.getActivity(this, request, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    private fun ensureChannels() {
        val manager = NotificationManagerCompat.from(this)
        manager.createNotificationChannel(
            NotificationChannelCompat.Builder(ListeningChannelId, NotificationManagerCompat.IMPORTANCE_LOW)
                .setName(getString(R.string.recognize_channel_listening))
                .setShowBadge(false)
                .build(),
        )
        manager.createNotificationChannel(
            NotificationChannelCompat.Builder(ResultChannelId, NotificationManagerCompat.IMPORTANCE_DEFAULT)
                .setName(getString(R.string.recognize_channel_result))
                .build(),
        )
    }

    // without the notification permission this does nothing; the bubble still works
    private fun post(id: Int, notification: Notification) {
        NotificationManagerCompat.from(this).runCatching { notify(id, notification) }
    }

    private suspend fun loadCover(url: String?): Bitmap? {
        if (url.isNullOrBlank()) return null
        return withTimeoutOrNull(3_000) {
            withContext(Dispatchers.IO) {
                runCatching {
                    val request = ImageRequest.Builder(this@RecognitionForegroundService)
                        .data(url)
                        .size(Size(256, 256))
                        .allowHardware(false)
                        .build()
                    (imageLoader.execute(request) as? SuccessResult)?.image?.toBitmap()
                }.getOrNull()
            }
        }
    }

    private companion object {
        const val ListeningChannelId = "recognition"
        const val ResultChannelId = "recognition_result"
        const val ListeningId = 4_820
        const val ResultId = 4_821
        const val RequestOpen = 1
        const val RequestPlay = 2
        const val RequestAgain = 3
        const val RequestCancel = 4
    }
}
