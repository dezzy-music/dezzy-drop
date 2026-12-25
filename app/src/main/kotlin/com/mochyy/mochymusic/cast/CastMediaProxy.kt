// CastMediaProxy.kt

package com.mochyy.mochymusic.cast

import com.mochyy.mochymusic.utils.AppProxy
import com.mochyy.mochymusic.utils.LanHttpClient
import com.mochyy.mochymusic.backend.CatalogBackend
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import timber.log.Timber
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.io.IOException
import java.io.OutputStream
import java.io.RandomAccessFile
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.security.SecureRandom
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.BlockingQueue
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutionException
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.SynchronousQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.net.SocketTimeoutException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.launch
import kotlinx.coroutines.async
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.TimeUnit

// tiny lan http media proxy started only while casting, it solves four reasons samsung and othr dlna tvs fail with format not supported, it serves plain http with a clean extension, answers head requests with the content length and dlna headers without sending head to googlevideo which answers 403, attaches youtube's origin, referer and user agent headers upstream, and remuxes dash fragmented mp4 into a plain faststart m4a so tv parsers play and seek cleanly
class CastMediaProxy(
    private val cacheDir: File,
    private val httpClient: OkHttpClient = AppProxy.sharedClient.newBuilder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .followSslRedirects(false)
        .followRedirects(false)
        .build(),
    // how many entries it keeps at once: one song takes one, a video with its sound, manifest and cover takes four
    private val maxEntries: Int = 3,
    // whether the app lets plain http reach this host (its network security rule); https is always allowed
    private val cleartextAllowed: (String) -> Boolean = { false },
) {
    data class ServedTrack(
        val url: String,
        val mimeType: String,
        val contentLength: Long,
        val dlnaFeatures: String,
        // the entries this one is made of (a manifest's picture, sound and cover): they stay as long as it does
        val children: List<ServedTrack> = emptyList(),
    )

    data class Upstream(val url: String, val headers: Map<String, String>)

    /** notified whenever a non-loopback client sends a media request to the bridge */
    @Volatile var onClientActivity: (() -> Unit)? = null

    /** when set, only this address (and the phone itself) may read from the bridge: the computer a file was sent to */
    @Volatile var onlyClient: String? = null

    private sealed interface Entry {
        val token: String
        val mimeType: String
        val dlnaFeatures: String

        /** called once when the bridge lets go of the entry (removed, or the bridge stopped) */
        fun dispose() = Unit

        /** a source read at any byte offset (a content:// file, a song kept in the cache); [open] returns a stream that starts at that offset */
        class Opened(
            override val token: String,
            override val mimeType: String,
            override val dlnaFeatures: String,
            val length: Long,
            val open: (Long) -> InputStream?,
            private val release: (() -> Unit)?,
            val loopbackOnly: Boolean = false,
        ) : Entry {
            private val done = AtomicBoolean(false)
            override fun dispose() {
                if (done.compareAndSet(false, true)) runCatching { release?.invoke() }
            }
        }

        /** something made on the fly, answered piece by piece under /media/token/path */
        class Route(override val token: String, val route: CastRoute) : Entry {
            override val mimeType = "application/octet-stream"
            override val dlnaFeatures = "*"
            private val done = AtomicBoolean(false)
            private val logLock = Any()
            private var loggedPlaylist = false
            private var loggedInit = false
            private var segLogsRemaining = 5

            fun claimLog(path: String): String? = synchronized(logLock) {
                when {
                    path == "index.m3u8" -> if (!loggedPlaylist) { loggedPlaylist = true; path } else null
                    path == "init.mp4" -> if (!loggedInit) { loggedInit = true; path } else null
                    SegmentLogPattern.matches(path) -> if (segLogsRemaining-- > 0) path else null
                    else -> null
                }
            }

            override fun dispose() {
                if (done.compareAndSet(false, true)) runCatching { route.close() }
            }
        }

        data class LocalFile(
            override val token: String,
            override val mimeType: String,
            override val dlnaFeatures: String,
            val file: File,
            val owned: Boolean = false,
        ) : Entry

        class Memory(
            override val token: String,
            override val mimeType: String,
            override val dlnaFeatures: String,
            val bytes: ByteArray,
        ) : Entry

        data class RemoteStream(
            override val token: String,
            override val mimeType: String,
            override val dlnaFeatures: String,
            @Volatile var upstream: Upstream,
            @Volatile var contentLength: Long,
            val refresh: (() -> Upstream?)?,
            val allowLoopback: Boolean = false,
            val loopbackOnly: Boolean = false,
            val customClient: OkHttpClient? = null,
            val customOwnHost: String? = null,
            val diagnosticCodec: String? = null,
        ) : Entry {
            var refreshCount = 0
            val firstChunkLogged = AtomicBoolean(false)

            // the next pieces, brought before the tv asks for them; only for a video
            @Volatile var readAhead: ReadAhead? = null

            override fun dispose() {
                readAhead?.close()
            }
        }
    }

    @Volatile private var serverSocket: ServerSocket? = null
    private var workers: ExecutorService? = null
    private val entries = LinkedHashMap<String, Entry>()
    private val readers = HashMap<String, Int>()
    private var activeTokens: Set<String> = emptySet()
    private val clients = ConcurrentHashMap.newKeySet<Socket>()
    private val calls = ConcurrentHashMap.newKeySet<Call>()
    private val ownedFiles = ArrayList<File>()
    private val fileLock = Any()

    // a piece of a video that stops arriving is asked for again soon, while there is still some kept for the tv
    private val aheadClient by lazy { httpClient.newBuilder().readTimeout(AheadReadTimeoutMs, TimeUnit.MILLISECONDS).build() }
    private val loopbackHttpClient by lazy {
        httpClient.newBuilder()
            .proxy(java.net.Proxy.NO_PROXY)
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(90, TimeUnit.SECONDS)
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
    }
    private val loopbackAheadClient by lazy {
        loopbackHttpClient.newBuilder().readTimeout(LoopbackAheadReadTimeoutMs, TimeUnit.MILLISECONDS).build()
    }
    private val aheadPool by lazy { daemonPool(AheadThreads, AheadThreads, LinkedBlockingQueue(), "CastProxy-ahead") }
    private val urgentPool by lazy { daemonPool(0, Int.MAX_VALUE, SynchronousQueue(), "CastProxy-read") }
    private val slowNotedAt = AtomicLong(0L)
    private val dryNotedAt = AtomicLong(0L)

    // where a route's suspend answer runs while a bridge thread waits for it, so no thread blocks a coroutine
    private val routeScope = CoroutineScope(
        SupervisorJob() + Dispatchers.IO + CoroutineExceptionHandler { _, failure ->
            Timber.tag("DezzyCast").d("Bridge route task ended: %s", failure.javaClass.simpleName)
        },
    )

    val port: Int get() = serverSocket?.localPort ?: -1

    @Synchronized
    fun ensureStarted(): Int {
        serverSocket?.takeIf { !it.isClosed }?.let { return it.localPort }
        // sweep leftover temp files from prior crashes or killed sessions before serving anything new
        cleanStaleFiles(keep = null)
        val server = ServerSocket(0)
        serverSocket = server
        com.mochyy.mochymusic.utils.OwnPorts.add(server.localPort)
        // allow idle cast proxy threads to retire instead of holding 8 permanent threads after casting goes quiet
        val pool = java.util.concurrent.ThreadPoolExecutor(
            MaxConnections,
            MaxConnections,
            30L,
            java.util.concurrent.TimeUnit.SECONDS,
            ArrayBlockingQueue(MaxConnections),
        ) { r ->
            Thread(r, "CastProxy-conn").apply { isDaemon = true }
        }.apply { allowCoreThreadTimeOut(true) }
        workers = pool
        Thread({ acceptLoop(server, pool) }, "CastProxy-accept").apply { isDaemon = true }.start()
        Timber.tag("DezzyCast").d("Bridge started")
        return server.localPort
    }

    @Synchronized
    fun stop() {
        routeScope.coroutineContext.cancelChildren()
        val gone = entries.values.toList()
        entries.clear()
        gone.forEach { it.dispose() }
        readers.clear()
        activeTokens = emptySet()
        serverSocket?.let { com.mochyy.mochymusic.utils.OwnPorts.remove(it.localPort) }
        runCatching { serverSocket?.close() }
        serverSocket = null
        clients.forEach { runCatching { it.close() } }
        clients.clear()
        calls.forEach { it.cancel() }
        calls.clear()
        workers?.shutdownNow()
        workers = null
        deleteOwnedFiles()
    }

    // prepares the upstream url to be served on the lan to the receiver host, when remux is true and the stream is an mp4 under the max buffer size it downloads and remuxes fragmented dash mp4 into a faststart m4a file and otherwise streams through on the fly
    suspend fun prepare(
        receiverHost: String,
        upstreamUrl: String,
        mimeType: String,
        headers: Map<String, String>,
        contentLength: Long,
        dlnaFeatures: String,
        remuxMp4: Boolean,
        refresh: (() -> Upstream?)? = null,
        // for a video: keeps the next few pieces ready in memory. The source has to answer byte ranges
        readAhead: Boolean = false,
        allowLoopback: Boolean = false,
        loopbackOnly: Boolean = false,
        customClient: OkHttpClient? = null,
        customOwnHost: String? = null,
        diagnosticCodec: String? = null,
    ): ServedTrack? = withContext(Dispatchers.IO) {
        val parsedUpstream = upstreamUrl.toHttpUrlOrNull()
        val upstreamAllowed = parsedUpstream != null && (
            parsedUpstream.isHttps ||
                cleartextAllowed(parsedUpstream.host) ||
                (allowLoopback && isLoopbackHost(parsedUpstream.host))
        )
        if (!upstreamAllowed) {
            Timber.tag("DezzyCast").w("Bridge refused non-HTTPS source")
            return@withContext null
        }
        val localIp = if (loopbackOnly) "127.0.0.1" else lanAddress(receiverHost) ?: return@withContext null
        val server = synchronized(this@CastMediaProxy) {
            ensureStarted()
            serverSocket
        } ?: return@withContext null
        val listeningPort = server.localPort
        val token = generateToken()
        val cleanMime = mimeType.substringBefore(';').trim().ifBlank { "audio/mp4" }
        val ext = extensionFor(cleanMime)

        val isMp4 = cleanMime.equals("audio/mp4", ignoreCase = true) ||
            cleanMime.equals("audio/m4a", ignoreCase = true) ||
            cleanMime.equals("audio/x-m4a", ignoreCase = true)

        if (remuxMp4) Timber.tag("DezzyCast").w("Join check: %s, %d bytes", cleanMime, contentLength)
        if (remuxMp4 && isMp4 && (contentLength <= 0L || contentLength <= MaxBufferBytes)) {
            val joinBegan = System.currentTimeMillis()
            val preparedFile = runCatching { downloadAndRemux(upstreamUrl, headers, token, contentLength) }
                .onFailure {
                    if (it is kotlinx.coroutines.CancellationException) throw it
                    Timber.tag("DezzyCast").w("Bridge remux failed: %s %s", it.javaClass.simpleName, it.message?.take(120))
                }
                .getOrNull()
            Timber.tag("DezzyCast").w("Joined audio: %d bytes, download + join took %d ms", preparedFile?.length() ?: -1L, System.currentTimeMillis() - joinBegan)
            if (preparedFile != null && preparedFile.length() > 0L) {
                val entry = Entry.LocalFile(token, cleanMime, dlnaFeatures, preparedFile, owned = true)
                if (!replaceEntry(server, entry)) {
                    forgetFile(preparedFile)
                    return@withContext null
                }
                val url = "http://$localIp:$listeningPort/media/$token.$ext"
                return@withContext ServedTrack(url, cleanMime, preparedFile.length(), dlnaFeatures)
            }
        }

        val initialClient = selectUpstreamClient(
            upstreamUrl = upstreamUrl,
            allowLoopback = allowLoopback,
            customClient = customClient,
            customOwnHost = customOwnHost,
            forAhead = false,
        )
        val probeBegan = System.currentTimeMillis()
        val resolvedLength = if (contentLength > 0L) contentLength else probeLength(upstreamUrl, headers, initialClient, allowLoopback)
        if (contentLength <= 0L) Timber.tag("DezzyCast").w("Length probe took %d ms", System.currentTimeMillis() - probeBegan)
        val entry = Entry.RemoteStream(
            token = token,
            mimeType = cleanMime,
            dlnaFeatures = dlnaFeatures,
            upstream = Upstream(upstreamUrl, headers),
            contentLength = resolvedLength,
            refresh = refresh,
            allowLoopback = allowLoopback,
            loopbackOnly = loopbackOnly,
            customClient = customClient?.newBuilder()?.followRedirects(false)?.followSslRedirects(false)?.build(),
            customOwnHost = customOwnHost,
            diagnosticCodec = diagnosticCodec,
        )
        if (readAhead && resolvedLength > 0L) {
            entry.readAhead = ReadAhead(resolvedLength, aheadPool, urgentPool) { start, end, into -> readPiece(entry, start, end, into) }
        }
        if (!replaceEntry(server, entry)) return@withContext null
        val url = "http://$localIp:$listeningPort/media/$token.$ext"
        ServedTrack(url, cleanMime, resolvedLength, dlnaFeatures)
    }

    /** Serves an already-present local file over LAN HTTP (also useful for tests). */
    @Synchronized
    fun serveLocalFile(
        localIp: String,
        file: File,
        mimeType: String,
        dlnaFeatures: String = DefaultDlnaFeatures,
    ): ServedTrack {
        val listeningPort = ensureStarted()
        val token = generateToken()
        val ext = extensionFor(mimeType)
        val server = checkNotNull(serverSocket)
        check(replaceEntry(server, Entry.LocalFile(token, mimeType, dlnaFeatures, file))) {
            "All Cast media entries are busy"
        }
        return ServedTrack(
            url = "http://$localIp:$listeningPort/media/$token.$ext",
            mimeType = mimeType,
            contentLength = file.length(),
            dlnaFeatures = dlnaFeatures,
        )
    }

    /** Serves text or bytes made on the phone, like a dash manifest; [children] are the entries it points to and live with it. */
    suspend fun serveBytes(
        receiverHost: String,
        bytes: ByteArray,
        mimeType: String,
        children: List<ServedTrack> = emptyList(),
    ): ServedTrack? = withContext(Dispatchers.IO) {
        val localIp = localAddressFor(receiverHost) ?: return@withContext null
        val server = synchronized(this@CastMediaProxy) {
            ensureStarted()
            serverSocket
        } ?: return@withContext null
        val token = generateToken()
        val clean = mimeType.substringBefore(';').trim()
        if (!replaceEntry(server, Entry.Memory(token, clean, "*", bytes))) return@withContext null
        ServedTrack("http://$localIp:${server.localPort}/media/$token.${extensionFor(clean)}", clean, bytes.size.toLong(), "*", children)
    }

    @Synchronized
    fun activate(track: ServedTrack) {
        activeTokens = (listOf(track) + track.children).map(::tokenOf).filter(entries::containsKey).toSet()
    }

    /** Protects an additional track (e.g. Chromecast QUEUE_INSERT next item) from eviction alongside the active track. */
    fun keepActiveAlso(track: ServedTrack) {
        val extra = (listOf(track) + track.children).map(::tokenOf).filter(entries::containsKey)
        activeTokens = activeTokens + extra
    }

    @Synchronized
    fun discard(track: ServedTrack) {
        (listOf(track) + track.children).map(::tokenOf).forEach { token ->
            if (token !in activeTokens && token !in readers) removeEntry(token)
        }
    }

    @Synchronized
    internal fun discardLoopback(track: ServedTrack) {
        val token = tokenOf(track)
        val entry = entries[token]
        val isLoopback = (entry as? Entry.Opened)?.loopbackOnly == true ||
            (entry as? Entry.RemoteStream)?.loopbackOnly == true
        if (isLoopback) removeEntry(token)
    }

    // /media/<token>.<ext> for a file, /media/<token>/<path> for a route
    private fun tokenOf(track: ServedTrack): String =
        track.url.substringAfter("/media/", "").substringBefore('/').substringBefore('.')

    private fun lanAddress(receiverHost: String): String? =
        localAddressFor(receiverHost) ?: receiverHost.takeIf { it == "127.0.0.1" }

    private fun startedServer(): ServerSocket? = synchronized(this) {
        ensureStarted()
        serverSocket
    }

    /** Renders the crisp 1280x720 Chromecast-matching ambient background JPEG for Roku. */
    suspend fun serveAmbientBackground(
        receiverHost: String,
        imageBytes: ByteArray?,
        fallbackColors: List<String> = emptyList(),
    ): ServedTrack? = withContext(Dispatchers.IO) {
        val jpg = TvAmbientRenderer.renderJpeg(imageBytes, fallbackColors) ?: return@withContext null
        serveBytes(receiverHost, jpg, "image/jpeg")
    }

    /** Serves the compact beat & energy map JSON ("mapa de ritmo") for RING and PULSE visualizers. */
    suspend fun serveBeatMap(
        receiverHost: String,
        jsonBytes: ByteArray,
    ): ServedTrack? = serveBytes(receiverHost, jsonBytes, "application/json")

    /** Serves the current user-chosen monochrome brand mark PNG for TVs. */
    suspend fun serveBrandMark(
        receiverHost: String,
        pngBytes: ByteArray,
        versionTag: Long,
    ): ServedTrack? {
        val track = serveBytes(receiverHost, pngBytes, "image/png") ?: return null
        return track.copy(url = "${track.url}?v=$versionTag")
    }

    /** Legacy name kept for callers; now renders the crisp 1280x720 ambient background instead of stretching 16x9. */
    suspend fun serveTinyCover(
        receiverHost: String,
        imageBytes: ByteArray,
    ): ServedTrack? = serveAmbientBackground(receiverHost, imageBytes)

    /**
     * Serves something made on the fly: the tv asks for http://ip:port/media/<token>/<path> and [route] answers each path.
     * [mainPath] is the one the tv opens first (a playlist). The route is closed once, when the entry goes, the bridge stops
     * or it could not be registered. Null when nothing could be served.
     */
    suspend fun serveRoute(
        receiverHost: String,
        route: CastRoute,
        mainPath: String,
        mimeType: String,
        children: List<ServedTrack> = emptyList(),
    ): ServedTrack? = withContext(Dispatchers.IO) {
        var registered = false
        try {
            val ip = lanAddress(receiverHost) ?: return@withContext null
            val path = mainPath.trim('/').takeIf(::isSafeRoutePath) ?: return@withContext null
            val server = startedServer() ?: return@withContext null
            val token = generateToken()
            if (!replaceEntry(server, Entry.Route(token, route))) return@withContext null
            registered = true
            ServedTrack("http://$ip:${server.localPort}/media/$token/$path", mimeType.substringBefore(';').trim(), -1L, "*", children)
        } finally {
            if (!registered) runCatching { route.close() }
        }
    }

    /** Serves a source read at any offset, [length] bytes long (content://, a song in the cache); [release] runs once when the bridge lets go of it. */
    suspend fun serveOpener(
        receiverHost: String,
        mimeType: String,
        length: Long,
        open: (Long) -> InputStream?,
        release: (() -> Unit)? = null,
        dlnaFeatures: String = DefaultDlnaFeatures,
        loopbackOnly: Boolean = false,
    ): ServedTrack? = withContext(Dispatchers.IO) {
        var registered = false
        try {
            val ip = if (loopbackOnly) "127.0.0.1" else lanAddress(receiverHost) ?: return@withContext null
            if (length <= 0L) return@withContext null
            val server = startedServer() ?: return@withContext null
            val token = generateToken()
            val clean = mimeType.substringBefore(';').trim().ifBlank { "audio/mp4" }
            if (!replaceEntry(server, Entry.Opened(token, clean, dlnaFeatures, length, open, release, loopbackOnly))) return@withContext null
            registered = true
            ServedTrack("http://$ip:${server.localPort}/media/$token.${extensionFor(clean)}", clean, length, dlnaFeatures)
        } finally {
            if (!registered) runCatching { release?.invoke() }
        }
    }

    /** Serves a file the bridge now owns (a conversion): it is deleted when the bridge lets go of it, or at once when it can't be served. */
    suspend fun serveOwnedFile(receiverHost: String, file: File, mimeType: String): ServedTrack? = withContext(Dispatchers.IO) {
        var registered = false
        try {
            val ip = lanAddress(receiverHost) ?: return@withContext null
            val server = startedServer() ?: return@withContext null
            val token = generateToken()
            val clean = mimeType.substringBefore(';').trim().ifBlank { "audio/mp4" }
            trackFile(file)
            if (!replaceEntry(server, Entry.LocalFile(token, clean, DefaultDlnaFeatures, file, owned = true))) return@withContext null
            registered = true
            ServedTrack("http://$ip:${server.localPort}/media/$token.${extensionFor(clean)}", clean, file.length(), DefaultDlnaFeatures)
        } finally {
            if (!registered) forgetFile(file)
        }
    }

    private fun isSafeRoutePath(path: String): Boolean =
        path.isNotEmpty() && path.length <= 200 && path.none { it < ' ' || it == '?' || it == '#' || it == '\\' } &&
            path.split('/').none { it == ".." || it.isEmpty() }

    private suspend fun downloadAndRemux(
        url: String,
        headers: Map<String, String>,
        token: String,
        knownLength: Long,
    ): File? {
        cacheDir.mkdirs()
        val raw = File(cacheDir, "cast_raw_$token.m4a")
        val remuxed = File(cacheDir, "cast_play_$token.m4a")
        trackFile(raw)
        trackFile(remuxed)
        var activeCall: Call? = null
        try {
            val probeBegan = System.currentTimeMillis()
            val resolvedTotal = if (knownLength > 0L) knownLength else probeLength(url, headers)
            if (knownLength <= 0L) Timber.tag("DezzyCast").w("Roku length probe took %d ms", System.currentTimeMillis() - probeBegan)
            if (resolvedTotal > MaxBufferBytes) {
                forgetFile(raw)
                forgetFile(remuxed)
                return null
            }
            var total = 0L
            FileOutputStream(raw).use { out ->
                val buf = ByteArray(64 * 1024)
                if (resolvedTotal > 0L) {
                    // pulls the file in a few ranged pieces at once, each written at its own place in the file
                    val startMs = System.currentTimeMillis()
                    Timber.tag("DezzyCast").w("Roku download start: %d bytes", resolvedTotal)
                    val piece = (resolvedTotal / ParallelPieces + 1L).coerceIn(256L * 1024L, 4L * 1024L * 1024L)
                    val starts = (0L until resolvedTotal step piece).toList()
                    val calls = java.util.concurrent.ConcurrentLinkedQueue<Call>()
                    val allOk = try {
                        kotlinx.coroutines.coroutineScope scope@{
                            val gate = kotlinx.coroutines.sync.Semaphore(ParallelPieces)
                            starts.map { st ->
                                this@scope.async(Dispatchers.IO) {
                                    gate.acquire()
                                    try {
                                        val en = (st + piece - 1L).coerceAtMost(resolvedTotal - 1L)
                                        fetch(url, headers, "bytes=$st-$en") { calls.add(it) }.use { resp ->
                                            if (!resp.isSuccessful && resp.code != 206) {
                                                Timber.tag("DezzyCast").w("Bridge upstream HTTP %d", resp.code)
                                                return@use false
                                            }
                                            val input = resp.body.byteStream()
                                            val pbuf = ByteArray(64 * 1024)
                                            var pos = st
                                            RandomAccessFile(raw, "rw").use { raf ->
                                                raf.seek(st)
                                                while (pos <= en) {
                                                    currentCoroutineContext().ensureActive()
                                                    val n = input.read(pbuf, 0, minOf(pbuf.size.toLong(), en - pos + 1L).toInt())
                                                    if (n < 0) break
                                                    raf.write(pbuf, 0, n)
                                                    pos += n
                                                }
                                            }
                                            pos > en
                                        }
                                    } finally {
                                        gate.release()
                                    }
                                }
                            }.map { it.await() }.all { it }
                        }
                    } catch (t: Throwable) {
                        calls.forEach { runCatching { it.cancel() } }
                        throw t
                    }
                    Timber.tag("DezzyCast").w("Roku download end: %d ms", System.currentTimeMillis() - startMs)
                    if (!allOk) {
                        forgetFile(raw)
                        forgetFile(remuxed)
                        return null
                    }
                    total = resolvedTotal
                } else {
                    val ok = fetch(url, headers, null) { activeCall = it }.use { resp ->
                        if (!resp.isSuccessful) {
                            Timber.tag("DezzyCast").w("Bridge upstream HTTP %d", resp.code)
                            return@use false
                        }
                        val body = resp.body
                        if (body.contentLength() > MaxBufferBytes) return@use false
                        val input = body.byteStream()
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val n = input.read(buf)
                            if (n < 0) break
                            total += n
                            if (total > MaxBufferBytes) return@use false
                            out.write(buf, 0, n)
                        }
                        true
                    }
                    activeCall = null
                    if (!ok) {
                        forgetFile(raw)
                        forgetFile(remuxed)
                        return null
                    }
                }
            }

            currentCoroutineContext().ensureActive()
            val joinStart = System.currentTimeMillis()
            val didRemux = runCatching { Fmp4Remuxer.remuxIfFragmented(raw, remuxed) }
                .onFailure { Timber.tag("DezzyCast").w("Bridge remux error: %s", it.javaClass.simpleName) }
                .getOrDefault(false)
            Timber.tag("DezzyCast").w("Roku join took %d ms", System.currentTimeMillis() - joinStart)

            return if (didRemux && remuxed.length() > 0L) {
                forgetFile(raw)
                remuxed
            } else {
                forgetFile(remuxed)
                raw
            }
        } catch (t: Throwable) {
            runCatching { activeCall?.cancel() }
            forgetFile(raw)
            forgetFile(remuxed)
            throw t
        }
    }

    private fun selectUpstreamClient(
        upstreamUrl: String,
        allowLoopback: Boolean,
        customClient: OkHttpClient?,
        customOwnHost: String?,
        forAhead: Boolean,
    ): OkHttpClient {
        val host = upstreamUrl.toHttpUrlOrNull()?.host
        if (allowLoopback && host != null && isLoopbackHost(host)) {
            return if (forAhead) loopbackAheadClient else loopbackHttpClient
        }
        if (customClient != null && customOwnHost != null && host != null && host.equals(customOwnHost, ignoreCase = true)) {
            return if (forAhead) customClient.newBuilder().readTimeout(AheadReadTimeoutMs, TimeUnit.MILLISECONDS).build() else customClient
        }
        return if (forAhead) aheadClient else httpClient
    }

    private fun probeLength(
        url: String,
        headers: Map<String, String>,
        client: OkHttpClient = httpClient,
        allowLoopback: Boolean = false,
    ): Long {
        // googlevideo rejects HEAD with 403, so probe with a 1-byte ranged GET instead.
        return runCatching {
            fetch(url, headers, "bytes=0-0", client = client, allowLoopback = allowLoopback).use { resp ->
                val contentRange = resp.header("Content-Range")
                val totalFromRange = contentRange?.substringAfter('/', "")?.trim()?.toLongOrNull()
                if (totalFromRange != null && totalFromRange > 0L) return@use totalFromRange
                if (resp.code == 200) resp.body.contentLength().takeIf { it > 0L } ?: -1L else -1L
            }
        }.getOrDefault(-1L)
    }

    /**
     * Opens [url] following redirects by hand (up to 5). A hop to another host or port goes without the source's own headers and
     * cookies, so a podcast host's tracking redirect never receives what was meant for the first host.
     */
    private fun fetch(
        url: String,
        headers: Map<String, String>,
        range: String?,
        client: OkHttpClient = httpClient,
        allowLoopback: Boolean = false,
        customOwnHost: String? = null,
        customClient: OkHttpClient? = null,
        onCall: (Call) -> Unit = {},
    ): Response {
        var currentUrl = url
        var currentHeaders = headers
        repeat(MaxRedirects + 1) {
            val activeClient = if (customClient != null || allowLoopback) {
                val host = currentUrl.toHttpUrlOrNull()?.host
                when {
                    allowLoopback && host != null && isLoopbackHost(host) -> loopbackHttpClient
                    customClient != null && customOwnHost != null && host != null && host.equals(customOwnHost, ignoreCase = true) -> customClient
                    else -> client
                }
            } else {
                client
            }
            val call = activeClient.newCall(buildUpstreamRequest(currentUrl, currentHeaders, range))
            onCall(call)
            val response = call.execute()
            if (response.code !in RedirectCodes) return response
            val from = response.request.url
            val next = response.header("Location")?.let { from.resolve(it) }
            response.close()
            val allowedNext = next != null && (
                next.isHttps ||
                    cleartextAllowed(next.host) ||
                    (allowLoopback && isLoopbackHost(next.host))
                )
            if (!allowedNext) throw IOException("Redirect not followed")
            if (next!!.host != from.host || next.port != from.port) currentHeaders = emptyMap()
            currentUrl = next.toString()
        }
        throw IOException("Too many redirects")
    }

    private fun buildUpstreamRequest(url: String, headers: Map<String, String>, rangeHeader: String?): Request {
        val builder = Request.Builder().get().url(url).header("Accept-Encoding", "identity")
        headers.forEach { (k, v) -> builder.header(k, v) }
        if (rangeHeader != null) builder.header("Range", rangeHeader)
        // Never send the user's Google/YouTube cookies to non-YouTube third-party stream servers
        if (shouldAttachYouTubeCookie(url)) {
            CatalogBackend.cookie?.let { cookie ->
                if (headers.keys.none { it.equals("Cookie", ignoreCase = true) }) {
                    builder.header("Cookie", cookie)
                }
            }
        }
        return builder.build()
    }

    private fun acceptLoop(server: ServerSocket, pool: ExecutorService) {
        while (!server.isClosed) {
            val client = try {
                server.accept()
            } catch (_: SocketException) {
                break
            } catch (e: Exception) {
                Timber.tag("DezzyCast").d("Bridge accept ended: %s", e.javaClass.simpleName)
                continue
            }
            synchronized(this) {
                if (server !== serverSocket) {
                    client.close()
                    return
                }
                clients.add(client)
                try {
                    pool.execute {
                        try {
                            serve(client)
                        } finally {
                            clients.remove(client)
                        }
                    }
                } catch (_: RejectedExecutionException) {
                    clients.remove(client)
                    runCatching { client.close() }
                }
            }
        }
    }

    private fun serve(socket: Socket) {
        socket.use { conn ->
            runCatching {
                if (!LanHttpClient.isLocalOrLoopbackAddress(conn.inetAddress)) return
                onlyClient?.let { only ->
                    if (!conn.inetAddress.isLoopbackAddress && conn.inetAddress.hostAddress != only) return
                }
                conn.soTimeout = ReadTimeoutMs
                val input = BufferedInputStream(conn.getInputStream())
                val requestLine = readLine(input) ?: return
                val parts = requestLine.split(' ')
                if (parts.size < 2) return
                val method = parts[0].uppercase()
                val rawPath = parts[1].substringBefore('?')
                val reqHeaders = HashMap<String, String>()
                var headerCount = 0
                while (true) {
                    val line = readLine(input) ?: break
                    if (line.isEmpty()) break
                    if (++headerCount > MaxHeaderCount) return
                    val colon = line.indexOf(':')
                    if (colon > 0) reqHeaders[line.substring(0, colon).trim().lowercase()] = line.substring(colon + 1).trim()
                }

                val out = conn.getOutputStream().buffered(64 * 1024)
                if (method == "OPTIONS") {
                    writeResponseHead(out, 200, "text/plain", 0L, null, DefaultDlnaFeatures)
                    out.flush()
                    return
                }
                if (method != "GET" && method != "HEAD") {
                    writeSimpleStatus(out, 405, "Method Not Allowed")
                    return
                }

                val afterMedia = rawPath.takeIf { it.startsWith("/media/") }?.removePrefix("/media/") ?: ""
                val reqToken = afterMedia.substringBefore('/').substringBefore('.')
                val entry = acquireEntry(reqToken)
                if (entry == null) {
                    writeSimpleStatus(out, 404, "Not Found")
                    return
                }

                val isInternalLoopback = (entry is Entry.Opened && entry.loopbackOnly) ||
                    (entry is Entry.RemoteStream && entry.loopbackOnly)
                if (!isInternalLoopback) {
                    onClientActivity?.invoke()
                }
                try {
                    when (entry) {
                        is Entry.LocalFile -> serveLocal(entry, method, reqHeaders["range"], out)
                        is Entry.Memory -> serveMemory(entry, method, reqHeaders["range"], out)
                        is Entry.RemoteStream -> if (!entry.loopbackOnly || conn.inetAddress.isLoopbackAddress) {
                            serveRemote(entry, method, reqHeaders["range"], out)
                        } else {
                            writeSimpleStatus(out, 404, "Not Found")
                        }
                        is Entry.Opened -> if (!entry.loopbackOnly || conn.inetAddress.isLoopbackAddress) {
                            serveOpened(entry, method, reqHeaders["range"], out)
                        } else {
                            writeSimpleStatus(out, 404, "Not Found")
                        }
                        is Entry.Route -> {
                            val gone = {
                                try {
                                    conn.soTimeout = 1
                                    input.read() < 0
                                } catch (_: SocketTimeoutException) {
                                    false
                                } catch (_: IOException) {
                                    true
                                }
                            }
                            serveRouteEntry(entry, afterMedia.substringAfter('/', ""), method, reqHeaders["range"], out, gone)
                        }
                    }
                } finally {
                    releaseEntry(entry.token)
                }
                out.flush()
            }.onFailure {
                if (it !is SocketException) Timber.tag("DezzyCast").d("Bridge connection ended: %s", it.javaClass.simpleName)
            }
        }
    }

    private fun serveLocal(entry: Entry.LocalFile, method: String, rangeHeader: String?, out: OutputStream) {
        val file = entry.file
        if (!file.exists()) {
            writeSimpleStatus(out, 404, "Not Found")
            return
        }
        val total = file.length()
        val range = parseRange(rangeHeader, total)
        if (rangeHeader != null && range == null) {
            writeUnsatisfiable(out, total)
            return
        }
        if (range != null) {
            val (start, end) = range
            if (start >= total || start > end) {
                writeUnsatisfiable(out, total)
                return
            }
            val length = end - start + 1L
            writeResponseHead(
                out = out,
                status = 206,
                contentType = entry.mimeType,
                contentLength = length,
                contentRange = "bytes $start-$end/$total",
                dlnaFeatures = entry.dlnaFeatures,
            )
            if (method == "HEAD") return
            streamFileSlice(file, start, length, out)
        } else {
            writeResponseHead(
                out = out,
                status = 200,
                contentType = entry.mimeType,
                contentLength = total,
                contentRange = null,
                dlnaFeatures = entry.dlnaFeatures,
            )
            if (method == "HEAD") return
            streamFileSlice(file, 0L, total, out)
        }
    }

    private fun serveMemory(entry: Entry.Memory, method: String, rangeHeader: String?, out: OutputStream): Pair<Int, Long> {
        val total = entry.bytes.size.toLong()
        val range = parseRange(rangeHeader, total)
        if (rangeHeader != null && (range == null || range.first >= total || range.first > range.second)) {
            writeUnsatisfiable(out, total)
            return 416 to 0L
        }
        val start = range?.first ?: 0L
        val end = range?.second ?: (total - 1L)
        val length = (end - start + 1L).coerceAtLeast(0L)
        val status = if (range == null) 200 else 206
        writeResponseHead(out, status, entry.mimeType, length,
            range?.let { "bytes $start-$end/$total" }, entry.dlnaFeatures)
        val sent = if (method != "HEAD" && length > 0L) {
            out.write(entry.bytes, start.toInt(), length.toInt())
            length
        } else 0L
        return status to sent
    }

    private fun serveOpened(entry: Entry.Opened, method: String, rangeHeader: String?, out: OutputStream) {
        val total = entry.length
        val range = parseRange(rangeHeader, total)
        if (rangeHeader != null && (range == null || range.first >= total || range.first > range.second)) {
            writeUnsatisfiable(out, total)
            return
        }
        val start = range?.first ?: 0L
        val end = range?.second ?: (total - 1L)
        val length = end - start + 1L
        val status = if (range == null) 200 else 206
        val contentRange = range?.let { "bytes $start-$end/$total" }
        if (method == "HEAD") {
            writeResponseHead(out, status, entry.mimeType, length, contentRange, entry.dlnaFeatures)
            return
        }
        val stream = try {
            entry.open(start)
        } catch (e: Exception) {
            null
        }
        if (stream == null) {
            writeSimpleStatus(out, 404, "Not Found")
            return
        }
        stream.use { input ->
            writeResponseHead(out, status, entry.mimeType, length, contentRange, entry.dlnaFeatures)
            val buf = ByteArray(64 * 1024)
            var remaining = length
            while (remaining > 0L) {
                val n = input.read(buf, 0, minOf(buf.size.toLong(), remaining).toInt())
                if (n <= 0) break
                out.write(buf, 0, n)
                remaining -= n
            }
        }
    }

    // a route's answer comes from a coroutine: this bridge thread waits for it (never forever) and stops waiting if the tv goes away
    private fun serveRouteEntry(
        entry: Entry.Route,
        path: String,
        method: String,
        rangeHeader: String?,
        out: OutputStream,
        clientGone: () -> Boolean,
    ) {
        if (!isSafeRoutePath(path)) {
            writeSimpleStatus(out, 404, "Not Found")
            return
        }
        val startedNs = System.nanoTime()
        val logLabel = entry.claimLog(path)
        val answer = CompletableFuture<RouteReply?>()
        val job = routeScope.launch {
            try {
                answer.complete(entry.route.reply(path))
            } catch (e: CancellationException) {
                answer.cancel(false)
                throw e
            } catch (e: Exception) {
                answer.completeExceptionally(e)
            }
        }
        try {
            val deadline = System.nanoTime() + RouteWaitMs * 1_000_000L
            while (true) {
                try {
                    val reply = answer.get(200L, TimeUnit.MILLISECONDS)
                    val prepMs = (System.nanoTime() - startedNs) / 1_000_000L
                    if (reply == null) {
                        writeSimpleStatus(out, 404, "Not Found")
                        if (logLabel != null) castLog("bridge $logLabel code=404 bytes=0 prep=${prepMs}ms send=0ms")
                    } else {
                        val sendNs = System.nanoTime()
                        val (code, sentBytes) = serveMemory(
                            Entry.Memory(entry.token, reply.mimeType, "*", reply.bytes), method, rangeHeader, out,
                        )
                        out.flush()
                        val sendMs = (System.nanoTime() - sendNs) / 1_000_000L
                        if (logLabel != null) {
                            castLog("bridge $logLabel code=$code bytes=$sentBytes prep=${prepMs}ms send=${sendMs}ms")
                        }
                    }
                    return
                } catch (_: TimeoutException) {
                    if (clientGone()) return
                    if (System.nanoTime() > deadline) {
                        val prepMs = (System.nanoTime() - startedNs) / 1_000_000L
                        writeSimpleStatus(out, 502, "Bad Gateway")
                        if (logLabel != null) castLog("bridge $logLabel code=502 bytes=0 prep=${prepMs}ms send=0ms")
                        return
                    }
                } catch (e: ExecutionException) {
                    val prepMs = (System.nanoTime() - startedNs) / 1_000_000L
                    Timber.tag("DezzyCast").d("Bridge route failed: %s", e.cause?.javaClass?.simpleName)
                    writeSimpleStatus(out, 502, "Bad Gateway")
                    if (logLabel != null) castLog("bridge $logLabel code=502 bytes=0 prep=${prepMs}ms send=0ms")
                    return
                } catch (_: CancellationException) {
                    val prepMs = (System.nanoTime() - startedNs) / 1_000_000L
                    writeSimpleStatus(out, 502, "Bad Gateway")
                    if (logLabel != null) castLog("bridge $logLabel code=502 bytes=0 prep=${prepMs}ms send=0ms")
                    return
                } catch (_: InterruptedException) {
                    Thread.currentThread().interrupt()
                    return
                }
            }
        } finally {
            job.cancel()
        }
    }

    private fun streamFileSlice(file: File, start: Long, length: Long, out: OutputStream) {
        RandomAccessFile(file, "r").use { raf ->
            raf.seek(start)
            val buf = ByteArray(64 * 1024)
            var remaining = length
            while (remaining > 0L) {
                val n = raf.read(buf, 0, minOf(buf.size.toLong(), remaining).toInt())
                if (n <= 0) break
                out.write(buf, 0, n)
                remaining -= n
            }
        }
    }

    private class HttpStatusException(val code: Int) : IOException("Upstream HTTP $code")

    private fun logFirstChunkFailure(entry: Entry.RemoteStream, statusCode: Int) {
        if (entry.firstChunkLogged.compareAndSet(false, true)) {
            Timber.tag("DezzyCast").w(
                "First chunk rejected: code=%d codec=%s size=%d",
                statusCode,
                entry.diagnosticCodec ?: "unknown",
                entry.contentLength,
            )
        }
    }

    private fun serveRemote(entry: Entry.RemoteStream, method: String, rangeHeader: String?, out: OutputStream) {
        val total = entry.contentLength
        if (total <= 0L) {
            // Some servers cannot provide a size. Forward their original range response.
            if (method == "HEAD") {
                writeResponseHead(out, 200, entry.mimeType, total, null, entry.dlnaFeatures)
                return
            }
            withUpstream(entry, rangeHeader) { response ->
                if (!response.isSuccessful) {
                    if (rangeHeader == null || rangeHeader.startsWith("bytes=0-")) {
                        logFirstChunkFailure(entry, response.code)
                    }
                    writeSimpleStatus(out, 502, "Bad Gateway")
                    return@withUpstream
                }
                writeResponseHead(out, response.code, entry.mimeType, response.body.contentLength(),
                    response.header("Content-Range"), entry.dlnaFeatures)
                val buf = ByteArray(64 * 1024)
                val input = response.body.byteStream()
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                    if (!entry.loopbackOnly) onClientActivity?.invoke()
                }
            }
            return
        }
        val range = parseRange(rangeHeader, total)
        if (rangeHeader != null && (range == null || range.first > range.second || range.first >= total)) {
            writeUnsatisfiable(out, total)
            return
        }
        val start = range?.first ?: 0L
        val end = range?.second ?: total - 1L
        fun writeHead() {
            writeResponseHead(out, if (range == null) 200 else 206, entry.mimeType, end - start + 1,
                range?.let { "bytes $start-$end/$total" }, entry.dlnaFeatures)
        }
        if (method == "HEAD") {
            writeHead()
            return
        }
        entry.readAhead?.let {
            serveAhead(entry, it, entry.mimeType, start, end, ::writeHead, out)
            return
        }
        val buffer = ByteArray(64 * 1024)
        var offset = start
        var headSent = false
        var retries = 0
        while (offset <= end) {
            val chunkEnd = minOf(offset + ChunkBytes - 1, end)
            try {
                withUpstream(entry, "bytes=$offset-$chunkEnd") { response ->
                    val from = response.header("Content-Range")
                        ?.substringAfter("bytes ")?.substringBefore('-')?.toLongOrNull()
                    if ((response.code != 206 || from != offset) && !(response.code == 200 && offset == 0L)) {
                        throw HttpStatusException(response.code)
                    }
                    if (!headSent) {
                        writeHead()
                        headSent = true
                    }
                    val responseEnd = if (response.code == 200) end else chunkEnd
                    val input = response.body.byteStream()
                    while (offset <= responseEnd) {
                        val count = input.read(buffer, 0, minOf(buffer.size.toLong(), responseEnd - offset + 1).toInt())
                        if (count < 0) throw IOException("Upstream ended early")
                        try {
                            out.write(buffer, 0, count)
                        } catch (e: IOException) {
                            throw DownstreamClosed(e)
                        }
                        if (!entry.loopbackOnly) onClientActivity?.invoke()
                        offset += count
                    }
                }
                // the limit is for pieces failing one after another, not for a whole film
                retries = 0
            } catch (e: IOException) {
                if (e is DownstreamClosed) throw e
                if (!headSent && start == 0L) {
                    val code = if (e is HttpStatusException) e.code else 502
                    logFirstChunkFailure(entry, code)
                }
                if (++retries > 3 || Thread.currentThread().isInterrupted) {
                    if (!headSent) writeSimpleStatus(out, 502, "Bad Gateway")
                    return
                }
            }
        }
    }

    private fun serveAhead(
        entry: Entry.RemoteStream,
        source: ReadAhead,
        mimeType: String,
        start: Long,
        end: Long,
        writeHead: () -> Unit,
        out: OutputStream,
    ) {
        var headSent = false
        var sent = 0L
        var internetMs = 0L
        var tvNanos = 0L
        try {
            source.copy(start, end, onWait = {
                internetMs += it
                noteRanDry(it, entry.loopbackOnly)
            }) { bytes, at, count ->
                val began = System.nanoTime()
                try {
                    if (!headSent) {
                        writeHead()
                        headSent = true
                    }
                    out.write(bytes, at, count)
                    if (!entry.loopbackOnly) onClientActivity?.invoke()
                } catch (e: IOException) {
                    throw DownstreamClosed(e)
                }
                tvNanos += System.nanoTime() - began
                sent += count
            }
        } catch (e: IOException) {
            if (e is DownstreamClosed) throw e
            val cause = e.cause
            if (!headSent && start == 0L) {
                val code = when {
                    e is HttpStatusException -> e.code
                    cause is HttpStatusException -> cause.code
                    else -> 502
                }
                logFirstChunkFailure(entry, code)
            }
            Timber.tag("DezzyCast").w("Video piece failed: %s", (cause ?: e).javaClass.simpleName)
            if (!headSent) writeSimpleStatus(out, 502, "Bad Gateway")
        } finally {
            noteSlow(mimeType, sent, internetMs, tvNanos / 1_000_000L)
        }
    }

    // says right when the tv was left without data (the film stops), not only at the end of a long response; no links, no addresses
    private fun noteRanDry(waitedMs: Long, loopback: Boolean) {
        if (waitedMs < RanDryMs) return
        val now = System.nanoTime() / 1_000_000L
        val last = dryNotedAt.get()
        if ((last != 0L && now - last < SlowNoteEveryMs) || !dryNotedAt.compareAndSet(last, now)) return
        Timber.tag("DezzyCast").w(
            "Out of data: waited %d ms for the internet (%s)", waitedMs, if (loopback) "converting" else "direct to tv",
        )
    }

    // tells which half of the way is slow, the internet to the phone or the phone to the tv, when a video stops to load
    private fun noteSlow(mimeType: String, sent: Long, internetMs: Long, tvMs: Long) {
        if (internetMs < SlowInternetMs && tvMs < SlowTvMs) return
        val now = System.nanoTime() / 1_000_000L
        val last = slowNotedAt.get()
        if ((last != 0L && now - last < SlowNoteEveryMs) || !slowNotedAt.compareAndSet(last, now)) return
        Timber.tag("DezzyCast").w(
            "Slow %s: %d KB, internet %d ms, tv %d ms",
            if (mimeType.startsWith("video/")) "picture" else "sound", sent / 1024L, internetMs, tvMs,
        )
    }

    private fun readPiece(entry: Entry.RemoteStream, start: Long, end: Long, into: (ByteArray, Int) -> Unit) {
        val client = selectUpstreamClient(
            upstreamUrl = entry.upstream.url,
            allowLoopback = entry.allowLoopback,
            customClient = entry.customClient,
            customOwnHost = entry.customOwnHost,
            forAhead = true,
        )
        withUpstream(entry, "bytes=$start-$end", client) { response ->
            val from = response.header("Content-Range")
                ?.substringAfter("bytes ")?.substringBefore('-')?.toLongOrNull()
            if ((response.code != 206 || from != start) && !(response.code == 200 && start == 0L)) {
                throw HttpStatusException(response.code)
            }
            val input = response.body.byteStream()
            val buffer = ByteArray(32 * 1024)
            var left = end - start + 1L
            while (left > 0L) {
                val count = input.read(buffer, 0, minOf(buffer.size.toLong(), left).toInt())
                if (count < 0) throw IOException("Upstream ended early")
                into(buffer, count)
                left -= count
            }
        }
    }

    private class DownstreamClosed(cause: IOException) : IOException(cause)

    private fun <T> withUpstream(entry: Entry.RemoteStream, range: String?, client: OkHttpClient? = null, consume: (Response) -> T): T {
        while (true) {
            val upstream = entry.upstream
            val chosenClient = client ?: selectUpstreamClient(
                upstreamUrl = upstream.url,
                allowLoopback = entry.allowLoopback,
                customClient = entry.customClient,
                customOwnHost = entry.customOwnHost,
                forAhead = false,
            )
            val used = ArrayList<Call>()
            var lastStatusCode = 502
            try {
                fetch(
                    url = upstream.url,
                    headers = upstream.headers,
                    range = range,
                    client = chosenClient,
                    allowLoopback = entry.allowLoopback,
                    customOwnHost = entry.customOwnHost,
                    customClient = entry.customClient,
                ) { used.add(it); calls.add(it) }.use { response ->
                    lastStatusCode = response.code
                    if (response.code != 403 && response.code != 410) return consume(response)
                }
            } finally {
                used.forEach { calls.remove(it) }
            }
            synchronized(entry) {
                if (entry.upstream === upstream) {
                    if (entry.refresh == null || entry.refreshCount >= 2) throw HttpStatusException(lastStatusCode)
                    entry.refreshCount++
                    val renewed = entry.refresh.invoke() ?: throw IOException("Upstream refresh failed")
                    val parsed = renewed.url.toHttpUrlOrNull()
                    val renewedAllowed = parsed != null && (
                        parsed.isHttps ||
                            cleartextAllowed(parsed.host) ||
                            (entry.allowLoopback && isLoopbackHost(parsed.host))
                        )
                    if (!renewedAllowed) throw IOException("Invalid refreshed media URL")
                    entry.upstream = renewed
                    Timber.tag("DezzyCast").w("Link renewed (%d)", entry.refreshCount)
                }
            }
        }
    }

    private fun writeResponseHead(
        out: OutputStream,
        status: Int,
        contentType: String,
        contentLength: Long,
        contentRange: String?,
        dlnaFeatures: String,
    ) {
        val reason = when (status) {
            200 -> "OK"
            206 -> "Partial Content"
            else -> "Error"
        }
        val sb = StringBuilder()
            .append("HTTP/1.1 ").append(status).append(' ').append(reason).append("\r\n")
            .append("Content-Type: ").append(contentType).append("\r\n")
            .append("Accept-Ranges: bytes\r\n")
            .append("transferMode.dlna.org: Streaming\r\n")
            .append("Access-Control-Allow-Origin: *\r\n")
            .append("Access-Control-Allow-Methods: GET, HEAD, OPTIONS\r\n")
            .append("Access-Control-Allow-Headers: Range\r\n")
            .append("Access-Control-Expose-Headers: Content-Length, Content-Range, Accept-Ranges\r\n")
            .append("Connection: close\r\n")
        if (dlnaFeatures.isNotBlank() && dlnaFeatures != "*") {
            sb.append("contentFeatures.dlna.org: ").append(dlnaFeatures).append("\r\n")
        }
        if (contentLength >= 0L) sb.append("Content-Length: ").append(contentLength).append("\r\n")
        if (contentRange != null) sb.append("Content-Range: ").append(contentRange).append("\r\n")
        sb.append("\r\n")
        out.write(sb.toString().toByteArray(Charsets.US_ASCII))
    }

    private fun writeSimpleStatus(out: OutputStream, status: Int, reason: String) {
        val head = "HTTP/1.1 $status $reason\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
        out.write(head.toByteArray(Charsets.US_ASCII))
        out.flush()
    }

    private fun writeUnsatisfiable(out: OutputStream, total: Long) {
        val head = "HTTP/1.1 416 Range Not Satisfiable\r\nContent-Range: bytes */$total\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
        out.write(head.toByteArray(Charsets.US_ASCII))
        out.flush()
    }

    private fun readLine(input: InputStream): String? {
        val sb = StringBuilder()
        while (true) {
            val b = input.read()
            if (b < 0) return if (sb.isEmpty()) null else sb.toString()
            if (b == '\n'.code) return sb.toString().trimEnd('\r')
            if (sb.length > MaxHeaderLine) return null
            sb.append(b.toChar())
        }
    }

    private fun trackFile(file: File) {
        synchronized(fileLock) { ownedFiles.add(file) }
    }

    @Synchronized
    private fun replaceEntry(server: ServerSocket, entry: Entry): Boolean {
        if (server !== serverSocket) return false
        if (entries.size >= maxEntries) {
            val oldest = entries.keys.firstOrNull { it !in activeTokens && it !in readers } ?: return false
            removeEntry(oldest)
        }
        entries[entry.token] = entry
        return true
    }

    private fun removeEntry(token: String) {
        val entry = entries.remove(token)
        if (entry is Entry.LocalFile && entry.owned) forgetFile(entry.file)
        entry?.dispose()
    }

    @Synchronized
    private fun acquireEntry(token: String): Entry? {
        val entry = entries[token] ?: return null
        readers[token] = (readers[token] ?: 0) + 1
        return entry
    }

    @Synchronized
    private fun releaseEntry(token: String) {
        val count = readers[token] ?: return
        if (count == 1) readers.remove(token) else readers[token] = count - 1
    }

    private fun forgetFile(file: File) {
        synchronized(fileLock) {
            file.delete()
            ownedFiles.remove(file)
        }
    }

    private fun deleteOwnedFiles() {
        synchronized(fileLock) {
            ownedFiles.forEach { runCatching { it.delete() } }
            ownedFiles.clear()
        }
        cleanStaleFiles(keep = null)
    }

    // removes any leftover cast temp files in the cache folder so failed or killed sessions never pile up on storage
    private fun cleanStaleFiles(keep: File?) {
        runCatching {
            cacheDir.listFiles()?.forEach { file ->
                if (file != keep && (file.name.startsWith("cast_raw_") || file.name.startsWith("cast_play_"))) {
                    file.delete()
                }
            }
        }
    }

    companion object {
        const val DefaultDlnaFeatures = "DLNA.ORG_OP=01;DLNA.ORG_CI=0;DLNA.ORG_FLAGS=01700000000000000000000000000000"
        private const val MaxConnections = 8
        private const val ReadTimeoutMs = 15_000
        private const val MaxHeaderLine = 16 * 1024
        private const val MaxHeaderCount = 64
        private const val ChunkBytes = 1024L * 1024L
        // YouTube slows each connection down, so more pieces at once bring a whole song sooner
        private const val ParallelPieces = 8
        private const val MaxBufferBytes = 32L * 1024L * 1024L
        private const val RouteWaitMs = 30_000L
        private const val MaxRedirects = 5
        private const val AheadThreads = 3
        private const val AheadReadTimeoutMs = 8_000L
        private const val LoopbackAheadReadTimeoutMs = 45_000L
        private const val SlowInternetMs = 1_500L
        private const val SlowTvMs = 4_000L
        private const val SlowNoteEveryMs = 3_000L
        private const val RanDryMs = 700L
        private val SegmentLogPattern = Regex("""seg\d{1,12}\.m4s""")
        private val RedirectCodes = setOf(301, 302, 303, 307, 308)

        internal fun isLoopbackHost(host: String): Boolean =
            host.equals("127.0.0.1", ignoreCase = true) ||
                host.equals("localhost", ignoreCase = true) ||
                host == "::1" ||
                host == "[::1]"

        private fun castLog(msg: String) {
            try { android.util.Log.w("DezzyCast", msg) } catch (_: Throwable) { }
        }
        private val tokenRandom = SecureRandom()

        private fun daemonPool(core: Int, max: Int, queue: BlockingQueue<Runnable>, name: String): ExecutorService =
            ThreadPoolExecutor(core, max, 30L, TimeUnit.SECONDS, queue) { work -> Thread(work, name).apply { isDaemon = true } }
                .apply { allowCoreThreadTimeOut(true) }

        private fun generateToken(): String =
            ByteArray(16).also(tokenRandom::nextBytes).joinToString("") { "%02x".format(it) }

        /** True only for HTTPS YouTube / GoogleVideo URLs where Google session cookies belong. */
        internal fun shouldAttachYouTubeCookie(url: String): Boolean {
            val parsed = url.toHttpUrlOrNull() ?: return false
            if (!parsed.isHttps) return false
            val host = parsed.host.lowercase().trimEnd('.')
            return host == "googlevideo.com" || host.endsWith(".googlevideo.com") ||
                host == "youtube.com" || host.endsWith(".youtube.com")
        }

        fun extensionFor(mimeType: String): String = when (mimeType.substringBefore(';').trim().lowercase()) {
            "audio/mp4", "audio/m4a", "audio/x-m4a" -> "m4a"
            "audio/mpeg", "audio/mp3" -> "mp3"
            "audio/aac" -> "aac"
            "audio/flac" -> "flac"
            "audio/ogg" -> "ogg"
            "audio/webm" -> "webm"
            "audio/wav", "audio/x-wav" -> "wav"
            "video/mp4" -> "mp4"
            "video/mp2t" -> "ts"
            "application/vnd.apple.mpegurl", "application/x-mpegurl" -> "m3u8"
            "application/dash+xml" -> "mpd"
            "image/jpeg", "image/jpg" -> "jpg"
            "image/png" -> "png"
            "image/webp" -> "webp"
            else -> "m4a"
        }

        /** Finds the local IPv4 address on the interface the OS routes to [targetHost]. */
        fun localAddressFor(targetHost: String): String? {
            runCatching {
                DatagramSocket().use { sock ->
                    sock.connect(InetAddress.getByName(targetHost), 80)
                    val addr = sock.localAddress
                    if (addr is Inet4Address && !addr.isLoopbackAddress && !addr.isAnyLocalAddress) {
                        return addr.hostAddress
                    }
                }
            }
            return runCatching {
                NetworkInterface.getNetworkInterfaces()?.asSequence()
                    ?.filter { it.isUp && !it.isLoopback }
                    ?.flatMap { it.inetAddresses.asSequence() }
                    ?.filterIsInstance<Inet4Address>()
                    ?.firstOrNull { !it.isLoopbackAddress && it.isSiteLocalAddress }
                    ?.hostAddress
            }.getOrNull()
        }

        internal fun parseRange(header: String?, total: Long): Pair<Long, Long>? {
            val trimmed = header?.trim() ?: return null
            if (!trimmed.startsWith("bytes=", ignoreCase = true) || total <= 0L) return null
            val first = trimmed.substring(6).substringBefore(',').trim()
            val dash = first.indexOf('-')
            if (dash < 0) return null
            val startStr = first.substring(0, dash).trim()
            val endStr = first.substring(dash + 1).trim()
            if (startStr.isEmpty()) {
                val suffix = endStr.toLongOrNull()?.takeIf { it > 0L } ?: return null
                return (total - suffix).coerceAtLeast(0L) to (total - 1L)
            }
            val start = startStr.toLongOrNull() ?: return null
            val end = if (endStr.isEmpty()) {
                total - 1L
            } else {
                endStr.toLongOrNull()?.coerceAtMost(total - 1L) ?: return null
            }
            return start to end
        }
    }
}
