package com.mochyy.mochymusic.cast

import com.mochyy.mochymusic.cast.FilmCastRules.Probe
import com.mochyy.mochymusic.cast.FilmCastRules.Reason
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FilmCastRulesTest {
    private fun probe(video: String? = "video/avc", w: Int = 1920, h: Int = 1080, fps: Double = 24.0, deep: Boolean = false, audio: String? = "audio/mp4a-latm") =
        Probe(video, w, h, fps, deep, audio, 1000L)

    @Test fun plainH264AacIsFine() = assertNull(FilmCastRules.verdict(probe()))

    @Test fun hevcAndFriendsAreHeldBack() {
        assertEquals(Reason.HEVC, FilmCastRules.verdict(probe(video = "video/hevc")))
        assertEquals(Reason.VP9_AV1, FilmCastRules.verdict(probe(video = "video/x-vnd.on2.vp9")))
        assertEquals(Reason.VP9_AV1, FilmCastRules.verdict(probe(video = "video/av01")))
    }

    @Test fun tooBigTooFastAndTenBit() {
        assertEquals(Reason.TOO_BIG, FilmCastRules.verdict(probe(w = 3840, h = 2160)))
        assertEquals(Reason.TOO_FAST, FilmCastRules.verdict(probe(fps = 60.0)))
        assertEquals(Reason.TEN_BIT, FilmCastRules.verdict(probe(deep = true)))
        assertNull(FilmCastRules.verdict(probe(w = 1080, h = 1920)))
    }

    @Test fun silentAudioIsCaughtBeforeSending() {
        assertEquals(Reason.UNSAFE_AUDIO, FilmCastRules.verdict(probe(audio = "audio/ac3")))
        assertEquals(Reason.UNSAFE_AUDIO, FilmCastRules.verdict(probe(audio = "audio/eac3")))
        assertEquals(Reason.UNSAFE_AUDIO, FilmCastRules.verdict(probe(audio = "audio/vnd.dts")))
        assertTrue(FilmCastRules.audioIsUnsafe("audio/ac3"))
        assertFalse(FilmCastRules.audioIsUnsafe("audio/mpeg"))
    }

    @Test fun headersGoOnlyToTheirOwnHost() {
        val h = mapOf("User-Agent" to "ua", "Referer" to "r", "Cookie" to "c", "Authorization" to "a")
        assertEquals(h, FilmCastRules.headersForHost(h, "a.example", "A.EXAMPLE"))
        val other = FilmCastRules.headersForHost(h, "a.example", "b.example")
        assertEquals(mapOf("User-Agent" to "ua", "Referer" to "r"), other)
        assertEquals(2, FilmCastRules.headersForHost(h, null, "b.example").size)
    }

    private val dash = """<MPD type="static"><Period><AdaptationSet><Representation codecs="avc1.640028" width="1280" height="720" frameRate="24"><BaseURL>v.mp4</BaseURL><SegmentBase indexRange="0-9"/></Representation></AdaptationSet><AdaptationSet><Representation codecs="mp4a.40.2"><BaseURL>https://x.example/a.mp4?a=1&amp;b=2</BaseURL><SegmentBase indexRange="0-9"/></Representation></AdaptationSet></Period></MPD>"""

    @Test fun simpleDashIsRewrittenToTheBridge() {
        val a = FilmCastRules.analyzeDash(dash, "https://x.example/path/m.mpd")
        assertNull(a.reason)
        assertEquals("https://x.example/path/v.mp4", a.baseUrls[0])
        assertEquals("https://x.example/a.mp4?a=1&b=2", a.baseUrls[1])
        val out = FilmCastRules.rewriteDash(dash, mapOf(a.rawBaseUrls[0] to "http://192.168.1.5/media/t1.mp4", a.rawBaseUrls[1] to "http://192.168.1.5/media/t2.mp4"))
        assertTrue(out.contains("http://192.168.1.5/media/t1.mp4"))
        assertFalse(out.contains("x.example"))
    }

    @Test fun complexOrProtectedDashIsRefused() {
        assertEquals(Reason.NOT_SIMPLE, FilmCastRules.analyzeDash("<MPD><SegmentTemplate/></MPD>", "https://x/m.mpd").reason)
        assertEquals(Reason.DRM, FilmCastRules.analyzeDash("<MPD><ContentProtection/></MPD>", "https://x/m.mpd").reason)
        assertNotNull(FilmCastRules.analyzeDash("nothing", "https://x/m.mpd").reason)
    }

    @Test fun passthroughOnlyHandsOutAddressesOfThePlaylist() {
        val names = FilmCastRules.PassthroughNames()
        val text = "#EXTM3U\n#EXT-X-MAP:URI=\"init.mp4\"\n#EXTINF:4.0,\nseg1.m4s\n#EXTINF:2.5,\nseg2.m4s\n#EXT-X-ENDLIST\n"
        val out = FilmCastRules.rewritePassthrough(text, "https://h.example/dir/list.m3u8", names)
        assertNotNull(out)
        assertFalse(out!!.contains("h.example"))
        assertEquals("https://h.example/dir/seg1.m4s", names.urlFor(names.nameFor("https://h.example/dir/seg1.m4s")))
        assertNull(names.urlFor("p999.m4s"))
        assertEquals(6500L, FilmCastRules.playlistDurationMs(text))
        assertNull(FilmCastRules.rewritePassthrough("#EXTM3U\n#EXT-X-BYTERANGE:100@0\nf.ts\n", "https://h/a.m3u8", FilmCastRules.PassthroughNames()))
    }

    @Test fun otherSourcesAreTriedThreeTimesAtMost() {
        val r = FilmCastRules.SourceRetries(3)
        assertTrue(r.tryNext()); assertTrue(r.tryNext()); assertTrue(r.tryNext())
        assertFalse(r.tryNext())
        r.reset()
        assertTrue(r.tryNext())
    }

    @Test fun chosenSubtitleIsFirstAndAtMostSixInAll() {
        val all = (1..10).toList()
        val order = FilmCastRules.subtitleOrder(all, 7, 6)
        assertEquals(7, order.first())
        assertEquals(6, order.size)
        assertEquals(1, order.count { it == 7 })
        assertEquals(emptyList<Int>(), FilmCastRules.subtitleOrder(emptyList<Int>(), null, 6))
    }
}
