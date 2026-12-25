package com.lagradost.cloudstream3.utils.downloader

import com.lagradost.cloudstream3.utils.M3u8Helper2
import com.lagradost.cloudstream3.utils.UnsupportedHlsEncryptionException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class DownloadManagerResumeTest {
    private fun meta(written: Long): VideoDownloadManager.DownloadMetaData =
        VideoDownloadManager.DownloadMetaData(
            id = 42,
            linkHash = 123,
            bytesDownloaded = written,
            bytesWritten = written,
            createNotificationCallback = {},
            isHLS = true,
        )

    @Test
    fun `early failure advances to next mirror with clean start`() = runBlocking {
        val status = meta(1024L * 1024L).failedStatus(IOException("early drop"))
        assertTrue(status is VideoDownloadManager.DownloadStatus.Failed)
        assertTrue(status.tryNext)
        assertFalse(status.success)

        val calls = mutableListOf<Pair<Int, Boolean>>()
        val prepared = mutableListOf<Int>()
        val outcome = VideoDownloadManager.runMirrorRetryLoop(
            linkCount = 2,
            initialIndex = null,
            onPrepareMirror = { prepared += it },
            downloadAttempt = { idx, tryResume ->
                calls += idx to tryResume
                if (idx == 0) status else VideoDownloadManager.DownloadStatus.Success
            },
        )

        assertTrue(outcome.completed)
        assertFalse(outcome.preserveResumePackage)
        assertEquals(listOf(0 to false, 0 to true, 1 to false), calls)
        assertEquals(listOf(0, 1), prepared)
    }

    @Test
    fun `partial failure at 90 percent retries same mirror with resume and never deletes for next mirror`() = runBlocking {
        val partialBytes = VideoDownloadManager.DOWNLOAD_PARTIAL_MIN_SIZE + 10_000_000L
        val status = meta(partialBytes).failedStatus(IOException("wifi drop at 90%"))
        assertTrue(status is VideoDownloadManager.DownloadStatus.PartialSuccess)
        assertTrue(status.retrySame)
        assertFalse(status.tryNext)
        assertFalse(status.success)

        val calls = mutableListOf<Pair<Int, Boolean>>()
        val outcome = VideoDownloadManager.runMirrorRetryLoop(
            linkCount = 3,
            initialIndex = null,
            onPrepareMirror = {},
            downloadAttempt = { idx, tryResume ->
                calls += idx to tryResume
                if (calls.size == 1) status else VideoDownloadManager.DownloadStatus.Success
            },
        )

        assertTrue(outcome.completed)
        assertFalse(outcome.preserveResumePackage)
        assertEquals(listOf(0 to false, 0 to true), calls)
    }

    @Test
    fun `network loss after 90 percent stays incomplete and preserves saved mirror and resume data`() = runBlocking {
        val partialBytes = VideoDownloadManager.DOWNLOAD_PARTIAL_MIN_SIZE + 25_000_000L
        val status = meta(partialBytes).failedStatus(IOException("network offline"))

        val calls = mutableListOf<Pair<Int, Boolean>>()
        val prepared = mutableListOf<Int>()
        val outcome = VideoDownloadManager.runMirrorRetryLoop(
            linkCount = 2,
            initialIndex = null,
            onPrepareMirror = { prepared += it },
            downloadAttempt = { idx, tryResume ->
                calls += idx to tryResume
                status
            },
        )

        assertFalse(outcome.completed)
        assertTrue(outcome.preserveResumePackage)
        assertTrue(outcome.finalStatus is VideoDownloadManager.DownloadStatus.PartialSuccess)
        assertEquals(listOf(0 to false, 0 to true), calls)
        assertEquals(listOf(0), prepared)
    }

    @Test
    fun `resuming later picks up exact saved mirror and handles server playlist fingerprint change`() = runBlocking {
        val fpOld = "fp_playlist_v1_abc123"
        val fpNew = "fp_playlist_v2_def456"
        val savedExtra = M3u8Helper2.encodeResumeExtra(writtenSegments = 90, fingerprint = fpOld)
        val parsed = M3u8Helper2.parseResumeExtra(savedExtra)!!
        assertEquals(90, parsed.writtenSegments)
        assertEquals(fpOld, parsed.fingerprint)
        assertFalse(parsed.fingerprint == fpNew)

        val legacyParsed = M3u8Helper2.parseResumeExtra("45")!!
        assertEquals(45, legacyParsed.writtenSegments)
        assertEquals(null, legacyParsed.fingerprint)

        val calls = mutableListOf<Pair<Int, Boolean>>()
        val outcome = VideoDownloadManager.runMirrorRetryLoop(
            linkCount = 3,
            initialIndex = 1,
            onPrepareMirror = {},
            downloadAttempt = { idx, tryResume ->
                calls += idx to tryResume
                VideoDownloadManager.DownloadStatus.Success
            },
        )

        assertTrue(outcome.completed)
        assertFalse(outcome.preserveResumePackage)
        assertEquals(listOf(1 to true), calls)
    }

    @Test
    fun `unsupported encryption preserves DRM error even with partial bytes`() = runBlocking {
        val partialBytes = VideoDownloadManager.DOWNLOAD_PARTIAL_MIN_SIZE + 5_000_000L
        val drmError = UnsupportedHlsEncryptionException("SAMPLE-AES")
        val status = meta(partialBytes).failedStatus(drmError)
        assertTrue(status is VideoDownloadManager.DownloadStatus.Failed)
        assertTrue((status as VideoDownloadManager.DownloadStatus.Failed).cause is UnsupportedHlsEncryptionException)

        val calls = mutableListOf<Pair<Int, Boolean>>()
        val outcome = VideoDownloadManager.runMirrorRetryLoop(
            linkCount = 1,
            initialIndex = null,
            onPrepareMirror = {},
            downloadAttempt = { idx, tryResume ->
                calls += idx to tryResume
                status
            },
        )

        assertFalse(outcome.completed)
        assertFalse(outcome.preserveResumePackage)
        assertTrue(VideoDownloadManager.failureCauseOf(outcome.finalStatus) is UnsupportedHlsEncryptionException)
        assertEquals(listOf(0 to false), calls)
    }
}
