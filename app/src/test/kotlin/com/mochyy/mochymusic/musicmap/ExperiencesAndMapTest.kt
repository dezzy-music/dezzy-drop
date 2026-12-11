package com.mochyy.mochymusic.musicmap

import com.mochyy.mochymusic.db.entities.Song
import com.mochyy.mochymusic.db.entities.SongEntity
import com.mochyy.mochymusic.ui.screens.experiences.buildRouletteSongPool
import com.mochyy.mochymusic.ui.screens.experiences.buildRouletteStrip
import com.mochyy.mochymusic.ui.screens.experiences.pickDailyFeaturedIndex
import com.mochyy.mochymusic.ui.screens.experiences.pickNextRouletteTargetIndex
import com.music.innertube.models.Artist
import com.music.innertube.models.SongItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import kotlin.math.abs
import kotlin.random.Random

class ExperiencesAndMapTest {

    @Test
    fun projections_globeToFlatAndBack_roundTrips() {
        val lon = -99.13f
        val lat = 19.43f
        val ortho = MusicMapProjection.orthographic(lon, lat, centerLonDeg = -90f, centerLatDeg = 20f)
        assertTrue(ortho.cosC > 0f)
        val backFromGlobe = MusicMapProjection.inverseOrthographic(ortho.x, ortho.y, centerLonDeg = -90f, centerLatDeg = 20f)
        assertNotNull(backFromGlobe)
        assertTrue(abs(backFromGlobe!!.first - lon) < 0.05f)
        assertTrue(abs(backFromGlobe.second - lat) < 0.05f)

        val bounds = FlatBounds()
        val (fx, fy) = MusicMapProjection.equirectangular(lon, lat, width = 1000f, height = 500f, bounds = bounds)
        val backFromFlat = MusicMapProjection.inverseEquirectangular(fx, fy, width = 1000f, height = 500f, bounds = bounds)
        assertTrue(abs(backFromFlat.first - lon) < 0.05f)
        assertTrue(abs(backFromFlat.second - lat) < 0.05f)

        val (mx0, my0, _) = MusicMapProjection.morphGlobeToFlat(
            lon, lat, 500f, 400f, 200f, -90f, 20f, 0f, 100f, 1000f, 500f, bounds, morph = 0f,
        )
        val (mx1, my1, _) = MusicMapProjection.morphGlobeToFlat(
            lon, lat, 500f, 400f, 200f, -90f, 20f, 0f, 100f, 1000f, 500f, bounds, morph = 1f,
        )
        assertTrue(abs(mx0 - (500f + ortho.x * 200f)) < 0.1f)
        assertTrue(abs(my0 - (400f - ortho.y * 200f)) < 0.1f)
        assertTrue(abs(mx1 - fx) < 0.1f)
        assertTrue(abs(my1 - (100f + fy)) < 0.1f)
    }

    @Test
    fun crossUserSongsWithCharts_matchesOnlyCountriesWithUserSongs() {
        fun item(id: String) = SongItem(
            id = id,
            title = "Song $id",
            artists = listOf(Artist("Artist", null)),
            thumbnail = "",
        )
        val charts = mapOf(
            "MX" to listOf(item("a"), item("b"), item("c")),
            "ES" to listOf(item("d"), item("b")),
            "JP" to listOf(item("x"), item("y")),
        )
        val crossed = MusicMapAnalytics.crossUserSongsWithCharts(listOf("b", "z"), charts)
        assertEquals(setOf("MX", "ES"), crossed.keys)
        assertEquals(2, crossed["MX"]!!.single().rank)
        assertEquals(2, crossed["ES"]!!.single().rank)
        assertNull(crossed["JP"])
    }

    @Test
    fun movementAndConsecutiveDays_computedFromSavedHistory() {
        val today = LocalDate.of(2026, 12, 9)
        val history = mapOf(
            "2026-12-09" to listOf("s1", "s2", "s3"),
            "2026-12-08" to listOf("s3", "s2", "s1"),
            "2026-12-07" to listOf("s2", "s1", "s4"),
            "2026-12-05" to listOf("s1", "s2", "s3"),
        )
        assertEquals(2, MusicMapAnalytics.computeMovement("s1", todayRank = 1, previousKeys = history["2026-12-08"]))
        assertEquals(0, MusicMapAnalytics.computeMovement("s2", todayRank = 2, previousKeys = history["2026-12-08"]))
        assertEquals(-2, MusicMapAnalytics.computeMovement("s3", todayRank = 3, previousKeys = history["2026-12-08"]))
        assertNull(MusicMapAnalytics.computeMovement("s1", todayRank = 1, previousKeys = null))

        assertEquals(3, MusicMapAnalytics.computeConsecutiveDays("s1", history, today))
        assertEquals(2, MusicMapAnalytics.computeConsecutiveDays("s3", history, today))

        val series = MusicMapAnalytics.computeSevenDaySeries("s1", history, today)
        assertEquals(7, series.size)
        assertEquals(1, series.last())
    }

    @Test
    fun dailyFeaturedIndex_sameForSameDayAndDeterministic() {
        val d1 = LocalDate.of(2026, 12, 9)
        val d2 = LocalDate.of(2026, 12, 10)
        val first = pickDailyFeaturedIndex(d1, 8)
        val again = pickDailyFeaturedIndex(d1, 8)
        val nextDay = pickDailyFeaturedIndex(d2, 8)
        assertEquals(first, again)
        assertNotEquals(first, nextDay)
        assertTrue(first in 0 until 8)
    }

    @Test
    fun roulette_avoidsImmediateRepeats() {
        fun song(id: String) = Song(
            song = SongEntity(id = id, title = "Title $id"),
            artists = emptyList(),
        )
        val pool = buildRouletteSongPool(listOf(song("a"), song("b")), listOf(song("b"), song("c")))
        assertEquals(listOf("a", "b", "c"), pool.map { it.id })

        val rng = Random(123)
        repeat(20) {
            val idx = pickNextRouletteTargetIndex(pool, currentPlayingId = "a", lastPickedId = "b", random = rng)
            assertEquals("c", pool[idx].id)
        }

        val strip = buildRouletteStrip(pool, targetIndex = 2, stripSlots = 28, landingSlot = 22, random = rng)
        assertEquals(28, strip.size)
        assertEquals("c", strip[22].id)
        for (i in 1 until strip.size) {
            assertNotEquals(strip[i - 1].id, strip[i].id)
        }
    }
}
