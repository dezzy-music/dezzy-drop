// FilmForCast.kt

package com.mochyy.mochymusic.cast

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.AtomicFile
import android.widget.Toast
import androidx.annotation.StringRes
import com.lagradost.cloudstream3.ui.player.FilmLinkType
import com.lagradost.cloudstream3.ui.player.FilmSnapshot
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.cast.FilmCastRules.Reason
import com.mochyy.mochymusic.movies.FilmRemote
import com.mochyy.mochymusic.movies.LiveOnTv
import com.mochyy.mochymusic.movies.MoviesPlayback
import com.mochyy.mochymusic.playback.CastConnectionHandler
import com.mochyy.mochymusic.utils.AppProxy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.DataInputStream
import java.io.File
import java.net.Proxy
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.TimeUnit

private fun castLog(msg: String) {
    try { android.util.Log.w("DezzyCast", msg) } catch (_: Throwable) { }
}

/** the address the tv is reached at, null for a kind of receiver that has none */
internal fun receiverHost(tv: RemoteRenderer): String? = when (tv) {
    is ChromecastRenderer -> tv.host
    is RokuRenderer -> tv.host
    is DlnaRenderer -> tv.host
    is ComputerRenderer -> tv.host
    else -> null
}?.takeIf { it.isNotBlank() }

/** one plain-words notice on screen (the film player is another window, so a toast and not the app's own banner) */
internal fun castNotice(context: Context, @StringRes text: Int) {
    Handler(Looper.getMainLooper()).post {
        try { Toast.makeText(context.applicationContext, text, Toast.LENGTH_LONG).show() } catch (_: Exception) { }
    }
}

internal fun castNoticeText(context: Context, text: String) {
    Handler(Looper.getMainLooper()).post {
        try { Toast.makeText(context.applicationContext, text, Toast.LENGTH_LONG).show() } catch (_: Exception) { }
    }
}

/** a file of the phone (content:// or file://) served to the tv with ranges; null when it can't be */
internal suspend fun serveLocalForCast(context: Context, uri: String, mime: String, host: String, proxy: CastMediaProxy): CastMediaProxy.ServedTrack? =
    proxy.serveOpener(
        receiverHost = host, mimeType = mime, length = CastLocalFiles.lengthOf(context, uri),
        open = { offset -> CastLocalFiles.openAt(context, uri, offset) }, dlnaFeatures = "*",
    )

internal suspend fun localVideoMime(context: Context, uri: String): String = withContext(Dispatchers.IO) {
    val type = runCatching { context.contentResolver.getType(Uri.parse(uri)) }.getOrNull()
    type?.takeIf { it.startsWith("video/") }
        ?: if (Uri.parse(uri).lastPathSegment?.endsWith(".mkv", ignoreCase = true) == true) "video/x-matroska" else "video/mp4"
}

internal fun localNotice(reason: Reason): Int = when (reason) {
    Reason.MISSING_INIT -> R.string.fcast_video_missing_start
    Reason.DRM -> R.string.fcast_drm
    else -> R.string.fcast_video_prepare_failed
}

internal suspend fun unreadableLocalVideo(context: Context, uri: String): Reason = withContext(Dispatchers.IO) {
    val lackingInit = runCatching {
        CastLocalFiles.openAt(context, uri, 0)?.use { raw ->
            val input = DataInputStream(raw.buffered())
            var examined = 0
            repeat(16) {
                val size = input.readInt()
                val name = ByteArray(4).also(input::readFully).toString(Charsets.US_ASCII)
                if (size !in 8..(65_536 - examined)) return@use false
                when (name) {
                    "moov" -> return@use false
                    "moof" -> return@use true
                }
                if (input.skipBytes(size - 8) != size - 8) return@use false
                examined += size
            }
            false
        }
    }.getOrNull() == true
    if (lackingInit) Reason.MISSING_INIT else Reason.BROKEN
}

internal sealed interface LocalTsCast {
    class Ok(val served: CastMediaProxy.ServedTrack, val durationMs: Long) : LocalTsCast
    class No(val reason: HlsUnsupported) : LocalTsCast
}

internal suspend fun readLocalTsFilm(context: Context, uri: String): LocalTsFilm? {
    val began = SystemClock.elapsedRealtime()
    return withContext(Dispatchers.IO) {
        val length = CastLocalFiles.lengthOf(context, uri)
        val modified = CastLocalFiles.modifiedAt(context, uri)
        val open = { offset: Long -> CastLocalFiles.openAt(context, uri, offset) }
        val index = if (modified > 0L && length > 0L) {
            val key = MessageDigest.getInstance("SHA-256").digest("$uri\n$length\n$modified".toByteArray())
                .joinToString("") { "%02x".format(it) }
            AtomicFile(File(context.cacheDir, "cast_ts_index_$key"))
        } else null
        val saved = index?.let { file -> runCatching { file.openRead().use { LocalTsFilm.readIndex(it, length, open) } }.getOrNull() }
        if (saved != null) {
            castLog("ts index reused: ${saved.pieceCount} pieces")
            return@withContext saved
        }
        val scanned = LocalTsFilm.read(length, open) ?: return@withContext null
        val elapsed = SystemClock.elapsedRealtime() - began
        castLog("ts index: ${scanned.pieceCount} pieces in $elapsed ms")
        if (index != null && elapsed > 10_000L) runCatching {
            val out = index.startWrite()
            try {
                scanned.writeIndex(out)
                index.finishWrite(out)
            } catch (e: Exception) {
                index.failWrite(out)
                throw e
            }
            context.cacheDir.listFiles()?.filter { it.name.startsWith("cast_ts_index_") && it.name.length == 78 }
                ?.sortedByDescending(File::lastModified)?.drop(8)?.forEach(File::delete)
        }
        scanned
    }
}

internal suspend fun serveLocalTsForRoku(
    context: Context,
    uri: String,
    host: String,
    proxy: CastMediaProxy,
    profile: DeviceFormatProfile,
): LocalTsCast? {
    val began = SystemClock.elapsedRealtime()
    val film = readLocalTsFilm(context, uri) ?: return null
    val parsed = withContext(Dispatchers.IO) { film.probeFirstPiece() } ?: return null
    val video = parsed.video ?: return null
    if (video.codec != TsCodec.H264) return null
    val spsInfo = parsed.spsInfo ?: return null
    if (spsInfo.bitDepth > 8 || spsInfo.chroma != 1) return null
    if (spsInfo.width > profile.maxWidth || spsInfo.height > profile.maxHeight) return null
    val audio = parsed.audio
    if (audio != null && !CastDeviceFormat.hlsAudioAllowed(audio.codec, profile)) return null
    val route = LocalTsRokuRoute(film)
    val served = proxy.serveRoute(host, route, "index.m3u8", Fmp4HlsRoute.PlaylistMime) ?: return LocalTsCast.No(HlsUnsupported.BROKEN)
    castLog("local ts roku: ${spsInfo.width}x${spsInfo.height}, ${film.pieceCount} pieces in ${SystemClock.elapsedRealtime() - began} ms -> ts")
    return LocalTsCast.Ok(served, film.totalDurationMs)
}

