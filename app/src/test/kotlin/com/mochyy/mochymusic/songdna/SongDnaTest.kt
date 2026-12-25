// SongDnaTest.kt: the story of a song from its plays (times, minutes, strong month, first and last, place among the artist's songs,
// the last 12 months), why each song is in the mix (priority, nothing invented), the related artist that "Cambiar" picks, the helix
// geometry (depth to thickness and brightness) and the colour contrast of the story cards.

package com.mochyy.mochymusic.songdna

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.YearMonth

class SongDnaTest {
    private fun play(y: Int, m: Int, d: Int, ms: Long = 60_000L) = DnaPlay(LocalDateTime.of(y, m, d, 21, 0), ms)

    @Test
    fun a_song_never_played_says_nothing() {
        val h = songHistory(emptyList())
        assertEquals(0, h.plays)
        assertEquals(0L, h.totalMs)
        assertNull(h.strongMonth)
        assertNull(h.first)
        assertNull(h.last)
    }

    @Test
    fun history_counts_times_minutes_and_first_and_last() {
        val plays = listOf(play(2025, 3, 3, 180_000), play(2026, 7, 1, 200_000), play(2026, 7, 20, 100_000), play(2024, 1, 5, 0))
        val h = songHistory(plays)
        assertEquals(4, h.plays)
        assertEquals(480_000L, h.totalMs)
        assertEquals(LocalDateTime.of(2024, 1, 5, 21, 0), h.first)
        assertEquals(LocalDateTime.of(2026, 7, 20, 21, 0), h.last)
    }

    @Test
    fun strong_month_is_the_one_with_most_plays_and_the_earliest_on_a_tie() {
        assertEquals(7, songHistory(listOf(play(2025, 7, 1), play(2026, 7, 2), play(2026, 3, 2))).strongMonth)
        assertEquals(3, songHistory(listOf(play(2025, 7, 1), play(2026, 3, 2))).strongMonth)
    }

    @Test
    fun a_year_with_no_plays_has_empty_bars_and_no_best_month() {
        val plays = listOf(play(2026, 7, 1), play(2026, 7, 9), play(2026, 2, 1))
        val counts = monthlyCounts(plays, 2025)
        assertEquals(12, counts.size)
        assertTrue(counts.all { it == 0 })
        assertNull(bestMonth(counts))
        val c26 = monthlyCounts(plays, 2026)
        assertEquals(2, c26[6])
        assertEquals(1, c26[1])
        assertEquals(7, bestMonth(c26))
    }

    @Test
    fun years_come_newest_first_and_only_with_plays() {
        assertEquals(listOf(2026, 2024), yearsWithPlays(listOf(play(2024, 1, 1), play(2026, 1, 1), play(2026, 5, 1))))
        assertTrue(yearsWithPlays(emptyList()).isEmpty())
    }

    private fun cand(id: String, artist: String, genre: String? = null) = MixCandidate(id, setOf(artist), genre)

    @Test
    fun the_reason_follows_the_priority_and_is_never_invented() {
        // same artist beats related artist and genre
        assertEquals(MixReason.SameArtist, mixReason(cand("a", "S", "pop"), "S", "P", "pop"))
        assertEquals(MixReason.RelatedArtist, mixReason(cand("a", "P", "pop"), "S", "P", "pop"))
        assertEquals(MixReason.SameGenre, mixReason(cand("a", "X", "Pop "), "S", "P", "pop"))
        // nothing matches: no tag at all
        assertNull(mixReason(cand("a", "X", "rock"), "S", "P", "pop"))
        assertNull(mixReason(cand("a", "X", null), "S", "P", null))
        // a song with no genre never says "same genre", even when the seed has none either
        assertNull(mixReason(cand("a", "X", ""), "S", "P", ""))
    }

    @Test
    fun the_mix_alternates_the_two_artists_skips_the_song_and_repeats() {
        val mix = buildMix(
            seedSongId = "me",
            seedArtistId = "S",
            partnerArtistId = "P",
            seedGenre = "pop",
            seedSongs = listOf(cand("s1", "S"), cand("me", "S"), cand("s2", "S")),
            partnerSongs = listOf(cand("p1", "P"), cand("s1", "P")),
            genreSongs = listOf(cand("g1", "X", "pop"), cand("p1", "X", "pop")),
        )
        assertEquals(listOf("s1", "p1", "s2", "g1"), mix.map { it.id })
        assertEquals(listOf(MixReason.SameArtist, MixReason.RelatedArtist, MixReason.SameArtist, MixReason.SameGenre), mix.map { it.reason })
    }

