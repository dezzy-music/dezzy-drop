// WallTest.kt: wall posts, comments (NIP-10), reactions, listening status (NIP-38), wall filter and activity grouping

package com.mochyy.mochymusic.social

import com.mochyy.mochymusic.p2p.nostr.Kinds
import com.mochyy.mochymusic.p2p.nostr.NostrEvent
import com.mochyy.mochymusic.p2p.nostr.NostrKeys
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId

class WallTest {
    private val alice = NostrKeys.generate()
    private val bob = NostrKeys.generate()
    private val carol = NostrKeys.generate()
    private val song = ChatSong("dQw4w9WgXcQ", "Never Gonna Give You Up", "Rick Astley", "https://i.ytimg.com/vi/dQw4w9WgXcQ/hq.jpg")

    private fun postEvent(keys: NostrKeys, text: String, song: ChatSong? = null, at: Long = 1_700_000_000) =
        NostrEvent.sign(keys, Kinds.TEXT_NOTE, PostCodec.postTags(song), text, at)

    @Test
    fun post_with_song_round_trip() {
        val event = postEvent(alice, "  buenisima  ", song)
        val post = PostCodec.parsePost(event)
        assertNotNull(post)
        assertEquals(alice.publicKey, post!!.author)
        assertEquals("buenisima", post.text)
        assertEquals(song.videoId, post.song?.videoId)
        assertEquals(song.title, post.song?.title)
    }

    @Test
    fun post_without_text_needs_a_song_and_the_dezzy_tag() {
        assertNull(PostCodec.parsePost(postEvent(alice, "   ")))
        assertNotNull(PostCodec.parsePost(postEvent(alice, "", song)))
        val foreign = NostrEvent.sign(alice, Kinds.TEXT_NOTE, emptyList(), "hola", 1_700_000_000)
        assertNull(PostCodec.parsePost(foreign))
    }

    @Test
    fun text_is_cut_at_the_maximum() {
        val post = PostCodec.parsePost(postEvent(alice, "a".repeat(PostCodec.TEXT_MAX + 50)))
        assertEquals(PostCodec.TEXT_MAX, post!!.text.length)
    }

    @Test
    fun comment_has_nip10_tags_and_is_not_a_post() {
        val root = PostCodec.parsePost(postEvent(alice, "hola"))!!
        val event = NostrEvent.sign(bob, Kinds.TEXT_NOTE, PostCodec.commentTags(root), "yo tambien", 1_700_000_100)
        val rootTag = event.tags.first { it[0] == "e" }
        assertEquals(listOf("e", root.id, "", "root"), rootTag)
        assertEquals(listOf(alice.publicKey), event.tagValues("p"))
        assertNull(PostCodec.parsePost(event))
        val comment = PostCodec.parseComment(event)!!
        assertEquals(root.id, comment.root)
        assertNull(comment.parent)
        assertEquals(alice.publicKey, comment.postAuthor)
    }

    @Test
    fun answer_to_a_comment_marks_reply_and_tags_both_authors() {
        val root = PostCodec.parsePost(postEvent(alice, "hola"))!!
        val first = PostCodec.parseComment(NostrEvent.sign(bob, Kinds.TEXT_NOTE, PostCodec.commentTags(root), "uno", 1_700_000_100))!!
        val answer = NostrEvent.sign(carol, Kinds.TEXT_NOTE, PostCodec.commentTags(root, first), "dos", 1_700_000_200)
        assertTrue(answer.tags.contains(listOf("e", first.id, "", "reply")))
        assertEquals(setOf(alice.publicKey, bob.publicKey), answer.tagValues("p").toSet())
        assertEquals(first.id, PostCodec.parseComment(answer)!!.parent)
    }

