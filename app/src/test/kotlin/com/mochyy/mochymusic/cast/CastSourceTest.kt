package com.mochyy.mochymusic.cast

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CastSourceTest {
    private fun decide(id: String?, uri: String? = null, downloaded: Boolean = false, cached: Boolean = false, video: Boolean = false, film: Boolean = false) =
        CastSource.decide(CastSourceInput(id, uri, "T", "A", "http://art/x.jpg", downloaded, cached, video, film))

    @Test fun youtubeSong() {
        val s = decide("dQw4w9WgXcQ")
        assertTrue(s is CastSource.Song)
        assertEquals("cancion", s.tvType)
        assertEquals("BUFFERED", s.streamType)
        assertFalse(s.live)
    }

    @Test fun localFiles() {
        assertTrue(decide("LOCAL_1234") is CastSource.LocalFile)
        assertTrue(decide("x", "content://media/external/audio/1") is CastSource.LocalFile)
        assertTrue(decide("x", "file:///sdcard/a.mp3") is CastSource.LocalFile)
        assertTrue(decide("x", "/storage/emulated/0/a.mp3") is CastSource.LocalFile)
        assertTrue(decide("x", "//cdn.example/a.mp3") !is CastSource.LocalFile)
        assertTrue(decide("LOCAL_1").readsFromPhone)
    }

    @Test fun cachedAndDownloaded() {
        assertTrue(decide("abc", downloaded = true) is CastSource.CachedSong)
        assertTrue(decide("abc", cached = true) is CastSource.CachedSong)
        // a local file that is also marked downloaded stays a local file
        assertTrue(decide("LOCAL_9", downloaded = true) is CastSource.LocalFile)
    }

    @Test fun radioPodcastAudiobook() {
        val r = decide("radio:abc")
        assertTrue(r is CastSource.Radio)
        assertTrue(r.live)
        assertEquals("LIVE", r.streamType)
        assertEquals("radio", r.tvType)
        assertTrue(decide("podcast:feed|1") is CastSource.Podcast)
        assertEquals("libro", decide("AB_ia_123").tvType)
        // a local audiobook keeps its kind even with a file uri
        assertTrue(decide("AB_local_1", "content://x/1") is CastSource.Audiobook)
    }

    @Test fun videoAndFilm() {
        assertTrue(decide("vid", video = true) is CastSource.Video)
        assertTrue(decide("LOCAL_v", "content://x", video = true) is CastSource.Video)
        assertTrue(decide("m1", film = true) is CastSource.Film)
        assertEquals("peli", decide("m1", film = true).tvType)
        assertTrue(decide("m1", video = true, film = true) is CastSource.Film)
    }

    @Test fun playbackRateIsAlwaysSent() {
        assertEquals(1.0, decide("song").playbackRate(1.5f), 0.0)
        assertEquals(1.0, decide("radio:x").playbackRate(1.5f), 0.0)
        assertEquals(1.0, decide("v", video = true).playbackRate(2f), 0.0)
        assertEquals(1.0, decide("m", film = true).playbackRate(2f), 0.0)
        assertEquals(1.5, decide("AB_x").playbackRate(1.5f), 0.0)
        assertEquals(1.25, decide("podcast:x").playbackRate(1.25f), 0.0)
        assertEquals(1.0, decide("AB_x").playbackRate(Float.NaN), 0.0)
        assertEquals(3.0, decide("AB_x").playbackRate(99f), 0.0)
        assertEquals(0.5, decide("AB_x").playbackRate(-4f), 0.0)
    }

    @Test fun hostileInputNeverThrows() {
        val s = decide(null, "   ")
        assertTrue(s is CastSource.Song)
        assertEquals("", s.info.mediaId)
        assertEquals(null, s.info.uri)
        val big = "x".repeat(100_000)
        assertEquals(100_000, CastSource.decide(CastSourceInput(big, title = big)).info.title.length)
    }

    @Test fun metadataFromInput() {
        val s = decide("radio:1")
        assertEquals("T", s.info.title)
        assertEquals("A", s.info.artist)
        assertEquals("http://art/x.jpg", s.info.artworkUri)
    }
}
