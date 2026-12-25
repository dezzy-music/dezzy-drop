package com.mochyy.mochymusic.crossmix

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot
import kotlin.random.Random

class ReboundGameTest {
    private val frame = 1.0 / 60
    private val threeMin = 180_000L
    private val fiveMin = 300_000L

    /** plays the game as a real song would: the position moves with the clock */
    private fun play(game: ReboundGame, seconds: Double, each: (Double) -> Unit = {}): Double {
        var time = 0.0
        while (!game.free && time < seconds) {
            game.sync((time * 1000).toLong())
            game.step(frame)
            time += frame
            each(time)
        }
        return time
    }

    @Test
    fun theBallNeverLeavesARingWithoutItsOpening() {
        for (seed in 0 until 4) for (half in doubleArrayOf(170.0, 400.0)) {
            val game = ReboundGame(half, Random(seed), threeMin)
            var before = 0
            val time = play(game, 200.0) {
                assertTrue(game.broken >= before)
                before = game.broken
                if (!game.free) assertTrue(hypot(game.x, game.y) + ReboundGame.BALL <= game.radius(0) + 0.01)
            }
            assertTrue("seed $seed half $half got out in $time", game.free)
        }
    }

    @Test
    fun theNumberOfRingsFollowsTheSong() {
        assertEquals(140, ReboundGame(195.0, Random(1), threeMin).total)
        assertEquals(233, ReboundGame(195.0, Random(1), fiveMin).total)
        assertEquals(140, ReboundGame(195.0, Random(1)).total)
        assertEquals(ReboundGame.MIN_RINGS, ReboundGame(195.0, Random(1), 5_000).total)
        assertEquals(60, ReboundGame(195.0, Random(1), threeMin, 100_000).total)
    }

    @Test
    fun aGameGivenTheSameStepsIsTheSameGame() {
        val seen = ReboundGame(195.0, Random(7), threeMin)
        val ahead = ReboundGame(195.0, Random(7), threeMin)
        val came = ArrayList<Pair<Int, Double>>()
        for (i in 0 until 9600) { ahead.sync(i * 25L / 6); ahead.step(ReboundGame.STEP); came += ahead.broken to ahead.water }
        for (i in 0 until 9600) {
            seen.sync(i * 25L / 6)
            seen.step(ReboundGame.STEP)
            assertEquals(came[i].first, seen.broken)
            assertEquals(came[i].second, seen.water, 0.0)
        }
    }

    @Test
    fun theBallIsFreeNearTheEndOfTheSong() {
        for (duration in longArrayOf(threeMin, fiveMin)) for (seed in 0 until 4) {
            val game = ReboundGame(195.0, Random(seed), duration)
            val time = play(game, duration / 1000.0 * 1.5)
            assertTrue("seed $seed free at $time", game.free)
            val at = time * 1000 / duration
            assertTrue("seed $seed free at $at of the song", at in 0.93..1.0)
        }
    }

    @Test
    fun theSongIsUnderWaterInsideAndOriginalWhileRingsAreGoing() {
        val game = ReboundGame(195.0, Random(3), threeMin)
        assertEquals(1.0, game.water, 0.0)
        var wet = 0
        var since = 1_000
        var time = 0.0
        while (!game.free && time < 200) {
            val before = game.broken
            game.sync((time * 1000).toLong())
            game.step(frame)
            time += frame
            since = if (game.broken > before) 0 else since + 1
            // clear almost at once, for as long as rings keep going, and back under water after that
            if (since in 3..50) assertEquals(0.0, game.water, 1e-9)
            if (since > 85) assertEquals(1.0, game.water, 1e-9)
            if (game.water > 0.99) wet++
        }
        assertTrue(wet > 60)
    }

    @Test
    fun noTwoGamesAreAlike() {
        fun played(seed: Int) = ReboundGame(195.0, Random(seed), threeMin).also { it.step(20.0) }
        assertNotEquals(played(1).x, played(2).x, 1e-6)
        assertNotEquals(ReboundGame(195.0, Random(1)).gapCentre(0), ReboundGame(195.0, Random(2)).gapCentre(0), 1e-6)
    }
}
