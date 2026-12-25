// RadioForCast.kt

package com.mochyy.mochymusic.cast

import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSourceInputStream
import androidx.media3.datasource.DataSpec
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.atomic.AtomicBoolean

/** An open station: the stream, its answer headers (names in lowercase) and the address it really came from after redirects. */
class RadioConnection(val stream: InputStream, val headers: Map<String, String>, val finalUrl: String)

/** Opens an address the way the app opens radio (its own headers, plain http where the radio rule allows it). Called off the main thread. */
fun interface RadioOpener {
    @Throws(IOException::class)
    fun open(url: String, headers: Map<String, String>): RadioConnection
}

/** The opener the app uses: [factory] is the radio data source (see MusicService.radioDataSourceFactory). */
@UnstableApi
fun radioOpenerFor(factory: DataSource.Factory): RadioOpener = RadioOpener { url, headers ->
    val source = factory.createDataSource()
    val stream = DataSourceInputStream(source, DataSpec.Builder().setUri(url).setHttpRequestHeaders(headers).build())
    try {
        stream.open()
    } catch (e: IOException) {
        runCatching { stream.close() }
        throw e
    }
    val answer = HashMap<String, String>()
    source.responseHeaders.forEach { (name, values) -> values.firstOrNull()?.let { answer[name.lowercase()] = it } }
    RadioConnection(stream, answer, source.uri?.toString() ?: url)
}

/**
 * A live radio station as the tv takes it: an HLS list of 4 second pieces made on the phone (mp3 and aac, no re-encoding), or, for
 * a station that already is HLS, its own list rewritten to point at the bridge. Served by [CastMediaProxy.serveRoute] under [MainPath].
 * The station is read only while the tv asks for pieces: after [idleCloseMs] of silence it is closed, and it opens again when asked.
 */
