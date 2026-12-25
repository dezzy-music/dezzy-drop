// Ported from Seal (github.com/JunkFood02/Seal), GPL-3.0, adapted for Dezzy.
package com.mochyy.mochymusic.downloader.seal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class SealOptionsTest {
    private val env = object : SealEnv {
        override val cookiesPath = "/priv/cookies.txt"
        override val archivePath = "/priv/archive.txt"
        override fun readArchive() = ""
        override fun writeConfig(suffix: String, content: String) = "/priv/config/$suffix"
    }
    private val info = VideoInfo(id = "abc", title = "Song", extractor = "youtube", extractorKey = "Youtube")
    private val base = DownloadPreferences.EMPTY

    private fun build(prefs: DownloadPreferences, playlistItem: Int = 0, playlistUrl: String = "", i: VideoInfo = info) =
        SealOptions.downloadArgs(i, playlistUrl, playlistItem, prefs, env, "/work/out", "/work/tmp")

    @Test fun audioUsesExtractAndConvertFormat() {
        val args = build(base.copy(extractAudio = true, convertAudio = true, audioConvertFormat = SEAL_CONVERT_MP3, embedMetadata = true))
        assertTrue(args.has("-x"))
        assertEquals(listOf("mp3"), args.values("--audio-format"))
        assertTrue(args.has("--embed-metadata"))
        assertTrue(args.has("--embed-thumbnail"))
        assertTrue(args.has("--no-playlist"))
        assertFalse(args.has("--embed-chapters"))
    }

    @Test fun videoWithExactFormatAndChapters() {
        val args = build(base.copy(formatIdString = "137+140", mergeAudioStream = true))
        assertEquals(listOf("137+140"), args.values("-f"))
        assertTrue(args.has("--audio-multistreams"))
        assertTrue(args.has("--embed-chapters"))
        assertFalse(args.has("-x"))
    }

    @Test fun playlistItemAddsPlaylistItems() {
        val args = build(base.copy(downloadPlaylist = true, extractAudio = true), playlistItem = 3, playlistUrl = "https://example.com/list")
        assertEquals(listOf("3"), args.values("--playlist-items"))
        assertFalse(args.has("--no-playlist"))
        assertTrue(args.values("--parse-metadata").any { it.contains("meta_track") })
    }

    @Test fun clipCutsSectionAndSkipsChapters() {
        val args = build(base.copy(videoClips = listOf(VideoClip(10, 65))))
        assertEquals(listOf("*10-65"), args.values("--download-sections"))
        assertFalse(args.has("--embed-chapters"))
        assertTrue(args.values("-o").last().contains("%(section_start)"))
    }

    @Test fun writesOnlyInsideTheWorkFolder() {
        val args = build(base)
        assertEquals(listOf("/work/out", "temp:/work/tmp"), args.values("-P"))
    }

    @Test fun cookiesGoThroughThePrivateFile() {
        val args = build(base.copy(cookies = true))
        assertEquals(listOf("/priv/cookies.txt"), args.values("--cookies"))
    }

    @Test fun archiveStopsRepeatedDownloads() {
        val repeated = object : SealEnv by env {
            override fun readArchive() = "youtube abc\n"
        }
        try {
            SealOptions.downloadArgs(info, "", 0, base.copy(useDownloadArchive = true), repeated, "/w", "/t")
            fail("should throw")
        } catch (_: SealArchiveException) {
        }
    }

    @Test fun commandKeepsUserTextOutOfArguments() {
        val args = SealOptions.commandArgs(CommandTemplate(1, "x", "--format best; rm -rf /"), base, env, "/w", "/t")
        assertEquals(listOf("/priv/config/template"), args.values("--config-locations"))
        assertFalse(args.flat().any { it.contains("rm -rf") })
    }

    @Test fun archiveComparesWholeLines() {
        val other = object : SealEnv by env {
            override fun readArchive() = "youtube abcdef\n"
        }
        SealOptions.downloadArgs(info, "", 0, base.copy(useDownloadArchive = true), other, "/w", "/t")
    }

    @Test fun aVideoWithoutCodecStaysAVideo() {
        val video = info.copy(vcodec = "none", formats = listOf(Format(formatId = "a", vcodec = "none"), Format(formatId = "b")))
        assertFalse(build(base, i = video).has("-x"))
        val sound = info.copy(vcodec = "none", formats = listOf(Format(formatId = "a", vcodec = "none")))
        assertTrue(build(base, i = sound).has("-x"))
    }

    @Test fun downloadsTryAgainAfterACut() {
        val args = build(base)
        assertEquals(listOf("10"), args.values("--retries"))
        assertEquals(2, args.values("--retry-sleep").size)
    }

    @Test fun whatWaitedComesBackWaiting() {
        val json = SealEngine.json
        val waiting = SealTask("https://a.com", SealTaskType.Thumbnail, base, queued = true)
        val saved = json.decodeFromString(SealTask.serializer(), json.encodeToString(SealTask.serializer(), waiting))
        assertEquals(waiting, saved)
        assertEquals(SealState.Queued, saved.restoredState())
        assertEquals(SealState.Canceled(null), saved.copy(queued = false).restoredState())
    }

    @Test fun retryAllSkipsWhatIsAlreadyDownloaded() {
        val task = SealTask("https://a.com", preferences = base)
        assertTrue(SealItem(task, SealState.Canceled(null)).canRetry)
        assertTrue(SealItem(task, SealState.Error(SealErrorKind.Network, "")).canRetry)
        assertFalse(SealItem(task, SealState.Error(SealErrorKind.Archive, "")).canRetry)
        assertFalse(SealItem(task, SealState.Queued).canRetry)
    }

    @Test fun progressIsLimited() {
        val throttle = SealThrottle(200)
        assertEquals(listOf(true, false, true, false), listOf(5L, 100L, 205L, 300L).map(throttle::allow))
    }

    @Test fun severalLinksAreFound() {
        assertEquals(listOf("https://a.com/1", "https://b.com/2"), SealUrls.findAll("https://a.com/1\nmira: https://b.com/2,"))
    }

    @Test fun youtubeIdsForThumbnails() {
        listOf("https://youtu.be/dQw4w9WgXcQ?t=3", "https://www.youtube.com/watch?list=x&v=dQw4w9WgXcQ", "https://youtube.com/shorts/dQw4w9WgXcQ")
            .forEach { assertEquals("dQw4w9WgXcQ", SealThumbnails.youtubeId(it)) }
        assertEquals(null, SealThumbnails.youtubeId("https://vimeo.com/123456"))
    }

    @Test fun onlyWebUrlsAreAccepted() {
        assertTrue(SealUrls.isWebUrl("https://youtu.be/abc"))
        assertFalse(SealUrls.isWebUrl("file:///sdcard/a.mp4"))
        assertFalse(SealUrls.isWebUrl("javascript:alert(1)"))
        assertEquals("https://a.com/x", SealUrls.first("mira esto https://a.com/x ahora"))
    }
}
