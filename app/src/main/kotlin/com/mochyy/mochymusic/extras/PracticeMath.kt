package com.mochyy.mochymusic.extras

import kotlin.math.pow

/** Practice: slower without a lower voice, and a key change of its own */
object PracticeMath {
    val Speeds = listOf(0.5f, 0.6f, 0.75f, 0.85f, 1f, 1.1f, 1.25f)
    const val MinSemitones = -6
    const val MaxSemitones = 6

    /** the player's pitch factor for a number of semitones up or down */
    fun pitchFactor(semitones: Int): Float = 2.0.pow(semitones.coerceIn(MinSemitones, MaxSemitones) / 12.0).toFloat()

    /** 75% for 0.75 */
    fun percent(speed: Float): Int = Math.round(speed * 100f)
}
