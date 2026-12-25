// TvVideoSource.kt

package com.mochyy.mochymusic.cast

import android.os.SystemClock
import android.util.Log
import com.mochyy.mochymusic.backend.CatalogBackend
import com.mochyy.mochymusic.backend.VideosStreams
import com.mochyy.mochymusic.module.catalog.BackendVideoFormat
import com.mochyy.mochymusic.module.catalog.BackendVideoStreams
import com.mochyy.mochymusic.utils.AppProxy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * The files of a video in the shape the tv takes. The catalog pack answers fast and has the picture, but usually not the aac sound,
 * so the sound comes from where the songs' sound comes from. The Videos section's own reader is the second chance:
 * youtube often asks it to prove it isn't a robot, and finding that out takes many seconds.
 */
internal object TvVideoSource {
    class Found(val pick: TvVideo.Pick, val headers: Map<String, String>, val soundHeaders: Map<String, String>, val until: Long)

    private const val KeepMs = 60 * 60_000L
    private const val KeepMany = 6

    // a video that couldn't be had isn't looked for again right away, so the song isn't held back twice
    private const val MissMs = 3 * 60_000L
    private val kept = LinkedHashMap<String, Found>()
    private val missed = LinkedHashMap<String, Long>()
    private val lock = Mutex()
    private val client by lazy {
        AppProxy.sharedClient.newBuilder().connectTimeout(5, TimeUnit.SECONDS).readTimeout(5, TimeUnit.SECONDS).callTimeout(6, TimeUnit.SECONDS).build()
    }

    /** [fresh] when the link in hand stopped working. Kept for an hour, so the next song's video is ready before its turn. */
    suspend fun find(
        videoId: String,
        fresh: Boolean = false,
        maxLongSide: Int = 1920,
        maxShortSide: Int = 1080,
        maxFps: Int = 30,
    ): Found? = lock.withLock {
        val cacheKey = "$videoId:${maxLongSide}x${maxShortSide}@$maxFps"
        val now = SystemClock.elapsedRealtime()
        if (!fresh) {
            kept[cacheKey]?.takeIf { it.until > now }?.let { return it }
            if ((missed[cacheKey] ?: 0L) > now) return null
        }
        kept.remove(cacheKey)
        val found = fromCatalog(videoId, maxLongSide, maxShortSide, maxFps)
            ?: fromVideos(videoId, maxLongSide, maxShortSide, maxFps)
        Log.w("DezzyCast", "video files ready=${found != null} in ${SystemClock.elapsedRealtime() - now} ms")
        if (found != null) {
            missed.remove(cacheKey)
            kept[cacheKey] = found
            while (kept.size > KeepMany) kept.remove(kept.keys.first())
        } else {
            missed[cacheKey] = SystemClock.elapsedRealtime() + MissMs
            while (missed.size > KeepMany) missed.remove(missed.keys.first())
        }
        found
    }

    suspend fun readRange(url: String, headers: Map<String, String>, range: LongRange): ByteArray? =
        read(url, headers, range)

    private suspend fun fromCatalog(
        videoId: String,
        maxLongSide: Int,
        maxShortSide: Int,
        maxFps: Int,
    ): Found? = coroutineScope {
        val pictures = async { CatalogBackend.packVideoStreams(videoId).getOrNull() }
        val sounds = async { soundOf(videoId) }
        val streams = pictures.await()
        if (streams == null) {
            sounds.cancel()
            return@coroutineScope choose("catalog", null, maxLongSide = maxLongSide, maxShortSide = maxShortSide, maxFps = maxFps)
        }
        val own = TvVideo.choose(streams, maxLongSide, maxShortSide, maxFps)
        if (own != null && opens(own.video.url, streams.headers, own.video.contentLength)) {
            sounds.cancel()
            return@coroutineScope choose("catalog", streams, maxLongSide = maxLongSide, maxShortSide = maxShortSide, maxFps = maxFps)
        }
        val sound = sounds.await() ?: return@coroutineScope null.also { Log.w("DezzyCast", "video catalog: no aac sound") }
        val picture = TvVideo.bestPicture(streams, maxLongSide, maxShortSide, maxFps)?.let { withRanges(it, streams.headers) }
            ?: return@coroutineScope null.also { Log.w("DezzyCast", "video catalog: no picture for the tv") }
        if (!opens(picture.url, streams.headers, picture.contentLength)) {
            return@coroutineScope null.also { Log.w("DezzyCast", "video catalog: the picture's link is refused") }
        }
        choose("catalog", streams.copy(formats = listOf(picture), audioFormat = sound.first), sound.second, maxLongSide, maxShortSide, maxFps)
    }

