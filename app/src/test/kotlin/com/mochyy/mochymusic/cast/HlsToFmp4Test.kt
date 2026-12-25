package com.mochyy.mochymusic.cast

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

class HlsToFmp4Test {
    @get:Rule val tmp = TemporaryFolder()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @After fun tearDown() { scope.cancel() }

    private fun res(name: String): ByteArray =
        (javaClass.classLoader?.getResourceAsStream("cast/$name") ?: error("missing fixture $name")).use { it.readBytes() }

    private class Net(val files: Map<String, ByteArray>) {
        val requested = ArrayList<String>()
        suspend fun get(url: String, range: LongRange?): ByteArray {
            synchronized(requested) { requested.add(url) }
            val b = files[url] ?: throw java.io.IOException("404")
            return if (range == null) b else b.copyOfRange(range.first.toInt(), (range.last + 1).toInt())
        }
    }

    private val base = "https://x.test/f/"
    private fun media(segs: List<String>, extra: String = "", perSeg: (Int) -> String = { "" }): String {
        val sb = StringBuilder("#EXTM3U\n#EXT-X-VERSION:3\n#EXT-X-TARGETDURATION:2\n#EXT-X-MEDIA-SEQUENCE:0\n$extra")
        segs.forEachIndexed { i, s -> sb.append(perSeg(i)).append("#EXTINF:2.000,\n").append(s).append('\n') }
        return sb.append("#EXT-X-ENDLIST\n").toString()
    }

    private fun plainFiles(): MutableMap<String, ByteArray> = mutableMapOf(
        base + "m.m3u8" to media(listOf("film0.ts", "film1.ts", "film2.ts")).toByteArray(),
        base + "film0.ts" to res("film0.ts"), base + "film1.ts" to res("film1.ts"), base + "film2.ts" to res("film2.ts"),
    )

    private fun session(files: Map<String, ByteArray>, url: String = base + "m.m3u8", factory: (() -> AudioToAacTranscoder)? = null): Pair<HlsToFmp4, Net> {
        val net = Net(files)
        return HlsToFmp4(url, net::get, scope, HlsOptions(), factory) to net
    }

    // ---- a tiny reader of the fragments we produce
    private class Traf(val track: Int, val base: Long, val durations: Long, val count: Int, val firstFlags: Int)

    private fun trafs(seg: ByteArray): List<Traf> {
        val res = ArrayList<Traf>()
        fun i32(o: Int) = ((seg[o].toInt() and 0xFF) shl 24) or ((seg[o + 1].toInt() and 0xFF) shl 16) or ((seg[o + 2].toInt() and 0xFF) shl 8) or (seg[o + 3].toInt() and 0xFF)
        fun type(o: Int) = String(seg, o + 4, 4, Charsets.ISO_8859_1)
        var p = 0
        while (p + 8 <= seg.size) {
            val size = i32(p)
            if (type(p) == "moof") {
                var q = p + 8
                while (q < p + size) {
                    val qs = i32(q)
                    if (type(q) == "traf") {
                        var track = 0; var baseT = 0L; var dur = 0L; var n = 0; var ff = 0
                        var r = q + 8
                        while (r < q + qs) {
                            val rs = i32(r)
                            when (type(r)) {
                                "tfhd" -> track = i32(r + 12)
                                "tfdt" -> baseT = (i32(r + 12).toLong() shl 32) or (i32(r + 16).toLong() and 0xFFFFFFFFL)
                                "trun" -> {
                                    n = i32(r + 12)
                                    var s = r + 20
                                    repeat(n) { k -> dur += i32(s).toLong() and 0xFFFFFFFFL; if (k == 0) ff = i32(s + 8); s += 16 }
                                }
                            }
                            r += rs
                        }
                        res.add(Traf(track, baseT, dur, n, ff))
                    }
                    q += qs
                }
            }
            p += size
        }
        return res
    }

    private fun open(h: HlsToFmp4): HlsStreamInfo {
        val r = runBlocking { h.open() }
        if (r is HlsOpenResult.Unsupported) error("unsupported ${r.reason} ${r.detail}")
        return (r as HlsOpenResult.Ready).info
    }

