package com.mochyy.mochymusic.eq.audio

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** Four-phase windowed-sinc interpolator, matching the audio mixer's true-peak measurement. */
internal class TruePeakMeter(channels: Int) {
    private val history = Array(channels) { DoubleArray(Taps * 2) }
    private var next = 0

    fun reset() {
        history.forEach { it.fill(0.0) }
        next = 0
    }

    fun frame(samples: DoubleArray, offset: Int): Double {
        var peak = 0.0
        for (channel in history.indices) {
            val data = history[channel]
            val sample = samples[offset + channel]
            data[next] = sample
            data[next + Taps] = sample
            peak = maxOf(peak, abs(sample))
            val head = next + Taps
            for (phase in 0 until Phases) {
                val c = Coefficients[phase]
                var value = 0.0
                for (tap in 0 until Taps) value += c[tap] * data[head - tap]
                peak = maxOf(peak, abs(value))
            }
        }
        if (++next == Taps) next = 0
        return peak
    }

    private companion object {
        const val Taps = 12
        const val Phases = 4
        val Coefficients = Array(Phases) { phase ->
            DoubleArray(Taps) { tap ->
                val length = Taps * Phases
                val i = tap * Phases + phase
                val x = PI * (i - (length - 1) / 2.0) / Phases
                (if (abs(x) < 1e-9) 1.0 else sin(x) / x) * (0.5 - 0.5 * cos(2.0 * PI * (i + 0.5) / length))
            }
        }
    }
}