    private suspend fun fromVideos(
        videoId: String,
        maxLongSide: Int,
        maxShortSide: Int,
        maxFps: Int,
    ): Found? = choose("videos", VideosStreams.resolve(videoId), maxLongSide = maxLongSide, maxShortSide = maxShortSide, maxFps = maxFps)

    // the aac sound of the video itself, asked for the way a song's sound is when it goes to the tv
    private suspend fun soundOf(videoId: String): Pair<BackendVideoFormat, Map<String, String>>? {
        val stream = CatalogBackend.resolveAudioStream(videoId = videoId, preferMp4 = true).getOrNull() ?: return null
        if (!stream.mimeType.startsWith("audio/mp4")) return null
        val mime = if ("codecs=" in stream.mimeType) stream.mimeType else "audio/mp4; codecs=\"mp4a.40.2\""
        val format = BackendVideoFormat(
            url = stream.streamUrl, itag = TvVideo.StereoAacItag, mimeType = mime, width = 0, height = 0, bitrate = 128_000,
            contentLength = stream.contentLength, isAudioOnly = true,
        )
        return withRanges(format, stream.headers)?.let { it to stream.headers }
    }

    private suspend fun withRanges(format: BackendVideoFormat, headers: Map<String, String>): BackendVideoFormat? {
        if (format.initRangeEnd != null && format.indexRangeEnd != null) return format
        val ranges = read(format.url, headers, 0L until Mp4Ranges.HeadBytes)?.let(Mp4Ranges::of) ?: return null
        return format.copy(
            initRangeStart = ranges.init.first, initRangeEnd = ranges.init.last,
            indexRangeStart = ranges.index.first, indexRangeEnd = ranges.index.last,
        )
    }

    // youtube lets the first moments of some links through and refuses the rest, so the middle is what tells
    private suspend fun opens(url: String, headers: Map<String, String>, length: Long?): Boolean {
        val at = (length ?: 0L) / 2
        return read(url, headers, at..at + 1) != null
    }

    private suspend fun read(url: String, headers: Map<String, String>, range: LongRange): ByteArray? = try {
        runInterruptible(Dispatchers.IO) {
            val request = Request.Builder().url(url).apply {
                headers.forEach { (name, value) -> header(name, value) }
                header("Range", "bytes=${range.first}-${range.last}")
            }.build()
            client.newCall(request).execute().use { answer ->
                if (answer.code != 206) {
                    Log.w("DezzyCast", "video link answered ${answer.code}")
                    null
                } else {
                    answer.body?.bytes()
                }
            }
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w("DezzyCast", "video link failed: ${e.javaClass.simpleName}")
        null
    }

    private fun choose(
        from: String,
        streams: BackendVideoStreams?,
        soundHeaders: Map<String, String>? = null,
        maxLongSide: Int = 1920,
        maxShortSide: Int = 1080,
        maxFps: Int = 30,
    ): Found? {
        if (streams == null) {
            Log.w("DezzyCast", "video $from: nothing")
            return null
        }
        val pick = TvVideo.choose(streams, maxLongSide, maxShortSide, maxFps)
        Log.w(
            "DezzyCast",
            "video $from: " + if (pick == null) "none for the tv among ${streams.formats.size}" else "${pick.video.height}p itag ${pick.video.itag}+${pick.sound.itag}",
        )
        val keepMs = minOf(KeepMs, streams.expiresInSeconds * 1000L / 2)
        return pick?.let { Found(it, streams.headers, soundHeaders ?: streams.headers, SystemClock.elapsedRealtime() + keepMs) }
    }
}
