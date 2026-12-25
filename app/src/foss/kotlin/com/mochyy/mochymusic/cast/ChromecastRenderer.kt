// ChromecastRenderer.kt

package com.mochyy.mochymusic.cast

import android.annotation.SuppressLint
import android.os.SystemClock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.channels.Channel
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
import org.json.JSONArray
import org.json.JSONObject
import timber.log.Timber
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.net.InetSocketAddress
import java.net.URI
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.util.concurrent.atomic.AtomicInteger
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.X509TrustManager

/** a chromecast, google tv or nest speaker driven over the cast protocol itself, no play services (docs/notes/cast.md) */
class ChromecastRenderer(
    initialHost: String,
    private val port: Int,
    private val findHost: suspend () -> String? = { null },
    /** try Dezzy's own receiver first (the song screens); false keeps to google's generic one */
    private val wantsTv: Boolean = true,
    internal val localVideoDeviceId: String = initialHost,
    localVideoModel: String = "",
) : RemoteRenderer {
    internal val isMeasuredChromecast = localVideoModel.equals("Eureka Dongle", ignoreCase = true)

    @Volatile var host: String = initialHost
        private set

    private val _state = MutableStateFlow(RemoteState())
    override val state: StateFlow<RemoteState> = _state.asStateFlow()

    private val io = CoroutineScope(SupervisorJob() + Dispatchers.IO + CoroutineExceptionHandler { _, failure ->
        Timber.tag("DezzyCast").w("Cast worker ended: %s", failure.javaClass.simpleName)
        connected.completeExceptionally(failure)
        socket?.let(::discardSocket)
        markLost("worker " + failure.javaClass.simpleName)
    })
    private val requestIds = AtomicInteger(1)
    private val writeLock = Any()
    private val session = CastSessionState()
    private val networkAvailable = Channel<Unit>(Channel.CONFLATED)
    private val connected = CompletableDeferred<Unit>()

    @Volatile private var socket: SSLSocket? = null
    private var output: DataOutputStream? = null
    @Volatile private var closing = false
    @Volatile private var transportId: String? = null
    @Volatile private var sessionId: String? = null
    @Volatile private var receiverStatus = CompletableDeferred<List<CastReceiverApp>>()
    @Volatile private var receiverRequestId = 0
    @Volatile private var waitingForLaunch = false
    @Volatile private var mediaStatus: CompletableDeferred<Boolean>? = null
    @Volatile private var mediaStatusRequestId = 0
    // the receiver app this session runs, kept so a reconnection opens the same one
    @Volatile private var appId = DefaultMediaReceiver
    @Volatile private var launchAppId = DefaultMediaReceiver
    @Volatile private var pageAnswer: CompletableDeferred<Unit>? = null
    private val sticky = LinkedHashMap<String, String>()

    private data class Load(val media: RemoteMedia, val startMs: Long, val autoplay: Boolean)
    private data class Command(val type: String, val positionMs: Long? = null, val volume: Float? = null, val rate: Double? = null)

    @Volatile private var lastLoad: Load? = null
    @Volatile private var reload: Load? = null
    private val pendingCommand = java.util.concurrent.atomic.AtomicReference<Command?>()
    @Volatile private var wantsPlayback = false
    @Volatile private var statusAt = 0L
    @Volatile private var lastLoggedPlayerState: String? = null
    @Volatile private var lastLoggedIdleReason: String? = null
    @Volatile private var loggedFirstPlayingLoadId = -1L
    @Volatile private var pendingQueueInsertRequestId = 0
    @Volatile private var pendingQueueInsertMediaId: String? = null
    @Volatile private var pendingQueueLoad: Load? = null
    @Volatile var onQueueStatus: ((currentItemId: Int, currentMediaId: String?, items: List<Pair<Int, String?>>) -> Unit)? = null
    @Volatile var onQueueInsertFailed: ((mediaId: String?) -> Unit)? = null
    @Volatile private var seekTargetMs = -1L
    @Volatile private var seekGuardUntil = 0L

    // the tv closed the page while nothing was to play (or was turned off): the connection stays, and playing opens the page again
    @Volatile private var asleep = false
    @Volatile private var wakeAsked = false
    @Volatile private var standBy = false
    private val reopenings = ReopenLimit()

    override suspend fun connect() {
        io.launch { maintainConnection() }
        connected.await()
    }

    fun networkAvailable() {
        if (_state.value.reconnecting) networkAvailable.trySend(Unit)
    }

    fun networkLost() {
        socket?.let(::discardSocket)
    }

    private suspend fun maintainConnection() {
        val initial = open(initial = true)
        if (initial == null) {
            connected.completeExceptionally(IOException("Cast receiver unavailable"))
            return
        }
        connected.complete(Unit)
        var ended: CompletableDeferred<String> = initial
        while (!closing && io.isActive) {
            val reason = ended.await()
            if (closing || _state.value.lost) return
            val savedPosition = positionNow()
            _state.update { it.copy(reconnecting = true, positionMs = savedPosition) }
            Timber.tag("DezzyCast").i("Reconnecting: %s", reason)
            val result = withTimeoutOrNull(UnreachableMs) {
                var attempt = 0
                while (!_state.value.lost && !closing) {
                    val waitMs = RetryDelaysMs[attempt.coerceAtMost(RetryDelaysMs.lastIndex)]
                    withTimeoutOrNull(waitMs) { networkAvailable.receive() }
                    attempt++
                    Timber.tag("DezzyCast").i("Reconnect attempt %d", attempt)
                    open(initial = false)?.let { return@withTimeoutOrNull it }
                    if (!_state.value.lost) findHost()?.let { host = it }
                }
                null
            }
            if (result == null) {
                if (!closing) markLost("tv unreachable")
                return
            }
            ended = result
        }
    }

    private suspend fun open(initial: Boolean): CompletableDeferred<String>? {
        val previousSession = sessionId
        val ended = CompletableDeferred<String>()
        var candidate: SSLSocket? = null
        var accepted = false
        try {
            val tls = SSLContext.getInstance("TLS").apply { init(null, arrayOf(AnyCertificate), SecureRandom()) }
            val s = tls.socketFactory.createSocket() as SSLSocket
            candidate = s
            synchronized(writeLock) {
                if (closing) throw IOException("Cast closed")
                socket = s
            }
            s.soTimeout = 15_000
            s.connect(InetSocketAddress(host, port), ConnectTimeoutMs)
            s.startHandshake()
            s.soTimeout = 15_000
            synchronized(writeLock) { output = DataOutputStream(BufferedOutputStream(s.outputStream)) }
            val reader = io.launch { readLoop(s, ended) }
            val probes = io.launch {
                var nextPing = 0L
                while (isActive && !ended.isCompleted) {
                    try {
                        val now = SystemClock.elapsedRealtime()
                        if (now >= nextPing) {
                            send(ReceiverId, NsHeartbeat, JSONObject().put("type", "PING"))
                            nextPing = now + HeartbeatMs
                        }
                        if (!_state.value.reconnecting && session.loadExpired(now)) {
                            rejectLoad("TIMEOUT")
                        }
                        if (!_state.value.reconnecting) {
                            transportId?.takeIf { session.statusSession() != null }?.let {
                                send(it, NsMedia, request("GET_STATUS"))
                            }
                        }
                    } catch (_: IOException) {
                        discardSocket(s)
                        return@launch
                    }
                    delay(if (session.isConfirmed()) HeartbeatMs else 1_000L)
                }
            }
            ended.invokeOnCompletion {
                reader.cancel()
                probes.cancel()
            }
            send(ReceiverId, NsConnection, JSONObject().put("type", "CONNECT"))
            val apps = awaitReceiver(request("GET_STATUS"))
            // joining: Dezzy's page already open is taken as it is; else, wanting screens, ours is launched even over an open generic one
            val tryDezzy = initial && wantsTv && !PageIsOld.recent(host)
            val dezzyOpen = apps.firstOrNull { it.appId == DezzyReceiver && it.transportId.isNotBlank() }?.takeIf { wantsTv && initial }
            val defaultOpen = apps.firstOrNull { it.appId == DefaultMediaReceiver && it.transportId.isNotBlank() }
            val action = if (initial) {
                if (dezzyOpen != null || (!tryDezzy && defaultOpen != null)) {
                    CastReconnectAction.RESUME
                } else {
                    CastReconnectAction.LAUNCH
                }
            } else {
                CastSessionState.reconnect(apps, previousSession)
            }
            val asked = wakeAsked
            if (!initial && action != CastReconnectAction.RESUME) {
                val now = SystemClock.elapsedRealtime()
                val wanted = reload?.autoplay ?: (wantsPlayback && !_state.value.finished)
                if (asked) {
                    reopenings.reset()
                } else if (asleep || (action == CastReconnectAction.LAUNCH && (!wanted || standBy || reopenings.tired(now)))) {
                    Timber.tag("DezzyCast").w("Page stays closed: wanted=%s standby=%s often=%s", wanted, standBy, reopenings.tired(now))
                    fallAsleep()
                    accepted = true
                    return ended
                }
            }
            var app = when (if (asked && action == CastReconnectAction.LOST) CastReconnectAction.LAUNCH else action) {
                CastReconnectAction.LOST -> {
                    markLost("another app on the tv: " + apps.filter { !it.idleScreen }.joinToString { it.appId })
                    return null
                }
                CastReconnectAction.RESUME -> if (initial) {
                    (dezzyOpen ?: defaultOpen)
                        ?: throw IOException("Cast receiver closed")
                } else {
                    apps.firstOrNull { it.sessionId == previousSession && it.transportId.isNotBlank() }
                        ?: throw IOException("Cast session closed")
                }
                CastReconnectAction.LAUNCH -> if (!initial) {
                    session.forget()
                    launchApp(appId).also { if (!asked) reopenings.opened(SystemClock.elapsedRealtime()) }
                } else if (tryDezzy) {
                    try {
                        launchApp(DezzyReceiver)
                    } catch (e: IOException) {
                        Timber.tag("DezzyCast").i("Dezzy receiver did not launch: %s", e.javaClass.simpleName)
                        PageIsOld.mark(host)
                        launchApp(DefaultMediaReceiver)
                    }
                } else {
                    launchApp(DefaultMediaReceiver)
                }
            }
            sessionId = app.sessionId
            transportId = app.transportId
            appId = app.appId
            send(app.transportId, NsConnection, JSONObject().put("type", "CONNECT"))
            var screens = false
            if (app.appId == DezzyReceiver) {
                screens = greet(app.transportId)
                if (!screens && initial) {
                    // the page published today still draws made-up songs and never answers: the generic receiver plays the music with no screens
                    Timber.tag("DezzyCast").i("Dezzy page did not answer, using the generic receiver")
                    PageIsOld.mark(host)
                    sessionId = null
                    transportId = null
                    app = launchApp(DefaultMediaReceiver)
                    sessionId = app.sessionId
                    transportId = app.transportId
                    appId = app.appId
                    send(app.transportId, NsConnection, JSONObject().put("type", "CONNECT"))
                } else if (!screens) {
                    screens = _state.value.tvScreens
                }
            }
            _state.update { it.copy(tvScreens = screens) }
            if (!initial) {
                val request = request("GET_STATUS")
                val response = CompletableDeferred<Boolean>()
                mediaStatusRequestId = request.optInt("requestId")
                mediaStatus = response
                send(app.transportId, NsMedia, request)
                val stillPlaying = withTimeoutOrNull(5_000L) { response.await() }
                    ?: throw IOException("Cast media status timed out")
                mediaStatus = null
                resendTv(app.transportId)
                val selectedLoad = reload.also { reload = null }
                val previousLoad = lastLoad
                val rebased = previousLoad?.let { rebase(it.media) }
                if (selectedLoad != null) {
                    sendLoad(selectedLoad.copy(media = rebase(selectedLoad.media)))
                } else if (previousLoad != null && rebased != null && !_state.value.finished &&
                    (action != CastReconnectAction.RESUME || !stillPlaying || rebased != previousLoad.media)
                ) {
                    sendLoad(Load(rebased, _state.value.positionMs, wantsPlayback))
                }
                asleep = false
                wakeAsked = false
                session.restartLoadDeadline(SystemClock.elapsedRealtime())
                flushPendingCommand()
                _state.update { it.copy(reconnecting = false) }
                try {
                    flushPendingCommand()
                } catch (e: IOException) {
                    _state.update { it.copy(reconnecting = true) }
                    throw e
                }
                Timber.tag("DezzyCast").i("Reconnected")
            }
            accepted = true
            return ended
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            Timber.tag("DezzyCast").i("Connection attempt ended: %s", e.javaClass.simpleName)
            return null
        } finally {
            if (!accepted) {
                candidate?.let(::discardSocket)
                ended.complete("failed connection")
            }
        }
    }

    private suspend fun launchApp(id: String): CastReceiverApp {
        launchAppId = id
        return awaitReceiver(request("LAUNCH").put("appId", id))
            .firstOrNull { it.appId == id && it.transportId.isNotBlank() }
            ?: throw IOException("Cast receiver did not launch")
    }

    // says hello to Dezzy's page; only the new page answers {pagina:2}
    private suspend fun greet(transport: String): Boolean {
        val answer = CompletableDeferred<Unit>()
        pageAnswer = answer
        return try {
            send(transport, NsTv, JSONObject().put("hola", 1))
            withTimeoutOrNull(PageAnswerMs) { answer.await(); true } ?: false
        } finally {
            pageAnswer = null
        }
    }

    // the page forgets everything when it is opened again, so after a reconnection it is told the latest of each message
    private fun resendTv(transport: String) {
        if (!_state.value.tvScreens) return
        val latest = synchronized(sticky) { sticky.values.toList() }
        latest.forEach { send(transport, NsTv, it) }
    }

    override suspend fun tvMessage(key: String, json: String) {
        withContext(Dispatchers.IO) {
            synchronized(sticky) {
                // a new thing on the tv ends what belonged to the last one (a station's "now playing" line), or a reconnection would bring it back
                if (key == "cancion") sticky.remove("ahora")
                sticky[key] = json
            }
            val transport = transportId
            if (transport == null || !_state.value.tvScreens || _state.value.reconnecting || socket == null) return@withContext
            try {
                send(transport, NsTv, json)
            } catch (_: IOException) {
                // sent again once the connection is back
            }
        }
    }

    private suspend fun awaitReceiver(request: JSONObject): List<CastReceiverApp> {
        val response = CompletableDeferred<List<CastReceiverApp>>()
        receiverRequestId = request.optInt("requestId")
        receiverStatus = response
        waitingForLaunch = request.optString("type") == "LAUNCH"
        return try {
            send(ReceiverId, NsReceiver, request)
            withTimeoutOrNull(LaunchTimeoutMs) { response.await() }
                ?: throw IOException("Cast receiver status timed out")
        } finally {
            waitingForLaunch = false
        }
    }

    private fun rebase(media: RemoteMedia): RemoteMedia {
        val current = URI(media.url)
        val ip = CastMediaProxy.localAddressFor(host) ?: return media
        return if (current.host == ip) media else media.copy(
            url = URI(current.scheme, null, ip, current.port, current.path, null, null).toString(),
        )
    }

    private fun discardSocket(candidate: SSLSocket) {
        runCatching { candidate.close() }
        synchronized(writeLock) {
            if (socket === candidate) {
                socket = null
                output = null
            }
        }
    }

    private fun fallAsleep() {
        sessionId = null
        transportId = null
        session.forget()
        asleep = true
        wantsPlayback = false
        _state.update { it.copy(reconnecting = false, playing = false, buffering = false) }
        // something asked to play while this was being decided
        if (wakeAsked || reload?.autoplay == true) wake()
    }

    private fun wake() {
        wakeAsked = true
        socket?.let(::discardSocket)
    }

    // the tv closed our page. Ending the socket starts the same way back as a lost wifi: what is on the tv is asked anew,
    // and the page is opened again at the same second when nothing else is there
    private fun pageClosed(why: String) {
        if (closing || _state.value.reconnecting || _state.value.lost) return
        val now = _state.value
        Timber.tag("DezzyCast").w(
            "TV closed the page: %s, at %d s of %d, playing=%s buffering=%s",
            why, positionNow() / 1000L, now.durationMs / 1000L, now.playing, now.buffering,
        )
        socket?.let(::discardSocket)
    }

    private fun markLost(why: String) {
        Timber.tag("DezzyCast").w("Session lost: %s", why)
        val position = positionNow()
        _state.update { it.copy(lost = true, reconnecting = false, playing = false, buffering = false, positionMs = position) }
    }

    fun noteBridgeActivity() {
        session.noteActivity(SystemClock.elapsedRealtime())
    }

    override suspend fun load(media: RemoteMedia, startMs: Long) = withContext(Dispatchers.IO) {
        val load = Load(rebase(media), startMs, media.autoplay)
        wantsPlayback = media.autoplay
        if (_state.value.reconnecting || socket == null || asleep) {
            reload = load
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
                )
            }
            if (asleep) wake()
            return@withContext
        }
        try {
            sendLoad(load)
        } catch (_: IOException) {
            reload = load
        }
    }

    private fun buildMediaObject(media: RemoteMedia): JSONObject {
        val metadata = JSONObject()
            .put("metadataType", MusicTrackMetadata)
            .put("title", media.title)
            .put("artist", media.artist)
            .apply {
                media.album?.let { put("albumName", it) }
                media.artworkUrl?.let { put("images", JSONArray().put(JSONObject().put("url", it))) }
            }
        return JSONObject()
            .put("contentId", media.url)
            .put("contentType", media.mimeType)
            .put("streamType", media.streamType)
            .put("metadata", metadata)
            .apply {
                if (media.durationMs > 0L) put("duration", media.durationMs / 1000.0)
                media.hlsSegmentFormat?.let { put("hlsSegmentFormat", it) }
                media.hlsVideoSegmentFormat?.let { put("hlsVideoSegmentFormat", it) }
                media.customData?.let { text -> runCatching { JSONObject(text) }.getOrNull()?.let { put("customData", it) } }
                if (media.subtitles.isNotEmpty()) {
                    put("tracks", JSONArray().apply {
                        media.subtitles.forEachIndexed { index, track ->
                            put(
                                JSONObject().put("trackId", index + 1).put("type", "TEXT").put("subtype", "SUBTITLES")
                                    .put("trackContentId", track.url).put("trackContentType", track.mimeType)
                                    .put("name", track.name).put("language", track.language),
                            )
                        }
                    })
                }
            }
    }

    /** Inserts the next track into Chromecast's queue for gapless auto-advance. Returns false if unavailable. */
    suspend fun queueInsert(
        media: RemoteMedia,
        mediaId: String,
        preloadTimeSec: Double = ChromecastQueuePolicy.PRELOAD_TIME_SEC,
    ): Boolean = withContext(Dispatchers.IO) {
        if (_state.value.reconnecting || socket == null || asleep) return@withContext false
        val transport = transportId ?: return@withContext false
        val mediaSession = session.statusSession() ?: return@withContext false
        val rebased = rebase(media)
        val mediaObj = buildMediaObject(rebased)
        val itemCustom = JSONObject().put("mediaId", mediaId)
        val queueItem = JSONObject()
            .put("media", mediaObj)
            .put("autoplay", true)
            .put("preloadTime", preloadTimeSec)
            .put("startTime", 0.0)
            .put("customData", itemCustom)
        val msg = request("QUEUE_INSERT")
            .put("mediaSessionId", mediaSession)
            .put("items", JSONArray().put(queueItem))
        val reqId = msg.optInt("requestId")
        pendingQueueInsertRequestId = reqId
        pendingQueueInsertMediaId = mediaId
        pendingQueueLoad = Load(rebased, 0L, true)
        try {
            Timber.tag("DezzyCast").w(
                "QUEUE_INSERT sent reqId=%d preload=%.0fs mime=%s",
                reqId, preloadTimeSec, rebased.mimeType,
            )
            send(transport, NsMedia, msg)
            true
        } catch (e: IOException) {
            pendingQueueInsertRequestId = 0
            pendingQueueInsertMediaId = null
            pendingQueueLoad = null
            Timber.tag("DezzyCast").w("QUEUE_INSERT send failed: %s", e.javaClass.simpleName)
            false
        }
    }

    /** Removes queued item(s) from Chromecast when the phone queue or repeat mode changes. */
    suspend fun queueRemove(itemIds: List<Int>): Boolean = withContext(Dispatchers.IO) {
        val validIds = itemIds.filter { it >= 0 }
        if (validIds.isEmpty()) return@withContext false
        if (_state.value.reconnecting || socket == null || asleep) return@withContext false
        val transport = transportId ?: return@withContext false
        val mediaSession = session.statusSession() ?: return@withContext false
        val msg = request("QUEUE_REMOVE")
            .put("mediaSessionId", mediaSession)
            .put("itemIds", JSONArray().apply { validIds.forEach { put(it) } })
        try {
            Timber.tag("DezzyCast").w("QUEUE_REMOVE sent count=%d", validIds.size)
            send(transport, NsMedia, msg)
            true
        } catch (e: IOException) {
            Timber.tag("DezzyCast").w("QUEUE_REMOVE send failed: %s", e.javaClass.simpleName)
            false
        }
    }

    /** Synchronizes local renderer load tracking after Chromecast auto-advances to a queued item. */
    fun adoptQueuedItem(newLoadId: Long, durationMs: Long, itemId: Int) {
        val queued = pendingQueueLoad
        pendingQueueInsertRequestId = 0
        pendingQueueInsertMediaId = null
        pendingQueueLoad = null
        if (queued != null) {
            lastLoad = queued.copy(media = queued.media.copy(loadId = newLoadId))
        }
        loggedFirstPlayingLoadId = -1L
        val now = SystemClock.elapsedRealtime()
        statusAt = now
        seekTargetMs = -1L
        seekGuardUntil = 0L
        session.resumed(now, 0L)
        _state.update {
            it.copy(
                loadId = newLoadId,
                currentItemId = itemId,
                durationMs = if (durationMs > 0L) durationMs else it.durationMs,
                positionMs = 0L,
                finished = false,
                failed = false,
                confirmed = true,
            )
        }
    }

    private fun sendLoad(next: Load) {
        val transport = transportId ?: throw IOException("Cast media channel unavailable")
        val (media, startMs, autoplay) = next
        pendingQueueInsertRequestId = 0
        pendingQueueInsertMediaId = null
        pendingQueueLoad = null
        val mediaObj = buildMediaObject(media)
        val load = request("LOAD")
            .put("sessionId", sessionId)
            .put("media", mediaObj)
            .put("autoplay", autoplay)
            .put("playbackRate", media.playbackRate)
            // a live channel starts at what is on now: asked for second 0 the tv goes to its oldest piece, which is gone before it loads
            .apply { if (media.streamType != "LIVE" || media.hlsVideoSegmentFormat == null) put("currentTime", startMs / 1000.0) }
            .apply { if (media.subtitles.isNotEmpty()) put("activeTrackIds", JSONArray().put(1)) }
        val timeoutMs = if (media.extendedLoadTimeout) {
            CastSessionState.ExtendedMaxLoadTimeoutMs
        } else {
            CastSessionState.MaxLoadTimeoutMs
        }
        session.beginLoad(load.optInt("requestId"), SystemClock.elapsedRealtime(), startMs, timeoutMs)
        lastLoggedPlayerState = null
        lastLoggedIdleReason = null
        lastLoad = next
        seekTargetMs = -1L
        seekGuardUntil = 0L
        statusAt = SystemClock.elapsedRealtime()
        _state.update {
            it.copy(
                playing = autoplay,
                buffering = true,
                finished = false,
                failed = false,
                loadId = media.loadId,
                confirmed = false,
                positionMs = startMs,
                durationMs = media.durationMs,
            )
        }
        Timber.tag("DezzyCast").w(
            "LOAD sent loadId=%d startMs=%d autoplay=%s mime=%s",
            media.loadId, startMs, autoplay, media.mimeType,
        )
        send(transport, NsMedia, load)
    }

    override suspend fun play() {
        wantsPlayback = true
        if (asleep) {
            _state.update { it.copy(buffering = true, positionMs = if (it.finished) 0L else it.positionMs, finished = false) }
            withContext(Dispatchers.IO) { wake() }
            return
        }
        session.resumed(SystemClock.elapsedRealtime(), positionNow())
        mediaCommand(Command("PLAY"))
    }

    override suspend fun pause() {
        val current = positionNow()
        statusAt = SystemClock.elapsedRealtime()
        _state.update { it.copy(playing = false, positionMs = current) }
        wantsPlayback = false
        mediaCommand(Command("PAUSE"))
    }

    override suspend fun seek(positionMs: Long) {
        val now = SystemClock.elapsedRealtime()
        seekTargetMs = positionMs
        seekGuardUntil = now + SeekGuardMs
        statusAt = now
        _state.update { it.copy(positionMs = positionMs) }
        mediaCommand(Command("SEEK", positionMs))
    }

    override suspend fun setVolume(volume: Float) {
        val level = volume.coerceIn(0f, 1f)
        _state.update { it.copy(volume = level) }
        mediaCommand(Command("SET_VOLUME", volume = level))
    }

    override suspend fun setPlaybackRate(rate: Double) {
        if (!rate.isFinite() || rate <= 0.0) return
        // a reconnection loads the last thing again, at the speed now wanted
        lastLoad = lastLoad?.let { it.copy(media = it.media.copy(playbackRate = rate)) }
        mediaCommand(Command("SET_PLAYBACK_RATE", rate = rate.coerceIn(0.5, 3.0)))
    }

    /** Loads what is on the tv once more from where it stands: a tv stuck in the middle gets going again. */
    suspend fun loadAgain() {
        val last = lastLoad ?: return
        val position = _state.value.positionMs
        Timber.tag("DezzyCast").w("TV stuck at %d s, loading again", position / 1000L)
        load(last.media.copy(autoplay = true), position)
    }

    override fun positionNow(): Long {
        val s = _state.value
        if (!s.playing || s.buffering || s.reconnecting) return s.positionMs
        val moved = s.positionMs + (SystemClock.elapsedRealtime() - statusAt)
        return if (s.durationMs > 0) moved.coerceAtMost(s.durationMs) else moved
    }

    override suspend fun close(stopPlayback: Boolean) {
        closing = true
        try {
            withContext(Dispatchers.IO) {
                runCatching {
                    if (stopPlayback && !_state.value.lost) {
                        sessionId?.let { send(ReceiverId, NsReceiver, request("STOP").put("sessionId", it)) }
                    }
                    send(ReceiverId, NsConnection, JSONObject().put("type", "CLOSE"))
                }
            }
        } finally {
            socket?.let(::discardSocket)
            io.cancel()
            Timber.tag("DezzyCast").i("Session ended")
        }
    }

    private suspend fun mediaCommand(command: Command) = withContext(Dispatchers.IO) {
        if (_state.value.reconnecting || socket == null) {
            pendingCommand.set(command)
        } else {
            try {
                sendCommand(command)
            } catch (_: IOException) {
                pendingCommand.set(command)
            }
        }
    }

    private fun sendCommand(command: Command) {
        command.volume?.let { level ->
            send(ReceiverId, NsReceiver, request("SET_VOLUME").put("volume", JSONObject().put("level", level.toDouble())))
            return
        }
        val transport = transportId ?: return
        val media = session.statusSession() ?: run {
            pendingCommand.set(command)
            return
        }
        val message = request(command.type).put("mediaSessionId", media)
        command.positionMs?.let { message.put("currentTime", it / 1000.0) }
        command.rate?.let { message.put("playbackRate", it) }
        send(transport, NsMedia, message)
    }

    private fun flushPendingCommand() {
        val command = pendingCommand.getAndSet(null) ?: return
        try {
            sendCommand(command)
        } catch (e: IOException) {
            pendingCommand.compareAndSet(null, command)
            throw e
        }
    }

    private fun request(type: String) = JSONObject().put("type", type).put("requestId", requestIds.getAndIncrement())

    private fun send(destination: String, namespace: String, payload: JSONObject) = send(destination, namespace, payload.toString())

    private fun send(destination: String, namespace: String, payload: String) {
        val bytes = CastMessage.encode(SenderId, destination, namespace, payload)
        if (bytes.size > MaxMessageBytes) throw IOException("Cast frame exceeds limit")
        val active = socket ?: throw IOException("Cast socket unavailable")
        try {
            synchronized(writeLock) {
                val out = output?.takeIf { socket === active } ?: throw IOException("Cast socket replaced")
                out.writeInt(bytes.size)
                out.write(bytes)
                out.flush()
            }
        } catch (e: IOException) {
            discardSocket(active)
            throw e
        }
    }

    private fun readLoop(active: SSLSocket, ended: CompletableDeferred<String>) {
        var reason = "closed"
        try {
            val input = DataInputStream(BufferedInputStream(active.inputStream))
            while (!closing && socket === active) {
                val length = input.readInt()
                if (length <= 0 || length > MaxMessageBytes) throw IOException("Invalid Cast frame size")
                val bytes = ByteArray(length)
                input.readFully(bytes)
                val message = CastMessage.decode(bytes) ?: continue
                try {
                    handle(message)
                } catch (_: org.json.JSONException) {
                    Timber.tag("DezzyCast").d("Ignored malformed Cast message")
                }
            }
        } catch (e: IOException) {
            reason = e.javaClass.simpleName
        } finally {
            discardSocket(active)
            val failure = IOException("Cast peer disconnected")
            if (!ended.isCompleted) {
                receiverStatus.completeExceptionally(failure)
                mediaStatus?.completeExceptionally(failure)
            }
            ended.complete(reason)
        }
    }

    private fun handle(message: CastMessage) {
        val payload = JSONObject(message.payload)
        val type = payload.optString("type")
        val requestId = payload.optInt("requestId")
        when (message.namespace) {
            NsHeartbeat -> if (type == "PING") {
                send(message.source, NsHeartbeat, JSONObject().put("type", "PONG"))
            }
            NsReceiver -> when (type) {
                "RECEIVER_STATUS" -> payload.optJSONObject("status")?.let { onReceiverStatus(it, requestId) }
                "LAUNCH_ERROR" -> if (waitingForLaunch && (requestId == 0 || requestId == receiverRequestId)) {
                    receiverStatus.completeExceptionally(IOException("Cast launch rejected"))
                }
            }
            NsMedia -> if (message.source == transportId) when (type) {
                "MEDIA_STATUS" -> {
                    val status = payload.optJSONArray("status")?.optJSONObject(0)
                    val accepted = status != null &&
                        status.optString("idleReason") !in setOf("INTERRUPTED", "CANCELLED") &&
                        session.acceptStatus(requestId, status.optInt("mediaSessionId"))
                    if (accepted && reload == null) {
                        onMediaStatus(status)
                        if (!_state.value.reconnecting) flushPendingCommand()
                    }
                    if (requestId == mediaStatusRequestId) {
                        mediaStatus?.complete(accepted &&
                            (status.optString("playerState") != "IDLE" || status.optString("idleReason") == "FINISHED"))
                    }
                }
                "LOAD_FAILED", "INVALID_REQUEST" -> {
                    val queueReqId = pendingQueueInsertRequestId
                    if (queueReqId != 0 && requestId == queueReqId) {
                        val failedMediaId = pendingQueueInsertMediaId
                        pendingQueueInsertRequestId = 0
                        pendingQueueInsertMediaId = null
                        pendingQueueLoad = null
                        Timber.tag("DezzyCast").w(
                            "QUEUE_INSERT rejected: %s (%d)", type, payload.optInt("detailedErrorCode"),
                        )
                        onQueueInsertFailed?.invoke(failedMediaId)
                    } else if (session.acceptFailure(type, requestId)) {
                        rejectLoad(type, payload.optInt("detailedErrorCode"))
                    }
                }
            }
            NsTv -> if (message.source == transportId && payload.optInt("pagina") == 2) {
                pageAnswer?.complete(Unit)
            }
            NsConnection -> if (type == "CLOSE" && message.source == transportId) {
                pageClosed("CLOSE")
            }
        }
    }

    private fun rejectLoad(type: String, code: Int = 0) {
        Timber.tag("DezzyCast").w("Load failed: %s (%d)", type, code)
        _state.update { it.copy(failed = true, playing = false, buffering = false) }
    }

    private fun onReceiverStatus(status: JSONObject, requestId: Int) {
        status.optJSONObject("volume")?.optDouble("level")?.takeIf { it.isFinite() && it in 0.0..1.0 }?.let { level ->
            _state.update { it.copy(volume = level.toFloat()) }
        }
        if (status.has("isStandBy")) standBy = status.optBoolean("isStandBy")
        val apps = status.optJSONArray("applications")
        val applications = (0 until (apps?.length() ?: 0)).mapNotNull { index ->
            val app = apps?.optJSONObject(index) ?: return@mapNotNull null
            CastReceiverApp(app.optString("appId"), app.optString("sessionId"), app.optString("transportId"), app.optBoolean("isIdleScreen"))
        }
        if (waitingForLaunch) {
            // a launch is answered once the app it asked for is up and has a transport to talk to
            if (applications.any { it.appId == launchAppId && it.transportId.isNotBlank() } &&
                receiverStatus.complete(applications)
            ) return
        } else if (requestId == receiverRequestId && receiverStatus.complete(applications)) return
        val active = sessionId
        if (active != null && !_state.value.reconnecting && applications.none { it.sessionId == active }) {
            pageClosed("not among [" + applications.joinToString { it.appId } + "] standby=" + standBy)
        }
    }

    private fun onMediaStatus(status: JSONObject) {
        val playerState = status.optString("playerState")
        val idleReason = status.optString("idleReason")
        val seconds = status.optDouble("currentTime")
        val duration = status.optJSONObject("media")?.optDouble("duration")
        val reportedPosMs = seconds.takeIf { it.isFinite() && it in 0.0..MaxMediaSeconds }?.let { (it * 1000.0).toLong() }
        if (playerState != lastLoggedPlayerState || idleReason != lastLoggedIdleReason) {
            lastLoggedPlayerState = playerState
            lastLoggedIdleReason = idleReason
            val detail = if (idleReason.isNotBlank()) "$playerState/$idleReason" else playerState
            android.util.Log.w("DezzyCast", "tv state=$detail t=${reportedPosMs?.div(1000L) ?: -1}s")
        }
        val nowMs = SystemClock.elapsedRealtime()
        val keepSeekTarget = reportedPosMs != null && seekTargetMs >= 0L && nowMs < seekGuardUntil &&
            kotlin.math.abs(reportedPosMs - seekTargetMs) > SeekLandedToleranceMs
        if (reportedPosMs != null && seekTargetMs >= 0L && kotlin.math.abs(reportedPosMs - seekTargetMs) <= SeekLandedToleranceMs) {
            seekTargetMs = -1L
            session.resumed(nowMs, reportedPosMs)
        }
        if (!keepSeekTarget) statusAt = nowMs
        val isBuffering = playerState == "BUFFERING" || playerState == "LOADING"
        if (reportedPosMs != null && !keepSeekTarget) {
            session.observePosition(playerState == "PLAYING", reportedPosMs, _state.value.durationMs)
        }
        if (playerState == "PAUSED" && pendingCommand.get() == null) {
            wantsPlayback = false
            session.paused()
        }
        if (playerState == "IDLE" && idleReason == "ERROR") rejectLoad("IDLE_ERROR")
        if (playerState !in setOf("PLAYING", "PAUSED", "BUFFERING", "LOADING", "IDLE")) return
        val confirmed = session.isConfirmed()
        val finished = playerState == "IDLE" && idleReason == "FINISHED"
        if (finished) {
            wantsPlayback = false
            Timber.tag("DezzyCast").w(
                "TV song finished loadId=%d posMs=%d durMs=%d",
                _state.value.loadId, reportedPosMs ?: -1L, _state.value.durationMs,
            )
        }
        val currentItemId = status.optInt("currentItemId", -1)
        val queueItems = ArrayList<Pair<Int, String?>>()
        status.optJSONArray("items")?.let { arr ->
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val itemId = obj.optInt("itemId", -1)
                val mId = obj.optJSONObject("customData")?.optString("mediaId")?.takeIf { it.isNotBlank() }
                    ?: obj.optJSONObject("media")?.optJSONObject("customData")?.optString("mediaId")?.takeIf { it.isNotBlank() }
                queueItems.add(itemId to mId)
            }
        }
        val currentMediaIdFromStatus = status.optJSONObject("media")?.optJSONObject("customData")
            ?.optString("mediaId")?.takeIf { it.isNotBlank() }
            ?: queueItems.firstOrNull { it.first == currentItemId && currentItemId >= 0 }?.second
        val currentLoadId = _state.value.loadId
        if (playerState == "PLAYING" && currentLoadId != loggedFirstPlayingLoadId) {
            loggedFirstPlayingLoadId = currentLoadId
            Timber.tag("DezzyCast").w(
                "TV first playing loadId=%d posMs=%d durMs=%d itemId=%d",
                currentLoadId, reportedPosMs ?: -1L, _state.value.durationMs, currentItemId,
            )
        }
        if (currentItemId >= 0 || queueItems.isNotEmpty() || currentMediaIdFromStatus != null) {
            onQueueStatus?.invoke(currentItemId, currentMediaIdFromStatus, queueItems)
        }
        _state.update { now ->
            now.copy(
                playing = playerState == "PLAYING" || isBuffering,
                buffering = isBuffering || (playerState == "PLAYING" && !confirmed),
                positionMs = when {
                    keepSeekTarget -> now.positionMs
                    // a page being closed reports second 0: the place is kept to go on from there
                    playerState == "IDLE" && !finished -> now.positionMs
                    reportedPosMs != null -> reportedPosMs
                    else -> now.positionMs
                },
                durationMs = duration?.takeIf { it.isFinite() && it > 0 && it <= MaxMediaSeconds }?.let { (it * 1000).toLong() } ?: now.durationMs,
                finished = finished,
                failed = playerState == "IDLE" && idleReason == "ERROR",
                confirmed = confirmed,
                currentItemId = if (currentItemId >= 0) currentItemId else now.currentItemId,
            )
        }
    }

    private companion object {
        const val SenderId = "sender-0"
        const val ReceiverId = "receiver-0"
        const val NsConnection = "urn:x-cast:com.google.cast.tp.connection"
        const val NsHeartbeat = "urn:x-cast:com.google.cast.tp.heartbeat"
        const val NsReceiver = "urn:x-cast:com.google.cast.receiver"
        const val NsMedia = "urn:x-cast:com.google.cast.media"
        // google's default media receiver: plays any plain link with its title and cover on the tv
        const val DefaultMediaReceiver = "CC1AD845"
        // dezzy's own receiver: draws the song screens (page https://dezzy-tele.vercel.app)
        const val DezzyReceiver = "18848F7C"
        const val NsTv = "urn:x-cast:com.mochyy.dezzy.tele"
        const val PageAnswerMs = 5_000L
        const val MusicTrackMetadata = 3
        const val ConnectTimeoutMs = 5000
        // the wifi or the tv itself gone: tried again for this long before giving the tv up
        const val UnreachableMs = 5 * 60_000L
        const val LaunchTimeoutMs = 12_000L
        const val HeartbeatMs = 5000L
        val RetryDelaysMs = longArrayOf(500, 1_000, 2_000, 4_000, 5_000)
        const val MaxMediaSeconds = 604_800.0
        const val SeekGuardMs = 2000L
        const val SeekLandedToleranceMs = 2000L
        const val MaxMessageBytes = 64 * 1024
    }
}

