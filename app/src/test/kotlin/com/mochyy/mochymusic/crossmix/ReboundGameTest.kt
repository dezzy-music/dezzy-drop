package com.mochyy.mochymusic.crossmix

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot

class ReboundGameTest {
    private val threeMin = 180_000L

    @Test
    fun theBallNeverLeavesARingWithoutItsOpening() {
        for (seed in 0L until 4L) for (half in doubleArrayOf(170.0, 400.0)) {
            val game = ReboundGame(half, seed, threeMin)
            for (at in 0..(threeMin * 0.97).toInt() step 16) {
                game.seek(at.toDouble())
                if (!game.free) assertTrue(hypot(game.x, game.y) + ReboundGame.BALL <= game.radius(0) + 1)
            }
        }
    }

    @Test
    fun ringsBreakOneAtATimeAndAtTheOpening() {
        val game = ReboundGame(195.0, 5, threeMin)
        for (i in 0 until game.total) {
            val wait = game.breakAt(i) - if (i > 0) game.breakAt(i - 1) else 0.0
            assertTrue("ring $i waits $wait", wait in ReboundGame.MIN_GAP_MS..ReboundGame.MAX_GAP_MS)
            game.seek(game.breakAt(i) - 0.5)
            assertEquals(i, game.broken)
            val off = abs(ReboundGame.wrap(atan2(game.y, game.x) - game.gapCentre(0)))
            assertTrue("ring $i misses its opening by $off", off < game.gapWidth(0) / 2)
            game.seek(game.breakAt(i) + 0.5)
            assertEquals(i + 1, game.broken)
            assertEquals(0.0, game.water, 0.0)
        }
        assertTrue(game.free)
    }

    @Test
    fun eachBrokenRingIsHeardForAMomentOnly() {
        val game = ReboundGame(195.0, 3, threeMin)
        assertEquals(1.0, game.water, 0.0)
        for (i in 0 until game.total - 1) {
            game.seek(game.breakAt(i) + ReboundGame.EFFECT_MS - 1)
            assertEquals(0.0, game.water, 0.0)
            game.seek(game.breakAt(i) + ReboundGame.EFFECT_MS + 1)
            assertEquals(1.0, game.water, 0.0)
        }
    }

    @Test
    fun ringsBreakOnTheBeat() {
        val beats = LongArray(400) { it * 450L }
        val game = ReboundGame(195.0, 9, threeMin, beats)
        for (i in 0 until game.total - 1) assertEquals(0.0, game.breakAt(i) % 450, 1e-6)
    }
}