class RadioForCast(
    private val stationUrl: String,
    private val knownHls: Boolean,
    private val opener: RadioOpener,
    scope: CoroutineScope,
    private val onTitle: (String) -> Unit = {},
    private val onGaveUp: () -> Unit = {},
    private val retryDelayMs: (Int) -> Long = { 1_000L shl it.coerceIn(0, 4) },
    private val idleCloseMs: Long = 60_000L,
    private val idleCheckMs: Long = 5_000L,
    private val startWaitMs: Long = 20_000L,
) : CastRoute {
    sealed interface Start {
        /** [segmentFormat] is what the tv's LOAD must say ("ts" for pieces made here) */
        class Ready(val segmentFormat: String) : Start

        /** a codec the tv can't take (Opus, Vorbis...) */
        object Unsupported : Start

        object Failed : Start
    }

    private val job = SupervisorJob(scope.coroutineContext[Job])
    // the station is read on the IO threads, never on the caller's (main) one
    private val own = CoroutineScope(scope.coroutineContext + job + Dispatchers.IO)
    private val closed = AtomicBoolean(false)
    private val wakeLock = Mutex()

    @Volatile private var lastAsk = System.currentTimeMillis()
    @Volatile private var live: LiveRadioHls? = null
    @Volatile private var pumpJob: Job? = null
    @Volatile private var sleeping = false
    @Volatile private var hlsTop: String? = null
    private val gaveUp = AtomicBoolean(false)

    // for a station that is HLS already: the addresses its lists gave out, by the name the tv asks for
    private val nameOfUrl = LinkedHashMap<String, String>()
    private val urlOfName = HashMap<String, String>()
    private var nameCount = 0

    /** Opens the station, works out what it is and waits until the tv can start. */
    suspend fun start(): Start = withContext(Dispatchers.IO) {
        try {
            val connection = opener.open(stationUrl, IcyHeader)
            val type = connection.headers["content-type"]?.substringBefore(';')?.trim()?.lowercase()
            val hls = knownHls || type in HlsTypes || connection.finalUrl.substringBefore('?').endsWith(".m3u8", ignoreCase = true)
            val result = if (hls) startHls(connection) else startStream(connection)
            if (result !is Start.Ready) close()
            result
        } catch (e: CancellationException) {
            close()
            throw e
        } catch (e: Exception) {
            close()
            Start.Failed
        }
    }

    private suspend fun startStream(connection: RadioConnection): Start {
        val metaInt = connection.headers["icy-metaint"]?.toIntOrNull() ?: 0
        val stream = IcyInputStream(connection.stream, metaInt, onTitle)
        try {
            val head = ByteArray(HeadBytes)
            var got = 0
            while (got < head.size) {
                val n = stream.read(head, got, head.size - got)
                if (n < 0) break
                got += n
            }
            val codec = AudioFrameSplitter.detect(head, got)
            if (codec == null) {
                runCatching { stream.close() }
                return if (got < 4) Start.Failed else Start.Unsupported
            }
            val pieces = LiveRadioHls(codec)
            pieces.feed(head, 0, got)
            live = pieces
            pumpJob = own.launch { runPump(pieces, stream) }
            own.launch { watchIdle() }
            if (!pieces.awaitSegments(2, startWaitMs)) return Start.Failed
            return Start.Ready("ts")
        } catch (e: Exception) {
            runCatching { stream.close() }
            throw e
        }
    }

    private fun startHls(connection: RadioConnection): Start {
        val text = connection.stream.use { readText(it) }
        if (!text.trimStart().startsWith("#EXTM3U")) return Start.Failed
        hlsTop = connection.finalUrl
        return Start.Ready(segmentFormatOf(text, connection.finalUrl))
    }

    // the format of the first piece, looking one list further when the first is a list of lists
    private fun segmentFormatOf(text: String, base: String): String {
        var body = text
        var from = base
        if (body.contains("#EXT-X-STREAM-INF")) {
            val variant = body.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() && !it.startsWith("#") } ?: return "ts"
            from = HlsParser.resolve(base, variant)
            body = try {
                opener.open(from, emptyMap()).stream.use { readText(it) }
            } catch (e: IOException) {
                return "ts"
            }
        }
        val piece = body.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() && !it.startsWith("#") } ?: return "ts"
        return when (extensionOf(piece)) {
            "aac" -> "aac"
            "mp3" -> "mp3"
            "m4s", "mp4", "m4a", "cmfa" -> "fmp4"
            else -> "ts"
        }
    }

    // reads the station until it drops, then opens it again (five failed tries in a row and it gives up); the tv's session stays as it is
    private suspend fun runPump(pieces: LiveRadioHls, first: InputStream?) {
        var stream = first
        var failures = 0
        while (currentCoroutineContext().isActive) {
            val before = pieces.segmentsProduced
            try {
                val input = stream ?: reopen()
                stream = null
                pieces.pump(input)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // counted below
            }
            if (!currentCoroutineContext().isActive) return
            failures = if (pieces.segmentsProduced > before) 0 else failures + 1
            if (failures >= MaxFailures) {
                if (gaveUp.compareAndSet(false, true)) onGaveUp()
                return
            }
            delay(retryDelayMs(failures))
            pieces.markDiscontinuity()
        }
    }

    private fun reopen(): InputStream {
        val connection = opener.open(stationUrl, IcyHeader)
        return IcyInputStream(connection.stream, connection.headers["icy-metaint"]?.toIntOrNull() ?: 0, onTitle)
    }

    // nobody asks for pieces (the tv is paused): the station is let go; the next ask opens it again
    private suspend fun watchIdle() {
        while (currentCoroutineContext().isActive) {
            delay(idleCheckMs)
            if (!sleeping && System.currentTimeMillis() - lastAsk > idleCloseMs) {
                sleeping = true
                pumpJob?.cancel()
            }
        }
    }

    private suspend fun wake(pieces: LiveRadioHls) {
        if (!sleeping) return
        wakeLock.withLock {
            if (!sleeping) return
            val before = pieces.segmentsProduced
            pieces.markDiscontinuity()
            pumpJob = own.launch { runPump(pieces, null) }
            sleeping = false
            pieces.awaitSegments((before + 1).toInt(), startWaitMs)
        }
    }

    override suspend fun reply(path: String): RouteReply? {
        if (closed.get()) return null
        lastAsk = System.currentTimeMillis()
        val pieces = live
        return if (pieces != null) liveReply(pieces, path) else hlsReply(path)
    }

    private suspend fun liveReply(pieces: LiveRadioHls, path: String): RouteReply? {
        wake(pieces)
        if (path == MainPath) {
            val list = pieces.playlist() ?: run {
                pieces.awaitSegments(1, 10_000L)
                pieces.playlist()
            } ?: return null
            return RouteReply(PlaylistType, list.toByteArray(Charsets.UTF_8))
        }
        val seq = SegmentName.matchEntire(path)?.groupValues?.get(1)?.toLongOrNull() ?: return null
        return pieces.segment(seq)?.let { RouteReply("video/mp2t", it) }
    }

    private suspend fun hlsReply(path: String): RouteReply? = withContext(Dispatchers.IO) {
        val url = if (path == MainPath) hlsTop else synchronized(this@RadioForCast) { urlOfName[path] }
        if (url == null) return@withContext null
        val connection = opener.open(url, IcyHeader.takeIf { path == MainPath }.orEmpty())
        val bytes = connection.stream.use { readBytes(it, MaxPieceBytes) }
        val asText = if (bytes.size >= 7 && String(bytes, 0, 7, Charsets.ISO_8859_1) == "#EXTM3U") String(bytes, Charsets.UTF_8) else null
        if (asText != null) {
            val base = connection.finalUrl
            val rewritten = HlsText.rewriteUris(asText, base) { absolute -> nameFor(absolute) ?: absolute }
            RouteReply(PlaylistType, rewritten.toByteArray(Charsets.UTF_8))
        } else {
            RouteReply(typeOfExtension(extensionOf(path)), bytes)
        }
    }

    // a name for an address a list gave out; only those names are served, nothing else is reachable through the bridge
    private fun nameFor(absolute: String): String? {
        if (!absolute.startsWith("http://", true) && !absolute.startsWith("https://", true)) return null
        synchronized(this) {
            nameOfUrl[absolute]?.let { return it }
            val ext = extensionOf(absolute.substringBefore('?').substringBefore('#')).takeIf { it.length in 1..5 } ?: "bin"
            val name = "p${nameCount++}.$ext"
            nameOfUrl[absolute] = name
            urlOfName[name] = absolute
            while (nameOfUrl.size > MaxNames) {
                val eldest = nameOfUrl.entries.first()
                nameOfUrl.remove(eldest.key)
                urlOfName.remove(eldest.value)
            }
            return name
        }
    }

    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        job.cancel()
        synchronized(this) {
            nameOfUrl.clear()
            urlOfName.clear()
        }
    }

    private fun readText(input: InputStream): String = String(readBytes(input, MaxListBytes), Charsets.UTF_8)

    private fun readBytes(input: InputStream, limit: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8 * 1024)
        while (out.size() < limit) {
            val n = input.read(buf)
            if (n < 0) break
            out.write(buf, 0, n)
        }
        if (out.size() >= limit) throw IOException("Piece too big")
        return out.toByteArray()
    }

    companion object {
        const val MainPath = "live.m3u8"
        const val PlaylistType = "application/vnd.apple.mpegurl"
        private const val HeadBytes = 8 * 1024
        private const val MaxFailures = 5
        private const val MaxNames = 600
        private const val MaxListBytes = 512 * 1024
        private const val MaxPieceBytes = 8 * 1024 * 1024
        private val IcyHeader = mapOf("Icy-MetaData" to "1")
        private val SegmentName = Regex("""seg(\d{1,18})\.ts""")
        private val HlsTypes = setOf("application/vnd.apple.mpegurl", "application/x-mpegurl", "audio/mpegurl", "audio/x-mpegurl")

        private fun extensionOf(path: String): String = path.substringAfterLast('/').substringAfterLast('.', "").lowercase()

        private fun typeOfExtension(ext: String): String = when (ext) {
            "ts" -> "video/mp2t"
            "aac" -> "audio/aac"
            "mp3" -> "audio/mpeg"
            "m4s", "mp4", "m4a", "cmfa" -> "audio/mp4"
            else -> "application/octet-stream"
        }
    }
}
