package com.mochyy.mochymusic.cast

import com.mochyy.mochymusic.module.catalog.BackendVideoFormat
import com.mochyy.mochymusic.module.catalog.BackendVideoStreams
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer

class CastDeviceFormatTest {
    @Test
    fun `device format profiles keep Roku, Chromecast, and DLNA rules separated and accurate`() {
        val cc = CastDeviceFormat.profileFor(CastDeviceKind.CHROMECAST)
        assertEquals(1920, cc.maxWidth)
        assertEquals(1080, cc.maxHeight)
        assertEquals(30.5, cc.maxFps, 0.01)
        assertTrue(cc.allowMuxedFmp4)
        assertFalse(cc.allowFmp4SplitAudio)
        assertFalse(cc.useRokuHls)
        assertTrue(cc.supportsFilmDash)
        assertEquals(YouTubeCastMode.DASH_TWO_TRACK, cc.youTubeMode)
        assertEquals(LocalSegmentFormat.FMP4, cc.localConvertedSegmentFormat)
        assertTrue(cc.preferDashTwoTrackYouTube)
        assertTrue(cc.allowLiveDash)
        assertNull(cc.trimLiveHlsWindow)
        assertTrue(cc.supportsVolumeControl)
        assertFalse(cc.remuxAudioMp4)

        val roku = CastDeviceFormat.profileFor(CastDeviceKind.ROKU, RokuProtocol.Capabilities(vp9 = false, ac3 = false, eac3 = false))
        assertEquals(1280, roku.maxWidth)
        assertEquals(720, roku.maxHeight)
        assertEquals(60.5, roku.maxFps, 0.01)
        assertFalse(roku.allowMuxedFmp4)
        assertTrue(roku.allowFmp4SplitAudio)
        assertTrue(roku.useRokuHls)
        assertFalse(roku.supportsFilmDash)
        assertEquals(YouTubeCastMode.HLS_SPLIT_AUDIO, roku.youTubeMode)
        assertEquals(LocalSegmentFormat.TS, roku.localConvertedSegmentFormat)
        assertFalse(roku.preferDashTwoTrackYouTube)
        assertFalse(roku.allowLiveDash)
        assertEquals(8, roku.trimLiveHlsWindow)
        assertFalse(roku.allowVp9Webm)
        assertFalse(roku.supportsVolumeControl)
        assertFalse(roku.allowAc3)
        assertTrue(roku.remuxAudioMp4)

        val dlna = CastDeviceFormat.profileFor(CastDeviceKind.DLNA)
        assertFalse(dlna.supportsTvScreens)
        assertFalse(dlna.useRokuHls)
        assertTrue(dlna.allowMuxedFmp4)
        assertTrue(dlna.supportsFilmDash)
        assertTrue(dlna.allowLiveDash)
        assertTrue(dlna.remuxAudioMp4)
        assertEquals(YouTubeCastMode.MUXED_MP4, dlna.youTubeMode)
        assertEquals(30.5, dlna.maxFps, 0.01)

        val rokuWithAc3 = CastDeviceFormat.profileFor(CastDeviceKind.ROKU, RokuProtocol.Capabilities(vp9 = true, ac3 = true, eac3 = true))
        assertTrue(rokuWithAc3.allowVp9Webm)
        assertTrue(rokuWithAc3.allowAc3)
        assertTrue(rokuWithAc3.allowEac3)
    }

    @Test
    fun `local video command and playlist emit MPEG-TS chunks for Roku and keep fMP4 for Chromecast`() {
        val video = LocalVideoRules.Video(codec = "hevc", width = 1920, height = 1080, fps = 30.0, pixelFormat = "yuv420p", hdr = false)
        val audio = LocalAudioFixture.aacStereo
        val timeline = LocalVideoTimeline(12_000L)

        val rokuLevels = LocalVideoRules.levels(video, maxShortSide = 720, maxLongSide = 1280)
        assertFalse(rokuLevels.contains(LocalVideoRules.Level.HD1080))
        assertTrue(rokuLevels.contains(LocalVideoRules.Level.HD720))

        val ccLevels = LocalVideoRules.levels(video)
        assertTrue(ccLevels.contains(LocalVideoRules.Level.HD1080))

        val tsPlaylist = String(timeline.playlist(LocalSegmentFormat.TS), Charsets.UTF_8)
        assertTrue(tsPlaylist.contains("seg0.ts"))
        assertFalse(tsPlaylist.contains("EXT-X-MAP"))

        val fmp4Playlist = String(timeline.playlist(LocalSegmentFormat.FMP4), Charsets.UTF_8)
        assertTrue(fmp4Playlist.contains("EXT-X-MAP:URI=\"init.mp4\""))
        assertTrue(fmp4Playlist.contains("seg0.m4s"))

        val tsArgs =
            LocalVideoCommand.arguments(
                input = "/tmp/film.mkv",
                video = video,
                videoIndex = 0,
                audio = audio,
                plan = LocalVideoRules.Plan.VIDEO,
                level = LocalVideoRules.Level.HD720,
                backend = VideoBackend.SOFTWARE,
                startMs = 4_000L,
                durationMs = 4_000L,
                output = "/tmp/seg1.ts",
                segmentFormat = LocalSegmentFormat.TS,
            )
        assertTrue(tsArgs.contains("-f"))
        val formatFlagIdx = tsArgs.lastIndexOf("-f")
        assertEquals("mpegts", tsArgs[formatFlagIdx + 1])
        assertTrue(tsArgs.contains("-output_ts_offset"))
    }

