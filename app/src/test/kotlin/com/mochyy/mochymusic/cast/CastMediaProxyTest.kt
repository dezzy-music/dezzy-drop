package com.mochyy.mochymusic.cast

import kotlinx.coroutines.runBlocking
import okhttp3.MediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import com.sun.net.httpserver.HttpServer
import java.io.ByteArrayInputStream
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.InetSocketAddress
import java.util.concurrent.atomic.AtomicInteger
import java.net.URL
import java.util.concurrent.CopyOnWriteArrayList

class CastMediaProxyTest {

    @get:Rule
    val tempDir = TemporaryFolder()

    private lateinit var proxy: CastMediaProxy

    @Before
    fun setUp() {
        proxy = CastMediaProxy(tempDir.newFolder("cast-cache"))
    }

    @After
    fun tearDown() {
        proxy.stop()
    }

    @Test
    fun twoTokensRemainReadableAtTheSameTime() {
        val first = tempDir.newFile("first.mp3").apply { writeText("first") }
        val second = tempDir.newFile("second.mp3").apply { writeText("second") }
        val one = proxy.serveLocalFile("127.0.0.1", first, "audio/mpeg")
        val two = proxy.serveLocalFile("127.0.0.1", second, "audio/mpeg")
        assertEquals("first", URL(one.url).readText())
        assertEquals("second", URL(two.url).readText())
    }

    @Test
    fun activeTokenSurvivesEviction() {
        val tracks = (1..4).map { sequence ->
            val file = tempDir.newFile("$sequence.mp3").apply { writeText(sequence.toString()) }
            proxy.serveLocalFile("127.0.0.1", file, "audio/mpeg").also {
                if (sequence == 1) proxy.activate(it)
            }
        }
        assertEquals("1", URL(tracks.first().url).readText())
        assertEquals("3", URL(tracks[2].url).readText())
        assertEquals("4", URL(tracks.last().url).readText())
        val evicted = URL(tracks[1].url).openConnection() as HttpURLConnection
        try {
            assertEquals(404, evicted.responseCode)
        } finally {
            evicted.disconnect()
        }
    }

