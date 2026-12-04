// TimeMachineRules.kt: the plain rules behind the Time machine screen (month and year ranges, which months have history,
// the device of each decade, the "A year ago" pick, the hits search). No Android here, so they can be tested alone.

package com.mochyy.mochymusic.timemachine

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit

object TimeMachineRules {
    enum class Era { VINYL, CASSETTE, CD, MP3, PHONE, SPEAKER }

    /** From [startMillis] up to, but not including, [endMillis]. */
    data class Span(val startMillis: Long, val endMillis: Long)

    // the play history keeps the phone's wall-clock time as if it were UTC, so a range never moves with the time zone
    private fun LocalDate.stored(): Long = atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli()

    /** A whole month, or the whole year when [month] is null. */
    fun span(year: Int, month: Int?): Span {
        val start = LocalDate.of(year, month ?: 1, 1)
        val end = if (month == null) start.plusYears(1) else start.plusMonths(1)
        return Span(start.stored(), end.stored())
    }

    fun dateOf(storedMillis: Long): LocalDate =
        LocalDateTime.ofEpochSecond(Math.floorDiv(storedMillis, 1000L), 0, ZoneOffset.UTC).toLocalDate()

    /** The device on the cover: vinyl up to the 70s, then one per decade. */
    fun eraFor(year: Int): Era = when {
        year < 1980 -> Era.VINYL
        year < 1990 -> Era.CASSETTE
        year < 2000 -> Era.CD
        year < 2010 -> Era.MP3
        year < 2020 -> Era.PHONE
        else -> Era.SPEAKER
    }

    /** 1994 -> 90, 2003 -> 0. */
    fun decadeOf(year: Int): Int = Math.floorMod(year, 100) / 10 * 10

    /** True when the month is not in the future and does not end before the first play. */
    fun monthHasHistory(year: Int, month: Int, firstMillis: Long?, today: LocalDate): Boolean {
        if (firstMillis == null) return false
        if (YearMonth.of(year, month).isAfter(YearMonth.from(today))) return false
        return span(year, month).endMillis > firstMillis
    }

    fun yearHasHistory(year: Int, firstMillis: Long?, today: LocalDate): Boolean {
        if (firstMillis == null || year > today.year) return false
        return span(year, null).endMillis > firstMillis
    }

    /** The first month that can have history, to offer "Go to ..."; null when nothing was ever played. */
    fun firstMonth(firstMillis: Long?): YearMonth? = firstMillis?.let { YearMonth.from(dateOf(it)) }

    fun monthsAgo(year: Int, month: Int, today: LocalDate): Int =
        ChronoUnit.MONTHS.between(YearMonth.of(year, month), YearMonth.from(today)).toInt()

    /** The month the "A year ago" card is about, or null when the history does not reach back that far. */
    fun yearAgoMonth(today: LocalDate, firstMillis: Long?): YearMonth? {
        if (firstMillis == null) return null
        val target = YearMonth.from(today).minusYears(1)
        return target.takeIf { span(it.year, it.monthValue).endMillis > firstMillis }
    }

    /** What is searched for the "Hits of ..." mode. */
    fun hitsQuery(year: Int): String = "hits $year"

    // ---- the ruler: every tick is a day (or a month), its height is how much was listened to ----

    /** Years the ruler reaches back before the first play, so the empty years can be seen (and tapped) too. */
    private const val YEARS_BEFORE_HISTORY = 15
    private const val FIRST_RULER_YEAR = 1970

    fun rulerStartYear(firstMillis: Long?, today: LocalDate): Int {
        val first = firstMillis?.let { dateOf(it).year } ?: today.year
        return (minOf(first, today.year) - YEARS_BEFORE_HISTORY).coerceAtLeast(FIRST_RULER_YEAR)
    }

    /** Position of a month on the ruler (0 = January of [startYear]). */
    fun monthIndex(startYear: Int, year: Int, month: Int): Int = (year - startYear) * 12 + (month - 1)

    fun monthAt(startYear: Int, index: Int): YearMonth = YearMonth.of(startYear + Math.floorDiv(index, 12), Math.floorMod(index, 12) + 1)

