// Ported from Seal (github.com/JunkFood02/Seal), GPL-3.0, adapted for Dezzy.
// Improvements marked "Seal Plus" are adapted from Seal Plus (github.com/MaheshTechnicals/Sealplus), GPL-3.0.
// The option builder of Seal's DownloadUtil.kt, kept free of Android classes so it can be unit tested.
// It produces yt-dlp arguments; SealEngine hands them to the yt-dlp library.
package com.mochyy.mochymusic.downloader.seal

import kotlinx.serialization.Serializable
import java.util.Locale

object SealOutput {
    const val BASENAME = "%(title).200B"
    const val EXTENSION = ".%(ext)s"
    private const val ID = "[%(id)s]"
    private const val CLIP_TIMESTAMP = "%(section_start)d-%(section_end)d"
    const val OUTPUT_TEMPLATE_DEFAULT = BASENAME + EXTENSION
    const val OUTPUT_TEMPLATE_ID = "$BASENAME $ID$EXTENSION"
    const val OUTPUT_TEMPLATE_CLIPS = "$BASENAME [$CLIP_TIMESTAMP]$EXTENSION"
    const val OUTPUT_TEMPLATE_CHAPTERS = "chapter:$BASENAME/%(section_number)d - %(section_title).200B$EXTENSION"
    const val OUTPUT_TEMPLATE_SPLIT = "$BASENAME/$OUTPUT_TEMPLATE_DEFAULT"
    const val PLAYLIST_TITLE_SUBDIRECTORY_PREFIX = "%(playlist)s/"
    const val CROP_ARTWORK_COMMAND =
        """--ppa "ffmpeg: -c:v mjpeg -vf crop=\"'if(gt(ih,iw),iw,ih)':'if(gt(iw,ih),ih,iw)'\"""""
}

/** What the builder needs from the device: private file locations. Faked in tests. */
interface SealEnv {
    val cookiesPath: String
    val archivePath: String
    fun readArchive(): String
    /** Writes [content] to a private config file and returns its path. */
    fun writeConfig(suffix: String, content: String): String
}

/** Ordered yt-dlp arguments, each entry one flag with its values. */
class SealArgs {
    private val entries = mutableListOf<List<String>>()

    fun add(key: String, vararg values: Any): SealArgs = apply { entries += listOf(key) + values.map { it.toString() } }

    fun has(key: String) = entries.any { it.first() == key }
    fun values(key: String): List<String> = entries.filter { it.first() == key }.map { it.getOrElse(1) { "" } }
    fun entries(): List<List<String>> = entries
    fun flat(): List<String> = entries.flatten()
}

class SealArchiveException : Exception("Already in the download archive")

