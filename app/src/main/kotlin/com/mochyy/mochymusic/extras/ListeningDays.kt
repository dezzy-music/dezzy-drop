package com.mochyy.mochymusic.extras

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset

/** one play from the history; [atMs] is the stored wall-clock time (the app stores local time as if it were UTC) */
data class PlayRecord(val songId: String, val atMs: Long, val playTimeMs: Long) {
    val at: LocalDateTime get() = Instant.ofEpochMilli(atMs).atZone(ZoneOffset.UTC).toLocalDateTime()
}

fun LocalDate.storedStartMs(): Long = atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli()

/** one song's moment in a day */
data class DayMoment(val songId: String, val firstAtMs: Long, val plays: Int, val listenedMs: Long) {
    val hour: Float get() = Instant.ofEpochMilli(firstAtMs).atZone(ZoneOffset.UTC).let { it.hour + it.minute / 60f }
}

data class DayDiary(val moments: List<DayMoment>, val totalMs: Long)

object ListeningDays {
    private const val MinPlayMs = 30_000L

    /** the day's songs that mattered, in the order they first sounded; plays under 30 seconds are skips and don't count */
    fun diary(records: List<PlayRecord>, maxMoments: Int = 8): DayDiary {
        val real = records.filter { it.playTimeMs >= MinPlayMs }
        val bySong = real.groupBy { it.songId }.map { (id, list) ->
            DayMoment(id, list.minOf { it.atMs }, list.size, list.sumOf { it.playTimeMs })
        }
        val chosen = bySong.sortedByDescending { it.listenedMs }.take(maxMoments).sortedBy { it.firstAtMs }
        return DayDiary(chosen, real.sumOf { it.playTimeMs })
    }
}

/** the day told in covers: [topSongId] is the one that sounded most, [newSongs] the ones never played before that day */
data class Capsule(
    val topSongId: String?,
    val totalMs: Long,
    val songCount: Int,
    val newSongs: Int,
    val columns: List<DayMoment>,
)

object Capsules {
    fun build(records: List<PlayRecord>, playedBefore: Set<String>, columnsMax: Int = 8): Capsule {
        val diary = ListeningDays.diary(records, maxMoments = Int.MAX_VALUE)
        val top = diary.moments.maxByOrNull { it.listenedMs }
        val columns = diary.moments.sortedByDescending { it.listenedMs }.take(columnsMax).sortedBy { it.firstAtMs }
        return Capsule(
            topSongId = top?.songId,
            totalMs = diary.totalMs,
            songCount = diary.moments.size,
            newSongs = diary.moments.count { it.songId !in playedBefore },
            columns = columns,
        )
    }
}
