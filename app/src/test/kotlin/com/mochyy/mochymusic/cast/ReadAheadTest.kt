package com.mochyy.mochymusic.cast

import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class ReadAheadTest {
    @get:Rule
    val tempDir = TemporaryFolder()

    private val block = 1000
    private val payload = ByteArray(block * 20 + 37) { (it % 251).toByte() }
    private val ahead = Executors.newFixedThreadPool(3)
    private val urgent = Executors.newCachedThreadPool()

    @After
    fun tearDown() {
        ahead.shutdownNow()
        urgent.shutdownNow()
    }

    private fun source(read: (Long, Long, (ByteArray, Int) -> Unit) -> Unit) =
        ReadAhead(payload.size.toLong(), ahead, urgent, blockBytes = block, aheadBlocks = 4, retryDelayMs = 1L, read = read)

    private fun give(start: Long, end: Long, into: (ByteArray, Int) -> Unit) {
        var at = start.toInt()
        while (at <= end) {
            val count = minOf(300, end.toInt() - at + 1)
            into(payload.copyOfRange(at, at + count), count)
            at += count
        }
    }

    private fun ReadAhead.take(start: Int, end: Int): ByteArray = ByteArrayOutputStream().also { to ->
        copy(start.toLong(), end.toLong()) { bytes, at, count -> to.write(bytes, at, count) }
    }.toByteArray()

    @Test(timeout = 20_000)
    fun givesEveryByteInOrderFromAnyPlace() {
        val source = source(::give)
        assertArrayEquals(payload, source.take(0, payload.size - 1))
        assertArrayEquals(payload.copyOfRange(1_234, 7_778), source.take(1_234, 7_777))
        assertArrayEquals(payload.copyOfRange(20_000, 20_037), source.take(20_000, 20_036))
    }

    @Test(timeout = 20_000)
    fun bringsOnlyAFewPiecesAheadAndEachOnce() {
        val asked = CopyOnWriteArrayList<Long>()
        val source = source { start, end, into ->
            asked.add(start / block)
            give(start, end, into)
        }
        var sent = 0
        source.copy(0L, payload.size - 1L) { _, _, count ->
            sent += count
            Thread.sleep(2L)
            // what is in memory is this piece, the one before and four ahead
            assertTrue(asked.max() <= (sent - 1) / block + 4)
        }
        assertEquals((0L..20L).toList(), asked.sorted())
    }

    @Test(timeout = 20_000)
    fun aLookAtTheHeaderDoesNotSetOffTheNextPieces() {
        val asked = CopyOnWriteArrayList<Long>()
        val source = source { start, end, into ->
            asked.add(start / block)
            give(start, end, into)
        }
        source.take(0, 99)
        Thread.sleep(50L)
        assertEquals(listOf(0L), asked.toList())
    }

    @Test(timeout = 20_000)
    fun aCutGoesOnFromTheByteItStoppedAt() {
        val cuts = ConcurrentHashMap<Long, Boolean>()
        val starts = CopyOnWriteArrayList<Long>()
        val source = source { start, end, into ->
            starts.add(start)
            if (cuts.putIfAbsent(start / block, true) == null) {
                give(start, start + 399L, into)
                throw IOException("cut")
            }
            give(start, end, into)
        }
        assertArrayEquals(payload.copyOfRange(0, 3_000), source.take(0, 2_999))
        assertTrue(starts.containsAll(listOf(0L, 400L, 1_000L, 1_400L)))
    }

    @Test(timeout = 20_000)
    fun givesUpWhenTheSourceIsGone() {
        val tries = AtomicInteger()
        val source = source { _, _, _ ->
            tries.incrementAndGet()
            throw IOException("gone")
        }
        try {
            source.take(0, 500)
            fail("should have failed")
        } catch (expected: IOException) {
            assertEquals(8, tries.get())
        }
    }

    @Test(timeout = 20_000)
    fun closingWakesWhoWaits() {
        val waiting = CountDownLatch(1)
        val hold = CountDownLatch(1)
        val source = source { _, _, _ ->
            waiting.countDown()
            hold.await()
        }
        val result = urgent.submit<Boolean> {
            try {
                source.take(0, 500)
                false
            } catch (e: IOException) {
                true
            }
        }
        assertTrue(waiting.await(5, TimeUnit.SECONDS))
        source.close()
        assertTrue(result.get(5, TimeUnit.SECONDS))
        hold.countDown()
    }

    @Test(timeout = 30_000)
    fun theBridgeServesALongVideoWithOneRenewedLink() = runBlocking {
        val film = ByteArray(5 * 1024 * 1024 + 11) { (it % 253).toByte() }
        val renewed = AtomicInteger()
        val fake = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            val (start, end) = requireNotNull(CastMediaProxy.parseRange(request.header("Range"), film.size.toLong()))
            val response = Response.Builder().request(request).protocol(Protocol.HTTP_1_1)
            // the first link dies after two pieces
            if (request.url.encodedPath == "/old" && start >= 2L * 1024 * 1024) {
                response.code(403).message("Expired").body(ByteArray(0).toResponseBody()).build()
            } else {
                response.code(206).message("Partial Content").header("Content-Range", "bytes $start-$end/${film.size}")
                    .body(film.copyOfRange(start.toInt(), end.toInt() + 1).toResponseBody()).build()
            }
        }.build()
        val proxy = CastMediaProxy(tempDir.newFolder("proxy-ahead"), fake)
        try {
            val served = requireNotNull(proxy.prepare(
                receiverHost = "127.0.0.1", upstreamUrl = "https://test.invalid/old", mimeType = "video/mp4", headers = emptyMap(),
                contentLength = film.size.toLong(), dlnaFeatures = "*", remuxMp4 = false,
                refresh = {
                    renewed.incrementAndGet()
                    CastMediaProxy.Upstream("https://test.invalid/new", emptyMap())
                },
                readAhead = true,
            ))
            val url = URL(served.url)
            val conn = URL("http", "127.0.0.1", url.port, url.file).openConnection() as HttpURLConnection
            conn.readTimeout = 10_000
            conn.setRequestProperty("Range", "bytes=700-")
            assertEquals(206, conn.responseCode)
            assertArrayEquals(film.copyOfRange(700, film.size), conn.inputStream.readBytes())
            assertEquals(1, renewed.get())
            conn.disconnect()
        } finally {
            proxy.stop()
        }
    }
}
