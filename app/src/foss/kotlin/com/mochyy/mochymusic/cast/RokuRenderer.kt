// RokuRenderer.kt
// Borrador para integrar en Mochy-Music (com.mochyy.mochymusic.cast).
// Cumple exactamente la interfaz RemoteRenderer de RemoteRenderer.kt.

package com.mochyy.mochymusic.cast

import android.os.SystemClock
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.i18n.appText
import com.mochyy.mochymusic.utils.LanHttpClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import timber.log.Timber
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

class RokuRenderer(
    initialHost: String,
    private val ecpPort: Int = RokuProtocol.ROKU_ECP_PORT,
    private val udpPort: Int = RokuProtocol.ROKU_UDP_PORT,
    private val onLimitedModeFallback: (LimitedFallbackReason) -> Unit = {},
    private val onVolumeUnsupported: () -> Unit = {},
) : RemoteRenderer {

    enum class LimitedFallbackReason {
        LIMITED_MODE,
        CHANNEL_NOT_INSTALLED,
        ECP_UNAVAILABLE,
    }

    private enum class EcpLaunchResult {
        ACCEPTED,
        LIMITED_403,
        NOT_INSTALLED_404,
        FAILED,
    }

    @Volatile var host: String = initialHost
        private set

    @Volatile var capabilities: RokuProtocol.Capabilities = RokuProtocol.Capabilities()
        private set

    private val _state = MutableStateFlow(RemoteState())
    override val state: StateFlow<RemoteState> = _state.asStateFlow()

    private val io = CoroutineScope(SupervisorJob() + Dispatchers.IO + CoroutineExceptionHandler { _, failure ->
        Timber.tag("DezzyCast").w("Roku worker ended: %s", failure.javaClass.simpleName)
        connected.completeExceptionally(failure)
        markLost("worker " + failure.javaClass.simpleName)
    })

    private val token = RokuProtocol.generateToken()
    private val tracker = RokuSessionTracker()
    private val connected = CompletableDeferred<Unit>()
    private val closing = AtomicBoolean(false)

    @Volatile private var serverSocket: ServerSocket? = null
    private var workers: ThreadPoolExecutor? = null
    private val activeClients = ConcurrentHashMap.newKeySet<Socket>()

    private val queueLock = ReentrantLock()
    private val queueCondition = queueLock.newCondition()
    private val commandQueue = ArrayList<RokuProtocol.Command>()

    @Volatile private var byeWaitSeq: Long = -1L
    @Volatile private var byeDelivered: CompletableDeferred<Unit>? = null

    @Volatile private var statusAtMs = 0L
    @Volatile private var lastContactMs = 0L

    // Mensajes de TvStyle / TvLyrics enviados por CastConnectionHandler vía tvMessage()
    @Volatile private var pendingStyle: Int = TvStyle.COVER.wire
    @Volatile private var pendingSub: Boolean = true
    @Volatile private var pendingLyrics: List<RokuProtocol.LyricLine> = emptyList()
    @Volatile private var pendingColors: List<String> = emptyList()
    @Volatile private var pendingCoverUrl: String? = null
    @Volatile private var pendingTinyCoverUrl: String? = null
    @Volatile private var pendingBeatMapUrl: String? = null
    @Volatile private var pendingMarkUrl: String? = null
    @Volatile private var pendingLyricBlurBase: String? = null

    override suspend fun connect() {
        val localIp = CastMediaProxy.localAddressFor(host)
            ?: throw IOException(appText(R.string.roku_err_no_lan))
        val port = startHttpServer()

        val watchJob = io.launch { watchDisconnect() }
        var udpJob: kotlinx.coroutines.Job? = null

        try {
            val ecpResult = withContext(Dispatchers.IO) { tryLaunchEcp(localIp, port) }
            if (ecpResult == EcpLaunchResult.NOT_INSTALLED_404) {
                Timber.tag("DezzyCast").w("Roku ECP returned 404 (channel not installed)")
                onLimitedModeFallback(LimitedFallbackReason.CHANNEL_NOT_INSTALLED)
                throw IOException(appText(R.string.roku_err_not_installed))
            }

            val waitTimeoutMs = when (ecpResult) {
                EcpLaunchResult.ACCEPTED -> {
                    Timber.tag("DezzyCast").i("Roku channel opened (ECP 2xx)")
                    CONNECT_ECP_TIMEOUT_MS
                }
                EcpLaunchResult.LIMITED_403 -> {
                    Timber.tag("DezzyCast").w("Roku ECP returned 403 (limited mode), using UDP")
                    onLimitedModeFallback(LimitedFallbackReason.LIMITED_MODE)
                    udpJob = io.launch { sendUdpConnectLoop(localIp, port) }
                    CONNECT_LIMITED_TIMEOUT_MS
                }
                EcpLaunchResult.FAILED -> {
                    Timber.tag("DezzyCast").w("Roku ECP launch failed, using UDP fallback")
                    onLimitedModeFallback(LimitedFallbackReason.ECP_UNAVAILABLE)
                    udpJob = io.launch { sendUdpConnectLoop(localIp, port) }
                    CONNECT_LIMITED_TIMEOUT_MS
                }
                EcpLaunchResult.NOT_INSTALLED_404 -> error("unreachable")
            }

            val greeted = withTimeoutOrNull(waitTimeoutMs) {
                connected.await()
                true
            } ?: false

            if (!greeted) {
                throw IOException(appText(R.string.roku_err_timeout))
            }
        } catch (e: CancellationException) {
            watchJob.cancel()
            udpJob?.cancel()
            close(stopPlayback = false)
            throw e
        } catch (e: Exception) {
            watchJob.cancel()
            udpJob?.cancel()
            close(stopPlayback = false)
            throw e
        } finally {
            udpJob?.cancel()
        }
    }

    override suspend fun load(media: RemoteMedia, startMs: Long) {
        val streamFormat = mapStreamFormat(media)
        val kind = extractKind(media.customData) ?: if (media.streamType == "LIVE") "radio" else "cancion"
        val live = media.streamType == "LIVE"
        val style = when {
            kind == "video" || kind == "peli" -> TvStyle.VIDEO.wire
            pendingStyle == TvStyle.VIDEO.wire -> TvStyle.COVER.wire
            else -> pendingStyle
        }

        val subs = media.subtitles.take(RokuProtocol.MAX_SUBTITLES).map {
            RokuProtocol.SubtitleTrack(url = it.url, language = it.language, name = it.name)
        }

        tracker.beginLoad(media.loadId, startMs)
        _state.update {
            it.copy(
                loadId = media.loadId,
                confirmed = false,
                playing = media.autoplay,
                buffering = true,
                finished = false,
                failed = false,
                positionMs = startMs,
                durationMs = media.durationMs,
                tvScreens = true,
            )
        }

        enqueueCommand(
            RokuProtocol.Command.Load(
                seq = tracker.nextSeq(),
                loadId = media.loadId,
                url = media.url,
                streamFormat = streamFormat,
                mimeType = media.mimeType,
                kind = kind,
                live = live,
                autoplay = media.autoplay,
                startMs = startMs,
                durationMs = media.durationMs,
                title = media.title,
                artist = media.artist,
                coverUrl = pendingCoverUrl ?: media.artworkUrl,
                tinyCoverUrl = pendingTinyCoverUrl,
                colors = pendingColors,
                style = style,
                sub = pendingSub,
                subtitles = subs,
                lyrics = pendingLyrics,
                beatMapUrl = pendingBeatMapUrl,
                markUrl = pendingMarkUrl,
                lyricBlurBase = pendingLyricBlurBase,
            ),
        )
        // cover, colours, lyrics and beat map belong to this one load: the next video or film must not borrow the last song's
        pendingCoverUrl = null
        pendingTinyCoverUrl = null
        pendingBeatMapUrl = null
        pendingLyricBlurBase = null
        pendingColors = emptyList()
        pendingLyrics = emptyList()
    }

    override suspend fun play() {
        val loadId = tracker.currentLoadId()
        if (loadId <= 0L) return
        enqueueCommand(RokuProtocol.Command.Play(seq = tracker.nextSeq(), loadId = loadId))
    }

    override suspend fun pause() {
        val loadId = tracker.currentLoadId()
        if (loadId <= 0L) return
        _state.update { it.copy(playing = false, positionMs = positionNow()) }
        enqueueCommand(RokuProtocol.Command.Pause(seq = tracker.nextSeq(), loadId = loadId))
    }

    override suspend fun seek(positionMs: Long) {
        val loadId = tracker.currentLoadId()
        if (loadId <= 0L) return
        val target = positionMs.coerceAtLeast(0L)
        statusAtMs = SystemClock.elapsedRealtime()
        _state.update { it.copy(positionMs = target) }
        enqueueCommand(RokuProtocol.Command.Seek(seq = tracker.nextSeq(), loadId = loadId, positionMs = target))
    }

    private val volumeUnsupportedNotified = AtomicBoolean(false)

    override val supportsRelativeVolume: Boolean get() = true

    /** Roku cannot report absolute volume level; volume changes go through [volumeStep] / [toggleMute] via ECP. */
    override suspend fun setVolume(volume: Float) = Unit

    override suspend fun volumeStep(up: Boolean): Boolean = withContext(Dispatchers.IO) {
        val ok = sendEcpKeypress(if (up) "VolumeUp" else "VolumeDown")
        if (!ok && volumeUnsupportedNotified.compareAndSet(false, true)) {
            onVolumeUnsupported()
        }
        ok
    }

    override suspend fun toggleMute(): Boolean = withContext(Dispatchers.IO) {
        val ok = sendEcpKeypress("VolumeMute")
        if (!ok && volumeUnsupportedNotified.compareAndSet(false, true)) {
            onVolumeUnsupported()
        }
        ok
    }

    private fun sendEcpKeypress(key: String): Boolean = runCatching {
        val url = "http://$host:$ecpPort/keypress/$key"
        LanHttpClient.execute(
            method = "POST",
            url = url,
            body = ByteArray(0),
            connectTimeoutMs = 2500,
            readTimeoutMs = 2500,
            expectedHostIp = host,
        ).use { resp -> resp.code in 200..299 }
    }.getOrDefault(false)

    override suspend fun tvMessage(key: String, json: String) {
        val obj = runCatching { JSONObject(json) }.getOrNull() ?: return
        when (key) {
            "v" -> {
                val v = obj.optInt("v", 0)
                if (v in 1..6) {
                    pendingStyle = v
                    enqueueCommand(RokuProtocol.Command.Style(seq = tracker.nextSeq(), style = v, sub = null))
                }
            }
            "marca" -> {
                val url = obj.optString("marca").takeIf { it.isNotBlank() } ?: return
                pendingMarkUrl = url
                enqueueCommand(RokuProtocol.Command.Mark(seq = tracker.nextSeq(), url = url))
            }
            "letra_blur" -> {
                val url = obj.optString("url")
                pendingLyricBlurBase = url.takeIf { it.isNotBlank() }
                enqueueCommand(RokuProtocol.Command.LyricBlur(seq = tracker.nextSeq(), url = url))
            }
            "sub" -> {
                if (obj.has("sub")) {
                    val s = obj.optBoolean("sub", true)
                    pendingSub = s
                    enqueueCommand(RokuProtocol.Command.Style(seq = tracker.nextSeq(), style = null, sub = s))
                }
            }
            "ahora" -> {
                val nowArtist = obj.optString("ahora").takeIf { it.isNotBlank() } ?: return
                val loadId = tracker.currentLoadId()
                if (loadId > 0L) {
                    enqueueCommand(RokuProtocol.Command.Lyrics(seq = tracker.nextSeq(), loadId = loadId, artist = nowArtist))
                }
            }
            "cancion" -> {
                val song = obj.optJSONObject("cancion") ?: return
                pendingCoverUrl = song.optString("portada").takeIf { it.isNotBlank() }
                pendingTinyCoverUrl = song.optString("fondo").takeIf { it.isNotBlank() }
                pendingBeatMapUrl = song.optString("ritmo").takeIf { it.isNotBlank() }
                song.optString("marca").takeIf { it.isNotBlank() }?.let { pendingMarkUrl = it }
                val cols = song.optJSONArray("colores")
                pendingColors = if (cols != null) (0 until cols.length()).mapNotNull { cols.optString(it).takeIf { c -> c.isNotBlank() } } else emptyList()
                val arr = song.optJSONArray("letra")
                val parsedLyrics = if (arr != null) {
                    (0 until minOf(arr.length(), RokuProtocol.MAX_LYRICS_LINES)).mapNotNull { idx ->
                        val item = arr.optJSONObject(idx) ?: return@mapNotNull null
                        val start = item.optLong("i", -1L)
                        val text = item.optString("t").trim()
                        if (start < 0L || text.isEmpty()) return@mapNotNull null
                        val end = item.optLong("f", start + 6000L).takeIf { it > start } ?: (start + 6000L)
                        RokuProtocol.LyricLine(start, end, text)
                    }
                } else emptyList()
                pendingLyrics = parsedLyrics
                val loadId = tracker.currentLoadId()
                if (loadId > 0L && parsedLyrics.isNotEmpty()) {
                    enqueueCommand(RokuProtocol.Command.Lyrics(seq = tracker.nextSeq(), loadId = loadId, lyrics = parsedLyrics))
                }
            }
        }
    }

    override fun positionNow(): Long {
        val s = _state.value
        if (!s.playing || s.buffering || s.reconnecting) return s.positionMs
        val moved = s.positionMs + (SystemClock.elapsedRealtime() - statusAtMs)
        return if (s.durationMs > 0L) moved.coerceAtMost(s.durationMs) else moved
    }

    override suspend fun close(stopPlayback: Boolean) {
        if (closing.get()) return
        if (stopPlayback && !_state.value.lost && connected.isCompleted) {
            val delivered = CompletableDeferred<Unit>()
            val loadId = tracker.currentLoadId()
            if (loadId > 0L) {
                enqueueCommand(RokuProtocol.Command.Stop(seq = tracker.nextSeq(), loadId = loadId, idle = true))
            }
            val byeSeq = tracker.nextSeq()
            byeWaitSeq = byeSeq
            byeDelivered = delivered
            enqueueCommand(RokuProtocol.Command.Bye(seq = byeSeq))
            withTimeoutOrNull(CLOSE_DRAIN_MS) { delivered.await() }
        }
        if (!closing.compareAndSet(false, true)) return
        queueLock.withLock { queueCondition.signalAll() }
        stopHttpServer()
        io.cancel()
    }

    private fun tryLaunchEcp(localIp: String, localPort: Int): EcpLaunchResult {
        val query = "host=$localIp&port=$localPort&token=$token&v=${RokuProtocol.PROTOCOL_VERSION}"
        val launchUrl = "http://$host:$ecpPort/launch/dev?$query"
        return try {
            LanHttpClient.execute(
                method = "POST",
                url = launchUrl,
                body = ByteArray(0),
                connectTimeoutMs = 3000,
                readTimeoutMs = 3000,
                expectedHostIp = host,
            ).use { resp ->
                when (resp.code) {
                    in 200..299 -> {
                        // Enviar también por /input/dev por si el canal ya estaba abierto
                        runCatching {
                            LanHttpClient.execute(
                                method = "POST",
                                url = "http://$host:$ecpPort/input/dev?$query",
                                body = ByteArray(0),
                                connectTimeoutMs = 1500,
                                readTimeoutMs = 1500,
                                expectedHostIp = host,
                            ).close()
                        }
                        EcpLaunchResult.ACCEPTED
                    }
                    403 -> EcpLaunchResult.LIMITED_403
                    404 -> EcpLaunchResult.NOT_INSTALLED_404
                    else -> EcpLaunchResult.FAILED
                }
            }
        } catch (_: Exception) {
            EcpLaunchResult.FAILED
        }
    }

    private suspend fun sendUdpConnectLoop(localIp: String, localPort: Int) {
        val payload = RokuProtocol.encodeConnectUdp(localIp, localPort, token)
        val socket = runCatching { DatagramSocket() }.getOrNull() ?: return
        try {
            val target = InetAddress.getByName(host)
            while (io.isActive && !closing.get() && !connected.isCompleted) {
                runCatching { socket.send(DatagramPacket(payload, payload.size, target, udpPort)) }
                delay(UDP_RETRY_INTERVAL_MS)
            }
        } finally {
            socket.close()
        }
    }

    private fun startHttpServer(): Int {
        val server = ServerSocket(0)
        serverSocket = server
        val pool = ThreadPoolExecutor(
            4, 12, 30L, TimeUnit.SECONDS, ArrayBlockingQueue(12),
        ) { r -> Thread(r, "RokuControl-http").apply { isDaemon = true } }
        workers = pool
        Thread({
            while (!server.isClosed && !closing.get()) {
                val client = try {
                    server.accept()
                } catch (_: SocketException) {
                    break
                } catch (_: Exception) {
                    continue
                }
                activeClients.add(client)
                runCatching {
                    pool.execute {
                        try {
                            handleClient(client)
                        } finally {
                            activeClients.remove(client)
                        }
                    }
                }.onFailure {
                    activeClients.remove(client)
                    runCatching { client.close() }
                }
            }
        }, "RokuControl-accept").apply { isDaemon = true }.start()
        return server.localPort
    }

    private fun stopHttpServer() {
        queueLock.withLock { queueCondition.signalAll() }
        runCatching { serverSocket?.close() }
        serverSocket = null
        activeClients.forEach { runCatching { it.close() } }
        activeClients.clear()
        workers?.shutdownNow()
        workers = null
    }

    private fun handleClient(socket: Socket) {
        socket.use { conn ->
            if (!LanHttpClient.isLocalOrLoopbackAddress(conn.inetAddress)) return
            conn.soTimeout = 35_000
            val input = BufferedInputStream(conn.getInputStream())
            val reqLine = readLine(input) ?: return
            val parts = reqLine.split(' ')
            if (parts.size < 2) return
            val method = parts[0].uppercase()
            val fullTarget = parts[1]
            val path = fullTarget.substringBefore('?')
            val query = fullTarget.substringAfter('?', "")

            val headers = HashMap<String, String>()
            var count = 0
            while (true) {
                val line = readLine(input) ?: break
                if (line.isEmpty()) break
                if (++count > 64) return
                val idx = line.indexOf(':')
                if (idx > 0) headers[line.substring(0, idx).trim().lowercase()] = line.substring(idx + 1).trim()
            }

            val out = conn.getOutputStream()
            val prefix = "/roku/"
            if (!path.startsWith(prefix)) {
                writeJson(out, 404, "{\"v\":1,\"error\":\"not_found\"}")
                return
            }
            val rest = path.removePrefix(prefix)
            val reqToken = rest.substringBefore('/')
            val endpoint = rest.substringAfter('/', "")
            if (!RokuProtocol.constantTimeEquals(reqToken, token)) {
                writeJson(out, 403, "{\"v\":1,\"error\":\"forbidden\"}")
                return
            }

            lastContactMs = SystemClock.elapsedRealtime()
            if (_state.value.reconnecting) {
                _state.update { it.copy(reconnecting = false) }
            }
            when {
                method == "GET" && endpoint == "next" -> handleNext(query, out)
                method == "POST" && endpoint == "state" -> handleState(headers, input, out)
                else -> writeJson(out, 404, "{\"v\":1,\"error\":\"not_found\"}")
            }
        }
    }

    private fun handleNext(query: String, out: OutputStream) {
        val after = query.split('&')
            .firstOrNull { it.startsWith("after=") }
            ?.substringAfter('=')
            ?.toLongOrNull() ?: 0L

        val deadlineNs = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(RokuProtocol.LONG_POLL_MS)
        var pending: List<RokuProtocol.Command> = emptyList()
        queueLock.withLock {
            while (!closing.get()) {
                pending = commandQueue.filter { it.seq > after }
                if (pending.isNotEmpty()) break
                val leftNs = deadlineNs - System.nanoTime()
                if (leftNs <= 0L) break
                try {
                    queueCondition.await(leftNs, TimeUnit.NANOSECONDS)
                } catch (_: InterruptedException) {
                    Thread.currentThread().interrupt()
                    break
                }
            }
        }

        val latestSeq = pending.lastOrNull()?.seq ?: after
        val body = RokuProtocol.encodeNextResponse(latestSeq, pending)
        writeJson(out, 200, body)

        val waitSeq = byeWaitSeq
        if (waitSeq > 0L && latestSeq >= waitSeq) {
            byeDelivered?.complete(Unit)
        }
    }

    private fun handleState(headers: Map<String, String>, input: InputStream, out: OutputStream) {
        val contentLength = headers["content-length"]?.toIntOrNull() ?: 0
        if (contentLength <= 0 || contentLength > RokuProtocol.MAX_STATE_BYTES) {
            writeJson(out, 400, "{\"v\":1,\"error\":\"size\"}")
            return
        }
        val buf = ByteArrayOutputStream(contentLength)
        val tmp = ByteArray(1024)
        var left = contentLength
        while (left > 0) {
            val n = input.read(tmp, 0, minOf(tmp.size, left))
            if (n < 0) break
            buf.write(tmp, 0, n)
            left -= n
        }
        val text = buf.toString("UTF-8")
        val report = RokuProtocol.parseStateReport(text)
        if (report == null) {
            writeJson(out, 400, "{\"v\":1,\"error\":\"malformed\"}")
            return
        }

        report.device?.let { capabilities = it }
        if (!connected.isCompleted) {
            connected.complete(Unit)
            Timber.tag("DezzyCast").i("Roku channel connected")
            _state.update { it.copy(tvScreens = true) }
        }

        if (report.remoteAction == "back") {
            writeJson(out, 200, "{\"v\":1,\"ok\":true}")
            markLost("roku channel exited")
            return
        }

        if (tracker.acceptReport(report)) {
            statusAtMs = SystemClock.elapsedRealtime()
            val playing = report.state == "playing" || report.state == "buffering"
            val buffering = report.state == "buffering"
            val finished = report.finished || report.state == "finished"
            val failed = report.state == "error"
            _state.update { now ->
                now.copy(
                    playing = playing,
                    buffering = buffering,
                    positionMs = report.positionMs,
                    durationMs = if (report.durationMs > 0L) report.durationMs else now.durationMs,
                    finished = finished,
                    failed = failed,
                    confirmed = tracker.isConfirmed(),
                    reconnecting = false,
                    tvScreens = true,
                )
            }
        }

        writeJson(out, 200, "{\"v\":1,\"ok\":true}")
    }

    private fun enqueueCommand(cmd: RokuProtocol.Command) {
        queueLock.withLock {
            commandQueue.add(cmd)
            if (commandQueue.size > 64) commandQueue.removeAt(0)
            queueCondition.signalAll()
        }
    }

    private suspend fun watchDisconnect() {
        while (io.isActive && !closing.get()) {
            delay(1_000L)
            if (connected.isCompleted && lastContactMs > 0L) {
                val silent = SystemClock.elapsedRealtime() - lastContactMs
                if (silent >= RokuProtocol.DISCONNECT_TIMEOUT_MS) {
                    markLost("roku unreachable")
                    return
                } else if (silent >= RECONNECTING_AFTER_MS && !_state.value.reconnecting) {
                    _state.update { it.copy(reconnecting = true) }
                }
            }
        }
    }

    private fun markLost(reason: String) {
        Timber.tag("DezzyCast").w("Roku session lost: %s", reason)
        val pos = positionNow()
        _state.update { it.copy(lost = true, reconnecting = false, playing = false, buffering = false, positionMs = pos) }
        if (closing.compareAndSet(false, true)) {
            stopHttpServer()
        }
    }

    private fun mapStreamFormat(media: RemoteMedia): String {
        val mime = media.mimeType.substringBefore(';').trim().lowercase()
        return when {
            mime == "application/vnd.apple.mpegurl" || mime == "application/x-mpegurl" -> "hls"
            mime == "audio/mpeg" || mime == "audio/mp3" -> "mp3"
            mime == "audio/aac" -> "aac_adts"
            else -> "mp4"
        }
    }

    private fun extractKind(customData: String?): String? {
        if (customData.isNullOrBlank()) return null
        return runCatching { JSONObject(customData).optJSONObject("dezzy")?.optString("tipo")?.takeIf { it.isNotBlank() } }.getOrNull()
    }

    private fun readLine(input: InputStream): String? {
        val sb = StringBuilder()
        while (true) {
            val b = input.read()
            if (b < 0) return if (sb.isEmpty()) null else sb.toString()
            if (b == '\n'.code) return sb.toString().trimEnd('\r')
            if (sb.length > 16 * 1024) return null
            sb.append(b.toChar())
        }
    }

    private fun writeJson(out: OutputStream, status: Int, body: String) {
        val bytes = body.toByteArray(Charsets.UTF_8)
        val head = "HTTP/1.1 $status OK\r\nContent-Type: application/json; charset=utf-8\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n"
        out.write(head.toByteArray(Charsets.US_ASCII))
        out.write(bytes)
        out.flush()
    }

    private companion object {
        const val CONNECT_ECP_TIMEOUT_MS = 15_000L
        const val CONNECT_LIMITED_TIMEOUT_MS = 90_000L
        const val UDP_RETRY_INTERVAL_MS = 1_000L
        const val CLOSE_DRAIN_MS = 1_500L
        const val RECONNECTING_AFTER_MS = 6_000L
    }
}