    @Test
    fun the_mix_is_cut_at_the_limit() {
        val many = (1..30).map { cand("s$it", "S") }
        assertEquals(15, buildMix("me", "S", null, null, many, emptyList(), emptyList()).size)
    }

    @Test
    fun the_related_artist_picked_goes_round() {
        val list = listOf("a", "b", "c")
        assertEquals("b", pickPartner(list, 1))
        assertEquals("b", pickPartner(list, 4))
        assertNull(pickPartner(emptyList<String>(), 0))
    }

    @Test
    fun a_song_from_the_phone_gets_no_mix() {
        assertFalse(canMix("LOCAL_123", false, "UC1"))
        assertFalse(canMix("abc", true, "UC1"))
        assertFalse(canMix("abc", false, null))
        assertFalse(canMix("abc", false, " "))
        assertTrue(canMix("abc", false, "UC1"))
    }

    @Test
    fun the_place_among_the_artists_songs_shares_ties_and_needs_company() {
        val counts = listOf(SongPlayCount("a", 50), SongPlayCount("b", 148), SongPlayCount("c", 148), SongPlayCount("d", 7))
        assertEquals(1, rankAmongArtist("b", counts))
        assertEquals(1, rankAmongArtist("c", counts))
        assertEquals(3, rankAmongArtist("a", counts))
        assertEquals(4, rankAmongArtist("d", counts))
        assertNull(rankAmongArtist("zzz", counts))
        assertNull(rankAmongArtist("a", listOf(SongPlayCount("a", 3))))
    }

    @Test
    fun the_month_window_counts_twelve_months_and_finds_the_strong_one() {
        val plays = listOf(play(2026, 10, 1), play(2026, 10, 9), play(2026, 10, 20), play(2026, 3, 2), play(2025, 11, 5), play(2025, 10, 5))
        val w = monthWindow(plays, YearMonth.of(2026, 12))
        assertEquals(12, w.counts.size)
        // the window is Jan 2026 (index 0) to Dec 2026 (index 11)
        assertEquals(1, w.counts[2])
        assertEquals(3, w.counts[9])
        assertEquals(9, w.bestIndex)
        assertEquals(YearMonth.of(2026, 10), w.best)
        // Nov 2025 is inside the window ending in Oct 2026 and Oct 2025 is not
        val w2 = monthWindow(plays, YearMonth.of(2026, 10))
        assertEquals(1, w2.counts[0])
        assertEquals(YearMonth.of(2026, 10), w2.best)
    }

    @Test
    fun an_old_song_gets_a_window_that_ends_at_its_last_play() {
        val w = monthWindow(listOf(play(2022, 5, 1), play(2022, 5, 2)), YearMonth.of(2026, 12))
        assertEquals(YearMonth.of(2022, 5), w.end)
        assertEquals(YearMonth.of(2022, 5), w.best)
        assertNull(monthWindow(emptyList(), YearMonth.of(2026, 12)).best)
    }

    @Test
    fun the_strand_in_front_is_thicker_and_brighter_than_the_one_behind() {
        assertTrue(strandWidthDp(1f) > strandWidthDp(0f))
        assertTrue(strandWidthDp(0f) > strandWidthDp(-1f))
        assertTrue(strandAlpha(1f) > strandAlpha(-1f))
        assertEquals(1f, strandAlpha(1f), 0.001f)
        assertEquals(3.2f, strandWidthDp(-1f), 0.001f)
        // out of range depths are clamped
        assertEquals(strandWidthDp(1f), strandWidthDp(5f), 0.001f)
    }

    @Test
    fun the_two_strands_are_always_opposite_in_depth_so_they_really_cross() {
        for (i in 0..20) {
            val t = i / 20f
            val a = helixDepth(t, 2.4f, 0.7f, 0f)
            val b = helixDepth(t, 2.4f, 0.7f, Math.PI.toFloat())
            assertEquals(0f, a + b, 0.001f)
        }
        // somewhere along the helix each one is in front
        assertTrue((0..40).any { helixDepth(it / 40f, 2.4f, 0f, 0f) > 0.9f })
        assertTrue((0..40).any { helixDepth(it / 40f, 2.4f, 0f, 0f) < -0.9f })
    }

