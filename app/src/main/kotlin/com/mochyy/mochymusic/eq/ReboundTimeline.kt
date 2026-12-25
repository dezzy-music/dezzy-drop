package com.mochyy.mochymusic.eq

/**
 * What Rebound's effect does over the next moment of the song: how much of it there is (0 to 1) every [stepMs] from
 * [startMs]. The sound is worked out well before it is heard, so the game says it ahead of time and each piece of
 * sound takes the value of its own place in the song.
 */
class ReboundTimeline(private val startMs: Double, private val stepMs: Double, private val water: FloatArray) {
    fun at(positionMs: Double): Float =
        water[((positionMs - startMs) / stepMs).toInt().coerceIn(0, water.size - 1)]
}
