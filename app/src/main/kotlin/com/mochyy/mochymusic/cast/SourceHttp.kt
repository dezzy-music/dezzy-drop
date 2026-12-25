// SourceHttp.kt

package com.mochyy.mochymusic.cast

import android.content.Context
import android.media.MediaDataSource
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.ByteArrayOutputStream
import java.io.IOException

/**
 * Reads from one source (a film's link) for the tv: the headers the source gave go only to the source's own host, a redirect to
 * another host keeps only User-Agent and Referer, and the provider's own client (with its interceptor) is used for its host only.
 * Nothing here is ever logged: addresses, headers and cookies are the source's business.
 */
internal class SourceHttp(
    private val headers: Map<String, String>,
    private val ownHost: String?,
    private val ownClient: OkHttpClient?,
    plainClient: OkHttpClient,
) {
    class Reply(val bytes: ByteArray, val totalLength: Long)

    // redirects are followed here, one hop at a time, so the headers can be chosen for every host
    private val own = ownClient?.newBuilder()?.followRedirects(false)?.followSslRedirects(false)?.build()
    private val plain = plainClient.newBuilder().followRedirects(false).followSslRedirects(false).build()

    /** [truncate]: a body longer than [maxBytes] is cut there (a server that ignores Range), else it is an error */
    suspend fun get(url: String, range: LongRange? = null, maxBytes: Int = DefaultMaxBytes, truncate: Boolean = false): Reply =
        withContext(Dispatchers.IO) {
            var current = url
            var hops = 0
            while (true) {
                val parsed = current.toHttpUrlOrNull() ?: throw IOException("bad address")
                val host = parsed.host
                val client = if (own != null && ownHost != null && host.equals(ownHost, ignoreCase = true)) own else plain
                val builder = Request.Builder().url(parsed)
                FilmCastRules.headersForHost(headers, ownHost, host).forEach { (k, v) -> builder.header(k, v) }
                if (range != null) builder.header("Range", "bytes=${range.first}-${range.last}")
                val call = client.newCall(builder.build())
                val handle = currentCoroutineContext()[Job]?.invokeOnCompletion { if (it != null) call.cancel() }
                var next: String? = null
                var reply: Reply? = null
                try {
                    call.execute().use { resp ->
                        when {
                            resp.isRedirect -> {
                                val location = resp.header("Location") ?: throw IOException("redirect without a place")
                                next = parsed.resolve(location)?.toString() ?: throw IOException("bad redirect")
                            }
                            resp.code == 416 -> reply = Reply(ByteArray(0), totalOf(resp.header("Content-Range")))
                            !resp.isSuccessful -> throw IOException("http " + resp.code)
                            else -> {
                                val body = resp.body ?: throw IOException("no body")
                                val data = readLimited(body.byteStream(), maxBytes, truncate)
                                val total = totalOf(resp.header("Content-Range")).takeIf { it > 0L }
                                    ?: if (resp.code == 200) body.contentLength().takeIf { it > 0L } ?: data.size.toLong() else -1L
                                reply = Reply(data, total)
                            }
                        }
                        Unit
                    }
                } catch (e: IOException) {
                    currentCoroutineContext().ensureActive()
                    throw e
                } finally {
                    handle?.dispose()
                }
                reply?.let { return@withContext it }
                if (++hops > MaxRedirects) throw IOException("too many redirects")
                current = next ?: throw IOException("no next address")
            }
            throw IOException("unreachable")
        }

    suspend fun getText(url: String, maxBytes: Int = 4 * 1024 * 1024): String =
        String(get(url, null, maxBytes).bytes, Charsets.UTF_8).removePrefix("﻿")

    private fun totalOf(contentRange: String?): Long =
        contentRange?.substringAfterLast('/')?.trim()?.toLongOrNull() ?: -1L

    private fun readLimited(input: java.io.InputStream, maxBytes: Int, truncate: Boolean): ByteArray {
        val out = ByteArrayOutputStream(minOf(maxBytes, 64 * 1024))
        val buf = ByteArray(32 * 1024)
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            if (out.size() + n > maxBytes) {
                if (!truncate) throw IOException("too big")
                out.write(buf, 0, maxBytes - out.size())
                break
            }
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    companion object {
        const val DefaultMaxBytes = 16 * 1024 * 1024
        private const val MaxRedirects = 5
    }
}

/** a file known only by its first and last bytes (where a video keeps its headers), enough for MediaExtractor to read the codecs */
internal class EdgesSource(
    private val total: Long,
    private val head: ByteArray,
    private val tailStart: Long,
    private val tail: ByteArray,
) : MediaDataSource() {
    override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
        if (position >= total) return -1
        val want = minOf(size.toLong(), total - position).toInt()
        if (position < head.size) {
            val n = minOf(want, head.size - position.toInt())
            System.arraycopy(head, position.toInt(), buffer, offset, n)
            return n
        }
        if (tail.isNotEmpty() && position >= tailStart) {
            val from = (position - tailStart).toInt()
            if (from < tail.size) {
                val n = minOf(want, tail.size - from)
                System.arraycopy(tail, from, buffer, offset, n)
                return n
            }
        }
        throw IOException("not loaded")
    }

    override fun getSize(): Long = total
    override fun close() = Unit
}

/** looks at the codecs of a video before it is sent, so a picture or a sound the tv can't take is never sent in silence */
internal object CastProbe {
    private const val EdgeBytes = 2 * 1024 * 1024