    @Test
    fun refreshesExpiredUrlAndResumesAtTheFirstByteNotSent() = runBlocking {
        val requests = CopyOnWriteArrayList<Pair<String, String?>>()
        val payload = ByteArray(1024) { (it % 251).toByte() }
        val fake = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            val range = request.header("Range")
            requests.add(request.url.encodedPath to range)
            val response = Response.Builder().request(request).protocol(Protocol.HTTP_1_1)
            if (request.url.encodedPath == "/expired") {
                response.code(403).message("Expired").body(ByteArray(0).toResponseBody()).build()
            } else {
                val (start, end) = requireNotNull(CastMediaProxy.parseRange(range, payload.size.toLong()))
                val bytes = payload.copyOfRange(start.toInt(), end.toInt() + 1)
                val body = if (start == 100L) {
                    object : ResponseBody() {
                        override fun contentType(): MediaType? = null
                        override fun contentLength() = bytes.size.toLong()
                        override fun source() = Buffer().write(bytes, 0, 73)
                    }
                } else {
                    bytes.toResponseBody()
                }
                response.code(206).message("Partial Content")
                    .header("Content-Range", "bytes $start-$end/${payload.size}").body(body).build()
            }
        }.build()
        proxy.stop()
        proxy = CastMediaProxy(tempDir.newFolder("proxy-retry"), fake)
        val served = requireNotNull(proxy.prepare(
            receiverHost = "127.0.0.1",
            upstreamUrl = "https://test.invalid/expired",
            mimeType = "audio/mpeg",
            headers = emptyMap(),
            contentLength = payload.size.toLong(),
            dlnaFeatures = CastMediaProxy.DefaultDlnaFeatures,
            remuxMp4 = false,
            refresh = { CastMediaProxy.Upstream("https://test.invalid/current", emptyMap()) },
        ))
        val url = URL(served.url)
        val conn = URL("http", "127.0.0.1", url.port, url.file).openConnection() as HttpURLConnection
        conn.readTimeout = 5000
        conn.setRequestProperty("Range", "bytes=100-399")
        try {
            assertEquals(206, conn.responseCode)
            assertEquals("bytes 100-399/1024", conn.getHeaderField("Content-Range"))
            assertArrayEquals(payload.copyOfRange(100, 400), conn.inputStream.readBytes())
            assertEquals(listOf(
                "/expired" to "bytes=100-399",
                "/current" to "bytes=100-399",
                "/current" to "bytes=173-399",
            ), requests.toList())
        } finally {
            conn.disconnect()
        }
    }

    @Test
    fun servesHeadFullGetRangeAndDlnaHeaders() {
        val payload = ByteArray(1024) { i -> (i and 0xFF).toByte() }
        val file = tempDir.newFile("track.m4a").apply { writeBytes(payload) }
        val features = "DLNA.ORG_PN=AAC_ISO_320;${CastMediaProxy.DefaultDlnaFeatures}"
        val served = proxy.serveLocalFile("127.0.0.1", file, "audio/mp4", features)

        assertTrue(served.url.endsWith(".m4a"))
        assertEquals(1024L, served.contentLength)

        // 1. HEAD (Samsung TVs issue HEAD right after SetAVTransportURI)
        val headConn = (URL(served.url).openConnection() as HttpURLConnection).apply {
            requestMethod = "HEAD"
        }
        try {
            assertEquals(200, headConn.responseCode)
            assertEquals("audio/mp4", headConn.getHeaderField("Content-Type"))
            assertEquals("1024", headConn.getHeaderField("Content-Length"))
            assertEquals("bytes", headConn.getHeaderField("Accept-Ranges"))
            assertEquals("Streaming", headConn.getHeaderField("transferMode.dlna.org"))
            assertEquals(features, headConn.getHeaderField("contentFeatures.dlna.org"))
            assertEquals("*", headConn.getHeaderField("Access-Control-Allow-Origin"))
        } finally {
            headConn.disconnect()
        }

        // 2. Full GET
        val getConn = (URL(served.url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
        }
        try {
            assertEquals(200, getConn.responseCode)
            assertArrayEquals(payload, getConn.inputStream.readBytes())
        } finally {
            getConn.disconnect()
        }

        // 3. Partial Range GET (used for seeking on TVs and Chromecast)
        val rangeConn = (URL(served.url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            setRequestProperty("Range", "bytes=100-199")
        }
        try {
            assertEquals(206, rangeConn.responseCode)
            assertEquals("bytes 100-199/1024", rangeConn.getHeaderField("Content-Range"))
            assertEquals("100", rangeConn.getHeaderField("Content-Length"))
            assertArrayEquals(payload.copyOfRange(100, 200), rangeConn.inputStream.readBytes())
        } finally {
            rangeConn.disconnect()
        }

        // 4. Open-ended Range GET
        val openRangeConn = (URL(served.url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            setRequestProperty("Range", "bytes=900-")
        }
        try {
            assertEquals(206, openRangeConn.responseCode)
            assertEquals("bytes 900-1023/1024", openRangeConn.getHeaderField("Content-Range"))
            assertArrayEquals(payload.copyOfRange(900, 1024), openRangeConn.inputStream.readBytes())
        } finally {
            openRangeConn.disconnect()
        }

        // 5. Out-of-bounds Range returns 416
        val badRangeConn = (URL(served.url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            setRequestProperty("Range", "bytes=5000-6000")
        }
        try {
            assertEquals(416, badRangeConn.responseCode)
        } finally {
            badRangeConn.disconnect()
        }

        // 6. Unknown path returns 404
        val badTokenUrl = served.url.substringBeforeLast('/') + "/deadbeef.m4a"
        val notFoundConn = (URL(badTokenUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
        }
        try {
            assertEquals(404, notFoundConn.responseCode)
        } finally {
            notFoundConn.disconnect()
        }
    }

    @Test
    fun servesManyEntriesAtOnceWithRangeHeadAndCors() {
        val wide = CastMediaProxy(tempDir.newFolder("cast-wide"), maxEntries = 12)
        try {
            val payloads = (1..5).map { "entry-number-$it-".repeat(40) }
            val served = payloads.mapIndexed { index, text ->
                val file = tempDir.newFile("wide$index.mp4").apply { writeText(text) }
                wide.serveLocalFile("127.0.0.1", file, if (index % 2 == 0) "video/mp4" else "audio/mp4")
            }
            wide.activate(served.first())
            served.forEachIndexed { index, track ->
                assertEquals(payloads[index], URL(track.url).readText())
                val ranged = (URL(track.url).openConnection() as HttpURLConnection).apply { setRequestProperty("Range", "bytes=2-9") }
                try {
                    assertEquals(206, ranged.responseCode)
                    assertEquals(payloads[index].substring(2, 10), String(ranged.inputStream.readBytes()))
                } finally {
                    ranged.disconnect()
                }
                val head = (URL(track.url).openConnection() as HttpURLConnection).apply { requestMethod = "HEAD" }
                try {
                    assertEquals(200, head.responseCode)
                    assertEquals(payloads[index].length.toString(), head.getHeaderField("Content-Length"))
                } finally {
                    head.disconnect()
                }
                val options = (URL(track.url).openConnection() as HttpURLConnection).apply { requestMethod = "OPTIONS" }
                try {
                    assertTrue(options.responseCode in 200..204)
                    assertEquals("*", options.getHeaderField("Access-Control-Allow-Origin"))
                } finally {
                    options.disconnect()
                }
            }
        } finally {
            wide.stop()
        }
    }

    @Test
    fun servesInMemoryBytesWithTheirChildrenPinned() = runBlocking {
        val wide = CastMediaProxy(tempDir.newFolder("cast-memory"), maxEntries = 3)
        try {
            val file = tempDir.newFile("child.mp4").apply { writeText("child") }
            val child = wide.serveLocalFile("127.0.0.1", file, "video/mp4")
            val manifest = wide.serveBytes("127.0.0.1", "<MPD/>".toByteArray(), "application/dash+xml", listOf(child))
            // the host may have no site-local address (a build machine): then there is nothing to serve to, and that is fine
            if (manifest != null) {
                wide.activate(manifest)
                repeat(4) { n ->
                    wide.serveLocalFile("127.0.0.1", tempDir.newFile("other$n.mp3").apply { writeText("o$n") }, "audio/mpeg")
                }
                assertEquals("<MPD/>", URL(manifest.url).readText())
                assertEquals("child", URL(child.url).readText())
            }
        } finally {
            wide.stop()
        }
    }

    private class CountingRoute(val onReply: suspend (String) -> RouteReply?) : CastRoute {
        val closed = AtomicInteger()
        override suspend fun reply(path: String): RouteReply? = onReply(path)
        override fun close() {
            closed.incrementAndGet()
        }
    }

    private fun status(url: String, method: String = "GET", range: String? = null): Triple<Int, ByteArray, HttpURLConnection> {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.requestMethod = method
        if (range != null) conn.setRequestProperty("Range", range)
        val code = conn.responseCode
        val body = try {
            (if (code >= 400) conn.errorStream else conn.inputStream)?.readBytes() ?: ByteArray(0)
        } catch (_: Exception) {
            ByteArray(0)
        }
        return Triple(code, body, conn)
    }

    @Test
    fun routeAnswersGetRangeHeadAndErrorsAndClosesOnce() = runBlocking {
        val route = CountingRoute { path ->
            when (path) {
                "a.bin" -> RouteReply("audio/mpeg", "hello world".toByteArray())
                "boom" -> error("broken")
                else -> null
            }
        }
        val track = proxy.serveRoute("127.0.0.1", route, "a.bin", "audio/mpeg")
        // the host may have no site-local address (a build machine): then there is nothing to serve to, and that is fine
        if (track != null) {
            assertTrue(track.url.endsWith("/a.bin"))
            val base = track.url.substringBeforeLast('/')
            val (code, body, _) = status(track.url)
            assertEquals(200, code)
            assertEquals("hello world", String(body))
            val (partial, part, conn) = status(track.url, range = "bytes=0-4")
            assertEquals(206, partial)
            assertEquals("hello", String(part))
            assertEquals("*", conn.getHeaderField("Access-Control-Allow-Origin"))
            val (head, headBody, _) = status(track.url, method = "HEAD")
            assertEquals(200, head)
            assertEquals(0, headBody.size)
            assertEquals(404, status("$base/missing").first)
            assertEquals(502, status("$base/boom").first)
            assertEquals(0, route.closed.get())
            proxy.discard(track)
            assertEquals(1, route.closed.get())
            proxy.stop()
            assertEquals(1, route.closed.get())
        } else {
            assertEquals(1, route.closed.get())
        }
    }

    @Test
    fun openerServesRangesFromTheRightOffsetAndReleasesOnce() = runBlocking {
        val payload = ByteArray(1000) { (it % 200).toByte() }
        val offsets = CopyOnWriteArrayList<Long>()
        val released = AtomicInteger()
        val track = proxy.serveOpener(
            receiverHost = "127.0.0.1", mimeType = "audio/mpeg", length = payload.size.toLong(),
            open = { offset ->
                offsets.add(offset)
                ByteArrayInputStream(payload, offset.toInt(), payload.size - offset.toInt())
            },
            release = { released.incrementAndGet() },
        )
        if (track != null) {
            val (code, body, _) = status(track.url, range = "bytes=100-199")
            assertEquals(206, code)
            assertArrayEquals(payload.copyOfRange(100, 200), body)
            assertTrue(100L in offsets)
            proxy.discard(track)
            assertEquals(1, released.get())
            proxy.stop()
            assertEquals(1, released.get())
        }
    }

    @Test
    fun ownedFileIsDeletedWhenTheEntryIsLetGo() = runBlocking {
        val file = tempDir.newFile("converted.m4a").apply { writeText("converted") }
        val track = proxy.serveOwnedFile("127.0.0.1", file, "audio/mp4")
        if (track != null) {
            assertEquals("converted", URL(track.url).readText())
            proxy.discard(track)
            assertFalse(file.exists())
        } else {
            assertFalse(file.exists())
        }
    }

    @Test
    fun refusesHttpUnlessTheAppRuleAllowsTheHost() = runBlocking {
        val refused = proxy.prepare("127.0.0.1", "http://example.invalid/a.mp3", "audio/mpeg", emptyMap(), 10L, "*", false)
        assertNull(refused)
    }

    @Test
    fun redirectToAnotherHostDoesNotCarryHeaders() = runBlocking {
        val target = HttpServer.create(InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 0)
        val seenByTarget = CopyOnWriteArrayList<Map<String, String>>()
        val body = "0123456789".toByteArray()
        target.createContext("/x") { exchange ->
            seenByTarget.add(exchange.requestHeaders.entries.associate { it.key.lowercase() to it.value.joinToString() })
            exchange.sendResponseHeaders(200, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        }
        target.start()
        val first = HttpServer.create(InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 0)
        val seenByFirst = CopyOnWriteArrayList<Map<String, String>>()
        first.createContext("/start") { exchange ->
            seenByFirst.add(exchange.requestHeaders.entries.associate { it.key.lowercase() to it.value.joinToString() })
            // another host name for the same machine: to the bridge a different host
            exchange.responseHeaders.add("Location", "http://localhost:${target.address.port}/x")
            exchange.sendResponseHeaders(302, -1)
            exchange.close()
        }
        first.start()
        val open = CastMediaProxy(tempDir.newFolder("cast-redirect"), cleartextAllowed = { true })
        try {
            val track = open.prepare(
                receiverHost = "127.0.0.1", upstreamUrl = "http://127.0.0.1:${first.address.port}/start", mimeType = "audio/mpeg",
                headers = mapOf("Authorization" to "secret", "Cookie" to "c=1"), contentLength = body.size.toLong(),
                dlnaFeatures = "*", remuxMp4 = false,
            )
            if (track != null) {
                assertEquals(200, status(track.url).first)
                assertTrue(seenByFirst.isNotEmpty())
                assertEquals("secret", seenByFirst.first()["authorization"])
                assertTrue(seenByTarget.isNotEmpty())
                seenByTarget.forEach {
                    assertFalse(it.containsKey("authorization"))
                    assertFalse(it.containsKey("cookie"))
                }
            }
        } finally {
            open.stop()
            first.stop(0)
            target.stop(0)
        }
    }
}