    /** Height of a tick from 0 to 1: a stub when nothing was played, otherwise 18 % up to 100 % for the busiest. */
    fun rulerHeight(ms: Long, maxMs: Long): Float =
        if (ms <= 0L || maxMs <= 0L) 0.06f else (0.18f + 0.82f * (ms.toFloat() / maxMs)).coerceAtMost(1f)

    /** 1..12 of the month with the most listening, or null when the year has none. The earliest one wins a tie. */
    fun busiestMonth(monthMs: List<Long>): Int? {
        val best = monthMs.maxOrNull() ?: return null
        if (best <= 0L) return null
        return monthMs.indexOf(best) + 1
    }

    /** 1..31 of the day with the most listening, or null when the month has none. */
    fun busiestDay(dayMs: List<Long>): Int? = busiestMonth(dayMs)

    /** Place of [ms] among [all] by listening time: 1 = the most. */
    fun rankOf(ms: Long, all: List<Long>): Int = 1 + all.count { it > ms }

    /** "Your 2nd month with the most music" only means something when there is more than one month to compare. */
    fun rankIsMeaningful(allMonthsCount: Int): Boolean = allMonthsCount >= 2

    /** 1994 -> "90", 2003 -> "2000", 2024 -> "2020": how the decade is named in the labels. */
    fun decadeText(year: Int): String = if (year < 2000) decadeOf(year).toString() else (year / 10 * 10).toString()

    /** Whole years and the months left over: 21 -> (1, 9). */
    fun agoParts(months: Int): Pair<Int, Int> = months.coerceAtLeast(0).let { it / 12 to it % 12 }

    /** Whole hours and the minutes left over: 26 h 12 min. */
    fun hoursAndMinutes(ms: Long): Pair<Int, Int> {
        val minutes = (ms.coerceAtLeast(0L) / 60_000L).toInt()
        return minutes / 60 to minutes % 60
    }

    /** The cards of a month's story: no song card without songs and no artist card without artists, so nothing is made up. */
    enum class StoryCard { Intro, Hours, Song, Artists, Final }

    fun storyCards(songCount: Int, artistCount: Int): List<StoryCard> = buildList {
        add(StoryCard.Intro)
        add(StoryCard.Hours)
        if (songCount > 0) add(StoryCard.Song)
        if (artistCount > 0) add(StoryCard.Artists)
        add(StoryCard.Final)
    }

    /** One day with the time played on it. [epochDay] is a day of the stored wall-clock time. */
    class DayTotal(val epochDay: Long, val ms: Long)

    /** The listening of the whole history by day, grouped by month so the ruler can ask for any of them quickly. */
    class Timeline(days: List<DayTotal>) {
        private val months = HashMap<Int, LongArray>()
        val maxDayMs: Long
        val maxMonthMs: Long

        init {
            for (d in days) {
                val date = LocalDate.ofEpochDay(d.epochDay)
                val key = date.year * 12 + date.monthValue - 1
                months.getOrPut(key) { LongArray(date.lengthOfMonth()) }[date.dayOfMonth - 1] += d.ms.coerceAtLeast(0L)
            }
            maxDayMs = months.values.maxOfOrNull { it.maxOrNull() ?: 0L } ?: 0L
            maxMonthMs = months.values.maxOfOrNull { it.sum() } ?: 0L
        }

        /** Time played on each day of the month; every day is there, with 0 for the quiet ones. */
        fun dayMs(year: Int, month: Int): List<Long> = dayLists.getOrPut(year * 12 + month - 1) {
            months[year * 12 + month - 1]?.toList() ?: List(YearMonth.of(year, month).lengthOfMonth()) { 0L }
        }

        private val dayLists = HashMap<Int, List<Long>>()

        fun monthMs(year: Int, month: Int): Long = months[year * 12 + month - 1]?.sum() ?: 0L

        fun yearMonthMs(year: Int): List<Long> = (1..12).map { monthMs(year, it) }

        fun yearMs(year: Int): Long = yearMonthMs(year).sum()

        /** The listening of every month that has any, to place one among them. */
        fun allMonthTotals(): List<Long> = months.values.map { it.sum() }.filter { it > 0L }
    }
}
