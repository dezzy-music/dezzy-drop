package com.mochyy.mochymusic.cast

import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.cast.FilmCastRules.Reason
import com.mochyy.mochymusic.cast.LocalVideoRules.Plan
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.job
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.util.Locale

/** The same local-file pipeline for the Videos and Films screens. */
internal class LocalVideoForCast(private val context: Context) {
    sealed interface Result {
        data class Ready(
            val served: CastMediaProxy.ServedTrack,
            val mime: String,
            val durationMs: Long,
            val hlsSegmentFormat: String? = null,
        ) : Result
        data class Failed(val reason: Reason) : Result
    }

    private val preferences = context.getSharedPreferences("local_video_cast", Context.MODE_PRIVATE)
    private var source: String? = null
    private var route: LocalVideoRoute? = null
    private var disposeRoute: (() -> Unit)? = null
    private var trialKey: String? = null
    private var trialStart = 0L
    private var began = 0L
    private var loggedStart = false
    private var qualityNotice = false
    private var slowNotice = false
    private var minimumBackend: VideoBackend? = null
    private var maximumLevel: LocalVideoRules.Level? = null
    private var forceVideo = false
    private var directFailed = false
    private var tsDirect = false
    private var conversionKey: String? = null
    @Volatile private var requestGeneration = 0L

