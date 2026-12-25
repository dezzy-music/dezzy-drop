// the thinking half of smart shuffle, with no phone and no network in it: which songs of a list to ask about, how the answers are weighed against each other, and where the new songs go between yours

package com.mochyy.mochymusic.playback.smart

import kotlin.math.ceil
import kotlin.random.Random

/** a song as the picker sees it */
data class SmartSong(
    val id: String,
    val title: String,
    val artists: List<String>,
    /** seconds, 0 or less when unknown */
    val duration: Int = 0,
    val isVideo: Boolean = false,
) {
    val artist: String = artists.firstOrNull().orEmpty().trim().lowercase()

    /** the same for every version of one song by one artist, so a remaster or a live take never counts as something new */
    val work: String = "${titleKey(title)}|$artist"
}

/** one source's answer, best first; a playlist's own radio weighs more than a single song's */
data class SmartAnswer(val songs: List<SmartSong>, val weight: Double = 1.0)

object SmartPicker {
    const val MAX_PER_ARTIST = 2

    /**
     * the songs that speak for the whole list. Spotify reads a playlist as a group, so these are spread over its artists,
     * leaning to what you play most and what you added last instead of just following the song that's on.
     */
    fun seeds(list: List<SmartSong>, plays: Map<String, Int>, count: Int, used: Set<String>, random: Random): List<SmartSong> {
        val left = list.withIndex().filter { it.value.id !in used }.distinctBy { it.value.id }.toMutableList()
        val perArtist = HashMap<String, Int>()
        val picked = ArrayList<SmartSong>(count)
        while (picked.size < count && left.isNotEmpty()) {
            val fewest = left.minOf { perArtist[it.value.artist] ?: 0 }
            // every artist gets a voice before any gets a second one
            val open = left.filter { (perArtist[it.value.artist] ?: 0) == fewest }
            val weights = open.map { (index, song) ->
                1.0 + 0.5 * (plays[song.id] ?: 0).coerceAtMost(8) + 0.5 * index / list.size
            }
            var at = random.nextDouble() * weights.sum()
            var chosen = open.last()
            for (i in open.indices) {
                at -= weights[i]
                if (at <= 0) { chosen = open[i]; break }
            }
            picked += chosen.value
            perArtist.merge(chosen.value.artist, 1, Int::plus)
            left.remove(chosen)
        }
        return picked
    }

    /**
     * orders the candidates. The strongest sign that a song fits a list is that several of its songs lead there on their own,
     * so agreement counts more than any single first place.
     */
    fun rank(
        answers: List<SmartAnswer>,
        list: List<SmartSong>,
        blocked: Set<String> = emptySet(),
        /** how many suggestions by each artist were thrown out of this list */
        rejectedArtists: Map<String, Int> = emptyMap(),
        /** heard in the last days, so less of a find */
        recent: Set<String> = emptySet(),
        limit: Int = Int.MAX_VALUE,
    ): List<SmartSong> {
        val ids = list.mapTo(HashSet()) { it.id }
        val works = list.mapTo(HashSet()) { it.work }
        val artists = list.groupingBy { it.artist }.eachCount()
        val longList = list.any { it.duration > LONG_SONG }
        val videoList = list.count { it.isVideo } * 2 > list.size

        class Tally(val song: SmartSong) { var score = 0.0; var votes = 0 }
        val tallies = LinkedHashMap<String, Tally>()
        for (answer in answers) {
            val seen = HashSet<String>()
            for ((place, song) in answer.songs.withIndex()) {
                if (song.id in ids || song.work in works || song.id in blocked) continue
                if ((rejectedArtists[song.artist] ?: 0) >= REJECTED_OUT) continue
                // hour long mixes and jingles are not songs for a list
                if (song.duration in 1 until SHORT_SONG || (!longList && song.duration > LONG_SONG)) continue
                if (!seen.add(song.work)) continue
                val tally = tallies.getOrPut(song.work) { Tally(song) }
                tally.votes++
                tally.score += answer.weight / (1.0 + 0.06 * place)
            }
        }
        val ordered = tallies.values.map { tally ->
            var score = tally.score * (1.0 + 0.35 * (tally.votes - 1))
            if (tally.song.artist in artists) score *= 1.12
            if (tally.song.id in recent) score *= 0.5
            if (tally.song.isVideo && !videoList) score *= 0.6
            repeat(rejectedArtists[tally.song.artist] ?: 0) { score *= 0.55 }
            tally.song to score
        }.sortedByDescending { it.second }

        val perArtist = HashMap<String, Int>()
        return ordered.asSequence().map { it.first }
            .filter { perArtist.merge(it.artist, 1, Int::plus)!! <= MAX_PER_ARTIST }
            .take(limit).toList()
    }

