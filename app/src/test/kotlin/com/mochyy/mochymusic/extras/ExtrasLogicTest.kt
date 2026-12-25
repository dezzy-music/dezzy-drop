package com.mochyy.mochymusic.extras

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset

class ExtrasLogicTest {
    /** 180 bpm-ish: a bar every 2 s, 100 bars, sections every 16 bars (32 s), quiet intro then loud parts */
    private fun grid(): SongGrid {
        val bars = LongArray(100) { it * 2_000L }
        val sections = longArrayOf(32_000, 64_000, 96_000, 128_000, 160_000)
        val energy = FloatArray(200) { s ->
            when {
                s < 32 -> 0.2f
                s < 64 -> 0.9f
                s < 96 -> 0.5f
                s < 128 -> 0.9f
                s < 160 -> 0.3f
                else -> 0.9f
            }
        }
        return SongGrid(200_000, bars, sections, energy)
    }

    @Test
    fun partsAreNamedOnlyWhenLoudnessBacksIt() {
        val kinds = SongParts.split(grid()).map { it.kind }
        assertEquals(PartKind.Intro, kinds[0])
        assertEquals(PartKind.Chorus, kinds[1])
        assertEquals(PartKind.Chorus, kinds[3])
        assertEquals(PartKind.Bridge, kinds[4])
    }

    @Test
    fun withoutSectionsPartsStayNumbered() {
        val g = SongGrid(100_000, LongArray(50) { it * 2_000L }, LongArray(0), FloatArray(100) { 0.7f })
        assertTrue(SongParts.split(g).all { it.kind == PartKind.Numbered })
    }

    @Test
    fun radioEditCutsOnBarsAndGetsShorter() {
        val g = grid()
        val pieces = RadioEdit.auto(g, targetMs = 150_000)
        assertTrue(RadioEdit.removedMs(pieces) > 0)
        assertTrue(RadioEdit.removedMs(pieces) <= g.durationMs * 0.4)
        assertTrue(pieces.all { it.startMs in g.barStartsMs || it.startMs == 0L })
        val segs = RadioEdit.keptSegments(pieces)
        assertEquals(RadioEdit.keptMs(pieces), segs.sumOf { it.lengthMs })
    }

    @Test
    fun radioEditWithoutBarsCutsNothing() {
        val g = SongGrid(300_000, LongArray(0), LongArray(0), FloatArray(300) { 0.5f })
        assertEquals(0L, RadioEdit.removedMs(RadioEdit.auto(g)))
    }

    @Test
    fun savedCutsComeBack() {
        val pieces = RadioEdit.auto(grid(), targetMs = 150_000)
        val restored = RadioEdit.withCuts(pieces.map { it.copy(removed = false) }, RadioEdit.cuts(pieces))
        assertEquals(pieces.map { it.removed }, restored.map { it.removed })
    }

    @Test
    fun pitchIsAnOctaveAtTwelveSemitones() {
        assertEquals(1f, PracticeMath.pitchFactor(0), 0.0001f)
        assertEquals(0.7071f, PracticeMath.pitchFactor(-6), 0.001f)
        assertEquals(75, PracticeMath.percent(0.75f))
    }

    @Test
    fun blindResultFindsTheSurprise() {
        val ratings = listOf(
            Rating("a", 1_000, 3, false), Rating("b", 900, 3, false), Rating("c", 800, 2, false),
            Rating("d", 100, 5, false), Rating("e", 50, 4, true),
        )
        val r = BlindTasting.result(ratings)
        assertEquals("d", r.favoriteId)
        assertTrue(r.surprise)
        assertFalse(r.byBlind.contains("e"))
        assertFalse(BlindTasting.result(ratings.take(2)).enough)
    }

    @Test
    fun blindPickMixesTopAndBottom() {
        val all = (1..20).map { Candidate("s$it", it * 100L) }
        val picked = BlindTasting.pick(all, 8)
        assertEquals(8, picked.size)
        assertTrue(picked.count { it.plays > 1_000 } == 4)
    }

    private fun ms(y: Int, m: Int, d: Int, h: Int) = LocalDateTime.of(y, m, d, h, 0).toInstant(ZoneOffset.UTC).toEpochMilli()

    @Test
    fun diaryIgnoresSkipsAndOrdersByTime() {
        val day = listOf(
            PlayRecord("late", ms(2026, 12, 21, 23), 200_000),
            PlayRecord("skip", ms(2026, 12, 21, 9), 5_000),
            PlayRecord("early", ms(2026, 12, 21, 8), 100_000),
            PlayRecord("early", ms(2026, 12, 21, 10), 100_000),
        )
        val d = ListeningDays.diary(day)
        assertEquals(listOf("early", "late"), d.moments.map { it.songId })
        assertEquals(2, d.moments[0].plays)
        assertEquals(400_000, d.totalMs)
    }

    @Test
    fun capsuleCountsNewSongs() {
        val day = listOf(PlayRecord("a", ms(2026, 12, 21, 8), 600_000), PlayRecord("b", ms(2026, 12, 21, 9), 60_000))
        val c = Capsules.build(day, playedBefore = setOf("a"))
        assertEquals("a", c.topSongId)
        assertEquals(1, c.newSongs)
        assertEquals(2, c.songCount)
    }

    @Test
    fun archaeologyTakesTheMostPlayedPerYear() {
        val now = LocalDateTime.of(2026, 12, 22, 21, 41)
        val records = listOf(
            PlayRecord("x", ms(2025, 12, 21, 21), 100_000), PlayRecord("x", ms(2025, 12, 22, 22), 100_000),
            PlayRecord("y", ms(2025, 12, 22, 9), 300_000),
            PlayRecord("z", ms(2024, 12, 23, 20), 100_000),
            PlayRecord("far", ms(2023, 6, 1, 21), 100_000),
        )
        val first = mapOf("z" to ms(2024, 12, 23, 20))
        val layers = Archaeology.layers(records, now, first)
        assertEquals(listOf(2025, 2024), layers.map { it.year })
        assertEquals("x", layers[0].songId)
        assertEquals(2, layers[0].plays)
        assertTrue(layers[1].discovered)
        assertEquals(LocalDate.of(2026, 12, 22), now.toLocalDate())
    }
}
