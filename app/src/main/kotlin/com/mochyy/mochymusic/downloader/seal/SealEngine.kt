// Ported from Seal (github.com/JunkFood02/Seal), GPL-3.0, adapted for Dezzy.
// The yt-dlp side of Seal's DownloadUtil.kt: starting the engine, reading link info, running a download,
// the stored settings turned into DownloadPreferences, and updating yt-dlp (UpdateUtil.updateYtDlp).
package com.mochyy.mochymusic.downloader.seal

import android.content.Context
import android.media.MediaCodecList
import android.os.Build
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File

enum class SealErrorKind { NoSpace, Private, Network, Archive, Other }

object SealEngine {
    val json = Json { ignoreUnknownKeys = true; isLenient = true; encodeDefaults = true; coerceInputValues = true }

    @Volatile private var initialized = false
    private val initLock = Any()

    fun ensureInit(context: Context) {
        if (initialized) return
        synchronized(initLock) {
            if (initialized) return
            val app = context.applicationContext
            YoutubeDL.init(app)
            FFmpeg.init(app)
            initialized = true
        }
    }

    /** Starts yt-dlp's slow first-time setup so the first link is fast. */
    suspend fun warmUp(context: Context) = withContext(Dispatchers.IO) { runCatching { ensureInit(context) } }

    // ---- private files (cookies are never logged and never leave filesDir)

    fun env(context: Context): SealEnv = object : SealEnv {
        private val root = SealStore.root(context)
        override val cookiesPath: String get() = File(root, "cookies.txt").absolutePath
        override val archivePath: String get() = File(root, "archive.txt").absolutePath
        override fun readArchive(): String = runCatching { File(archivePath).takeIf { it.isFile }?.readText() }.getOrNull().orEmpty()
        override fun writeConfig(suffix: String, content: String): String {
            val dir = File(root, "config").also { it.mkdirs() }
            val name = suffix.filter { it.isLetterOrDigit() || it == '_' || it == '-' }.take(60).ifEmpty { "config" }
            return File(dir, "$name.txt").also { it.writeText(content) }.absolutePath
        }
    }

    fun cookiesFile(context: Context) = File(SealStore.root(context), "cookies.txt")

    fun hasCookies(context: Context): Boolean = cookiesFile(context).let { it.isFile && it.length() > 0 }

    fun clearCookies(context: Context) {
        cookiesFile(context).delete()
    }

    // ---- stored settings -> the options of one download (Seal: DownloadPreferences.createFromPreferences)

