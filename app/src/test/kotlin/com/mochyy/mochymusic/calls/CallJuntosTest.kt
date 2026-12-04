// CallJuntosTest.kt: "Listen together in the call": the messages, who is host, when a guest follows, where the song should be,
// that a guest's request does not move its own player, that "stop" turns everything off, and that the volume comes back.

package com.mochyy.mochymusic.calls

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CallJuntosTest {
    private val hi = "f".repeat(64)
    private val lo = "1".repeat(64)

    private fun state(seq: Long, playing: Boolean = true, position: Long = 10_000L, sentAt: Long = 1_700_000_000_000L, id: String = "dQw4w9WgXcQ") =
        JuntosMessage.State(id, "Luz de neón", "Valeria Sol", "https://img.example/c.jpg", playing, position, sentAt, seq)

    /** What [to] does with the messages that [effects] would send. */
    private fun deliver(effects: List<JuntosEffect>, to: JuntosCore): List<JuntosEffect> =
        effects.filterIsInstance<JuntosEffect.Send>().flatMap { to.onMessage(it.message) }

    // ----- messages

    @Test
    fun everyMessageSurvivesTheRoundTrip() {
        val all = listOf(
            JuntosMessage.Hello(listOf("juntos")),
            JuntosMessage.Start(hi),
            JuntosMessage.Accept,
            state(7),
            state(8, playing = false, position = 0L).copy(cover = null),
            JuntosMessage.Request("play"),
            JuntosMessage.Request("pause"),
            JuntosMessage.Request("next"),
            JuntosMessage.Stop,
        )
        all.forEach { assertEquals(it, JuntosCodec.decode(JuntosCodec.encode(it))) }
    }

    @Test
    fun rejectsWhatIsNotAVersionOneMessage() {
        assertNull(JuntosCodec.decode("""{"v":2,"t":"stop"}"""))
        assertNull(JuntosCodec.decode("""{"t":"stop"}"""))
        assertNull(JuntosCodec.decode("""{"v":1,"t":"explode"}"""))
        assertNull(JuntosCodec.decode("""{"v":1,"t":"req","a":"format"}"""))
        assertNull(JuntosCodec.decode("""{"v":1,"t":"state","videoId":"x y","playing":true,"positionMs":0,"sentAt":1,"seq":1}"""))
        assertNull(JuntosCodec.decode("""{"v":1,"t":"state","videoId":"abc","playing":true,"positionMs":-5,"sentAt":1,"seq":1}"""))
    }

    @Test
    fun rejectsBrokenJson() {
        assertNull(JuntosCodec.decode(""))
        assertNull(JuntosCodec.decode("not json"))
        assertNull(JuntosCodec.decode("""{"v":1,"t":"stop""""))
        assertNull(JuntosCodec.decode("[1,2,3]"))
    }

    @Test
    fun rejectsMoreThanFourKilobytes() {
        val big = """{"v":1,"t":"hello","caps":["${"a".repeat(JuntosCodec.MAX_BYTES)}"]}"""
        assertNull(JuntosCodec.decode(big))
        assertTrue(JuntosCodec.encode(state(1).copy(title = "t".repeat(5_000))).length <= JuntosCodec.MAX_BYTES)
    }

    @Test
    fun aCoverThatIsNotHttpsIsDropped() {
        val raw = """{"v":1,"t":"state","videoId":"abc","cover":"http://x/c.jpg","playing":true,"positionMs":0,"sentAt":1,"seq":1}"""
        assertNull((JuntosCodec.decode(raw) as JuntosMessage.State).cover)
    }

    // ----- host and guest

    @Test
    fun theHigherKeyIsHostWhenBothSwitchItOn() {
        val a = JuntosCore(hi, lo)
        val b = JuntosCore(lo, hi)
        val fromA = a.turnOn()
        val fromB = b.turnOn()
        assertEquals(JuntosPhase.WAITING, a.phase)
        assertEquals(JuntosPhase.WAITING, b.phase)
        val answerOfB = deliver(fromA, b) // b sees the higher key as host: follows and says yes
        deliver(fromB, a) // a is the higher one: it stays as host-to-be
        assertEquals(JuntosPhase.GUEST, b.phase)
        assertEquals(JuntosPhase.WAITING, a.phase)
        deliver(answerOfB, a)
        assertEquals(JuntosPhase.HOST, a.phase)
        assertEquals(JuntosPhase.GUEST, b.phase)
    }

    @Test
    fun whoSwitchesItOnAloneIsHostOnceTheOtherAccepts() {
        val a = JuntosCore(lo, hi) // even the lower key hosts when the other one did not switch it on
        val b = JuntosCore(hi, lo)
        deliver(a.turnOn(), b)
        assertEquals(JuntosPhase.INVITED, b.phase)
        deliver(b.accept(), a)
        assertEquals(JuntosPhase.HOST, a.phase)
        assertEquals(JuntosPhase.GUEST, b.phase)
    }

    @Test
    fun aGuestOnlyFollowsAfterAccepting() {
        val host = JuntosCore(lo, hi)
        val guest = JuntosCore(hi, lo)
        deliver(host.turnOn(), guest)
        assertEquals(JuntosPhase.INVITED, guest.phase)
        assertTrue(guest.onMessage(state(1)).isEmpty())
        guest.accept()
        val followed = guest.onMessage(state(2))
        assertEquals(listOf<JuntosEffect>(JuntosEffect.Follow(state(2))), followed)
        // an older state that arrives late is ignored
        assertTrue(guest.onMessage(state(1)).isEmpty())
    }

    @Test
    fun notNowTurnsTheInvitationOffAndTellsTheHost() {
        val guest = JuntosCore(hi, lo)
        guest.onMessage(JuntosMessage.Start(lo))
        val effects = guest.decline()
        assertEquals(JuntosPhase.OFF, guest.phase)
        assertEquals(listOf<JuntosEffect>(JuntosEffect.Send(JuntosMessage.Stop)), effects)
    }

    @Test
    fun aStartFromSomeoneElseIsIgnored() {
        val core = JuntosCore(hi, lo)
        assertTrue(core.onMessage(JuntosMessage.Start("a".repeat(64))).isEmpty())
        assertEquals(JuntosPhase.OFF, core.phase)
    }

    @Test
    fun aGuestRequestOnlyAsksTheHost() {
        val host = JuntosCore(lo, hi)
        val guest = JuntosCore(hi, lo)
        deliver(host.turnOn(), guest)
        deliver(guest.accept(), host)
        guest.onMessage(state(1, playing = true))
        val effects = guest.request("pause")
        // only a message goes out: nothing in it makes the guest's own player follow or change
        assertEquals(listOf<JuntosEffect>(JuntosEffect.Send(JuntosMessage.Request("pause"))), effects)
        assertEquals(JuntosPhase.GUEST, guest.phase)
        // the host applies it, and the guest's player changes only when the host's next state arrives
        assertEquals(listOf<JuntosEffect>(JuntosEffect.Apply("pause")), deliver(effects, host))
        assertEquals(listOf<JuntosEffect>(JuntosEffect.Follow(state(2, playing = false))), guest.onMessage(state(2, playing = false)))
    }

    @Test
    fun aRequestIsOnlyForTheGuestToSendAndTheHostToApply() {
        val core = JuntosCore(hi, lo)
        assertTrue(core.request("play").isEmpty())
        assertTrue(core.onMessage(JuntosMessage.Request("play")).isEmpty())
    }

    @Test
    fun stopTurnsEverythingOff() {
        // as host, as guest, waiting and invited
        val host = JuntosCore(lo, hi)
        val guest = JuntosCore(hi, lo)
        deliver(host.turnOn(), guest)
        deliver(guest.accept(), host)
        guest.onMessage(state(1))
        assertEquals(JuntosPhase.HOST, host.phase)
        deliver(guest.turnOff(), host)
        assertEquals(JuntosPhase.OFF, guest.phase)
        assertEquals(JuntosPhase.OFF, host.phase)
        assertTrue(guest.onMessage(state(2)).isEmpty())

        val waiting = JuntosCore(lo, hi).also { it.turnOn() }
        waiting.onMessage(JuntosMessage.Stop)
        assertEquals(JuntosPhase.OFF, waiting.phase)
        val invited = JuntosCore(hi, lo).also { it.onMessage(JuntosMessage.Start(lo)) }
        invited.onMessage(JuntosMessage.Stop)
        assertEquals(JuntosPhase.OFF, invited.phase)
    }

    @Test
    fun helloSaysWhetherTheOtherIsDezzy() {
        val core = JuntosCore(hi, lo)
        assertFalse(core.peerHasJuntos)
        core.onMessage(JuntosMessage.Hello(listOf("juntos")))
        assertTrue(core.peerHasJuntos)
    }

    // ----- where the song should be

    @Test
    fun latencyUsesHalfTheRoundTripOrTheSendersClock() {
        assertEquals(60L, JuntosSync.latencyMs(nowWall = 2_000, sentAt = 1_000, rttMs = 120.0))
        assertEquals(400L, JuntosSync.latencyMs(nowWall = 1_400, sentAt = 1_000, rttMs = null))
        // a clock that is ahead of mine never gives a negative age, and a huge gap is capped
        assertEquals(0L, JuntosSync.latencyMs(nowWall = 1_000, sentAt = 9_000, rttMs = null))
        assertEquals(JuntosSync.MAX_LATENCY_MS, JuntosSync.latencyMs(nowWall = 100_000, sentAt = 1_000, rttMs = null))
    }

    @Test
    fun targetPositionMovesOnlyWhilePlaying() {
        assertEquals(10_400L, JuntosSync.targetPosition(state(1, playing = true, position = 10_000), 400))
        assertEquals(10_000L, JuntosSync.targetPosition(state(1, playing = false, position = 10_000), 400))
        val s = state(1, playing = true, position = 5_000, sentAt = 1_000)
        assertEquals(5_300L, JuntosSync.targetPosition(s, JuntosSync.latencyMs(nowWall = 1_300, sentAt = s.sentAt, rttMs = null)))
    }

    @Test
    fun theGuestOnlyJumpsBeyondOneAndAHalfSeconds() {
        assertFalse(JuntosSync.needsSeek(10_000, 10_000))
        assertFalse(JuntosSync.needsSeek(10_000, 11_500))
        assertFalse(JuntosSync.needsSeek(11_500, 10_000))
        assertTrue(JuntosSync.needsSeek(10_000, 11_501))
        assertTrue(JuntosSync.needsSeek(12_000, 10_000))
    }

    // ----- volume

    @Test
    fun theVolumeIsLoweredAndGivenBackOnce() {
        val volume = JuntosVolume()
        assertNull(volume.restore())
        assertEquals(JuntosSync.DUCK_VOLUME, volume.duck(0.8f), 0f)
        // lowering again (a new song) keeps the first volume, not the lowered one
        assertEquals(JuntosSync.DUCK_VOLUME, volume.duck(JuntosSync.DUCK_VOLUME), 0f)
        assertEquals(0.8f, volume.restore()!!, 0f)
        assertNull(volume.restore())
        // and it can be lowered again in the next call
        volume.duck(0.5f)
        assertEquals(0.5f, volume.restore()!!, 0f)
    }
}
