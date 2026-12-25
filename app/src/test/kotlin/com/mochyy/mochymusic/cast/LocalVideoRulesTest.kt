package com.mochyy.mochymusic.cast

import com.mochyy.mochymusic.cast.LocalVideoRules.Level
import com.mochyy.mochymusic.cast.LocalVideoRules.Plan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class LocalVideoRulesTest {
    @Test fun tsSoftwareSeekDoesNotStartAnUnboundedAudioPad() {
        val args = LocalVideoCommand.arguments(
            "in.ts", LocalVideoRules.Video("h264", 1280, 720, 24.0, "yuv420p", false), 0,
            LocalVideoRules.Audio(1, "aac", 2, ""), LocalVideoRules.Plan.VIDEO,
            LocalVideoRules.Level.HD720, VideoBackend.SOFTWARE, 4000, 4000, "out.mp4", forceTs = true,
        )
        assertEquals("4.000", args[args.indexOf("-ss") + 1])
        assertEquals("aresample=48000:async=1:first_pts=0", args[args.indexOf("-af") + 1])
    }
    private val avc = LocalVideoRules.Video("h264", 1920, 1080, 30.0, "yuv420p", false)
    private val aac = LocalVideoRules.Audio(1, "aac", 2, "eng")

    private fun choose(
        video: LocalVideoRules.Video = avc,
        audio: LocalVideoRules.Audio? = aac,
        container: String = "mp4",
        measured: Boolean = true,
        remembered: Boolean = false,
        multiple: Boolean = false,
    ) = LocalVideoRules.choose(video, audio, container, multiple, measured, remembered)

    @Test fun picksTheCheapestCompatiblePath() {
        assertEquals(Plan.DIRECT, choose())
        assertEquals(Plan.DIRECT, choose(avc.copy(width = 1280, height = 720, fps = 60.0), aac.copy(codec = "mp3"), "mkv"))
        assertEquals(Plan.DIRECT, choose(avc.copy(width = 1080, height = 1920), audio = null))
        for (codec in listOf("ac3", "eac3", "dts", "truehd", "flac", "pcm_s16le", "opus")) {
            assertEquals(codec, Plan.AUDIO, choose(audio = aac.copy(codec = codec), measured = false))
        }
        assertEquals(Plan.AUDIO, choose(audio = aac.copy(channels = 6), container = "avi"))
        for (container in listOf("avi", "flv", "mov", "mpegts", "fmp4")) {
            assertEquals(container, Plan.REMUX, choose(container = container))
        }
        assertEquals(Plan.REMUX, choose(multiple = true))
        for (codec in listOf("hevc", "vp9", "av1", "mpeg4", "mpeg2video", "wmv3", "vc1", "h263", "mjpeg")) {
            assertEquals(codec, Plan.VIDEO, choose(avc.copy(codec = codec)))
        }
        assertEquals(Plan.VIDEO, choose(avc.copy(pixelFormat = "yuv420p10le")))
        assertEquals(Plan.VIDEO, choose(avc.copy(hdr = true)))
        assertEquals(Plan.VIDEO, choose(avc.copy(width = 3840, height = 2160)))
        assertEquals(Plan.VIDEO, choose(avc.copy(fps = 60.0)))
    }

    @Test fun triesUnknownReceiverOnlyForAnIncompatiblePicture() {
        val hevc = avc.copy(codec = "hevc")
        assertEquals(Plan.TRY_DIRECT, choose(hevc, measured = false))
        assertEquals(Plan.VIDEO, choose(hevc, measured = false, remembered = true))
        assertEquals(Plan.VIDEO, choose(hevc, measured = true))
        assertEquals(Plan.VIDEO, choose(hevc, container = "avi", measured = false))
        assertEquals(Plan.VIDEO, choose(hevc, aac.copy(codec = "ac3"), measured = false))
    }

    @Test fun choosesSelectedTrackThenPhoneLanguage() {
        val spanish = aac.copy(index = 2, language = "spa")
        val tracks = listOf(aac, spanish)
        assertEquals(spanish, LocalVideoRules.audio(tracks, null, Locale.forLanguageTag("es-MX")))
        assertEquals(aac, LocalVideoRules.audio(tracks, 0, Locale.forLanguageTag("es-MX")))
        assertEquals(aac, LocalVideoRules.audio(tracks, 3, Locale.JAPANESE))
    }

    @Test fun positionsAndTailDoNotDependOnRequestOrder() {
        val timeline = LocalVideoTimeline(9_200)
        assertEquals(listOf(2, 0, 1, 2), listOf(8_500L, 0L, 4_000L, 9_200L).map(timeline::pieceAt))
        assertEquals(1_200L, timeline.length(2))
        assertEquals(9_200L, (0 until timeline.count).sumOf(timeline::length))
        assertTrue(timeline.playlist().decodeToString().contains("#EXTINF:1.200,\nseg2.m4s"))
        val copied = LocalVideoTimeline(9_200, longArrayOf(0, 5_005))
        assertEquals(1, copied.pieceAt(5_005))
        assertEquals(0, copied.pieceAt(5_004))
        assertEquals(4_195L, copied.length(1))
    }

    @Test fun speedSpaceAndQualityRespectBounds() {
        assertEquals(listOf(Level.HD1080, Level.HD720, Level.SD480), LocalVideoRules.levels(avc))
        assertTrue(LocalVideoRules.needsLower(LocalVideoRules.speed(4_000, 3_400), false))
        assertFalse(LocalVideoRules.needsLower(LocalVideoRules.speed(4_000, 3_200), false))
        assertTrue(LocalVideoRules.needsLower(2.0, true))
        assertEquals(320 to 180, Level.HD1080.size(avc.copy(width = 320, height = 180)))
        assertEquals(720 to 1280, Level.HD720.size(avc.copy(rotation = -90)))
        assertEquals(300_000_000L, LocalVideoRules.budget(2_400_000_000L, 0))
        assertEquals(6_000_000L, LocalVideoRules.budget(60_000_000L, 10_000_000L))
        assertFalse(LocalVideoRules.keepPiece(4, 6, 15))
        assertTrue(LocalVideoRules.keepPiece(5, 6, 15))
        assertFalse(LocalVideoRules.keepPiece(16, 6, 15))
    }
}

