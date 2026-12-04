// ClipCodec.kt: clips from friends over Nostr. How a clip is written to / read from a NIP-71 kind 22 event (short video, with
// an imeta tag, Dezzy's `dezzy_song` tag and `t` = dezzy), how a friends-only clip is encrypted (the same AES-GCM as voice
// notes) and how its comments are sealed, and how the 15-second piece of the song is chosen. No Android, so it is unit tested.

package com.mochyy.mochymusic.clips

import com.mochyy.mochymusic.p2p.crypto.CryptoUtils
import com.mochyy.mochymusic.p2p.crypto.hexToBytes
import com.mochyy.mochymusic.p2p.crypto.toHex
import com.mochyy.mochymusic.p2p.nostr.Kinds
import com.mochyy.mochymusic.p2p.nostr.NostrEvent
import com.mochyy.mochymusic.p2p.nostr.NostrKeys
import com.mochyy.mochymusic.social.ChatCodec
import com.mochyy.mochymusic.social.ChatSong
import com.mochyy.mochymusic.social.PostCodec
import com.mochyy.mochymusic.social.SocialPost
import com.mochyy.mochymusic.social.SocialUser
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/** A clip of a friend (or mine). [key] and [nonce] are set when it is friends-only: [url] then holds the encrypted file. */
data class FriendClip(
    val id: String,
    val author: String,
    val createdAt: Long,
    val caption: String,
    val url: String,
    val poster: String?,
    val mime: String,
    /** sha256 (hex) of the file at [url] (the encrypted one for a friends-only clip) */
    val hash: String,
    val width: Int,
    val height: Int,
    val durationSec: Int,
    val song: ChatSong?,
    /** the piece of the song that plays with the clip, in seconds */
    val songStartSec: Int,
    val songLengthSec: Int,
    val key: String?,
    val nonce: String?,
) {
    val isPrivate: Boolean get() = key != null
}

/** A comment on a clip of a friend. */
data class ClipComment(val id: String, val author: String, val createdAt: Long, val text: String)

/** What goes into a new clip. */
data class ClipDraft(
    val caption: String,
    val url: String,
    val poster: String?,
    val mime: String,
    val hash: String,
    val width: Int,
    val height: Int,
    val durationSec: Int,
    val song: ChatSong?,
    val songStartSec: Int,
    val songLengthSec: Int,
    val key: String? = null,
    val nonce: String? = null,
)

object ClipCodec {
    /** NIP-71: a short vertical video */
    const val KIND = 22
    const val SEGMENT_TAG = "dezzy_segment"
    const val CAPTION_MAX = 300
    const val COMMENT_MAX = 300
    private const val URL_MAX = 500
    private const val SEALED_PREFIX = "dzc1:"
    private val hex64 = Regex("[0-9a-f]{64}")
    private val nonceHex = Regex("[0-9a-f]{24}")

    fun cleanCaption(text: String): String = text.trim().take(CAPTION_MAX)

    /** The tags of a clip event. A public clip has no key tags; a friends-only one has them and no poster. */
    fun tags(draft: ClipDraft): List<List<String>> = buildList {
        val imeta = mutableListOf("imeta", "url ${draft.url}", "m ${draft.mime}", "x ${draft.hash}")
        if (draft.width > 0 && draft.height > 0) imeta += "dim ${draft.width}x${draft.height}"
        if (draft.durationSec > 0) imeta += "duration ${draft.durationSec}"
        if (draft.poster != null) imeta += "image ${draft.poster}"
        add(imeta)
        add(listOf("title", draft.caption.ifBlank { draft.song?.title ?: "Dezzy" }.take(80)))
        add(listOf("duration", draft.durationSec.toString()))
        add(listOf("t", SocialUser.APP_TAG))
        draft.song?.let {
            add(ChatCodec.songTag(it))
            add(listOf(SEGMENT_TAG, draft.songStartSec.toString(), draft.songLengthSec.toString()))
        }
        if (draft.key != null && draft.nonce != null) {
            add(listOf("encryption-algorithm", "aes-gcm"))
            add(listOf("decryption-key", draft.key))
            add(listOf("decryption-nonce", draft.nonce))
        }
    }

    fun compose(keys: NostrKeys, draft: ClipDraft, createdAt: Long = NostrEvent.now()): NostrEvent =
        NostrEvent.sign(keys, KIND, tags(draft), cleanCaption(draft.caption), createdAt)

