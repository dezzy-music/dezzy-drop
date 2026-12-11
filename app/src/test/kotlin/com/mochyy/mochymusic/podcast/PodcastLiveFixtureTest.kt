package com.mochyy.mochymusic.podcast

import androidx.media3.common.Metadata
import androidx.media3.extractor.metadata.id3.ChapterFrame
import androidx.media3.extractor.metadata.id3.Id3Frame
import androidx.media3.extractor.metadata.id3.TextInformationFrame
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class PodcastLiveFixtureTest {
    private fun fixture(name: String): String =
        requireNotNull(javaClass.getResourceAsStream("/podcasts/$name"))
            .bufferedReader(Charsets.UTF_8).use { it.readText() }

    @Test
    fun readsPublicationDateDurationAudioAndChapterLinkFromChangelog() {
        val feed = PodcastFeedReader.read(fixture("changelog-live.xml"), "https://changelog.com/podcast/feed")
        val episode = feed.episodes.first()
        assertEquals("The Changelog: Software Development, Open Source", feed.show.title)
        assertEquals("My wife made me build this (Interview)", episode.title)
        assertEquals(Instant.parse("2026-12-03T20:00:00Z").toEpochMilli(), episode.published)
        assertEquals(8_379_000L, episode.durationMs)
        assertTrue(episode.audio.startsWith("https://op3.dev/"))
        assertEquals("https://changelog.com/podcast/694/chapters", episode.chapterUrl)
        assertEquals(2, feed.episodes.size)
    }

    @Test
    fun readsSpanishTranscriptLinksAndDecodesARealCaption() {
        val url = "https://www.spreaker.com/show/621061/episodes/feed"
        val episode = PodcastFeedReader.read(fixture("historia-mx-live.xml"), url).episodes.first()
        assertEquals(3_907_000L, episode.durationMs)
        assertEquals(listOf("application/x-subrip", "text/plain", "text/vtt"), episode.transcripts.map { it.type })
        assertTrue(episode.transcripts.all { it.language == "es" && it.url.startsWith("https://transcription.spreaker.com/") })

        // Exercise the production caption reader directly so the local test needs no HTTP server.
        val captions = PodcastExtras::class.java.getDeclaredMethod("captions", String::class.java)
        captions.isAccessible = true
        val cues = captions.invoke(PodcastExtras, fixture("acquired-transcript-live.vtt")) as List<*>
        assertEquals(PodcastCue(110L, 7_300L, "Today we cover the number"), cues.single())
    }

    @Test
    fun keepsDistinctId3ChapterStartTimesInChronologicalOrder() {
        val chapters = Json.parseToJsonElement(fixture("changelog-chapters-live.json")).jsonObject
            .getValue("chapters").jsonArray.map { it.jsonObject }
        // Use the real chapter names and times to build the entries delivered by Media3.
        val entries = chapters.mapIndexed { index, chapter ->
            val start = (chapter.getValue("startTime").jsonPrimitive.long * 1000).toInt()
            val title = chapter.getValue("title").jsonPrimitive.content
            ChapterFrame(
                "chapter-$index", start, start + 1_000, -1L, -1L,
                arrayOf<Id3Frame>(TextInformationFrame("TIT2", null, listOf(title))),
            )
        }
        val unordered = entries.reversed() + entries.first()
        val decoded = embeddedPodcastChapters(listOf(Metadata(unordered)))
        assertEquals(listOf(0L, 65_000L, 299_000L), decoded.map { it.timeMs })
        assertEquals(listOf("Welcome to The Changelog", "Sponsor: ClickHouse Observability", "John is back!"),
            decoded.map { it.title })
    }

    @Test
    fun preservesOrderAndFeedUrlsWhenExportingAnImportedOpml() {
        val feeds = PodcastOpml.read(fixture("subscriptions-live.opml"))
        assertEquals(4, feeds.size)
        assertEquals("https://changelog.com/podcast/feed", feeds.first())
        val shows = feeds.mapIndexed { index, url -> PodcastShow("show-$index", url, "Show & \"$index\"") }
        val exported = PodcastOpml.write(shows)
        assertTrue(exported.contains("Show &amp; &quot;0&quot;"))
        assertEquals(feeds, PodcastOpml.read(exported))
    }
}
