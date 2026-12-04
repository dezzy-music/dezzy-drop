/*
 * Dezzy Project (C) 2026, brought into Mochy from OpenTune (Dezzy Music).
 * Licensed under GPL-3.0 | See git history for contributors
 */

// PostModels.kt: the plain data of the wall (posts, comments, likes, "listening now") and the pure rules on top of it:
// how each one is written to / read from a Nostr event, which posts the wall shows, how a thread is rebuilt and how
// likes are grouped in Activity. No network and no Android here, so all of it is unit tested.

package com.mochyy.mochymusic.social

import androidx.compose.runtime.Immutable
import com.mochyy.mochymusic.p2p.nostr.Kinds
import com.mochyy.mochymusic.p2p.nostr.NostrEvent
import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.ZoneId

/** A root post (kind 1 with no `e` tag). The song uses the same tag as chat messages. */
@Serializable
@Immutable
data class SocialPost(
    val id: String,
    val author: String,
    val createdAt: Long,
    val text: String = "",
    val song: ChatSong? = null,
)

/** A comment: a kind 1 with NIP-10 tags. [root] is the post, [parent] the comment it answers (null = answers the post). */
@Serializable
@Immutable
data class SocialComment(
    val id: String,
    val author: String,
    val root: String,
    val createdAt: Long,
    val text: String,
    val parent: String? = null,
    /** Who wrote the post (the first `p` tag). Activity shows the comments that are on my posts. */
    val postAuthor: String = "",
)

/** A like (kind 7). [postAuthor] is the person who wrote the post. */
@Serializable
@Immutable
data class SocialReaction(
    val id: String,
    val author: String,
    val postId: String,
    val postAuthor: String,
    val createdAt: Long,
)

/** A post as the wall shows it. */
@Immutable
data class FeedItem(
    val post: SocialPost,
    val likes: Int,
    val liked: Boolean,
    val comments: Int,
)

/** A comment with how deep it sits (0 = on the post, 1 = an answer to a comment). */
@Immutable
data class ThreadItem(val comment: SocialComment, val depth: Int)

/** What a friend is listening to (NIP-38, kind 30315 with `d` = `music`). */
@Immutable
data class ListeningStatus(
    val pubkey: String,
    /** "Title · Artist". */
    val text: String,
    val videoId: String?,
    /** Seconds; the status is ignored from this moment on. */
    val expiresAt: Long,
    val createdAt: Long,
) {
    fun isLive(now: Long): Boolean = expiresAt > now
}

object PostCodec {
    const val TEXT_MAX = 1000
    private const val ROOT = "root"
    private const val REPLY = "reply"

    fun songLink(videoId: String): String = "https://music.youtube.com/watch?v=$videoId"

    /** The tags of a new post: the Dezzy tag and, when there is one, the song (same tag as in chat). */
    fun postTags(song: ChatSong?): List<List<String>> = buildList {
        add(listOf("t", SocialUser.APP_TAG))
        song?.let { add(ChatCodec.songTag(it)) }
    }

    fun cleanText(text: String): String = text.trim().take(TEXT_MAX)

    /** Reads a post. Null for another kind, for comments and replies (any `e` tag), for posts not made with Dezzy, or empty ones. */
    fun parsePost(event: NostrEvent): SocialPost? {
        if (event.kind != Kinds.TEXT_NOTE || event.id.length != 64 || event.pubkey.length != 64) return null
        if (event.tagValues("e").isNotEmpty()) return null
        if (SocialUser.APP_TAG !in event.tagValues("t")) return null
        val text = cleanText(event.content)
        val song = ChatCodec.songOf(event.fullTag(ChatCodec.SONG_TAG))
        if (text.isEmpty() && song == null) return null
        return SocialPost(event.id, event.pubkey, event.createdAt, text, song)
    }

    /**
     * NIP-10 tags of a comment: the post as `root` (marker in the 4th place, empty relay hint) and its author as `p`.
     * When it answers another comment, that one is the `reply` and its author gets a `p` too.
     */
    fun commentTags(root: SocialPost, parent: SocialComment? = null): List<List<String>> = buildList {
        add(listOf("e", root.id, "", ROOT))
        if (parent != null) add(listOf("e", parent.id, "", REPLY))
        add(listOf("p", root.author))
        if (parent != null && parent.author != root.author) add(listOf("p", parent.author))
        add(listOf("t", SocialUser.APP_TAG))
    }