    /** The `name value` pieces of the imeta tag */
    private fun imeta(event: NostrEvent): Map<String, String> {
        val tag = event.fullTag("imeta") ?: return emptyMap()
        return tag.drop(1).mapNotNull { part ->
            val space = part.indexOf(' ')
            if (space <= 0) null else part.substring(0, space) to part.substring(space + 1).trim()
        }.toMap()
    }

    /** Reads a clip made with Dezzy. Null for another kind, a clip without Dezzy's tag, without a https video, or with a broken key. */
    fun parse(event: NostrEvent): FriendClip? {
        if (event.kind != KIND || event.id.length != 64 || event.pubkey.length != 64) return null
        if (SocialUser.APP_TAG !in event.tagValues("t")) return null
        val meta = imeta(event)
        val url = meta["url"]?.takeIf { it.startsWith("https://") && it.length <= URL_MAX } ?: return null
        val key = event.tag("decryption-key")
        val nonce = event.tag("decryption-nonce")
        if (key != null || nonce != null) {
            if (key == null || nonce == null || !hex64.matches(key) || !nonceHex.matches(nonce)) return null
            if (event.tag("encryption-algorithm") != "aes-gcm") return null
        }
        val hash = meta["x"] ?: return null
        if (!hex64.matches(hash)) return null
        val (w, h) = (meta["dim"] ?: "").split('x').let { (it.getOrNull(0)?.toIntOrNull() ?: 0) to (it.getOrNull(1)?.toIntOrNull() ?: 0) }
        val duration = (meta["duration"] ?: event.tag("duration"))?.toDoubleOrNull()?.toInt() ?: 0
        val segment = event.fullTag(SEGMENT_TAG)
        val song = ChatCodec.songOf(event.fullTag(ChatCodec.SONG_TAG))
        return FriendClip(
            id = event.id,
            author = event.pubkey,
            createdAt = event.createdAt,
            caption = cleanCaption(event.content),
            url = url,
            poster = meta["image"]?.takeIf { it.startsWith("https://") && it.length <= URL_MAX },
            mime = meta["m"] ?: "video/mp4",
            hash = hash,
            width = w,
            height = h,
            durationSec = duration.coerceIn(0, 600),
            song = song,
            songStartSec = (segment?.getOrNull(1)?.toIntOrNull() ?: 0).coerceAtLeast(0),
            songLengthSec = (segment?.getOrNull(2)?.toIntOrNull() ?: ClipSegment.LENGTH_SEC).coerceIn(1, 60),
            key = key,
            nonce = nonce,
        )
    }

    // ───────────────────────────── comments ─────────────────────────────

    /** NIP-10 tags like the wall's comments (reuses [PostCodec]), with the clip standing where the post stands. */
    fun commentTags(clip: FriendClip): List<List<String>> =
        PostCodec.commentTags(SocialPost(clip.id, clip.author, clip.createdAt))

    fun cleanComment(text: String): String = text.trim().take(COMMENT_MAX)

    /** What goes in the content of a comment: the text itself on a public clip, the text sealed with the clip's key on a friends-only one. */
    fun commentContent(clip: FriendClip, text: String): String {
        val clean = cleanComment(text)
        val key = clip.key ?: return clean
        return seal(clean, key)
    }

    /** Reads a comment event (kind 1) on [clip]; null when it is on another post, empty, or sealed with a key that does not open it. */
    fun readComment(event: NostrEvent, clip: FriendClip): ClipComment? {
        if (event.kind != 1 || event.id.length != 64 || event.pubkey.length != 64) return null
        if (clip.id !in event.tagValues("e")) return null
        if (clip.key == null) {
            // a public clip: a comment like the wall's (NIP-10), read with the wall's own reader
            return PostCodec.parseComment(event)?.takeIf { it.root == clip.id }?.let { ClipComment(it.id, it.author, it.createdAt, it.text) }
        }
        val text = open(event.content, clip.key)
        if (text.isNullOrBlank()) return null
        return ClipComment(event.id, event.pubkey, event.createdAt, text)
    }

