// DjHomeRules.kt: the plain rules behind the DJ card on Home (which page it shows, the colours of the hour, who she puts on today); no Android in here so they can be tested

package com.mochyy.mochymusic.ui.screens.dj

import com.mochyy.mochymusic.dj.DjPhase

internal enum class DjDayPart { MORNING, AFTERNOON, NIGHT }

/** the mood the card starts with when nobody picked one; [DjHomeMood.PICK] is "Elige tú" */
internal enum class DjHomeMood { ENERGY, PICK, CALM }

internal enum class DjHomeScreen { FIRST_USE, REST, SPEAKING, SESSION, OFFLINE }

/** colours as 0xAARRGGBB: the bright centre, the deep edge and the colour of the bars */
internal class DjHomePalette(val glow: Long, val deep: Long, val bar: Long)

internal object DjHomeRules {
    /** how long "Not now" hides the introduction */
    const val INTRO_HIDDEN_DAYS = 7
    private const val DAY_MS = 24L * 60L * 60L * 1000L

    val Morning = DjHomePalette(0xFFC9791C, 0xFF4A2208, 0xFFFFB35C)
    val Afternoon = DjHomePalette(0xFF8C2F52, 0xFF3A1226, 0xFFFFC2A8)
    val Night = DjHomePalette(0xFF3D5F9C, 0xFF182A4D, 0xFF8FB4F2)
    val FirstUse = DjHomePalette(0xFF5B3A8E, 0xFF21143A, 0xFFCBB0FF)
    val Offline = DjHomePalette(0xFF4A4A4E, 0xFF1A1A1C, 0xFF9A9AA0)

    /** morning 6:00-11:59, afternoon 12:00-19:59, night the rest */
    fun dayPart(hour: Int): DjDayPart = when (hour) {
        in 6..11 -> DjDayPart.MORNING
        in 12..19 -> DjDayPart.AFTERNOON
        else -> DjDayPart.NIGHT
    }

    fun defaultMood(part: DjDayPart): DjHomeMood = when (part) {
        DjDayPart.MORNING -> DjHomeMood.ENERGY
        DjDayPart.AFTERNOON -> DjHomeMood.PICK
        DjDayPart.NIGHT -> DjHomeMood.CALM
    }

    fun palette(part: DjDayPart): DjHomePalette = when (part) {
        DjDayPart.MORNING -> Morning
        DjDayPart.AFTERNOON -> Afternoon
        DjDayPart.NIGHT -> Night
    }

    /** "Not now" at [dismissedAtMs] (0 = never) keeps the introduction away for [INTRO_HIDDEN_DAYS] days; a clock set back doesn't hide it forever */
    fun introHidden(nowMs: Long, dismissedAtMs: Long): Boolean {
        if (dismissedAtMs <= 0L) return false
        val passed = nowMs - dismissedAtMs
        return passed in 0 until INTRO_HIDDEN_DAYS * DAY_MS
    }

    /**
     * Which of the card's pages to show. The voice and the session come first; a build in progress
     * stays on the resting page; no network turns it grey; and the introduction only shows while there
     * is no Gemini key, the person never chose "use without a key" and didn't say "Not now" this week.
     * [hasBrain] null means it isn't read yet, which never counts as a first use.
     */
    fun screenFor(
        phase: DjPhase,
        hasBrain: Boolean?,
        noKeyOk: Boolean,
        introHidden: Boolean,
        offline: Boolean,
    ): DjHomeScreen = when {
        phase == DjPhase.SPEAKING -> DjHomeScreen.SPEAKING
        phase == DjPhase.PLAYING -> DjHomeScreen.SESSION
        phase == DjPhase.GENERATING -> DjHomeScreen.REST
        offline -> DjHomeScreen.OFFLINE
        hasBrain == false && !noKeyOk && !introHidden -> DjHomeScreen.FIRST_USE
        else -> DjHomeScreen.REST
    }

    /** the artists heard most at this hour: each song's weight goes to its first artist, highest first, ties by name */
    fun topArtistsAtHour(hourScore: Map<String, Double>, artistOf: (String) -> String?, limit: Int = 3): List<String> {
        val perArtist = HashMap<String, Double>()
        for ((songId, score) in hourScore) {
            if (score <= 0.0) continue
            val name = artistOf(songId)?.trim().orEmpty()
            if (name.isEmpty()) continue
            perArtist.merge(name, score, Double::plus)
        }
        return perArtist.entries
            .sortedWith(compareByDescending<Map.Entry<String, Double>> { it.value }.thenBy { it.key })
            .take(limit)
            .map { it.key }
    }

    /** "I talk again in N songs": [talksBefore] is the upcoming list in order, the first with a voice is N-1 songs away; null when no voice is planned */
    fun songsUntilNextTalk(talksBefore: List<Boolean>): Int? =
        talksBefore.indexOfFirst { it }.takeIf { it >= 0 }?.plus(1)

    /** where the next voice sits on the ring of the session, 0..1, or null */
    fun nextTalkShare(position: Int, total: Int, songsAway: Int?): Float? {
        if (songsAway == null || total <= 0) return null
        return ((position - 1 + songsAway).toFloat() / total).takeIf { it in 0f..1f }
    }

    /** the first [count] words of what the DJ is saying, for the small card; empty when there is nothing yet */
    fun firstWords(script: String?, count: Int = 3): String {
        val words = script.orEmpty().trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return ""
        val head = words.take(count).joinToString(" ").trimEnd('.', ',', ';', ':', '!', '?', '…')
        return if (words.size > count || head.length != words.take(count).joinToString(" ").length) "$head…" else head
    }
}
