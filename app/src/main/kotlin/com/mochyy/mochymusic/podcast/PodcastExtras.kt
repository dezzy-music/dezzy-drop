/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Basado en AntennaPod (parser/feed, parser/media and parser/transcript), by the AntennaPod contributors.
 * https://github.com/AntennaPod/AntennaPod
 */
package com.mochyy.mochymusic.podcast

import androidx.media3.common.Metadata
import androidx.media3.extractor.metadata.id3.ChapterFrame
import androidx.media3.extractor.metadata.id3.TextInformationFrame
import androidx.media3.extractor.metadata.flac.VorbisComment
import org.json.JSONObject
import org.jsoup.Jsoup
import org.w3c.dom.Element
import java.util.Locale

internal data class PodcastCue(val startMs: Long?, val endMs: Long?, val text: String)

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal fun embeddedPodcastChapters(metadata: Iterable<Metadata>): List<PodcastChapter> {
    val id3 = mutableListOf<PodcastChapter>()
    val vorbis = mutableMapOf<String, String>()
    for (block in metadata) {
        for (i in 0 until block.length()) {
            when (val entry = block[i]) {
                is ChapterFrame -> {
                    val title = (0 until entry.subFrameCount).asSequence().map(entry::getSubFrame)
                        .filterIsInstance<TextInformationFrame>()
                        .firstOrNull { it.id == "TIT2" }?.values?.firstOrNull().orEmpty()
                    if (entry.startTimeMs >= 0) id3 += PodcastChapter(entry.startTimeMs.toLong(), title)
                }
                is VorbisComment -> vorbis[entry.key.uppercase(Locale.ROOT)] = entry.value
            }
        }
    }
    if (id3.isNotEmpty()) return id3.distinctBy { it.timeMs }.sortedBy { it.timeMs }
    val keyPattern = Regex("CHAPTER[0-9]{3}")
    return vorbis.entries.mapNotNull { (key, stamp) ->
        if (!keyPattern.matches(key)) return@mapNotNull null
        val start = podcastTime(stamp) ?: return@mapNotNull null
        PodcastChapter(start, vorbis["${key}NAME"].orEmpty())
    }.distinctBy { it.timeMs }.sortedBy { it.timeMs }
}

internal object PodcastExtras {
    suspend fun chapters(url: String): List<PodcastChapter> {
        val (base, body) = PodcastNetwork.text(url)
        return JSONObject(body).getJSONArray("chapters").objects().mapNotNull {
            val time = seconds(it.optDouble("startTime")) ?: return@mapNotNull null
            if (it.optBoolean("toc", true).not()) return@mapNotNull null
            PodcastChapter(time, podcastText(it.optString("title")), podcastRemoteUrl(base, it.optString("img")))
        }.distinctBy { it.timeMs }.sortedBy { it.timeMs }
    }

    suspend fun transcript(links: List<PodcastTranscriptLink>, locale: Locale): List<PodcastCue> {
        val candidates = links.sortedWith(compareBy<PodcastTranscriptLink> {
            !(it.language.isBlank() || it.language.substringBefore('-').equals(locale.language, ignoreCase = true))
        }.thenBy { it.type.contains("html", ignoreCase = true) })
        var lastError: Throwable? = null
        for (candidate in candidates) {
            val result = PodcastDirectory.available {
                val (url, body) = PodcastNetwork.text(candidate.url)
                val type = candidate.type.substringBefore(';').lowercase(Locale.ROOT)
                when {
                    type.contains("json") || url.substringBefore('?').endsWith(".json", true) -> json(body)
                    type.contains("html") || url.substringBefore('?').endsWith(".html", true) -> html(body)
                    type.contains("vtt") || type.contains("srt") || url.substringBefore('?').endsWith(".vtt", true) ||
                        url.substringBefore('?').endsWith(".srt", true) -> captions(body)
                    body.trimStart().startsWith("{") -> json(body)
                    "-->" in body -> captions(body)
                    else -> html(body)
                }
            }
            val cues = result.getOrNull().orEmpty()
            if (cues.isNotEmpty()) return cues
            lastError = result.exceptionOrNull() ?: lastError
        }
        if (lastError != null) throw lastError
        return emptyList()
    }

    private fun json(body: String): List<PodcastCue> =
        JSONObject(body).getJSONArray("segments").objects().mapNotNull {
            val start = seconds(it.optDouble("startTime")) ?: return@mapNotNull null
            val line = podcastText(it.optString("body").ifBlank { it.optString("text") })
            if (line.isBlank()) null else PodcastCue(start, seconds(it.optDouble("endTime")), line)
        }.sortedBy { it.startMs }

    private fun captions(body: String): List<PodcastCue> {
        val blocks = body.removePrefix("\uFEFF").replace("\r\n", "\n").replace('\r', '\n')
            .split(Regex("\n[ \t]*\n"))
        return blocks.mapNotNull { block ->
            val lines = block.lines()
            val time = lines.indexOfFirst { "-->" in it }
            if (time < 0 || lines.first().startsWith("NOTE")) return@mapNotNull null
            val start = podcastTime(lines[time].substringBefore("-->")) ?: return@mapNotNull null
            val end = podcastTime(lines[time].substringAfter("-->").trim().substringBefore(' '))
            val text = podcastText(lines.drop(time + 1).joinToString(" "))
            if (text.isBlank()) null else PodcastCue(start, end, text)
        }.sortedBy { it.startMs }
    }

    private fun html(body: String): List<PodcastCue> {
        val document = Jsoup.parse(body)
        document.select("script, style, nav, header, footer").remove()
        val timed = document.select("[data-start], [data-start-time], [data-timestamp]").mapNotNull {
            val raw = it.attr("data-start").ifBlank { it.attr("data-start-time") }.ifBlank { it.attr("data-timestamp") }
            val start = podcastTime(raw) ?: return@mapNotNull null
            val text = it.text()
            if (text.isBlank()) null else PodcastCue(start, podcastTime(it.attr("data-end")), text)
        }.sortedBy { it.startMs }
        if (timed.isNotEmpty()) return timed
        val paragraphs = document.select("p, li").map { it.text() }.ifEmpty { listOf(document.body().text()) }
        return paragraphs.filter(String::isNotBlank).map { PodcastCue(null, null, it) }
    }

    private fun seconds(value: Double): Long? =
        value.takeIf { it.isFinite() && it >= 0 }?.let { (it * 1000).toLong() }
}

internal object PodcastOpml {
    fun read(xml: String): List<String> {
        val root = podcastXml(xml)
        require(root.localName.equals("opml", ignoreCase = true))
        val outlines = root.getElementsByTagName("outline")
        return (0 until outlines.length).mapNotNull { index ->
            val outline = outlines.item(index) as? Element ?: return@mapNotNull null
            podcastLink(outline.attr("xmlUrl").ifBlank { outline.attr("xmlurl") })
        }.distinct()
    }

    fun write(shows: List<PodcastShow>): String = buildString {
        appendLine("<?xml version=\"1.0\" encoding=\"UTF-8\"?>")
        appendLine("<opml version=\"2.0\"><head><title>Dezzy</title></head><body>")
        for (show in shows) {
            appendLine("  <outline type=\"rss\" text=\"${escape(show.title)}\" xmlUrl=\"${escape(show.feed)}\" />")
        }
        appendLine("</body></opml>")
    }

    private fun escape(text: String): String = text.replace("&", "&amp;").replace("<", "&lt;")
        .replace(">", "&gt;").replace("\"", "&quot;")
}
