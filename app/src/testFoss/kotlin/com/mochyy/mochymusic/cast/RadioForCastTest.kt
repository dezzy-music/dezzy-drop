package com.mochyy.mochymusic.cast

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger

class RadioForCastTest {
    private fun res(name: String): ByteArray =
        (javaClass.classLoader?.getResourceAsStream("cast/$name") ?: error("missing fixture $name")).use { it.readBytes() }

    // a shoutcast stream: an icy block after every [interval] bytes of audio
    private fun withIcy(audio: ByteArray, interval: Int, title: String): ByteArray {
        val out = ByteArrayOutputStream()
        var at = 0
        while (at < audio.size) {
            val n = minOf(interval, audio.size - at)
            out.write(audio, at, n)
            at += n
            if (n == interval) {
                val text = "StreamTitle='$title';".toByteArray()
                val blocks = (text.size + 15) / 16
                out.write(blocks)
                out.write(text.copyOf(blocks * 16))
            }
        }
        return out.toByteArray()
    }

    private fun scope() = CoroutineScope(Job())

    @Test
    fun mp3StationBecomesALivePlaylistAndSegmentsAndTitlesArrive() = runBlocking {
        val titles = CopyOnWriteArrayList<String>()
        val opens = AtomicInteger()
        val stream = withIcy(res("radio.mp3"), 1000, "Artist - Song")
        val sent = CopyOnWriteArrayList<Map<String, String>>()
        val opener = RadioOpener { _, headers ->
            sent.add(headers)
            opens.incrementAndGet()
            RadioConnection(ByteArrayInputStream(stream), mapOf("content-type" to "audio/mpeg", "icy-metaint" to "1000"), "http://station/live")
        }
        val route = RadioForCast("http://station/live", false, opener, scope(), onTitle = { titles.add(it) }, retryDelayMs = { 1L })
        try {
            val start = route.start()
            assertTrue(start is RadioForCast.Start.Ready)
            assertEquals("ts", (start as RadioForCast.Start.Ready).segmentFormat)
            assertEquals("1", sent.first()["Icy-MetaData"])
            val playlist = route.reply("live.m3u8")
            assertNotNull(playlist)
            assertTrue(String(playlist!!.bytes).startsWith("#EXTM3U"))
            val segment = route.reply("seg0.ts")
            assertNotNull(segment)
            assertEquals(0, segment!!.bytes.size % 188)
            assertNull(route.reply("../secret"))
            assertNull(route.reply("seg99999.ts"))
            assertTrue(titles.contains("Artist - Song"))
        } finally {
            route.close()
            route.close()
        }
    }

    @Test
    fun aStationThatDropsIsReopenedWithoutLosingTheSession() = runBlocking {
        val opens = AtomicInteger()
        val aac = res("radio.aac")
        val opener = RadioOpener { _, _ ->
            opens.incrementAndGet()
            RadioConnection(ByteArrayInputStream(aac), mapOf("content-type" to "audio/aac"), "http://station/a")
        }
        val route = RadioForCast("http://station/a", false, opener, scope(), retryDelayMs = { 1L })
        try {
            assertTrue(route.start() is RadioForCast.Start.Ready)
            delay(200)
            assertTrue(opens.get() >= 2)
            assertNotNull(route.reply("live.m3u8"))
        } finally {
            route.close()
        }
    }

    @Test
    fun givesUpAfterFiveFailedTriesOnce() = runBlocking {
        val gaveUp = AtomicInteger()
        val opens = AtomicInteger()
        val mp3 = res("radio.mp3")
        val opener = RadioOpener { _, _ ->
            if (opens.incrementAndGet() == 1) RadioConnection(ByteArrayInputStream(mp3), emptyMap(), "http://station/b") else throw IOException("down")
        }
        val route = RadioForCast("http://station/b", false, opener, scope(), onGaveUp = { gaveUp.incrementAndGet() }, retryDelayMs = { 1L })
        try {
            assertTrue(route.start() is RadioForCast.Start.Ready)
            repeat(100) { if (gaveUp.get() == 0) delay(20) }
            assertEquals(1, gaveUp.get())
        } finally {
            route.close()
        }
    }

    @Test
    fun anOddCodecAndABrokenStationAreSaidClearly() = runBlocking {
        val ogg = ByteArray(9000) { if (it < 4) "OggS"[it].code.toByte() else 7 }
        val odd = RadioForCast("http://x/ogg", false, { _, _ -> RadioConnection(ByteArrayInputStream(ogg), emptyMap(), "http://x/ogg") }, scope())
        assertTrue(odd.start() is RadioForCast.Start.Unsupported)
        val broken = RadioForCast("http://x/none", false, { _, _ -> throw IOException("no") }, scope())
        assertTrue(broken.start() is RadioForCast.Start.Failed)
    }

    @Test
    fun hlsStationIsRewrittenToTheBridgeAndOnlyListedAddressesAreServed() = runBlocking {
        val asked = CopyOnWriteArrayList<String>()
        val master = "#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=64000\nlow/index.m3u8\n"
        val list = "#EXTM3U\n#EXT-X-TARGETDURATION:4\n#EXTINF:4,\nchunk1.ts\n"
        val opener = RadioOpener { url, _ ->
            asked.add(url)
            val body = when {
                url.endsWith("index.m3u8") && url.contains("/low/") -> list
                url.endsWith(".m3u8") -> master
                else -> "TS"
            }
            RadioConnection(ByteArrayInputStream(body.toByteArray()), mapOf("content-type" to "application/vnd.apple.mpegurl"), url)
        }
        val route = RadioForCast("https://station.example/live.m3u8", true, opener, scope())
        try {
            val start = route.start()
            assertTrue(start is RadioForCast.Start.Ready)
            assertEquals("ts", (start as RadioForCast.Start.Ready).segmentFormat)
            val top = String(route.reply("live.m3u8")!!.bytes)
            val variant = top.lines().first { it.isNotBlank() && !it.startsWith("#") }
            assertTrue(!variant.startsWith("http"))
            val inner = String(route.reply(variant)!!.bytes)
            val chunk = inner.lines().first { it.isNotBlank() && !it.startsWith("#") }
            assertEquals("TS", String(route.reply(chunk)!!.bytes))
            // an address nobody listed is not reachable through the bridge
            assertNull(route.reply("https://evil.example/x.ts"))
            assertNull(route.reply("p9999.ts"))
        } finally {
            route.close()
        }
    }

    @Test
    fun playbackRateIsAlwaysPresentOnTheRemoteMedia() {
        val media = RemoteMedia(url = "u", mimeType = "audio/mpeg", title = "t", artist = "a", album = null, artworkUrl = null, durationMs = 0L)
        assertEquals(1.0, media.playbackRate, 0.0)
        assertEquals("BUFFERED", media.streamType)
    }
}
