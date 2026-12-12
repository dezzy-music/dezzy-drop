package com.mochyy.mochymusic.crossmix

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReboundPlanTest {
    private val beats = LongArray(73) { it * 500L }

    @Test
    fun usesBeatsAndBreaksTheLastGrooveAtTrailingSilence() {
        val plan = ReboundPlan.from(37_000L, analysis())
        assertArrayEquals(beats, plan.impacts)
        assertTrue(plan.total in 1_500..3_000)
        assertEquals(36_000L, plan.endMs)
        assertTrue(plan.brokenAt(plan.endMs - 1) < plan.total)
        assertEquals(plan.total, plan.brokenAt(plan.endMs))
        val counter = (0L..plan.endMs step 10).map(plan::brokenAt)
        assertTrue(counter.zipWithNext().all { (a, b) -> a <= b })
    }

    @Test
    fun largestSectionJumpSetsTheDrop() {
        val plan = ReboundPlan.from(37_000L, analysis())
        assertEquals(12_000L, plan.dropMs)
        assertTrue(plan.brokenAt(plan.dropMs) in 1 until plan.total)
        assertEquals(20_000, ReboundPlan.from(1_000_000L, null).total)
    }

    private fun analysis() = TrackAnalysis(
        analyzedMs = 37_000, complete = true, bpm = 120f, bpmConfidence = 0.9f, beatsMs = beats,
        barBeats = IntArray(19) { it * 4 }, sectionBars = intArrayOf(3, 6, 10),
        key = null, keyConfidence = 0f, leadingSilenceEndMs = 0, trailingSilenceStartMs = 36_000,
        energy = FloatArray(37) { if (it >= 12) 0.75f else 0.15f },
        bass = floatArrayOf(), brightness = floatArrayOf(), vibe = Vibe(0.5f, 0.5f, 0.5f, 0.5f, false),
    )
}
