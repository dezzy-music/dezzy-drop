package com.mochyy.mochymusic.ui

import com.mochyy.mochymusic.ui.screens.dj.DeckHandOver
import com.mochyy.mochymusic.ui.screens.experiences.rouletteSpinAt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HandOverTest {
    @Test
    fun theSongGoesOnWhereTheDecksLeftIt() {
        val hand = DeckHandOver { 0L }
        // nothing was taken: the player keeps its own song
        hand.at("a", 5_000L, 100L)
        assertNull(hand.leave(200L))

        hand.take()
        assertFalse(hand.sounding)
        hand.at("a", 5_000L, 1_000L)
        assertTrue(hand.sounding)
        val deck = hand.leave(1_250L)!!
        assertEquals("a", deck.id)
        assertEquals(5_250L, deck.positionMs)
        // only once
        assertNull(hand.leave(1_300L))
    }

    @Test
    fun aStoppedDeckGivesNothingBack() {
        val hand = DeckHandOver { 0L }
        hand.take()
        hand.at("a", 5_000L, 1_000L)
        hand.quiet()
        assertNull(hand.leave(1_100L))
        assertFalse(hand.held)
    }

    @Test
    fun theRouletteBrakesOnTheChosenOne() {
        assertEquals(2f, rouletteSpinAt(2f, 30f, 0f), 1e-4f)
        assertEquals(30f, rouletteSpinAt(2f, 30f, 1f), 1e-4f)
        var before = 2f
        var step = Float.MAX_VALUE
        for (i in 1..20) {
            val at = rouletteSpinAt(2f, 30f, i / 20f)
            assertTrue(at >= before && at - before <= step + 1e-3f)
            step = at - before
            before = at
        }
    }
}