@Serializable
data class DownloadPreferences(
    val extractAudio: Boolean,
    val createThumbnail: Boolean,
    val downloadPlaylist: Boolean,
    val subdirectoryExtractor: Boolean,
    val subdirectoryPlaylistTitle: Boolean,
    val downloadSubtitle: Boolean,
    val embedSubtitle: Boolean,
    val keepSubtitle: Boolean,
    val subtitleLanguage: String,
    val autoSubtitle: Boolean,
    val autoTranslatedSubtitles: Boolean,
    val convertSubtitle: Int,
    val concurrentFragments: Int,
    val sponsorBlock: Boolean,
    val sponsorBlockCategory: String,
    val cookies: Boolean,
    val useCustomAudioPreset: Boolean,
    val audioFormat: Int,
    val audioQuality: Int,
    val convertAudio: Boolean,
    val formatSorting: Boolean,
    val sortingFields: String,
    val audioConvertFormat: Int,
    val videoFormat: Int,
    val formatIdString: String,
    val videoResolution: Int,
    val privateMode: Boolean,
    val rateLimit: Boolean,
    val maxDownloadRate: String,
    val privateDirectory: Boolean,
    val cropArtwork: Boolean,
    val embedThumbnail: Boolean,
    val videoClips: List<VideoClip>,
    val splitByChapter: Boolean,
    val debug: Boolean,
    val proxy: Boolean,
    val proxyUrl: String,
    val newTitle: String,
    val userAgentString: String,
    val outputTemplate: String,
    val useDownloadArchive: Boolean,
    val embedMetadata: Boolean,
    val restrictFilenames: Boolean,
    val supportAv1HardwareDecoding: Boolean,
    val forceIpv4: Boolean,
    val mergeAudioStream: Boolean,
    val mergeToMkv: Boolean,
    // Dezzy: "Guardar en mi Biblioteca" for audio, and the optional folders picked with the system picker
    val saveToLibrary: Boolean = true,
    val videoTreeUri: String = "",
    val audioTreeUri: String = "",
) {
    companion object {
        val EMPTY = DownloadPreferences(
            extractAudio = false, createThumbnail = false, downloadPlaylist = false,
            subdirectoryExtractor = false, subdirectoryPlaylistTitle = false, downloadSubtitle = false,
            embedSubtitle = false, keepSubtitle = false, subtitleLanguage = "", autoSubtitle = false,
            autoTranslatedSubtitles = false, convertSubtitle = 0, concurrentFragments = 0, sponsorBlock = false,
            sponsorBlockCategory = "", cookies = false, useCustomAudioPreset = false, audioFormat = 0,
            audioQuality = 0, convertAudio = false, formatSorting = false, sortingFields = "",
            audioConvertFormat = 0, videoFormat = 0, formatIdString = "", videoResolution = 0, privateMode = false,
            rateLimit = false, maxDownloadRate = "", privateDirectory = false, cropArtwork = false,
            embedThumbnail = false, videoClips = emptyList(), splitByChapter = false, debug = false,
            proxy = false, proxyUrl = "", newTitle = "", userAgentString = "", outputTemplate = "",
            useDownloadArchive = false, embedMetadata = false, restrictFilenames = false,
            supportAv1HardwareDecoding = false, forceIpv4 = false, mergeAudioStream = false, mergeToMkv = false,
        )
    }
}

fun connectWithDelimiter(vararg strings: String?, delimiter: String): String =
    strings.toList().filter { !it.isNullOrBlank() }.joinToString(separator = delimiter) { it.toString() }

fun String.isNumberInRange(start: Int, end: Int): Boolean =
    isNotEmpty() && all { it.isDigit() } && length < 10 && toInt() in start..end

fun String?.toHttpsUrl(): String =
    this?.run { if (startsWith("http:")) replaceFirst("http", "https") else this } ?: ""

object SealOptions {
    const val BASENAME = SealOutput.BASENAME

    fun SealArgs.enableCookies(env: SealEnv, userAgent: String): SealArgs = apply {
        add("--cookies", env.cookiesPath)
        if (userAgent.isNotEmpty()) add("--add-header", "User-Agent:$userAgent")
    }

    // ---- format sorting (Seal: toVideoFormatSorter / toAudioFormatSorter / toFormatSorter)

    private fun DownloadPreferences.toAudioFormatSorter(): String {
        if (!useCustomAudioPreset) return ""
        val format = when (audioFormat) {
            SEAL_M4A -> "acodec:aac"
            SEAL_OPUS -> "acodec:opus"
            else -> ""
        }
        val quality = when (audioQuality) {
            SEAL_HIGH -> "abr~192"
            SEAL_MEDIUM -> "abr~128"
            SEAL_LOW -> "abr~64"
            else -> ""
        }
        return connectWithDelimiter(format, quality, delimiter = ",")
    }

    private fun DownloadPreferences.toVideoFormatSorter(): String {
        val format = when (videoFormat) {
            SEAL_FORMAT_COMPATIBILITY -> "proto,vcodec:h264,ext"
            SEAL_FORMAT_QUALITY -> if (supportAv1HardwareDecoding) "vcodec:av01" else "vcodec:vp9.2"
            else -> ""
        }
        val res = when (videoResolution) {
            1 -> "res:2160"
            2 -> "res:1440"
            3 -> "res:1080"
            4 -> "res:720"
            5 -> "res:480"
            6 -> "res:360"
            7 -> "+res"
            else -> ""
        }
        return if (videoFormat == SEAL_FORMAT_COMPATIBILITY) connectWithDelimiter(format, res, delimiter = ",")
        else connectWithDelimiter(res, format, delimiter = ",")
    }

