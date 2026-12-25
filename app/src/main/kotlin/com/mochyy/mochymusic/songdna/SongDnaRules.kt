// SongDnaRules.kt: the pure maths behind "Song DNA" (no screen, no database): what the plays of one song say about it, and the
// mix of the song's artist with a related one (why each song is in it, which related artist comes next).

package com.mochyy.mochymusic.songdna

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

/** One play of the song: when it started and how long it was heard. */
data class DnaPlay(val at: LocalDateTime, val playMs: Long)

/** What the plays say. Every field is null or zero when the song was never played: nothing is invented. */
data class SongHistory(
    val plays: Int,
    val totalMs: Long,
    /** 1..12, the month of the year with most plays across all years. */
    val strongMonth: Int?,
    val first: LocalDateTime?,
    val last: LocalDateTime?,
)

fun songHistory(plays: List<DnaPlay>): SongHistory {
    if (plays.isEmpty()) return SongHistory(0, 0L, null, null, null)
    val byMonth = IntArray(12)
    plays.forEach { byMonth[it.at.monthValue - 1]++ }
    return SongHistory(
        plays = plays.size,
        totalMs = plays.sumOf { it.playMs.coerceAtLeast(0L) },
        strongMonth = bestMonth(byMonth),
        first = plays.minOf { it.at },
        last = plays.maxOf { it.at },
    )
}

/** Plays per month (index 0 = January) of [year]; all zeros when that year has none. */
fun monthlyCounts(plays: List<DnaPlay>, year: Int): IntArray {
    val out = IntArray(12)
    plays.forEach { if (it.at.year == year) out[it.at.monthValue - 1]++ }
    return out
}

/** The month (1..12) with most plays, the earliest one on a tie; null when nothing was played. */
fun bestMonth(counts: IntArray): Int? {
    val max = counts.maxOrNull() ?: return null
    return if (max <= 0) null else counts.indexOfFirst { it == max } + 1
}

/** Years with at least one play, newest first. */
fun yearsWithPlays(plays: List<DnaPlay>): List<Int> = plays.map { it.at.year }.distinct().sortedDescending()

/** How many times one song of an artist was played (the database fills it from the events). */
data class SongPlayCount(val songId: String, val plays: Int)

/** Place of [songId] among the artist's songs by plays (1 = the most played; equal counts share a place); null when it is alone or unknown. */
fun rankAmongArtist(songId: String, counts: List<SongPlayCount>): Int? {
    val mine = counts.firstOrNull { it.songId == songId } ?: return null
    if (counts.size < 2) return null
    return 1 + counts.count { it.plays > mine.plays }
}

/** The twelve months ending at [end] (last one = [end]) with the plays of each, and the busiest one inside them. */
data class MonthWindow(val end: YearMonth, val counts: IntArray, val bestIndex: Int?) {
    val best: YearMonth? get() = bestIndex?.let { end.minusMonths((11 - it).toLong()) }
}

/** Last 12 months up to [now]; when none of them has plays, the window ends at the month of the last play instead. */
fun monthWindow(plays: List<DnaPlay>, now: YearMonth): MonthWindow {
    fun build(end: YearMonth): MonthWindow {
        val counts = IntArray(12)
        plays.forEach {
            val back = (end.year - it.at.year) * 12 + (end.monthValue - it.at.monthValue)
            if (back in 0..11) counts[11 - back]++
        }
        val max = counts.maxOrNull() ?: 0
        return MonthWindow(end, counts, if (max <= 0) null else counts.indexOfFirst { it == max })
    }
    val window = build(now)
    if (window.bestIndex != null || plays.isEmpty()) return window
    val last = plays.maxOf { it.at }
    return build(YearMonth.of(last.year, last.monthValue).let { if (it.isAfter(now)) now else it })
}

/** How strong each of the 52 weeks of [window] was, 0.12 (silent) to 1 (the busiest); the first one is the oldest. */
fun weeklyWeights(plays: List<DnaPlay>, window: MonthWindow): FloatArray {
    val from = window.end.minusMonths(11).atDay(1)
    val until = window.end.atEndOfMonth()
    val counts = IntArray(52)
    plays.forEach {
        val day = it.at.toLocalDate()
        if (!day.isBefore(from) && !day.isAfter(until)) counts[(ChronoUnit.DAYS.between(from, day) / 7).toInt().coerceIn(0, 51)]++
    }
    val max = counts.maxOrNull() ?: 0
    return FloatArray(52) { if (max == 0) 0.12f else 0.12f + 0.88f * counts[it] / max }
}

/** One week (Monday first) and the plays of each of its days. */
data class DnaWeek(val monday: LocalDate, val days: IntArray) {
    val total: Int get() = days.sum()

    /** 0 = Monday; the earliest one on a tie. */
    val bestDay: Int get() = days.indices.maxByOrNull { days[it] } ?: 0
}

