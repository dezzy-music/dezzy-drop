// TimeMachineTest.kt: month and year ranges, months with no history, the device of each decade, the "A year ago" pick and the hits search.

package com.mochyy.mochymusic.timemachine

import com.mochyy.mochymusic.timemachine.TimeMachineRules.Era
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneOffset
import java.util.TimeZone

class TimeMachineTest {
    private fun millis(y: Int, m: Int, d: Int) = LocalDate.of(y, m, d).atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli()
    private val today = LocalDate.of(2026, 12, 4)

    @Test
    fun a_month_starts_on_the_first_and_ends_where_the_next_begins() {
        val span = TimeMachineRules.span(2025, 3)
        assertEquals(millis(2025, 3, 1), span.startMillis)
        assertEquals(millis(2025, 4, 1), span.endMillis)
    }

    @Test
    fun december_ends_in_january_of_the_next_year() {
        val span = TimeMachineRules.span(2025, 12)
        assertEquals(millis(2025, 12, 1), span.startMillis)
        assertEquals(millis(2026, 1, 1), span.endMillis)
    }

    @Test
    fun a_year_runs_from_january_to_january() {
        val span = TimeMachineRules.span(2024, null)
        assertEquals(millis(2024, 1, 1), span.startMillis)
        assertEquals(millis(2025, 1, 1), span.endMillis)
        assertEquals(366L * 86_400_000L, span.endMillis - span.startMillis)
    }

