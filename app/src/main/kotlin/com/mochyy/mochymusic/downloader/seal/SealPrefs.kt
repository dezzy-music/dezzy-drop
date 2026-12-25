// Ported from Seal (github.com/JunkFood02/Seal), GPL-3.0, adapted for Dezzy.
// Seal keeps its settings in MMKV; Dezzy keeps the same keys and defaults in a small SharedPreferences
// file of its own, with an observable copy so Compose screens redraw when a value changes.
package com.mochyy.mochymusic.downloader.seal

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.mutableStateMapOf

// Same key names Seal uses (PreferenceUtil.kt), plus the few Dezzy needs.
object SealKeys {
    const val CONCURRENT = "concurrent_fragments"
    const val EXTRACT_AUDIO = "extract_audio"
    const val THUMBNAIL = "create_thumbnail"
    const val YT_DLP_AUTO_UPDATE = "yt-dlp_update"
    const val DEBUG = "debug"
    const val AUDIO_CONVERT = "audio_convert"
    const val AUDIO_CONVERSION_FORMAT = "audio_convert_format"
    const val AUDIO_FORMAT = "audio_format_preferred"
    const val AUDIO_QUALITY = "audio_quality"
    const val VIDEO_FORMAT = "video_format"
    const val VIDEO_QUALITY = "quality"
    const val FORMAT_SORTING = "format_sorting"
    const val SORTING_FIELDS = "sorting_fields"
    const val SUBDIRECTORY_EXTRACTOR = "sub-directory"
    const val SUBDIRECTORY_PLAYLIST_TITLE = "subdirectory_playlist_title"
    const val PLAYLIST = "playlist"
    const val SUBTITLE = "subtitle"
    const val EMBED_SUBTITLE = "embed_subtitle"
    const val KEEP_SUBTITLE_FILES = "keep_subtitle"
    const val SUBTITLE_LANGUAGE = "sub_lang"
    const val AUTO_SUBTITLE = "auto_subtitle"
    const val CONVERT_SUBTITLE = "convert_subtitle"
    const val AUTO_TRANSLATED_SUBTITLES = "translated_subs"
    const val TEMPLATE_ID = "template_id"
    const val SPONSORBLOCK = "sponsorblock"
    const val SPONSORBLOCK_CATEGORIES = "sponsorblock_categories"
    const val COOKIES = "cookies"
    const val USER_AGENT = "user_agent"
    const val USER_AGENT_STRING = "user_agent_string"
    const val PRIVATE_MODE = "private_mode"
    const val CELLULAR_DOWNLOAD = "cellular_download"
    const val RATE_LIMIT = "rate_limit"
    const val MAX_RATE = "max_rate"
    const val PRIVATE_DIRECTORY = "private_directory"
    const val CROP_ARTWORK = "crop_artwork"
    const val EMBED_THUMBNAIL = "embed_thumbnail"
    const val FORMAT_SELECTION = "format_selection"
    const val VIDEO_CLIP = "video_clip"
    const val PROXY = "proxy"
    const val PROXY_URL = "proxy_url"
    const val OUTPUT_TEMPLATE = "output_template"
    const val DOWNLOAD_ARCHIVE = "download_archive"
    const val EMBED_METADATA = "embed_metadata"
    const val RESTRICT_FILENAMES = "restrict_filenames"
    const val AV1_HARDWARE_ACCELERATED = "av1_hardware_accelerated"
    const val FORCE_IPV4 = "force_ipv4"
    const val MERGE_OUTPUT_MKV = "merge_to_mkv"
    const val USE_CUSTOM_AUDIO_PRESET = "custom_audio_preset"
    const val MERGE_MULTI_AUDIO_STREAM = "multi_audio_stream"
    const val DOWNLOAD_TYPE = "download_type"
    const val YT_DLP_UPDATE_CHANNEL = "yt-dlp_update_channel"
    const val YT_DLP_UPDATE_TIME = "yt-dlp_last_update"
    const val YT_DLP_UPDATE_INTERVAL = "yt-dlp_update_interval"
    const val YT_DLP_VERSION = "yt-dlp_init"

    // Dezzy only
    const val SAVE_TO_LIBRARY = "save_to_library"
    const val SPLIT_CHAPTERS = "split_chapters"
    const val SUGGEST_CLIPBOARD = "clipboard_suggest"
    const val VIDEO_TREE_URI = "video_tree_uri"
    const val AUDIO_TREE_URI = "audio_tree_uri"
    const val HISTORY_MIGRATED = "history_migrated"
}