    /** AES-GCM with the clip's key and a new nonce: `dzc1:<nonce hex>:<cipher hex>` */
    internal fun seal(text: String, keyHex: String): String {
        val nonce = CryptoUtils.randomBytes(12)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(keyHex.hexToBytes(), "AES"), GCMParameterSpec(128, nonce))
        return SEALED_PREFIX + nonce.toHex() + ":" + cipher.doFinal(text.toByteArray(Charsets.UTF_8)).toHex()
    }

    internal fun open(sealed: String, keyHex: String): String? = runCatching {
        if (!sealed.startsWith(SEALED_PREFIX)) return null
        val (nonce, body) = sealed.removePrefix(SEALED_PREFIX).split(':').also { if (it.size != 2) return null }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(keyHex.hexToBytes(), "AES"), GCMParameterSpec(128, nonce.hexToBytes()))
        String(cipher.doFinal(body.hexToBytes()), Charsets.UTF_8).take(COMMENT_MAX)
    }.getOrNull()

    // ───────────────────────────── the key message (NIP-17) ─────────────────────────────

    /** The tag value that marks the private message that carries a friends-only clip. A chat never shows it as a bubble. */
    const val CONTROL = "clip"

    const val EVENT_TAG = "dezzy_clip"

    /**
     * The private message (a NIP-17 kind 14 rumor, with no text) that carries a friends-only clip: the signed kind 22 event travels
     * in a tag, so only the friends it is wrapped for can read the key. Chats skip it because of the `dezzy` control tag.
     */
    fun keyMessage(me: String, clip: NostrEvent, createdAt: Long = NostrEvent.now()): NostrEvent =
        NostrEvent.rumor(me, Kinds.CHAT_MESSAGE, listOf(listOf(SocialUser.APP_TAG, CONTROL), listOf(EVENT_TAG, clip.toJson())), "", createdAt)

    /** The clip a friend sent me, read from the private message: the signed event is inside, so its author can be checked. */
    fun fromKeyMessage(rumor: NostrEvent): NostrEvent? {
        if (rumor.tagValues(SocialUser.APP_TAG).firstOrNull() != CONTROL) return null
        val inner = NostrEvent.fromJson(rumor.tag(EVENT_TAG) ?: return null) ?: return null
        if (inner.kind != KIND || inner.pubkey != rumor.pubkey || !inner.verify()) return null
        return inner.takeIf { parse(it) != null }
    }
}

/** Which clips the Friends tab shows: people I follow (and me), nobody muted, blocked or reported, newest first, no repeats. */
object FriendClipRules {
    fun visible(clips: Collection<FriendClip>, me: String?, following: Set<String>, hidden: Set<String>): List<FriendClip> =
        clips.filter { (it.author == me || it.author in following) && it.author !in hidden }
            .distinctBy { it.id }
            .sortedWith(compareByDescending<FriendClip> { it.createdAt }.thenBy { it.id })
}

/** The piece of the song that plays with a clip. */
object ClipSegment {
    const val LENGTH_SEC = 15

    /**
     * Where the 15 seconds start (and how long they are, less when the song is shorter). With synced lyrics the chorus is proposed:
     * the line sung most often (at least twice), from its first time. Without them, the point 30 % into the song.
     * [lines] are (time in ms, text) of the synced lyrics.
     */
    fun pick(durationSec: Int, lines: List<Pair<Long, String>>?): Pair<Int, Int> {
        if (durationSec <= 0) return 0 to LENGTH_SEC
        val length = minOf(LENGTH_SEC, durationSec)
        val latest = durationSec - length
        val chorus = chorusStartSec(lines)
        val start = chorus ?: (durationSec * 0.30).toInt()
        return start.coerceIn(0, latest) to length
    }

    private fun chorusStartSec(lines: List<Pair<Long, String>>?): Int? {
        if (lines == null || lines.size < 4) return null
        val sung = lines.map { (time, text) -> time to text.lowercase().filter { it.isLetterOrDigit() } }
            .filter { it.second.length >= 8 }
        val best = sung.groupBy { it.second }.filterValues { it.size >= 2 }
            .maxWithOrNull(compareBy<Map.Entry<String, List<Pair<Long, String>>>> { it.value.size }.thenBy { -it.value.first().first })
            ?: return null
        // a little before the line, so it does not start mid-word
        return ((best.value.first().first / 1000) - 1).toInt().coerceAtLeast(0)
    }
}