    /** a video at an address: only its first and last 2 MB are read. Null when it could not be looked at (that is "unknown", not "bad"). */
    suspend fun remote(http: SourceHttp, url: String): Pair<FilmCastRules.Probe, Long>? {
        try {
            val head = http.get(url, 0L until EdgeBytes, EdgeBytes, truncate = true)
            val total = head.totalLength.takeIf { it > 0L } ?: head.bytes.size.toLong()
            val tailStart = (total - EdgeBytes).coerceAtLeast(head.bytes.size.toLong())
            val tail = if (tailStart < total) http.get(url, tailStart until total, EdgeBytes, truncate = true).bytes else ByteArray(0)
            val probe = withContext(Dispatchers.IO) { readTracks { it.setDataSource(EdgesSource(total, head.bytes, tailStart, tail)) } } ?: return null
            return probe to total
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return null
        }
    }

    /** a file on the phone (content://, file:// or a path) */
    suspend fun local(context: Context, source: String): FilmCastRules.Probe? = withContext(Dispatchers.IO) {
        try {
            readTracks { openLocal(it, context, source) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }

    /** Use the container's seek table before scanning an entire file for keyframes. */
    suspend fun localSyncStarts(context: Context, source: String, durationMs: Long, sourceStartMs: Long): LongArray? =
        withContext(Dispatchers.IO) {
            val extractor = MediaExtractor()
            try {
                openLocal(extractor, context, source)
                val video = (0 until extractor.trackCount).firstOrNull {
                    extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME) == "video/avc"
                } ?: return@withContext null
                extractor.selectTrack(video)
                val points = ArrayList<Long>()
                points.add(0L)
                while (points.last() + LocalVideoTimeline.PieceMs < durationMs - 150L) {
                    currentCoroutineContext().ensureActive()
                    val wanted = points.last() + LocalVideoTimeline.PieceMs
                    extractor.seekTo((wanted + sourceStartMs - 5L).coerceAtLeast(0L) * 1000L, MediaExtractor.SEEK_TO_NEXT_SYNC)
                    val next = extractor.sampleTime / 1000L - sourceStartMs
                    if (next <= points.last() || next >= durationMs - 150L) break
                    points.add(next)
                }
                points.toLongArray().takeIf { points.last() >= durationMs - 20_000L }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            } finally {
                runCatching { extractor.release() }
            }
        }

    private fun openLocal(ex: MediaExtractor, context: Context, source: String) {
        when {
            source.startsWith("content://", true) -> ex.setDataSource(context, Uri.parse(source), null)
            source.startsWith("file://", true) -> ex.setDataSource(Uri.parse(source).path ?: throw IOException("no path"))
            else -> ex.setDataSource(source)
        }
    }

    private fun readTracks(open: (MediaExtractor) -> Unit): FilmCastRules.Probe? {
        val ex = MediaExtractor()
        try {
            open(ex)
            var videoMime: String? = null
            var width = 0
            var height = 0
            var fps = 0.0
            var high = false
            var audioMime: String? = null
            var durationUs = 0L
            for (i in 0 until ex.trackCount) {
                val f = ex.getTrackFormat(i)
                val mime = f.getString(MediaFormat.KEY_MIME)?.lowercase() ?: continue
                if (f.containsKey(MediaFormat.KEY_DURATION)) durationUs = maxOf(durationUs, f.getLong(MediaFormat.KEY_DURATION))
                if (mime.startsWith("video/") && videoMime == null) {
                    videoMime = mime
                    if (f.containsKey(MediaFormat.KEY_WIDTH)) width = f.getInteger(MediaFormat.KEY_WIDTH)
                    if (f.containsKey(MediaFormat.KEY_HEIGHT)) height = f.getInteger(MediaFormat.KEY_HEIGHT)
                    fps = frameRateOf(f)
                    high = isHighDepth(f, mime)
                } else if (mime.startsWith("audio/") && audioMime == null) {
                    audioMime = mime
                }
            }
            if (videoMime == null && audioMime == null) return null
            return FilmCastRules.Probe(videoMime, width, height, fps, high, audioMime, durationUs / 1000L)
        } finally {
            try { ex.release() } catch (_: Exception) { }
        }
    }

    private fun frameRateOf(f: MediaFormat): Double {
        if (!f.containsKey(MediaFormat.KEY_FRAME_RATE)) return 0.0
        return try {
            f.getInteger(MediaFormat.KEY_FRAME_RATE).toDouble()
        } catch (_: ClassCastException) {
            try { f.getFloat(MediaFormat.KEY_FRAME_RATE).toDouble() } catch (_: Exception) { 0.0 }
        }
    }

    private fun isHighDepth(f: MediaFormat, mime: String): Boolean {
        if (mime != "video/avc") return false
        if (f.containsKey(MediaFormat.KEY_PROFILE)) {
            val p = try { f.getInteger(MediaFormat.KEY_PROFILE) } catch (_: Exception) { 0 }
            // AVCProfileHigh10 = 0x10, High422 = 0x20, High444 = 0x40
            if (p == 0x10 || p == 0x20 || p == 0x40) return true
        }
        val csd = f.getByteBuffer("csd-0") ?: return false
        val bytes = ByteArray(csd.remaining())
        csd.duplicate().get(bytes)
        val profile = FilmCastRules.spsProfile(bytes) ?: return false
        return FilmCastRules.isHighProfile(profile)
    }
}
