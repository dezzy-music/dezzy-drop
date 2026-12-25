package com.mochyy.mochymusic.cast

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StereoMixTest {
    @Test fun stereoStaysAsItIs() {
        val pcm = shortArrayOf(100, -200, 300, -400)
        assertEquals(pcm.toList(), StereoMix.mix(pcm, 2, 2).toList())
    }

    @Test fun monoGoesToBothSides() {
        assertEquals(listOf<Short>(5, 5, -7, -7), StereoMix.mix(shortArrayOf(5, -7), 1, 2).toList())
    }

    @Test fun fullScaleSurroundNeverClips() {
        for (channels in listOf(3, 4, 5, 6, 7, 8)) {
            val pcm = ShortArray(channels) { Short.MAX_VALUE }
            val out = StereoMix.mix(pcm, channels, 1)
            assertTrue("channels=$channels", out.all { it in 0..Short.MAX_VALUE })
        }
        val loud = ShortArray(6) { Short.MIN_VALUE }
        assertTrue(StereoMix.mix(loud, 6, 1).all { it >= Short.MIN_VALUE })
    }

    @Test fun centerReachesBothSidesAndFrontStaysOnItsSide() {
        // 5.1 order: FL FR FC LFE BL BR
        val centerOnly = StereoMix.mix(shortArrayOf(0, 0, 10000, 0, 0, 0), 6, 1)
        assertTrue(centerOnly[0] > 0 && centerOnly[0] == centerOnly[1])
        val leftOnly = StereoMix.mix(shortArrayOf(10000, 0, 0, 0, 0, 0), 6, 1)
        assertTrue(leftOnly[0] > 0)
        assertEquals(0, leftOnly[1].toInt())
        // the subwoofer channel is left out
        val lfe = StereoMix.mix(shortArrayOf(0, 0, 0, 10000, 0, 0), 6, 1)
        assertEquals(0, lfe[0].toInt())
    }

    @Test fun framesAndResampleKeepTheLength() {
        assertEquals(8, StereoMix.mix(ShortArray(24), 6, 4).size)
        val stereo = ShortArray(441 * 2) { 1000 }
        assertEquals(480 * 2, StereoMix.resample(stereo, 44100, 48000).size)
        assertTrue(StereoMix.resample(stereo, 48000, 48000) === stereo)
    }

    @Test fun floatSamplesAreClamped() {
        assertEquals(listOf<Short>(32767, -32768, 0), StereoMix.floatToShort(floatArrayOf(2f, -2f, 0f)).toList())
    }
}
