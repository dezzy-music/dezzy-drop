package com.mochyy.mochymusic.eq

/**
 * Where in the song Rebound's effect lifts: only from each place in [from] to its place in [to], while the ball goes
 * through a ring, and for good after [freeMs]. The sound is worked out well before it is heard, so the places are given
 * ahead of time and each piece of sound looks up its own.
 */
class ReboundTimeline(private val from: DoubleArray, private val to: DoubleArray, private val freeMs: Double) {
    fun at(positionMs: Double): Float {
        if (positionMs >= freeMs) return 0f
        val found = from.binarySearch(positionMs)
        val i = if (found >= 0) found else -found - 2
        return if (i >= 0 && positionMs < to[i]) 0f else 1f
    }
}
