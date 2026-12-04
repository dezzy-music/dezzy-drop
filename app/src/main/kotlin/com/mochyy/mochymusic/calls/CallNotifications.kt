// CallNotifications.kt: the notices of voice calls. One fixed notice (the foreground service's) that is, depending on the moment,
// "Dezzy can receive calls", an incoming call, or a call in progress; and the missed-call notice with "Call" and "Message".

package com.mochyy.mochymusic.calls

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.Person
import androidx.core.content.ContextCompat
import com.mochyy.mochymusic.MainActivity
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.social.ChatNotifier
import com.mochyy.mochymusic.utils.AppIcons
import timber.log.Timber

object CallNotifications {
    const val ActionOpenCall = "com.mochyy.mochymusic.action.OPEN_CALL"
    const val ActionOpenCallSettings = "com.mochyy.mochymusic.action.OPEN_CALL_SETTINGS"
    const val ExtraCallId = "call_id"
    const val ExtraPeer = "call_peer"
    const val ExtraAnswer = "call_answer"
    const val ActionDecline = "com.mochyy.mochymusic.action.CALL_DECLINE"
    const val ActionHangUp = "com.mochyy.mochymusic.action.CALL_HANGUP"

    /** The id of the notice of the foreground service (the same for all three of its looks). */
    const val ServiceNoticeId = 0x50330001
    private const val MissedId = 0x50330002
    private const val ChannelCalls = "calls_incoming"
    private const val ChannelOngoing = "calls_ongoing"

    private fun canNotify(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }
        return NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    private fun ensureChannels(context: Context) {
        val manager = NotificationManagerCompat.from(context)
        val ring = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
        val attributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        manager.createNotificationChannel(
            NotificationChannelCompat.Builder(ChannelCalls, NotificationManagerCompat.IMPORTANCE_HIGH)
                .setName(context.getString(R.string.call_channel_calls))
                .setDescription(context.getString(R.string.call_channel_calls_desc))
                .setSound(ring, attributes)
                .setVibrationEnabled(true)
                .setVibrationPattern(longArrayOf(0, 600, 400, 600))
                .setLightsEnabled(true)
                .build(),
        )
        manager.createNotificationChannel(
            NotificationChannelCompat.Builder(ChannelOngoing, NotificationManagerCompat.IMPORTANCE_LOW)
                .setName(context.getString(R.string.call_channel_ongoing))
                .setDescription(context.getString(R.string.call_channel_ongoing_desc))
                .setShowBadge(false)
                .build(),
        )
    }

    private fun requestCode(vararg parts: Any): Int = parts.fold(0x5033) { acc, p -> acc * 31 + p.hashCode() }

    private fun openCall(context: Context, callId: String?, answer: Boolean): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            action = ActionOpenCall
            callId?.let { putExtra(ExtraCallId, it) }
            putExtra(ExtraAnswer, answer)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        return PendingIntent.getActivity(context, requestCode("open", callId.orEmpty(), answer), intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    private fun broadcast(context: Context, action: String): PendingIntent {
        val intent = Intent(context, CallActionReceiver::class.java).setAction(action)
        return PendingIntent.getBroadcast(context, requestCode(action), intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    private fun openSettings(context: Context): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            action = ActionOpenCallSettings
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        return PendingIntent.getActivity(context, requestCode("settings"), intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    /** On Android 14+ the full-screen screen needs a permission the person may have turned off: without it the notice is just high priority. */
    private fun canFullScreen(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return true
        return runCatching { context.getSystemService(NotificationManager::class.java).canUseFullScreenIntent() }.getOrDefault(false)
    }

    /** "Dezzy can receive calls": the quiet fixed notice while the switch is on. */
    fun listening(context: Context): Notification {
        ensureChannels(context)
        val builder = NotificationCompat.Builder(context, ChannelOngoing)
            .setContentTitle(context.getString(R.string.call_notice_listening_title))
            .setContentText(context.getString(R.string.call_notice_listening_body))
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(openSettings(context))
        return AppIcons.applySmallIcon(builder, context).build()
    }

    fun incoming(context: Context, callId: String, name: String, video: Boolean = false): Notification {
        ensureChannels(context)
        val person = Person.Builder().setName(name).setImportant(true).build()
        val builder = NotificationCompat.Builder(context, ChannelCalls)
            .setContentTitle(name)
            .setContentText(context.getString(if (video) R.string.call_notice_incoming_video_text else R.string.call_notice_incoming_text))
            .setStyle(NotificationCompat.CallStyle.forIncomingCall(person, broadcast(context, ActionDecline), openCall(context, callId, answer = true)))
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setOngoing(true)
            .setOnlyAlertOnce(false)
            .setTimeoutAfter(CallRules.RING_TIMEOUT_MS + 5_000)
            .setContentIntent(openCall(context, callId, answer = false))
        if (canFullScreen(context)) builder.setFullScreenIntent(openCall(context, callId, answer = false), true)
        return AppIcons.applySmallIcon(builder, context).build()
    }

    /** [outgoing] shows the same notice while it is still ringing on the other side. */
    fun ongoing(context: Context, callId: String, name: String, connectedAtWallMs: Long?): Notification {
        ensureChannels(context)
        val person = Person.Builder().setName(name).setImportant(true).build()
        val builder = NotificationCompat.Builder(context, ChannelOngoing)
            .setContentTitle(name)
            .setContentText(context.getString(R.string.call_notice_ongoing_text))
            .setStyle(NotificationCompat.CallStyle.forOngoingCall(person, broadcast(context, ActionHangUp)))
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(openCall(context, callId, answer = false))
        if (connectedAtWallMs != null) builder.setUsesChronometer(true).setWhen(connectedAtWallMs).setShowWhen(true)
        return AppIcons.applySmallIcon(builder, context).build()
    }

    /** "Missed call from …" with Call and Message. */
    fun missed(context: Context, peer: String, name: String, whenMs: Long, video: Boolean = false) {
        if (!canNotify(context)) return
        ensureChannels(context)
        val call = PendingIntent.getActivity(
            context,
            requestCode("callback", peer),
            Intent(context, MainActivity::class.java).apply {
                action = ActionOpenCall
                putExtra(ExtraPeer, peer)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val chat = PendingIntent.getActivity(
            context,
            requestCode("message", peer),
            Intent(context, MainActivity::class.java).apply {
                action = ChatNotifier.ActionOpenChat
                putExtra(ChatNotifier.ExtraPeer, peer)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val builder = NotificationCompat.Builder(context, ChannelCalls)
            .setContentTitle(context.getString(if (video) R.string.call_notice_missed_video_title else R.string.call_notice_missed_title, name))
            .setCategory(NotificationCompat.CATEGORY_MISSED_CALL)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setWhen(whenMs)
            .setShowWhen(true)
            .setContentIntent(chat)
            .addAction(0, context.getString(R.string.call_notice_call_back), call)
            .addAction(0, context.getString(R.string.call_notice_message), chat)
        post(context, MissedId + peer.hashCode(), AppIcons.applySmallIcon(builder, context).build())
    }

    fun clearMissed(context: Context, peer: String) {
        runCatching { NotificationManagerCompat.from(context).cancel(MissedId + peer.hashCode()) }
    }

    /** Shows a notice that is not the service's own (for the service's, Android takes the one it was given). */
    fun update(context: Context, notification: Notification) = post(context, ServiceNoticeId, notification)

    private fun post(context: Context, id: Int, notification: Notification) {
        try {
            NotificationManagerCompat.from(context).notify(id, notification)
        } catch (e: SecurityException) {
            Timber.tag("Calls").w("No permission to show a call notice")
        }
    }
}
