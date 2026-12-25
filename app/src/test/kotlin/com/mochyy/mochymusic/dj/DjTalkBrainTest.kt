package com.mochyy.mochymusic.dj

import com.mochyy.mochymusic.dj.DjTalkBrain.Moment
import com.mochyy.mochymusic.dj.DjTalkBrain.Reason
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class DjTalkBrainTest {
    @Test
    fun onlyAtTheStartMeansOnlyAtTheStart() {
        assertNull(DjTalkBrain.decide(Moment(9, 60.0, blockStarts = true), "start", 0.0))
    }

    @Test
    fun neverTwiceInARowNorWhileSkipping() {
        assertNull(DjTalkBrain.decide(Moment(1, 1.0, blockStarts = true), "blocks", 0.0))
        assertNull(DjTalkBrain.decide(Moment(3, 10.0, skipsInRow = 1), "often", 0.0))
        assertNull(DjTalkBrain.decide(Moment(3, 10.0, skipsInRow = 4), "often", 0.0))
        assertEquals(Reason.AFTER_SKIPS, DjTalkBrain.decide(Moment(3, 10.0, skipsInRow = 3), "blocks", 0.1))
    }

    @Test
    fun aLongSilenceAlwaysEnds() {
        assertEquals(Reason.LONG_SILENCE, DjTalkBrain.decide(Moment(7, 24.0), "blocks", 0.999))
        assertNotNull(DjTalkBrain.decide(Moment(4, 12.0), "often", 0.999))
    }

    /** a long session: the gaps are not all the same, and chatty talks more than normal */
    @Test
    fun theGapsVary() {
        fun gaps(mode: String): List<Int> {
            val r = Random(7)
            val out = ArrayList<Int>()
            var since = 0
            repeat(600) {
                since++
                if (DjTalkBrain.decide(Moment(since, since * 3.4, newToYou = it % 3 == 0), mode, r.nextDouble()) != null) {
                    out += since
                    since = 0
                }
            }
            return out
        }
        val normal = gaps("blocks")
        val often = gaps("often")
        assertTrue(normal.toSet().size >= 4)
        assertTrue(often.average() < normal.average())
        assertTrue(normal.average() in 2.5..6.0)
    }
}