    fun DownloadPreferences.toFormatSorter(): String =
        connectWithDelimiter(toVideoFormatSorter(), toAudioFormatSorter(), delimiter = ",")

    private fun SealArgs.applyFormatSorter(preferences: DownloadPreferences, sorter: String) {
        if (preferences.formatSorting && preferences.sortingFields.isNotEmpty()) add("-S", preferences.sortingFields)
        else if (sorter.isNotEmpty()) add("-S", sorter)
    }

    // ---- info requests

    /** Playlist or single video, flat. Seal: getPlaylistOrVideoInfo */
    fun playlistInfoArgs(prefs: DownloadPreferences, env: SealEnv): SealArgs = SealArgs().apply {
        add("--flat-playlist")
        add("--dump-single-json")
        add("-o", BASENAME)
        add("-R", "3")
        add("--socket-timeout", "15")
        with(prefs) {
            if (extractAudio) add("-x")
            applyFormatSorter(this, toFormatSorter())
            if (proxy) add("--proxy", proxyUrl)
            if (forceIpv4) add("-4")
            if (cookies) enableCookies(env, userAgentString)
            if (restrictFilenames) add("--restrict-filenames")
        }
    }

    /** One video with all its formats. Seal: fetchVideoInfoFromUrl */
    fun videoInfoArgs(playlistIndex: Int?, prefs: DownloadPreferences, env: SealEnv): SealArgs = SealArgs().apply {
        with(prefs) {
            add("-o", BASENAME)
            if (restrictFilenames) add("--restrict-filenames")
            if (extractAudio) add("-x")
            applyFormatSorter(this, toFormatSorter())
            if (cookies) enableCookies(env, userAgentString)
            if (proxy) add("--proxy", proxyUrl)
            if (forceIpv4) add("-4")
            if (autoSubtitle) {
                add("--write-auto-subs")
                if (!autoTranslatedSubtitles) add("--extractor-args", "youtube:skip=translated_subs")
            }
            if (playlistIndex != null) {
                add("--playlist-items", playlistIndex)
                add("--dump-json")
            } else {
                add("--dump-single-json")
            }
            add("-R", "3")
            add("--no-playlist")
            add("--socket-timeout", "15")
        }
    }

    // ---- download requests

    /**
     * Seal Plus: a missing or "none" codec at the top used to turn real videos into audio files.
     * Only links whose every format is sound are treated as audio.
     */
    private fun VideoInfo.hasOnlyAudio(): Boolean = vcodec == "none" && formats.orEmpty().all { it.vcodec == "none" }

    /** Seal Plus: short cuts in the connection no longer end the download. */
    private fun SealArgs.addRetries() {
        add("--retries", "10")
        add("--fragment-retries", "10")
        add("--extractor-retries", "3")
        add("--file-access-retries", "3")
        add("--retry-sleep", "exp=1:20")
        add("--retry-sleep", "fragment:exp=1:20")
    }

    private fun SealArgs.addSubtitleConversion(convertSubtitle: Int) {
        when (convertSubtitle) {
            SEAL_CONVERT_ASS -> add("--convert-subs", "ass")
            SEAL_CONVERT_SRT -> add("--convert-subs", "srt")
            SEAL_CONVERT_VTT -> add("--convert-subs", "vtt")
            SEAL_CONVERT_LRC -> add("--convert-subs", "lrc")
        }
    }

