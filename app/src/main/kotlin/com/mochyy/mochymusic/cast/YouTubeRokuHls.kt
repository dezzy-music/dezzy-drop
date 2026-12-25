package com.mochyy.mochymusic.cast

import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

/**
 * Builds Roku's YouTube split-audio HLS fMP4 stream (`EXT-X-MEDIA` + `sidx` byte ranges) up to
 * 720p60, keeping proxied video/sound tracks alive with automatic URL refresh.
 */
internal object YouTubeRokuHls {
    data class Built(
        val served: CastMediaProxy.ServedTrack,
        val durationMs: Long,
        val hlsSegmentFormat: String = "fmp4",
    )

    suspend fun build(
        videoId: String,
        fallbackDurationMs: Long,
        profile: DeviceFormatProfile,
        host: String,
        proxy: CastMediaProxy,
        refreshVideo: () -> CastMediaProxy.Upstream?,
        refreshAudio: () -> CastMediaProxy.Upstream?,
    ): Built? = coroutineScope {
        val found = TvVideoSource.find(
            videoId = videoId,
            fresh = false,
            maxLongSide = profile.maxWidth,
            maxShortSide = profile.maxHeight,
            maxFps = profile.maxFps.toInt(),
        ) ?: return@coroutineScope null
        val pick = found.pick
        val videoInit = pick.video.initRange ?: return@coroutineScope null
        val videoIndex = pick.video.indexRange ?: return@coroutineScope null
        val duration = pick.durationMs.takeIf { it > 0L } ?: fallbackDurationMs
        if (duration <= 0L) return@coroutineScope null

        val vSidxDeferred = async { TvVideoSource.readRange(pick.video.url, found.headers, videoIndex) }
        val aSidxDeferred = async { TvVideoSource.readRange(pick.soundUrl, found.soundHeaders, pick.sound.indexRange) }
        val vSidxBytes = vSidxDeferred.await() ?: return@coroutineScope null
        val aSidxBytes = aSidxDeferred.await() ?: return@coroutineScope null

        val vSegments = CastDeviceFormat.parseSidxSegments(vSidxBytes, videoIndex.first) ?: return@coroutineScope null
        val aSegments = CastDeviceFormat.parseSidxSegments(aSidxBytes, pick.sound.indexRange.first) ?: return@coroutineScope null

        val picture = proxy.prepare(
            receiverHost = host,
            upstreamUrl = pick.video.url,
            mimeType = "video/mp4",
            headers = found.headers,
            contentLength = pick.video.contentLength ?: -1L,
            dlnaFeatures = "*",
            remuxMp4 = false,
            refresh = refreshVideo,
            readAhead = true,
        ) ?: return@coroutineScope null
        val sound = proxy.prepare(
            receiverHost = host,
            upstreamUrl = pick.soundUrl,
            mimeType = "audio/mp4",
            headers = found.soundHeaders,
            contentLength = pick.soundLength ?: -1L,
            dlnaFeatures = "*",
            remuxMp4 = false,
            refresh = refreshAudio,
            readAhead = true,
        )
        if (sound == null) {
            proxy.discard(picture)
            return@coroutineScope null
        }

        val playlists = CastDeviceFormat.buildYouTubeRokuPlaylists(
            videoUrl = picture.url,
            videoInit = videoInit,
            videoCodecs = pick.video.codecs,
            width = pick.video.width,
            height = pick.video.height,
            fps = pick.video.fps,
            videoBitrate = pick.video.bitrate,
            videoSegments = vSegments,
            audioUrl = sound.url,
            audioInit = pick.sound.initRange,
            audioCodecs = pick.sound.codecs,
            audioBitrate = pick.sound.bitrate,
            audioSegments = aSegments,
        )
        val served = playlists?.let {
            proxy.serveRoute(
                receiverHost = host,
                route = YouTubeRokuHlsRoute(it),
                mainPath = "index.m3u8",
                mimeType = Fmp4HlsRoute.PlaylistMime,
                children = listOf(picture, sound),
            )
        }
        if (served == null) {
            proxy.discard(picture)
            proxy.discard(sound)
            return@coroutineScope null
        }
        Built(served = served, durationMs = duration)
    }
}