    @Test
    fun `live HLS trim keeps last 8 segments and preserves sequence numbers and active keys`() {
        val vod =
            """
            #EXTM3U
            #EXT-X-VERSION:3
            #EXT-X-TARGETDURATION:4
            #EXT-X-MEDIA-SEQUENCE:0
            ${(0 until 12).joinToString("\n") { "#EXTINF:4.0,\nseg$it.ts" }}
            #EXT-X-ENDLIST
            """.trimIndent()
        assertFalse(CastDeviceFormat.isHlsLivePlaylist(vod))
        assertEquals(vod, CastDeviceFormat.trimLiveHlsPlaylist(vod, 8))

        val live =
            """
            #EXTM3U
            #EXT-X-VERSION:3
            #EXT-X-TARGETDURATION:6
            #EXT-X-MEDIA-SEQUENCE:100
            #EXT-X-DISCONTINUITY-SEQUENCE:2
            #EXT-X-KEY:METHOD=AES-128,URI="https://example.com/key1"
            #EXTINF:6.0,
            seg100.ts
            #EXT-X-DISCONTINUITY
            #EXTINF:6.0,
            seg101.ts
            #EXTINF:6.0,
            seg102.ts
            #EXTINF:6.0,
            seg103.ts
            #EXT-X-KEY:METHOD=AES-128,URI="https://example.com/key2"
            #EXTINF:6.0,
            seg104.ts
            #EXTINF:6.0,
            seg105.ts
            #EXTINF:6.0,
            seg106.ts
            #EXTINF:6.0,
            seg107.ts
            #EXTINF:6.0,
            seg108.ts
            #EXTINF:6.0,
            seg109.ts
            #EXTINF:6.0,
            seg110.ts
            #EXTINF:6.0,
            seg111.ts
            """.trimIndent()
        assertTrue(CastDeviceFormat.isHlsLivePlaylist(live))
        val trimmed = CastDeviceFormat.trimLiveHlsPlaylist(live, 8)
        assertTrue(trimmed.contains("#EXT-X-MEDIA-SEQUENCE:104"))
        assertTrue(trimmed.contains("#EXT-X-DISCONTINUITY-SEQUENCE:3"))
        assertTrue(trimmed.contains("""#EXT-X-KEY:METHOD=AES-128,URI="https://example.com/key2""""))
        assertFalse(trimmed.contains("seg103.ts"))
        assertTrue(trimmed.contains("seg104.ts"))
        assertTrue(trimmed.contains("seg111.ts"))
    }

    @Test
    fun `stripTsLeadingBytes skips dirty header bytes before 0x47 sync`() {
        val junk = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x00, 0x01)
        val ts = ByteArray(188 * 6)
        for (pkt in 0 until 6) {
            ts[pkt * 188] = 0x47
            ts[pkt * 188 + 3] = 0x10
        }
        val combined = junk + ts
        val stripped = CastDeviceFormat.stripTsLeadingBytes(combined)
        assertNotNull(stripped)
        assertEquals(ts.size, stripped!!.size)
        assertEquals(0x47.toByte(), stripped[0])
    }

    @Test
    fun `pickYouTubeMp4Format caps Roku to 720p while Chromecast formats include 1080p`() {
        val f1080 = BackendVideoFormat("https://v/1080", 137, "video/mp4; codecs=\"avc1.640028, mp4a.40.2\"", 1920, 1080, bitrate = 2_000_000)
        val f720 = BackendVideoFormat("https://v/720", 22, "video/mp4; codecs=\"avc1.64001F, mp4a.40.2\"", 1280, 720, bitrate = 1_000_000)
        val roku = CastDeviceFormat.profileFor(CastDeviceKind.ROKU)
        val picked = CastDeviceFormat.pickYouTubeMp4Format(listOf(f1080, f720), roku)
        assertEquals(720, picked?.height)
    }

    @Test
    fun `tvLyrics includes tinyCoverUrl as fondo field when provided`() {
        val msg = TvLyrics.songMessage(TvLyrics.Song("id", "Song", "Artist", 10_000L, "http://ip/c.jpg", tinyCoverUrl = "http://ip/tiny.jpg"))
        assertTrue(msg.contains(""""fondo":"http://ip/tiny.jpg""""))
    }

    @Test
    fun `TvVideo picks 720p60 for Roku while keeping Chromecast at 1080p30`() {
        val f720p60 = BackendVideoFormat(
            url = "https://v/298", itag = 298, mimeType = "video/mp4; codecs=\"avc1.4d4020\"",
            width = 1280, height = 720, bitrate = 2_500_000, fps = 60, durationMs = 120_000L,
            initRangeStart = 0, initRangeEnd = 700, indexRangeStart = 701, indexRangeEnd = 900,
        )
        val f1080p30 = BackendVideoFormat(
            url = "https://v/137", itag = 137, mimeType = "video/mp4; codecs=\"avc1.640028\"",
            width = 1920, height = 1080, bitrate = 4_000_000, fps = 30, durationMs = 120_000L,
            initRangeStart = 0, initRangeEnd = 700, indexRangeStart = 701, indexRangeEnd = 900,
        )
        val aac = BackendVideoFormat(
            url = "https://a/140", itag = 140, mimeType = "audio/mp4; codecs=\"mp4a.40.2\"",
            width = 0, height = 0, bitrate = 128_000, isAudioOnly = true, durationMs = 120_000L,
            initRangeStart = 0, initRangeEnd = 500, indexRangeStart = 501, indexRangeEnd = 700,
        )
        val streams = BackendVideoStreams(videoId = "v1", formats = listOf(f720p60, f1080p30), audioFormat = aac, headers = emptyMap(), expiresInSeconds = 3600)

        val cc = CastDeviceFormat.profileFor(CastDeviceKind.CHROMECAST)
        val ccPick = TvVideo.choose(streams, cc.maxWidth, cc.maxHeight, cc.maxFps.toInt())
        assertEquals(137, ccPick?.video?.itag)

        val roku = CastDeviceFormat.profileFor(CastDeviceKind.ROKU)
        val rokuPick = TvVideo.choose(streams, roku.maxWidth, roku.maxHeight, roku.maxFps.toInt())
        assertEquals(298, rokuPick?.video?.itag)
        assertEquals(60, rokuPick?.video?.fps)
    }

    @Test
    fun `sidx parser and Roku YouTube split HLS builder produce EXT-X-MEDIA audio and byterange fMP4`() {
        val sidxStart = 700L
        val boxSize = 32 + 2 * 12 // 56 bytes
        val bb = ByteBuffer.allocate(boxSize)
        bb.putInt(boxSize)
        bb.put(byteArrayOf('s'.code.toByte(), 'i'.code.toByte(), 'd'.code.toByte(), 'x'.code.toByte()))
        bb.put(0) // version
        bb.put(byteArrayOf(0, 0, 0)) // flags
        bb.putInt(1) // reference_ID
        bb.putInt(1000) // timescale = 1000 ticks/s
        bb.putInt(0) // earliest_presentation_time
        bb.putInt(20) // first_offset relative to byte right after sidx (700 + 56 + 20 = 776)
        bb.putShort(0) // reserved
        bb.putShort(2) // reference_count = 2
        // Entry 0: 5000 bytes, 5000 ticks (5.0 s)
        bb.putInt(5000)
        bb.putInt(5000)
        bb.putInt(0)
        // Entry 1: 4200 bytes, 4500 ticks (4.5 s)
        bb.putInt(4200)
        bb.putInt(4500)
        bb.putInt(0)

        val segs = CastDeviceFormat.parseSidxSegments(bb.array(), sidxStart)!!
        assertEquals(2, segs.size)
        assertEquals(776L, segs[0].offset)
        assertEquals(5000, segs[0].size)
        assertEquals(5.0, segs[0].durationSec, 0.001)
        assertEquals(5776L, segs[1].offset)
        assertEquals(4200, segs[1].size)

        val playlists = CastDeviceFormat.buildYouTubeRokuPlaylists(
            videoUrl = "http://192.168.1.2:8080/media/vid.mp4",
            videoInit = 0L..699L,
            videoCodecs = "avc1.4d4020",
            width = 1280,
            height = 720,
            fps = 60,
            videoBitrate = 2_500_000,
            videoSegments = segs,
            audioUrl = "http://192.168.1.2:8080/media/aud.m4a",
            audioInit = 0L..499L,
            audioCodecs = "mp4a.40.2",
            audioBitrate = 128_000,
            audioSegments = segs,
        )!!
        assertTrue(playlists.master.contains("""#EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="aud""""))
        assertTrue(playlists.master.contains("""URI="audio.m3u8""""))
        assertTrue(playlists.master.contains("RESOLUTION=1280x720,FRAME-RATE=60"))
        assertTrue(playlists.video.contains("""#EXT-X-MAP:URI="http://192.168.1.2:8080/media/vid.mp4",BYTERANGE="700@0""""))
        assertTrue(playlists.video.contains("#EXT-X-BYTERANGE:5000@776"))
        assertTrue(playlists.audio.contains("""#EXT-X-MAP:URI="http://192.168.1.2:8080/media/aud.m4a",BYTERANGE="500@0""""))
    }

    private object LocalAudioFixture {
        val aacStereo = LocalVideoRules.Audio(index = 1, codec = "aac", channels = 2, language = "und")
    }
}
