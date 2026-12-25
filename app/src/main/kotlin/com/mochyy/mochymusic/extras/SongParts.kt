package com.mochyy.mochymusic.extras

enum class PartKind { Intro, Chorus, Bridge, Final, Numbered }

/** one stretch of a song; [number] counts from 1 and is what shows when [kind] is Numbered */
data class Part(val number: Int, val startMs: Long, val endMs: Long, val kind: PartKind, val energy: Float) {
    val segment: Segment get() = Segment(startMs, endMs)
}

/**
 * Cuts a song into parts from the analysis' real sections and names one only when the loudness backs it:
 * a Chorus is a loud part that comes back at least twice, a Bridge a quieter part between choruses,
 * the Final the last part when it is not loud. Anything else stays Part 1, 2, 3.
 */
object SongParts {
    private const val MinPartMs = 8_000L
    private const val FallbackBlockMs = 20_000L

    fun split(grid: SongGrid): List<Part> {
        val duration = grid.durationMs
        if (duration <= 0L) return emptyList()
        val cuts = when {
            grid.sectionStartsMs.isNotEmpty() -> grid.sectionStartsMs.toList()
            grid.hasBars -> {
                val every = (grid.barLengthMs * 16).coerceAtLeast(MinPartMs)
                generateSequence(every) { it + every }.takeWhile { it < duration }.map { grid.nearestBar(it) }.toList()
            }
            else -> generateSequence(FallbackBlockMs) { it + FallbackBlockMs }.takeWhile { it < duration }.toList()
        }
        val edges = (listOf(0L) + cuts.filter { it in 1 until duration } + duration).distinct().sorted().toMutableList()
        // parts that are too short fold into the one before them
        var i = 1
        while (i < edges.size - 1) {
            if (edges[i] - edges[i - 1] < MinPartMs) edges.removeAt(i) else i++
        }
        if (edges.size >= 3 && edges[edges.size - 1] - edges[edges.size - 2] < MinPartMs) edges.removeAt(edges.size - 2)
        val raw = (0 until edges.size - 1).map { Triple(it + 1, edges[it], edges[it + 1]) }
        val energies = raw.map { grid.energyBetween(it.second, it.third) }
        val kinds = nameThem(raw.map { it.third - it.second }, raw.map { it.second }, energies, duration, grid.sectionStartsMs.isNotEmpty())
        return raw.indices.map { Part(raw[it].first, raw[it].second, raw[it].third, kinds[it], energies[it]) }
    }

    private fun nameThem(lengths: List<Long>, starts: List<Long>, energy: List<Float>, duration: Long, realSections: Boolean): List<PartKind> {
        val kinds = MutableList(energy.size) { PartKind.Numbered }
        if (!realSections || energy.size < 4) return kinds
        val max = energy.max()
        val loud = energy.indices.filter { energy[it] >= max * 0.92f && energy[it] >= 0.55f }
        if (loud.size >= 2) loud.forEach { kinds[it] = PartKind.Chorus }
        val avgLoud = if (loud.size >= 2) loud.map { energy[it] }.average().toFloat() else max
        val lastChorus = loud.lastOrNull() ?: -1
        if (loud.size >= 2) {
            for (i in 1 until energy.size - 1) {
                if (kinds[i] == PartKind.Numbered && starts[i] >= duration * 0.45 && i < lastChorus &&
                    energy[i] <= avgLoud * 0.8f && loud.any { it < i }
                ) kinds[i] = PartKind.Bridge
            }
        }
        val last = energy.lastIndex
        if (kinds[last] == PartKind.Numbered && energy[last] < max * 0.9f && lengths[last] >= MinPartMs) kinds[last] = PartKind.Final
        if (energy[0] < max * 0.6f && kinds[0] == PartKind.Numbered) kinds[0] = PartKind.Intro
        return kinds
    }
}