    fun preferences(context: Context): DownloadPreferences = with(SealPrefs) {
        init(context)
        DownloadPreferences(
            extractAudio = getBoolean(SealKeys.EXTRACT_AUDIO),
            createThumbnail = getBoolean(SealKeys.THUMBNAIL),
            downloadPlaylist = getBoolean(SealKeys.PLAYLIST),
            subdirectoryExtractor = getBoolean(SealKeys.SUBDIRECTORY_EXTRACTOR),
            subdirectoryPlaylistTitle = getBoolean(SealKeys.SUBDIRECTORY_PLAYLIST_TITLE),
            downloadSubtitle = getBoolean(SealKeys.SUBTITLE),
            embedSubtitle = getBoolean(SealKeys.EMBED_SUBTITLE),
            keepSubtitle = getBoolean(SealKeys.KEEP_SUBTITLE_FILES),
            subtitleLanguage = getString(SealKeys.SUBTITLE_LANGUAGE),
            autoSubtitle = getBoolean(SealKeys.AUTO_SUBTITLE),
            autoTranslatedSubtitles = getBoolean(SealKeys.AUTO_TRANSLATED_SUBTITLES),
            convertSubtitle = getInt(SealKeys.CONVERT_SUBTITLE),
            concurrentFragments = getInt(SealKeys.CONCURRENT),
            sponsorBlock = getBoolean(SealKeys.SPONSORBLOCK),
            sponsorBlockCategory = getString(SealKeys.SPONSORBLOCK_CATEGORIES),
            cookies = getBoolean(SealKeys.COOKIES) && hasCookies(context),
            useCustomAudioPreset = getBoolean(SealKeys.USE_CUSTOM_AUDIO_PRESET),
            audioFormat = getInt(SealKeys.AUDIO_FORMAT),
            audioQuality = getInt(SealKeys.AUDIO_QUALITY),
            convertAudio = getBoolean(SealKeys.AUDIO_CONVERT),
            formatSorting = getBoolean(SealKeys.FORMAT_SORTING),
            sortingFields = getString(SealKeys.SORTING_FIELDS),
            audioConvertFormat = getInt(SealKeys.AUDIO_CONVERSION_FORMAT),
            videoFormat = getInt(SealKeys.VIDEO_FORMAT),
            formatIdString = "",
            videoResolution = getInt(SealKeys.VIDEO_QUALITY),
            privateMode = getBoolean(SealKeys.PRIVATE_MODE),
            rateLimit = getBoolean(SealKeys.RATE_LIMIT),
            maxDownloadRate = getString(SealKeys.MAX_RATE),
            privateDirectory = getBoolean(SealKeys.PRIVATE_DIRECTORY),
            cropArtwork = getBoolean(SealKeys.CROP_ARTWORK),
            embedThumbnail = getBoolean(SealKeys.EMBED_THUMBNAIL),
            videoClips = emptyList(),
            splitByChapter = getBoolean(SealKeys.SPLIT_CHAPTERS),
            debug = getBoolean(SealKeys.DEBUG),
            proxy = getBoolean(SealKeys.PROXY),
            proxyUrl = getString(SealKeys.PROXY_URL),
            newTitle = "",
            userAgentString = if (getBoolean(SealKeys.USER_AGENT)) getString(SealKeys.USER_AGENT_STRING) else "",
            outputTemplate = getString(SealKeys.OUTPUT_TEMPLATE),
            useDownloadArchive = getBoolean(SealKeys.DOWNLOAD_ARCHIVE),
            embedMetadata = getBoolean(SealKeys.EMBED_METADATA),
            restrictFilenames = getBoolean(SealKeys.RESTRICT_FILENAMES),
            supportAv1HardwareDecoding = av1HardwareDecoding(),
            forceIpv4 = getBoolean(SealKeys.FORCE_IPV4),
            mergeAudioStream = getBoolean(SealKeys.MERGE_MULTI_AUDIO_STREAM),
            mergeToMkv = getBoolean(SealKeys.MERGE_OUTPUT_MKV),
            saveToLibrary = getBoolean(SealKeys.SAVE_TO_LIBRARY),
            videoTreeUri = getString(SealKeys.VIDEO_TREE_URI, ""),
            audioTreeUri = getString(SealKeys.AUDIO_TREE_URI, ""),
        )
    }

    /** Seal: isAv1HardwareAcceleratedSupported. Asked once, then remembered. */
    fun av1HardwareDecoding(): Boolean {
        if (SealPrefs.contains(SealKeys.AV1_HARDWARE_ACCELERATED)) return SealPrefs.getBoolean(SealKeys.AV1_HARDWARE_ACCELERATED)
        val supported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && runCatching {
            MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.any {
                !it.isEncoder && it.supportedTypes.any { type -> type.equals("video/av01", ignoreCase = true) } &&
                    it.isHardwareAccelerated
            }
        }.getOrDefault(false)
        SealPrefs.putBoolean(SealKeys.AV1_HARDWARE_ACCELERATED, supported)
        return supported
    }

    // ---- running yt-dlp

    private fun request(urls: List<String>, args: SealArgs): YoutubeDLRequest =
        YoutubeDLRequest(urls).addCommands(args.flat())

    /** Runs yt-dlp with these arguments; stops it when the coroutine is cancelled. Returns stdout. */
    suspend fun execute(
        context: Context,
        urls: List<String>,
        args: SealArgs,
        processId: String,
        progress: ((Float, Long, String) -> Unit)? = null,
    ): String = coroutineScope {
        val job = async(Dispatchers.IO) {
            ensureInit(context)
            YoutubeDL.execute(request(urls, args), processId, progress).out
        }
        try {
            job.await()
        } finally {
            if (!job.isCompleted) withContext(NonCancellable + Dispatchers.IO) {
                while (!job.isCompleted && !YoutubeDL.destroyProcessById(processId)) delay(100)
            }
        }
    }

