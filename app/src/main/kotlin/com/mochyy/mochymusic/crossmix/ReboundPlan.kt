package com.mochyy.mochymusic.crossmix

import kotlin.math.roundToInt

internal class ReboundPlan(
    val endMs: Long,
    val dropMs: Long,
    val total: Int,
    val impacts: LongArray,
    private val weights: DoubleArray,
) {
    fun intervalAt(position: Long): Int {
        val found = impacts.binarySearch(position)
        return (if (found < 0) -found - 2 else found).coerceIn(0, impacts.lastIndex - 1)
    }

    fun brokenAt(position: Long): Int {
        if (position <= 0) return 0
        if (position >= endMs) return total
        val i = intervalAt(position)
        val ratio = (position - impacts[i]).toDouble() / (impacts[i + 1] - impacts[i])
        return ((weights[i] + ratio * (weights[i + 1] - weights[i])) * total / weights.last())
            .toInt().coerceIn(0, total - 1)
    }

    companion object {
        fun from(durationMs: Long, analysis: TrackAnalysis?): ReboundPlan {
            val duration = durationMs.coerceAtLeast(1L)
            val end = analysis?.trailingSilenceStartMs?.takeIf {
                analysis.complete && it >= maxOf(1L, duration / 2) && it <= duration
            } ?: duration
            val curve = analysis?.energy?.map { if (it.isFinite()) it.coerceIn(0f, 1f) else 0f }.orEmpty()
            val mean = if (curve.isEmpty()) 0.5 else curve.average()
            val total = (duration / 1000.0 * (40.0 + 40.0 * mean)).roundToInt().coerceIn(1, 20_000)
            fun energyAt(ms: Long): Double =
                curve.getOrNull((ms / 1000).toInt())?.toDouble() ?: mean
            val reliable = analysis?.isBeatReliable == true
            val beats = if (reliable) analysis?.beatsMs?.asList().orEmpty() else {
                val peaks = curve.indices.filter { i ->
                    i > 0 && i < curve.lastIndex && curve[i] >= curve[i - 1] && curve[i] > curve[i + 1]
                }.map { it * 1000L }
                peaks.ifEmpty { (500L until end step 500L).toList() }
            }
            val impacts = (listOf(0L) + beats.filter { it in 1L until end } + end).distinct().sorted().toLongArray()
            val sections = if (reliable && analysis != null) analysis.sectionBars.asSequence().mapNotNull { bar ->
                analysis.barBeats.getOrNull(bar)?.let { analysis.beatsMs.getOrNull(it) }
            }.toList() else emptyList()
            val fallback = (end * 0.30).toLong().coerceIn(1L, end)
            val candidates = sections.filter { it in (end / 8)..(end * 3 / 4) }.ifEmpty {
                (1_000L..(end * 3 / 4) step 1_000L).filter { it >= end / 8 }
            }
            fun jump(ms: Long) = energyAt(ms + 1_000) - energyAt(ms - 1_000)
            val drop = candidates.maxByOrNull(::jump)?.takeIf { jump(it) > 0.10 } ?: fallback
            val weights = DoubleArray(impacts.size)
            for (i in 1..impacts.lastIndex) {
                val start = impacts[i - 1]
                val stop = impacts[i]
                weights[i] = weights[i - 1] + (stop - start) * (0.35 + energyAt((start + stop) / 2) * 1.65)
            }
            return ReboundPlan(end, drop, total, impacts, weights)
        }
    }
}
