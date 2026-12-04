// ClipsFriendsTest.kt: clips from friends over Nostr: the kind 22 event (public and friends-only), what is rejected, the sealed
// comments, the private message that carries the key (and that a chat never shows it), who the tab shows and the 15 seconds of the
// song. Also the tolerant reading of Loops comments.

package com.mochyy.mochymusic.clips

import com.mochyy.mochymusic.clips.loops.LoopsParse
import com.mochyy.mochymusic.p2p.nostr.GiftWrap
import com.mochyy.mochymusic.p2p.nostr.NostrEvent
import com.mochyy.mochymusic.p2p.nostr.NostrKeys
import com.mochyy.mochymusic.social.ChatCodec
import com.mochyy.mochymusic.social.ChatSong
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ClipsFriendsTest {
    private val alice = NostrKeys.generate()
    private val bob = NostrKeys.generate()
    private val hash = "a".repeat(64)
    private val keyHex = "b".repeat(64)
    private val nonceHex = "c".repeat(24)
    private val song = ChatSong("dQw4w9WgXcQ", "Never Gonna", "Rick", "https://i.ytimg.com/x.jpg")

    private fun draft(locked: Boolean = false, song: ChatSong? = this.song, url: String = "https://blossom.example/abc.mp4") = ClipDraft(
        caption = "  mi clip  ", url = url, poster = if (locked) null else "https://blossom.example/p.jpg", mime = "video/mp4",
        hash = hash, width = 720, height = 1280, durationSec = 12, song = song, songStartSec = 40, songLengthSec = 15,
        key = if (locked) keyHex else null, nonce = if (locked) nonceHex else null,
    )

    // ───────────── the event ─────────────

    @Test
    fun publicClipRoundTrips() {
        val event = ClipCodec.compose(alice, draft())
        assertEquals(22, event.kind)
        val clip = ClipCodec.parse(event)!!
        assertEquals(event.id, clip.id)
        assertEquals(alice.publicKey, clip.author)
        assertEquals("mi clip", clip.caption)
        assertEquals("https://blossom.example/abc.mp4", clip.url)
        assertEquals("https://blossom.example/p.jpg", clip.poster)
        assertEquals(720, clip.width)
        assertEquals(1280, clip.height)
        assertEquals(12, clip.durationSec)
        assertEquals("dQw4w9WgXcQ", clip.song?.videoId)
        assertEquals(40, clip.songStartSec)
        assertEquals(15, clip.songLengthSec)
        assertFalse(clip.isPrivate)
        assertNull(clip.key)
    }

    @Test
    fun privateClipCarriesKeyAndNonce() {
        val clip = ClipCodec.parse(ClipCodec.compose(alice, draft(locked = true)))!!
        assertTrue(clip.isPrivate)
        assertEquals(keyHex, clip.key)
        assertEquals(nonceHex, clip.nonce)
        assertNull(clip.poster)
    }

    @Test
    fun clipWithoutSongIsFine() {
        val clip = ClipCodec.parse(ClipCodec.compose(alice, draft(song = null)))!!
        assertNull(clip.song)
        assertEquals(ClipSegment.LENGTH_SEC, clip.songLengthSec)
    }

    @Test
    fun rejectsWhatIsNotAClipOfDezzy() {
        val ok = ClipCodec.compose(alice, draft())
        assertNull(ClipCodec.parse(NostrEvent.sign(alice, 1, ok.tags, "x")))
        assertNull(ClipCodec.parse(NostrEvent.sign(alice, 22, ok.tags.filterNot { it[0] == "t" }, "x")))
        assertNull(ClipCodec.parse(ClipCodec.compose(alice, draft(url = "http://insecure.example/a.mp4"))))
        assertNull(ClipCodec.parse(ClipCodec.compose(alice, draft().copy(hash = "zz"))))
        assertNull(ClipCodec.parse(NostrEvent.sign(alice, 22, ok.tags.filterNot { it[0] == "imeta" }, "x")))
    }

    @Test
    fun rejectsBrokenKeys() {
        assertNull(ClipCodec.parse(ClipCodec.compose(alice, draft(locked = true).copy(key = "short"))))
        assertNull(ClipCodec.parse(ClipCodec.compose(alice, draft(locked = true).copy(nonce = "12"))))
        val noAlgorithm = ClipCodec.compose(alice, draft(locked = true)).tags.filterNot { it[0] == "encryption-algorithm" }
        assertNull(ClipCodec.parse(NostrEvent.sign(alice, 22, noAlgorithm, "x")))
        val noNonce = ClipCodec.compose(alice, draft(locked = true)).tags.filterNot { it[0] == "decryption-nonce" }
        assertNull(ClipCodec.parse(NostrEvent.sign(alice, 22, noNonce, "x")))
    }

    @Test
    fun segmentIsClamped() {
        val tags = ClipCodec.compose(alice, draft()).tags.filterNot { it[0] == ClipCodec.SEGMENT_TAG } +
            listOf(listOf(ClipCodec.SEGMENT_TAG, "-5", "999"))
        val clip = ClipCodec.parse(NostrEvent.sign(alice, 22, tags, "x"))!!
        assertEquals(0, clip.songStartSec)
        assertEquals(60, clip.songLengthSec)
    }

    // ───────────── comments ─────────────

    @Test
    fun sealedCommentOpensOnlyWithTheKey() {
        val sealed = ClipCodec.seal("hola amigos", keyHex)
        assertFalse(sealed.contains("hola"))
        assertEquals("hola amigos", ClipCodec.open(sealed, keyHex))
        assertNull(ClipCodec.open(sealed, "d".repeat(64)))
        assertNull(ClipCodec.open("hola", keyHex))
        assertNull(ClipCodec.open("dzc1:zz", keyHex))
    }

    @Test
    fun publicCommentIsReadWithTheWallReader() {
        val clip = ClipCodec.parse(ClipCodec.compose(alice, draft()))!!
        val event = NostrEvent.sign(bob, 1, ClipCodec.commentTags(clip), ClipCodec.commentContent(clip, "  genial  "))
        val read = ClipCodec.readComment(event, clip)!!
        assertEquals("genial", read.text)
        assertEquals(bob.publicKey, read.author)
    }

    @Test
    fun privateCommentTravelsSealedAndIsReadWithTheClipKey() {
        val clip = ClipCodec.parse(ClipCodec.compose(alice, draft(locked = true)))!!
        val content = ClipCodec.commentContent(clip, "secreto")
        assertFalse(content.contains("secreto"))
        val event = NostrEvent.sign(bob, 1, ClipCodec.commentTags(clip), content)
        assertEquals("secreto", ClipCodec.readComment(event, clip)!!.text)
        // plain text on a private clip is not a comment
        assertNull(ClipCodec.readComment(NostrEvent.sign(bob, 1, ClipCodec.commentTags(clip), "texto plano"), clip))
    }

    @Test
    fun commentOnAnotherClipIsIgnored() {
        val clip = ClipCodec.parse(ClipCodec.compose(alice, draft()))!!
        val other = ClipCodec.parse(ClipCodec.compose(alice, draft(url = "https://blossom.example/other.mp4"), createdAt = 1L))!!
        val event = NostrEvent.sign(bob, 1, ClipCodec.commentTags(other), "hola")
        assertNull(ClipCodec.readComment(event, clip))
    }

    // ───────────── the key message ─────────────

    private fun privateEvent() = ClipCodec.compose(alice, draft(locked = true))

    @Test
    fun keyMessageCarriesTheSignedClip() {
        val event = privateEvent()
        val message = ClipCodec.keyMessage(alice.publicKey, event)
        val inner = ClipCodec.fromKeyMessage(message)!!
        assertEquals(event.id, inner.id)
    }

    @Test
    fun keyMessageFromAnotherSenderIsRejected() {
        val event = privateEvent()
        // bob claims alice's clip as his own message
        assertNull(ClipCodec.fromKeyMessage(ClipCodec.keyMessage(bob.publicKey, event)))
    }

    @Test
    fun chatNeverShowsTheKeyMessage() {
        val message = ClipCodec.keyMessage(alice.publicKey, privateEvent())
        assertNull(ChatCodec.parse(message, bob.publicKey))
        assertNull(ChatCodec.parse(message, alice.publicKey))
    }

    @Test
    fun keyMessageSurvivesAGiftWrap() {
        val event = privateEvent()
        val wrap = GiftWrap.wrap(ClipCodec.keyMessage(alice.publicKey, event), alice, bob.publicKey)
        val opened = GiftWrap.unwrap(wrap, bob)!!
        assertEquals(event.id, ClipCodec.fromKeyMessage(opened)?.id)
        assertNull(GiftWrap.unwrap(wrap, NostrKeys.generate()))
    }

    // ───────────── who the tab shows ─────────────

    private fun clipOf(author: NostrKeys, at: Long, url: String) =
        ClipCodec.parse(ClipCodec.compose(author, draft(url = url), createdAt = at))!!

    @Test
    fun tabShowsFollowedAndMineNewestFirstWithoutHidden() {
        val carol = NostrKeys.generate()
        val dave = NostrKeys.generate()
        val mine = clipOf(alice, 100, "https://b.example/1.mp4")
        val bobs = clipOf(bob, 300, "https://b.example/2.mp4")
        val carols = clipOf(carol, 200, "https://b.example/3.mp4")
        val daves = clipOf(dave, 400, "https://b.example/4.mp4")
        val all = listOf(mine, bobs, carols, daves, bobs)
        val shown = FriendClipRules.visible(all, alice.publicKey, setOf(bob.publicKey, carol.publicKey), setOf(carol.publicKey))
        assertEquals(listOf(bobs.id, mine.id), shown.map { it.id })
    }

    @Test
    fun tabWithoutAccountShowsOnlyFollowed() {
        val bobs = clipOf(bob, 300, "https://b.example/2.mp4")
        assertEquals(listOf(bobs.id), FriendClipRules.visible(listOf(bobs), null, setOf(bob.publicKey), emptySet()).map { it.id })
        assertTrue(FriendClipRules.visible(listOf(bobs), null, emptySet(), emptySet()).isEmpty())
    }

    // ───────────── the 15 seconds ─────────────

    @Test
    fun withoutLyricsItStartsAt30Percent() {
        assertEquals(60 to 15, ClipSegment.pick(200, null))
        assertEquals(60 to 15, ClipSegment.pick(200, listOf(0L to "una")))
    }

    @Test
    fun theChorusIsTheLineSungMostOften() {
        val lines = listOf(
            5_000L to "primera estrofa larga",
            30_000L to "este es el coro que se repite",
            45_000L to "segunda estrofa distinta",
            70_000L to "Este es el coro, que se repite!",
            90_000L to "final de la cancion",
        )
        assertEquals(29 to 15, ClipSegment.pick(200, lines))
    }

    @Test
    fun shortSongsAndLimitsAreRespected() {
        assertEquals(0 to 10, ClipSegment.pick(10, null))
        assertEquals(0 to 15, ClipSegment.pick(0, null))
        assertEquals(15 to 15, ClipSegment.pick(30, listOf(
            29_000L to "linea repetida en la cancion", 1_000L to "otra linea cualquiera aqui",
            29_000L to "linea repetida en la cancion", 2_000L to "una linea mas para el total",
        )))
    }

    // ───────────── Loops comments ─────────────

    @Test
    fun loopsCommentsAreReadWithMissingFieldsAndTombstonesSkipped() {
        val page = LoopsParse.comments(
            """{"data":[
              {"id":"1","caption":"hola","account":{"username":"vale","name":"Valeria","avatar":"https://x/a.jpg"},"likes":3,"replies":1},
              {"id":"2","caption":"borrado","tombstone":true},
              {"id":"3"},
              {"id":"4","caption":"sin cuenta"},
              {"caption":"sin id"}
            ],"meta":{"next_cursor":"abc"}}""",
        )
        assertEquals(listOf("1", "4"), page.comments.map { it.id })
        assertEquals("Valeria", page.comments[0].displayName)
        assertEquals(3L, page.comments[0].likes)
        assertEquals("", page.comments[1].username)
        assertEquals("abc", page.nextCursor)
    }

    @Test
    fun loopsCommentsAcceptGarbage() {
        assertTrue(LoopsParse.comments("not json").comments.isEmpty())
        assertTrue(LoopsParse.comments("{}").comments.isEmpty())
        assertNotNull(LoopsParse.comments("[]"))
    }
}
