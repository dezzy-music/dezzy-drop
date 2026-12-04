/*
 * Dezzy Project (C) 2026, brought into Mochy from OpenTune (Dezzy Music).
 * Licensed under GPL-3.0 | See git history for contributors
 */

// ChatNotifier.kt: notices for new chat messages and chat requests. One notification per chat (messaging style) with a
// quick-reply box, grouped together. It respects the choices in Settings > Notifications and "mute everything for a while".

package com.mochyy.mochymusic.social

import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.Person
import androidx.core.app.RemoteInput
import androidx.core.content.ContextCompat
import com.mochyy.mochymusic.MainActivity
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.constants.SocialNotifyCommentsKey
import com.mochyy.mochymusic.constants.SocialNotifyLikesKey
import com.mochyy.mochymusic.constants.SocialNotifyMessagesKey
import com.mochyy.mochymusic.constants.SocialNotifyRequestsKey
import com.mochyy.mochymusic.constants.SocialSnoozeUntilKey
import com.mochyy.mochymusic.utils.AppIcons
import com.mochyy.mochymusic.utils.dataStore
import kotlinx.coroutines.flow.first
import timber.log.Timber
import java.util.concurrent.ConcurrentHashMap

object ChatNotifier {
    const val ActionOpenChat = "com.mochyy.mochymusic.action.OPEN_SOCIAL_CHAT"
    const val ActionOpenChats = "com.mochyy.mochymusic.action.OPEN_SOCIAL_CHATS"
    const val ActionOpenActivity = "com.mochyy.mochymusic.action.OPEN_SOCIAL_ACTIVITY"
    const val ExtraPeer = "social_chat_peer"
    internal const val ActionReply = "com.mochyy.mochymusic.action.SOCIAL_CHAT_REPLY"
    internal const val KeyReply = "social_chat_reply"

    private const val ChannelMessages = "social_messages"
    private const val ChannelRequests = "social_requests"
    private const val ChannelActivity = "social_activity"
    private const val GroupMessages = "com.mochyy.mochymusic.SOCIAL_MESSAGES"
    private const val SummaryId = 0x50320001
    private const val MaxLines = 6

    /** The chat on screen right now: its messages do not make a notice. */
    @Volatile
    var activeChat: String? = null

    private data class Line(val text: String, val time: Long, val from: String? = null)

    /** The last unread lines of each chat (only in memory), for the messaging style. */
    private val pending = ConcurrentHashMap<String, MutableList<Line>>()

    /** A short line for a message: the text, "Song: …" or the invitation. Used in lists and notices. */
    fun preview(context: Context, message: ChatMessage): String = when {
        message.text.isNotBlank() -> message.text
        message.song != null -> context.getString(R.string.social_chat_preview_song, message.song.title.ifBlank { message.song.videoId })
        message.invite != null -> context.getString(R.string.social_chat_preview_invite)
        message.voice != null -> context.getString(R.string.social_chat_preview_voice, message.voice.clock)
        message.call != null -> context.getString(
            when (message.call.outcome) {
                CallOutcome.MISSED -> if (message.call.video) R.string.call_log_video_missed else R.string.call_log_missed
                CallOutcome.DECLINED -> R.string.call_log_declined
                CallOutcome.NO_ANSWER -> R.string.call_log_no_answer
                CallOutcome.BUSY -> R.string.call_log_busy
                CallOutcome.DONE -> if (message.call.video) R.string.call_log_video else R.string.call_log_voice
            },
        )
        message.event != null -> context.getString(
            when (message.event.type) {
                GroupCodec.CREATED -> R.string.social_group_preview_created
                GroupCodec.RENAMED -> R.string.social_group_preview_renamed
                GroupCodec.ADDED -> R.string.social_group_preview_added
                else -> R.string.social_group_preview_left
            },
        )
        else -> ""
    }

    private fun canNotify(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }
        return NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    private suspend fun allowed(context: Context, requests: Boolean): Boolean {
        val prefs = context.dataStore.data.first()
        if ((prefs[SocialSnoozeUntilKey] ?: 0L) > System.currentTimeMillis()) return false
        return if (requests) prefs[SocialNotifyRequestsKey] ?: true else prefs[SocialNotifyMessagesKey] ?: true
    }

    private suspend fun allowedActivity(context: Context, likes: Boolean): Boolean {
        val prefs = context.dataStore.data.first()
        if ((prefs[SocialSnoozeUntilKey] ?: 0L) > System.currentTimeMillis()) return false
        return if (likes) prefs[SocialNotifyLikesKey] ?: false else prefs[SocialNotifyCommentsKey] ?: true
    }

    private fun ensureChannels(context: Context) {
        val manager = NotificationManagerCompat.from(context)
        manager.createNotificationChannel(
            NotificationChannelCompat.Builder(ChannelActivity, NotificationManagerCompat.IMPORTANCE_DEFAULT)
                .setName(context.getString(R.string.social_channel_activity))
                .setDescription(context.getString(R.string.social_channel_activity_desc))
                .build(),
        )
        manager.createNotificationChannel(
            NotificationChannelCompat.Builder(ChannelMessages, NotificationManagerCompat.IMPORTANCE_HIGH)
                .setName(context.getString(R.string.social_channel_messages))
                .setDescription(context.getString(R.string.social_channel_messages_desc))
                .build(),
        )
        manager.createNotificationChannel(
            NotificationChannelCompat.Builder(ChannelRequests, NotificationManagerCompat.IMPORTANCE_DEFAULT)
                .setName(context.getString(R.string.social_channel_requests))
                .setDescription(context.getString(R.string.social_channel_requests_desc))
                .build(),
        )
    }