/**
 * A file of the phone that is MPEG-TS inside (whatever its name says), repackaged piece by piece for a Chromecast.
 * Null when it is anything else, so the caller sends it the ordinary way.
 */
internal suspend fun serveLocalTsForCast(context: Context, uri: String, host: String, proxy: CastMediaProxy): LocalTsCast? {
    val began = SystemClock.elapsedRealtime()
    val film = readLocalTsFilm(context, uri) ?: return null
    val convScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val conv = film.mux(
        scope = convScope,
        options = HlsOptions(preferredLanguage = Locale.getDefault().language),
        transcoderFactory = { MediaCodecAacTranscoder() },
    )
    var handedOver = false
    try {
        val opened = conv.open()
        castLog("ts file: ${film.pieceCount} pieces in ${SystemClock.elapsedRealtime() - began} ms, ready=${opened is HlsOpenResult.Ready}")
        if (opened !is HlsOpenResult.Ready) return LocalTsCast.No((opened as? HlsOpenResult.Unsupported)?.reason ?: HlsUnsupported.BROKEN)
        val info = opened.info
        castLog("local video: ${info.videoCodec} ${info.width}x${info.height} ${info.fps}fps, ${info.sourceAudio} ${info.audioChannels}ch, mpegts, ${info.durationSec.toLong()} s -> fmp4")
        val route = Fmp4HlsRoute(conv, convScope)
        handedOver = true
        val served = proxy.serveRoute(host, route, "index.m3u8", Fmp4HlsRoute.PlaylistMime) ?: return LocalTsCast.No(HlsUnsupported.BROKEN)
        return LocalTsCast.Ok(served, (opened.info.durationSec * 1000.0).toLong())
    } finally {
        if (!handedOver) {
            try { conv.close() } catch (_: Exception) { }
            convScope.cancel()
        }
    }
}

/** the plain-words notice for what made a source fail */
@StringRes
internal fun noticeFor(reason: Reason): Int = when (reason) {
    Reason.DRM -> R.string.fcast_drm
    Reason.TORRENT -> R.string.fcast_torrent
    Reason.NO_LINK -> R.string.fcast_no_link
    Reason.HEVC, Reason.VP9_AV1, Reason.OTHER_VIDEO -> R.string.fcast_video_picture_failed
    Reason.TEN_BIT, Reason.TOO_BIG, Reason.TOO_FAST -> R.string.fcast_video_size_failed
    Reason.UNSAFE_AUDIO -> R.string.fcast_video_sound_failed
    Reason.MISSING_INIT -> R.string.fcast_video_missing_start
    Reason.SPLIT_AUDIO, Reason.NOT_SIMPLE, Reason.NOT_SERVABLE, Reason.BROKEN -> R.string.fcast_fail_source
}

/**
 * A film or an episode of Dezzy Stream on the tv. It sends the phone's current link to the bridge in the shape the tv takes (docs:
 * design/transmitir-pruebas.md), switches to another source at the same second when the tv turns one down (three times at most),
 * saves "continue watching" from the tv's position and hands the film back to the phone when the tv lets go.
 *
 * With [channel] it is an open live channel: it has no other source, no position to keep and doesn't touch the film player.
 */