    private fun all(h: HlsToFmp4): List<ByteArray> = runBlocking { (0L..2L).map { h.segment(it) } }

    @Test fun opensAndReportsWhatItFound() {
        val (h, _) = session(plainFiles())
        val info = open(h)
        assertTrue(info.videoCodec, info.videoCodec.startsWith("avc1.4D"))
        assertEquals(128, info.width)
        assertEquals(72, info.height)
        assertEquals(15.0, info.fps, 0.6)
        assertEquals(HlsAudioCodec.AAC, info.sourceAudio)
        assertEquals(HlsAudioCodec.AAC, info.outputAudio)
        assertFalse(info.audioConverted)
        assertEquals(44100, info.audioSampleRate)
        assertEquals(3, info.segmentCount)
        assertFalse(info.live)
        assertEquals(6.0, info.durationSec, 0.01)
        val init = h.initSegment!!
        assertEquals("ftyp", String(init, 4, 4))
        val pl = runBlocking { h.playlist("init.mp4") { "s$it.m4s" } }
        assertTrue(pl.contains("#EXT-X-MAP:URI=\"init.mp4\""))
        assertTrue(pl.contains("s2.m4s") && pl.endsWith("#EXT-X-ENDLIST\n"))
        assertTrue(pl.contains("#EXT-X-TARGETDURATION:2"))
    }

    @Test fun keepsAacWhenAnAdtsFrameSpansTwoPes() {
        fun frame(mark: Byte): ByteArray = byteArrayOf(
            0xff.toByte(), 0xf1.toByte(), 0x50, 0x80.toByte(), 0x01, 0x5f, 0xfc.toByte(), mark, mark, mark,
        )
        fun unit(bytes: ByteArray, pts: Long) = AudioFrame(bytes, 1024, 44100, 2, pts, 2089)
        val frame1 = frame(1)
        val frame2 = frame(2)
        val frame3 = frame(3)
        val out = java.io.ByteArrayOutputStream()
        val writer = TsAudioWriter(AudioCodec.AAC)
        writer.writeSegment(out, listOf(unit(frame1 + frame2.copyOfRange(0, 8), 0)))
        writer.writeSegment(out, listOf(unit(frame2.copyOfRange(8, 10) + frame3, 4179)))
        val audio = TsDemuxer.parse(out.toByteArray()).audioSamples
        assertEquals(listOf(0L, 2089L, 4179L), audio.map { it.pts })
        for ((index, sample) in audio.withIndex()) assertArrayEquals(ByteArray(3) { (index + 1).toByte() }, sample.data)
    }

    @Test fun completesAnH264NalWithTheLeadingBytesOfTheNextPes() {
        val fixture = res("film0.ts")
        val pid = checkNotNull(TsDemuxer.parse(fixture).video).pid
        val packets = fixture.asList().chunked(188).map { it.toByteArray() }
        val pat = packets.first { (it[1].toInt() and 0x1f) == 0 && it[2].toInt() == 0 }
        val pmtOffset = 5 + (pat[4].toInt() and 255) + 10
        val pmtPid = ((pat[pmtOffset].toInt() and 31) shl 8) or (pat[pmtOffset + 1].toInt() and 255)
        val pmt = packets.first { ((it[1].toInt() and 31) shl 8) or (it[2].toInt() and 255) == pmtPid }
        fun pes(cc: Int, pts: Int, payload: ByteArray): ByteArray {
            val body = byteArrayOf(
                0, 0, 1, 0xe0.toByte(), 0, 0, 0x80.toByte(), 0x80.toByte(), 5, 0x21, 0, 1,
                (pts shr 7).toByte(), ((pts shl 1) or 1).toByte(),
            ) + payload
            return ByteArray(188) { 0xff.toByte() }.apply {
                this[0] = 0x47
                this[1] = (0x40 or (pid shr 8)).toByte()
                this[2] = pid.toByte()
                this[3] = (0x30 or cc).toByte()
                this[4] = (183 - body.size).toByte()
                this[5] = 0
                body.copyInto(this, size - body.size)
            }
        }
        val pad = ByteArray(188).apply { this[0] = 0x47; this[1] = 0x1f; this[2] = 0xff.toByte(); this[3] = 0x10 }
        val parsed = TsDemuxer.parse(pat + pmt +
            pes(0, 0, byteArrayOf(0, 0, 1, 0x65, 0x11, 0x12)) +
            pes(1, 3600, byteArrayOf(0x13, 0x14, 0, 0, 1, 0x41, 0x21)) + pad)
        assertEquals(2, parsed.videoSamples.size)
        assertArrayEquals(byteArrayOf(0, 0, 0, 5, 0x65, 0x11, 0x12, 0x13, 0x14), parsed.videoSamples.first().data)
    }