    private fun notificationId(peer: String, kind: Int): Int = 0x50320000 xor (peer.hashCode() * 31 + kind)

    private fun openIntent(context: Context, action: String, peer: String?): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            this.action = action
            peer?.let { putExtra(ExtraPeer, it) }
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        return PendingIntent.getActivity(
            context,
            notificationId(peer.orEmpty(), action.hashCode()),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun replyIntent(context: Context, peer: String): PendingIntent {
        val intent = Intent(context, ChatReplyReceiver::class.java).setAction(ActionReply).putExtra(ExtraPeer, peer)
        // the reply box has to write into this intent, so it cannot be immutable (Android 12 and up)
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
        return PendingIntent.getBroadcast(context, notificationId(peer, 7), intent, flags)
    }

    /**
     * A new message from [peer]. [name] is what to call them. Nothing is shown when the person turned these notices off.
     * In a group, [peer] is the group id, [name] the group name and [senderName] who wrote.
     */
    suspend fun notifyMessage(context: Context, peer: String, name: String, body: String, createdAtSec: Long, senderName: String? = null) {
        if (peer == activeChat || !canNotify(context) || !allowed(context, requests = false)) return
        ensureChannels(context)
        val lines = pending.getOrPut(peer) { mutableListOf() }
        synchronized(lines) {
            lines += Line(body, createdAtSec * 1000L, senderName)
            lines.sortBy { it.time }
            while (lines.size > MaxLines) lines.removeAt(0)
        }
        val sender = Person.Builder().setName(name).setKey(peer).build()
        val me = Person.Builder().setName(context.getString(R.string.social_you)).build()
        val style = NotificationCompat.MessagingStyle(me)
        if (senderName != null) {
            style.setConversationTitle(name)
            style.setGroupConversation(true)
        }
        synchronized(lines) {
            lines.forEach { line -> style.addMessage(line.text, line.time, line.from?.let { n -> Person.Builder().setName(n).build() } ?: sender) }
        }
        // no icon: Android 7+ shows only the label, and the app's vector icons need a theme the system does not have here
        val reply = NotificationCompat.Action.Builder(
            0,
            context.getString(R.string.social_chat_reply),
            replyIntent(context, peer),
        )
            .addRemoteInput(RemoteInput.Builder(KeyReply).setLabel(context.getString(R.string.social_chat_reply_hint)).build())
            .setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_REPLY)
            .setAllowGeneratedReplies(false)
            .build()
        val builder = NotificationCompat.Builder(context, ChannelMessages)
            .setStyle(style)
            .setContentTitle(name)
            .setContentText(if (senderName != null) "$senderName: $body" else body)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setGroup(GroupMessages)
            .setAutoCancel(true)
            .setContentIntent(openIntent(context, ActionOpenChat, peer))
            .addAction(reply)
        post(context, notificationId(peer, 1), AppIcons.applySmallIcon(builder, context).build())
        val summary = NotificationCompat.Builder(context, ChannelMessages)
            .setContentTitle(context.getString(R.string.social_channel_messages))
            .setGroup(GroupMessages)
            .setGroupSummary(true)
            .setAutoCancel(true)
            .setContentIntent(openIntent(context, ActionOpenChats, null))
        post(context, SummaryId, AppIcons.applySmallIcon(summary, context).build())
    }

    /** [name] wrote to someone who only takes messages from friends: it waits in "Chat requests". */
    suspend fun notifyRequest(context: Context, peer: String, name: String) {
        if (!canNotify(context) || !allowed(context, requests = true)) return
        ensureChannels(context)
        val builder = NotificationCompat.Builder(context, ChannelRequests)
            .setContentTitle(context.getString(R.string.social_chat_request_notice_title))
            .setContentText(context.getString(R.string.social_chat_request_notice_body, name))
            .setCategory(NotificationCompat.CATEGORY_SOCIAL)
            .setAutoCancel(true)
            .setContentIntent(openIntent(context, ActionOpenChats, null))
        post(context, notificationId(peer, 2), AppIcons.applySmallIcon(builder, context).build())
    }

    /** New likes or comments on my posts: one notice per kind (a new one replaces the old). Follows the switches in Settings > Notifications. */
    suspend fun notifyActivity(context: Context, likes: Boolean, title: String, body: String) {
        if (!canNotify(context) || !allowedActivity(context, likes)) return
        ensureChannels(context)
        val builder = NotificationCompat.Builder(context, ChannelActivity)
            .setContentTitle(title)
            .setContentText(body)
            .setCategory(NotificationCompat.CATEGORY_SOCIAL)
            .setAutoCancel(true)
            .setContentIntent(openIntent(context, ActionOpenActivity, null))
        post(context, notificationId(if (likes) "likes" else "comments", 3), AppIcons.applySmallIcon(builder, context).build())
    }

    /** The chat was opened or answered: its notice and saved lines go away. */
    fun clear(context: Context, peer: String) {
        pending.remove(peer)
        runCatching {
            val manager = NotificationManagerCompat.from(context)
            manager.cancel(notificationId(peer, 1))
            if (pending.isEmpty()) manager.cancel(SummaryId)
        }
    }

    /** Signing out: only the chat notices go, never the player's. */
    fun clearAll(context: Context) {
        val peers = pending.keys.toList()
        pending.clear()
        runCatching {
            val manager = NotificationManagerCompat.from(context)
            peers.forEach { manager.cancel(notificationId(it, 1)) }
            manager.cancel(SummaryId)
        }
    }

    private fun post(context: Context, id: Int, notification: android.app.Notification) {
        try {
            NotificationManagerCompat.from(context).notify(id, notification)
        } catch (e: SecurityException) {
            Timber.tag("Social").w("No permission to show a chat notice")
        }
    }
}
