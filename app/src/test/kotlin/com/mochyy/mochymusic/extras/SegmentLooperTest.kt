package com.mochyy.mochymusic.extras

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SegmentLooperTest {
    @Test
    fun loopsBackAndCountsLaps() {
        val looper = SegmentLooper(listOf(Segment(10_000, 20_000)), loop = true)
        assertEquals(LoopMove.Stay, looper.onPosition(15_000))
        assertEquals(LoopMove.Jump(10_000, true), looper.onPosition(19_980))
        assertEquals(2, looper.lap)
        assertEquals(LoopMove.Jump(10_000, true), looper.onPosition(19_990))
        assertEquals(3, looper.lap)
    }

    @Test
    fun stopsAfterTheChosenLaps() {
        val looper = SegmentLooper(listOf(Segment(0, 10_000)), loop = true, stopAfterLaps = 2)
        assertTrue(looper.onPosition(9_990) is LoopMove.Jump)
        assertEquals(LoopMove.Done, looper.onPosition(9_990))
        assertTrue(looper.isDone)
    }

    @Test
    fun finishLetsTheLapEndThenReleases() {
        val looper = SegmentLooper(listOf(Segment(0, 10_000)), loop = true)
        looper.requestFinish()
        assertEquals(LoopMove.Stay, looper.onPosition(5_000))
        assertEquals(LoopMove.Done, looper.onPosition(9_990))
    }

    @Test
    fun radioEditJumpsOverTheCutAndEnds() {
        val looper = SegmentLooper(listOf(Segment(0, 10_000), Segment(30_000, 40_000)), loop = false)
        assertEquals(LoopMove.Jump(30_000, true), looper.onPosition(9_980))
        assertEquals(LoopMove.Done, looper.onPosition(39_990))
    }

    @Test
    fun touchingPiecesNeedNoJump() {
        val looper = SegmentLooper(listOf(Segment(0, 10_000), Segment(10_000, 20_000)), loop = false)
        assertEquals(LoopMove.Stay, looper.onPosition(9_990))
    }

    @Test
    fun aSeekFarPastLeavesTheListenerAlone() {
        val looper = SegmentLooper(listOf(Segment(0, 10_000)), loop = true)
        assertEquals(LoopMove.Done, looper.onPosition(60_000))
    }
}
