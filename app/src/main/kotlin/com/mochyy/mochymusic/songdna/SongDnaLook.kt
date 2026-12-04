// SongDnaLook.kt: the pure maths of how Song DNA looks (no screen): the helix's depth to thickness and brightness, and the
// colour of a cover made readable (contrast of at least 4.5:1, as WCAG asks for text).

package com.mochyy.mochymusic.songdna

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

/** Depth of a strand at height [t] (0..1): +1 right in front, -1 right behind. The other strand is [PI] away, so they cross for real. */
fun helixDepth(t: Float, turns: Float, phase: Float, offset: Float): Float =
    cos(2f * PI.toFloat() * turns * t + phase + offset)

/** Sideways position of a strand, as a fraction of [amp] around the centre; the ends narrow so the helix closes softly. */
fun helixSide(t: Float, turns: Float, phase: Float, offset: Float): Float =
    (0.3f + 0.7f * sin(PI.toFloat() * t).coerceAtLeast(0f).pow(0.7f)) * sin(2f * PI.toFloat() * turns * t + phase + offset)

/** The strand in front is thicker: 3.2 dp behind, 10.2 dp in front. */
fun strandWidthDp(depth: Float): Float = 3.2f + 7f * (depth.coerceIn(-1f, 1f) + 1f) / 2f

/** The strand in front is brighter: 45 % behind, 100 % in front. */
fun strandAlpha(depth: Float): Float = 0.45f + 0.55f * (depth.coerceIn(-1f, 1f) + 1f) / 2f

/** A rung closes during the 10 % of the helix drawing that follows its height [t]: 0 = open (nothing seen), 1 = fully closed. */
fun rungClose(reveal: Float, t: Float): Float = if (reveal >= 1f) 1f else ((reveal - t) / 0.1f).coerceIn(0f, 1f)

// ---- colour ----

private fun channel(v: Int): Double {
    val c = v / 255.0
    return if (c <= 0.03928) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
}

/** Relative luminance of an opaque 0xRRGGBB colour. */
fun luminance(rgb: Int): Double =
    0.2126 * channel((rgb shr 16) and 0xFF) + 0.7152 * channel((rgb shr 8) and 0xFF) + 0.0722 * channel(rgb and 0xFF)

fun contrastRatio(a: Int, b: Int): Double {
    val la = luminance(a)
    val lb = luminance(b)
    return (maxOf(la, lb) + 0.05) / (minOf(la, lb) + 0.05)
}

fun blendRgb(from: Int, to: Int, f: Float): Int {
    fun ch(shift: Int): Int = (((from shr shift) and 0xFF) + ((((to shr shift) and 0xFF) - ((from shr shift) and 0xFF)) * f)).toInt().coerceIn(0, 255)
    return (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
}

/** [color] darkened (towards black) just as much as needed for white text on it to reach [min]; unchanged when it already does. */
fun darkenForWhiteText(color: Int, min: Double = 4.5): Int {
    var out = color and 0xFFFFFF
    var step = 0
    while (contrastRatio(out, 0xFFFFFF) < min && step < 20) {
        step++
        out = blendRgb(color and 0xFFFFFF, 0x000000, step * 0.05f)
    }
    return out
}

/** Black or white, whichever reads better on [background] (and at least [min] when either can). */
fun inkOn(background: Int): Int = if (contrastRatio(0x000000, background) >= contrastRatio(0xFFFFFF, background)) 0x000000 else 0xFFFFFF

/** The full-screen story card: its two background colours and the ink (0x000000 or 0xFFFFFF) of the text on it, always at 4.5:1 or more. */
data class StoryPalette(val top: Int, val bottom: Int, val ink: Int)

fun storyPalette(tone: Int): StoryPalette {
    val top = tone and 0xFFFFFF
    if (contrastRatio(0x000000, top) >= 4.5) {
        // black text: the lower colour is darker only while black still reads on it
        val low = blendRgb(top, 0x000000, 0.18f)
        return StoryPalette(top, if (contrastRatio(0x000000, low) >= 4.5) low else top, 0x000000)
    }
    val dark = darkenForWhiteText(top)
    return StoryPalette(dark, blendRgb(dark, 0x000000, 0.25f), 0xFFFFFF)
}
