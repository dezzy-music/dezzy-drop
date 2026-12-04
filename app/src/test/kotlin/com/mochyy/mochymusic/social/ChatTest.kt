// ChatTest.kt: NIP-17 chat messages (wrap/open, third key, song and invite tags) and the pure chat rules

package com.mochyy.mochymusic.social

import com.mochyy.mochymusic.p2p.nostr.GiftWrap
import com.mochyy.mochymusic.p2p.nostr.Kinds
import com.mochyy.mochymusic.p2p.nostr.NostrKeys
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatTest {
    private val alice = NostrKeys.generate()
    private val bob = NostrKeys.generate()
    private val carol = NostrKeys.generate()

    private fun msg(id: String, at: Long, fromMe: Boolean = false, status: SendStatus = SendStatus.SENT) =
        ChatMessage(id, bob.publicKey, fromMe, at, text = id, status = status)

    @Test
    fun kind14_round_trip_between_two_keys() {
        val (rumor, sent) = ChatCodec.compose(alice.publicKey, bob.publicKey, "hola", null, null, 1_700_000_000)
        assertEquals(Kinds.CHAT_MESSAGE, rumor.kind)
        val wrap = GiftWrap.wrap(rumor, alice, bob.publicKey)
        val opened = GiftWrap.unwrap(wrap, bob)
        assertNotNull(opened)
        assertEquals(rumor.id, opened!!.id)
        val read = ChatCodec.parse(opened, bob.publicKey)
        assertNotNull(read)
        assertEquals(alice.publicKey, read!!.peer)
        assertFalse(read.fromMe)
        assertEquals("hola", read.text)
        assertEquals(sent.id, read.id)
    }

    @Test
    fun my_own_copy_is_read_as_mine() {
        val (rumor, _) = ChatCodec.compose(alice.publicKey, bob.publicKey, "hola", null, null, 1_700_000_000)
        val copy = GiftWrap.unwrap(GiftWrap.wrap(rumor, alice, alice.publicKey), alice)!!
        val read = ChatCodec.parse(copy, alice.publicKey)!!
        assertTrue(read.fromMe)
        assertEquals(bob.publicKey, read.peer)
    }

    @Test
    fun a_third_key_cannot_open_it() {
        val (rumor, _) = ChatCodec.compose(alice.publicKey, bob.publicKey, "secreto", null, null, 1_700_000_000)
        assertNull(GiftWrap.unwrap(GiftWrap.wrap(rumor, alice, bob.publicKey), carol))
    }

    @Test
    fun song_and_invite_survive_the_trip() {
        val song = ChatSong("dQw4w9WgXcQ", "Title", "Artist", null)
        val (rumor, _) = ChatCodec.compose(alice.publicKey, bob.publicKey, "", song, "abcd12", 1_700_000_000)
        val read = ChatCodec.parse(GiftWrap.unwrap(GiftWrap.wrap(rumor, alice, bob.publicKey), bob)!!, bob.publicKey)!!
        assertEquals("dQw4w9WgXcQ", read.song?.videoId)
        assertEquals("Title", read.song?.title)
        assertEquals("ABCD12", read.invite)
    }

    @Test
    fun merge_dedupes_and_orders() {
        val merged = ChatRules.merge(listOf(msg("b", 20, status = SendStatus.SENT)), listOf(msg("c", 30), msg("a", 10), msg("b", 20, status = SendStatus.FAILED), msg("a", 10)))
        assertEquals(listOf("a", "b", "c"), merged.map { it.id })
        assertEquals(SendStatus.SENT, merged[1].status)
    }

    @Test
    fun merge_keeps_only_the_newest() {
        val merged = ChatRules.merge(emptyList(), (1..10).map { msg("m$it", it.toLong()) }, max = 4)
        assertEquals(listOf("m7", "m8", "m9", "m10"), merged.map { it.id })
    }

    @Test
    fun blocked_never_gets_through() {
        assertNull(ChatRules.stateForIncoming(null, blocked = true, whoCanWrite = WhoCanWrite.EVERYONE, isFriend = true))
    }

    @Test
    fun friends_only_sends_strangers_to_requests() {
        assertEquals(ChatState.REQUEST, ChatRules.stateForIncoming(null, false, WhoCanWrite.FRIENDS, isFriend = false))
        assertEquals(ChatState.NORMAL, ChatRules.stateForIncoming(null, false, WhoCanWrite.FRIENDS, isFriend = true))
        assertEquals(ChatState.NORMAL, ChatRules.stateForIncoming(null, false, WhoCanWrite.EVERYONE, isFriend = false))
        assertEquals(ChatState.NORMAL, ChatRules.stateForIncoming(ChatState.NORMAL, false, WhoCanWrite.FRIENDS, isFriend = false))
    }

    @Test
    fun deleted_request_stays_hidden() {
        assertNull(ChatRules.stateForIncoming(ChatState.HIDDEN, false, WhoCanWrite.FRIENDS, isFriend = false))
    }

    @Test
    fun views_split_chats_and_requests_and_hide_blocked() {
        fun thread(peer: String, state: ChatState) = ChatThread(alice.publicKey, peer, state, messages = listOf(msg("x", 5).copy(peer = peer)))
        val views = ChatRules.views(
            listOf(thread("a", ChatState.NORMAL), thread("r", ChatState.REQUEST), thread("b", ChatState.NORMAL), thread("h", ChatState.HIDDEN)),
            blocked = setOf("b"),
            friends = emptySet(),
        )
        assertEquals(listOf("a"), views.chats.map { it.peer })
        assertEquals(listOf("r"), views.requests.map { it.peer })
    }
}