    fun cancelProcess(processId: String) {
        runCatching { YoutubeDL.destroyProcessById(processId) }
    }

    /** Seal: getPlaylistOrVideoInfo. A playlist comes back as [PlaylistResult], a single video as [VideoInfo]. */
    suspend fun fetchPlaylistOrVideo(context: Context, url: String, prefs: DownloadPreferences, processId: String): YoutubeDLInfo {
        val out = execute(context, listOf(url), SealOptions.playlistInfoArgs(prefs, env(context)), processId)
        return parseInfo(out)
    }

    /** Seal: fetchVideoInfoFromUrl. */
    suspend fun fetchVideo(
        context: Context,
        url: String,
        playlistIndex: Int?,
        prefs: DownloadPreferences,
        processId: String,
    ): VideoInfo {
        val out = execute(context, listOf(url), SealOptions.videoInfoArgs(playlistIndex, prefs, env(context)), processId)
        return parseInfo(out) as? VideoInfo ?: error("No video information")
    }

    fun parseInfo(out: String): YoutubeDLInfo {
        // yt-dlp can print warnings before the JSON; take the first line that starts like an object.
        val text = out.lineSequence().firstOrNull { it.trimStart().startsWith("{") } ?: out
        val root: JsonObject = json.parseToJsonElement(text).jsonObject
        return if (root["_type"]?.jsonPrimitive?.contentOrNull == "playlist") {
            json.decodeFromJsonElement(PlaylistResult.serializer(), root)
        } else {
            json.decodeFromJsonElement(VideoInfo.serializer(), root)
        }
    }

    // ---- updating yt-dlp (Seal: UpdateUtil.updateYtDlp)

    fun version(context: Context): String = runCatching { YoutubeDL.versionName(context.applicationContext) }.getOrNull().orEmpty()

    /** Returns the version after the update; throws if there is no connection. */
    suspend fun update(context: Context): String = withContext(Dispatchers.IO) {
        val app = context.applicationContext
        ensureInit(app)
        val channel = if (SealPrefs.getInt(SealKeys.YT_DLP_UPDATE_CHANNEL) == SEAL_YT_DLP_STABLE) {
            YoutubeDL.UpdateChannel.STABLE
        } else {
            YoutubeDL.UpdateChannel.NIGHTLY
        }
        YoutubeDL.updateYoutubeDL(app, channel)
        SealPrefs.putLong(SealKeys.YT_DLP_UPDATE_TIME, System.currentTimeMillis())
        version(app).also { SealPrefs.putString(SealKeys.YT_DLP_VERSION, it) }
    }

    /** Update in the background when the last update is older than the chosen interval. */
    suspend fun autoUpdate(context: Context) {
        if (!SealPrefs.getBoolean(SealKeys.YT_DLP_AUTO_UPDATE)) return
        if (!SealPrefs.isNetworkAvailableForDownload(context)) return
        val last = SealPrefs.getLong(SealKeys.YT_DLP_UPDATE_TIME)
        if (System.currentTimeMillis() - last < SealPrefs.getLong(SealKeys.YT_DLP_UPDATE_INTERVAL)) return
        try {
            update(context)
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
        }
    }

    // ---- helpers

    fun classify(error: Throwable): SealErrorKind {
        if (error is SealArchiveException) return SealErrorKind.Archive
        val message = error.message.orEmpty().lowercase()
        return when {
            "no space" in message || "enospc" in message -> SealErrorKind.NoSpace
            "private" in message || "login" in message || "sign in" in message -> SealErrorKind.Private
            "network" in message || "timed out" in message || "unable to download" in message ||
                "unreachable" in message || "connection" in message -> SealErrorKind.Network
            else -> SealErrorKind.Other
        }
    }

    private val clean = Regex("""(?:no|without|non)[-_ ]?watermark(?:ed)?|watermark[-_ ]?free""", RegexOption.IGNORE_CASE)
    private val watermark = Regex("""watermark|download_addr""", RegexOption.IGNORE_CASE)

    /** Formats that carry a site's watermark are hidden from the exact-format list (kept from the old downloader). */
    fun isMarked(format: Format): Boolean = listOf(format.formatId, format.formatNote, format.format, format.url)
        .any { watermark.containsMatchIn(clean.replace(it.orEmpty(), "")) }
}
