package com.mochyy.mochymusic.musicmap

import com.mochyy.mochymusic.db.entities.Song
import com.mochyy.mochymusic.module.catalog.SongItem
import java.time.LocalDate

internal data class ChartMatch(
    val song: SongItem,
    val rank: Int,
)

internal data class UnifiedChartMatch(
    val entry: MapChartEntry,
    val rank: Int,
)

internal object MusicMapAnalytics {

    fun computeMovement(
        songKey: String,
        todayRank: Int,
        previousKeys: List<String>?,
    ): Int? {
        if (previousKeys.isNullOrEmpty()) return null
        val prevIndex = previousKeys.indexOf(songKey)
        if (prevIndex < 0) return null
        val prevRank = prevIndex + 1
        return prevRank - todayRank
    }

    fun computeSevenDaySeries(
        songKey: String,
        historyByDate: Map<String, List<String>>,
        todayDate: LocalDate,
    ): List<Int?> {
        if (historyByDate.size < 2) return emptyList()
        val series = (6 downTo 0).map { offset ->
            val dateKey = todayDate.minusDays(offset.toLong()).toString()
            val ids = historyByDate[dateKey] ?: return@map null
            val idx = ids.indexOf(songKey)
            if (idx >= 0) idx + 1 else null
        }
        return if (series.count { it != null } >= 2) series else emptyList()
    }

    fun computeConsecutiveDays(
        songKey: String,
        historyByDate: Map<String, List<String>>,
        todayDate: LocalDate,
    ): Int {
        var streak = 0
        var cursor = todayDate
        while (true) {
            val ids = historyByDate[cursor.toString()] ?: break
            if (songKey !in ids) break
            streak++
            cursor = cursor.minusDays(1)
        }
        return streak
    }

    fun crossUserSongsWithCharts(
        userSongIds: List<String>,
        charts: Map<String, List<SongItem>>,
    ): Map<String, List<ChartMatch>> {
        if (userSongIds.isEmpty() || charts.isEmpty()) return emptyMap()
        val userSet = userSongIds.toHashSet()
        val result = LinkedHashMap<String, List<ChartMatch>>()
        charts.forEach { (countryCode, songs) ->
            val matches = ArrayList<ChartMatch>()
            songs.forEachIndexed { index, song ->
                if (song.id in userSet) {
                    matches.add(ChartMatch(song = song, rank = index + 1))
                }
            }
            if (matches.isNotEmpty()) {
                result[countryCode] = matches
            }
        }
        return result
    }

    fun crossUserDbSongsWithUnified(
        userSongs: List<Song>,
        charts: Map<String, CountryChartBundle>,
    ): Map<String, List<UnifiedChartMatch>> {
        if (userSongs.isEmpty() || charts.isEmpty()) return emptyMap()
        val userIds = userSongs.map { it.song.id }.toHashSet()
        val artistsByTitle = userSongs.groupBy(
            keySelector = { ChartSongMatcher.normalizeTitle(it.song.title) },
            valueTransform = { it.artists.joinToString { artist -> artist.name } },
        )

        val result = LinkedHashMap<String, List<UnifiedChartMatch>>()
        charts.forEach { (countryCode, bundle) ->
            val matches = ArrayList<UnifiedChartMatch>()
            bundle.entries.forEach { entry ->
                val byId = entry.youtubeVideoId != null && entry.youtubeVideoId in userIds
                val title = ChartSongMatcher.normalizeTitle(entry.title)
                val byName = !byId && title.isNotEmpty() && artistsByTitle[title].orEmpty().any {
                    ChartSongMatcher.artistsMatch(it, entry.artist)
                }
                if (byId || byName) {
                    matches.add(UnifiedChartMatch(entry = entry, rank = entry.rank))
                }
            }
            if (matches.isNotEmpty()) result[countryCode] = matches
        }
        return result
    }
}
