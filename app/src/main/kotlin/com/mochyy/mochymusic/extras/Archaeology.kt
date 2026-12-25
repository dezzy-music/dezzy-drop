package com.mochyy.mochymusic.extras

import java.time.LocalDate
import java.time.LocalDateTime
import kotlin.math.abs

/** one year's layer: the song that sounded around this date and hour that year */
data class DigLayer(val year: Int, val songId: String, val plays: Int, val discovered: Boolean)

object Archaeology {
    const val DayWindow = 3L
    const val HourWindow = 2

    /**
     * [records] are plays from past years near this date. For each year it takes the song played most within
     * three days of today's date and two hours of the time of day; if that hour had nothing it widens to the whole day.
     * [firstPlayMs] says when each song was first ever played, to mark the layer where it was discovered.
     */
    fun layers(records: List<PlayRecord>, now: LocalDateTime, firstPlayMs: Map<String, Long>, maxLayers: Int = 6): List<DigLayer> {
        val today = now.toLocalDate()
        val byYear = records.filter { it.at.year < now.year }.groupBy { it.at.year }
        val layers = byYear.mapNotNull { (year, list) ->
            val anchor = safeYear(today, year)
            val nearDate = list.filter { abs(java.time.temporal.ChronoUnit.DAYS.between(anchor, it.at.toLocalDate())) <= DayWindow }
            val nearHour = nearDate.filter { hourGap(it.at.hour, now.hour) <= HourWindow }
            val pool = nearHour.ifEmpty { nearDate }
            val best = pool.groupBy { it.songId }.maxByOrNull { (_, v) -> v.size * 1_000_000_000L + v.sumOf { it.playTimeMs } } ?: return@mapNotNull null
            val first = firstPlayMs[best.key]
            val discovered = first != null && abs(java.time.temporal.ChronoUnit.DAYS.between(anchor, LocalDateTime.ofEpochSecond(first / 1000, 0, java.time.ZoneOffset.UTC).toLocalDate())) <= DayWindow
            DigLayer(year, best.key, best.value.size, discovered)
        }
        return layers.sortedByDescending { it.year }.take(maxLayers)
    }

    private fun safeYear(date: LocalDate, year: Int): LocalDate = date.withYear(year)

    private fun hourGap(a: Int, b: Int): Int = minOf(abs(a - b), 24 - abs(a - b))
}