    private fun SealArgs.addOptionsForVideoDownloads(prefs: DownloadPreferences) {
        with(prefs) {
            add("--add-metadata")
            add("--no-embed-info-json")
            if (formatIdString.isNotEmpty()) {
                add("-f", formatIdString)
                if (mergeAudioStream) add("--audio-multistreams")
            } else {
                applyFormatSorter(prefs, prefs.toFormatSorter())
            }
            if (downloadSubtitle) {
                if (autoSubtitle) {
                    add("--write-auto-subs")
                    if (!autoTranslatedSubtitles) add("--extractor-args", "youtube:skip=translated_subs")
                }
                subtitleLanguage.takeIf { it.isNotEmpty() }?.let { add("--sub-langs", it) }
                if (embedSubtitle) {
                    add("--embed-subs")
                    if (keepSubtitle) add("--write-subs")
                } else {
                    add("--write-subs")
                }
                addSubtitleConversion(convertSubtitle)
            }
            if (mergeToMkv) {
                add("--remux-video", "mkv")
                add("--merge-output-format", "mkv")
            }
            if (embedThumbnail) add("--embed-thumbnail")
            if (videoClips.isEmpty()) add("--embed-chapters")
        }
    }

    private fun SealArgs.addOptionsForAudioDownloads(
        id: String,
        prefs: DownloadPreferences,
        playlistUrl: String,
        env: SealEnv,
    ) {
        with(prefs) {
            add("-x")
            if (downloadSubtitle) {
                add("--write-subs")
                if (autoSubtitle) {
                    add("--write-auto-subs")
                    if (!autoTranslatedSubtitles) add("--extractor-args", "youtube:skip=translated_subs")
                }
                subtitleLanguage.takeIf { it.isNotEmpty() }?.let { add("--sub-langs", it) }
                addSubtitleConversion(convertSubtitle)
            }
            if (formatIdString.isNotEmpty()) {
                add("-f", formatIdString)
                if (mergeAudioStream) add("--audio-multistreams")
            } else if (convertAudio) {
                when (audioConvertFormat) {
                    SEAL_CONVERT_MP3 -> add("--audio-format", "mp3")
                    SEAL_CONVERT_M4A -> add("--audio-format", "m4a")
                }
            } else {
                applyFormatSorter(prefs, prefs.toAudioFormatSorter())
            }
            if (embedMetadata) {
                add("--embed-metadata")
                add("--embed-thumbnail")
                add("--convert-thumbnails", "jpg")
                if (cropArtwork) {
                    add("--config", env.writeConfig(id, SealOutput.CROP_ARTWORK_COMMAND))
                }
            }
            if (!embedMetadata && embedThumbnail) {
                add("--embed-thumbnail")
                add("--convert-thumbnails", "jpg")
            }
            add("--parse-metadata", "%(release_year,upload_date)s:%(meta_date)s")
            if (playlistUrl.isNotEmpty()) {
                add("--parse-metadata", "%(album,playlist,title)s:%(meta_album)s")
                add("--parse-metadata", "%(track_number,playlist_index)d:%(meta_track)s")
            } else {
                add("--parse-metadata", "%(album,title)s:%(meta_album)s")
            }
        }
    }