    @Test
    fun the_rungs_close_while_the_helix_draws_in() {
        assertEquals(0f, rungClose(0.2f, 0.5f), 0.001f)
        assertEquals(0.5f, rungClose(0.55f, 0.5f), 0.001f)
        assertEquals(1f, rungClose(0.7f, 0.5f), 0.001f)
        assertEquals(1f, rungClose(1f, 0.99f), 0.001f)
    }

    @Test
    fun a_cover_colour_is_made_readable_at_4_5_to_1() {
        // a bright tone: white text on it is not enough, so it is darkened until it is
        val bright = 0x7FD0FF
        assertTrue(contrastRatio(bright, 0xFFFFFF) < 4.5)
        val dark = darkenForWhiteText(bright)
        assertTrue(contrastRatio(dark, 0xFFFFFF) >= 4.5)
        // an already dark tone is left alone
        assertEquals(0x1A2B55, darkenForWhiteText(0x1A2B55))
        // black on white is the maximum
        assertEquals(21.0, contrastRatio(0x000000, 0xFFFFFF), 0.01)
    }

    @Test
    fun the_story_card_always_has_text_that_reads() {
        listOf(0x7FD0FF, 0xFF9A7A, 0x88FF76, 0x6A4CE0, 0xA0A0A8, 0x2B3A8C, 0xD9406B).forEach { tone ->
            val p = storyPalette(tone)
            assertTrue("top $tone", contrastRatio(p.ink, p.top) >= 4.5)
            assertTrue("bottom $tone", contrastRatio(p.ink, p.bottom) >= 4.5)
        }
        // a bright tone gets black ink on the tone itself
        assertEquals(0x000000, storyPalette(0x7FD0FF).ink)
        // a dark one gets white ink
        assertEquals(0xFFFFFF, storyPalette(0x2B3A8C).ink)
    }

    @Test
    fun the_helix_has_52_weeks_and_the_busiest_one_shines() {
        val now = YearMonth.of(2026, 12)
        val plays = List(6) { play(2026, 12, 10) } + play(2026, 6, 3)
        val w = weeklyWeights(plays, monthWindow(plays, now))
        assertEquals(52, w.size)
        assertEquals(1f, w.max(), 0.001f)
        assertTrue(w.all { it >= 0.119f })
        assertEquals(2, w.count { it > 0.121f })
        assertTrue(weeklyWeights(emptyList(), monthWindow(emptyList(), now)).all { it < 0.121f })
    }

    @Test
    fun the_best_week_starts_on_monday() {
        // 2026-12-07 is a Monday
        val week = bestWeek(listOf(play(2026, 12, 8), play(2026, 12, 8), play(2026, 12, 13), play(2026, 11, 3)))!!
        assertEquals(java.time.LocalDate.of(2026, 12, 7), week.monday)
        assertEquals(3, week.total)
        assertEquals(2, week.days[1])
        assertEquals(1, week.days[6])
        assertNull(bestWeek(emptyList()))
    }

    @Test
    fun the_favourite_moment_comes_from_day_and_hour() {
        val grid = dayHourGrid(listOf(play(2026, 12, 8), play(2026, 12, 15), play(2026, 12, 9)))
        assertEquals(1 to 21, bestDayHour(grid))
        assertNull(bestDayHour(dayHourGrid(emptyList())))
        assertEquals(DnaMoment.Dawn, dnaMoment(5))
        assertEquals(DnaMoment.Morning, dnaMoment(6))
        assertEquals(DnaMoment.Afternoon, dnaMoment(12))
        assertEquals(DnaMoment.Night, dnaMoment(19))
    }

    @Test
    fun daily_counts_end_today() {
        val c = dailyCounts(listOf(play(2026, 12, 23), play(2026, 12, 22), play(2026, 10, 1)), java.time.LocalDate.of(2026, 12, 23))
        assertEquals(30, c.size)
        assertEquals(1, c.last())
        assertEquals(1, c[28])
        assertEquals(2, c.sum())
    }

    @Test
    fun the_artist_top_always_shows_this_song() {
        val counts = (1..8).map { SongPlayCount("s$it", 100 - it) }
        val top = topOfArtist("s8", counts)
        assertEquals(5, top.size)
        assertTrue(top.any { it.songId == "s8" })
        assertEquals("s1", top.first().songId)
        assertTrue(topOfArtist("otra", counts).isEmpty())
    }
}
