// VideoForCast.kt

package com.mochyy.mochymusic.cast

import android.content.Context
import androidx.annotation.StringRes
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.backend.CatalogBackend
import com.mochyy.mochymusic.playback.CastConnectionHandler
import com.mochyy.mochymusic.ui.player.video.VideoDash
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

private fun castLog(msg: String) {
    try { android.util.Log.w("DezzyCast", msg) } catch (_: Throwable) { }
}

/**
 * A video of the Videos section on the tv: a YouTube one (picture and sound as two files, the way the tv takes them) or a video file of
 * the phone, using the shared local video pipeline. The in-app player is paused through [onStarted] once the tv has it, and told through [onEnded] when the tv played it to its end.
 */
class VideoForCast(
    private val context: Context,
    private val handler: CastConnectionHandler,
    private val videoId: String,
    private val source: Source,
    private val startMs: Long,
    private val onStarted: () -> Unit,
    private val onEnded: () -> Unit,
) : ExternalCast, VideoOnTv.Remote {
    sealed interface Source {
        val title: String
        val author: String
        val thumbnailUrl: String?

        class YouTube(
            val videoId: String,
            override val title: String,
            override val author: String,
            override val thumbnailUrl: String?,
            val durationMs: Long,
        ) : Source

        class Local(
            val uri: String,
            override val title: String,
            override val author: String,
            override val thumbnailUrl: String?,
            val audioOrdinal: Int? = null,
        ) : Source
    }

    override val id: String = "video"

    override val initialNow: CastNow
        get() = CastNow(title = source.title, subtitle = source.author, artworkUrl = source.thumbnailUrl, canSkip = false)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val localVideo = LocalVideoForCast(context)
    private var resumeAt = startMs
    private var started = false
    @Volatile private var failedOnce = false

    // the tv let go of it or played it to its end
    @Volatile private var done = false

    override suspend fun plan(tv: RemoteRenderer, proxy: CastMediaProxy, loadId: Long): ExternalPlan? {
        val host = receiverHost(tv)
        if (host == null) {
            castNotice(context, R.string.fcast_no_address)
            return null
        }
        val profile = tv.deviceFormatProfile()
        val built = try {
            when (val s = source) {
                is Source.YouTube -> buildYouTube(s, profile, host, proxy)
                is Source.Local -> when (val local = localVideo.build(s.uri, tv, host, proxy, resumeAt, s.audioOrdinal)) {
                    is LocalVideoForCast.Result.Ready -> Built(local.served, local.durationMs, local.mime, 0, local.hlsSegmentFormat)
                    is LocalVideoForCast.Result.Failed -> Built(null, 0L, "", localNotice(local.reason))
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            castLog("video failed: " + e.javaClass.simpleName)
            Built(null, 0L, "", R.string.fcast_video_none)
        }
        val served = built.served
        if (served == null) {
            castNotice(context, built.notice)
            return null
        }
        if (!started) {
            started = true
            onStarted()
        }
        VideoOnTv.update(videoId, true, resumeAt.coerceAtLeast(0L), built.durationMs, this)
        return ExternalPlan(
            served = served,
            media = RemoteMedia(
                url = served.url,
                mimeType = built.mime,
                title = source.title,
                artist = source.author,
                album = null,
                artworkUrl = source.thumbnailUrl,
                durationMs = built.durationMs,
                contentLength = served.contentLength,
                dlnaFeatures = "*",
                loadId = loadId,
                playbackRate = 1.0,
                hlsSegmentFormat = built.hlsSegmentFormat,
                hlsVideoSegmentFormat = built.hlsSegmentFormat,
                customData = JSONObject().put(
                    "dezzy",
                    JSONObject().put("tipo", "video").put("sub", false).put("titulo", source.title.take(200)).put("autor", source.author.take(200)),
                ).toString(),
            ),
            startMs = resumeAt.coerceAtLeast(0L),
            now = CastNow(title = source.title, subtitle = source.author, artworkUrl = source.thumbnailUrl, canSkip = false),
            tvMessages = listOf(
                externalTitleMessage("video-$loadId", "video", source.title, source.author, source.thumbnailUrl, built.durationMs),
                "v" to "{\"v\":${TvStyle.VIDEO.wire}}",
                "sub" to "{\"sub\":false}",
            ),
        )
    }

    private class Built(
        val served: CastMediaProxy.ServedTrack?,
        val durationMs: Long,
        val mime: String,
        @StringRes val notice: Int,
        val hlsSegmentFormat: String? = null,
    )

    private suspend fun buildYouTube(s: Source.YouTube, profile: DeviceFormatProfile, host: String, proxy: CastMediaProxy): Built {
        val none = Built(null, 0L, "", R.string.fcast_video_none)
        when (profile.youTubeMode) {
            YouTubeCastMode.DASH_TWO_TRACK -> {
                val found = TvVideoSource.find(
                    videoId = s.videoId,
                    fresh = false,
                    maxLongSide = profile.maxWidth,
                    maxShortSide = profile.maxHeight,
                    maxFps = profile.maxFps.toInt(),
                ) ?: return none
                val pick = found.pick
                val duration = pick.durationMs.takeIf { it > 0L } ?: s.durationMs
                if (duration <= 0L) return none
                val picture = proxy.prepare(
                    receiverHost = host, upstreamUrl = pick.video.url, mimeType = "video/mp4", headers = found.headers,
                    contentLength = pick.video.contentLength ?: -1L, dlnaFeatures = "*", remuxMp4 = false,
                    refresh = { refreshUpstream(s.videoId, sound = false, profile = profile) },
                    readAhead = true,
                ) ?: return none
                val sound = proxy.prepare(
                    receiverHost = host, upstreamUrl = pick.soundUrl, mimeType = "audio/mp4", headers = found.soundHeaders,
                    contentLength = pick.soundLength ?: -1L, dlnaFeatures = "*", remuxMp4 = false,
                    refresh = { refreshUpstream(s.videoId, sound = true, profile = profile) },
                    readAhead = true,
                )
                if (sound == null) {
                    proxy.discard(picture)
                    return none
                }
                val xml = VideoDash.twoTrackManifest(pick.video, picture.url, pick.sound, sound.url, duration)
                val manifest = xml?.let { proxy.serveBytes(host, it.toByteArray(Charsets.UTF_8), "application/dash+xml", listOf(picture, sound)) }
                if (manifest == null) {
                    proxy.discard(picture)
                    proxy.discard(sound)
                    return none
                }
                return Built(manifest, duration, "application/dash+xml", 0)
            }

            YouTubeCastMode.HLS_SPLIT_AUDIO -> {
                val hls = YouTubeRokuHls.build(
                    videoId = s.videoId,
                    fallbackDurationMs = s.durationMs,
                    profile = profile,
                    host = host,
                    proxy = proxy,
                    refreshVideo = { refreshUpstream(s.videoId, sound = false, profile = profile) },
                    refreshAudio = { refreshUpstream(s.videoId, sound = true, profile = profile) },
                )
                if (hls != null) {
                    return Built(hls.served, hls.durationMs, Fmp4HlsRoute.PlaylistMime, 0, hls.hlsSegmentFormat)
                }
                // Fallback to muxed MP4 if sidx/split streams are unavailable
                val streams = CatalogBackend.resolveVideoStreams(s.videoId).getOrNull() ?: return none
                val muxed = CastDeviceFormat.pickYouTubeMp4Format(streams.formats, profile) ?: return none
                val served = proxy.prepare(
                    receiverHost = host, upstreamUrl = muxed.url, mimeType = "video/mp4", headers = streams.headers,
                    contentLength = muxed.contentLength ?: -1L, dlnaFeatures = "*", remuxMp4 = false,
                    refresh = { refreshUpstream(s.videoId, sound = false, profile = profile) },
                ) ?: return none
                return Built(served, muxed.durationMs ?: s.durationMs, "video/mp4", 0)
            }

            YouTubeCastMode.MUXED_MP4 -> {
                val streams = CatalogBackend.resolveVideoStreams(s.videoId).getOrNull() ?: return none
                val muxed = CastDeviceFormat.pickYouTubeMp4Format(streams.formats, profile) ?: return none
                val served = proxy.prepare(
                    receiverHost = host, upstreamUrl = muxed.url, mimeType = "video/mp4", headers = streams.headers,
                    contentLength = muxed.contentLength ?: -1L, dlnaFeatures = "*", remuxMp4 = false,
                    refresh = { refreshUpstream(s.videoId, sound = false, profile = profile) },
                ) ?: return none
                return Built(served, muxed.durationMs ?: s.durationMs, "video/mp4", 0)
            }
        }
    }

    // a video's link expired while the tv was reading it: a new one is asked for on the bridge's own thread
    private fun refreshUpstream(videoId: String, sound: Boolean, profile: DeviceFormatProfile): CastMediaProxy.Upstream? {
        val result = CompletableFuture<CastMediaProxy.Upstream?>()
        val job = scope.launch {
            if (profile.youTubeMode != YouTubeCastMode.MUXED_MP4) {
                val found = TvVideoSource.find(
                    videoId = videoId,
                    fresh = true,
                    maxLongSide = profile.maxWidth,
                    maxShortSide = profile.maxHeight,
                    maxFps = profile.maxFps.toInt(),
                )
                if (found != null) {
                    result.complete(CastMediaProxy.Upstream(if (sound) found.pick.soundUrl else found.pick.video.url, if (sound) found.soundHeaders else found.headers))
                    return@launch
                }
            }
            val streams = CatalogBackend.resolveVideoStreams(videoId).getOrNull()
            val url = streams?.formats?.let { CastDeviceFormat.pickYouTubeMp4Format(it, profile) }?.url
            result.complete(if (streams != null && url != null) CastMediaProxy.Upstream(url, streams.headers) else null)
        }
        job.invokeOnCompletion { result.complete(null) }
        return try {
            result.get(25, TimeUnit.SECONDS)
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            null
        } catch (_: TimeoutException) {
            null
        } finally {
            job.cancel()
        }
    }

    // the phone's buttons drive the tv while the video is there
    override fun play() = handler.play()

    override fun pause() = handler.pause()

    override fun seekTo(positionMs: Long) {
        if (source is Source.Local) localVideo.seek(positionMs)
        handler.seekTo(positionMs)
        VideoOnTv.of(videoId)?.let { VideoOnTv.update(videoId, it.playing, positionMs, it.durationMs, this) }
    }

    override fun onPosition(positionMs: Long, durationMs: Long, playing: Boolean) {
        if (done) return
        if (source is Source.Local && localVideo.position(positionMs, playing, handler.castIsBuffering.value)) {
            reloadLocal(positionMs)
            return
        }
        // a tv filling its buffer is still playing as far as the buttons go
        VideoOnTv.update(videoId, playing || handler.castIsPlaying.value || handler.castIsBuffering.value, positionMs, durationMs, this)
    }

    override fun onFinished() {
        localVideo.close()
        done = true
        VideoOnTv.end(this, null)
        scope.cancel()
        onEnded()
    }

    private fun reloadLocal(positionMs: Long) {
        resumeAt = positionMs.coerceAtLeast(0L)
        handler.loadExternal(this, keepPlayState = true)
    }

    override fun onFailed(positionMs: Long): Boolean {
        if (!done && source is Source.Local && localVideo.retry()) {
            reloadLocal(positionMs)
            return true
        }
        if (!failedOnce) {
            failedOnce = true
            castNotice(context, if (source is Source.Local) R.string.fcast_video_prepare_failed else R.string.fcast_video_none)
        }
        localVideo.close()
        done = true
        VideoOnTv.end(this, positionMs)
        scope.cancel()
        return false
    }

    override fun onStopped(positionMs: Long, durationMs: Long, wasPlaying: Boolean, replaced: Boolean) {
        localVideo.close()
        done = true
        VideoOnTv.end(this, positionMs)
        scope.cancel()
    }

    override fun onNext() = Unit

    override fun onPrevious() = Unit
}