class FilmForCast(
    private val context: Context,
    private val handler: CastConnectionHandler,
    first: FilmSnapshot,
    private val channel: Boolean = false,
) : ExternalCast {
    override val id: String = "film"

    override val initialNow: CastNow
        get() = snap.let { CastNow(title = it.title, subtitle = author(it), artworkUrl = it.posterUrl, live = it.isLive, canSkip = false) }

    private val main = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.Default + CoroutineExceptionHandler { _, t -> castLog("film task ended: " + t.javaClass.simpleName) },
    )

    @Volatile private var snap: FilmSnapshot = first
    @Volatile private var started = false
    @Volatile private var ended = false
    @Volatile private var reloading = false
    @Volatile private var advancing = false
    @Volatile private var needNextSource = false
    @Volatile private var liveActive = false
    @Volatile private var watching = false
    @Volatile private var channelSeen = false
    @Volatile private var usingConverter = false
    @Volatile private var activeTorrentHash: String? = null
    @Volatile private var torrentDeniedMessage: String? = null
    @Volatile private var torrentNoSeeds = false
    private val cleanupScope = CoroutineScope(
        SupervisorJob() + Dispatchers.IO + CoroutineExceptionHandler { _, t -> castLog("torrent cleanup: " + t.javaClass.simpleName) },
    )
    private val torrentHttpClient by lazy {
        AppProxy.sharedClient.newBuilder()
            .proxy(Proxy.NO_PROXY)
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(90, TimeUnit.SECONDS)
            .build()
    }

    // where the next load begins; below zero it is the snapshot's own second
    @Volatile private var startAt = -1L
    @Volatile private var loadStartPos = 0L
    @Volatile private var loadedAt = 0L
    @Volatile private var lastPos = 0L
    @Volatile private var lastDur = 0L
    private var lastSaveAt = 0L
    private var lastPlaying = false
    private val localVideo = LocalVideoForCast(context)
    private val retries = FilmCastRules.SourceRetries(MaxSwitches)

    private val remote = object : FilmRemote {
        override fun play() = handler.play()
        override fun pause() = handler.pause()
        override fun seekTo(positionMs: Long) {
            localVideo.seek(positionMs)
            handler.seekTo(positionMs)
        }
        override fun positionMs(): Long = handler.currentPositionNow()
        override fun durationMs(): Long = handler.castDuration.value
        override fun isPlaying(): Boolean = handler.castIsPlaying.value
    }

    private sealed interface Built {
        class Ok(
            val served: CastMediaProxy.ServedTrack,
            val mime: String,
            val hlsSegmentFormat: String?,
            val durationMs: Long,
            val isLive: Boolean = false,
            val usedConverter: Boolean = false,
            val extraChildren: List<CastMediaProxy.ServedTrack> = emptyList(),
        ) : Built
        class No(val reason: Reason) : Built
    }

    private data class ConvertibleCandidate(
        val snapshot: FilmSnapshot,
        val client: okhttp3.OkHttpClient?,
        val diagnosticCodec: String?,
    )

    private enum class TorrentWaitState { READY, NO_SEEDS, FAILED }

    private class SubServed(val served: CastMediaProxy.ServedTrack, val track: RemoteSubtitle)

    // ---------------------------------------------------------------- plan

    override suspend fun plan(tv: RemoteRenderer, proxy: CastMediaProxy, loadId: Long): ExternalPlan? {
        reloading = false
        if (ended) return null
        val host = receiverHost(tv) ?: return stop(R.string.fcast_no_address)
        torrentDeniedMessage = null
        torrentNoSeeds = false
        usingConverter = false
        if (channel) {
            started = true
            LiveOnTv.show(snap.url) { handler.disconnect(keepPlaying = true) }
            watchChannel()
        } else if (!started) {
            val pre = onMain { MoviesPlayback.snapshot() } ?: return stop(R.string.fcast_no_link)
            if (pre.isDrm) return stop(R.string.fcast_drm)
            if (pre.isTorrent) {
                val perm = MoviesPlayback.ensureTorrentAllowedForCast(context, isSourceFallback = false)
                if (!perm.allowed) {
                    return stopWithMessage(perm.denialMessage ?: context.getString(R.string.fcast_torrent))
                }
            }
            val begun = onMain { MoviesPlayback.startCasting() } ?: return stop(R.string.fcast_no_link)
            snap = begun
            startAt = begun.positionMs
            started = true
            attach()
        }
        if (needNextSource) {
            needNextSource = false
            releaseActiveTorrent(keepForPhone = false)
            castNotice(context, R.string.fcast_trying_other)
            snap = onMain { MoviesPlayback.nextSource() } ?: return stop(R.string.fcast_fail_source)
        }
        var isFailoverSource = false
        val convertibleFallbacks = ArrayList<ConvertibleCandidate>()
        var lastReason = Reason.BROKEN
        while (true) {
            val s = snap
            val ownClient = if (channel) null else onMain { MoviesPlayback.httpClient() }
            if (s.isTorrent && isFailoverSource) {
                if (!onMain { MoviesPlayback.canAutoUseTorrentOnFallback(context) }) {
                    castLog("skipping torrent mirror without prior permission")
                    lastReason = Reason.TORRENT
                    if (!retries.tryNext()) break
                    val next = onMain { MoviesPlayback.nextSource() } ?: break
                    isFailoverSource = true
                    castNotice(context, R.string.fcast_trying_other)
                    snap = next
                    continue
                }
            }
            val built = try {
                build(if (channel) s.copy(url = finalUrl(s)) else s, tv, host, proxy, ownClient)
            } catch (e: CancellationException) {
                MoviesPlayback.setCastStatus(null)
                throw e
            } catch (e: Exception) {
                MoviesPlayback.setCastStatus(null)
                castLog("film source failed: " + e.javaClass.simpleName)
                Built.No(Reason.BROKEN)
            }
            if (built is Built.Ok) {
                return finishPlan(s, built, host, proxy, ownClient, loadId)
            }
            val reason = (built as Built.No).reason
            lastReason = reason
            if (s.url.isBlank() && s.localUri != null) return stop(localNotice(reason))
            if (channel) {
                // a channel that didn't answer may do so in a moment; a picture the tv can't show won't change
                if (reason != Reason.BROKEN) return stop(channelNotice(reason))
                if (!retries.tryNext()) return stop(R.string.livetv_channel_failed)
                delay(ChannelRetryMs)
                continue
            }
            if (s.url.isNotBlank() && !s.isTorrent && !s.isLive &&
                s.type != FilmLinkType.M3U8 && s.type != FilmLinkType.DASH &&
                FilmCastRules.isConvertibleFormatReason(reason)
            ) {
                convertibleFallbacks.add(ConvertibleCandidate(s, ownClient, reason.name.lowercase(Locale.ROOT)))
            }
            // protected films have no other way to the tv; the other sources may still do
            if (reason == Reason.NO_LINK && s.localUri == null && !s.hasNextSource) return stop(noticeFor(reason))
            if (!retries.tryNext()) break
            val next = onMain { MoviesPlayback.nextSource() } ?: break
            isFailoverSource = true
            releaseActiveTorrent(keepForPhone = false)
            castNotice(context, R.string.fcast_trying_other)
            snap = next
        }

        val profile = tv.deviceFormatProfile()
        if (profile.supportsTvScreens) {
            for (candidate in convertibleFallbacks) {
                val converted = try {
                    buildInternetFallbackConversion(candidate, tv, host, proxy)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    castLog("internet fallback conversion failed: " + e.javaClass.simpleName)
                    null
                }
                if (converted != null) {
                    snap = candidate.snapshot
                    return finishPlan(candidate.snapshot, converted, host, proxy, candidate.client, loadId)
                }
            }
        }
        torrentDeniedMessage?.let { return stopWithMessage(it) }
        if (torrentNoSeeds) return stop(R.string.fcast_torrent_no_seeds)
        return stop(noticeFor(lastReason))
    }

    private suspend fun finishPlan(
        s: FilmSnapshot,
        built: Built.Ok,
        host: String,
        proxy: CastMediaProxy,
        ownClient: okhttp3.OkHttpClient?,
        loadId: Long,
    ): ExternalPlan {
        MoviesPlayback.setCastStatus(null)
        loadedAt = SystemClock.elapsedRealtime()
        val effectiveLive = s.isLive || built.isLive
        liveActive = effectiveLive
        usingConverter = built.usedConverter
        val subs = loadSubtitles(s, host, proxy, ownClient)
        val served = built.served.copy(children = built.served.children + built.extraChildren + subs.map { it.served })
        val position = if (effectiveLive) 0L else if (startAt >= 0L) startAt else s.positionMs
        loadStartPos = position
        val duration =
            if (effectiveLive) 0L
            else if (s.url.isBlank() && built.durationMs > 0L) built.durationMs
            else s.durationMs.takeIf { it > 0L } ?: built.durationMs
        return ExternalPlan(
            served = served,
            media = RemoteMedia(
                url = served.url,
                mimeType = built.mime,
                title = s.title,
                artist = author(s),
                album = null,
                artworkUrl = s.posterUrl,
                durationMs = duration,
                contentLength = if (effectiveLive) -1L else served.contentLength,
                dlnaFeatures = "*",
                loadId = loadId,
                streamType = if (effectiveLive) "LIVE" else "BUFFERED",
                playbackRate = 1.0,
                customData = customData(s),
                subtitles = subs.map { it.track },
                hlsSegmentFormat = built.hlsSegmentFormat,
                hlsVideoSegmentFormat = built.hlsSegmentFormat,
                extendedLoadTimeout = s.isTorrent || built.usedConverter,
            ),
            startMs = position,
            now = CastNow(title = s.title, subtitle = author(s), artworkUrl = s.posterUrl, live = effectiveLive, canSkip = s.hasNextEpisode && !effectiveLive),
            tvMessages = listOf(
                externalTitleMessage("peli-$loadId", "peli", s.title, author(s), s.posterUrl, duration),
                "v" to "{\"v\":${TvStyle.VIDEO.wire}}",
                "sub" to "{\"sub\":false}",
            ),
        )
    }

    // a channel that neither plays nor fails would leave the tv loading for ever, so there is a limit to how long it may try
    private fun watchChannel() {
        if (watching) return
        watching = true
        scope.launch(Dispatchers.Main) {
            var aliveAt = SystemClock.elapsedRealtime()
            while (true) {
                delay(1_000L)
                val now = SystemClock.elapsedRealtime()
                val stuck = !channelSeen || reloading || handler.castIsBuffering.value
                if (!stuck || handler.isReconnecting.value) {
                    aliveAt = now
                    continue
                }
                if (now - aliveAt < ChannelGiveUpMs) continue
                castLog("channel given up: the tv kept loading for ${(now - aliveAt) / 1000}s, seen=$channelSeen")
                finish(0L, play = true, notice = R.string.livetv_tv_timeout)
                handler.abandonExternalReload(this@FilmForCast)
                return@launch
            }
        }
    }

    // a channel's address often only points to another one, and the pieces of its list are named from where the list really is
    private suspend fun finalUrl(s: FilmSnapshot): String = withContext(Dispatchers.IO) {
        try {
            val client = AppProxy.sharedClient.newBuilder().followSslRedirects(true).build()
            val request = okhttp3.Request.Builder().url(s.url)
            s.headers.forEach { (name, value) -> request.header(name, value) }
            client.newCall(request.build()).execute().use { it.request.url.toString() }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            s.url
        }
    }

    private suspend fun build(s: FilmSnapshot, tv: RemoteRenderer, host: String, proxy: CastMediaProxy, ownClient: okhttp3.OkHttpClient?): Built {
        if (s.isDrm) return Built.No(Reason.DRM)
        if (s.isTorrent) return buildTorrent(s, tv, host, proxy)
        val profile = tv.deviceFormatProfile()
        val local = s.localUri
        if (s.url.isBlank()) {
            if (local == null) return Built.No(Reason.NO_LINK)
            return when (val result = localVideo.build(local, tv, host, proxy, startAt.takeIf { it >= 0 } ?: s.positionMs, s.selectedLocalAudioOrdinal)) {
                is LocalVideoForCast.Result.Ready -> Built.Ok(result.served, result.mime, result.hlsSegmentFormat, result.durationMs, usedConverter = true)
                is LocalVideoForCast.Result.Failed -> Built.No(result.reason)
            }
        }
        val http = SourceHttp(s.headers, FilmCastRules.hostOf(s.url), ownClient, AppProxy.sharedClient)
        val path = s.url.substringBefore('?').substringBefore('#').lowercase(Locale.ROOT)
        return when {
            s.type == FilmLinkType.M3U8 || path.endsWith(".m3u8") -> buildHls(s, profile, host, proxy, http)
            s.type == FilmLinkType.DASH || path.endsWith(".mpd") -> buildDash(s, profile, host, proxy, http)
            else -> buildDirect(s, profile, host, proxy, http)
        }
    }

    private suspend fun buildTorrent(s: FilmSnapshot, tv: RemoteRenderer, host: String, proxy: CastMediaProxy): Built {
        val perm = MoviesPlayback.ensureTorrentAllowedForCast(context, isSourceFallback = false)
        if (!perm.allowed) {
            torrentDeniedMessage = perm.denialMessage
            return Built.No(Reason.TORRENT)
        }
        val profile = tv.deviceFormatProfile()
        val startedNs = SystemClock.elapsedRealtime()
        val cancelLabel = context.getString(R.string.fcast_cancel)
        MoviesPlayback.setCastStatus(context.getString(R.string.fcast_torrent_preparing), cancelLabel) {
            handler.disconnect(keepPlaying = true)
        }
        val stream = try {
            MoviesPlayback.openTorrentForCast(s)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            castLog("torrent open failed: " + e.javaClass.simpleName)
            return Built.No(Reason.BROKEN)
        }
        activeTorrentHash = stream.hash
        val torrentHttp = SourceHttp(emptyMap(), null, null, torrentHttpClient)
        val waitState = waitForTorrentReady(stream.hash, stream.streamUrl, torrentHttp, cancelLabel)
        if (waitState == TorrentWaitState.NO_SEEDS) {
            torrentNoSeeds = true
            releaseActiveTorrent(keepForPhone = false)
            return Built.No(Reason.BROKEN)
        }
        if (waitState != TorrentWaitState.READY) {
            releaseActiveTorrent(keepForPhone = false)
            return Built.No(Reason.BROKEN)
        }
        val probed = CastProbe.remote(torrentHttp, stream.streamUrl)
        val probe = probed?.first
        val totalBytes = probed?.second?.takeIf { it > 0L } ?: stream.fileLength
        val latest = MoviesPlayback.pollTorrentProgress(stream.hash)
        val prepMs = SystemClock.elapsedRealtime() - startedNs
        val codecDesc = listOfNotNull(probe?.videoMime, probe?.audioMime).joinToString("+").ifBlank { "unknown" }
        castLog(
            "torrent ready: $codecDesc ${probe?.width ?: 0}x${probe?.height ?: 0}, " +
                "size=$totalBytes, speed=${latest?.downloadSpeedBytesPerSec ?: stream.downloadSpeedBytesPerSec}, " +
                "peers=${latest?.peers ?: stream.peers}, prep=${prepMs}ms"
        )
        val verdict = probe?.let {
            FilmCastRules.verdict(
                it,
                maxLongSide = profile.maxWidth,
                maxShortSide = profile.maxHeight,
                maxFps = profile.maxFps,
                allowAc3 = profile.allowAc3,
                allowEac3 = profile.allowEac3,
            )
        }
        val mime = mimeForUrl(stream.streamUrl)
        val ext = stream.streamUrl.substringBefore('?').substringBefore('#').substringAfterLast('.', "").lowercase(Locale.ROOT)
        val containerBlocked = (ext == "mkv" && !profile.allowMkvDirect) || ext in setOf("avi", "wmv", "flv", "ts", "m2ts")
        if (verdict == null && !containerBlocked) {
            val served = proxy.prepare(
                receiverHost = host,
                upstreamUrl = stream.streamUrl,
                mimeType = mime,
                headers = emptyMap(),
                contentLength = totalBytes,
                dlnaFeatures = "*",
                remuxMp4 = false,
                readAhead = totalBytes > 0L,
                allowLoopback = true,
                diagnosticCodec = codecDesc,
            ) ?: run {
                releaseActiveTorrent(keepForPhone = false)
                return Built.No(Reason.NOT_SERVABLE)
            }
            return Built.Ok(served, mime, null, probe?.durationMs ?: 0L)
        }
        castNotice(context, R.string.fcast_video_preparing)
        val loopback = proxy.prepare(
            receiverHost = "127.0.0.1",
            upstreamUrl = stream.streamUrl,
            mimeType = mime,
            headers = emptyMap(),
            contentLength = totalBytes,
            dlnaFeatures = "*",
            remuxMp4 = false,
            readAhead = totalBytes > 0L,
            allowLoopback = true,
            loopbackOnly = true,
            diagnosticCodec = codecDesc,
        ) ?: return Built.No(verdict ?: Reason.NOT_SERVABLE)
        val result = localVideo.build(
            loopback.url, tv, host, proxy, startAt.takeIf { it >= 0 } ?: s.positionMs, null,
        )
        return when (result) {
            is LocalVideoForCast.Result.Ready -> Built.Ok(
                served = result.served,
                mime = result.mime,
                hlsSegmentFormat = result.hlsSegmentFormat,
                durationMs = result.durationMs,
                usedConverter = true,
                extraChildren = listOf(loopback),
            )
            is LocalVideoForCast.Result.Failed -> {
                proxy.discardLoopback(loopback)
                Built.No(result.reason)
            }
        }
    }

    private suspend fun waitForTorrentReady(
        hash: String,
        streamUrl: String,
        torrentHttp: SourceHttp,
        cancelLabel: String,
    ): TorrentWaitState {
        val started = SystemClock.elapsedRealtime()
        var zeroPeersSince: Long? = null
        while (true) {
            currentCoroutineContext().ensureActive()
            val progress = MoviesPlayback.pollTorrentProgress(hash)
            val now = SystemClock.elapsedRealtime()
            if (progress != null) {
                val speedText = android.text.format.Formatter.formatShortFileSize(context, progress.downloadSpeedBytesPerSec) + "/s"
                MoviesPlayback.setCastStatus(
                    context.getString(R.string.fcast_torrent_status, speedText, progress.peers),
                    cancelLabel,
                ) { handler.disconnect(keepPlaying = true) }
                if (progress.seeders <= 0 && progress.peers <= 0 && progress.loadedBytes <= 0L) {
                    if (zeroPeersSince == null) zeroPeersSince = now
                    if (now - zeroPeersSince >= TorrentNoSeedsMs) return TorrentWaitState.NO_SEEDS
                } else {
                    zeroPeersSince = null
                }
            }
            val firstByteReady = runCatching {
                torrentHttp.get(streamUrl, 0L..0L, 1, truncate = true).bytes.isNotEmpty()
            }.getOrDefault(false)
            if (firstByteReady) return TorrentWaitState.READY
            if (now - started >= TorrentWaitMaxMs) return TorrentWaitState.FAILED
            delay(1_000L)
        }
    }

    private suspend fun buildInternetFallbackConversion(
        candidate: ConvertibleCandidate,
        tv: RemoteRenderer,
        host: String,
        proxy: CastMediaProxy,
    ): Built.Ok? {
        val s = candidate.snapshot
        castNotice(context, R.string.fcast_video_preparing)
        val loopback = proxy.prepare(
            receiverHost = "127.0.0.1",
            upstreamUrl = s.url,
            mimeType = mimeForUrl(s.url),
            headers = s.headers,
            contentLength = -1L,
            dlnaFeatures = "*",
            remuxMp4 = false,
            readAhead = true,
            loopbackOnly = true,
            customClient = candidate.client,
            customOwnHost = FilmCastRules.hostOf(s.url),
            diagnosticCodec = candidate.diagnosticCodec,
        ) ?: return null
        val result = localVideo.build(
            loopback.url, tv, host, proxy, startAt.takeIf { it >= 0 } ?: s.positionMs, null,
        )
        return when (result) {
            is LocalVideoForCast.Result.Ready -> {
                castLog("internet fallback conversion ready (${candidate.diagnosticCodec})")
                Built.Ok(
                    served = result.served,
                    mime = result.mime,
                    hlsSegmentFormat = result.hlsSegmentFormat,
                    durationMs = result.durationMs,
                    usedConverter = true,
                    extraChildren = listOf(loopback),
                )
            }
            is LocalVideoForCast.Result.Failed -> {
                proxy.discardLoopback(loopback)
                null
            }
        }
    }

    private suspend fun buildDirect(s: FilmSnapshot, profile: DeviceFormatProfile, host: String, proxy: CastMediaProxy, http: SourceHttp): Built {
        val probed = CastProbe.remote(http, s.url)
        val probe = probed?.first
        probe?.let { FilmCastRules.verdict(it, maxLongSide = profile.maxWidth, maxShortSide = profile.maxHeight, maxFps = profile.maxFps, allowAc3 = profile.allowAc3, allowEac3 = profile.allowEac3) }?.let { return Built.No(it) }
        // a picture with its sound in a separate file would be silent
        if (s.audioTracks.isNotEmpty() && probe?.audioMime == null) return Built.No(Reason.SPLIT_AUDIO)
        val mime = mimeForUrl(s.url)
        val codecDesc = listOfNotNull(probe?.videoMime, probe?.audioMime).joinToString("+").ifBlank { "unknown" }
        val served = proxy.prepare(
            receiverHost = host, upstreamUrl = s.url, mimeType = mime, headers = s.headers,
            contentLength = probed?.second ?: -1L, dlnaFeatures = "*", remuxMp4 = false,
            // without it every 1 MB piece waited for its own request and the film stopped now and then
            readAhead = (probed?.second ?: -1L) > 0L,
            diagnosticCodec = codecDesc,
        ) ?: return Built.No(Reason.NOT_SERVABLE)
        return Built.Ok(served, mime, null, probe?.durationMs ?: 0L)
    }

    private suspend fun buildHls(s: FilmSnapshot, profile: DeviceFormatProfile, host: String, proxy: CastMediaProxy, http: SourceHttp): Built {
        if (profile.useRokuHls) return buildHlsPassthroughForRoku(s, profile, host, proxy, http)
        val convScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val conv = HlsToFmp4(
            sourceUrl = s.url,
            fetch = { url, range -> http.get(url, range, SegmentBytes).bytes },
            scope = convScope,
            options = HlsOptions(maxWidth = profile.maxWidth, maxHeight = profile.maxHeight, maxFps = profile.maxFps, preferredLanguage = Locale.getDefault().language),
            transcoderFactory = { MediaCodecAacTranscoder() },
        )
        var handedOver = false
        try {
            return when (val opened = conv.open()) {
                is HlsOpenResult.Ready -> {
                    val info = opened.info
                    castLog("M3U8 repack: ${info.videoCodec} ${info.width}x${info.height}, " +
                        "${info.outputAudio} ${info.audioChannels}ch/${info.audioSampleRate}Hz, " +
                        "${info.durationSec.toLong()}s, init ${conv.initSegment?.size ?: 0} bytes")
                    val route = Fmp4HlsRoute(conv, convScope)
                    handedOver = true
                    val served = proxy.serveRoute(host, route, "index.m3u8", Fmp4HlsRoute.PlaylistMime)
                        ?: return Built.No(Reason.NOT_SERVABLE)
                    return Built.Ok(served, Fmp4HlsRoute.PlaylistMime, "fmp4", if (opened.info.live) 0L else (opened.info.durationSec * 1000.0).toLong(), opened.info.live)
                }
                is HlsOpenResult.Passthrough -> {
                    // the converter isn't used on this path, so the finally below lets it go
                    val route = PassthroughRoute(http, opened.mediaPlaylistUrl)
                    val list = try {
                        route.playlist()
                    } catch (e: CancellationException) {
                        route.close()
                        throw e
                    } catch (e: Exception) {
                        null
                    }
                    if (list == null) {
                        route.close()
                        return Built.No(Reason.BROKEN)
                    }
                    val served = proxy.serveRoute(host, route, "index.m3u8", Fmp4HlsRoute.PlaylistMime)
                        ?: return Built.No(Reason.NOT_SERVABLE)
                    val text = String(list, Charsets.UTF_8)
                    val live = CastDeviceFormat.isHlsLivePlaylist(text)
                    val duration = if (live) 0L else FilmCastRules.playlistDurationMs(text)
                    castLog("M3U8 passthrough: live=$live, ${duration / 1000}s, playlist ${list.size} bytes")
                    return Built.Ok(served, Fmp4HlsRoute.PlaylistMime, "fmp4", duration, live)
                }
                is HlsOpenResult.Unsupported -> Built.No(reasonOf(opened.reason))
            }
        } finally {
            // a cancelled or failed open leaves the converter and its codecs behind unless they are let go here
            if (!handedOver) {
                try { conv.close() } catch (_: Exception) { }
                convScope.cancel()
            }
        }
    }

    /**
     * Roku plays HLS natively in `.ts` chunks or fMP4 with separate `#EXT-X-MEDIA` audio,
     * rejecting muxed `.m4s` from [HlsToFmp4]. Live playlists are trimmed to 8 segments.
     */
    private suspend fun buildHlsPassthroughForRoku(
        s: FilmSnapshot,
        profile: DeviceFormatProfile,
        host: String,
        proxy: CastMediaProxy,
        http: SourceHttp,
    ): Built {
        val rawText = http.getText(s.url).removePrefix("\uFEFF")
        if (!rawText.trimStart().startsWith("#EXTM3U")) return Built.No(Reason.BROKEN)

        var chosenVariant: HlsVariant? = null
        var chosenAudio: HlsRendition? = null
        var mediaUrl = s.url
        var mediaText = rawText
        var media = HlsParser.parseMedia(mediaText, mediaUrl)

        if (HlsParser.isMaster(rawText)) {
            val master = HlsParser.parseMaster(rawText, s.url)
            val opts = HlsOptions(maxWidth = profile.maxWidth, maxHeight = profile.maxHeight, maxFps = profile.maxFps, preferredLanguage = Locale.getDefault().language)
            val (candidates, why) = HlsVariantPicker.pick(master, opts, canTranscode = false)
            if (candidates.isEmpty()) return Built.No(reasonOf(why ?: HlsUnsupported.BROKEN))

            var picked: Triple<HlsVariant, HlsRendition?, HlsMedia>? = null
            var pickedText = ""
            var firstFailReason = Reason.BROKEN
            for (v in candidates.take(opts.maxProbeTries)) {
                if (CastDeviceFormat.hasDisallowedAudioForDirectManifest(v.codecs, profile)) {
                    firstFailReason = Reason.UNSAFE_AUDIO
                    continue
                }
                val txt = runCatching { http.getText(v.uri).removePrefix("\uFEFF") }.getOrNull() ?: continue
                val m = HlsParser.parseMedia(txt, v.uri)
                if (m.segments.isEmpty()) continue
                val badKey = m.segments.firstOrNull { seg ->
                    val k = seg.key ?: return@firstOrNull false
                    k.method != "AES-128" || (k.keyFormat != null && !k.keyFormat.equals("identity", true)) || k.uri == null
                }
                if (badKey != null) {
                    firstFailReason = Reason.DRM
                    continue
                }
                val auds = HlsVariantPicker.audioRenditions(master, v, opts.preferredLanguage)
                val firstSeg = m.segments.first()
                if (firstSeg.map != null && auds.isEmpty() && !profile.allowMuxedFmp4) {
                    firstFailReason = Reason.NOT_SIMPLE
                    continue
                }
                if (firstSeg.map == null) {
                    val segBytes = runCatching {
                        CastDeviceFormat.stripTsLeadingBytes(http.get(firstSeg.uri, null, 2 * 1024 * 1024).bytes)
                    }.getOrNull()
                    val parsed = segBytes?.let { runCatching { TsDemuxer.parse(it, opts.preferredLanguage, firstAligned = true) }.getOrNull() }
                    val vStream = parsed?.video
                    if (vStream != null) {
                        when (vStream.codec) {
                            TsCodec.H264 -> Unit
                            TsCodec.HEVC -> { firstFailReason = Reason.HEVC; continue }
                            TsCodec.OTHER_VIDEO -> { firstFailReason = Reason.VP9_AV1; continue }
                            else -> { firstFailReason = Reason.OTHER_VIDEO; continue }
                        }
                        val info = parsed.spsInfo
                        if (info != null && (info.bitDepth > 8 || info.width > profile.maxWidth || info.height > profile.maxHeight)) {
                            firstFailReason = if (info.bitDepth > 8) Reason.TEN_BIT else Reason.TOO_BIG
                            continue
                        }
                    }
                    val aStream = parsed?.audio
                    if (auds.isEmpty() && aStream != null && !CastDeviceFormat.hlsAudioAllowed(aStream.codec, profile)) {
                        firstFailReason = Reason.UNSAFE_AUDIO
                        continue
                    }
                }
                picked = Triple(v, auds.firstOrNull { it.uri != null }, m)
                pickedText = txt
                break
            }
            if (picked == null) return Built.No(firstFailReason)
            chosenVariant = picked.first
            chosenAudio = picked.second
            mediaUrl = picked.first.uri
            mediaText = pickedText
            media = picked.third
        } else {
            if (media.segments.isEmpty()) return Built.No(Reason.BROKEN)
            val badKey = media.segments.firstOrNull { seg ->
                val k = seg.key ?: return@firstOrNull false
                k.method != "AES-128" || (k.keyFormat != null && !k.keyFormat.equals("identity", true)) || k.uri == null
            }
            if (badKey != null) return Built.No(Reason.DRM)
            val firstSeg = media.segments.first()
            if (firstSeg.map != null && !profile.allowMuxedFmp4) return Built.No(Reason.NOT_SIMPLE)
            if (firstSeg.map == null) {
                val segBytes = runCatching {
                    CastDeviceFormat.stripTsLeadingBytes(http.get(firstSeg.uri, null, 2 * 1024 * 1024).bytes)
                }.getOrNull()
                val parsed = segBytes?.let { runCatching { TsDemuxer.parse(it, Locale.getDefault().language, firstAligned = true) }.getOrNull() }
                val vStream = parsed?.video
                if (vStream != null) {
                    when (vStream.codec) {
                        TsCodec.H264 -> Unit
                        TsCodec.HEVC -> return Built.No(Reason.HEVC)
                        TsCodec.OTHER_VIDEO -> return Built.No(Reason.VP9_AV1)
                        else -> return Built.No(Reason.OTHER_VIDEO)
                    }
                    val info = parsed.spsInfo
                    if (info != null) {
                        if (info.bitDepth > 8) return Built.No(Reason.TEN_BIT)
                        if (info.width > profile.maxWidth || info.height > profile.maxHeight) return Built.No(Reason.TOO_BIG)
                    }
                }
                val aStream = parsed?.audio
                if (aStream != null && !CastDeviceFormat.hlsAudioAllowed(aStream.codec, profile)) {
                    return Built.No(Reason.UNSAFE_AUDIO)
                }
            }
        }

        val live = s.isLive || CastDeviceFormat.isHlsLivePlaylist(mediaText)
        val segFormat = CastDeviceFormat.hlsPassthroughSegmentFormat(mediaText)
        val duration = if (live) 0L else FilmCastRules.playlistDurationMs(mediaText)
        val audioUri = chosenAudio?.uri
        val route: CastRoute =
            if (chosenVariant != null && audioUri != null) {
                RokuSplitHlsRoute(
                    http = http,
                    videoPlaylistUrl = mediaUrl,
                    audioPlaylistUrl = audioUri,
                    videoCodecs = chosenVariant.codecs,
                    videoBandwidth = chosenVariant.bandwidth,
                    videoWidth = chosenVariant.width,
                    videoHeight = chosenVariant.height,
                    audioLanguage = chosenAudio.language,
                    audioName = chosenAudio.name,
                    liveWindow = profile.trimLiveHlsWindow,
                )
            } else {
                PassthroughRoute(
                    http = http,
                    playlistUrl = mediaUrl,
                    liveWindow = profile.trimLiveHlsWindow,
                    stripTsPrefix = segFormat == "ts",
                )
            }
        val served = proxy.serveRoute(host, route, "index.m3u8", Fmp4HlsRoute.PlaylistMime)
            ?: run { route.close(); return Built.No(Reason.NOT_SERVABLE) }
        castLog("Roku HLS passthrough: seg=$segFormat splitAudio=${audioUri != null} live=$live ${duration / 1000}s")
        return Built.Ok(served, Fmp4HlsRoute.PlaylistMime, segFormat, duration, live)
    }

    private fun reasonOf(r: HlsUnsupported): Reason = when (r) {
        HlsUnsupported.HEVC -> Reason.HEVC
        HlsUnsupported.VP9_AV1 -> Reason.VP9_AV1
        HlsUnsupported.OTHER_VIDEO -> Reason.OTHER_VIDEO
        HlsUnsupported.TEN_BIT -> Reason.TEN_BIT
        HlsUnsupported.TOO_BIG -> Reason.TOO_BIG
        HlsUnsupported.TOO_FAST -> Reason.TOO_FAST
        HlsUnsupported.AUDIO_CODEC -> Reason.UNSAFE_AUDIO
        HlsUnsupported.DRM -> Reason.DRM
        HlsUnsupported.FMP4_SPLIT_AUDIO -> Reason.SPLIT_AUDIO
        else -> Reason.BROKEN
    }

    private suspend fun buildDash(s: FilmSnapshot, profile: DeviceFormatProfile, host: String, proxy: CastMediaProxy, http: SourceHttp): Built {
        if (!profile.supportsFilmDash || (s.isLive && !profile.allowLiveDash)) {
            return Built.No(Reason.NOT_SIMPLE)
        }
        val xml = http.getText(s.url, 512 * 1024)
        val analysis = FilmCastRules.analyzeDash(xml, s.url)
        analysis.reason?.let { return Built.No(it) }
        val children = ArrayList<CastMediaProxy.ServedTrack>()
        val served = HashMap<String, String>()
        val filmHost = FilmCastRules.hostOf(s.url)
        for (i in analysis.baseUrls.indices) {
            val url = analysis.baseUrls[i]
            val track = proxy.prepare(
                receiverHost = host, upstreamUrl = url, mimeType = "video/mp4",
                headers = FilmCastRules.headersForHost(s.headers, filmHost, FilmCastRules.hostOf(url)),
                contentLength = -1L, dlnaFeatures = "*", remuxMp4 = false,
            )
            if (track == null) {
                children.forEach { proxy.discard(it) }
                return Built.No(Reason.NOT_SERVABLE)
            }
            children.add(track)
            served[analysis.rawBaseUrls[i]] = track.url
        }
        val manifest = proxy.serveBytes(host, FilmCastRules.rewriteDash(xml, served).toByteArray(Charsets.UTF_8), "application/dash+xml", children)
        if (manifest == null) {
            children.forEach { proxy.discard(it) }
            return Built.No(Reason.NOT_SERVABLE)
        }
        return Built.Ok(manifest, "application/dash+xml", null, 0L)
    }

    // ---------------------------------------------------------------- subtitles

    /** The chosen subtitle and up to five others, each fetched with its own headers; one that fails is left out and never stops the film. */
    private suspend fun loadSubtitles(s: FilmSnapshot, host: String, proxy: CastMediaProxy, ownClient: okhttp3.OkHttpClient?): List<SubServed> {
        // the first one in the list is the one the tv shows; with none chosen the film plays without subtitles
        val chosen = s.selectedSubtitle ?: return emptyList()
        val filmHost = FilmCastRules.hostOf(s.url)
        val out = ArrayList<SubServed>()
        for (sub in FilmCastRules.subtitleOrder(s.subtitles, chosen, MaxSubtitles)) {
            try {
                val subHost = FilmCastRules.hostOf(sub.url)
                val sameHost = subHost != null && subHost.equals(filmHost, ignoreCase = true)
                val http = SourceHttp(
                    FilmCastRules.headersForHost(s.headers, filmHost, subHost) + sub.headers,
                    subHost, if (sameHost) ownClient else null, AppProxy.sharedClient,
                )
                val bytes = http.get(sub.url, null, SubtitleBytes).bytes
                val vtt = SubtitlesToVtt.convert(bytes, s.subtitleDelayMs)
                val served = proxy.serveBytes(host, vtt.toByteArray(Charsets.UTF_8), "text/vtt") ?: continue
                out.add(SubServed(served, RemoteSubtitle(served.url, sub.language?.takeIf { it.isNotBlank() } ?: "und", sub.name.take(60))))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                castLog("subtitle skipped: " + e.javaClass.simpleName)
            }
        }
        return out
    }

    // ---------------------------------------------------------------- the tv's reports

    override fun onPosition(positionMs: Long, durationMs: Long, playing: Boolean) {
        // between two episodes the progress would be written on the wrong one
        if (ended || advancing || reloading) return
        if (usingConverter && localVideo.position(positionMs, playing, handler.castIsBuffering.value)) {
            reloadLocal(positionMs)
            return
        }
        lastPos = positionMs
        if (durationMs > 0L) lastDur = durationMs
        val now = SystemClock.elapsedRealtime()
        val paused = lastPlaying && !playing
        lastPlaying = playing
        // a source that played 3 seconds is a good one, so the other-source tries start again
        // (a channel's position isn't counted from the load, so there it is time that tells)
        val good = if (channel) now - loadedAt >= ChannelGoodMs else positionMs - loadStartPos >= 3_000L
        if (playing && good) retries.reset()
        if (channel && playing) {
            channelSeen = true
            LiveOnTv.nowPlaying(snap.url)
        }
        if (paused || (playing && now - lastSaveAt >= SaveEveryMs)) {
            lastSaveAt = now
            save(positionMs, durationMs)
        }
    }

    override fun onFinished() {
        if (ended || reloading) return
        if (channel) {
            // a channel has no end: its list stopped growing, so it is asked for again
            if (retries.tryNext()) reload(0L, notice = R.string.livetv_channel_failed)
            else finish(0L, play = true, notice = R.string.livetv_channel_failed)
            return
        }
        val dur = lastDur
        if (snap.hasNextEpisode && autoplayNext()) {
            save(dur, dur)
            advance(userAsked = false)
        } else {
            save(dur, dur)
            finish(dur, play = false)
            // seen to its end: opening it again sends it to the tv again
            CastHub.filmClosed()
        }
    }

    private fun reloadLocal(positionMs: Long) {
        startAt = positionMs.coerceAtLeast(0L)
        reload(positionMs, keepPlayState = true, notice = R.string.fcast_video_prepare_failed)
    }

    override fun onFailed(positionMs: Long): Boolean {
        if (ended) return false
        if (reloading) return true
        if (channel) {
            if (!retries.tryNext()) {
                finish(0L, play = true, notice = R.string.livetv_channel_failed)
                return false
            }
            reload(0L, notice = R.string.livetv_channel_failed)
            return true
        }
        if (usingConverter) {
            if (localVideo.retry()) {
                reloadLocal(positionMs)
                return true
            }
            if (snap.localUri != null && snap.url.isBlank()) {
                finish(positionMs, play = true, notice = R.string.fcast_video_prepare_failed)
                return false
            }
        }
        if (positionMs > 0L) startAt = positionMs
        if (!retries.tryNext()) {
            finish(startAt.coerceAtLeast(0L), play = true, notice = R.string.fcast_fail_source)
            return false
        }
        needNextSource = true
        reload(startAt.coerceAtLeast(0L), notice = R.string.fcast_fail_source)
        return true
    }

    override fun onStopped(positionMs: Long, durationMs: Long, wasPlaying: Boolean, replaced: Boolean) {
        if (ended) return
        if (started) save(positionMs, durationMs)
        finish(positionMs, play = wasPlaying && !replaced)
    }

    override fun onNext() {
        advance(userAsked = true)
    }

    override fun onPrevious() {
        if (!ended && !channel) handler.seekTo(0L)
    }

    // ---------------------------------------------------------------- helpers

    private fun advance(userAsked: Boolean) {
        if (ended || advancing) return
        if (!snap.hasNextEpisode) {
            // nothing after this one: the button does nothing, and the end of the film ends it
            if (!userAsked) finish(lastDur, play = false)
            return
        }
        advancing = true
        main.post {
            try {
                MoviesPlayback.nextEpisode { next ->
                    advancing = false
                    if (ended) return@nextEpisode
                    if (next == null) {
                        finish(lastDur, play = false)
                    } else {
                        snap = next
                        startAt = 0L
                        lastPos = 0L
                        lastDur = 0L
                        retries.reset()
                        reload(0L, notice = R.string.fcast_fail_source)
                    }
                }
            } catch (e: Exception) {
                advancing = false
                castLog("next episode failed: " + e.javaClass.simpleName)
            }
        }
    }

    private fun reload(positionMs: Long, keepPlayState: Boolean = false, @StringRes notice: Int) {
        reloading = true
        scope.launch {
            reloadFilmOn(
                Dispatchers.Main.immediate,
                start = { ended || handler.reloadExternal(this@FilmForCast, keepPlayState) },
                onFailure = { error ->
                    reloading = false
                    error?.let { castLog("film reload failed: " + it.javaClass.simpleName) }
                    finish(positionMs, play = true, notice = notice)
                    handler.abandonExternalReload(this@FilmForCast)
                },
            )
        }
    }

    // gives the film back to the phone at [positionMs]; once only
    private fun finish(positionMs: Long, play: Boolean, @StringRes notice: Int? = null, textNotice: String? = null) {
        if (ended) return
        ended = true
        MoviesPlayback.setCastStatus(null)
        localVideo.close()
        val keepTorrentForPhone = play && MoviesPlayback.hasAttachedPlayer()
        releaseActiveTorrent(keepForPhone = keepTorrentForPhone)
        detach()
        if (notice != null) {
            if (!channel || !LiveOnTv.fail(snap.url, notice)) castNotice(context, notice)
        } else if (!textNotice.isNullOrBlank()) castNoticeText(context, textNotice)
        if (channel) LiveOnTv.clear(snap.url)
        else main.post {
            try { MoviesPlayback.returnToPhone(positionMs.coerceAtLeast(0L), play) } catch (e: Exception) { castLog("return failed: " + e.javaClass.simpleName) }
        }
        scope.cancel()
    }

    // a load that can't go on: the notice, the film back on the phone, and null for the handler
    private fun stop(@StringRes notice: Int): ExternalPlan? {
        finish(if (startAt >= 0L) startAt else snap.positionMs, play = true, notice = notice)
        return null
    }

    private fun stopWithMessage(text: String): ExternalPlan? {
        finish(if (startAt >= 0L) startAt else snap.positionMs, play = true, textNotice = text)
        return null
    }

    private fun releaseActiveTorrent(keepForPhone: Boolean) {
        val hash = activeTorrentHash
        activeTorrentHash = null
        if (hash != null) {
            cleanupScope.launch {
                MoviesPlayback.releaseCastTorrent(hash, keepForPhone = keepForPhone)
            }
        }
    }

    private fun attach() {
        MoviesPlayback.remote = remote
        MoviesPlayback.onNextEpisodeRequested = { advance(userAsked = true) }
        MoviesPlayback.onCastReplaced = {
            // the phone has another film now, so nothing of this one may be saved or given back from here on
            ended = true
            MoviesPlayback.setCastStatus(null)
            localVideo.close()
            releaseActiveTorrent(keepForPhone = false)
            detach()
            scope.cancel()
            // the tv stays connected: the new film goes there when it begins (CastHub.filmStarted)
            handler.pause()
        }
    }

    private fun detach() {
        main.post {
            if (MoviesPlayback.remote === remote) {
                MoviesPlayback.remote = null
                MoviesPlayback.onNextEpisodeRequested = null
                MoviesPlayback.onCastReplaced = null
            }
        }
    }

    private fun save(positionMs: Long, durationMs: Long) {
        if (liveActive || positionMs <= 0L || durationMs <= 0L) return
        main.post {
            try { MoviesPlayback.saveProgress(positionMs, durationMs) } catch (e: Exception) { castLog("save failed: " + e.javaClass.simpleName) }
        }
    }

    // the player's own "autoplay next episode" setting (its settings file, default on)
    private fun autoplayNext(): Boolean = try {
        context.getSharedPreferences(context.packageName + "_preferences", Context.MODE_PRIVATE).getBoolean("autoplay_next_key", true)
    } catch (e: Exception) {
        true
    }

    private suspend fun <T> onMain(block: () -> T): T = withContext(Dispatchers.Main) { block() }

    private fun channelNotice(reason: Reason): Int = when (reason) {
        Reason.HEVC, Reason.VP9_AV1, Reason.OTHER_VIDEO, Reason.TEN_BIT, Reason.TOO_BIG, Reason.TOO_FAST -> R.string.fcast_video_picture_failed
        Reason.UNSAFE_AUDIO -> R.string.fcast_video_sound_failed
        else -> R.string.livetv_channel_tv_failed
    }

    private fun author(s: FilmSnapshot): String = s.episodeSubtitle ?: s.sourceName.orEmpty()

    private fun customData(s: FilmSnapshot): String =
        JSONObject().put(
            "dezzy",
            JSONObject().put("tipo", "peli").put("sub", false).put("titulo", s.title.take(200)).put("autor", author(s).take(200)),
        ).toString()

    private fun mimeForUrl(url: String): String =
        when (url.substringBefore('?').substringBefore('#').substringAfterLast('.', "").lowercase(Locale.ROOT)) {
            "mkv" -> "video/x-matroska"
            "webm" -> "video/webm"
            else -> "video/mp4"
        }

    private companion object {
        const val MaxSwitches = 3
        const val MaxSubtitles = 6
        const val ChannelRetryMs = 1_500L
        const val ChannelGoodMs = 30_000L
        const val ChannelGiveUpMs = 45_000L
        const val SaveEveryMs = 10_000L
        const val SegmentBytes = 48 * 1024 * 1024
        const val SubtitleBytes = 4 * 1024 * 1024
        const val TorrentNoSeedsMs = 25_000L
        const val TorrentWaitMaxMs = 90_000L
    }
}
