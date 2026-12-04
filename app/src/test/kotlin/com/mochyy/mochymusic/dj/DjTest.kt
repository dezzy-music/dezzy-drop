// Ported from OpenTune (DJ)
package com.mochyy.mochymusic.dj

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DjTest {
    @Test
    fun songKeyIgnoresNoiseAccentsAndCase() {
        assertEquals(
            DjText.songKey("Bésame Mucho (Official Video)", "Artista & Otro"),
            DjText.songKey("besame mucho", "ARTISTA"),
        )
    }

    @Test
    fun songKeyDiffersForDifferentSongs() {
        assertTrue(DjText.songKey("Uno", "A") != DjText.songKey("Dos", "A"))
    }

    @Test
    fun variantOfFindsJunkVersions() {
        assertEquals("karaoke", DjText.variantOf("Song (Karaoke Version)"))
        assertEquals("nightcore", DjText.variantOf("Song Nightcore"))
        assertNull(DjText.variantOf("Just a song"))
    }

    @Test
    fun requestWordsDropsFillerAndShortWords() {
        assertTrue(DjSetBuilder.requestWords("ponme una vibra para esta noche").isEmpty())
        assertEquals(setOf("reggaeton"), DjSetBuilder.requestWords("Reggaeton para el gym"))
    }

    @Test
    fun skippedWhenShortPlayOfLongSong() {
        assertEquals(TrackOutcome.SKIPPED, trackOutcome(10_000, 200_000))
    }

    @Test
    fun shortSongIsNotCountedAsSkipped() {
        assertEquals(TrackOutcome.NEITHER, trackOutcome(10_000, 50_000))
    }

    @Test
    fun heardWhenMostOfTheSongPlayed() {
        assertEquals(TrackOutcome.HEARD, trackOutcome(180_000, 200_000))
        assertEquals(TrackOutcome.NEITHER, trackOutcome(100_000, 200_000))
    }
}
