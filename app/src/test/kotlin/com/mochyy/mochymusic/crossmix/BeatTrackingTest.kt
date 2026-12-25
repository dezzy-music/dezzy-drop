package com.mochyy.mochymusic.crossmix

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

class BeatTrackingTest {
    /** a dense wall of sound starting from dead silence, its beats barely above it: it used to come back with a beat or two */
    @Test
    fun oneHugeJumpDoesNotLoseTheBeats() {
        val rate = StreamingTrackAnalyzer.SampleRate
        val random = Random(4)
        val period = 0.375
        val samples = FloatArray(rate * 60) { if (it < rate * 2) 0f else (random.nextFloat() - 0.5f) * 0.5f }
        for (k in 6 until 159) hit(samples, (0.2 + k * period) * rate, 0.12, rate)
        val analyzer = StreamingTrackAnalyzer()
        analyzer.feed(samples, samples.size)
        val result = analyzer.finish(complete = true)!!
        assertTrue("${result.beatsMs.size} beats at ${result.bpm}", result.beatsMs.size >= 70)
        val off = result.beatsMs.map { ms -> ((ms / 1000.0 - 0.2) / period).let { abs(it - Math.round(it)) * period * 1000 } }.sorted()
        assertEquals("median distance to the real beat in ms", 0.0, off[off.size / 2], 25.0)
    }

    private fun hit(out: FloatArray, at: Double, level: Double, rate: Int) {
        val from = at.toInt()
        for (i in 0 until rate / 8) if (from + i < out.size) {
            out[from + i] += (level * exp(-i / (rate * 0.03)) * (sin(2 * PI * 90 * i / rate) + 0.5 * sin(2 * PI * 2300 * i / rate))).toFloat()
        }
    }
}