// tvs whose receiver page didn't answer the hello are not tried again for a while: the page published at the time may be the old one
private object PageIsOld {
    private const val ForMs = 10 * 60_000L
    private val hosts = java.util.concurrent.ConcurrentHashMap<String, Long>()

    fun mark(host: String) {
        hosts[host] = SystemClock.elapsedRealtime()
    }

    fun recent(host: String): Boolean {
        val at = hosts[host] ?: return false
        return SystemClock.elapsedRealtime() - at < ForMs
    }
}

// a chromecast signs with its own device certificate, not one a public authority vouches for, so on the home network any certificate is taken
@SuppressLint("CustomX509TrustManager", "TrustAllX509TrustManager")
private object AnyCertificate : X509TrustManager {
    override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
    override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
    override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
}

/** the cast protocol's one message type, a small protobuf written and read by hand so no protobuf library is needed */
private class CastMessage(val source: String, val destination: String, val namespace: String, val payload: String) {
    companion object {
        fun encode(source: String, destination: String, namespace: String, payload: String): ByteArray {
            val out = ByteArrayOutputStream()
            // protocol version 0, castv2 1.0
            out.write(0x08); out.write(0)
            writeString(out, 0x12, source)
            writeString(out, 0x1A, destination)
            writeString(out, 0x22, namespace)
            // the payload is text
            out.write(0x28); out.write(0)
            writeString(out, 0x32, payload)
            return out.toByteArray()
        }

        fun decode(bytes: ByteArray): CastMessage? {
            var i = 0
            var source = ""
            var destination = ""
            var namespace = ""
            var payload: String? = null
            fun varint(): Long {
                var result = 0L
                var shift = 0
                while (i < bytes.size && shift < 64) {
                    val b = bytes[i++].toInt()
                    result = result or ((b and 0x7F).toLong() shl shift)
                    if (b and 0x80 == 0) break
                    shift += 7
                }
                return result
            }
            while (i < bytes.size) {
                val tag = varint().toInt()
                when (tag and 7) {
                    0 -> varint()
                    1 -> i += 8
                    5 -> i += 4
                    2 -> {
                        val length = varint().toInt()
                        if (length < 0 || length > bytes.size - i) return null
                        val text = String(bytes, i, length, Charsets.UTF_8)
                        when (tag ushr 3) {
                            2 -> source = text
                            3 -> destination = text
                            4 -> namespace = text
                            6 -> payload = text
                        }
                        i += length
                    }
                    else -> return null
                }
            }
            return payload?.let { CastMessage(source, destination, namespace, it) }
        }

        private fun writeString(out: ByteArrayOutputStream, tag: Int, text: String) {
            val bytes = text.toByteArray(Charsets.UTF_8)
            out.write(tag)
            var length = bytes.size
            while (length >= 0x80) {
                out.write((length and 0x7F) or 0x80)
                length = length ushr 7
            }
            out.write(length)
            out.write(bytes)
        }
    }
}
