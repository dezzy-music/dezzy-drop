package com.mochyy.mochymusic.audiobook

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AudiobookTest {
    private fun fixture(): Audiobook = requireNotNull(javaClass.getResourceAsStream("/audiobooks/archive-metadata.json"))
        .bufferedReader(Charsets.UTF_8).use { readArchiveMetadata(it.readText(), "fixture_audio") }

    @Test
    fun archiveMetadataChoosesOneAudioPerChapterAndSortsNumerically() {
        val book = fixture()
        assertEquals("https://archive.org/services/img/fixture_audio", book.coverUrl)
        assertEquals("Alicia Torres, Rafael Ríos", book.author)
        assertEquals("Un ejemplo & tres capítulos.", book.description)
        assertEquals(listOf(0, 1, 2), book.chapters.map { it.index })
        assertEquals(listOf("book1.ogg", "book2_64kb.mp3", "book10.mp3"),
            book.chapters.map { it.audioUrl.substringAfterLast('/') })
        assertEquals(listOf(60_000L, 120_500L, 181_250L), book.chapters.map { it.durationMs })
        assertEquals(361_750L, book.totalDurationMs)
        assertEquals(4.5, requireNotNull(book.rating), 0.001)
    }

    @Test
    fun migrationFindsTheSameSavedChapterWhenArchiveSortChangesItsIndex() {
        val old = Audiobook(id = "ia_fixture_audio", title = "A saved book", author = "Author",
            chapters = listOf(
                AudiobookChapter("old-ten", 0, "Chapter ten", "https://archive.org/download/fixture_audio/book10.ogg", 181_250L),
                AudiobookChapter("old-two", 1, "Chapter two", "https://archive.org/download/fixture_audio/vol/book2_vbr.mp3", 120_500L),
            ))
        val saved = AudiobookProgress(old.id, chapterIndex = 0, positionMs = 79_123L, speed = 1.25f)
        val migrated = mergeArchiveAudiobook(old, fixture(), saved)
        assertEquals(old.id, migrated.id)
        assertEquals("book10.mp3", migrated.chapters[2].audioUrl.substringAfterLast('/'))
        assertEquals(2, saved.chapterIn(migrated))
        assertEquals(0, requireNotNull(migrated.chapters[2].legacyIndex))
        assertEquals(79_123L, saved.positionMs)
    }

    @Test
    fun olderProgressAndImportedAudioCanStillBeRead() {
        val json = Json { ignoreUnknownKeys = true }
        val progress = json.decodeFromString<AudiobookProgress>(
            """{"bookId":"local_example","chapterIndex":2,"positionMs":760123,"speed":1.25,"approxBannerShown":true}""",
        )
        val book = json.decodeFromString<Audiobook>(
            """{"id":"local_example","title":"Example","author":"","narrator":"","source":"LOCAL_EPUB",
                "chapters":[{"id":"chapter","index":0,"title":"Chapter","audioUrl":"file:///private/chapter.mp3","durationMs":900000,
                "sentences":[{"text":"Old reader data"}]}],"syncType":"EXACT_SMIL"}""",
        )
        assertEquals(760_123L, progress.positionMs)
        assertEquals(1.25f, progress.speed, 0.001f)
        assertFalse(progress.finished)
        assertEquals("file:///private/chapter.mp3", book.chapters.single().audioUrl)
        assertTrue(book.archiveIdentifier == null)
    }
}