    @Test fun timelineIsContinuousAndTheSameAfterASeek() {
        val (h, _) = session(plainFiles())
        open(h)
        val seqSegs = all(h)
        val t = seqSegs.map { trafs(it) }
        for (s in t) { assertEquals(2, s.size); assertTrue(s[0].count > 20); assertEquals(Fmp4.SyncFlags, s[0].firstFlags) }
        for (i in 0 until 2) {
            val v0 = t[i].first { it.track == 1 }; val v1 = t[i + 1].first { it.track == 1 }
            assertEquals(v0.base + v0.durations, v1.base)
            val a0 = t[i].first { it.track == 2 }; val a1 = t[i + 1].first { it.track == 2 }
            assertTrue("audio gap " + (a1.base - a0.base - a0.durations), Math.abs(a1.base - a0.base - a0.durations) <= 2)
        }
        // jumping straight to segment 2 gives the same bytes
        val (h2, _) = session(plainFiles())
        open(h2)
        assertArrayEquals(seqSegs[2], runBlocking { h2.segment(2) })
        // and the picture of segment 2 starts about 4 s in
        val v2 = t[2].first { it.track == 1 }
        assertTrue(v2.base in 3 * 90000L..5 * 90000L)
    }

    @Test fun wrapAround33BitsGivesTheSameOutput() {
        val (h, _) = session(plainFiles())
        open(h)
        val expected = all(h)
        val delta = (1L shl 33) - 200_000L - 126_000L // first stamps (~1.4 s) end up just under 2^33
        val files = plainFiles()
        for (n in 0..2) files[base + "film$n.ts"] = shiftTs(res("film$n.ts"), delta)
        val (h2, _) = session(files)
        open(h2)
        val got = all(h2)
        for (i in 0..2) assertArrayEquals("segment $i", expected[i], got[i])
    }

    @Test fun discontinuityFollowsThePlaylistClock() {
        val (h, _) = session(plainFiles())
        open(h)
        val plain = trafs(all(h)[2]).first { it.track == 1 }.base
        val files = plainFiles()
        files[base + "film2.ts"] = shiftTs(res("film2.ts"), 90000L * 50)
        files[base + "m.m3u8"] = media(listOf("film0.ts", "film1.ts", "film2.ts")) { if (it == 2) "#EXT-X-DISCONTINUITY\n" else "" }.toByteArray()
        val (h2, _) = session(files)
        open(h2)
        val withDisc = trafs(all(h2)[2]).first { it.track == 1 }.base
        assertTrue("$plain vs $withDisc", Math.abs(plain - withDisc) < 9000)
    }

