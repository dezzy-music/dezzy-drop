package com.mochyy.mochymusic.cast

import com.mochyy.mochymusic.lyrics.LyricsEntry
import com.mochyy.mochymusic.lyrics.WordTimestamp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TvLyricsTest {
    private fun song(lines: List<TvLyrics.Line>) = TvLyrics.Song("id1", "Title", "Artist", 200_000L, "http://x/c.jpg", listOf("#112233"), lines)

    private fun hugeLines(count: Int, words: Int): List<TvLyrics.Line> = (0 until count).map { i ->
        val ws = (0 until words).map { w -> TvLyrics.Word(i * 4000L + w * 300L, i * 4000L + w * 300L + 250L, "palabra$w") }
        TvLyrics.Line(i * 4000L, i * 4000L + 3900L, ws.joinToString(" ") { it.text }, ws)
    }

    @Test
    fun smallSongKeepsWords() {
        val msg = TvLyrics.songMessage(song(hugeLines(3, 4)))
        assertTrue(msg.contains("\"p\":[["))
        assertTrue(msg.startsWith("{\"cancion\":{\"id\":\"id1\""))
    }

    @Test
    fun bigLyricsDropWordsFirstAndStayUnder64Kb() {
        val lines = hugeLines(400, 10)
        val msg = TvLyrics.songMessage(song(lines))
        assertTrue(msg.toByteArray(Charsets.UTF_8).size < 64 * 1024)
        assertFalse(msg.contains("\"p\":"))
        assertTrue(msg.contains("\"letra\":["))
    }

    @Test
    fun hugeLyricsFallBackToNoLyricsButKeepTheSong() {
        val lines = (0 until 5000).map { TvLyrics.Line(it * 1000L, it * 1000L + 900L, "una linea bastante larga de letra ".repeat(4), emptyList()) }
        val msg = TvLyrics.songMessage(song(lines))
        assertTrue(msg.toByteArray(Charsets.UTF_8).size < 64 * 1024)
        assertFalse(msg.contains("\"letra\""))
        assertTrue(msg.contains("\"titulo\":\"Title\""))
    }

    @Test
    fun quotesEscapeAnythingThatWouldBreakTheJson() {
        val msg = TvLyrics.songMessage(song(listOf(TvLyrics.Line(0, 1000, "dice \"hola\"\\\n", emptyList()))))
        assertTrue(msg.contains("dice \\\"hola\\\"\\\\\\n"))
    }

    @Test
    fun linesDropBackgroundAndUnsyncedAndUseTheTimeConversion() {
        val entries = listOf(
            LyricsEntry(1000, "uno dos", listOf(WordTimestamp("uno", 1.0, 1.4), WordTimestamp("dos", 1.5, 1.9))),
            LyricsEntry(3000, "coro", isBackground = true),
            LyricsEntry(5000, "tres"),
        )
        val lines = TvLyrics.lines(entries) { it + 10_000L }
        assertEquals(2, lines.size)
        assertEquals(11_000L, lines[0].startMs)
        assertEquals(15_000L, lines[0].endMs)
        assertEquals(2, lines[0].words.size)
        assertEquals(11_000L, lines[0].words[0].startMs)
        assertEquals(15_000L, lines[1].startMs)
        assertEquals(23_000L, lines[1].endMs)
        val unsynced = listOf(LyricsEntry(0, "a"), LyricsEntry(0, "b"))
        assertTrue(TvLyrics.lines(unsynced) { it }.isEmpty())
    }

    @Test
    fun filmTitleMessageHasItsOwnIdKindAndNoLyrics() {
        val msg = TvLyrics.songMessage(TvLyrics.Song("peli-7", "Film", "Episode 2", 5_400_000L, null, kind = "peli"))
        assertTrue(msg.startsWith("{\"cancion\":{\"id\":\"peli-7\""))
        assertTrue(msg.contains("\"titulo\":\"Film\""))
        assertTrue(msg.contains("\"tipo\":\"peli\""))
        assertTrue(msg.contains("\"duracionMs\":5400000"))
        assertFalse(msg.contains("\"letra\""))
    }
}
