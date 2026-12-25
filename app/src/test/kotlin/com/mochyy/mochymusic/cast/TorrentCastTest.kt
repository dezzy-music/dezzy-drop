package com.mochyy.mochymusic.cast

import com.lagradost.cloudstream3.ui.player.Torrent
import com.lagradost.cloudstream3.ui.player.Torrent.TorrentFileStat
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import timber.log.Timber
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.URL
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class TorrentCastTest {
    @get:Rule
    val tempDir = TemporaryFolder()

    private lateinit var proxy: CastMediaProxy
    private var plantedTree: Timber.Tree? = null
    private val logs = CopyOnWriteArrayList<String>()

    @Before
    fun setUp() {
        logs.clear()
        val tree = object : Timber.Tree() {
            override fun log(priority: Int, tag: String?, message: String, t: Throwable?) {
                logs.add("$tag:$message")
            }
        }
        plantedTree = tree
        Timber.plant(tree)
        val deadUserProxy = Proxy(Proxy.Type.HTTP, InetSocketAddress("127.0.0.1", 1))
        val clientWithBrokenUserProxy = OkHttpClient.Builder()
            .proxy(deadUserProxy)
            .connectTimeout(2, TimeUnit.SECONDS)
            .readTimeout(2, TimeUnit.SECONDS)
            .build()
        proxy = CastMediaProxy(
            cacheDir = tempDir.newFolder("torrent-cast-cache"),
            httpClient = clientWithBrokenUserProxy,
        )
    }

    @After
    fun tearDown() {
        proxy.stop()
        plantedTree?.let { Timber.uproot(it) }
    }

    @Test
    fun `selectTorrentFile handles single, multi-file main movie selection, and 0 or 1 based index`() {
        val single = listOf(TorrentFileStat(id = 0, path = "film.mp4", length = 900_000_000L))
        val singlePick = Torrent.selectTorrentFile("magnet:?xt=urn:btih:abc", single)
        assertNotNull(singlePick)
        assertEquals("film.mp4", singlePick!!.path)
        assertEquals(0, singlePick.index)

        val multiOneBased = listOf(
            TorrentFileStat(id = 1, path = "Readme.txt", length = 2_000L),
            TorrentFileStat(id = 2, path = "Sample-trailer.mkv", length = 1_200_000_000L),
            TorrentFileStat(id = 3, path = "Feature.Film.mkv", length = 850_000_000L),
            TorrentFileStat(id = 4, path = "Subtitles.srt", length = 95_000L),
        )
        val autoPick = Torrent.selectTorrentFile("magnet:?xt=urn:btih:abc", multiOneBased)
        assertEquals("Feature.Film.mkv", autoPick?.path)
        assertEquals(3, autoPick?.index)

        val explicitOne = Torrent.selectTorrentFile("magnet:?xt=urn:btih:abc&index=2", multiOneBased)
        assertEquals("Sample-trailer.mkv", explicitOne?.path)
        assertEquals(2, explicitOne?.index)

        val zeroBasedNoId = listOf(
            TorrentFileStat(id = null, path = "ep01.mp4", length = 100L),
            TorrentFileStat(id = null, path = "ep02.mp4", length = 200L),
        )
        val explicitZero = Torrent.selectTorrentFile("magnet:?xt=urn:btih:abc&index=1", zeroBasedNoId)
        assertEquals("ep02.mp4", explicitZero?.path)
        assertEquals(1, explicitZero?.index)
    }

    @Test
    fun `proxy rejects 127_0_0_1 without allowLoopback and bypasses user proxy when allowed, serving range jump to min 58`() = runBlocking {
        val totalSize = 6 * 1024 * 1024 // 6 MB representing full stream timeline
        val minute58Offset = 5_500_000
        val headPayload = "FTYP-MP4-HEADER-TORRENT".toByteArray()
        val minute58Payload = "MINUTE-58-VIDEO-CHUNK!".toByteArray()
        val pauseCounter = AtomicInteger(0)

        val server = HttpServer.create(InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 0)
        server.createContext("/stream/SecretFilm.mkv") { ex ->
            val range = ex.requestHeaders.getFirst("Range")
            if (range == null) {
                ex.responseHeaders.add("Content-Length", totalSize.toString())
                ex.sendResponseHeaders(200, totalSize.toLong())
                ex.responseBody.close()
                return@createContext
            }
            val bounds = range.removePrefix("bytes=").split("-")
            val start = bounds[0].toInt()
            val end = bounds[1].toInt().coerceAtMost(totalSize - 1)
            val len = end - start + 1
            if (start == minute58Offset && pauseCounter.incrementAndGet() == 1) {
                // Simulate a brief peer stall on slow chunk
                Thread.sleep(250)
            }
            val bytes = ByteArray(len) { idx ->
                val abs = start + idx
                when {
                    abs < headPayload.size -> headPayload[abs]
                    abs in minute58Offset until (minute58Offset + minute58Payload.size) ->
                        minute58Payload[abs - minute58Offset]
                    else -> ((abs * 31) and 0xFF).toByte()
                }
            }
            ex.responseHeaders.add("Content-Range", "bytes $start-$end/$totalSize")
            ex.responseHeaders.add("Content-Length", len.toString())
            ex.sendResponseHeaders(206, len.toLong())
            ex.responseBody.write(bytes)
            ex.responseBody.close()
        }
        server.start()
        try {
            val torrentUrl = "http://127.0.0.1:${server.address.port}/stream/SecretFilm.mkv?link=deadbeef01&index=1&play"

            val denied = proxy.prepare(
                receiverHost = "127.0.0.1",
                upstreamUrl = torrentUrl,
                mimeType = "video/mp4",
                headers = emptyMap(),
                contentLength = totalSize.toLong(),
                dlnaFeatures = "*",
                remuxMp4 = false,
                allowLoopback = false,
            )
            assertNull(denied)

            val served = proxy.prepare(
                receiverHost = "127.0.0.1",
                upstreamUrl = torrentUrl,
                mimeType = "video/mp4",
                headers = emptyMap(),
                contentLength = totalSize.toLong(),
                dlnaFeatures = "*",
                remuxMp4 = false,
                readAhead = false,
                allowLoopback = true,
                diagnosticCodec = "video/avc+audio/mp4a-latm",
            )
            assertNotNull(served)
            assertFalse(served!!.url.contains(server.address.port.toString()))
            assertFalse(served.url.contains("SecretFilm"))
            assertFalse(served.url.contains("deadbeef01"))

            // Read first bytes
            val conn1 = URL(served.url).openConnection() as HttpURLConnection
            conn1.setRequestProperty("Range", "bytes=0-${headPayload.size - 1}")
            assertEquals(206, conn1.responseCode)
            val gotHead = conn1.inputStream.readBytes()
            assertArrayEquals(headPayload, gotHead)
            conn1.disconnect()

            // Seek/jump to minute 58 offset
            val conn2 = URL(served.url).openConnection() as HttpURLConnection
            conn2.setRequestProperty("Range", "bytes=$minute58Offset-${minute58Offset + minute58Payload.size - 1}")
            assertEquals(206, conn2.responseCode)
            val gotSeek = conn2.inputStream.readBytes()
            assertArrayEquals(minute58Payload, gotSeek)
            conn2.disconnect()
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `first chunk rejection logs codec, size and HTTP code with zero URLs`() = runBlocking {
        val server = HttpServer.create(InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 0)
        server.createContext("/stream/PrivateMovieName.mp4") { ex ->
            ex.sendResponseHeaders(410, -1)
            ex.close()
        }
        server.start()
        try {
            val secretUpstream = "http://127.0.0.1:${server.address.port}/stream/PrivateMovieName.mp4?link=secretHash999"
            val served = proxy.prepare(
                receiverHost = "127.0.0.1",
                upstreamUrl = secretUpstream,
                mimeType = "video/mp4",
                headers = emptyMap(),
                contentLength = 123_456L,
                dlnaFeatures = "*",
                remuxMp4 = false,
                readAhead = false,
                allowLoopback = true,
                diagnosticCodec = "video/hevc+audio/ac3",
            )!!
            val conn = URL(served.url).openConnection() as HttpURLConnection
            conn.setRequestProperty("Range", "bytes=0-1023")
            val code = conn.responseCode
            conn.disconnect()
            assertEquals(502, code)
            val firstChunkLog = logs.firstOrNull { it.contains("First chunk rejected:") }
            assertNotNull("Expected first chunk failure diagnostic", firstChunkLog)
            assertTrue(firstChunkLog!!.contains("code=410"))
            assertTrue(firstChunkLog.contains("codec=video/hevc+audio/ac3"))
            assertTrue(firstChunkLog.contains("size=123456"))
            assertFalse(firstChunkLog.contains("127.0.0.1"))
            assertFalse(firstChunkLog.contains("PrivateMovieName"))
            assertFalse(firstChunkLog.contains("secretHash999"))
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `stalled upstream cancels cleanly without hanging`() = runBlocking {
        val server = HttpServer.create(InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 0)
        server.createContext("/stream/slow.mp4") { ex ->
            ex.responseHeaders.add("Content-Range", "bytes 0-99/1000")
            ex.responseHeaders.add("Content-Length", "100")
            ex.sendResponseHeaders(206, 100)
            // Send partial then stall
            ex.responseBody.write(byteArrayOf(1, 2, 3))
            ex.responseBody.flush()
            Thread.sleep(2_000)
            ex.close()
        }
        server.start()
        try {
            val served = proxy.prepare(
                receiverHost = "127.0.0.1",
                upstreamUrl = "http://127.0.0.1:${server.address.port}/stream/slow.mp4",
                mimeType = "video/mp4",
                headers = emptyMap(),
                contentLength = 1000L,
                dlnaFeatures = "*",
                remuxMp4 = false,
                readAhead = false,
                allowLoopback = true,
            )!!
            val reader = launch(Dispatchers.IO) {
                runCatching {
                    val conn = URL(served.url).openConnection() as HttpURLConnection
                    conn.readTimeout = 300
                    conn.inputStream.use { it.readBytes() }
                }
            }
            reader.join()
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `CastSessionState stays patient while chunks flow and expires on stall or hard cap`() {
        val state = CastSessionState()
        state.beginLoad(requestId = 1, nowMs = 0L, positionMs = 0L, maxLoadTimeoutMs = CastSessionState.ExtendedMaxLoadTimeoutMs)

        assertFalse(state.loadExpired(19_999L))
        state.noteActivity(19_000L)
        assertFalse(state.loadExpired(25_000L))
        state.noteActivity(60_000L)
        assertFalse(state.loadExpired(70_000L))
        state.noteActivity(120_000L)
        assertFalse(state.loadExpired(130_000L))
        // Exceeds extended hard limit even with activity
        assertTrue(state.loadExpired(CastSessionState.ExtendedMaxLoadTimeoutMs))

        val stalled = CastSessionState()
        stalled.beginLoad(requestId = 2, nowMs = 0L, positionMs = 0L)
        // Zero activity expires right at BaseLoadTimeoutMs
        assertTrue(stalled.loadExpired(CastSessionState.BaseLoadTimeoutMs))
    }

    @Test
    fun `internet format fallback candidates cover convertible reasons and wait until retries finish`() {
        assertTrue(FilmCastRules.isConvertibleFormatReason(FilmCastRules.Reason.HEVC))
        assertTrue(FilmCastRules.isConvertibleFormatReason(FilmCastRules.Reason.TEN_BIT))
        assertTrue(FilmCastRules.isConvertibleFormatReason(FilmCastRules.Reason.TOO_BIG))
        assertTrue(FilmCastRules.isConvertibleFormatReason(FilmCastRules.Reason.UNSAFE_AUDIO))
        assertFalse(FilmCastRules.isConvertibleFormatReason(FilmCastRules.Reason.DRM))
        assertFalse(FilmCastRules.isConvertibleFormatReason(FilmCastRules.Reason.BROKEN))

        val retries = FilmCastRules.SourceRetries(3)
        assertTrue(retries.tryNext())
        assertTrue(retries.tryNext())
        assertTrue(retries.tryNext())
        assertFalse(retries.tryNext())
    }
}
