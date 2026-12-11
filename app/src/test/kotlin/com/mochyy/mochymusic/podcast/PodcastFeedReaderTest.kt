package com.mochyy.mochymusic.podcast

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class PodcastFeedReaderTest {
    private val subscription = "https://example.net/show/rss.xml"

    private fun fixture(name: String): String = requireNotNull(javaClass.getResourceAsStream("/podcasts/$name"))
        .bufferedReader(Charsets.UTF_8).use { it.readText() }

    @Test
    fun readsItunesFieldsFromLegacyNamespaceAndPrefersPlayableEntries() {
        val source = fixture("itunes.xml")
        val parsed = PodcastFeedReader.read(source, subscription, "https://cdn.example.net/podcasts/feed.xml")
        assertEquals("Un taller al día", parsed.show.title)
        assertEquals("Equipo del taller", parsed.show.author)
        assertEquals("Notas de trabajo.", parsed.show.description)
        assertEquals("Education", parsed.show.category)
        assertEquals("https://example.org/cover.jpg", parsed.show.image)
        assertEquals(listOf("La cinta métrica", "Un martillo"), parsed.episodes.map { it.title })
        assertEquals(listOf(1_800_000L, 3_723_000L), parsed.episodes.map { it.durationMs })
        assertEquals("https://cdn.example.net/podcasts/sounds/ep1.mp3", parsed.episodes.last().audio)
        val moved = PodcastFeedReader.read(source, subscription, "https://other.example.net/feed.xml")
        assertEquals(parsed.episodes.map { it.id }, moved.episodes.map { it.id })
    }

    @Test
    fun keepsChapterAndTranscriptLinksAndOrdersInlinePodloveChapters() {
        val parsed = PodcastFeedReader.read(fixture("chapters-and-transcript.xml"), subscription)
        val episode = parsed.episodes.single()
        assertEquals("https://example.net/show/parts/chapters.json", episode.chapterUrl)
        assertEquals(listOf(0L, 192_500L), episode.chapters.map { it.timeMs })
        assertEquals(listOf("Introducción", "Rocas"), episode.chapters.map { it.title })
        assertEquals("https://example.net/rock.jpg", episode.chapters.last().image)
        assertEquals(listOf("es", "en"), episode.transcripts.map { it.language })
        assertEquals("https://example.net/transcripts/walk.vtt", episode.transcripts.first().url)
        assertEquals("text/html", episode.transcripts.last().type)
    }

    @Test
    fun resolvesAtomEnclosuresAndNestedXmlBase() {
        val parsed = PodcastFeedReader.read(fixture("atom.xml"), subscription)
        val episode = parsed.episodes.single()
        assertEquals("Estudio Jardín", parsed.show.author)
        assertEquals("https://example.com/new/cover.png", parsed.show.image)
        assertEquals("https://example.com/audio/pinos.m4a", episode.audio)
        assertEquals("Identificación de pinos.", episode.description)
        assertEquals(Instant.parse("2026-12-10T22:00:00Z").toEpochMilli(), episode.published)
        assertNotNull(episode.image)
        assertTrue(episode.transcripts.isEmpty())
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsFeedDocumentTypes() {
        PodcastFeedReader.read("<!DOCTYPE rss [<!ENTITY sample 'Local test'>]><rss><channel><title>&sample;</title></channel></rss>",
            subscription)
    }
}
