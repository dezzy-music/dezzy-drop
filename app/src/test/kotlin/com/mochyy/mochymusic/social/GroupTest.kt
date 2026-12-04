// GroupTest.kt: group chats (NIP-17 with several people): the stable id, the group rumor with `p` and `subject`, changes of the group that are
// not bubbles, the limit of 25, and who may join (friends only, nobody blocked).

package com.mochyy.mochymusic.social

import com.mochyy.mochymusic.p2p.nostr.GiftWrap
import com.mochyy.mochymusic.p2p.nostr.Kinds
import com.mochyy.mochymusic.p2p.nostr.NostrEvent
import com.mochyy.mochymusic.p2p.nostr.NostrKeys
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GroupTest {
    private val ana = NostrKeys.generate()
    private val leo = NostrKeys.generate()
    private val mari = NostrKeys.generate()

    private fun group(): ChatGroup {
        val members = listOf(ana.publicKey, leo.publicKey, mari.publicKey).sorted()
        return ChatGroup(GroupRules.idOf(members), "Los del viernes", "", members, 1_700_000_000)
    }

    private fun key(n: Int) = n.toString(16).padStart(64, '0')

    @Test
    fun the_id_does_not_depend_on_the_order() {
        val a = GroupRules.idOf(listOf(ana.publicKey, leo.publicKey, mari.publicKey))
        val b = GroupRules.idOf(listOf(mari.publicKey, ana.publicKey, leo.publicKey, ana.publicKey))
        assertEquals(a, b)
        assertEquals(64, a.length)
        assertFalse(a == GroupRules.idOf(listOf(ana.publicKey, leo.publicKey)))
    }

    @Test
    fun a_group_rumor_has_a_p_tag_per_member_and_the_subject() {
        val g = group()
        val (rumor, message) = GroupCodec.compose(ana.publicKey, g, "hola a todos", null, null, 1_700_000_100)
        assertEquals(Kinds.CHAT_MESSAGE, rumor.kind)
        assertEquals(setOf(leo.publicKey, mari.publicKey), rumor.tagValues("p").toSet())
        assertEquals("Los del viernes", rumor.tag("subject"))
        assertEquals(rumor.id, message.id)
    }

    @Test
    fun every_member_reads_the_message_as_the_same_group() {
        val g = group()
        val (rumor, _) = GroupCodec.compose(ana.publicKey, g, "hola", ChatSong("dQw4w9WgXcQ", "Title", "Artist", null), "abcd12", 1_700_000_100)
        for (member in listOf(leo, mari)) {
            val opened = GiftWrap.unwrap(GiftWrap.wrap(rumor, ana, member.publicKey), member)
            assertNotNull(opened)
            val read = GroupCodec.parse(opened!!, member.publicKey)
            assertNotNull(read)
            assertEquals(g.id, read!!.id)
            assertEquals("Los del viernes", read.name)
            assertEquals(g.members, read.members)
            assertEquals(ana.publicKey, read.message.sender)
            assertFalse(read.message.fromMe)
            assertEquals("hola", read.message.text)
            assertEquals("dQw4w9WgXcQ", read.message.song?.videoId)
            assertEquals("ABCD12", read.message.invite)
            assertEquals(g.id, read.message.peer)
        }
        // my own copy
        val mine = GroupCodec.parse(GiftWrap.unwrap(GiftWrap.wrap(rumor, ana, ana.publicKey), ana)!!, ana.publicKey)!!
        assertTrue(mine.message.fromMe)
        assertEquals(g.id, mine.id)
    }

    @Test
    fun a_group_voice_note_keeps_its_group() {
        val g = group()
        val voice = ChatVoice("https://example.com/a", "a".repeat(64), "b".repeat(24), "c".repeat(64), 9)
        val (rumor, message) = GroupCodec.composeVoice(ana.publicKey, g, voice, 1_700_000_100)
        assertEquals(Kinds.FILE_MESSAGE, rumor.kind)
        assertEquals(rumor.id, message.id)
        val read = GroupCodec.parse(rumor, leo.publicKey)!!
        assertEquals(g.id, read.id)
        assertEquals(9, read.message.voice?.seconds)
    }

    @Test
    fun a_retry_rebuilds_the_same_rumor() {
        val g = group()
        val (rumor, message) = GroupCodec.compose(ana.publicKey, g, "hola", null, null, 1_700_000_100)
        assertEquals(rumor.id, GroupCodec.rumorOf(ana.publicKey, message, g).id)
    }

    @Test
    fun a_chat_with_one_person_is_not_a_group() {
        val (rumor, _) = ChatCodec.compose(ana.publicKey, leo.publicKey, "hola", null, null, 1_700_000_100)
        assertNull(GroupCodec.parse(rumor, leo.publicKey))
        assertNull(GroupCodec.parse(rumor, ana.publicKey))
    }

    @Test
    fun changes_of_the_group_are_not_bubbles() {
        val g = group()
        val (rumor, own) = GroupCodec.eventRumor(ana.publicKey, g, GroupCodec.CREATED, emptyList(), 1_700_000_050)
        // the chat of one person never shows it as a message
        assertNull(ChatCodec.parse(rumor, leo.publicKey))
        val read = GroupCodec.parse(rumor, leo.publicKey)!!
        assertEquals(GroupCodec.CREATED, read.message.event?.type)
        assertEquals("", read.message.text)
        assertEquals(g.id, read.id)
        assertEquals(own.id, read.message.id)
        val added = GroupCodec.parse(GroupCodec.eventRumor(ana.publicKey, g, GroupCodec.ADDED, listOf(mari.publicKey), 1_700_000_060).first, leo.publicKey)!!
        assertEquals(listOf(mari.publicKey), added.message.event?.who)
    }

    @Test
    fun other_control_messages_are_not_group_events() {
        val clip = NostrEvent.rumor(
            ana.publicKey, Kinds.CHAT_MESSAGE,
            listOf(listOf("p", leo.publicKey), listOf("p", mari.publicKey), listOf(SocialUser.APP_TAG, "clip")), "", 1_700_000_100,
        )
        assertNull(GroupCodec.parse(clip, leo.publicKey))
        val unknown = NostrEvent.rumor(
            ana.publicKey, Kinds.CHAT_MESSAGE,
            listOf(listOf("p", leo.publicKey), listOf("p", mari.publicKey), listOf(SocialUser.APP_TAG, "group")), "", 1_700_000_100,
        )
        // says it is a group change but has no valid change
        assertNull(GroupCodec.parse(unknown, leo.publicKey))
    }

    @Test
    fun more_than_25_people_is_not_read() {
        val many = (1..25).map { key(it) }
        val rumor = NostrEvent.rumor(ana.publicKey, Kinds.CHAT_MESSAGE, many.map { listOf("p", it) } + listOf(listOf("p", leo.publicKey)), "hola", 1_700_000_100)
        assertNull(GroupCodec.parse(rumor, leo.publicKey))
    }

    @Test
    fun the_group_is_full_at_25_people() {
        val me = key(1000)
        val friends = (1..40).map { key(it) }.toSet()
        val first = GroupRules.eligible(emptyList(), friends, me, friends, emptySet())
        assertEquals(24, first.size)
        val current = first + me
        assertEquals(25, current.size)
        assertTrue(GroupRules.eligible(current, friends, me, friends, emptySet()).isEmpty())
        // with 20 inside only 5 more fit
        assertEquals(5, GroupRules.eligible((1..19).map { key(it) } + me, (20..40).map { key(it) }, me, friends, emptySet()).size)
    }

    @Test
    fun only_friends_and_nobody_blocked_can_join() {
        val me = key(1000)
        val friends = setOf(key(1), key(2), key(3))
        val picked = GroupRules.eligible(
            current = listOf(key(1)),
            candidates = listOf(key(1), key(2), key(3), key(4), me, key(2), "not-a-key"),
            me = me,
            friends = friends,
            blocked = setOf(key(3)),
        )
        // key(1) is in already, key(3) is blocked, key(4) is a stranger, me and the repeat and the bad key are out
        assertEquals(listOf(key(2)), picked)
    }

    @Test
    fun changes_update_the_group_and_old_ones_are_ignored() {
        val g = group()
        val me = ana.publicKey
        val renamed = GroupCodec.parse(GroupCodec.eventRumor(leo.publicKey, g.copy(name = "Viernes"), GroupCodec.RENAMED, emptyList(), g.updatedAt + 10).first, me)!!
        val after = GroupCodec.applyEvent(g, renamed, me)
        assertEquals("Viernes", after.name)
        assertEquals(g.updatedAt + 10, after.updatedAt)
        // an older change does nothing
        val old = GroupCodec.parse(GroupCodec.eventRumor(leo.publicKey, g.copy(name = "Antiguo"), GroupCodec.RENAMED, emptyList(), g.updatedAt + 5).first, me)!!
        assertEquals("Viernes", GroupCodec.applyEvent(after, old, me).name)
        // someone leaves
        val left = GroupCodec.parse(
            GroupCodec.eventRumor(mari.publicKey, g.copy(members = g.members.filter { it != mari.publicKey }), GroupCodec.LEFT, listOf(mari.publicKey), g.updatedAt + 20).first,
            me,
        )!!
        val without = GroupCodec.applyEvent(after, left, me)
        assertEquals(setOf(ana.publicKey, leo.publicKey), without.members.toSet())
        assertFalse(without.left)
    }

    @Test
    fun my_own_goodbye_marks_the_group_as_left() {
        val g = group()
        val me = ana.publicKey
        val rest = g.copy(members = g.members.filter { it != me })
        val event = GroupCodec.parse(GroupCodec.eventRumor(me, rest, GroupCodec.LEFT, listOf(me), g.updatedAt + 30).first, me)!!
        val after = GroupCodec.applyEvent(g, event, me)
        assertTrue(after.left)
        assertFalse(me in after.members)
    }
}
