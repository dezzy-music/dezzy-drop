package com.mochyy.mochymusic.extras

import com.mochyy.mochymusic.crossmix.TrackAnalysis
import kotlin.math.abs

/**
 * What the Extras screens need from a song's analysis, with no Android in it.
 * [barStartsMs] are the bar starts, [sectionStartsMs] where the analysis says a new section begins,
 * [energyPerSecond] the 0..1 loudness for each second.
 */
class SongGrid(
    val durationMs: Long,
    val barStartsMs: LongArray,
    val sectionStartsMs: LongArray,
    val energyPerSecond: FloatArray,
) {
    /** true when there are enough bars to cut and join on the beat */
    val hasBars: Boolean get() = barStartsMs.size >= 8

    val barLengthMs: Long
        get() = if (barStartsMs.size >= 2) (barStartsMs.last() - barStartsMs.first()) / (barStartsMs.size - 1) else 0L

    /** the bar start closest to [ms]; [ms] itself when the song has no bars */
    fun nearestBar(ms: Long): Long = barStartsMs.minByOrNull { abs(it - ms) } ?: ms

    fun barAtOrBefore(ms: Long): Long = barStartsMs.lastOrNull { it <= ms } ?: ms

    fun barAtOrAfter(ms: Long): Long = barStartsMs.firstOrNull { it >= ms } ?: ms

    fun barsBetween(startMs: Long, endMs: Long): Int = barStartsMs.count { it >= startMs && it < endMs }

    fun energyBetween(startMs: Long, endMs: Long): Float {
        if (energyPerSecond.isEmpty()) return 0f
        val from = (startMs / 1_000L).toInt().coerceIn(0, energyPerSecond.lastIndex)
        val to = ((endMs - 1) / 1_000L).toInt().coerceIn(from, energyPerSecond.lastIndex)
        var sum = 0f
        for (i in from..to) sum += energyPerSecond[i]
        return sum / (to - from + 1)
    }

    companion object {
        fun from(analysis: TrackAnalysis, durationMs: Long): SongGrid {
            val bars = if (analysis.isBeatReliable) analysis.barStartsMs() else LongArray(0)
            val starts = analysis.sectionBars.toList().mapNotNull { bars.getOrNull(it) }.toLongArray()
            val total = if (durationMs > 0) durationMs else analysis.analyzedMs
            return SongGrid(total, bars, starts, analysis.energy)
        }
    }
}
