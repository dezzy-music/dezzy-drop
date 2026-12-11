package com.mochyy.mochymusic.musicmap

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RealMapDataTest {

    private fun readResource(name: String): String =
        javaClass.classLoader!!.getResourceAsStream(name)!!.bufferedReader().readText()

    @Test
    fun appleMusicParser_readsRealSampleAndFiltersGenericGenre() {
        val json = readResource("apple_mx_sample.json")
        val entries = AppleMusicCharts.parseFeed(json)
        assertEquals(10, entries.size)

        val first = entries.first()
        assertEquals(1, first.rank)
        assertEquals("ATRAVESAO", first.title)
        assertTrue(first.artworkUrl.contains("600x600bb"))
        assertFalse(first.artworkUrl.contains("100x100bb"))
        assertFalse(first.genres.any { AppleMusicCharts.isGenericMusicGenre(it) })
        assertTrue(first.genres.any { it.contains("latina", ignoreCase = true) })
    }

    @Test
    fun kworbParsers_readRealCountryDailyAndTrackHistoryHtml() {
        val dailyHtml = readResource("kworb_mx_daily_sample.html")
        val daily = KworbCharts.parseCountryDailyHtml(dailyHtml)
        assertTrue(daily.isNotEmpty())
        val first = daily.first()
        assertEquals(1, first.rank)
        assertEquals("Neton Vega", first.artist)
        assertEquals("Olimpo", first.title)
        assertEquals("0vGKL7wzfkhzGEJScbYt7N", first.trackId)
        assertTrue(first.days >= 1)
        assertTrue(first.streams > 0L)

        val trackHtml = readResource("kworb_track_sample.html")
        val history = KworbCharts.parseTrackHistoryHtml(trackHtml, "0vGKL7wzfkhzGEJScbYt7N")
        assertTrue(history.byCountry.isNotEmpty())
        val mxDays = history.byCountry["MX"]
        assertNotNull(mxDays)
        assertTrue(mxDays!!.isNotEmpty())
        assertTrue(mxDays.last().rank > 0)
        assertTrue(mxDays.last().streams > 0L)
    }

    @Test
    fun chartSongMatcher_normalizesAndMatchesFeaturingVariants() {
        assertTrue(
            ChartSongMatcher.songsMatch(
                artistA = "Neton Vega & Fuerza Regida",
                titleA = "Olimpo",
                artistB = "Neton Vega",
                titleB = "Olimpo (w/ Fuerza Regida)",
            ),
        )
        assertTrue(
            ChartSongMatcher.songsMatch(
                artistA = "KAROL G",
                titleA = "Si Antes Te Hubiera Conocido - Remix",
                artistB = "Karol G",
                titleB = "Sí Antes Te Hubiera Conocido (feat. Someone)",
            ),
        )
    }

    @Test
    fun youtubeBackup_neverPicksTrendingOrMusicVideos() {
        val onlyTrending = listOf(
            "trending" to "PL_TREND",
            "daily top music videos - mexico" to "PL_VID",
        )
        assertNull(MusicMapCharts.chooseYouTubeTopSongsPlaylist(onlyTrending))

        val withTopSongs = onlyTrending + ("top songs - mexico" to "PL_SONGS")
        assertEquals("PL_SONGS", MusicMapCharts.chooseYouTubeTopSongsPlaylist(withTopSongs))
    }

    @Test
    fun mergeAppleWithKworb_survivesWhenKworbFails() {
        val apple = AppleMusicCharts.parseFeed(readResource("apple_mx_sample.json"))
        val mergedWithoutKworb = MusicMapCharts.mergeAppleWithKworb(apple, emptyList())
        assertEquals(apple.size, mergedWithoutKworb.size)
        assertTrue(mergedWithoutKworb.all { it.source == ChartSource.APPLE && it.streams == null })

        val kworb = KworbCharts.parseCountryDailyHtml(readResource("kworb_mx_daily_sample.html"))
        val mergedWithKworb = MusicMapCharts.mergeAppleWithKworb(apple, kworb)
        val olimpo = mergedWithKworb.firstOrNull { it.title == "Olimpo" }
        assertNotNull(olimpo)
        assertNotNull(olimpo!!.streams)
        assertEquals("0vGKL7wzfkhzGEJScbYt7N", olimpo.kworbTrackId)
    }
}
