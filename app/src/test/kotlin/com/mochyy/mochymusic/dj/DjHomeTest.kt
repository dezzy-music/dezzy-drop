package com.mochyy.mochymusic.dj

import com.mochyy.mochymusic.ui.screens.dj.DjDayPart
import com.mochyy.mochymusic.ui.screens.dj.DjHomeMood
import com.mochyy.mochymusic.ui.screens.dj.DjHomeRules
import com.mochyy.mochymusic.ui.screens.dj.DjHomeScreen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DjHomeTest {
    private val day = 24L * 60L * 60L * 1000L

    @Test
    fun hourCutsAreTheSixTwelveTwenty() {
        assertEquals(DjDayPart.NIGHT, DjHomeRules.dayPart(5))
        assertEquals(DjDayPart.MORNING, DjHomeRules.dayPart(6))
        assertEquals(DjDayPart.MORNING, DjHomeRules.dayPart(11))
        assertEquals(DjDayPart.AFTERNOON, DjHomeRules.dayPart(12))
        assertEquals(DjDayPart.AFTERNOON, DjHomeRules.dayPart(19))
        assertEquals(DjDayPart.NIGHT, DjHomeRules.dayPart(20))
        assertEquals(DjDayPart.NIGHT, DjHomeRules.dayPart(0))
    }

    @Test
    fun moodAndColoursFollowTheHour() {
        assertEquals(DjHomeMood.ENERGY, DjHomeRules.defaultMood(DjDayPart.MORNING))
        assertEquals(DjHomeMood.PICK, DjHomeRules.defaultMood(DjDayPart.AFTERNOON))
        assertEquals(DjHomeMood.CALM, DjHomeRules.defaultMood(DjDayPart.NIGHT))
        assertEquals(0xFFC9791CL, DjHomeRules.palette(DjDayPart.MORNING).glow)
        assertEquals(0xFF3A1226L, DjHomeRules.palette(DjDayPart.AFTERNOON).deep)
        assertEquals(0xFF8FB4F2L, DjHomeRules.palette(DjDayPart.NIGHT).bar)
    }

    @Test
    fun notNowHidesTheIntroForSevenDays() {
        val at = 1_000_000_000_000L
        assertFalse(DjHomeRules.introHidden(at, 0L))
        assertTrue(DjHomeRules.introHidden(at + 1, at))
        assertTrue(DjHomeRules.introHidden(at + 7 * day - 1, at))
        assertFalse(DjHomeRules.introHidden(at + 7 * day, at))
        // a clock set back must not hide it for good
        assertFalse(DjHomeRules.introHidden(at - day, at))
    }

    @Test
    fun theVoiceAndTheSessionComeFirst() {
        fun screen(phase: DjPhase, brain: Boolean? = true, noKey: Boolean = false, hidden: Boolean = false, offline: Boolean = false) =
            DjHomeRules.screenFor(phase, brain, noKey, hidden, offline)
        assertEquals(DjHomeScreen.SPEAKING, screen(DjPhase.SPEAKING, offline = true))
        assertEquals(DjHomeScreen.SESSION, screen(DjPhase.PLAYING, brain = false, offline = true))
        assertEquals(DjHomeScreen.REST, screen(DjPhase.GENERATING, brain = false, offline = true))
    }

    @Test
    fun restFirstUseAndOffline() {
        fun screen(brain: Boolean?, noKey: Boolean = false, hidden: Boolean = false, offline: Boolean = false) =
            DjHomeRules.screenFor(DjPhase.IDLE, brain, noKey, hidden, offline)
        assertEquals(DjHomeScreen.REST, screen(true))
        assertEquals(DjHomeScreen.FIRST_USE, screen(false))
        assertEquals(DjHomeScreen.REST, screen(false, hidden = true))
        assertEquals(DjHomeScreen.REST, screen(false, noKey = true))
        // not read yet is not a first use
        assertEquals(DjHomeScreen.REST, screen(null))
        assertEquals(DjHomeScreen.OFFLINE, screen(true, offline = true))
        assertEquals(DjHomeScreen.OFFLINE, screen(false, offline = true))
    }

    @Test
    fun topArtistsAtThisHour() {
        val artists = mapOf("a" to "Luna Negra", "b" to "Luna Negra", "c" to "Costa Sur", "d" to "Los Cuervos", "e" to "Otro", "f" to " ")
        val score = mapOf("a" to 1.0, "b" to 1.5, "c" to 2.0, "d" to 1.0, "e" to 0.5, "f" to 9.0, "x" to 4.0)
        assertEquals(listOf("Luna Negra", "Costa Sur", "Los Cuervos"), DjHomeRules.topArtistsAtHour(score, artists::get))
        assertEquals(listOf("Luna Negra"), DjHomeRules.topArtistsAtHour(score, artists::get, limit = 1))
        assertTrue(DjHomeRules.topArtistsAtHour(emptyMap(), artists::get).isEmpty())
    }

    @Test
    fun nextTalk() {
        assertEquals(1, DjHomeRules.songsUntilNextTalk(listOf(true, false)))
        assertEquals(3, DjHomeRules.songsUntilNextTalk(listOf(false, false, true)))
        assertNull(DjHomeRules.songsUntilNextTalk(listOf(false, false)))
        assertNull(DjHomeRules.songsUntilNextTalk(emptyList()))
        assertEquals(0.5f, DjHomeRules.nextTalkShare(4, 12, 3)!!, 0.0001f)
        assertNull(DjHomeRules.nextTalkShare(4, 12, null))
        assertNull(DjHomeRules.nextTalkShare(11, 12, 5))
    }

    @Test
    fun firstWordsOfTheScript() {
        assertEquals("Baja las luces…", DjHomeRules.firstWords("Baja las luces. Esto es Luna Negra"))
        assertEquals("Hola amigo…", DjHomeRules.firstWords("  Hola amigo!  "))
        assertEquals("Hola", DjHomeRules.firstWords("Hola"))
        assertEquals("", DjHomeRules.firstWords(null))
        assertEquals("", DjHomeRules.firstWords("   "))
    }
}
