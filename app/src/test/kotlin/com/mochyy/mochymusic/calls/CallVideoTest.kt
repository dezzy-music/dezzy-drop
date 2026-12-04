// CallVideoTest.kt: video calls: the call type on the offer, answers without it, renegotiation (25055) and its collisions,
// "answer with voice only", and the call log card of a video call

package com.mochyy.mochymusic.calls

import com.mochyy.mochymusic.p2p.nostr.NostrKeys
import com.mochyy.mochymusic.social.CallLog
import com.mochyy.mochymusic.social.CallOutcome
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CallVideoTest {
    private val a = NostrKeys.generate()
    private val b = NostrKeys.generate()
    private val stranger = NostrKeys.generate()
    private val callId = "3f2a9c1e-5b7d-4e8a-9c0f-1a2b3c4d5e6f"

    // the one with the higher public key wins a collision
    private val high = if (a.publicKey > b.publicKey) a else b
    private val low = if (a.publicKey > b.publicKey) b else a

    private var nowMs = 1_700_000_000_000L
    private var ids = 0

    private fun machine(me: NostrKeys, vararg friends: NostrKeys) =
        CallMachine(me.publicKey, { CallPolicy(friends.map { it.publicKey }.toSet(), emptySet(), WhoCanCall.FRIENDS) }, { nowMs })

    private fun signal(kind: Int, from: NostrKeys, to: NostrKeys, content: String = "x", type: String? = null, call: String = callId) =
        CallSignal(kind, call, from.publicKey, to.publicKey, content, nowMs / 1000, "v${ids++}", type)

    /** A call that is up: [me] called [peer] and the answer arrived. */
    private fun connected(me: NostrKeys, peer: NostrKeys): CallMachine {
        val m = machine(me, peer)
        assertTrue(m.startOutgoing(peer.publicKey, callId, video = true))
        assertTrue(m.onSignal(signal(CallKinds.ANSWER, peer, me)).single() is CallEffect.ApplyAnswer)
        m.onConnected()
        assertEquals(CallState.CONNECTED, m.state)
        return m
    }

    // ───────────── the offer says "video", nothing else does ─────────────

    @Test
    fun a_video_offer_carries_call_type_video_and_rings_as_video() {
        val event = CallCodec.build(a, CallKinds.OFFER, b.publicKey, callId, "sdp", callType = CallSignal.VIDEO)
        assertEquals("video", event.tag("call-type"))
        val read = CallCodec.parse(event)
        assertNotNull(read)
        assertTrue(read!!.isVideo)

        val m = machine(b, a)
        val ring = m.onSignal(signal(CallKinds.OFFER, a, b, type = CallSignal.VIDEO)).single() as CallEffect.Ring
        assertTrue(ring.info.video)
    }

    @Test
    fun a_voice_offer_stays_voice_by_default() {
        val event = CallCodec.build(a, CallKinds.OFFER, b.publicKey, callId, "sdp")
        assertEquals("voice", event.tag("call-type"))
        assertFalse(CallCodec.parse(event)!!.isVideo)
    }

    @Test
    fun answers_and_renegotiations_never_carry_a_call_type() {
        listOf(CallKinds.ANSWER, CallKinds.RENEGOTIATE, CallKinds.ICE, CallKinds.HANGUP, CallKinds.REJECT).forEach { kind ->
            val event = CallCodec.build(a, kind, b.publicKey, callId, "x", callType = CallSignal.VIDEO)
            assertNull(event.tag("call-type"))
            assertNull(CallCodec.parse(event)!!.callType)
        }
    }

    // ───────────── 25055 ─────────────

    @Test
    fun a_new_offer_keeps_the_call_id_and_is_answered_with_a_25051() {
        val offer = CallCodec.build(a, CallKinds.RENEGOTIATE, b.publicKey, callId, "new sdp")
        assertEquals(callId, offer.tag("call-id"))
        val read = CallCodec.parse(offer)!!
        assertEquals(callId, read.callId)

        val m = connected(b, a)
        val effect = m.onSignal(read).single() as CallEffect.Renegotiate
        assertEquals("new sdp", effect.sdp)
        assertFalse(effect.rollback)
        // the answer to it is a normal 25051 with the same call-id, and the machine hands it to the connection
        val answer = CallCodec.build(b, CallKinds.ANSWER, a.publicKey, callId, "answer sdp")
        assertEquals(CallKinds.ANSWER, answer.kind)
        assertEquals(callId, answer.tag("call-id"))
        val caller = connected(a, b)
        assertTrue(caller.beginRenegotiation())
        assertTrue(caller.offering)
        assertTrue(caller.onSignal(signal(CallKinds.ANSWER, b, a)).single() is CallEffect.ApplyAnswer)
        assertFalse(caller.offering)
    }

    @Test
    fun when_both_offer_at_once_the_higher_key_wins_and_the_lower_rolls_back() {
        val winner = connected(high, low)
        assertTrue(winner.beginRenegotiation())
        // the lower key's offer is ignored by the winner, who keeps waiting for the answer to its own
        assertTrue(winner.onSignal(signal(CallKinds.RENEGOTIATE, low, high, "low sdp")).isEmpty())
        assertTrue(winner.offering)

        val loser = connected(low, high)
        assertTrue(loser.beginRenegotiation())
        val effect = loser.onSignal(signal(CallKinds.RENEGOTIATE, high, low, "high sdp")).single() as CallEffect.Renegotiate
        assertEquals("high sdp", effect.sdp)
        assertTrue(effect.rollback)
        assertFalse(loser.offering)
    }

    @Test
    fun a_second_offer_of_mine_waits_for_the_first_to_be_answered() {
        val m = connected(a, b)
        assertTrue(m.beginRenegotiation())
        assertFalse(m.beginRenegotiation())
        m.cancelRenegotiation()
        assertTrue(m.beginRenegotiation())
    }

    @Test
    fun a_renegotiation_from_someone_who_is_not_in_the_call_is_ignored() {
        val m = connected(a, b)
        assertTrue(m.onSignal(signal(CallKinds.RENEGOTIATE, stranger, a)).isEmpty())
        // same person, other call
        assertTrue(m.onSignal(signal(CallKinds.RENEGOTIATE, b, a, call = "aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee")).isEmpty())
        // no call at all
        assertTrue(machine(a, b).onSignal(signal(CallKinds.RENEGOTIATE, b, a)).isEmpty())
        // still ringing: not yet a call to change
        val ringing = machine(a, b)
        ringing.onSignal(signal(CallKinds.OFFER, b, a, type = CallSignal.VIDEO))
        assertTrue(ringing.onSignal(signal(CallKinds.RENEGOTIATE, b, a)).isEmpty())
    }

    // ───────────── "answer with voice only" ─────────────

    @Test
    fun answering_with_voice_only_leaves_the_call_as_voice() {
        val voiceOnly = machine(b, a)
        voiceOnly.onSignal(signal(CallKinds.OFFER, a, b, type = CallSignal.VIDEO))
        val start = voiceOnly.accept(withVideo = false).single() as CallEffect.StartAnswer
        assertFalse(start.info.video)
        assertFalse(voiceOnly.info!!.video)

        val withVideo = machine(b, a)
        withVideo.onSignal(signal(CallKinds.OFFER, a, b, type = CallSignal.VIDEO))
        assertTrue((withVideo.accept(withVideo = true).single() as CallEffect.StartAnswer).info.video)

        // a voice call never turns into a video call by answering
        val voice = machine(b, a)
        voice.onSignal(signal(CallKinds.OFFER, a, b, type = CallSignal.VOICE))
        assertFalse((voice.accept().single() as CallEffect.StartAnswer).info.video)
    }

    // ───────────── call log card ─────────────

    @Test
    fun the_log_card_of_a_video_call_keeps_its_kind_and_time() {
        val done = CallLog(CallOutcome.DONE, outgoing = true, seconds = 185, video = true)
        assertEquals("3:05", done.clock)
        val read = Json.decodeFromString(CallLog.serializer(), Json.encodeToString(CallLog.serializer(), done))
        assertEquals(done, read)
        assertTrue(read.video)

        val missed = CallLog(CallOutcome.MISSED, outgoing = false, video = true)
        assertTrue(Json.decodeFromString(CallLog.serializer(), Json.encodeToString(CallLog.serializer(), missed)).video)
    }

    @Test
    fun a_log_saved_before_video_existed_is_a_voice_call() {
        val old = Json.decodeFromString(CallLog.serializer(), """{"outcome":"DONE","outgoing":true,"seconds":12}""")
        assertFalse(old.video)
    }
}
