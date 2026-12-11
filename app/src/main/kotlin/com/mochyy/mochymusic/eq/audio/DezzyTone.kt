package com.mochyy.mochymusic.eq.audio

import com.mochyy.mochymusic.eq.data.FilterType
import kotlin.math.PI
import kotlin.math.exp

enum class DezzySoundMode(val enabled: Boolean, val tone: Boolean, val width: Double) {
    Off(false, false, 0.0),
    Protection(true, false, 0.0),
    Speaker(true, true, 0.0),
    Headphones(true, true, 0.10);

    companion object {
        fun select(enabled: Boolean, ownEqualizer: Boolean, headphones: Boolean, exclusive: Boolean = false) =
            when {
                !enabled || exclusive -> Off
                ownEqualizer -> Protection
                headphones -> Headphones
                else -> Speaker
            }
    }
}

/**
 * Sub-bass shelf and phase-coherent Mid/Side from OpenTune's Dezzy DSP (GPL-3.0).
 * Uses Audio Lab's existing double-precision biquad. The shelf is calibrated at 68 Hz.
 */
internal class DezzyTone {
    private val shelf = DoubleArray(Biquad.Stride)
    private val z1 = DoubleArray(8)
    private val z2 = DoubleArray(8)
    private var bassMix = 0.0
    private var width = 0.0
    private var sideLow = 0.0
    private var sideCoefficient = 0.0
    private var ramp = 0.0

    fun configure(rate: Int) {
        Biquad.coefficients(FilterType.LSC, 110.0, 2.3, 0.68, rate, shelf)
        sideCoefficient = 1.0 - exp(-2.0 * PI * 160.0 / rate)
        ramp = 1.0 / (rate * 0.025).coerceAtLeast(1.0)
    }

    fun reset() {
        z1.fill(0.0)
        z2.fill(0.0)
        sideLow = 0.0
        bassMix = 0.0
        width = 0.0
    }

    fun canBypass(mode: DezzySoundMode): Boolean = !mode.tone && bassMix == 0.0 && width == 0.0

    fun process(samples: DoubleArray, frames: Int, channels: Int, mode: DezzySoundMode) {
        if (canBypass(mode)) return
        val bassTarget = if (mode.tone) 1.0 else 0.0
        val widthTarget = if (channels == 2) mode.width else 0.0
        var index = 0
        repeat(frames) {
            bassMix += (bassTarget - bassMix).coerceIn(-ramp, ramp)
            width += (widthTarget - width).coerceIn(-ramp, ramp)
            if (bassMix > 0.0) {
                for (channel in 0 until channels) {
                    val input = samples[index + channel]
                    val filtered = shelf[0] * input + z1[channel]
                    z1[channel] = shelf[1] * input - shelf[3] * filtered + z2[channel]
                    z2[channel] = shelf[2] * input - shelf[4] * filtered
                    samples[index + channel] = input + (filtered - input) * bassMix
                }
            }
            if (width > 0.0) {
                val left = samples[index]
                val right = samples[index + 1]
                val side = (left - right) * 0.5
                sideLow += sideCoefficient * (side - sideLow)
                val extra = (side - sideLow) * (0.58 * width) - sideLow * (0.18 * width)
                samples[index] = left + extra
                samples[index + 1] = right - extra
            }
            index += channels
        }
        if (bassMix == 0.0) { z1.fill(0.0); z2.fill(0.0) }
        if (width == 0.0) sideLow = 0.0
    }
}

/** The same TPDF generator for the precision sink and the EQ's final 16-bit conversion. */
internal class TpdfDither(private var seed: Int = 0x2545F491) {
    fun nextLsb(): Double {
        seed = seed xor (seed shl 13)
        seed = seed xor (seed ushr 17)
        seed = seed xor (seed shl 5)
        return ((seed and 0xFFFF) - ((seed ushr 16) and 0xFFFF)) / 65536.0
    }
}
