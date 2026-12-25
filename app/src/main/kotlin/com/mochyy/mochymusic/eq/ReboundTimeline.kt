package com.mochyy.mochymusic.eq

/**
 * What Rebound's effect does over the next moment of the song: how much of it there is ([water], 0 to 1) at each of the
 * places of the song in [placesMs], in order. The sound is worked out well before it is heard, so the game says it ahead
 * of time and each piece of sound takes the value of its own place in the song. Past the last one it is [after].
 */
class ReboundTimeline(private val placesMs: DoubleArray, private val water: FloatArray, private val after: Float) {
    fun at(positionMs: Double): Float {
        if (placesMs.isEmpty() || positionMs > placesMs.last() + PAST_MS) return after
        val found = placesMs.binarySearch(positionMs)
        return water[(if (found >= 0) found else -found - 2).coerceIn(0, water.size - 1)]
    }

    private companion object {
        const val PAST_MS = 20.0
    }
}
