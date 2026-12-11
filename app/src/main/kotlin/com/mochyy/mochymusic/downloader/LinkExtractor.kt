package com.mochyy.mochymusic.downloader

import android.content.Context
import com.mochyy.mochymusic.db.MusicDatabase
import com.mochyy.mochymusic.video.data.local.dao.DownloadDao
import com.mochyy.mochymusic.video.data.model.Video
import com.mochyy.mochymusic.video.data.video.VideoDownloadOptionsLoader
import com.mochyy.mochymusic.video.data.video.downloader.work.DownloadController
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.jsoup.Jsoup
import java.net.URI
import java.util.UUID

@EntryPoint
@InstallIn(SingletonComponent::class)
interface DownloadDependencies {
    fun flowController(): DownloadController
    fun flowDao(): DownloadDao
    fun flowOptions(): VideoDownloadOptionsLoader
    fun musicDatabase(): MusicDatabase
}

internal fun downloadDependencies(context: Context): DownloadDependencies =
    EntryPointAccessors.fromApplication(context, DownloadDependencies::class.java)

internal data class DownloadFormat(
    val selector: String,
    val height: Int,
    val bytes: Long?,
    val flowItag: Int? = null,
)

internal data class DownloadPost(
    val url: String,
    val title: String,
    val thumbnail: String?,
    val formats: List<DownloadFormat> = emptyList(),
    val youtubeId: String? = null,
    val imageUrl: String? = null,
    val audioSelector: String? = null,
    val m4aSelector: String? = null,
    val playlistIndex: Int? = null,
    val channelName: String? = null,
    val channelId: String? = null,
    val duration: Int = 0,
)

internal enum class DownloadMode { VIDEO, MP3, M4A, OPUS, IMAGE }

internal object DownloadLinks {
    private val link = Regex("""https?://[^\s<>"']+""", RegexOption.IGNORE_CASE)
    private val videoId = Regex("[A-Za-z0-9_-]{11}")

    fun fromText(text: String): String? =
        link.find(text)?.value?.trimEnd('.', ',', ')', ']', '}')?.takeIf { parsed(it) != null }

    fun host(url: String): String = parsed(url)?.host?.lowercase().orEmpty()

    fun belongsTo(host: String, domain: String): Boolean = host == domain || host.endsWith(".$domain")

    fun siteName(url: String): String {
        val host = host(url)
        return listOf(
            "tiktok.com" to "TikTok", "instagram.com" to "Instagram", "youtube.com" to "YouTube",
            "youtu.be" to "YouTube", "x.com" to "X", "twitter.com" to "X", "facebook.com" to "Facebook",
            "fb.watch" to "Facebook", "pinterest.com" to "Pinterest", "pin.it" to "Pinterest",
        ).firstOrNull { belongsTo(host, it.first) }?.second ?: host.removePrefix("www.")
    }

    fun offerFromClipboard(url: String): Boolean = listOf(
        "youtube.com", "youtu.be", "tiktok.com", "instagram.com", "facebook.com", "fb.watch",
        "x.com", "twitter.com", "pinterest.com", "pin.it", "reddit.com", "vimeo.com", "dailymotion.com",
    ).any { belongsTo(host(url), it) }

    fun youtubeId(url: String): String? {
        val uri = parsed(url) ?: return null
        val host = uri.host.lowercase()
        val parts = uri.path.orEmpty().trim('/').split('/')
        val id = when {
            host == "youtu.be" -> parts.firstOrNull()
            !belongsTo(host, "youtube.com") -> null
            parts.firstOrNull() in listOf("shorts", "embed", "live") -> parts.getOrNull(1)
            parts.firstOrNull() == "watch" -> uri.rawQuery?.split('&')
                ?.firstOrNull { it.startsWith("v=") }?.removePrefix("v=")
            else -> null
        }
        return id?.takeIf(videoId::matches)
    }

