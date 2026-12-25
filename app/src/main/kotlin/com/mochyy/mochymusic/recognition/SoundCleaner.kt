// SoundCleaner.kt: gets a quiet or noisy recording ready for the song search. Plain maths on 16-bit samples, no Android in here.

package com.mochyy.mochymusic.recognition

import com.mochyy.mochymusic.lyrics.Fft
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

internal object SoundCleaner {
    private const val Frame = 1_024
    private const val Hop = Frame / 2

    // the quietest a bin is turned down to; all the way to zero leaves chirps the search takes for notes
    private const val Floor = 0.1f

    // how loud the result ends up, and the most it may be turned up
    private const val Target = 0.7f
    private const val MaxBoost = 60f

    /** Average loudness from 0 to 1. */
    fun level(samples: ShortArray): Float {
        if (samples.isEmpty()) return 0f
        var sum = 0.0
        for (s in samples) sum += s.toDouble() * s
        return (sqrt(sum / samples.size) / 32_768.0).toFloat()
    }

    /** True when there is nothing to search in: a muted microphone or an app that doesn't let itself be heard. */
    fun isSilent(samples: ShortArray): Boolean = samples.none { abs(it.toInt()) > 12 }

    /** Takes the rumble out and brings a quiet recording up, without clipping. */
    fun boost(samples: ShortArray, sampleRate: Int): ShortArray = loud(highPass(samples, sampleRate))

    /** [boost] with the steady noise of the place (air, traffic, a murmur) taken out as well. */
    fun clean(samples: ShortArray, sampleRate: Int): ShortArray {
        if (samples.size < Frame * 4) return boost(samples, sampleRate)
        return loud(withoutNoise(highPass(samples, sampleRate)))
    }

    /**
     * How much of the recording is steady noise, from 0 (all music) to 1. Music comes and goes in each pitch;
     * noise fills them all the time, so its quiet moments are nearly as loud as its average.
     */
    fun noise(samples: ShortArray): Float {
        if (samples.size < Frame * 8) return 0f
        val frames = spectra(FloatArray(samples.size) { samples[it] / 32_768f })
        val floor = noiseFloor(frames)
        var quiet = 0.0
        var all = 0.0
        for (bin in 8 until 320) {
            var mean = 0.0
            for (frame in frames) mean += frame.size(bin)
            all += mean / frames.size
            quiet += floor[bin]
        }
        return if (all <= 0.0) 0f else (quiet / all).toFloat().coerceIn(0f, 1f)
    }

    /** The recording played [factor] times faster (or slower under 1), pitch and all: undoes a sped-up or slowed-down version. */
    fun speed(samples: ShortArray, factor: Double): ShortArray {
        if (factor == 1.0 || samples.size < 2) return samples
        return ShortArray((samples.size / factor).toInt()) { i ->
            val at = i * factor
            val left = at.toInt().coerceAtMost(samples.size - 2)
            val part = at - left
            (samples[left] * (1 - part) + samples[left + 1] * part).toInt().toShort()
        }
    }

    private class Spectrum(val re: FloatArray, val im: FloatArray) {
        fun size(bin: Int): Float = sqrt(re[bin] * re[bin] + im[bin] * im[bin])
    }

    private val fft = Fft(Frame)

    // applied going in and coming out, so halves that overlap add back up to the original
    private val window = FloatArray(Frame) { sin(PI * (it + 0.5) / Frame).toFloat() }

    private fun spectra(samples: FloatArray): List<Spectrum> = List((samples.size - Frame) / Hop + 1) { f ->
        val re = FloatArray(Frame) { samples[f * Hop + it] * window[it] }
        val im = FloatArray(Frame)
        fft.transform(re, im)
        Spectrum(re, im)
    }

    // each pitch at its quietest fifth of the time
    private fun noiseFloor(frames: List<Spectrum>): FloatArray {
        val sizes = FloatArray(frames.size)
        return FloatArray(Frame / 2 + 1) { bin ->
            for (f in frames.indices) sizes[f] = frames[f].size(bin)
            sizes.sort()
            sizes[frames.size / 5]
        }
    }

    private fun withoutNoise(samples: FloatArray): FloatArray {
        val frames = spectra(samples)
        val floor = noiseFloor(frames)
        val out = FloatArray(samples.size)
        val gains = FloatArray(Frame / 2 + 1) { 1f }
        for ((f, frame) in frames.withIndex()) {
            for (bin in 0..Frame / 2) {
                val size = frame.size(bin)
                val wanted = if (size <= 0f) Floor else max(Floor, 1f - 1.4f * floor[bin] / size)
                // opens at once for a new note and closes slowly after it
                gains[bin] = if (wanted > gains[bin]) wanted else gains[bin] * 0.5f + wanted * 0.5f
                // the inverse transform is the forward one with the imaginary part turned over
                frame.re[bin] *= gains[bin]
                frame.im[bin] *= -gains[bin]
                if (bin in 1 until Frame / 2) {
                    frame.re[Frame - bin] = frame.re[bin]
                    frame.im[Frame - bin] = -frame.im[bin]
                }
            }
            fft.transform(frame.re, frame.im)
            for (i in 0 until Frame) out[f * Hop + i] += frame.re[i] / Frame * window[i]
        }
        return out
    }

    // one pole at 120 Hz: hands on the phone, wind and hum
    private fun highPass(samples: ShortArray, sampleRate: Int): FloatArray {
        val keep = (1.0 / (1.0 + 2 * PI * 120 / sampleRate)).toFloat()
        var before = 0f
        var last = 0f
        return FloatArray(samples.size) { i ->
            val now = samples[i] / 32_768f
            last = keep * (last + now - before)
            before = now
            last
        }
    }

    // measured on all but the loudest thousandth, so one clap doesn't leave the music low
    private fun loud(samples: FloatArray): ShortArray {
        val sizes = FloatArray(samples.size) { abs(samples[it]) }.also { it.sort() }
        val peak = if (sizes.isEmpty()) 0f else sizes[((sizes.size - 1) * 0.999).toInt()]
        val gain = if (peak <= 0f) 1f else (Target / peak).coerceAtMost(MaxBoost)
        return ShortArray(samples.size) { (samples[it] * gain * 32_767f).toInt().coerceIn(-32_768, 32_767).toShort() }
    }
}
