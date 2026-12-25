// PartyService.kt: keeps the party mode listening with the app closed, always with a notification in sight that says so and stops it

package com.mochyy.mochymusic.recognition

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.text.format.DateFormat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.utils.AppIcons
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import timber.log.Timber
import java.util.Date
import javax.inject.Inject

@AndroidEntryPoint
class PartyService : Service() {
    @Inject
    lateinit var mode: PartyMode

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var listening: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ActionStop) {
            mode.finish()
            leave()
            return START_NOT_STICKY
        }
        if (listening?.isActive == true) return START_NOT_STICKY
        // the notification first: android takes the service down if it doesn't show one
        val shown = runCatching {
            ServiceCompat.startForeground(
                this,
                NoticeId,
                notice(mode.party.value),
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else 0,
            )
        }
        if (shown.isFailure || !MusicRecognitionService.hasRecordPermission(this)) {
            Timber.tag("Recognize").w(shown.exceptionOrNull(), "the party couldn't start")
            mode.finish()
            stopSelf()
            return START_NOT_STICKY
        }
        mode.begin(intent?.getIntExtra(ExtraHours, 0)?.takeIf { it > 0 } ?: PartyMode.DefaultHours)
        listening = scope.launch {
            val notices = launch { mode.party.collect { party -> if (party?.running == true) post(notice(party)) } }
            mode.listen()
            notices.cancel()
            leave()
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        if (mode.isRunning) mode.finish()
        super.onDestroy()
    }

    // when it ends by its hour, the list waits to be saved and a last notification says so
    private fun leave() {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        val songs = mode.party.value?.songs?.size ?: 0
        if (songs > 0) {
            val end = NotificationCompat.Builder(this, RecognizeNotices.ResultChannel)
                .setContentTitle(getString(R.string.recon_party_over))
                .setContentText(resources.getQuantityString(R.plurals.recon_party_songs, songs, songs))
                .setContentIntent(open())
                .setAutoCancel(true)
            NotificationManagerCompat.from(this).runCatching { notify(EndId, AppIcons.applySmallIcon(end, this@PartyService).build()) }
        }
        stopSelf()
    }

    private fun notice(party: Party?): Notification {
        RecognizeNotices.ensureChannels(this)
        val songs = party?.songs?.size ?: 0
        val until = party?.takeIf { it.running }?.until ?: (System.currentTimeMillis() + PartyMode.DefaultHours * 3_600_000L)
        val stop = PendingIntent.getService(
            this, 0, Intent(this, PartyService::class.java).setAction(ActionStop), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val builder = NotificationCompat.Builder(this, RecognizeNotices.ListeningChannel)
            .setContentTitle(getString(R.string.recon_party_notice))
            .setContentText(
                resources.getQuantityString(R.plurals.recon_party_songs, songs, songs) + " · " +
                    getString(R.string.recon_party_until, DateFormat.getTimeFormat(this).format(Date(until))),
            )
            .setContentIntent(open())
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .addAction(0, getString(R.string.recon_party_stop), stop)
        return AppIcons.applySmallIcon(builder, this).build()
    }

    private fun open(): PendingIntent = PendingIntent.getActivity(
        this, 1, RecognizeIntents.party(this), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun post(notification: Notification) {
        NotificationManagerCompat.from(this).runCatching { notify(NoticeId, notification) }
    }

    companion object {
        private const val ActionStop = "com.mochyy.mochymusic.recognition.PARTY_STOP"
        private const val ExtraHours = "hours"
        private const val NoticeId = 4_822
        private const val EndId = 4_823

        /** Only works with the app on screen, which is what lets the microphone start. */
        fun start(context: Context, hours: Int): Boolean = runCatching {
            NotificationManagerCompat.from(context).cancel(EndId)
            ContextCompat.startForegroundService(context, Intent(context, PartyService::class.java).putExtra(ExtraHours, hours))
        }.onFailure { Timber.tag("Recognize").w(it, "the party couldn't start") }.isSuccess

        fun stop(context: Context) {
            NotificationManagerCompat.from(context).cancel(EndId)
            context.stopService(Intent(context, PartyService::class.java))
        }
    }
}
