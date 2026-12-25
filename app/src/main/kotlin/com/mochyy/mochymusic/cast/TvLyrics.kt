// TvLyrics.kt

package com.mochyy.mochymusic.cast

import com.mochyy.mochymusic.lyrics.LyricsEntry

/**
 * The message that tells Dezzy's tv page which song is on: {cancion:{id,titulo,artista,duracionMs,portada,colores,letra}}.
 * Written by hand as text (no json library) so it can be tested and its size known before it is sent.
 */
internal object TvLyrics {
    data class Word(val startMs: Long, val endMs: Long, val text: String)

    data class Line(val startMs: Long, val endMs: Long, val text: String, val words: List<Word> = emptyList())

    data class Song(
        val id: String,
        val title: String,
        val artist: String,
        val durationMs: Long,
        val coverUrl: String?,
        val colors: List<String> = emptyList(),
        val lines: List<Line> = emptyList(),
        /** the page's kind of content (CastSource.tvType: cancion, radio, podcast, libro, video, peli); left out of the message when null */
        val kind: String? = null,
        /** a station: the page shows "En vivo" and no bar */
        val live: Boolean = false,
        /** 1280x720 ambient background URL served by CastMediaProxy for Roku (no pixelated stretch). */
        val tinyCoverUrl: String? = null,
        /** Optional beat & energy map JSON URL ("mapa de ritmo") for RING and PULSE visualizers. */
        val beatMapUrl: String? = null,
        /** Optional monochrome PNG URL of the user's chosen app icon ("marca"). */
        val markUrl: String? = null,
    )

    // a cast frame holds 64 KB; the envelope around the text is a few hundred bytes
    const val MaxPayloadBytes = 60 * 1024

    private const val MaxFieldChars = 300
    private const val LastLineMs = 8_000L

    /** Words and lines if they fit, else lines alone, else no lyrics at all: the song itself always gets through. */
    fun songMessage(song: Song, maxBytes: Int = MaxPayloadBytes): String {
        val full = write(song, withWords = true)
        if (utf8Size(full) <= maxBytes) return full
        val linesOnly = write(song, withWords = false)
        if (utf8Size(linesOnly) <= maxBytes) return linesOnly
        return write(song.copy(lines = emptyList()), withWords = false)
    }

    /**
     * Lyric lines as the tv draws them, every time passed through [toMs] (the lyric time to the time of whatever the tv plays,
     * which is where a video's intro and the song's offset are handled, once). Unsynced lyrics come out empty: no times are invented.
     */
    fun lines(entries: List<LyricsEntry>, toMs: (Long) -> Long): List<Line> {
        val sung = entries.filter { !it.isBackground && it.text.isNotBlank() }.sortedBy { it.time }
        if (sung.size < 2 || sung.all { it.time == sung.first().time }) return emptyList()
        val starts = sung.map { toMs(it.time) }
        return sung.mapIndexedNotNull { index, entry ->
            val start = starts[index]
            val next = starts.getOrNull(index + 1)
            val end = if (next != null && next > start) minOf(next, start + LastLineMs) else start + LastLineMs
            val words = entry.words.orEmpty()
                .filter { it.text.isNotBlank() && it.startTime.isFinite() && it.endTime.isFinite() }
                .map { Word(toMs((it.startTime * 1000.0).toLong()), toMs((it.endTime * 1000.0).toLong()), it.text.trim()) }
            Line(start, end, entry.text.trim(), if (words.size > 1 && words.zipWithNext().all { (a, b) -> b.startMs >= a.startMs }) words else emptyList())
        }
    }

    private fun write(song: Song, withWords: Boolean): String = buildString {
        append("{\"cancion\":{\"id\":").append(quote(song.id))
        append(",\"titulo\":").append(quote(song.title.take(MaxFieldChars)))
        append(",\"artista\":").append(quote(song.artist.take(MaxFieldChars)))
        append(",\"duracionMs\":").append(song.durationMs.coerceAtLeast(0L))
        append(",\"portada\":").append(song.coverUrl?.let(::quote) ?: "null")
        if (song.tinyCoverUrl != null) append(",\"fondo\":").append(quote(song.tinyCoverUrl))
        if (song.beatMapUrl != null) append(",\"ritmo\":").append(quote(song.beatMapUrl))
        if (song.markUrl != null) append(",\"marca\":").append(quote(song.markUrl))
        append(",\"colores\":[").append(song.colors.take(4).joinToString(",") { quote(it) }).append(']')
        if (song.kind != null) append(",\"tipo\":").append(quote(song.kind))
        if (song.live) append(",\"vivo\":true")
        if (song.lines.isNotEmpty()) {
            append(",\"letra\":[")
            song.lines.forEachIndexed { index, line ->
                if (index > 0) append(',')
                append("{\"i\":").append(line.startMs).append(",\"f\":").append(line.endMs)
                append(",\"t\":").append(quote(line.text))
                if (withWords && line.words.isNotEmpty()) {
                    append(",\"p\":[")
                    line.words.forEachIndexed { w, word ->
                        if (w > 0) append(',')
                        append('[').append(word.startMs).append(',').append(word.endMs).append(',').append(quote(word.text)).append(']')
                    }
                    append(']')
                }
                append('}')
            }
            append(']')
        }
        append("}}")
    }

    private fun utf8Size(text: String): Int = text.toByteArray(Charsets.UTF_8).size

    // json text escaping; the line and paragraph separators are escaped too, since a page reading it as script would choke on them
    fun quote(text: String): String = buildString(text.length + 2) {
        append('"')
        for (c in text) {
            when {
                c == '"' -> append("\\\"")
                c == '\\' -> append("\\\\")
                c == '\n' -> append("\\n")
                c == '\r' -> append("\\r")
                c == '\t' -> append("\\t")
                c < ' ' || c == ' ' || c == ' ' -> append("\\u").append("%04x".format(c.code))
                else -> append(c)
            }
        }
        append('"')
    }
}
