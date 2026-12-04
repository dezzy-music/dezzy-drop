/*
 * Dezzy Project (C) 2026, brought into Mochy from OpenTune (Dezzy Music).
 * Licensed under GPL-3.0 | See git history for contributors
 */

// ChatModels.kt: the plain data of Dezzy chats and how a message is written to / read from a NIP-17 kind 14 rumor.
// The song and "listen together" tags keep the format OpenTune's P2PMessaging / P2PSong use, so both apps read each other.

package com.mochyy.mochymusic.social

import androidx.compose.runtime.Immutable
import com.mochyy.mochymusic.p2p.nostr.Kinds
import com.mochyy.mochymusic.p2p.nostr.NostrEvent
import kotlinx.serialization.Serializable

/** Where a conversation shows up: in Chats, in "Chat requests", or nowhere (a deleted request). */
@Serializable
enum class ChatState { NORMAL, REQUEST, HIDDEN }

@Serializable
enum class SendStatus { SENDING, SENT, FAILED }

@Serializable
@Immutable
data class ChatSong(
    val videoId: String,
    val title: String = "",
    val artist: String = "",
    val thumbnail: String? = null,
)

/**
 * A voice note: the encrypted audio is on a Blossom server at [url] (empty while it is not uploaded yet). [key] and [nonce] (hex)
 * open it, [hash] is the sha256 (hex) of the encrypted file, [seconds] its length.
 */
@Serializable
@Immutable
data class ChatVoice(
    val url: String,
    val key: String,
    val nonce: String,
    val hash: String,
    val seconds: Int,
) {
    /** "0:12" */
    val clock: String get() = "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}"
}

/** A change of a group (a system line in the chat, never a bubble): "created", "renamed", "added" (who), "left" (who). [name] is the group name at that time. */
@Serializable
@Immutable
data class GroupEvent(val type: String, val who: List<String> = emptyList(), val name: String = "")

/** How a call ended, as the chat shows it. */
@Serializable
enum class CallOutcome { DONE, MISSED, DECLINED, NO_ANSWER, BUSY }

/** A line of the call log in a 1:1 chat. Saved only on this phone (calls have no chat standard yet): it is never sent. */
@Serializable
@Immutable
data class CallLog(val outcome: CallOutcome, val outgoing: Boolean, val seconds: Int = 0, val video: Boolean = false, val juntos: Boolean = false) {
    /** "4:12" */
    val clock: String get() = "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}"
}

/** One message. [createdAt] is the time inside the sealed envelope (seconds), not the shuffled one relays see. */
@Serializable
@Immutable
data class ChatMessage(
    /** The id of the kind 14 rumor: the same on my phone, on theirs and in my own copy, so duplicates are easy to spot. */
    val id: String,
    val peer: String,
    val fromMe: Boolean,
    val createdAt: Long,
    val text: String = "",
    val song: ChatSong? = null,
    /** Listen Together room code. */
    val invite: String? = null,
    val status: SendStatus = SendStatus.SENT,
    /** A voice note (NIP-17 kind 15). */
    val voice: ChatVoice? = null,
    /** In a group chat: the key of who wrote it (empty in a chat with one person). */
    val sender: String = "",
    /** Set when this is a change of the group shown as a system line. */
    val event: GroupEvent? = null,
    /** Set when this is a line of the call log (local only, shown as a card). */
    val call: CallLog? = null,
)

/** A whole conversation as saved on disk (one file per person). */
@Serializable
@Immutable
data class ChatThread(
    /** The public key this file belongs to. Files of another key are ignored. */
    val owner: String,
    val peer: String,
    val state: ChatState = ChatState.NORMAL,
    /** Incoming messages up to this time (seconds) count as read. */
    val readUpTo: Long = 0,
    val messages: List<ChatMessage> = emptyList(),
) {
    // in the call log only a missed call counts as unread
    val unread: Int get() = messages.count { !it.fromMe && it.createdAt > readUpTo && (it.call == null || it.call.outcome == CallOutcome.MISSED) }
}

/** A row of the Chats list. */
@Immutable
data class ChatSummary(val peer: String, val last: ChatMessage?, val unread: Int)

@Immutable
data class ChatViews(val chats: List<ChatSummary> = emptyList(), val requests: List<ChatSummary> = emptyList())

object ChatCodec {
    const val SONG_TAG = "dezzy_song"
    const val JUNTOS_TAG = "dezzy_juntos"
    const val TEXT_MAX = 4000
    private const val FIELD_MAX = 200
    private const val URL_MAX = 500
    private val songId = Regex("[A-Za-z0-9_-]{6,32}")
    private val roomCode = Regex("[A-Za-z0-9]{4,12}")
    private val hex64 = Regex("[0-9a-f]{64}")
    private val nonceHex = Regex("[0-9a-f]{24}")
    const val VOICE_MIME = "audio/mp4"
    const val VOICE_SECONDS_TAG = "dezzy_voice_secs"
    const val VOICE_MAX_SECONDS = 120

    /** The tag that carries a song (the same in chat messages and in posts). */
    fun songTag(song: ChatSong): List<String> = listOf(SONG_TAG, song.videoId, song.title, song.artist, song.thumbnail.orEmpty(), "0")

    /** The "listen together" link other Dezzy apps put in the tag. */
    fun inviteLink(code: String): String = "dezzy://together?code=${code.uppercase()}"

    /** The room code inside an invitation (a `dezzy://together?code=` link or the bare code), or null. */
    fun inviteCode(value: String): String? {
        val raw = value.substringAfter("code=", value).substringBefore('&').trim()
        return raw.takeIf { roomCode.matches(it) }?.uppercase()
    }

