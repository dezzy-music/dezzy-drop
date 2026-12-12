package com.mochyy.mochymusic.modules.web

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SectionFormatsTest {
    private fun fixture(name: String): ByteArray =
        requireNotNull(javaClass.getResourceAsStream("/modules/$name")).use { it.readBytes() }

    @Test
    fun readsRadioPodcastAndBookAnswers() {
        assertEquals("radio-test", readSectionRadio(fixture("section-radio.json")).single().id)
        assertEquals("https://audio.example.org/show.xml", readSectionPodcasts(fixture("section-podcasts.json")).single().feed)
        val book = readSectionBooks(fixture("section-audiobooks.json")).single()
        assertEquals("book-test", book.id)
        assertEquals(62_000L, book.chapters.single().durationMs)
        assertNull(readSectionBook(fixture("section-audiobook.json"), "wrong-id"))
        assertEquals(book.chapters, readSectionBook(fixture("section-audiobook.json"), book.id)?.chapters)
    }

    @Test
    fun keepsEndpointOnModuleAndRejectsUnsafeOrOversizedData() {
        val base = "https://audio.example.org/dezzy"
        assertEquals("$base/radio/search?q=rock", sectionEndpoint(base, "radio", "search", mapOf("q" to "rock")))
        assertNull(sectionEndpoint(base, "audiobooks", "https://elsewhere.example/book", emptyMap()))
        assertNull(sectionMedia("https://127.0.0.1/file"))
        assertNull(sectionMedia("https://user@audio.example.org/file"))
        assertTrue(readSectionRadio(ByteArray(SectionResponseLimit + 1)).isEmpty())
    }
}