    @Test
    fun ranges_do_not_move_with_the_time_zone() {
        val saved = TimeZone.getDefault()
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("Pacific/Kiritimati"))
            val far = TimeMachineRules.span(2025, 3)
            TimeZone.setDefault(TimeZone.getTimeZone("Pacific/Pago_Pago"))
            val other = TimeMachineRules.span(2025, 3)
            assertEquals(far, other)
            assertEquals(millis(2025, 3, 1), other.startMillis)
        } finally {
            TimeZone.setDefault(saved)
        }
    }

    @Test
    fun months_before_the_first_play_are_off_and_the_first_month_is_on() {
        val first = millis(2025, 6, 14)
        assertFalse(TimeMachineRules.monthHasHistory(2025, 5, first, today))
        assertTrue(TimeMachineRules.monthHasHistory(2025, 6, first, today))
        assertTrue(TimeMachineRules.monthHasHistory(2026, 12, first, today))
    }

    @Test
    fun future_months_and_an_empty_history_are_off() {
        val first = millis(2025, 6, 14)
        assertFalse(TimeMachineRules.monthHasHistory(2027, 1, first, today))
        assertFalse(TimeMachineRules.monthHasHistory(2025, 6, null, today))
        assertFalse(TimeMachineRules.yearHasHistory(2025, null, today))
    }

    @Test
    fun a_year_has_history_from_the_year_of_the_first_play() {
        val first = millis(2025, 6, 14)
        assertFalse(TimeMachineRules.yearHasHistory(2024, first, today))
        assertTrue(TimeMachineRules.yearHasHistory(2025, first, today))
        assertFalse(TimeMachineRules.yearHasHistory(2027, first, today))
    }

    @Test
    fun the_first_month_is_the_one_to_go_to() {
        assertEquals(YearMonth.of(2025, 6), TimeMachineRules.firstMonth(millis(2025, 6, 14)))
        assertNull(TimeMachineRules.firstMonth(null))
    }

    @Test
    fun each_decade_has_its_device() {
        assertEquals(Era.VINYL, TimeMachineRules.eraFor(1975))
        assertEquals(Era.CASSETTE, TimeMachineRules.eraFor(1985))
        assertEquals(Era.CD, TimeMachineRules.eraFor(1999))
        assertEquals(Era.MP3, TimeMachineRules.eraFor(2000))
        assertEquals(Era.PHONE, TimeMachineRules.eraFor(2019))
        assertEquals(Era.SPEAKER, TimeMachineRules.eraFor(2020))
        assertEquals(Era.SPEAKER, TimeMachineRules.eraFor(2026))
        assertEquals(90, TimeMachineRules.decadeOf(1994))
        assertEquals(0, TimeMachineRules.decadeOf(2003))
    }

    @Test
    fun months_ago_counts_whole_months() {
        assertEquals(21, TimeMachineRules.monthsAgo(2025, 3, LocalDate.of(2026, 12, 4)))
        assertEquals(0, TimeMachineRules.monthsAgo(2026, 12, today))
    }

    @Test
    fun a_year_ago_card_shows_only_when_the_history_reaches_back() {
        assertEquals(YearMonth.of(2025, 12), TimeMachineRules.yearAgoMonth(today, millis(2025, 3, 1)))
        assertEquals(YearMonth.of(2025, 12), TimeMachineRules.yearAgoMonth(today, millis(2025, 12, 20)))
        assertNull(TimeMachineRules.yearAgoMonth(today, millis(2026, 1, 5)))
        assertNull(TimeMachineRules.yearAgoMonth(today, null))
    }

    @Test
    fun a_year_ago_in_january_is_last_januarys_december() {
        assertEquals(YearMonth.of(2025, 1), TimeMachineRules.yearAgoMonth(LocalDate.of(2026, 1, 10), millis(2024, 1, 1)))
    }

    @Test
    fun the_hits_search_names_the_year() {
        assertEquals("hits 1999", TimeMachineRules.hitsQuery(1999))
    }

    private fun day(y: Int, m: Int, d: Int, minutes: Long) = TimeMachineRules.DayTotal(LocalDate.of(y, m, d).toEpochDay(), minutes * 60_000L)

    @Test
    fun the_ruler_reaches_back_before_the_first_play_but_never_before_1970() {
        assertEquals(2010, TimeMachineRules.rulerStartYear(millis(2025, 6, 14), today))
        assertEquals(2011, TimeMachineRules.rulerStartYear(null, today))
        assertEquals(1970, TimeMachineRules.rulerStartYear(millis(1975, 1, 1), LocalDate.of(1976, 1, 1)))
    }

    @Test
    fun the_ruler_positions_go_both_ways() {
        assertEquals(0, TimeMachineRules.monthIndex(2010, 2010, 1))
        assertEquals(14 * 12 + 2, TimeMachineRules.monthIndex(2010, 2024, 3))
        assertEquals(YearMonth.of(2024, 3), TimeMachineRules.monthAt(2010, 14 * 12 + 2))
        assertEquals(YearMonth.of(2010, 12), TimeMachineRules.monthAt(2010, 11))
    }

    @Test
    fun a_tick_is_a_stub_when_nothing_was_played_and_grows_with_the_listening() {
        assertEquals(0.06f, TimeMachineRules.rulerHeight(0L, 1000L), 0.0001f)
        assertEquals(0.06f, TimeMachineRules.rulerHeight(500L, 0L), 0.0001f)
        assertEquals(1f, TimeMachineRules.rulerHeight(1000L, 1000L), 0.0001f)
        val small = TimeMachineRules.rulerHeight(100L, 1000L)
        val big = TimeMachineRules.rulerHeight(800L, 1000L)
        assertTrue(small > 0.06f && small < big && big < 1f)
    }

    @Test
    fun the_timeline_gives_every_day_of_a_month_and_adds_up_the_plays_of_a_day() {
        val timeline = TimeMachineRules.Timeline(
            listOf(day(2025, 3, 1, 30), day(2025, 3, 15, 60), day(2025, 3, 31, 5), day(2025, 10, 2, 600)),
        )
        val march = timeline.dayMs(2025, 3)
        assertEquals(31, march.size)
        assertEquals(60 * 60_000L, march[14])
        assertEquals(0L, march[1])
        assertEquals(95 * 60_000L, timeline.monthMs(2025, 3))
        assertEquals(28, timeline.dayMs(2025, 2).size)
        assertEquals(0L, timeline.monthMs(2024, 3))
        assertEquals(600 * 60_000L, timeline.maxDayMs)
        assertEquals(600 * 60_000L, timeline.maxMonthMs)
    }

    @Test
    fun the_year_ruler_has_twelve_marks_and_the_busiest_month_is_found() {
        val timeline = TimeMachineRules.Timeline(listOf(day(2025, 3, 1, 60), day(2025, 10, 5, 100), day(2025, 10, 6, 61), day(2025, 12, 24, 120)))
        val months = timeline.yearMonthMs(2025)
        assertEquals(12, months.size)
        assertEquals(10, TimeMachineRules.busiestMonth(months))
        assertEquals(341 * 60_000L, timeline.yearMs(2025))
        assertNull(TimeMachineRules.busiestMonth(timeline.yearMonthMs(2024)))
    }

    @Test
    fun a_tie_for_the_busiest_month_goes_to_the_earlier_one() {
        assertEquals(2, TimeMachineRules.busiestMonth(listOf(0, 5, 0, 5, 0, 0, 0, 0, 0, 0, 0, 0)))
        assertEquals(15, TimeMachineRules.busiestDay(List(31) { if (it == 14) 9L else 1L }))
    }

    @Test
    fun a_month_is_placed_among_the_months_that_have_music() {
        val timeline = TimeMachineRules.Timeline(listOf(day(2025, 3, 1, 10), day(2025, 4, 1, 30), day(2025, 5, 1, 20)))
        val all = timeline.allMonthTotals()
        assertEquals(3, all.size)
        assertEquals(2, TimeMachineRules.rankOf(timeline.monthMs(2025, 5), all))
        assertEquals(1, TimeMachineRules.rankOf(timeline.monthMs(2025, 4), all))
        assertTrue(TimeMachineRules.rankIsMeaningful(all.size))
        assertFalse(TimeMachineRules.rankIsMeaningful(1))
    }

    @Test
    fun the_story_only_has_cards_for_data_that_exists() {
        val full = TimeMachineRules.storyCards(songCount = 5, artistCount = 3)
        assertEquals(5, full.size)
        assertEquals(TimeMachineRules.StoryCard.Intro, full.first())
        assertEquals(TimeMachineRules.StoryCard.Final, full.last())
        val noSongs = TimeMachineRules.storyCards(songCount = 0, artistCount = 3)
        assertFalse(TimeMachineRules.StoryCard.Song in noSongs)
        assertTrue(TimeMachineRules.StoryCard.Artists in noSongs)
        val bare = TimeMachineRules.storyCards(songCount = 0, artistCount = 0)
        assertEquals(listOf(TimeMachineRules.StoryCard.Intro, TimeMachineRules.StoryCard.Hours, TimeMachineRules.StoryCard.Final), bare)
    }

    @Test
    fun labels_split_decades_and_times() {
        assertEquals("90", TimeMachineRules.decadeText(1994))
        assertEquals("2000", TimeMachineRules.decadeText(2003))
        assertEquals("2020", TimeMachineRules.decadeText(2026))
        assertEquals(1 to 9, TimeMachineRules.agoParts(21))
        assertEquals(0 to 5, TimeMachineRules.agoParts(5))
        assertEquals(26 to 12, TimeMachineRules.hoursAndMinutes(26 * 3_600_000L + 12 * 60_000L + 59_000L))
        assertEquals(0 to 0, TimeMachineRules.hoursAndMinutes(-5L))
    }
}