    @Test
    fun thread_orders_answers_after_their_comment_and_hides_people() {
        val root = PostCodec.parsePost(postEvent(alice, "hola"))!!
        val c1 = SocialComment("1".repeat(64), bob.publicKey, root.id, 100, "uno")
        val c2 = SocialComment("2".repeat(64), carol.publicKey, root.id, 200, "dos")
        val a1 = SocialComment("3".repeat(64), alice.publicKey, root.id, 300, "respuesta", parent = c1.id)
        val orphan = SocialComment("4".repeat(64), alice.publicKey, root.id, 400, "huerfano", parent = "9".repeat(64))
        val other = SocialComment("5".repeat(64), alice.publicKey, "8".repeat(64), 50, "otra publicacion")
        val thread = PostCodec.thread(root.id, listOf(a1, c2, c1, orphan, other, c1))
        assertEquals(listOf(c1.id, a1.id, c2.id, orphan.id), thread.map { it.comment.id })
        assertEquals(listOf(0, 1, 0, 0), thread.map { it.depth })
        val hidden = PostCodec.thread(root.id, listOf(c1, c2, a1), hidden = setOf(bob.publicKey))
        assertEquals(listOf(a1.id, c2.id), hidden.map { it.comment.id }.sortedBy { if (it == a1.id) 0 else 1 })
    }

    @Test
    fun like_is_read_and_a_dislike_is_not() {
        val post = PostCodec.parsePost(postEvent(alice, "hola"))!!
        val like = NostrEvent.sign(bob, Kinds.REACTION, PostCodec.reactionTags(post), "+", 1_700_000_100)
        val read = PostCodec.parseReaction(like)!!
        assertEquals(post.id, read.postId)
        assertEquals(alice.publicKey, read.postAuthor)
        assertEquals(bob.publicKey, read.author)
        val dislike = NostrEvent.sign(bob, Kinds.REACTION, PostCodec.reactionTags(post), "-", 1_700_000_100)
        assertNull(PostCodec.parseReaction(dislike))
    }

    // NIP-38

    private fun status(keys: NostrKeys, text: String, at: Long, expires: Long?, d: String = StatusCodec.D_TAG): NostrEvent {
        val tags = buildList {
            add(listOf("d", d))
            if (text.isNotEmpty()) add(listOf("r", PostCodec.songLink("dQw4w9WgXcQ")))
            if (expires != null) add(listOf("expiration", expires.toString()))
        }
        return NostrEvent.sign(keys, Kinds.USER_STATUS, tags, text, at)
    }

    @Test
    fun live_status_is_read_with_its_song() {
        val now = 1_700_000_000L
        val read = StatusCodec.parse(status(alice, "Never Gonna Give You Up · Rick Astley", now - 10, now + 200), now)
        assertNotNull(read)
        assertEquals("Never Gonna Give You Up · Rick Astley", read!!.text)
        assertEquals("dQw4w9WgXcQ", read.videoId)
        assertTrue(read.isLive(now))
    }

    @Test
    fun expired_status_is_ignored() {
        val now = 1_700_000_000L
        assertNull(StatusCodec.parse(status(alice, "x · y", now - 500, now - 1), now))
    }

    @Test
    fun empty_status_means_nothing_and_only_the_music_d_tag_counts() {
        val now = 1_700_000_000L
        assertNull(StatusCodec.parse(status(alice, "", now, null), now))
        assertNull(StatusCodec.parse(status(alice, "x · y", now, now + 100, d = "general"), now))
    }

    @Test
    fun newest_status_wins_and_an_empty_newest_clears() {
        val now = 1_700_000_000L
        val old = status(alice, "a · b", now - 100, now + 500)
        val cleared = status(alice, "", now - 10, null)
        val other = status(bob, "c · d", now - 20, now + 300)
        val result = StatusCodec.latest(listOf(old, cleared, other), now)
        assertNull(result[alice.publicKey])
        assertEquals("c · d", result[bob.publicKey]?.text)
    }

    @Test
    fun expiry_uses_remaining_time_or_ten_minutes() {
        assertEquals(1_000L + StatusCodec.FALLBACK_SECONDS, StatusCodec.expiry(1_000L, null))
        assertEquals(1_000L + StatusCodec.FALLBACK_SECONDS, StatusCodec.expiry(1_000L, 0))
        assertEquals(1_000L + 185L, StatusCodec.expiry(1_000L, 180))
    }

