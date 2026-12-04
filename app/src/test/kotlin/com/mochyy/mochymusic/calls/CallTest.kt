// CallTest.kt: voice call messages (NIP-AC), the 21059 envelope, the call rules and the two ICE waiting rooms

package com.mochyy.mochymusic.calls

import com.mochyy.mochymusic.p2p.nostr.GiftWrap
import com.mochyy.mochymusic.p2p.nostr.NostrKeys
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CallTest {
    private val me = NostrKeys.generate()
    private val friend = NostrKeys.generate()
    private val stranger = NostrKeys.generate()
    private val callId = "3f2a9c1e-5b7d-4e8a-9c0f-1a2b3c4d5e6f"

    private var nowMs = 1_700_000_000_000L
    private var ids = 0

    private fun machine(friends: Set<String> = setOf(friend.publicKey), blocked: Set<String> = emptySet(), who: WhoCanCall = WhoCanCall.FRIENDS) =
        CallMachine(me.publicKey, { CallPolicy(friends, blocked, who) }, { nowMs })

    private fun signal(kind: Int, from: NostrKeys = friend, to: String = me.publicKey, content: String = "x", ageSeconds: Long = 0, id: String = "e${ids++}", call: String = callId) =
        CallSignal(kind, call, from.publicKey, to, content, nowMs / 1000 - ageSeconds, id, if (kind == CallKinds.OFFER) CallSignal.VOICE else null)

    private fun ice(n: Int) = IceCandidateData("candidate:$n 1 udp 1 10.0.0.$n 9 typ host", "0", 0)

    // ───────────── messages ─────────────

    @Test
    fun every_kind_has_its_tags_and_call_type_only_on_the_offer() {
        CallKinds.all.forEach { kind ->
            val event = CallCodec.build(friend, kind, me.publicKey, callId, "body")
            assertEquals(kind, event.kind)
            assertEquals(me.publicKey, event.tag("p"))
            assertEquals(callId, event.tag("call-id"))
            assertEquals(CallKinds.alt(kind), event.tag("alt"))
            assertEquals(if (kind == CallKinds.OFFER) "voice" else null, event.tag("call-type"))
            assertNull(event.tag("expiration"))
            assertTrue(event.verify())
            val read = CallCodec.parse(event)
            assertNotNull(read)
            assertEquals(friend.publicKey, read!!.from)
            assertEquals(callId, read.callId)
        }
    }

    @Test
    fun kinds_are_the_ones_of_the_draft() {
        assertEquals(setOf(25050, 25051, 25052, 25053, 25054, 25055), CallKinds.all)
    }

    @Test
    fun an_offer_that_is_neither_voice_nor_video_is_not_read() {
        val event = com.mochyy.mochymusic.p2p.nostr.NostrEvent.sign(
            friend, CallKinds.OFFER, listOf(listOf("p", me.publicKey), listOf("call-id", callId), listOf("call-type", "hologram")), "sdp",
        )
        assertNull(CallCodec.parse(event))
    }

    @Test
    fun ice_json_keeps_quotes_and_backslashes() {
        val tricky = IceCandidateData("candidate:1 \"quoted\" back\\slash typ srflx", "a\"b", 3)
        val read = IceCandidateData.fromJson(tricky.toJson())
        assertEquals(tricky, read)
        assertEquals("srflx", read!!.type)
        assertNull(IceCandidateData.fromJson("not json"))
    }

    // ───────────── envelope 21059 ─────────────

    @Test
    fun ephemeral_wrap_round_trip_without_seal() {
        val inner = CallCodec.build(friend, CallKinds.OFFER, me.publicKey, callId, "sdp")
        val wrap = GiftWrap.wrapEphemeral(inner, me.publicKey)
        assertEquals(21059, wrap.kind)
        assertEquals(listOf(listOf("p", me.publicKey)), wrap.tags)
        assertNull(wrap.tag("expiration"))
        assertTrue(wrap.verify())
        // a throwaway key signed it, not the caller
        assertFalse(wrap.pubkey == friend.publicKey)
        val opened = GiftWrap.unwrapEphemeral(wrap, me)
        assertEquals(inner, opened)
    }

    @Test
    fun ephemeral_wrap_is_refused_for_the_wrong_person_or_a_bad_inner_signature() {
        val inner = CallCodec.build(friend, CallKinds.OFFER, me.publicKey, callId, "sdp")
        assertNull(GiftWrap.unwrapEphemeral(GiftWrap.wrapEphemeral(inner, me.publicKey), stranger))
        val forged = inner.copy(content = "other sdp")
        assertNull(GiftWrap.unwrapEphemeral(GiftWrap.wrapEphemeral(forged, me.publicKey), me))
        assertNull(GiftWrap.unwrapEphemeral(inner, me))
    }

    // ───────────── rules ─────────────

    @Test
    fun an_offer_from_a_friend_rings() {
        val m = machine()
        val effects = m.onSignal(signal(CallKinds.OFFER))
        assertTrue(effects.single() is CallEffect.Ring)
        assertEquals(CallState.INCOMING, m.state)
    }

    @Test
    fun events_older_than_60_seconds_are_dropped_but_59_pass() {
        assertTrue(machine().onSignal(signal(CallKinds.OFFER, ageSeconds = 61)).isEmpty())
        val m = machine()
        assertTrue(m.onSignal(signal(CallKinds.OFFER, ageSeconds = 61)).isEmpty())
        assertEquals(CallState.IDLE, m.state)
        assertEquals(1, machine().onSignal(signal(CallKinds.OFFER, ageSeconds = 59)).size)
        assertEquals(60L, CallRules.MAX_AGE_SECONDS)
    }

    @Test
    fun the_same_event_twice_counts_once() {
        val m = machine()
        val offer = signal(CallKinds.OFFER, id = "same")
        assertEquals(1, m.onSignal(offer).size)
        assertTrue(m.onSignal(offer).isEmpty())
    }

    @Test
    fun an_offer_during_a_call_gets_busy() {
        val other = NostrKeys.generate()
        val m2 = CallMachine(me.publicKey, { CallPolicy(setOf(friend.publicKey, other.publicKey), emptySet(), WhoCanCall.FRIENDS) }, { nowMs })
        m2.onSignal(signal(CallKinds.OFFER))
        val effects = m2.onSignal(signal(CallKinds.OFFER, from = other, call = "aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee"))
        val busy = effects.single() as CallEffect.SendBusy
        assertEquals(other.publicKey, busy.peer)
        assertEquals(CallState.INCOMING, m2.state)
    }

    @Test
    fun strangers_blocked_people_and_nobody_do_not_ring() {
        assertTrue(machine().onSignal(signal(CallKinds.OFFER, from = stranger)).isEmpty())
        val blocked = machine(blocked = setOf(friend.publicKey))
        assertTrue(blocked.onSignal(signal(CallKinds.OFFER)).isEmpty())
        assertEquals(CallState.IDLE, blocked.state)
        val nobody = machine(who = WhoCanCall.NOBODY)
        assertTrue(nobody.onSignal(signal(CallKinds.OFFER)).isEmpty())
        assertEquals(CallState.IDLE, nobody.state)
    }

    @Test
    fun my_own_copy_only_counts_while_ringing_and_for_the_same_call() {
        // another phone of mine answered: from me, for the caller
        val answered = signal(CallKinds.ANSWER, from = me, to = friend.publicKey)
        val idle = machine()
        assertTrue(idle.onSignal(answered).isEmpty())

        val ringing = machine()
        ringing.onSignal(signal(CallKinds.OFFER))
        assertTrue(ringing.onSignal(signal(CallKinds.ANSWER, from = me, to = friend.publicKey, call = "aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee")).isEmpty())
        assertEquals(CallState.INCOMING, ringing.state)
        val ended = ringing.onSignal(answered).single() as CallEffect.Ended
        assertEquals(CallEnd.ANSWERED_ELSEWHERE, ended.reason)

        val rejected = machine()
        rejected.onSignal(signal(CallKinds.OFFER))
        val e2 = rejected.onSignal(signal(CallKinds.REJECT, from = me, to = friend.publicKey)).single() as CallEffect.Ended
        assertEquals(CallEnd.DECLINED_ELSEWHERE, e2.reason)

        // once I picked up, a copy changes nothing
        val talking = machine()
        talking.onSignal(signal(CallKinds.OFFER))
        talking.accept()
        assertTrue(talking.onSignal(signal(CallKinds.REJECT, from = me, to = friend.publicKey)).isEmpty())
        assertEquals(CallState.CONNECTING, talking.state)
    }

    @Test
    fun a_call_nobody_answers_ends_after_60_seconds() {
        val caller = machine()
        assertTrue(caller.startOutgoing(friend.publicKey, callId))
        nowMs += 59_000
        assertTrue(caller.tick().isEmpty())
        nowMs += 1_000
        assertEquals(CallEnd.NO_ANSWER, (caller.tick().single() as CallEffect.Ended).reason)

        val callee = machine()
        callee.onSignal(signal(CallKinds.OFFER))
        nowMs += 60_000
        assertEquals(CallEnd.MISSED, (callee.tick().single() as CallEffect.Ended).reason)
    }

    @Test
    fun a_reject_with_busy_is_told_apart() {
        val m = machine()
        m.startOutgoing(friend.publicKey, callId)
        val ended = m.onSignal(signal(CallKinds.REJECT, content = CallSignal.BUSY)).single() as CallEffect.Ended
        assertEquals(CallEnd.BUSY, ended.reason)
    }

    // ───────────── ICE waiting rooms ─────────────

    @Test
    fun candidates_before_the_offer_are_kept_for_friends_and_handed_over_on_answer() {
        val m = machine()
        m.onSignal(signal(CallKinds.ICE, content = ice(1).toJson()))
        m.onSignal(signal(CallKinds.ICE, content = ice(2).toJson()))
        assertEquals(2, m.early.size(friend.publicKey))
        m.onSignal(signal(CallKinds.OFFER))
        m.onSignal(signal(CallKinds.ICE, content = ice(3).toJson()))
        val start = m.accept().single() as CallEffect.StartAnswer
        assertEquals(listOf(ice(1), ice(2), ice(3)), start.earlyIce)
        assertEquals(0, m.early.size(friend.publicKey))
    }

    @Test
    fun candidates_from_strangers_are_not_kept() {
        val m = machine()
        m.onSignal(signal(CallKinds.ICE, from = stranger, content = ice(1).toJson()))
        assertEquals(0, m.early.size(stranger.publicKey))
    }

    @Test
    fun early_buffer_is_capped_and_filters_by_call() {
        val buffer = EarlyIceBuffer(maxPeers = 2, maxPerPeer = 3)
        repeat(5) { buffer.add("a", callId, ice(it)) }
        assertEquals(3, buffer.size("a"))
        buffer.add("a", "other", ice(9))
        assertEquals(listOf(ice(3), ice(4)), buffer.take("a", callId).takeLast(2))
        buffer.add("p1", callId, ice(1))
        buffer.add("p2", callId, ice(1))
        buffer.add("p3", callId, ice(1))
        assertEquals(0, buffer.size("p1"))
        assertEquals(1, buffer.size("p3"))
    }

    @Test
    fun session_buffer_holds_until_the_remote_description_is_set() {
        val buffer = SessionIceBuffer()
        assertNull(buffer.offer(ice(1)))
        assertNull(buffer.offer(ice(2)))
        assertEquals(2, buffer.pending())
        assertEquals(listOf(ice(1), ice(2)), buffer.remoteDescriptionSet())
        assertEquals(0, buffer.pending())
        assertEquals(ice(3), buffer.offer(ice(3)))
    }

    // ───────────── hide my IP ─────────────

    @Test
    fun hide_ip_needs_a_turn_server() {
        assertFalse(CallRules.canHideIp(0))
        assertFalse(CallRules.hideIpEffective(true, 0))
        assertTrue(CallRules.hideIpEffective(true, 1))
        assertFalse(CallRules.hideIpEffective(false, 2))
    }

    @Test
    fun probe_result_picks_the_best_candidate_type() {
        assertEquals(ProbeResult.TURN, ProbeResult.of(setOf("host", "srflx", "relay")))
        assertEquals(ProbeResult.STUN, ProbeResult.of(setOf("host", "srflx")))
        assertEquals(ProbeResult.DIRECT, ProbeResult.of(setOf("host")))
        assertEquals(ProbeResult.NONE, ProbeResult.of(emptySet()))
    }
}