    /**
     * Seal: downloadVideo. Differences for Dezzy: everything is written into [workDir] (a private folder);
     * the files are published to Movies/Music afterwards. [subdirectoryKey] is the extractor name used for
     * "Carpeta aparte".
     */
    fun downloadArgs(
        videoInfo: VideoInfo,
        playlistUrl: String,
        playlistItem: Int,
        prefs: DownloadPreferences,
        env: SealEnv,
        workDir: String,
        tempDir: String,
    ): SealArgs {
        val args = SealArgs()
        val outputBuilder = StringBuilder()
        with(prefs) {
            args.add("--no-mtime")
            args.addRetries()
            if (cookies) args.enableCookies(env, userAgentString)
            if (restrictFilenames) args.add("--restrict-filenames")
            if (proxy) args.add("--proxy", proxyUrl)
            if (forceIpv4) args.add("-4")
            if (debug) args.add("-v")
            if (useDownloadArchive) {
                // Seal Plus: compare whole lines, an id can be the start of another one
                val saved = "${videoInfo.extractor} ${videoInfo.id}"
                if (env.readArchive().lineSequence().any { it.trimEnd() == saved }) throw SealArchiveException()
                args.add("--download-archive", env.archivePath)
            }
            if (rateLimit && maxDownloadRate.isNumberInRange(1, 1000000)) args.add("-r", "${maxDownloadRate}K")

            if (playlistItem != 0 && downloadPlaylist) {
                args.add("--playlist-items", playlistItem)
                if (subdirectoryPlaylistTitle && !videoInfo.playlist.isNullOrEmpty()) {
                    outputBuilder.append(SealOutput.PLAYLIST_TITLE_SUBDIRECTORY_PREFIX)
                }
            } else {
                args.add("--no-playlist")
            }

            if (concurrentFragments > 1) args.add("--concurrent-fragments", concurrentFragments)

            if (extractAudio || videoInfo.hasOnlyAudio()) {
                args.addOptionsForAudioDownloads(videoInfo.id, prefs, playlistUrl, env)
            } else {
                args.addOptionsForVideoDownloads(prefs)
            }
            if (sponsorBlock) args.add("--sponsorblock-remove", sponsorBlockCategory)
            if (createThumbnail) {
                args.add("--write-thumbnail")
                args.add("--convert-thumbnails", "png")
            }
            if (subdirectoryExtractor) {
                val site = videoInfo.extractorKey.filter { it.isLetterOrDigit() || it == '_' || it == '-' }
                if (site.isNotEmpty()) outputBuilder.append("$site/")
            }

            args.add("-P", workDir)
            args.add("-P", "temp:$tempDir")

            videoClips.forEach { args.add("--download-sections", "*%d-%d".format(Locale.US, it.start, it.end)) }
            if (newTitle.isNotEmpty()) args.add("--replace-in-metadata", "title", ".+", newTitle)

            if (splitByChapter) {
                args.add("-o", SealOutput.OUTPUT_TEMPLATE_CHAPTERS)
                args.add("--split-chapters")
            }
            val output = when {
                splitByChapter -> SealOutput.OUTPUT_TEMPLATE_SPLIT
                videoClips.isEmpty() -> outputTemplate.ifEmpty { SealOutput.OUTPUT_TEMPLATE_DEFAULT }
                else -> SealOutput.OUTPUT_TEMPLATE_CLIPS
            }
            args.add("-o", outputBuilder.append(output).toString())
        }
        return args
    }

    /** Seal: executeCustomCommandTask. The user's text goes only through a config file, never as arguments. */
    fun commandArgs(
        template: CommandTemplate,
        prefs: DownloadPreferences,
        env: SealEnv,
        workDir: String,
        tempDir: String,
    ): SealArgs = SealArgs().apply {
        with(prefs) {
            add("-P", workDir)
            add("-P", "temp:$tempDir")
            add("--newline")
            if (useDownloadArchive) add("--download-archive", env.archivePath)
            if (restrictFilenames) add("--restrict-filenames")
            add("--config-locations", env.writeConfig("template", template.template))
            if (cookies) enableCookies(env, userAgentString)
        }
    }

    /** Link text of a command task: several links may be separated by spaces or lines. */
    fun splitUrls(text: String): List<String> =
        text.split(Regex("[\n ]")).filter { it.isNotBlank() && SealUrls.isWebUrl(it) }
}

object SealUrls {
    private val pattern = Regex("""https?://[^\s<>"']+""", RegexOption.IGNORE_CASE)

    fun isWebUrl(text: String): Boolean {
        val uri = runCatching { java.net.URI(text.trim()) }.getOrNull() ?: return false
        return uri.scheme?.lowercase() in setOf("http", "https") && !uri.host.isNullOrBlank() && text.length <= 2000
    }

    fun findAll(text: String): List<String> =
        pattern.findAll(text).map { it.value.trimEnd('.', ',', ')', ']', '}') }.filter(::isWebUrl).toList()

    fun first(text: String): String? = findAll(text).firstOrNull()

    fun host(url: String): String = runCatching { java.net.URI(url).host?.lowercase().orEmpty() }.getOrDefault("")
}
