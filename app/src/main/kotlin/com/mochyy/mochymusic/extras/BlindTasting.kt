package com.mochyy.mochymusic.extras

import kotlin.random.Random

/** a song for the blind tasting; [plays] is what the person really listened to it (milliseconds played) */
data class Candidate(val id: String, val plays: Long)

/** what the person said about one song, [stars] 1..5; [known] when they recognised it, which keeps it out of the ranking */
data class Rating(val id: String, val plays: Long, val stars: Int, val known: Boolean)

data class BlindResult(
    /** ids from the most played to the least */
    val byPlays: List<String>,
    /** ids from the most liked blind to the least */
    val byBlind: List<String>,
    val favoriteId: String?,
    /** true when the blind favourite is among the less played half of the tasting */
    val surprise: Boolean,
    val enough: Boolean,
)

object BlindTasting {
    const val Rounds = 8
    const val MinRated = 3

    /** half from what they play most and half from what they play least, so the two lists have something to disagree about */
    fun pick(candidates: List<Candidate>, count: Int = Rounds, random: Random = Random.Default): List<Candidate> {
        if (candidates.size <= count) return candidates.shuffled(random)
        val sorted = candidates.sortedByDescending { it.plays }
        val top = sorted.take(sorted.size / 2).shuffled(random).take(count / 2)
        val bottom = sorted.drop(sorted.size / 2).shuffled(random).take(count - top.size)
        return (top + bottom).shuffled(random)
    }

    fun result(ratings: List<Rating>): BlindResult {
        val rated = ratings.filter { !it.known }
        val byPlays = rated.sortedByDescending { it.plays }.map { it.id }
        // among equal stars the one played less ranks higher: that is the one that surprises
        val byBlind = rated.sortedWith(compareByDescending<Rating> { it.stars }.thenBy { it.plays }).map { it.id }
        val enough = rated.size >= MinRated
        val favorite = byBlind.firstOrNull()
        val surprise = enough && favorite != null && byPlays.indexOf(favorite) >= (rated.size + 1) / 2
        return BlindResult(byPlays, byBlind, favorite, surprise, enough)
    }
}