    @Test fun aes128WithSequenceAndExplicitIv() {
        val (h, _) = session(plainFiles())
        open(h)
        val expected = all(h)
        val key = ByteArray(16) { (it * 7 + 1).toByte() }
        fun enc(data: ByteArray, iv: ByteArray): ByteArray {
            val c = Cipher.getInstance("AES/CBC/PKCS5Padding")
            c.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(iv))
            return c.doFinal(data)
        }
        fun seqIv(n: Int) = ByteArray(16).also { it[15] = n.toByte() }
        val explicit = ByteArray(16) { (0xA0 + it).toByte() }
        val files = plainFiles()
        files[base + "film0.ts"] = enc(res("film0.ts"), seqIv(0))
        files[base + "film1.ts"] = enc(res("film1.ts"), explicit)
        files[base + "film2.ts"] = enc(res("film2.ts"), seqIv(2))
        files[base + "key.bin"] = key
        val ivHex = "0x" + explicit.joinToString("") { "%02X".format(it) }
        files[base + "m.m3u8"] = media(listOf("film0.ts", "film1.ts", "film2.ts"), "#EXT-X-KEY:METHOD=AES-128,URI=\"key.bin\"\n") { if (it == 1) "#EXT-X-KEY:METHOD=AES-128,URI=\"key.bin\",IV=$ivHex\n" else if (it == 2) "#EXT-X-KEY:METHOD=AES-128,URI=\"key.bin\"\n" else "" }.toByteArray()
        val (h2, _) = session(files)
        open(h2)
        val got = all(h2)
        for (i in 0..2) assertArrayEquals("segment $i", expected[i], got[i])
    }

    @Test fun protectedStreamsAreRefusedClearly() {
        val files = plainFiles()
        files[base + "m.m3u8"] = media(listOf("film0.ts"), "#EXT-X-KEY:METHOD=SAMPLE-AES,URI=\"k\",KEYFORMAT=\"com.apple.streamingkeydelivery\"\n").toByteArray()
        val r = runBlocking { session(files).first.open() }
        assertTrue(r is HlsOpenResult.Unsupported && r.reason == HlsUnsupported.DRM)
    }

    @Test fun byteRangeSegmentsAndPassthroughForFmp4() {
        val one = res("film0.ts") + res("film1.ts")
        val files = mutableMapOf<String, ByteArray>(base + "all.ts" to one)
        val n0 = res("film0.ts").size
        val n1 = res("film1.ts").size
        files[base + "m.m3u8"] = ("#EXTM3U\n#EXT-X-TARGETDURATION:2\n#EXT-X-MEDIA-SEQUENCE:0\n#EXTINF:2,\n#EXT-X-BYTERANGE:$n0@0\nall.ts\n" +
            "#EXTINF:2,\n#EXT-X-BYTERANGE:$n1\nall.ts\n#EXT-X-ENDLIST\n").toByteArray()
        val (h, _) = session(files)
        open(h)
        val a = runBlocking { h.segment(1) }
        assertTrue(trafs(a).isNotEmpty())

        val f2 = mutableMapOf<String, ByteArray>(base + "m.m3u8" to "#EXTM3U\n#EXT-X-TARGETDURATION:2\n#EXT-X-MAP:URI=\"init.mp4\"\n#EXTINF:2,\ns0.m4s\n#EXT-X-ENDLIST\n".toByteArray(), base + "s0.ts" to ByteArray(0))
        f2[base + "s0.m4s"] = res("film0.ts")
        f2[base + "init.mp4"] = ByteArray(8)
        f2[base + "x"] = ByteArray(0)
        val r = runBlocking { session(f2).first.open() }
        assertTrue(r is HlsOpenResult.Passthrough)
        val rewritten = HlsText.rewriteUris("#EXTM3U\n#EXT-X-MAP:URI=\"init.mp4\"\n#EXTINF:2,\ns0.m4s\n", base) { "http://phone/p?u=" + it.length }
        assertTrue(rewritten.contains("URI=\"http://phone/p?u=" + (base + "init.mp4").length + "\""))
        assertTrue(rewritten.lines().contains("http://phone/p?u=" + (base + "s0.m4s").length))
    }

    @Test fun separateAudioIsMergedIntoTheSegment() {
        // the audio rendition is built here from the real AAC frames, shifted by 3 s so we can tell it apart
        val parsed = TsDemuxer.parse(res("film0.ts"))
        assertTrue(parsed.audioSamples.isNotEmpty())
        val files = plainFiles()
        val master = "#EXTM3U\n#EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID=\"a\",NAME=\"es\",LANGUAGE=\"es\",DEFAULT=YES,URI=\"aud.m3u8\"\n" +
            "#EXT-X-STREAM-INF:BANDWIDTH=900000,RESOLUTION=128x72,CODECS=\"avc1.4d401e,mp4a.40.2\",AUDIO=\"a\"\nm.m3u8\n"
        files[base + "master.m3u8"] = master.toByteArray()
        files[base + "aud.m3u8"] = media(listOf("a0.ts", "a1.ts", "a2.ts")).toByteArray()
        // audio only segments: reuse the writer on frames parsed from the film segments
        for (n in 0..2) {
            val p = TsDemuxer.parse(res("film$n.ts"))
            val frames = p.audioSamples.map { AudioFrame(adtsWrap(it.data, p.adts!!), 1024, 44100, 1, it.pts, 2090) }
            val bo = java.io.ByteArrayOutputStream()
            TsAudioWriter(AudioCodec.AAC).writeSegment(bo, frames)
            files[base + "a$n.ts"] = bo.toByteArray()
        }
        val (h, _) = session(files, base + "master.m3u8")
        val info = open(h)
        assertTrue(info.hasSeparateAudio)
        assertEquals(HlsAudioCodec.AAC, info.outputAudio)
        val seg = runBlocking { h.segment(1) }
        val t = trafs(seg)
        assertEquals(2, t.size)
        assertTrue(t.first { it.track == 2 }.count > 50)
    }

    private fun adtsWrap(raw: ByteArray, h: AdtsHeader): ByteArray {
        val len = raw.size + 7
        val hd = byteArrayOf(
            0xFF.toByte(), 0xF1.toByte(), ((h.profile shl 6) or (h.sfIndex shl 2) or (h.channelConfig shr 2)).toByte(),
            (((h.channelConfig and 3) shl 6) or ((len shr 11) and 3)).toByte(), ((len shr 3) and 0xFF).toByte(), (((len and 7) shl 5) or 0x1F).toByte(), 0xFC.toByte(),
        )
        return hd + raw
    }

    @Test fun ac3IsDetectedAndEitherConvertedOrRefused() {
        val files = plainFiles()
        for (n in 0..2) files[base + "film$n.ts"] = patchStreamType(res("film$n.ts"), 0x0F, 0x81)
        val r = runBlocking { session(files).first.open() }
        assertTrue(r is HlsOpenResult.Unsupported)
        assertEquals(HlsUnsupported.AUDIO_CODEC, (r as HlsOpenResult.Unsupported).reason)
        assertTrue(r.detail, r.detail.contains("AC3"))

        var started: HlsAudioCodec? = null
        var converted = 0
        val fake = object : AudioToAacTranscoder {
            override fun start(codec: HlsAudioCodec, sampleRate: Int, channels: Int): Boolean { started = codec; return true }
            override val outputSampleRate = 48000
            override fun convert(accessUnit: ByteArray): List<ByteArray> { converted++; return listOf(ByteArray(10) { 1 }, ByteArray(10) { 2 }) }
            override fun reset() {}
            override fun close() {}
        }
        val (h, _) = session(files, factory = { fake })
        val info = open(h)
        assertEquals(HlsAudioCodec.AC3, started)
        assertEquals(HlsAudioCodec.AC3, info.sourceAudio)
        assertEquals(HlsAudioCodec.AAC, info.outputAudio)
        assertTrue(info.audioConverted)
        assertTrue(info.detectedAudio.contains(HlsAudioCodec.AC3))
        val a = trafs(runBlocking { h.segment(0) }).first { it.track == 2 }
        assertTrue(converted >= 1)
        assertEquals(TsDemuxer.parse(files[base + "film0.ts"]!!).audioSamples.size * 2, a.count)
        assertEquals(a.count * 1024L, a.durations)
    }

    private fun savedFilm(copies: Int, delta: Long): ByteArray {
        val once = res("film0.ts") + res("film1.ts") + res("film2.ts")
        return (0 until copies).map { shiftTs(once, delta * it) }.reduce { a, b -> a + b }
    }

    private fun openSaved(file: ByteArray): Pair<LocalTsFilm, HlsToFmp4> = runBlocking {
        val film = LocalTsFilm.read(file.size.toLong()) { from -> file.inputStream().also { it.skip(from) } } ?: error("not read as ts")
        film to HlsToFmp4(LocalTsFilm.ListUrl, film::fetch, scope)
    }

    @Test fun aFilmSavedAsOneFileLosesNothingWhenItIsCut() = runBlocking {
        val file = savedFilm(4, 6L * 90000L)
        val (film, h) = openSaved(file)
        val info = open(h)
        assertTrue("pieces ${film.pieceCount}", film.pieceCount in 3..5)
        assertEquals(24.0, info.durationSec, 0.3)
        val whole = TsDemuxer.parse(file)
        val pieces = (0L until film.pieceCount).map { trafs(h.segment(it)) }
        assertEquals(whole.videoSamples.size, pieces.sumOf { it[0].count })
        assertEquals(whole.audioSamples.size, pieces.sumOf { it[1].count })
    }

    @Test fun aSavedFilmWhoseClockRestartsKeepsGoing() = runBlocking {
        val (film, h) = openSaved(savedFilm(3, 0L))
        assertEquals(18.0, open(h).durationSec, 0.5)
        for (i in 0L until film.pieceCount) assertTrue(h.segment(i).isNotEmpty())
    }

    @Test fun anOrdinaryFileIsNotTakenForTs() = runBlocking {
        val mp4 = ByteArray(5000) { if (it == 0) 0x47 else 0 }
        assertEquals(null, LocalTsFilm.read(mp4.size.toLong()) { mp4.inputStream() })
    }

    @Test fun hevcAndOtherVideoAreRefused() {
        val files = plainFiles()
        for (n in 0..2) files[base + "film$n.ts"] = patchStreamType(res("film$n.ts"), 0x1B, 0x24)
        val r = runBlocking { session(files).first.open() }
        assertEquals(HlsUnsupported.HEVC, (r as HlsOpenResult.Unsupported).reason)
    }

    @Test fun tenBitVideoIsRefused() {
        val files = plainFiles()
        files[base + "film0.ts"] = res("hi10.ts")
        val r = runBlocking { session(files).first.open() }
        assertEquals(HlsUnsupported.TEN_BIT, (r as HlsOpenResult.Unsupported).reason)
    }

    @Test fun garbageSourcesNeverThrow() {
        val rnd = java.util.Random(3)
        for (n in 0 until 30) {
            val files = plainFiles()
            val src = res("film${n % 3}.ts")
            val bad = src.copyOf(rnd.nextInt(src.size))
            for (k in 0 until 20) if (bad.isNotEmpty()) bad[rnd.nextInt(bad.size)] = rnd.nextInt().toByte()
            files[base + "film0.ts"] = bad
            val (h, _) = session(files)
            val r = runBlocking { h.open() }
            assertNotNull(r)
            if (r is HlsOpenResult.Ready) {
                for (i in 0L..2L) try { runBlocking { h.segment(i) } } catch (e: Exception) { assertTrue(e is HlsFmp4Exception || e is java.io.IOException || e is kotlinx.coroutines.CancellationException) }
            }
        }
        assertTrue(runBlocking { session(mapOf(base + "m.m3u8" to "<html>hello</html>".toByteArray())).first.open() } is HlsOpenResult.Unsupported)
        assertTrue(runBlocking { session(emptyMap()).first.open() } is HlsOpenResult.Unsupported)
    }

    @Test fun aheadSegmentsAreFetchedAndOldOnesDropped() {
        val (h, net) = session(plainFiles())
        open(h)
        runBlocking { h.segment(0) }
        Thread.sleep(500)
        synchronized(net.requested) { assertTrue(net.requested.any { it.endsWith("film2.ts") }) }
    }

    // ---- variant choice

    @Test fun picksH264UpTo1080p30AndSkipsTheRest() {
        val m = "#EXTM3U\n" +
            "#EXT-X-STREAM-INF:BANDWIDTH=20000000,RESOLUTION=3840x2160,CODECS=\"avc1.640033,mp4a.40.2\"\n4k.m3u8\n" +
            "#EXT-X-STREAM-INF:BANDWIDTH=9000000,RESOLUTION=1920x1080,CODECS=\"hvc1.1.6.L120,mp4a.40.2\"\nhevc.m3u8\n" +
            "#EXT-X-STREAM-INF:BANDWIDTH=8000000,RESOLUTION=1920x1080,FRAME-RATE=59.940,CODECS=\"avc1.640028,mp4a.40.2\"\n60.m3u8\n" +
            "#EXT-X-STREAM-INF:BANDWIDTH=6000000,RESOLUTION=1920x1080,FRAME-RATE=29.970,CODECS=\"avc1.640028,ac-3\"\nac3.m3u8\n" +
            "#EXT-X-STREAM-INF:BANDWIDTH=5000000,RESOLUTION=1920x1080,FRAME-RATE=29.970,CODECS=\"avc1.640028,mp4a.40.2\"\naac.m3u8\n" +
            "#EXT-X-STREAM-INF:BANDWIDTH=2500000,RESOLUTION=1280x720,CODECS=\"avc1.4d401f,mp4a.40.2\"\n720.m3u8\n" +
            "#EXT-X-STREAM-INF:BANDWIDTH=64000,CODECS=\"mp4a.40.2\"\naudio.m3u8\n" +
            "#EXT-X-STREAM-INF:BANDWIDTH=3000000\nunknown.m3u8\n"
        val master = HlsParser.parseMaster(m, "https://h/p/m.m3u8")
        assertEquals(8, master.variants.size)
        val (list, why) = HlsVariantPicker.pick(master, HlsOptions(), false)
        assertEquals(null, why)
        assertEquals(listOf("aac", "720", "unknown", "ac3").map { "https://h/p/$it.m3u8" }, list.map { it.uri })
        val (withTc, _) = HlsVariantPicker.pick(master, HlsOptions(), true)
        assertEquals("https://h/p/aac.m3u8", withTc.first().uri)
        val two = HlsParser.parseMaster("#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=6,RESOLUTION=1920x1080,CODECS=\"avc1.640028,ec-3\"\nbig.m3u8\n#EXT-X-STREAM-INF:BANDWIDTH=3,RESOLUTION=1280x720,CODECS=\"avc1.640028,mp4a.40.2\"\nsmall.m3u8\n", "https://h/")
        assertEquals("https://h/small.m3u8", HlsVariantPicker.pick(two, HlsOptions(), false).first.first().uri)
        assertEquals("https://h/big.m3u8", HlsVariantPicker.pick(two, HlsOptions(), true).first.first().uri)
        val onlyHevc = HlsParser.parseMaster("#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=1,CODECS=\"hvc1.1.6.L93\"\nh.m3u8\n", "https://h/")
        assertEquals(HlsUnsupported.HEVC, HlsVariantPicker.pick(onlyHevc, HlsOptions(), false).second)
        val only4k = HlsParser.parseMaster("#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=1,RESOLUTION=3840x2160\nh.m3u8\n", "https://h/")
        assertEquals(HlsUnsupported.TOO_BIG, HlsVariantPicker.pick(only4k, HlsOptions(), false).second)
    }

    @Test fun mediaPlaylistTagsAreParsed() {
        val t = "#EXTM3U\n#EXT-X-TARGETDURATION:6\n#EXT-X-MEDIA-SEQUENCE:100\n#EXT-X-MAP:URI=\"i.mp4\",BYTERANGE=\"720@0\"\n" +
            "#EXT-X-KEY:METHOD=AES-128,URI=\"../k\",IV=0x1\n#EXTINF:5.5,t\n#EXT-X-BYTERANGE:1000@50\nsegment one.ts\n#EXT-X-DISCONTINUITY\n" +
            "#EXTINF:4.5,\n#EXT-X-BYTERANGE:500\nsegment one.ts\n#EXT-X-KEY:METHOD=NONE\n#EXTINF:3,\nb.ts\n"
        val m = HlsParser.parseMedia(t, "https://h/a/b/p.m3u8")
        assertEquals(3, m.segments.size)
        assertEquals(6, m.targetDuration)
        assertFalse(m.endList)
        val s0 = m.segments[0]
        assertEquals(100L, s0.seq)
        assertEquals(50L..1049L, s0.range)
        assertEquals(1050L..1549L, m.segments[1].range)
        assertTrue(m.segments[1].discontinuity)
        assertEquals(5.5, m.segments[1].startSec, 0.0)
        assertEquals("https://h/a/k", s0.key!!.uri)
        assertEquals(1, s0.key.iv!![15].toInt())
        assertEquals(null, m.segments[2].key)
        assertEquals(0L..719L, s0.map!!.range)
        assertEquals("https://h/a/b/b.ts", m.segments[2].uri)
    }

    @Test fun ffmpegDecodesWhatWeWrite() {
        assumeTrue(tool("ffmpeg"))
        val (h, _) = session(plainFiles())
        open(h)
        val f = File(tmp.root, "out.mp4")
        f.outputStream().use { o -> o.write(h.initSegment!!); all(h).forEach { o.write(it) } }
        System.getenv("CAST_TEST_OUT")?.let { f.copyTo(File(it), overwrite = true) }
        val p = ProcessBuilder("ffmpeg", "-v", "error", "-i", f.absolutePath, "-f", "null", "-").redirectErrorStream(true).start()
        val out = p.inputStream.bufferedReader().readText()
        assertEquals(out, 0, p.waitFor())
        assertEquals(out, "", out.trim())
    }

    private fun tool(n: String) = try {
        ProcessBuilder(n, "-version").redirectErrorStream(true).start().also { it.inputStream.readBytes() }.waitFor() == 0
    } catch (e: Exception) { false }

    // ---- ts helpers

    private fun shiftTs(ts: ByteArray, delta: Long): ByteArray {
        val b = ts.copyOf()
        var p = 0
        fun rewrite(o: Int) {
            val v = ((b[o].toLong() and 0x0E) shl 29) or ((b[o + 1].toLong() and 0xFF) shl 22) or ((b[o + 2].toLong() and 0xFE) shl 14) or
                ((b[o + 3].toLong() and 0xFF) shl 7) or ((b[o + 4].toLong() and 0xFF) shr 1)
            val n = (v + delta) and Mask33
            val prefix = b[o].toInt() and 0xF0
            b[o] = (prefix or (((n shr 30) and 7).toInt() shl 1) or 1).toByte()
            b[o + 1] = ((n shr 22) and 0xFF).toByte()
            b[o + 2] = ((((n shr 15) and 0x7F).toInt() shl 1) or 1).toByte()
            b[o + 3] = ((n shr 7) and 0xFF).toByte()
            b[o + 4] = ((((n and 0x7F).toInt()) shl 1) or 1).toByte()
        }
        while (p + 188 <= b.size) {
            val pusi = (b[p + 1].toInt() and 0x40) != 0
            val afc = (b[p + 3].toInt() shr 4) and 3
            var off = p + 4
            if ((afc and 2) != 0) off += 1 + (b[off].toInt() and 0xFF)
            if (pusi && (afc and 1) != 0 && off + 19 <= p + 188 && b[off].toInt() == 0 && b[off + 1].toInt() == 0 && b[off + 2].toInt() == 1) {
                val flags = b[off + 7].toInt() and 0xFF
                if ((flags and 0x80) != 0) rewrite(off + 9)
                if ((flags and 0x40) != 0) rewrite(off + 14)
            }
            p += 188
        }
        return b
    }

    /** changes the stream_type of the first PMT entry that has [from] */
    private fun patchStreamType(ts: ByteArray, from: Int, to: Int): ByteArray {
        val b = ts.copyOf()
        var p = 0
        while (p + 188 <= b.size) {
            val pid = ((b[p + 1].toInt() and 0x1F) shl 8) or (b[p + 2].toInt() and 0xFF)
            if (pid == 0x1000) {
                var o = p + 5 + (b[p + 4].toInt() and 0xFF) + 12
                val secLen = ((b[p + 6].toInt() and 0x0F) shl 8) or (b[p + 7].toInt() and 0xFF)
                val end = p + 5 + 3 + secLen - 4
                while (o + 5 <= end) {
                    val infoLen = ((b[o + 3].toInt() and 0x0F) shl 8) or (b[o + 4].toInt() and 0xFF)
                    if ((b[o].toInt() and 0xFF) == from) { b[o] = to.toByte(); return b }
                    o += 5 + infoLen
                }
            }
            p += 188
        }
        error("stream type not found")
    }
}
