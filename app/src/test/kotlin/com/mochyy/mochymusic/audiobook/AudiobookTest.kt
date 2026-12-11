package com.mochyy.mochymusic.audiobook

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.nio.file.Files

class AudiobookTest {

    @Test
    fun parseSmilXml_parsesSentencesAndTimings() {
        val smil = """
            <?xml version="1.0" encoding="utf-8"?>
            <smil xmlns="http://www.w3.org/ns/SMIL" xmlns:epub="http://www.idpf.org/2007/ops" version="3.0">
              <body>
                <seq id="ch1" epub:textref="chapter1.xhtml">
                  <par id="par1">
                    <text src="chapter1.xhtml#s1"/>
                    <audio src="audio/ch1.mp3" clipBegin="0:00:00.000" clipEnd="0:00:04.500"/>
                  </par>
                  <par id="par2">
                    <text src="chapter1.xhtml#s2"/>
                    <audio src="audio/ch1.mp3" clipBegin="4.5s" clipEnd="12.25s"/>
                  </par>
                  <par id="par3">
                    <text src="chapter1.xhtml#s3"/>
                    <audio src="audio/ch1.mp3" clipBegin="12250ms" clipEnd="0:01:23.500"/>
                  </par>
                </seq>
              </body>
            </smil>
        """.trimIndent()

        val entries = EpubSmilParser.parseSmilXml(ByteArrayInputStream(smil.toByteArray(Charsets.UTF_8)))
        assertEquals(3, entries.size)

        assertEquals("chapter1.xhtml", entries[0].textSrc)
        assertEquals("s1", entries[0].textFragmentId)
        assertEquals(0L, entries[0].clipBeginMs)
        assertEquals(4500L, entries[0].clipEndMs)

        assertEquals("s2", entries[1].textFragmentId)
        assertEquals(4500L, entries[1].clipBeginMs)
        assertEquals(12250L, entries[1].clipEndMs)

        assertEquals("s3", entries[2].textFragmentId)
        assertEquals(12250L, entries[2].clipBeginMs)
        assertEquals(83500L, entries[2].clipEndMs)
    }

    @Test
    fun distributeApproximateTimings_proportionalAndReanchor() {
        val raw = listOf(
            "Short." to 0,               // 6 chars
            "A much longer sentence." to 0, // 23 chars
            "Medium line." to 1,         // 12 chars
            "Final." to 1,               // 6 chars
        )
        val distributed = AudiobookSyncEngine.distributeApproximateTimings(
            rawSentences = raw,
            chapterDurationMs = 47_000L,
        )
        assertEquals(4, distributed.size)
        assertEquals(0L, distributed.first().startMs)
        assertEquals(47_000L, distributed.last().endMs)
        assertTrue(
            "Longer sentence should get more time than short sentence",
            (distributed[1].endMs - distributed[1].startMs) > (distributed[0].endMs - distributed[0].startMs)
        )

        // Re-anchor: user taps sentence 2 ("Medium line.") at 30_000 ms ("La voz va aquí")
        val reanchored = AudiobookSyncEngine.distributeApproximateTimings(
            rawSentences = raw,
            chapterDurationMs = 47_000L,
            anchorSentenceIndex = 2,
            anchorPositionMs = 30_000L,
        )
        assertEquals(0L, reanchored[0].startMs)
        assertEquals(30_000L, reanchored[1].endMs)
        assertEquals(30_000L, reanchored[2].startMs)
        assertEquals(47_000L, reanchored[3].endMs)
    }

    @Test
    fun findActiveSentenceIndex_selectsExpectedSentenceAtSecond() {
        val sentences = listOf(
            AudiobookSentence("s0", "First.", 0, 0L, 4_000L),
            AudiobookSentence("s1", "Second.", 0, 4_000L, 10_000L),
            AudiobookSentence("s2", "Third.", 1, 10_000L, 18_500L),
        )
        assertEquals(0, AudiobookSyncEngine.findActiveSentenceIndex(sentences, 0L))
        assertEquals(0, AudiobookSyncEngine.findActiveSentenceIndex(sentences, 2_500L))
        assertEquals(1, AudiobookSyncEngine.findActiveSentenceIndex(sentences, 4_000L))
        assertEquals(1, AudiobookSyncEngine.findActiveSentenceIndex(sentences, 9_999L))
        assertEquals(2, AudiobookSyncEngine.findActiveSentenceIndex(sentences, 12_000L))
        assertEquals(2, AudiobookSyncEngine.findActiveSentenceIndex(sentences, 25_000L))
    }

    @Test
    fun audiobookProgress_saveAndRestoreJson() {
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        val tempFile = Files.createTempFile("ab_progress_test", ".json").toFile()
        try {
            val saved = mapOf(
                "lv_123" to AudiobookProgress(
                    bookId = "lv_123",
                    chapterIndex = 6,
                    positionMs = 760_000L,
                    speed = 1.25f,
                    updatedAtMs = 1_700_000_000_000L,
                    approxBannerShown = true,
                )
            )
            tempFile.writeText(json.encodeToString(saved))

            val restored = json.decodeFromString<Map<String, AudiobookProgress>>(tempFile.readText())
            val prog = restored["lv_123"]!!
            assertEquals(6, prog.chapterIndex)
            assertEquals(760_000L, prog.positionMs)
            assertEquals(1.25f, prog.speed, 0.001f)
            assertTrue(prog.approxBannerShown)
        } finally {
            tempFile.delete()
        }
    }

    @Test
    fun gutenbergIdAndHeaderStripping_workOnRealUrlsAndTexts() {
        assertEquals(
            "1184",
            LibriVoxAndGutenbergClient.extractGutenbergId("https://www.gutenberg.org/etext/1184")
        )
        assertEquals(
            "2000",
            LibriVoxAndGutenbergClient.extractGutenbergId("http://www.gutenberg.org/ebooks/2000")
        )
        assertEquals(
            null,
            LibriVoxAndGutenbergClient.extractGutenbergId("https://es.wikisource.org/wiki/Don_Quijote")
        )

        val rawText = """
            The Project Gutenberg eBook of Don Quixote
            *** START OF THE PROJECT GUTENBERG EBOOK DON QUIXOTE ***
            En un lugar de la Mancha, de cuyo nombre no quiero acordarme.
            *** END OF THE PROJECT GUTENBERG EBOOK DON QUIXOTE ***
            End of Project Gutenberg license text.
        """.trimIndent()

        val stripped = LibriVoxAndGutenbergClient.stripGutenbergHeaderFooter(rawText)
        assertEquals("En un lugar de la Mancha, de cuyo nombre no quiero acordarme.", stripped)
    }
}
