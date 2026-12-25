package com.mochyy.mochymusic.cast

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File

class LiveRadioHlsTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun res(name: String): ByteArray =
        (javaClass.classLoader?.getResourceAsStream("cast/$name") ?: error("missing fixture $name")).use { it.readBytes() }

    private fun frames(codec: AudioCodec, data: ByteArray): List<AudioFrame> {
        val out = ArrayList<AudioFrame>()
        val s = AudioFrameSplitter(codec)
        var o = 0
        while (o < data.size) { val n = minOf(777, data.size - o); s.feed(data, o, n, out); o += n }
        s.flush(out)
        return out
    }

    private fun feedAll(h: LiveRadioHls, data: ByteArray, chunk: Int = 1000) {
        var o = 0
        while (o < data.size) { val n = minOf(chunk, data.size - o); h.feed(data, o, n); o += n }
    }

    @Test fun crcOfASectionIncludingItsCrcIsZero() {
        val w = TsAudioWriter(AudioCodec.AAC)
        val out = ByteArrayOutputStream()
        w.writeSegment(out, frames(AudioCodec.AAC, res("radio.aac")).take(3))
        val b = out.toByteArray()
        assertEquals(0, b.size % 188)
        for (p in 0 until 2) {
            val pkt = b.copyOfRange(p * 188, p * 188 + 188)
            val secLen = ((pkt[6].toInt() and 0x0F) shl 8) or (pkt[7].toInt() and 0xFF)
            assertEquals(0, TsAudioWriter.crc32Mpeg(pkt, 5, 3 + secLen))
        }
    }

    @Test fun mp3FramesAreWholeAndContinuous() {
        val f = frames(AudioCodec.MP3, res("radio.mp3"))
        assertTrue(f.size > 300)
        for (i in 1 until f.size) {
            val gap = f[i].pts - f[i - 1].pts
            assertTrue("gap $gap", gap == f[i - 1].durationTicks)
        }
        // 22.05 kHz layer 3 is 576 samples: 2351 ticks, +- the remainder
        assertTrue(f[0].durationTicks in 2350..2352)
        assertEquals(22050, f[0].sampleRate)
        // every frame starts with an mpeg sync
        assertTrue(f.all { (it.data[0].toInt() and 0xFF) == 0xFF })
        // total duration about 10 s
        val total = f.sumOf { it.durationTicks } / 90000.0
        assertTrue("total $total", total in 9.8..10.3)
    }

    @Test fun garbageAndId3AreSkipped() {
        val clean = res("radio.mp3")
        val clean2 = frames(AudioCodec.MP3, clean)
        val id3 = byteArrayOf('I'.code.toByte(), 'D'.code.toByte(), '3'.code.toByte(), 3, 0, 0, 0, 0, 0, 20) + ByteArray(20) { 0x11 }
        val dirty = ByteArrayOutputStream()
        dirty.write(id3)
        dirty.write(ByteArray(300) { 0x12 })
        // garbage after the 100th frame
        var pos = 0
        for ((i, fr) in clean2.withIndex()) {
            dirty.write(fr.data)
            pos += fr.data.size
            if (i == 100) dirty.write(ByteArray(55) { 0x00 })
            if (i == 200) dirty.write(byteArrayOf(0xFF.toByte(), 0x00, 0x13, 0xFF.toByte()))
        }
        val got = frames(AudioCodec.MP3, dirty.toByteArray())
        assertTrue("${got.size} vs ${clean2.size}", got.size >= clean2.size - 2 && got.size <= clean2.size)
    }

    @Test fun aacSegmentsPlaylistAndWindow() {
        val aac = res("radio.aac")
        val h = LiveRadioHls(AudioCodec.AAC)
        assertNull(h.playlist())
        feedAll(h, aac)
        // 10 s of audio: two full 4 s segments
        assertEquals(2, h.segmentsProduced)
        val pl = h.playlist()
        assertNotNull(pl)
        assertTrue(pl!!.startsWith("#EXTM3U\n#EXT-X-VERSION:3\n#EXT-X-TARGETDURATION:4\n#EXT-X-MEDIA-SEQUENCE:0\n"))
        assertTrue(pl.contains("seg0.ts") && pl.contains("seg1.ts"))
        assertFalse(pl.contains("ENDLIST"))
        // keep feeding: only 6 listed, 8 kept in memory
        repeat(6) { feedAll(h, aac) }
        assertTrue(h.segmentsProduced > 10)
        val pl2 = h.playlist()!!
        assertEquals(6, Regex("#EXTINF").findAll(pl2).count())
        val first = Regex("MEDIA-SEQUENCE:(\\d+)").find(pl2)!!.groupValues[1].toLong()
        assertEquals(h.segmentsProduced - 6, first)
        assertNotNull(h.segment(first))
        assertNotNull(h.segment(first - 2))
        assertNull(h.segment(first - 3))
        assertNull(h.segment(h.segmentsProduced + 5))
    }

    @Test fun discontinuityIsMarkedAndCounted() {
        val aac = res("radio.aac")
        val h = LiveRadioHls(AudioCodec.AAC)
        feedAll(h, aac)
        h.markDiscontinuity()
        feedAll(h, aac)
        val pl = h.playlist()!!
        assertEquals(1, Regex("#EXT-X-DISCONTINUITY\n").findAll(pl).count())
        // push the marked segment out of the window: the sequence number must go up
        repeat(8) { feedAll(h, aac) }
        val pl2 = h.playlist()!!
        assertFalse(pl2.contains("#EXT-X-DISCONTINUITY\n"))
        assertTrue(pl2.contains("#EXT-X-DISCONTINUITY-SEQUENCE:1"))
    }

    @Test fun heAacUsesTheRealFrameDuration() {
        // adts header: aac-lc, 24 kHz (index 6), mono, frame length 100, no crc
        fun hdr(len: Int) = byteArrayOf(
            0xFF.toByte(), 0xF1.toByte(), (0x40 or (6 shl 2)).toByte(), (0x40 or ((len shr 11) and 3)).toByte(),
            ((len shr 3) and 0xFF).toByte(), (((len and 7) shl 5) or 0x1F).toByte(), 0xFC.toByte(),
        )
        val bo = ByteArrayOutputStream()
        repeat(50) { bo.write(hdr(100)); bo.write(ByteArray(93) { 0x22 }) }
        val f = frames(AudioCodec.AAC, bo.toByteArray())
        assertEquals(50, f.size)
        assertEquals(24000, f[0].sampleRate)
        assertEquals(3840L, f[0].durationTicks) // 1024 / 24000 s, not 1024 / 48000
        assertEquals(3840L * 49, f[49].pts - f[0].pts)
    }

    @Test fun segmentsAreValidTsPackets() {
        for ((codec, name) in listOf(AudioCodec.MP3 to "radio.mp3", AudioCodec.AAC to "radio.aac")) {
            val h = LiveRadioHls(codec)
            feedAll(h, res(name), 4096)
            val seg = h.segment(0)!!
            assertEquals(0, seg.size % 188)
            var i = 0
            while (i < seg.size) { assertEquals(0x47, seg[i].toInt()); i += 188 }
            val parsed = TsDemuxer.parse(seg)
            assertNotNull(parsed.audio)
            val expected = if (codec == AudioCodec.AAC) TsCodec.AAC else TsCodec.MP3
            assertEquals(expected, parsed.audio!!.codec)
            assertTrue(parsed.audioSamples.size > 100)
            // pts keep rising by the frame duration inside a segment
            val s = parsed.audioSamples
            for (k in 1 until s.size) assertTrue(s[k].pts > s[k - 1].pts)
            val dur = (s.last().pts - s.first().pts) / 90000.0
            assertTrue("dur $dur", dur in 3.7..4.1)
        }
    }

    @Test fun ffprobeAcceptsTheSegments() {
        assumeTrue(toolOnPath("ffprobe"))
        for ((codec, name) in listOf(AudioCodec.MP3 to "radio.mp3", AudioCodec.AAC to "radio.aac")) {
            val h = LiveRadioHls(codec)
            feedAll(h, res(name))
            val f = File(tmp.root, "$name.ts")
            f.writeBytes(h.segment(0)!!)
            System.getenv("CAST_TEST_OUT")?.let { f.copyTo(File(it + "." + name + ".ts"), overwrite = true) }
            val p = ProcessBuilder("ffprobe", "-v", "error", "-show_entries", "stream=codec_name:format=duration,start_time", "-of", "default=nw=1", f.absolutePath)
                .redirectErrorStream(true).start()
            val out = p.inputStream.bufferedReader().readText()
            assertEquals(out, 0, p.waitFor())
            assertTrue(out, out.contains("codec_name=" + if (codec == AudioCodec.AAC) "aac" else "mp3"))
            assertFalse(out, out.contains("rror"))
        }
    }

    @Test fun pumpReadsUntilTheEndAndClosesTheStream() = runBlocking {
        var closed = false
        val src = object : ByteArrayInputStream(res("radio.aac")) { override fun close() { closed = true; super.close() } }
        val h = LiveRadioHls(AudioCodec.AAC)
        h.pump(src)
        assertTrue(closed)
        assertTrue(h.awaitSegments(2, 1000))
        assertFalse(h.awaitSegments(50, 50))
    }

    @Test fun icyMetadataIsStrippedAndReported() {
        val metaInt = 16
        val audio = ByteArray(64) { it.toByte() }
        val bo = ByteArrayOutputStream()
        for (blk in 0 until 4) {
            bo.write(audio, blk * 16, 16)
            if (blk == 1) {
                val t = "StreamTitle='Artista - Tema';".toByteArray()
                val padded = t.copyOf(((t.size + 15) / 16) * 16)
                bo.write(padded.size / 16); bo.write(padded)
            } else bo.write(0)
        }
        var title: String? = null
        val s = IcyInputStream(ByteArrayInputStream(bo.toByteArray()), metaInt) { title = it }
        val back = s.readBytes()
        assertTrue(audio.contentEquals(back))
        assertEquals("Artista - Tema", title)
    }

    private fun toolOnPath(n: String) = try {
        ProcessBuilder(n, "-version").redirectErrorStream(true).start().also { it.inputStream.readBytes() }.waitFor() == 0
    } catch (e: Exception) { false }
}