    suspend fun build(
        uri: String, tv: RemoteRenderer, host: String, proxy: CastMediaProxy, positionMs: Long,
        selectedAudio: Int? = null,
    ): Result {
        val generation = ++requestGeneration
        releaseRoute()
        if (source != uri) {
            source = uri
            minimumBackend = null
            maximumLevel = null
            forceVideo = false
            directFailed = false
            qualityNotice = false
            slowNotice = false
        }
        trialKey = null
        tsDirect = false
        began = SystemClock.elapsedRealtime()
        loggedStart = false
        return withContext(Dispatchers.IO) {
            val profile = tv.deviceFormatProfile()
            if (!profile.supportsTvScreens) return@withContext directDlna(uri, host, proxy)
            val isHttpInput = uri.startsWith("http://", true) || uri.startsWith("https://", true)
            val knownTs = if (isHttpInput) false else looksLikeTs(uri)
            // The TS index also handles legacy downloads with image prefixes between packets.
            if (knownTs && !forceVideo && selectedAudio == null) {
                val remux = try {
                    if (profile.localConvertedSegmentFormat == LocalSegmentFormat.TS) {
                        serveLocalTsForRoku(context, uri, host, proxy, profile)
                    } else {
                        serveLocalTsForCast(context, uri, host, proxy)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    localVideoLog("local TS repack failed: ${e.javaClass.simpleName}")
                    null
                }
                when (remux) {
                    is LocalTsCast.Ok -> {
                        tsDirect = true
                        return@withContext Result.Ready(remux.served, Fmp4HlsRoute.PlaylistMime, remux.durationMs, profile.convertedHlsSegmentFormatTag)
                    }
                    is LocalTsCast.No -> if (remux.reason == HlsUnsupported.DRM) return@withContext Result.Failed(Reason.DRM)
                    null -> Unit
                }
                localVideoLog("convert fallback: local TS -> ffmpeg")
            }
            val probeDir = localVideoDirectory(context)
            val ffmpeg = LocalVideoFfmpeg(context, probeDir)
            var bridge: CastMediaProxy.ServedTrack? = null
            var candidate: LocalVideoRoute? = null
            var registered: CastMediaProxy.ServedTrack? = null
            var handedOver = false
            try {
                if (uri.startsWith("content://", true)) {
                    bridge = proxy.serveOpener(
                        "127.0.0.1", "application/octet-stream", CastLocalFiles.lengthOf(context, uri),
                        { offset -> CastLocalFiles.openAt(context, uri, offset) }, loopbackOnly = true,
                    ) ?: return@withContext Result.Failed(Reason.NOT_SERVABLE)
                }
                val input = bridge?.url
                    ?: if (isHttpInput) uri else Uri.parse(uri).path
                    ?: return@withContext Result.Failed(Reason.NOT_SERVABLE)
                val native = if (isHttpInput) null else CastProbe.local(context, uri)
                val info = try {
                    ffmpeg.inspect(input, knownTs)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    if (!isHttpInput && unreadableLocalVideo(context, uri) == Reason.MISSING_INIT) return@withContext Result.Failed(Reason.MISSING_INIT)
                    throw e
                }
                if (info.encrypted) return@withContext Result.Failed(Reason.DRM)
                val audio = LocalVideoRules.audio(info.audio, selectedAudio, Locale.getDefault())
                val video = info.video
                val format = "${video.codec}:${video.width}x${video.height}:${video.pixelFormat}:${video.hdr}:${video.fps}:${info.container}"
                val deviceId = (tv as? ChromecastRenderer)?.localVideoDeviceId ?: profile.kind.name.lowercase(Locale.ROOT)
                val failureKey = "failed:$deviceId:$format"
                val performanceKey = "level:$format"
                conversionKey = performanceKey
                // Downloaded fragmented MP4s may reset timestamps or repeat their init segment.
                val fragmented = info.container == "mp4" && !isHttpInput && firstAtoms(uri).any { it in setOf("moof", "styp", "sidx") }
                val container = if (fragmented) "fmp4" else info.container
                var plan = if (forceVideo) Plan.VIDEO else LocalVideoRules.choose(
                    video, audio, container, info.audio.size > 1,
                    (tv as? ChromecastRenderer)?.isMeasuredChromecast == true,
                    directFailed || preferences.getBoolean(failureKey, false),
                    maxLongSide = profile.maxWidth,
                    maxShortSide = profile.maxHeight,
                    allowMkv = profile.allowMkvDirect,
                )
                if (directFailed && plan == Plan.DIRECT) plan = Plan.VIDEO
                val bitDepth = Regex("(?:p|gray)(10|12|14|16)").find(video.pixelFormat)?.groupValues?.get(1) ?: "8"
                localVideoLog("local video: ${video.codec} ${video.width}x${video.height} ${metric(video.fps)}fps ${bitDepth}bit hdr=${video.hdr}, " +
                    "${audio?.codec?.filter { it.isLetterOrDigit() } ?: "silent"} ${audio?.channels ?: 0}ch, $container, ${info.durationMs / 1000} s -> ${plan.name.lowercase(Locale.ROOT)}")
                if (!isHttpInput && (plan == Plan.DIRECT || plan == Plan.TRY_DIRECT)) {
                    val mime = if (info.container == "mkv") "video/x-matroska" else "video/mp4"
                    val served = serveLocalForCast(context, uri, mime, host, proxy) ?: return@withContext Result.Failed(Reason.NOT_SERVABLE)
                    registered = served
                    trialStart = positionMs
                    if (plan == Plan.TRY_DIRECT) trialKey = failureKey
                    handedOver = true
                    return@withContext Result.Ready(served, mime, info.durationMs)
                }

                if (!isHttpInput) castNotice(context, R.string.fcast_video_preparing)
                val levels = LocalVideoRules.levels(video, maxShortSide = profile.maxHeight, maxLongSide = profile.maxWidth)
                val remembered = preferences.getString(performanceKey, null)?.let { value -> levels.firstOrNull { it.name == value } }
                val initialLevel = maximumLevel ?: remembered ?: levels.first()
                val candidateLevels = levels.dropWhile { it != initialLevel }.ifEmpty { listOf(levels.last()) }
                val backends = buildList {
                    if (plan != Plan.VIDEO && !isHttpInput) add(VideoBackend.COPY)
                    if (!info.hasCover && native?.videoMime?.let { runCatching { hasHardwareVideoDecoder(it) }.getOrDefault(false) } == true) {
                        add(VideoBackend.CHIP)
                    }
                    add(VideoBackend.FFMPEG_CHIP)
                    add(VideoBackend.SOFTWARE)
                }
                for (backend in backends) {
                    if (minimumBackend?.let { backend.ordinal < it.ordinal } == true) continue
                    if (backend != VideoBackend.COPY) plan = Plan.VIDEO
                    val timeline = if (backend == VideoBackend.COPY) {
                        try {
                            val seekTable = if (native?.videoMime == "video/avc" && !info.hasCover) {
                                CastProbe.localSyncStarts(context, uri, info.durationMs, info.startMs)
                            } else null
                            LocalVideoTimeline(info.durationMs, seekTable ?: ffmpeg.keyframes(input, info))
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            localVideoLog("convert failed: ${e.javaClass.simpleName} -> chip")
                            continue
                        }
                    } else LocalVideoTimeline(info.durationMs)
                    for (level in if (backend == VideoBackend.COPY) candidateLevels.take(1) else candidateLevels) {
                        val attempt = LocalVideoRoute(context, localVideoDirectory(context), ffmpeg, uri, input, info, audio, plan, timeline, level, backend, profile.localConvertedSegmentFormat)
                        candidate = attempt
                        val speed = try {
                            withTimeoutOrNull(StartupStepMs) { attempt.prepare(positionMs) }
                                ?: throw IOException("Local video sample timed out")
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            localVideoLog("convert failed: ${e.javaClass.simpleName}, ${backend.name.lowercase(Locale.ROOT)} -> fallback")
                            attempt.close()
                            break
                        }
                        val probeLength = timeline.length(timeline.pieceAt(positionMs))
                        val lower = backend != VideoBackend.COPY &&
                            (hot() || (probeLength >= 2_000L && LocalVideoRules.needsLower(speed, false)))
                        if (lower && level != levels.last()) {
                            localVideoLog("convert level ${level.shortSide}p/${level.fps} -> lower: ${metric(speed)}x")
                            attempt.close()
                            continue
                        }
                        if (backend != VideoBackend.COPY) {
                            if (!lower) preferences.edit().putString(performanceKey, level.name).apply()
                            if (level != levels.first() && !qualityNotice) {
                                qualityNotice = true
                                castNotice(context, R.string.fcast_video_lower_quality)
                            }
                            if (lower && !slowNotice) {
                                slowNotice = true
                                castNotice(context, R.string.fcast_video_slow)
                            }
                        }
                        try {
                            if (withTimeoutOrNull(StartupStepMs) {
                                    attempt.warm(positionMs, lower)
                                    true
                                } != true
                            ) throw IOException("Local video warm-up timed out")
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            localVideoLog("convert failed: ${e.javaClass.simpleName}, ${backend.name.lowercase(Locale.ROOT)} -> fallback")
                            attempt.close()
                            break
                        }
                        val privateInput = bridge
                        val wrapper = object : CastRoute by attempt {
                            override fun close() {
                                attempt.close()
                                privateInput?.let(proxy::discardLoopback)
                            }
                        }
                        val served = proxy.serveRoute(host, wrapper, "index.m3u8", Fmp4HlsRoute.PlaylistMime, listOfNotNull(bridge))
                            ?: return@withContext Result.Failed(Reason.NOT_SERVABLE)
                        registered = served
                        if (generation != requestGeneration || !currentCoroutineContext().job.isActive) return@withContext Result.Failed(Reason.BROKEN)
                        route = attempt
                        disposeRoute = wrapper::close
                        localVideoLog("convert ready: ${level.shortSide}p/${level.fps} ${backend.name.lowercase(Locale.ROOT)} ${profile.convertedHlsSegmentFormatTag}, ${SystemClock.elapsedRealtime() - began} ms")
                        handedOver = true
                        return@withContext Result.Ready(served, Fmp4HlsRoute.PlaylistMime, info.durationMs, profile.convertedHlsSegmentFormatTag)
                    }
                }
                Result.Failed(Reason.BROKEN)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                localVideoLog("local video failed: ${e.javaClass.simpleName}")
                Result.Failed(Reason.BROKEN)
            } finally {
                probeDir.listFiles()?.forEach { it.delete() }
                probeDir.delete()
                if (!handedOver) {
                    candidate?.close()
                    registered?.let(proxy::discard)
                    bridge?.let(proxy::discardLoopback)
                } else if (route == null) {
                    bridge?.let(proxy::discardLoopback)
                }
            }
        }
    }

    private suspend fun directDlna(uri: String, host: String, proxy: CastMediaProxy): Result {
        val probe = CastProbe.local(context, uri) ?: return Result.Failed(Reason.BROKEN)
        FilmCastRules.verdict(probe)?.let { return Result.Failed(it) }
        val mime = context.contentResolver.getType(Uri.parse(uri))?.takeIf { it.startsWith("video/") } ?: "video/mp4"
        val served = serveLocalForCast(context, uri, mime, host, proxy) ?: return Result.Failed(Reason.NOT_SERVABLE)
        return Result.Ready(served, mime, probe.durationMs)
    }

    private companion object {
        const val StartupStepMs = 35_000L
    }

    /** Returns true if the same file should be loaded at its current position. */
    fun position(positionMs: Long, playing: Boolean, buffering: Boolean): Boolean {
        if (playing && !loggedStart) {
            loggedStart = true
            localVideoLog("local video playing after ${SystemClock.elapsedRealtime() - began} ms")
        }
        if (playing && positionMs - trialStart >= 3_000L) trialKey = null
        val active = route ?: return false
        if (active.failed) return retry()
        active.playback(positionMs, playing || buffering)
        if (active.backend == VideoBackend.COPY || (active.slowPieces < 3 && !hot())) return false
        val lower = when (active.level) {
            LocalVideoRules.Level.HD1080 -> LocalVideoRules.Level.HD720
            LocalVideoRules.Level.HD720_FAST -> LocalVideoRules.Level.HD720
            LocalVideoRules.Level.HD720 -> LocalVideoRules.Level.SD480
            LocalVideoRules.Level.SD480 -> null
        } ?: run {
            if (!slowNotice && active.slowPieces >= 3) {
                slowNotice = true
                active.increaseAhead()
                castNotice(context, R.string.fcast_video_slow)
            }
            return false
        }
        maximumLevel = lower
        conversionKey?.let { preferences.edit().putString(it, lower.name).apply() }
        localVideoLog("convert level ${active.level.shortSide}p/${active.level.fps} -> ${lower.shortSide}p/${lower.fps}: " + if (hot()) "thermal" else "speed")
        releaseRoute()
        return true
    }

    fun retry(): Boolean {
        trialKey?.let { key ->
            preferences.edit().putBoolean(key, true).apply()
            trialKey = null
            directFailed = true
            localVideoLog("local video direct trial failed -> convert")
            return true
        }
        if (tsDirect) {
            tsDirect = false
            forceVideo = true
            localVideoLog("local TS repack failed -> convert")
            return true
        }
        val active = route ?: return false
        minimumBackend = when (active.backend) {
            VideoBackend.COPY -> VideoBackend.CHIP
            VideoBackend.CHIP -> VideoBackend.FFMPEG_CHIP
            VideoBackend.FFMPEG_CHIP -> VideoBackend.SOFTWARE
            VideoBackend.SOFTWARE -> return false
        }
        forceVideo = true
        releaseRoute()
        localVideoLog("convert backend ${active.backend} -> $minimumBackend")
        return true
    }

    fun close() {
        requestGeneration++
        releaseRoute()
        trialKey = null
        tsDirect = false
    }

    fun seek(positionMs: Long) {
        route?.seek(positionMs)
    }

    private fun releaseRoute() {
        disposeRoute?.invoke()
        disposeRoute = null
        route = null
    }

    private fun hot(): Boolean = Build.VERSION.SDK_INT >= 29 &&
        (context.getSystemService(PowerManager::class.java)?.currentThermalStatus ?: 0) >= PowerManager.THERMAL_STATUS_SEVERE

    private fun looksLikeTs(uri: String): Boolean =
        CastLocalFiles.openAt(context, uri, 0L)?.use { input ->
            val head = ByteArray(TsPacketSync.ProbeBytes + 5 * TsPacketSync.Packet)
            var size = 0
            while (size < head.size) {
                val count = input.read(head, size, head.size - size)
                if (count <= 0) break
                size += count
            }
            TsPacketSync.find(head, 0, size) >= 0
        } == true

    private fun firstAtoms(uri: String): List<String> = runCatching {
        CastLocalFiles.openAt(context, uri, 0L)?.let { stream ->
            java.io.DataInputStream(stream.buffered()).use { data ->
                val atoms = mutableListOf<String>()
                repeat(12) {
                    val size = data.readInt()
                    val name = ByteArray(4).also(data::readFully).toString(Charsets.US_ASCII)
                    if (size !in 8..4_000_000 || !name.all { it in ' '..'~' }) return@use atoms
                    atoms.add(name)
                    if (name == "moof") return@use atoms
                    if (data.skipBytes(size - 8) != size - 8) return@use atoms
                }
                atoms
            }
        }.orEmpty()
    }.getOrDefault(emptyList())

    private fun metric(value: Double) = String.format(Locale.ROOT, "%.2f", value)
}