    private fun parsed(url: String): URI? = runCatching { URI(url) }.getOrNull()?.takeIf {
        val host = it.host?.lowercase() ?: return@takeIf false
        url.length <= 2000 && it.scheme?.lowercase() in setOf("http", "https") &&
            it.userInfo == null && it.port in listOf(-1, 80, 443) &&
            '.' in host && host.last().isLetter() && ':' !in host &&
            !host.endsWith(".localhost") && !host.endsWith(".local") && !host.endsWith(".internal")
    }
}

internal object LinkExtractor {
    private val formatId = Regex("[A-Za-z0-9_.-]{1,80}")
    private val clean = Regex("""(?:no|without|non)[-_ ]?watermark(?:ed)?|watermark[-_ ]?free""", RegexOption.IGNORE_CASE)
    private val watermark = Regex("""watermark|download_addr""", RegexOption.IGNORE_CASE)

    private fun isMarked(format: JSONObject): Boolean = listOf(
        "format_id", "format_note", "format", "url",
    ).any { watermark.containsMatchIn(clean.replace(format.optString(it), "")) }

    fun request(url: String) = YoutubeDLRequest(url)
        .addOption("--ignore-config")
        .addOption("--no-cache-dir")
        .addOption("--socket-timeout", 15)
        .addOption("--retries", 3)

    @Volatile private var initialized = false
    private val initLock = Any()

    private fun ensureInit(context: Context) {
        if (initialized) return
        synchronized(initLock) {
            if (initialized) return
            YoutubeDL.init(context.applicationContext)
            initialized = true
        }
    }

    /** Starts yt-dlp's slow first-time setup in the background so the first link is fast. */
    fun warmUp(context: Context) {
        if (initialized) return
        val app = context.applicationContext
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch { runCatching { ensureInit(app) } }
    }

    suspend fun execute(
        context: Context,
        request: YoutubeDLRequest,
        processId: String = UUID.randomUUID().toString(),
        progress: ((Float, Long, String) -> Unit)? = null,
    ): String = coroutineScope {
        val task = async(Dispatchers.IO) {
            ensureInit(context)
            FFmpeg.init(context)
            YoutubeDL.execute(request, processId, progress).out
        }
        try {
            task.await()
        } finally {
            if (!task.isCompleted) withContext(NonCancellable + Dispatchers.IO) {
                while (!task.isCompleted && !YoutubeDL.destroyProcessById(processId)) delay(100)
            }
        }
    }

    suspend fun inspect(context: Context, url: String): List<DownloadPost> {
        val youtubeId = DownloadLinks.youtubeId(url)
        youtubeId?.let { id ->
            val seed = Video(id, id, "", "", "https://i.ytimg.com/vi/$id/hqdefault.jpg", 0, 0, uploadDate = "")
            val options = downloadDependencies(context).flowOptions().load(seed)
            if (options != null) {
                val audio = options.audioFormats.maxByOrNull { it.bitrate }
                val formats = options.videoFormats
                    .sortedByDescending { it.bitrate }
                    .distinctBy { it.height }
                    .mapNotNull { format ->
                        val height = format.height?.takeIf { it > 0 } ?: return@mapNotNull null
                        val size = format.contentLength?.let { videoBytes ->
                            audio?.contentLength?.let { videoBytes + it }
                        }
                        DownloadFormat(format.itag.toString(), height, size, format.itag)
                    }.sortedByDescending { it.height }
                if (formats.isNotEmpty()) return listOf(DownloadPost(
                    url, options.video.title, options.video.thumbnailUrl, formats, id,
                    channelName = options.video.channelName, channelId = options.video.channelId, duration = options.video.duration,
                ))
            }
        }
        val host = DownloadLinks.host(url)
        val pin = DownloadLinks.belongsTo(host, "pinterest.com") || host == "pin.it"
        if (pin) inspectPin(url)?.let { return listOf(it) }
        return inspectExternal(context, url).map { post ->
            if (youtubeId == null) post else post.copy(youtubeId = youtubeId)
        }
    }

