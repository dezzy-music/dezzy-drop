// SocialHomeTest.kt: "your people" on Home: the order of the circles, statuses that ran out, the urgent pill, the one-line version,
// the invitation without an account, and "Show on Home" off.

package com.mochyy.mochymusic.social

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SocialHomeTest {
    private val now = 1_700_000_000L
    private val me = "a".repeat(64)

    private fun status(key: String, createdAt: Long, expiresAt: Long = now + 600) =
        ListeningStatus(key, "Luz de neón · Kali Uchis", "abcdefghijk", expiresAt, createdAt)

    private fun missed(peer: String, at: Long, fromMe: Boolean = false, outcome: CallOutcome = CallOutcome.MISSED) =
        ChatSummary(peer, ChatMessage("id$at", peer, fromMe, at, call = CallLog(outcome, outgoing = fromMe)), 1)

    @Test
    fun circles_come_most_recent_first_and_never_include_me() {
        val statuses = listOf(status("b", now - 300), status("c", now - 10), status(me, now - 5), status("d", now - 100)).associateBy { it.pubkey }
        val out = SocialHomeRules.friendCircles(statuses, listOf("b", "c", "d", me), emptySet(), me, now)
        assertEquals(listOf("c", "d", "b"), out.map { it.pubkey })
    }

    @Test
    fun blocked_or_muted_people_and_non_friends_never_show() {
        val statuses = listOf(status("b", now - 1), status("c", now - 2), status("x", now - 3)).associateBy { it.pubkey }
        val out = SocialHomeRules.friendCircles(statuses, listOf("b", "c"), setOf("b"), me, now)
        assertEquals(listOf("c"), out.map { it.pubkey })
    }

    @Test
    fun a_status_that_ran_out_does_not_show() {
        val statuses = listOf(status("b", now - 1000, expiresAt = now - 1), status("c", now - 2)).associateBy { it.pubkey }
        val out = SocialHomeRules.friendCircles(statuses, listOf("b", "c"), emptySet(), me, now)
        assertEquals(listOf("c"), out.map { it.pubkey })
    }

    @Test
    fun a_group_shows_when_a_member_other_than_me_listens() {
        val g = ChatGroup("g1", "Los del viernes", "", listOf(me, "b", "c"), now)
        val quiet = ChatGroup("g2", "Otros", "", listOf(me, "z"), now)
        val left = ChatGroup("g3", "Salí", "", listOf(me, "b"), now, leftAt = now)
        val circles = listOf(status("b", now - 50), status("c", now - 5))
        val out = SocialHomeRules.groupsWithMusic(listOf(g, quiet, left), circles, me)
        assertEquals(listOf("g1"), out.map { it.group.id })
        assertEquals("c", out.first().status.pubkey)
    }

    @Test
    fun urgent_prefers_a_missed_call_then_requests_then_nothing() {
        val call = SocialHomeRules.missedCall(listOf(missed("b", now - 300)), emptySet(), now)!!
        val requests = listOf(SocialRequest("r", now - 60))
        assertEquals(call, SocialHomeRules.urgent(call, requests, 0))
        assertEquals(HomeUrgent.Requests(1, "r", now - 60), SocialHomeRules.urgent(null, requests, 0))
        assertNull(SocialHomeRules.urgent(null, emptyList(), 0))
    }

    @Test
    fun only_a_recent_incoming_missed_call_counts() {
        assertNull(SocialHomeRules.missedCall(listOf(missed("b", now - 25 * 3600)), emptySet(), now))
        assertNull(SocialHomeRules.missedCall(listOf(missed("b", now - 60, fromMe = true)), emptySet(), now))
        assertNull(SocialHomeRules.missedCall(listOf(missed("b", now - 60, outcome = CallOutcome.DONE)), emptySet(), now))
        assertNull(SocialHomeRules.missedCall(listOf(missed("g1", now - 60)), setOf("g1"), now))
        assertEquals("c", SocialHomeRules.missedCall(listOf(missed("b", now - 600), missed("c", now - 60)), emptySet(), now)!!.peer)
    }

    @Test
    fun a_dismissed_urgent_thing_stays_hidden_until_something_newer() {
        val call = HomeUrgent.MissedCall("b", false, now - 300)
        val requests = listOf(SocialRequest("r", now - 600))
        // closing the call hides it, and the older request does not take its place
        assertNull(SocialHomeRules.urgent(call, requests, call.at))
        // a newer request does show
        val newer = listOf(SocialRequest("r", now - 600), SocialRequest("s", now - 10))
        assertEquals(HomeUrgent.Requests(2, "s", now - 10), SocialHomeRules.urgent(call, newer, call.at))
        // a newer call shows
        val again = HomeUrgent.MissedCall("b", true, now - 5)
        assertEquals(again, SocialHomeRules.urgent(again, requests, call.at))
    }

    @Test
    fun the_row_shrinks_to_a_line_when_nobody_listens() {
        assertEquals(HomeSocialMode.COMPACT, SocialHomeRules.mode(show = true, hasAccount = true, inviteClosed = false, someoneListening = false))
        assertEquals(HomeSocialMode.CIRCLES, SocialHomeRules.mode(show = true, hasAccount = true, inviteClosed = false, someoneListening = true))
    }

    @Test
    fun without_an_account_the_invitation_shows_unless_it_was_closed() {
        assertEquals(HomeSocialMode.INVITE, SocialHomeRules.mode(show = true, hasAccount = false, inviteClosed = false, someoneListening = false))
        assertEquals(HomeSocialMode.HIDDEN, SocialHomeRules.mode(show = true, hasAccount = false, inviteClosed = true, someoneListening = false))
    }

    @Test
    fun show_on_home_off_shows_nothing() {
        assertEquals(HomeSocialMode.HIDDEN, SocialHomeRules.mode(show = false, hasAccount = true, inviteClosed = false, someoneListening = true))
        assertEquals(HomeSocialMode.HIDDEN, SocialHomeRules.mode(show = false, hasAccount = false, inviteClosed = false, someoneListening = false))
    }

    @Test
    fun a_status_text_splits_into_song_and_artist() {
        assertEquals("Luz de neón", SocialHomeRules.title("Luz de neón · Kali Uchis"))
        assertEquals("Kali Uchis", SocialHomeRules.artist("Luz de neón · Kali Uchis"))
        assertTrue(SocialHomeRules.artist("Solo título").isEmpty())
    }
}
