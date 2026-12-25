package com.mochyy.mochymusic.cast

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SubtitlesToVttTest {
    private val srt = "1\r\n00:00:01,000 --> 00:00:02,500\r\n<i>Hola</i> & adiós\r\n\r\n2\r\n00:01:00,5 --> 00:01:02,000\r\n{\\an8}Linea 1\r\nLinea 2\r\n\r\nbasura\r\n3\r\nnada --> 00:00:09,000\r\nroto\r\n\r\n"

    @Test fun srtToVtt() {
        val v = SubtitlesToVtt.convert(srt.toByteArray())
        assertTrue(v.startsWith("WEBVTT\n\n"))
        assertTrue(v.contains("00:00:01.000 --> 00:00:02.500\n<i>Hola</i> &amp; adiós\n"))
        assertTrue(v.contains("00:01:00.500 --> 00:01:02.000\nLinea 1\nLinea 2\n"))
        assertFalse(v.contains("roto"))
        assertFalse(v.contains("{"))
    }

    @Test fun offsetAppliesAndNegativeCuesDrop() {
        val v = SubtitlesToVtt.convert(srt.toByteArray(), -1500)
        assertTrue(v.contains("00:00:00.000 --> 00:00:01.000")) // starts before zero: clamped, still shown
        val w = SubtitlesToVtt.convert(srt.toByteArray(), 2000)
        assertTrue(w.contains("00:00:03.000 --> 00:00:04.500"))
        val x = SubtitlesToVtt.convert(srt.toByteArray(), -2600)
        assertFalse(x.contains("Hola"))
        assertTrue(x.contains("00:00:57.900 --> 00:00:59.400"))
    }

    @Test fun vttPassesThroughWithSettings() {
        val src = "WEBVTT\n\nNOTE comment\n\nintro\n00:00:01.000 --> 00:00:02.000 align:start\nHi\n\n00:02.000 --> 00:03.000\nShort stamp\n"
        val v = SubtitlesToVtt.convert(src.toByteArray())
        assertTrue(v.contains("00:00:01.000 --> 00:00:02.000\nHi"))
        assertTrue(v.contains("00:00:02.000 --> 00:00:03.000\nShort stamp"))
        assertFalse(v.contains("NOTE"))
    }

    @Test fun assText() {
        val ass = "[Script Info]\nTitle: x\n\n[Events]\nFormat: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text\n" +
            "Dialogue: 0,0:00:05.00,0:00:06.50,Default,,0,0,0,,{\\i1}Segunda, con coma\\Nlinea\n" +
            "Dialogue: 0,0:00:01.00,0:00:02.00,Default,,0,0,0,,Primera\nDialogue: 0,bad,0:00:02.00,Default,,0,0,0,,x\n"
        val v = SubtitlesToVtt.convert(ass.toByteArray())
        val first = v.indexOf("Primera")
        val second = v.indexOf("Segunda, con coma\nlinea")
        assertTrue(first in 1 until second)
        assertTrue(v.contains("00:00:05.000 --> 00:00:06.500"))
    }

    @Test fun charsets() {
        val text = "1\n00:00:01,000 --> 00:00:02,000\nñandú café\n"
        assertTrue(SubtitlesToVtt.convert(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + text.toByteArray()).contains("ñandú café"))
        assertTrue(SubtitlesToVtt.convert(byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + text.toByteArray(Charsets.UTF_16LE)).contains("ñandú café"))
        assertTrue(SubtitlesToVtt.convert(byteArrayOf(0xFE.toByte(), 0xFF.toByte()) + text.toByteArray(Charsets.UTF_16BE)).contains("ñandú café"))
        assertTrue(SubtitlesToVtt.convert(text.toByteArray(Charsets.UTF_16LE)).contains("ñandú café"))
        assertTrue(SubtitlesToVtt.convert(text.toByteArray(charset("windows-1252"))).contains("ñandú café"))
        assertTrue(SubtitlesToVtt.convert(text.toByteArray(Charsets.UTF_8)).contains("ñandú café"))
    }

    @Test fun garbageNeverThrows() {
        assertEquals("WEBVTT\n\n", SubtitlesToVtt.convert(ByteArray(0)))
        val rnd = java.util.Random(7)
        repeat(50) {
            val b = ByteArray(rnd.nextInt(3000)).also { rnd.nextBytes(it) }
            assertTrue(SubtitlesToVtt.convert(b).startsWith("WEBVTT"))
        }
        assertTrue(SubtitlesToVtt.convert("1\n99:99:99,999 --> 00:00:01,000\nx\n".toByteArray()).startsWith("WEBVTT"))
    }

    @Test fun textCannotBreakTheFormat() {
        val v = SubtitlesToVtt.convert("1\n00:00:01,000 --> 00:00:02,000\na --> b <script>x</script> <font color=red>c</font> 1 < 2\n".toByteArray())
        assertFalse(v.contains("<script>"))
        assertFalse(v.contains("<font"))
        assertTrue(v.contains("a -> b"))
        assertTrue(v.contains("1 &lt; 2"))
    }
}