    suspend fun inspectExternal(context: Context, url: String): List<DownloadPost> {
        val result = execute(context, request(url).addOption("--dump-single-json").addOption("--playlist-end", 40))
        val root = JSONObject(result)
        val entries = root.optJSONArray("entries")
        val posts = if (entries == null) listOf(root) else List(entries.length()) { entries.optJSONObject(it) }.filterNotNull()
        return posts.mapIndexedNotNull { index, item ->
            val source = item.optString("webpage_url").takeIf { DownloadLinks.host(it).isNotEmpty() } ?: url
            val formats = item.optJSONArray("formats")
            val available = if (formats == null) listOf(item) else
                List(formats.length()) { formats.optJSONObject(it) }.filterNotNull()
            val safe = available.filter { !isMarked(it) && formatId.matches(it.optString("format_id")) }
            val audioOnly = safe.lastOrNull { it.optString("vcodec") == "none" && hasCodec(it, "acodec") }
            val audio = audioOnly ?: safe.lastOrNull { hasCodec(it, "acodec") }
            val video = safe.asReversed().mapNotNull {
                if (!hasCodec(it, "vcodec")) return@mapNotNull null
                val height = it.optInt("height").takeIf { value -> value > 0 } ?: 0
                val separate = !hasCodec(it, "acodec")
                if (separate && audioOnly == null) return@mapNotNull null
                val selector = it.optString("format_id") + if (separate) "+${audioOnly?.optString("format_id")}" else ""
                val bytes = exactBytes(it)?.let { videoBytes ->
                    if (separate) audioOnly?.let(::exactBytes)?.let { videoBytes + it } else videoBytes
                }
                DownloadFormat(selector, height, bytes)
            }.distinctBy { it.height }.sortedByDescending { it.height }
            val pinThumbnail = item.optString("thumbnail").takeIf { DownloadLinks.host(it).isNotEmpty() }
            if (video.isEmpty() && audio == null) return@mapIndexedNotNull null
            DownloadPost(source, item.optString("title", DownloadLinks.host(source)), pinThumbnail, video,
                audioSelector = audio?.optString("format_id"),
                m4aSelector = safe.lastOrNull {
                    it.optString("ext") == "m4a" && it.optString("vcodec") == "none" && hasCodec(it, "acodec")
                }?.optString("format_id"),
                playlistIndex = if (entries != null && source == url) {
                    item.optInt("playlist_index").takeIf { it > 0 } ?: (index + 1)
                } else null,
                channelName = item.optString("uploader").takeIf(String::isNotBlank),
                duration = item.optInt("duration"),
            )
        }
    }

    private fun hasCodec(item: JSONObject, key: String): Boolean =
        item.optString(key).let { it.isNotBlank() && it != "none" && it != "null" }

    private fun exactBytes(item: JSONObject): Long? = item.optLong("filesize").takeIf { it > 0 }

    private suspend fun inspectPin(url: String): DownloadPost? = withContext(Dispatchers.IO) {
        runCatching {
            val page = Jsoup.connect(url).timeout(10_000).maxBodySize(2_000_000).get()
            val pageHost = DownloadLinks.host(page.location())
            if (!DownloadLinks.belongsTo(pageHost, "pinterest.com") || !URI(page.location()).path.startsWith("/pin/")) {
                return@runCatching null
            }
            val type = page.selectFirst("meta[property=og:type]")?.attr("content").orEmpty()
            // Video Pins often also have an og:image poster.
            if ("video" in type || page.selectFirst("meta[property^=og:video]") != null ||
                page.data().contains("\"video_list\"")) return@runCatching null
            val image = page.selectFirst("meta[property=og:image]")?.attr("content") ?: return@runCatching null
            if (!DownloadLinks.belongsTo(DownloadLinks.host(image), "pinimg.com") || watermark.containsMatchIn(image)) {
                return@runCatching null
            }
            val original = image.replace(Regex("/(?:236|474|564|736)x/"), "/originals/")
            val title = page.selectFirst("meta[property=og:title]")?.attr("content").orEmpty().ifBlank { "Pinterest" }
            DownloadPost(url, title, original, imageUrl = original)
        }.getOrNull()
    }
}
