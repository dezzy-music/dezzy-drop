package com.mochyy.mochymusic.cast

import com.mochyy.mochymusic.module.catalog.BackendVideoFormat
import com.mochyy.mochymusic.module.catalog.BackendVideoStreams
import com.mochyy.mochymusic.ui.player.video.VideoDash
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TvVideoTest {
    private fun picture(
        itag: Int,
        height: Int,
        codec: String = "avc1.4d401f",
        fps: Int? = 30,
        ranges: Boolean = true,
    ) = BackendVideoFormat(
        url = "https://v/$itag", itag = itag, mimeType = "video/mp4; codecs=\"$codec\"",
        width = height * 16 / 9, height = height, fps = fps, bitrate = height * 1000, contentLength = 1_000_000L,
        initRangeStart = if (ranges) 0L else null, initRangeEnd = if (ranges) 740L else null,
        indexRangeStart = if (ranges) 741L else null, indexRangeEnd = if (ranges) 1500L else null,
        durationMs = 200_000L,
    )

    private fun sound(itag: Int, codec: String = "mp4a.40.2", bitrate: Int = 128_000) = BackendVideoFormat(
        url = "https://a/$itag", itag = itag, mimeType = "audio/mp4; codecs=\"$codec\"", width = 0, height = 0,
        bitrate = bitrate, contentLength = 500_000L, initRangeStart = 0L, initRangeEnd = 700L,
        indexRangeStart = 701L, indexRangeEnd = 900L, durationMs = 200_000L, isAudioOnly = true,
    )

    @Test
    fun picksTheBiggestH264PictureThatFitsAndAnAacSound() {
        val streams = BackendVideoStreams(
            videoId = "x",
            formats = listOf(picture(18, 360), picture(137, 1080), picture(299, 1080, fps = 60), picture(248, 1080, codec = "vp09.00.40.08"), picture(399, 1080, codec = "av01.0.08M.08")),
            audioFormat = sound(140),
        )
        val pick = TvVideo.choose(streams)!!
        assertEquals(137, pick.video.itag)
        assertEquals(140, pick.sound.itag)
        assertEquals(200_000L, pick.durationMs)
    }

    @Test
    fun rejectsEverythingTheTvCannotPlay() {
        val streams = BackendVideoStreams(
            videoId = "x",
            formats = listOf(picture(299, 1080, fps = 60), picture(248, 720, codec = "vp09.00.40.08"), picture(399, 720, codec = "av01.0.08M.08"), picture(22, 720, ranges = false), picture(138, 2160)),
            audioFormat = sound(140),
        )
        assertNull(TvVideo.choose(streams))
    }

    @Test
    fun needsAnAacSoundNotDolby() {
        val noAac = BackendVideoStreams("x", listOf(picture(137, 1080)), sound(380, codec = "ac-3"))
        assertNull(TvVideo.choose(noAac))
        val fromFormats = BackendVideoStreams("x", listOf(picture(137, 1080), sound(139, bitrate = 48_000), sound(140)), null)
        assertEquals(140, TvVideo.choose(fromFormats)?.sound?.itag)
    }

    @Test
    fun manifestHasTwoAdaptationSetsWithTheirRanges() {
        val pick = TvVideo.choose(BackendVideoStreams("x", listOf(picture(137, 1080)), sound(140)))!!
        val xml = VideoDash.twoTrackManifest(pick.video, "http://192.168.1.5:9000/v", pick.sound, "http://192.168.1.5:9000/a", pick.durationMs)!!
        assertEquals(2, Regex("<AdaptationSet ").findAll(xml).count())
        assertTrue(xml.contains("<BaseURL>http://192.168.1.5:9000/v</BaseURL>"))
        assertTrue(xml.contains("<BaseURL>http://192.168.1.5:9000/a</BaseURL>"))
        assertTrue(xml.contains("indexRange=\"741-1500\""))
        assertTrue(xml.contains("<Initialization range=\"0-740\"/>"))
        assertTrue(xml.contains("indexRange=\"701-900\""))
        assertTrue(xml.contains("contentType=\"audio\""))
        assertTrue(xml.contains("mediaPresentationDuration=\"PT200.000S\""))
    }

    @Test
    fun manifestRefusesAnEmptyDuration() {
        val pick = TvVideo.choose(BackendVideoStreams("x", listOf(picture(137, 1080)), sound(140)))!!
        assertNull(VideoDash.twoTrackManifest(pick.video, "u", pick.sound, "a", 0L))
    }
}