    @Test
    fun status_tags_without_song_only_have_d() {
        assertEquals(listOf(listOf("d", "music")), StatusCodec.tags(null, 0))
        val tags = StatusCodec.tags(song, 5_000)
        assertTrue(tags.contains(listOf("expiration", "5000")))
        assertTrue(tags.any { it[0] == "r" && it[1].endsWith(song.videoId) })
    }

    // wall

    @Test
    fun wall_drops_blocked_muted_hidden_strangers_and_replies() {
        val mine = postEvent(alice, "mia", at = 100)
        val friend = postEvent(bob, "amigo", at = 300)
        val muted = postEvent(carol, "silenciado", at = 250)
        val stranger = postEvent(NostrKeys.generate(), "desconocido", at = 260)
        val rootPost = PostCodec.parsePost(friend)!!
        val reply = NostrEvent.sign(bob, Kinds.TEXT_NOTE, PostCodec.commentTags(rootPost), "respuesta", 400)
        val hiddenPost = postEvent(bob, "oculto", at = 280)
        val posts = WallRules.fromEvents(
            listOf(mine, friend, muted, stranger, reply, hiddenPost),
            me = alice.publicKey,
            following = setOf(bob.publicKey, carol.publicKey),
            hidden = setOf(carol.publicKey),
            hiddenPosts = setOf(hiddenPost.id),
        )
        assertEquals(listOf(friend.id, mine.id), posts.map { it.id })
    }

    @Test
    fun wall_is_newest_first_without_repeats() {
        val a = postEvent(bob, "a", at = 100)
        val b = postEvent(bob, "b", at = 200)
        val posts = WallRules.fromEvents(listOf(a, b, a), alice.publicKey, setOf(bob.publicKey), emptySet(), emptySet())
        assertEquals(listOf(b.id, a.id), posts.map { it.id })
    }

    // activity

    private fun like(id: Char, author: String, post: String, to: String, at: Long) =
        SocialReaction(id.toString().repeat(64), author, post, to, at)

    @Test
    fun likes_are_grouped_by_post_with_first_and_others() {
        val me = alice.publicKey
        val reactions = listOf(
            like('1', bob.publicKey, "p1", me, 100),
            like('2', carol.publicKey, "p1", me, 200),
            like('3', "d".repeat(64), "p1", me, 150),
            like('4', bob.publicKey, "p2", me, 50),
            like('5', me, "p1", me, 300),
            like('6', bob.publicKey, "p3", carol.publicKey, 400),
        )
        val groups = ActivityRules.groupLikes(reactions, me, hidden = emptySet())
        assertEquals(listOf("p1", "p2"), groups.map { it.postId })
        val p1 = groups.first()
        assertEquals(carol.publicKey, p1.first)
        assertEquals(2, p1.others)
        assertEquals(200L, p1.latestAt)
        assertEquals(0, groups.last().others)
    }

    @Test
    fun hidden_people_do_not_count_in_likes() {
        val me = alice.publicKey
        val reactions = listOf(like('1', bob.publicKey, "p1", me, 100), like('2', carol.publicKey, "p1", me, 200))
        val groups = ActivityRules.groupLikes(reactions, me, hidden = setOf(carol.publicKey))
        assertEquals(listOf(bob.publicKey), groups.single().authors)
    }

    @Test
    fun activity_buckets_follow_the_calendar() {
        val zone = ZoneId.of("UTC")
        val now = 1_700_000_000L // 2023-11-14 22:13 UTC
        val day = 86_400L
        assertEquals(ActivityRules.Bucket.TODAY, ActivityRules.bucket(now - 3_600, now, zone))
        assertEquals(ActivityRules.Bucket.WEEK, ActivityRules.bucket(now - day, now, zone))
        assertEquals(ActivityRules.Bucket.WEEK, ActivityRules.bucket(now - 6 * day, now, zone))
        assertEquals(ActivityRules.Bucket.EARLIER, ActivityRules.bucket(now - 30 * day, now, zone))
    }
}
