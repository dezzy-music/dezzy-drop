package com.mochyy.mochymusic.cast

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalAudioForCastTest {
    private fun b(vararg v: Int) = ByteArray(v.size) { v[it].toByte() }
    private fun asIs(p: LocalAudioPlan) = (p as? LocalAudioPlan.AsIs)?.mime

    @Test fun sniffsTheRealContainer() {
        assertEquals(LocalContainer.FLAC, LocalAudioRules.sniff("fLaC....".toByteArray()))
        assertEquals(LocalContainer.OGG, LocalAudioRules.sniff("OggS....".toByteArray()))
        assertEquals(LocalContainer.WAV, LocalAudioRules.sniff("RIFF....WAVE".toByteArray()))
        assertEquals(LocalContainer.WEBM, LocalAudioRules.sniff(b(0x1A, 0x45, 0xDF, 0xA3, 0)))
        assertEquals(LocalContainer.MP4, LocalAudioRules.sniff(b(0, 0, 0, 0x20) + "ftypM4A ".toByteArray()))
        assertEquals(LocalContainer.MP3, LocalAudioRules.sniff("ID3\u0004".toByteArray()))
        assertEquals(LocalContainer.MP3, LocalAudioRules.sniff(b(0xFF, 0xFB, 0x90, 0)))
        assertEquals(LocalContainer.AAC_ADTS, LocalAudioRules.sniff(b(0xFF, 0xF1, 0x50, 0x80)))
        assertEquals(LocalContainer.UNKNOWN, LocalAudioRules.sniff(ByteArray(0)))
        assertEquals(LocalContainer.UNKNOWN, LocalAudioRules.sniff(b(1, 2, 3)))
    }

    @Test fun sendsAsIsWhatTheTvPlays() {
        assertEquals("audio/mpeg", asIs(LocalAudioRules.decide(LocalContainer.MP3, "audio/mpeg", 44100, true, 0)))
        assertEquals("audio/mp4", asIs(LocalAudioRules.decide(LocalContainer.MP4, "audio/mp4a-latm", 44100, true, 0)))
        assertEquals("audio/aac", asIs(LocalAudioRules.decide(LocalContainer.AAC_ADTS, "audio/mp4a-latm", 44100, true, 0)))
        assertEquals("audio/flac", asIs(LocalAudioRules.decide(LocalContainer.FLAC, "audio/flac", 96000, true, 0)))
        assertEquals("audio/wav", asIs(LocalAudioRules.decide(LocalContainer.WAV, "audio/raw", 44100, true, 0)))
        assertEquals("audio/ogg", asIs(LocalAudioRules.decide(LocalContainer.OGG, "audio/vorbis", 44100, true, 0)))
        assertEquals("audio/ogg", asIs(LocalAudioRules.decide(LocalContainer.OGG, "audio/opus", 48000, true, 0)))
        assertEquals("audio/webm", asIs(LocalAudioRules.decide(LocalContainer.WEBM, "audio/opus", 48000, true, 0)))
    }

    @Test fun convertsOrRefusesTheRest() {
        assertTrue(LocalAudioRules.decide(LocalContainer.MP4, "audio/alac", 44100, true, 1000) is LocalAudioPlan.Convert)
        assertTrue(LocalAudioRules.decide(LocalContainer.FLAC, "audio/flac", 192000, true, 0) is LocalAudioPlan.Convert)
        // the extension says mp3 but the codec inside is not: the codec wins
        assertTrue(LocalAudioRules.decide(LocalContainer.MP4, "audio/mpeg", 44100, true, 0) is LocalAudioPlan.Convert)
        assertTrue(LocalAudioRules.decide(LocalContainer.UNKNOWN, "audio/x-ms-wma", 44100, true, 0) is LocalAudioPlan.Convert)
        assertTrue(LocalAudioRules.decide(LocalContainer.UNKNOWN, "audio/x-ape", 44100, false, 0) is LocalAudioPlan.Unsupported)
        assertTrue(LocalAudioRules.decide(LocalContainer.UNKNOWN, null, 0, false, 0) is LocalAudioPlan.Unsupported)
    }
}
