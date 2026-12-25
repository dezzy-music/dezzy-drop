// FilmRoutes.kt

package com.mochyy.mochymusic.cast

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancel

private fun castLog(msg: String) {
    try { android.util.Log.w("DezzyCast", msg) } catch (_: Throwable) { }
}

/** A film in HLS pieces of MPEG-TS, repackaged one piece at a time to fMP4 for the tv: /index.m3u8, /init.mp4 and /seg<n>.m4s. */
internal class Fmp4HlsRoute(private val conv: HlsToFmp4, private val scope: CoroutineScope) : CastRoute {
    @Volatile private var closed = false

    override suspend fun reply(path: String): RouteReply? {
        if (closed) return null
        return try {
            when {
                path == "index.m3u8" -> RouteReply(PlaylistMime, conv.playlist("init.mp4") { seq -> "seg$seq.m4s" }.toByteArray(Charsets.UTF_8))
                path == "init.mp4" -> conv.initSegment?.let { RouteReply("video/mp4", it) }
                else -> {
                    val seq = SegmentName.matchEntire(path)?.groupValues?.get(1)?.toLongOrNull() ?: return null
                    RouteReply("video/mp4", conv.segment(seq))
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            castLog("film piece failed: " + e.javaClass.simpleName)
            null
        }
    }

    override fun close() {
        if (closed) return
        closed = true
        try { conv.close() } catch (_: Exception) { }
        scope.cancel()
    }

    companion object {
        const val PlaylistMime = "application/x-mpegURL"
        private val SegmentName = Regex("""seg(\d{1,12})\.m4s""")
    }
}

/**
 * A film in HLS whose own segments already fit the TV (either fMP4 or MPEG-TS): its playlist has segment
 * and key/map addresses rewritten to bridge names. For live TV, optionally trims the playlist to the latest
 * [liveWindow] segments while preserving sequence numbers and active keys/maps.
 */
internal class PassthroughRoute(
    private val http: SourceHttp,
    private val playlistUrl: String,
    private val liveWindow: Int? = null,
    private val stripTsPrefix: Boolean = false,
) : CastRoute {
    private val names = FilmCastRules.PassthroughNames()

    @Volatile private var closed = false

    /** the rewritten playlist, or null when it can't be passed through this way */
    suspend fun playlist(): ByteArray? {
        val raw = http.getText(playlistUrl)
        val trimmed =
            if (liveWindow != null && CastDeviceFormat.isHlsLivePlaylist(raw)) {
                CastDeviceFormat.trimLiveHlsPlaylist(raw, liveWindow)
            } else {
                raw
            }
        return FilmCastRules.rewritePassthrough(trimmed, playlistUrl, names)?.toByteArray(Charsets.UTF_8)
    }

    override suspend fun reply(path: String): RouteReply? {
        if (closed) return null
        return try {
            if (path == "index.m3u8") {
                playlist()?.let { RouteReply(Fmp4HlsRoute.PlaylistMime, it) }
            } else {
                val url = names.urlFor(path) ?: return null
                val raw = http.get(url, null, MaxPieceBytes).bytes
                val data =
                    if (stripTsPrefix && path.endsWith(".ts", ignoreCase = true)) {
                        CastDeviceFormat.stripTsLeadingBytes(raw) ?: raw
                    } else {
                        raw
                    }
                RouteReply(FilmCastRules.mimeForPiece(path), data)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            castLog("film piece failed: " + e.javaClass.simpleName)
            null
        }
    }

    override fun close() {
        closed = true
    }

    private companion object {
        const val MaxPieceBytes = 48 * 1024 * 1024
    }
}

/**
 * HLS route for Roku when the stream has separate `#EXT-X-MEDIA` audio (either TS or separate fMP4)
 * so the receiver never receives muxed fMP4 while preserving headers, sequence numbers, and 8-segment live trim.
 */
internal class RokuSplitHlsRoute(
    private val http: SourceHttp,
    private val videoPlaylistUrl: String,
    private val audioPlaylistUrl: String,
    private val videoCodecs: String,
    private val videoBandwidth: Long,
    private val videoWidth: Int,
    private val videoHeight: Int,
    private val audioLanguage: String?,
    private val audioName: String?,
    private val liveWindow: Int? = CastDeviceFormat.ROKU_LIVE_SEGMENT_WINDOW,
) : CastRoute {
    private val names = FilmCastRules.PassthroughNames()

    @Volatile private var closed = false

    fun masterPlaylist(): ByteArray = buildString {
        append("#EXTM3U\n#EXT-X-VERSION:7\n")
        val langAttr = audioLanguage?.takeIf { it.isNotBlank() }?.let { ",LANGUAGE=\"$it\"" }.orEmpty()
        val label = audioName?.takeIf { it.isNotBlank() } ?: "Audio"
        append("#EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID=\"aud\",NAME=\"").append(label.replace("\"", "")).append("\"")
        append(langAttr).append(",DEFAULT=YES,AUTOSELECT=YES,URI=\"audio.m3u8\"\n")
        append("#EXT-X-STREAM-INF:BANDWIDTH=").append(videoBandwidth.coerceAtLeast(500_000L))
        if (videoWidth > 0 && videoHeight > 0) append(",RESOLUTION=").append(videoWidth).append('x').append(videoHeight)
        if (videoCodecs.isNotBlank()) append(",CODECS=\"").append(videoCodecs).append("\"")
        append(",AUDIO=\"aud\"\n")
        append("video.m3u8\n")
    }.toByteArray(Charsets.UTF_8)

    private suspend fun rewrittenSubPlaylist(sourceUrl: String): ByteArray? {
        val raw = http.getText(sourceUrl)
        val trimmed =
            if (liveWindow != null && CastDeviceFormat.isHlsLivePlaylist(raw)) {
                CastDeviceFormat.trimLiveHlsPlaylist(raw, liveWindow)
            } else {
                raw
            }
        return FilmCastRules.rewritePassthrough(trimmed, sourceUrl, names)?.toByteArray(Charsets.UTF_8)
    }

    override suspend fun reply(path: String): RouteReply? {
        if (closed) return null
        return try {
            when (path) {
                "index.m3u8" -> RouteReply(Fmp4HlsRoute.PlaylistMime, masterPlaylist())
                "video.m3u8" -> rewrittenSubPlaylist(videoPlaylistUrl)?.let { RouteReply(Fmp4HlsRoute.PlaylistMime, it) }
                "audio.m3u8" -> rewrittenSubPlaylist(audioPlaylistUrl)?.let { RouteReply(Fmp4HlsRoute.PlaylistMime, it) }
                else -> {
                    val url = names.urlFor(path) ?: return null
                    val raw = http.get(url, null, MaxPieceBytes).bytes
                    val data =
                        if (path.endsWith(".ts", ignoreCase = true)) {
                            CastDeviceFormat.stripTsLeadingBytes(raw) ?: raw
                        } else {
                            raw
                        }
                    RouteReply(FilmCastRules.mimeForPiece(path), data)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            castLog("roku split piece failed: " + e.javaClass.simpleName)
            null
        }
    }

    override fun close() {
        closed = true
    }

    private companion object {
        const val MaxPieceBytes = 48 * 1024 * 1024
    }
}

/** Serves a local MPEG-TS film cleanly in aligned `.ts` chunks for Roku without muxed fMP4 or re-encoding. */
internal class LocalTsRokuRoute(
    private val film: LocalTsFilm,
) : CastRoute {
    @Volatile private var closed = false

    override suspend fun reply(path: String): RouteReply? {
        if (closed) return null
        if (path == "index.m3u8") return RouteReply(Fmp4HlsRoute.PlaylistMime, film.tsPlaylistBytes())
        val index = TsSegmentName.matchEntire(path)?.groupValues?.get(1)?.toIntOrNull()
            ?.takeIf { it in 0 until film.pieceCount } ?: return null
        return RouteReply("video/mp2t", film.tsPieceBytes(index))
    }

    override fun close() {
        closed = true
    }

    private companion object {
        val TsSegmentName = Regex("""seg(\d{1,7})\.ts""")
    }
}

/**
 * Serves split YouTube HLS fMP4 playlists (`index.m3u8`, `video.m3u8`, `audio.m3u8`) derived from `sidx`
 * byte ranges so Roku plays H.264 + AAC up to 720p60 with EXT-X-MEDIA separate audio.
 */
internal class YouTubeRokuHlsRoute(
    private val playlists: CastDeviceFormat.YouTubeRokuPlaylists,
) : CastRoute {
    @Volatile private var closed = false

    override suspend fun reply(path: String): RouteReply? {
        if (closed) return null
        val text = when (path) {
            "index.m3u8" -> playlists.master
            "video.m3u8" -> playlists.video
            "audio.m3u8" -> playlists.audio
            else -> return null
        }
        return RouteReply(Fmp4HlsRoute.PlaylistMime, text.toByteArray(Charsets.UTF_8))
    }

    override fun close() {
        closed = true
    }
}
