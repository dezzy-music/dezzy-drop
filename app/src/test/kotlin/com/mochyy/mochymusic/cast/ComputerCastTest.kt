package com.mochyy.mochymusic.cast

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ComputerCastTest {
    @Test
    fun `old computer without media 1 is not a destination`() {
        assertFalse(ComputerCast.acceptsMedia(listOf("music", "video", "stream")))
        assertTrue(ComputerCast.acceptsMedia(listOf("music", "media:1", "mf:h264")))
    }

    @Test
    fun `profile follows what the computer listed`() {
        val formats = ComputerCast.formats(listOf("media:1", "mf:h264", "mf:vp9", "mf:4k", "mf:mkv", "music"))
        assertEquals(setOf("h264", "vp9", "4k", "mkv"), formats)
        val p = ComputerCast.profile(formats)
        assertEquals(3840, p.maxWidth)
        assertTrue(p.allowVp9Webm)
        assertTrue(p.allowMkvDirect)
        assertFalse(p.allowAc3)
        assertEquals(30.5, p.maxFps, 0.0)
        val small = ComputerCast.profile(emptySet())
        assertEquals(1920, small.maxWidth)
        assertFalse(small.allowMkvDirect)
    }

    @Test
    fun `an old load id is dropped`() {
        assertTrue(ComputerCast.isCurrentLoad(10L, 10L))
        assertFalse(ComputerCast.isCurrentLoad(9L, 10L))
        assertFalse(ComputerCast.isCurrentLoad(null, 10L))
        assertFalse(ComputerCast.isCurrentLoad(0L, 0L))
    }

    @Test
    fun `computer states map to what the app understands`() {
        val start = RemoteState(buffering = true)
        val playing = ComputerCast.applyState(start, "playing", 5_000L, 90_000L)
        assertTrue(playing.playing && !playing.buffering && playing.confirmed)
        assertEquals(5_000L, playing.positionMs)
        assertEquals(90_000L, playing.durationMs)
        assertFalse(ComputerCast.applyState(playing, "paused", 6_000L, null).playing)
        assertTrue(ComputerCast.applyState(playing, "ended", null, null).finished)
        assertTrue(ComputerCast.applyState(playing, "failed", null, null).failed)
        // closing the video on the computer ends the transmission and does not stop the phone
        assertTrue(ComputerCast.applyState(playing, "closed", null, null).lost)
        assertEquals(playing, ComputerCast.applyState(playing, "nonsense", 1L, 1L))
    }
}