    /** a place in what's coming up; [fixed] is a song queued by hand, which nothing moves and nothing counts */
    data class Slot(val artist: String, val smart: Boolean = false, val fixed: Boolean = false)

    /** how many new songs [upcoming] still has room for */
    fun room(upcoming: List<Slot>, every: Int): Int {
        var run = 0
        var room = 0
        for ((i, slot) in upcoming.withIndex()) {
            if (slot.smart) { run = 0; continue }
            if (slot.fixed) continue
            if (++run >= every && upcoming.getOrNull(i + 1)?.smart != true) { room++; run = 0 }
        }
        val own = upcoming.count { !it.smart && !it.fixed }
        return if (room == 0 && own in 1 until every && upcoming.none { it.smart }) 1 else room
    }

    /**
     * puts one of [fresh] after every [every] songs of yours, never next to a song by the same artist.
     * The answer lists the play order: a place in [upcoming], or -1 - n for the nth of [fresh].
     */
    fun weave(upcoming: List<Slot>, fresh: List<String>, every: Int): List<Int> {
        val waiting = fresh.indices.toMutableList()
        val order = ArrayList<Int>(upcoming.size + fresh.size)
        var run = 0
        var placed = 0
        fun place(before: String, after: String?): Boolean {
            val at = waiting.indexOfFirst { fresh[it] != before && fresh[it] != after }
            if (at < 0) return false
            order += -1 - waiting.removeAt(at)
            placed++
            return true
        }
        for ((i, slot) in upcoming.withIndex()) {
            order += i
            if (slot.smart) { run = 0; continue }
            if (slot.fixed) continue
            run++
            val next = upcoming.getOrNull(i + 1)
            if (run >= every && next?.smart != true && place(slot.artist, next?.artist)) run = 0
        }
        // a list shorter than one round still gets a new song
        if (placed == 0 && run in 1 until every && upcoming.none { it.smart }) place(upcoming.last().artist, null)
        return order
    }

    /** the same songs with artists kept apart where there's a way to; [previous] is the one playing now */
    fun <T> spread(songs: List<T>, previous: String?, artist: (T) -> String): List<T> {
        val left = songs.toMutableList()
        val result = ArrayList<T>(songs.size)
        var last = previous
        while (left.isNotEmpty()) {
            // an artist with more than half of what's left has to go now, or its songs pile up at the end
            val crowd = left.groupingBy(artist).eachCount().maxBy { it.value }
            val must = crowd.value > ceil(left.size / 2.0).toInt() - 1 && crowd.key != last && crowd.value > 1
            val at = if (must) left.indexOfFirst { artist(it) == crowd.key } else left.indexOfFirst { artist(it) != last }
            val next = left.removeAt(at.coerceAtLeast(0))
            last = artist(next)
            result += next
        }
        return result
    }

    private const val REJECTED_OUT = 3
    private const val SHORT_SONG = 50
    private const val LONG_SONG = 12 * 60
}

private val Asides = Regex("""[(\[{（【].*?[)\]}）】]""")
private val Tail = Regex("""\s[-–—|]\s.*(remaster|live|en vivo|version|versión|edit|mix|mono|stereo|acoustic|acústic|demo|video|audio|lyric).*$""", RegexOption.IGNORE_CASE)
private val Guests = Regex("""\s(feat\.?|ft\.?|featuring)\s.*$""", RegexOption.IGNORE_CASE)

internal fun titleKey(title: String): String {
    val bare = title.replace(Asides, " ").replace(Tail, "").replace(Guests, "")
    // a title that is nothing but brackets keeps them
    return bare.ifBlank { title }.lowercase().filter { it.isLetterOrDigit() }.ifEmpty { title.trim().lowercase() }
}