const val SEAL_NOT_SPECIFIED = 0
const val SEAL_CONVERT_ASS = 1
const val SEAL_CONVERT_LRC = 2
const val SEAL_CONVERT_SRT = 3
const val SEAL_CONVERT_VTT = 4
const val SEAL_OPUS = 1
const val SEAL_M4A = 2
const val SEAL_FORMAT_COMPATIBILITY = 1
const val SEAL_FORMAT_QUALITY = 2
const val SEAL_CONVERT_MP3 = 0
const val SEAL_CONVERT_M4A = 1
const val SEAL_HIGH = 1
const val SEAL_MEDIUM = 2
const val SEAL_LOW = 3
const val SEAL_ULTRA_LOW = 4
const val SEAL_YT_DLP_STABLE = 0
const val SEAL_YT_DLP_NIGHTLY = 1
const val SEAL_TEMPLATE_EXAMPLE = """--no-mtime -S "ext""""
private const val INTERVAL_WEEK = 86_400_000L * 7

// stored by position: new kinds go at the end
enum class SealDownloadType { Audio, Video, Playlist, Command, Thumbnail }

object SealPrefs {
    private const val FILE = "seal_prefs"

    private val strings = mapOf(
        SealKeys.SPONSORBLOCK_CATEGORIES to "default",
        SealKeys.MAX_RATE to "1000",
        SealKeys.SUBTITLE_LANGUAGE to "en.*,.*-orig",
        SealKeys.OUTPUT_TEMPLATE to SealOutput.OUTPUT_TEMPLATE_DEFAULT,
    )
    private val booleans = mapOf(
        SealKeys.FORMAT_SELECTION to false,
        SealKeys.YT_DLP_AUTO_UPDATE to true,
        SealKeys.EMBED_METADATA to true,
        SealKeys.USE_CUSTOM_AUDIO_PRESET to false,
        SealKeys.SAVE_TO_LIBRARY to true,
        SealKeys.SUGGEST_CLIPBOARD to true,
        SealKeys.VIDEO_CLIP to true,
        SealKeys.CELLULAR_DOWNLOAD to false,
    )
    private val ints = mapOf(
        SealKeys.CONCURRENT to 8,
        SealKeys.VIDEO_FORMAT to SEAL_FORMAT_QUALITY,
        SealKeys.YT_DLP_UPDATE_CHANNEL to SEAL_YT_DLP_NIGHTLY,
        SealKeys.DOWNLOAD_TYPE to SealDownloadType.Video.ordinal,
    )
    private val longs = mapOf(SealKeys.YT_DLP_UPDATE_INTERVAL to INTERVAL_WEEK)

    private var sp: SharedPreferences? = null
    private val state = mutableStateMapOf<String, Any>()

    @Synchronized
    fun init(context: Context) {
        if (sp != null) return
        val prefs = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        sp = prefs
        prefs.all.forEach { (key, value) -> if (value != null) state[key] = value }
        // The old downloader's "suggest copied links" switch lives on in the new settings.
        if (!prefs.contains(SealKeys.SUGGEST_CLIPBOARD)) {
            val old = context.applicationContext.getSharedPreferences("link-downloads", Context.MODE_PRIVATE)
            if (old.contains("clipboard")) putBoolean(SealKeys.SUGGEST_CLIPBOARD, old.getBoolean("clipboard", true))
        }
    }

    fun contains(key: String): Boolean = state.containsKey(key)

    fun getString(key: String, default: String = strings[key].orEmpty()): String = state[key] as? String ?: default
    fun getBoolean(key: String, default: Boolean = booleans[key] ?: false): Boolean = state[key] as? Boolean ?: default
    fun getInt(key: String, default: Int = ints[key] ?: 0): Int = state[key] as? Int ?: default
    fun getLong(key: String, default: Long = longs[key] ?: 0L): Long = state[key] as? Long ?: default

    fun putString(key: String, value: String) { state[key] = value; sp?.edit()?.putString(key, value)?.apply() }
    fun putBoolean(key: String, value: Boolean) { state[key] = value; sp?.edit()?.putBoolean(key, value)?.apply() }
    fun putInt(key: String, value: Int) { state[key] = value; sp?.edit()?.putInt(key, value)?.apply() }
    fun putLong(key: String, value: Long) { state[key] = value; sp?.edit()?.putLong(key, value)?.apply() }

    fun remove(key: String) { state.remove(key); sp?.edit()?.remove(key)?.apply() }

    fun getDownloadType(): SealDownloadType =
        SealDownloadType.entries.firstOrNull { it.ordinal == getInt(SealKeys.DOWNLOAD_TYPE) } ?: SealDownloadType.Video

    fun isNetworkAvailableForDownload(context: Context): Boolean =
        getBoolean(SealKeys.CELLULAR_DOWNLOAD) ||
            !(context.getSystemService(android.net.ConnectivityManager::class.java)?.isActiveNetworkMetered ?: false)
}