/** The week with most plays, the most recent one on a tie; null when it was never played. */
fun bestWeek(plays: List<DnaPlay>): DnaWeek? =
    plays.groupBy { it.at.toLocalDate().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)) }
        .map { (monday, list) -> DnaWeek(monday, IntArray(7).also { d -> list.forEach { d[it.at.dayOfWeek.value - 1]++ } }) }
        .maxWithOrNull(compareBy({ it.total }, { it.monday }))

/** Plays per day of the week (0 = Monday) and hour of the day. */
fun dayHourGrid(plays: List<DnaPlay>): Array<IntArray> =
    Array(7) { IntArray(24) }.also { grid -> plays.forEach { grid[it.at.dayOfWeek.value - 1][it.at.hour]++ } }

/** The busiest day (0 = Monday) and hour of [grid]; null when it is empty. */
fun bestDayHour(grid: Array<IntArray>): Pair<Int, Int>? {
    val max = grid.maxOfOrNull { it.maxOrNull() ?: 0 } ?: 0
    if (max == 0) return null
    val day = grid.indexOfFirst { row -> row.any { it == max } }
    return day to grid[day].indexOfFirst { it == max }
}

enum class DnaMoment { Dawn, Morning, Afternoon, Night }

/** Part of the day an hour belongs to. */
fun dnaMoment(hour: Int): DnaMoment = when (hour) {
    in 0..5 -> DnaMoment.Dawn
    in 6..11 -> DnaMoment.Morning
    in 12..18 -> DnaMoment.Afternoon
    else -> DnaMoment.Night
}

/** Plays of each of the last [days] days, today last. */
fun dailyCounts(plays: List<DnaPlay>, today: LocalDate, days: Int = 30): IntArray {
    val out = IntArray(days)
    plays.forEach {
        val back = ChronoUnit.DAYS.between(it.at.toLocalDate(), today).toInt()
        if (back in 0 until days) out[days - 1 - back]++
    }
    return out
}

/** The artist's most played songs with this one always among them, busiest first. */
fun topOfArtist(songId: String, counts: List<SongPlayCount>, limit: Int = 5): List<SongPlayCount> {
    val sorted = counts.sortedWith(compareByDescending<SongPlayCount> { it.plays }.thenByDescending { it.songId == songId })
    val top = sorted.take(limit)
    val mine = sorted.firstOrNull { it.songId == songId } ?: return emptyList()
    return if (mine in top) top else top.dropLast(1) + mine
}

// ---- the mix ----

/** Why a song is in the mix; the order is the priority (a song of the song's own artist says "same artist" even if the genre matches too). */
enum class MixReason { SameArtist, RelatedArtist, SameGenre }

/** What is known about a song that could join the mix. */
data class MixCandidate(val id: String, val artistIds: Set<String>, val genre: String?)

data class MixEntry(val id: String, val reason: MixReason?)

/** The reason a candidate gets, or null when none of the three is true (then it shows no tag). */
fun mixReason(candidate: MixCandidate, seedArtistId: String?, partnerArtistId: String?, seedGenre: String?): MixReason? = when {
    seedArtistId != null && seedArtistId in candidate.artistIds -> MixReason.SameArtist
    partnerArtistId != null && partnerArtistId in candidate.artistIds -> MixReason.RelatedArtist
    !seedGenre.isNullOrBlank() && candidate.genre?.trim().equals(seedGenre.trim(), ignoreCase = true) -> MixReason.SameGenre
    else -> null
}

/** The mix: the song's artist and the related one taking turns, then songs of the same genre; no repeats, never the song itself. */
fun buildMix(
    seedSongId: String,
    seedArtistId: String?,
    partnerArtistId: String?,
    seedGenre: String?,
    seedSongs: List<MixCandidate>,
    partnerSongs: List<MixCandidate>,
    genreSongs: List<MixCandidate>,
    limit: Int = 15,
): List<MixEntry> {
    val turns = ArrayList<MixCandidate>(seedSongs.size + partnerSongs.size)
    for (i in 0 until maxOf(seedSongs.size, partnerSongs.size)) {
        seedSongs.getOrNull(i)?.let(turns::add)
        partnerSongs.getOrNull(i)?.let(turns::add)
    }
    return (turns + genreSongs)
        .filter { it.id != seedSongId }
        .distinctBy { it.id }
        .take(limit)
        .map { MixEntry(it.id, mixReason(it, seedArtistId, partnerArtistId, seedGenre)) }
}

/** The related artist at [index] (wrapped), or null when there are none. */
fun <T> pickPartner(candidates: List<T>, index: Int): T? =
    if (candidates.isEmpty()) null else candidates[index.mod(candidates.size)]

/** A song from the phone has no YouTube Music page, so it gets no mix; neither does one with no artist to look up. */
fun canMix(songId: String, isLocal: Boolean, artistId: String?): Boolean =
    !isLocal && !songId.startsWith("LOCAL_") && !artistId.isNullOrBlank()
