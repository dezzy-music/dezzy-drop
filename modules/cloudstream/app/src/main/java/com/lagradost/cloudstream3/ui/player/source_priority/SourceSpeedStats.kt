package com.lagradost.cloudstream3.ui.player.source_priority

import android.content.Context
import com.lagradost.cloudstream3.CloudStreamApp.Companion.context

/**
 * Dezzy: remembers, on this phone only, how each source (extractor name) behaved: how long its link
 * took to arrive, how long playback took to start, and whether it failed. It keeps the last
 * [MAX_TRIES] tries per source in SharedPreferences (no database) and turns them into a small
 * bonus or penalty for the link priority, so fast sources are tried first and sources that keep
 * failing go to the end. It is fully automatic.
 */
object SourceSpeedStats {
    private const val PREFS = "dezzy_source_speed"
    private const val MAX_TRIES = 10
    private const val FAILED = -1L

    // Small in-memory copy so sorting does not hit the disk for every link
    private val cache = HashMap<String, List<Long>>()

    private fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    @Synchronized
    private fun read(key: String): List<Long> {
        cache[key]?.let { return it }
        val c = context ?: return emptyList()
        val list = prefs(c).getString(key, null)
            ?.split(',')?.mapNotNull { it.toLongOrNull() } ?: emptyList()
        cache[key] = list
        return list
    }

    @Synchronized
    private fun add(key: String, value: Long) {
        val c = context ?: return
        val list = (read(key) + value).takeLast(MAX_TRIES)
        cache[key] = list
        prefs(c).edit().putString(key, list.joinToString(",")).apply()
    }

    /** Time from asking for links to this source's link arriving. */
    fun recordArrival(source: String?, ms: Long) {
        // links replayed from the cache arrive instantly and say nothing about the source
        if (source.isNullOrBlank() || ms < 20) return
        add("a:$source", ms)
    }

    /** Time from choosing the link to the video actually playing. */
    fun recordStart(source: String?, ms: Long) {
        if (source.isNullOrBlank()) return
        add("p:$source", ms)
    }

    fun recordFail(source: String?) {
        if (source.isNullOrBlank()) return
        add("p:$source", FAILED)
    }

    private fun median(values: List<Long>): Long = values.sorted()[values.size / 2]

    /** Added to the link priority: positive for quick reliable sources, very negative for failing ones. */
    fun bonus(source: String?): Int {
        if (source.isNullOrBlank()) return 0
        val plays = read("p:$source")
        val fails = plays.count { it == FAILED }
        if (plays.size >= 3 && fails * 10 >= plays.size * 6) return -20 // fails most tries: to the end
        var score = 0
        val ok = plays.filter { it != FAILED }
        if (ok.isNotEmpty()) {
            val m = median(ok)
            score += when {
                m < 2500 -> 2
                m < 5000 -> 1
                m > 10000 -> -1
                else -> 0
            }
        }
        if (fails > 0) score -= 1
        val arrivals = read("a:$source")
        if (arrivals.size >= 2 && median(arrivals) < 3000) score += 1
        return score
    }
}