    private fun tags(peer: String, song: ChatSong?, invite: String?): List<List<String>> = buildList {
        add(listOf("p", peer))
        song?.let { add(songTag(it)) }
        invite?.let { add(listOf(JUNTOS_TAG, inviteLink(it))) }
    }

    /** The tags of a voice note (NIP-17 kind 15): the file type, how it is encrypted, the hash of the encrypted file and its length. */
    fun voiceTags(peer: String, voice: ChatVoice): List<List<String>> = listOf(
        listOf("p", peer),
        listOf("file-type", VOICE_MIME),
        listOf("encryption-algorithm", "aes-gcm"),
        listOf("decryption-key", voice.key),
        listOf("decryption-nonce", voice.nonce),
        listOf("x", voice.hash),
        listOf(VOICE_SECONDS_TAG, voice.seconds.toString()),
    )

    /** The kind 14 rumor of [message] (kind 15 for a voice note), rebuilt exactly (same time, same id), so a retry is the same message. */
    fun rumorOf(me: String, message: ChatMessage): NostrEvent =
        if (message.voice != null) {
            NostrEvent.rumor(me, Kinds.FILE_MESSAGE, voiceTags(message.peer, message.voice), message.voice.url, message.createdAt)
        } else {
            NostrEvent.rumor(me, Kinds.CHAT_MESSAGE, tags(message.peer, message.song, message.invite), message.text, message.createdAt)
        }

    /** A voice note whose audio is already uploaded: its rumor and the message that goes in my chat (still "sending"). */
    fun composeVoice(me: String, peer: String, voice: ChatVoice, createdAt: Long): Pair<NostrEvent, ChatMessage> {
        val rumor = NostrEvent.rumor(me, Kinds.FILE_MESSAGE, voiceTags(peer, voice), voice.url, createdAt)
        return rumor to ChatMessage(rumor.id, peer, fromMe = true, createdAt = createdAt, voice = voice, status = SendStatus.SENDING)
    }

    private fun voiceOf(rumor: NostrEvent): ChatVoice? {
        val url = rumor.content.trim()
        val key = rumor.tag("decryption-key") ?: return null
        val nonce = rumor.tag("decryption-nonce") ?: return null
        val hash = rumor.tag("x") ?: return null
        val seconds = rumor.tag(VOICE_SECONDS_TAG)?.toIntOrNull() ?: return null
        if (rumor.tag("file-type") != VOICE_MIME || rumor.tag("encryption-algorithm") != "aes-gcm") return null
        if (!url.startsWith("https://") || url.length > URL_MAX) return null
        if (!hex64.matches(key) || !hex64.matches(hash) || !nonceHex.matches(nonce)) return null
        if (seconds !in 1..VOICE_MAX_SECONDS + 5) return null
        return ChatVoice(url, key, nonce, hash, seconds)
    }

    /** A new outgoing message and its rumor. */
    fun compose(me: String, peer: String, text: String, song: ChatSong?, invite: String?, createdAt: Long): Pair<NostrEvent, ChatMessage> {
        val clean = text.trim().take(TEXT_MAX)
        val rumor = NostrEvent.rumor(me, Kinds.CHAT_MESSAGE, tags(peer, song, invite?.uppercase()), clean, createdAt)
        val message = ChatMessage(rumor.id, peer, fromMe = true, createdAt = createdAt, text = clean, song = song, invite = invite?.uppercase(), status = SendStatus.SENDING)
        return rumor to message
    }

    /** Reads a song tag; null when it is missing or its id looks wrong. */
    internal fun songOf(tag: List<String>?): ChatSong? {
        if (tag == null || tag.size < 3 || tag[0] != SONG_TAG || !songId.matches(tag[1])) return null
        return ChatSong(
            videoId = tag[1],
            title = tag[2].take(FIELD_MAX),
            artist = tag.getOrNull(3).orEmpty().take(FIELD_MAX),
            thumbnail = tag.getOrNull(4)?.takeIf { it.startsWith("https://") && it.length <= URL_MAX },
        )
    }

    /**
     * Reads a rumor that came out of a gift wrap. Null when it is not a chat message: another kind, one of the
     * app's control messages (follow requests, private posts), an empty one, or one with no person on the other side.
     */
    fun parse(rumor: NostrEvent, me: String): ChatMessage? {
        if (rumor.kind != Kinds.CHAT_MESSAGE && rumor.kind != Kinds.FILE_MESSAGE) return null
        if (rumor.tagValues(SocialUser.APP_TAG).isNotEmpty()) return null
        val fromMe = rumor.pubkey == me
        val peer = if (fromMe) {
            rumor.tagValues("p").firstOrNull { it != me && it.length == 64 } ?: return null
        } else {
            rumor.pubkey.takeIf { it.length == 64 } ?: return null
        }
        if (rumor.kind == Kinds.FILE_MESSAGE) {
            val voice = voiceOf(rumor) ?: return null
            return ChatMessage(rumor.id, peer, fromMe, rumor.createdAt, voice = voice)
        }
        val text = rumor.content.trim().take(TEXT_MAX)
        val song = songOf(rumor.fullTag(SONG_TAG))
        val invite = rumor.tag(JUNTOS_TAG)?.let(::inviteCode)
        if (text.isEmpty() && song == null && invite == null) return null
        return ChatMessage(rumor.id, peer, fromMe, rumor.createdAt, text, song, invite)
    }
}