    /** Reads a comment. Without a `root` marker the first `e` tag counts as the root (the old NIP-10 positions). */
    fun parseComment(event: NostrEvent): SocialComment? {
        if (event.kind != Kinds.TEXT_NOTE || event.id.length != 64 || event.pubkey.length != 64) return null
        val eTags = event.tags.filter { it.size > 1 && it[0] == "e" && it[1].length == 64 }
        if (eTags.isEmpty()) return null
        val root = (eTags.firstOrNull { it.getOrNull(3) == ROOT } ?: eTags.first())[1]
        val parent = eTags.firstOrNull { it.getOrNull(3) == REPLY }?.get(1)
            ?: if (eTags.size > 1 && eTags.none { it.getOrNull(3) == ROOT }) eTags.last()[1] else null
        val text = cleanText(event.content)
        if (text.isEmpty()) return null
        return SocialComment(
            id = event.id,
            author = event.pubkey,
            root = root,
            createdAt = event.createdAt,
            text = text,
            parent = parent?.takeIf { it != root },
            postAuthor = event.tagValues("p").firstOrNull().orEmpty(),
        )
    }

    /** The tags of a like: the post and its author. */
    fun reactionTags(post: SocialPost): List<List<String>> =
        listOf(listOf("e", post.id), listOf("p", post.author), listOf("k", Kinds.TEXT_NOTE.toString()))

    /** Reads a like. The last `e` tag is the post (NIP-25). A "-" (dislike) is not a like. */
    fun parseReaction(event: NostrEvent): SocialReaction? {
        if (event.kind != Kinds.REACTION || event.id.length != 64 || event.pubkey.length != 64) return null
        if (event.content.trim() == "-") return null
        val postId = event.tagValues("e").lastOrNull()?.takeIf { it.length == 64 } ?: return null
        val postAuthor = event.tagValues("p").lastOrNull()?.takeIf { it.length == 64 } ?: return null
        return SocialReaction(event.id, event.pubkey, postId, postAuthor, event.createdAt)
    }

    /**
     * The comments of [rootId], oldest first, each answer right after its comment. Repeated ones and people in [hidden]
     * are dropped; an answer whose comment is missing is shown as a normal comment.
     */
    fun thread(rootId: String, comments: Collection<SocialComment>, hidden: Set<String> = emptySet()): List<ThreadItem> {
        val own = comments.filter { it.root == rootId && it.author !in hidden }.distinctBy { it.id }
            .sortedWith(compareBy({ it.createdAt }, { it.id }))
        val ids = own.map { it.id }.toSet()
        val answers = own.filter { it.parent != null && it.parent in ids }.groupBy { it.parent }
        val result = ArrayList<ThreadItem>(own.size)
        own.filter { it.parent == null || it.parent !in ids }.forEach { top ->
            result += ThreadItem(top, 0)
            answers[top.id].orEmpty().forEach { result += ThreadItem(it, 1) }
        }
        return result
    }

    /** The text that goes to Android's share sheet: the post and a link to the song, nothing about who made it. */
    fun shareText(post: SocialPost): String = buildString {
        if (post.text.isNotBlank()) append(post.text)
        post.song?.let {
            if (isNotEmpty()) append("\n\n")
            append(listOf(it.title, it.artist).filter(String::isNotBlank).joinToString(" · ")).append('\n').append(songLink(it.videoId))
        }
    }
}

/** Which posts the wall shows. */
object WallRules {
    /** Posts of the people I follow and mine; nobody muted, blocked or reported; no hidden post; newest first, no repeats. */
    fun visible(
        posts: Collection<SocialPost>,
        me: String?,
        following: Set<String>,
        hidden: Set<String>,
        hiddenPosts: Set<String>,
    ): List<SocialPost> = posts
        .filter { (it.author == me || it.author in following) && it.author !in hidden && it.id !in hiddenPosts }
        .distinctBy { it.id }
        .sortedWith(compareByDescending<SocialPost> { it.createdAt }.thenBy { it.id })

    /** The same, straight from relay events (replies and posts not made with Dezzy fall out when they are read). */
    fun fromEvents(
        events: Collection<NostrEvent>,
        me: String?,
        following: Set<String>,
        hidden: Set<String>,
        hiddenPosts: Set<String>,
    ): List<SocialPost> = visible(events.mapNotNull(PostCodec::parsePost), me, following, hidden, hiddenPosts)
}

