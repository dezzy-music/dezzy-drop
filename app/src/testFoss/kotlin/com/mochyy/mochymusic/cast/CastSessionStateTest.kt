package com.mochyy.mochymusic.cast

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CastSessionStateTest {
    @Test
    fun rejectsOldLoadErrorsAndFinishes() {
        val state = CastSessionState()
        state.beginLoad(10, 0L, 0L)
        assertTrue(state.acceptStatus(10, 101))
        state.beginLoad(20, 200L, 0L)

        assertFalse(state.acceptFailure("LOAD_FAILED", 10))
        assertFalse(state.acceptFailure("LOAD_CANCELLED", 20))
        assertFalse(state.acceptStatus(0, 101))
        assertFalse(state.acceptStatus(10, 101))
        assertTrue(state.acceptStatus(20, 102))
        assertFalse(state.acceptStatus(0, 101))
        assertTrue(state.acceptStatus(0, 102))
        assertTrue(state.acceptFailure("LOAD_FAILED", 20))
    }

    @Test
    fun receiverHasToActuallyAdvance() {
        val state = CastSessionState()
        state.beginLoad(1, 0L, 42_000L)
        assertTrue(state.acceptStatus(1, 100))
        state.observePosition(playing = true, positionMs = 44_999L, durationMs = 120_000L)
        assertFalse(state.isConfirmed())
        state.observePosition(playing = true, positionMs = 45_000L, durationMs = 120_000L)
        assertTrue(state.isConfirmed())
        assertFalse(state.loadExpired(20_000L))
    }

    @Test
    fun missingLoadResponseTimesOutOnlyOnce() {
        val state = CastSessionState()
        state.beginLoad(10, 500L, 0L)
        assertFalse(state.loadExpired(20_499L))
        assertTrue(state.loadExpired(20_500L))
        assertFalse(state.loadExpired(21_000L))
        assertFalse(state.acceptStatus(10, 101))
    }

    @Test
    fun tvActivityExtendsWaitPast20sUpToMaxTimeout() {
        val state = CastSessionState()
        state.beginLoad(10, 0L, 3_483_000L)
        // TV keeps asking for playlist/init/segments past 20s -> wait extends.
        state.noteActivity(12_000L)
        assertFalse(state.loadExpired(20_000L))
        state.noteActivity(25_000L)
        assertFalse(state.loadExpired(35_000L))
        // Even with ongoing activity, max wait ceiling (60s) still bounds the load.
        state.noteActivity(55_000L)
        assertTrue(state.loadExpired(60_000L))

        // If TV requested once early and went silent for > 15s, it expires right at 20s.
        val stalled = CastSessionState()
        stalled.beginLoad(11, 0L, 0L)
        stalled.noteActivity(2_000L)
        assertTrue(stalled.loadExpired(20_000L))
    }

    @Test
    fun resumesOnlyTheSameReceiverSessionAndTreatsBackdropAsIdle() {
        val ours = CastReceiverApp("CC1AD845", "session", "transport", false)
        val other = CastReceiverApp("AABBCCDD", "another", "transport", false)
        val backdrop = CastReceiverApp("E8C28D3C", "idle", "transport", true)

        assertEquals(CastReconnectAction.RESUME, CastSessionState.reconnect(listOf(ours), "session"))
        assertEquals(CastReconnectAction.LOST, CastSessionState.reconnect(listOf(other), "session"))
        assertEquals(CastReconnectAction.LOST, CastSessionState.reconnect(listOf(ours), "old-session"))
        assertEquals(CastReconnectAction.LAUNCH, CastSessionState.reconnect(listOf(backdrop), "session"))
        assertEquals(CastReconnectAction.LAUNCH, CastSessionState.reconnect(emptyList(), "session"))
    }

    @Test
    fun aPageThatIsGoneLeavesNothingToDrive() {
        val state = CastSessionState()
        state.beginLoad(10, 0L, 0L)
        assertTrue(state.acceptStatus(10, 101))
        state.forget()
        assertEquals(null, state.statusSession())
        assertFalse(state.loadExpired(60_000L))
        assertFalse(state.acceptStatus(0, 101))
    }

    @Test
    fun reopensAfterCutsButNotWhenItIsClosedOverAndOver() {
        val limit = ReopenLimit()
        // cuts as they were seen on the real tv, over a minute apart
        for (at in listOf(0L, 67_000L, 110_000L, 237_000L, 430_000L)) {
            assertFalse(limit.tired(at))
            limit.opened(at)
        }
        limit.reset()
        for (at in listOf(0L, 10_000L, 20_000L)) {
            assertFalse(limit.tired(at))
            limit.opened(at)
        }
        assertTrue(limit.tired(30_000L))
        assertFalse(limit.tired(120_000L))
    }

    @Test
    fun aTvStuckAtTheEndCountsAsFinished() {
        val watch = StallWatch()
        assertEquals(StallWatch.Action.NONE, watch.look(0L, 1L, 198_000L, 200_000L, playing = true, wanted = true))
        assertEquals(StallWatch.Action.NONE, watch.look(11_000L, 1L, 198_000L, 200_000L, playing = true, wanted = true))
        assertEquals(StallWatch.Action.ENDED, watch.look(12_000L, 1L, 198_000L, 200_000L, playing = true, wanted = true))
        // a tv that paused by itself on the last second
        val paused = StallWatch()
        paused.look(0L, 1L, 199_000L, 200_000L, playing = false, wanted = true)
        assertEquals(StallWatch.Action.ENDED, paused.look(12_000L, 1L, 199_000L, 200_000L, playing = false, wanted = true))
    }

    @Test
    fun aPauseOfThePersonIsNeverTouched() {
        val watch = StallWatch()
        for (at in 0L..600_000L step 5_000L) {
            assertEquals(StallWatch.Action.NONE, watch.look(at, 1L, 60_000L, 200_000L, playing = false, wanted = false))
            // from the tv's own remote: the phone still wants it, but the tv says it is paused
            assertEquals(StallWatch.Action.NONE, watch.look(at, 1L, 60_000L, 200_000L, playing = false, wanted = true))
        }
    }

    @Test
    fun aTvStuckInTheMiddleIsLoadedAgainTwiceThenGivenUp() {
        val watch = StallWatch()
        val seen = (0L..120_000L step 1_000L).map { watch.look(it, 1L, 60_000L, 200_000L, playing = true, wanted = true) }
            .filter { it != StallWatch.Action.NONE }
        assertEquals(
            listOf(StallWatch.Action.RELOAD, StallWatch.Action.RELOAD, StallWatch.Action.GIVE_UP, StallWatch.Action.GIVE_UP), seen,
        )
        // one that moves, or a live station with no length, is left alone
        val moving = StallWatch()
        for (at in 0L..180_000L step 5_000L) assertEquals(StallWatch.Action.NONE, moving.look(at, 1L, at, 200_000L, playing = true, wanted = true))
        val live = StallWatch()
        for (at in 0L..180_000L step 5_000L) assertEquals(StallWatch.Action.NONE, live.look(at, 1L, 0L, 0L, playing = true, wanted = true))
    }
}