object StatusCodec {
    const val D_TAG = "music"
    const val FALLBACK_SECONDS = 600L
    private const val MIN_SECONDS = 30L
    private const val MAX_SECONDS = 4 * 3600L
    private val videoParam = Regex("[?&]v=([A-Za-z0-9_-]{6,32})")

    fun text(title: String, artist: String): String =
        listOf(title.trim(), artist.trim()).filter { it.isNotEmpty() }.joinToString(" · ").take(200)

    /** When the status ends: when the song does, or ten minutes from now when that is not known. */
    fun expiry(now: Long, remainingSeconds: Long?): Long =
        now + if (remainingSeconds == null || remainingSeconds <= 0) FALLBACK_SECONDS else (remainingSeconds + 5).coerceIn(MIN_SECONDS, MAX_SECONDS)

    /** Tags of a status: `d` = `music`, `r` = the YouTube Music link and `expiration` (NIP-40). Without a song: only `d` (it clears). */
    fun tags(song: ChatSong?, expiresAt: Long): List<List<String>> = buildList {
        add(listOf("d", D_TAG))
        if (song != null) {
            add(listOf("r", PostCodec.songLink(song.videoId)))
            add(listOf("expiration", expiresAt.toString()))
        }
    }

    /** What a status says; null when it is not a music one, it is empty ("nothing playing") or it has run out. */
    fun parse(event: NostrEvent, now: Long): ListeningStatus? {
        if (event.kind != Kinds.USER_STATUS || event.tag("d") != D_TAG) return null
        val text = event.content.trim().take(200)
        if (text.isEmpty()) return null
        val link = event.tag("r")
        val expiresAt = event.tag("expiration")?.toLongOrNull() ?: (event.createdAt + FALLBACK_SECONDS)
        if (expiresAt <= now) return null
        val videoId = link?.let { videoParam.find(it)?.groupValues?.get(1) }
        return ListeningStatus(event.pubkey, text, videoId, expiresAt, event.createdAt)
    }

    /** Several relays may answer with old versions: only each person's newest counts, and an empty newest one means nothing. */
    fun latest(events: Collection<NostrEvent>, now: Long): Map<String, ListeningStatus> =
        events.filter { it.kind == Kinds.USER_STATUS && it.tag("d") == D_TAG }
            .groupBy { it.pubkey }
            .mapNotNull { (key, list) -> parse(list.maxBy { it.createdAt }, now)?.let { key to it } }
            .toMap()
}

/** Activity: what happened with my posts and my friends. */
object ActivityRules {
    enum class Bucket { TODAY, WEEK, EARLIER }

    /** People who liked one of my posts; [authors] are newest first. */
    @Immutable
    data class LikeGroup(val postId: String, val authors: List<String>, val latestAt: Long) {
        val first: String get() = authors.first()

        /** "Mariana and N more": how many are besides the first. */
        val others: Int get() = authors.size - 1
    }

    /** Likes on my posts grouped by post. My own likes and people in [hidden] do not count; newest group first. */
    fun groupLikes(reactions: Collection<SocialReaction>, me: String, hidden: Set<String>): List<LikeGroup> =
        reactions.filter { it.postAuthor == me && it.author != me && it.author !in hidden }
            .distinctBy { it.id }
            .groupBy { it.postId }
            .map { (postId, list) ->
                val newestFirst = list.sortedByDescending { it.createdAt }
                LikeGroup(postId, newestFirst.map { it.author }.distinct(), newestFirst.first().createdAt)
            }
            .sortedByDescending { it.latestAt }

    /** Today, the last 7 days (not counting today) or earlier, by the phone's calendar. */
    fun bucket(createdAt: Long, now: Long, zone: ZoneId = ZoneId.systemDefault()): Bucket {
        val day = Instant.ofEpochSecond(createdAt).atZone(zone).toLocalDate()
        val today = Instant.ofEpochSecond(now).atZone(zone).toLocalDate()
        return when {
            !day.isBefore(today) -> Bucket.TODAY
            day.isAfter(today.minusDays(7)) -> Bucket.WEEK
            else -> Bucket.EARLIER
        }
    }
}

/** One line of Activity (requests are shown apart, from the friends repository). */
@Immutable
sealed interface ActivityItem {
    val at: Long

    data class Likes(val group: ActivityRules.LikeGroup) : ActivityItem {
        override val at: Long get() = group.latestAt
    }

    data class Comment(val comment: SocialComment) : ActivityItem {
        override val at: Long get() = comment.createdAt
    }

    data class Invite(val peer: String, val code: String, override val at: Long) : ActivityItem
}
