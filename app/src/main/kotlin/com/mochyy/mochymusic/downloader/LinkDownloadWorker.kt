package com.mochyy.mochymusic.downloader

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.ContentValues
import android.content.Context
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.core.app.NotificationCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.importer.importLocalAudio
import com.mochyy.mochymusic.video.data.local.entity.DownloadItemStatus
import com.mochyy.mochymusic.video.data.video.downloader.request.DownloadRequest
import com.mochyy.mochymusic.video.data.video.downloader.tags.DownloadKind
import com.mochyy.mochymusic.video.data.video.downloader.tags.DownloadTags
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.runInterruptible
import com.mochyy.mochymusic.video.data.video.storage.DownloadFiles
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URI

internal const val DownloadWorkTag = "link-download"
private const val NotificationChannelId = "link-download"

internal data class LinkDownloadRecord(val title: String, val kind: DownloadMode, val target: String)

internal fun linkDownloadPrefs(context: Context) = context.getSharedPreferences("link-downloads", Context.MODE_PRIVATE)

internal fun linkDownloadRecords(context: Context): List<LinkDownloadRecord> =
    linkDownloadPrefs(context).all.filterKeys { it.startsWith("saved:") }.values.mapNotNull { entry ->
        runCatching {
            val json = JSONObject(entry as String)
            json.optLong("time") to LinkDownloadRecord(
                json.getString("title"), DownloadMode.valueOf(json.getString("kind")), json.getString("target"),
            )
        }.getOrNull()
    }.sortedByDescending { it.first }.map { it.second }

internal fun enqueueLinkDownloads(
    context: Context,
    posts: List<Pair<DownloadPost, DownloadFormat?>>,
    mode: DownloadMode,
    saveAsSong: Boolean,
) {
    val work = WorkManager.getInstance(context)
    val requests = posts.map { (post, format) ->
        OneTimeWorkRequestBuilder<LinkDownloadWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .addTag(DownloadWorkTag)
            .setInputData(workDataOf(
                "url" to post.url, "title" to post.title.take(256), "thumbnail" to post.thumbnail?.take(1024),
                "youtube" to post.youtubeId, "image" to post.imageUrl, "selector" to format?.selector,
                "height" to (format?.height ?: 0), "itag" to (format?.flowItag ?: 0),
                "audio" to post.audioSelector, "m4a" to post.m4aSelector, "playlist_index" to (post.playlistIndex ?: 0),
                "channel" to post.channelName?.take(256), "channel_id" to post.channelId?.take(128), "duration" to post.duration,
                "mode" to (if (post.imageUrl != null) DownloadMode.IMAGE else mode).name,
                "song" to saveAsSong,
            ))
            .build()
    }
    if (requests.isEmpty()) return
    // A failed post must not prevent the remaining selections from starting.
    requests.forEach(work::enqueue)
}

internal fun enqueueExtractorUpdate(context: Context) {
    WorkManager.getInstance(context).enqueueUniqueWork(
        "link-downloader-update", ExistingWorkPolicy.KEEP,
        OneTimeWorkRequestBuilder<LinkExtractorUpdateWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build(),
    )
}

class LinkExtractorUpdateWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val prefs = linkDownloadPrefs(applicationContext)
        val now = System.currentTimeMillis()
        if (now - prefs.getLong("updated", 0) < 7L * 24 * 60 * 60 * 1000) return@withContext Result.success()
        runCatching {
            com.yausername.youtubedl_android.YoutubeDL.init(applicationContext)
            com.yausername.youtubedl_android.YoutubeDL.updateYoutubeDL(applicationContext)
            prefs.edit().putLong("updated", now).apply()
        }
        Result.success()
    }
}

class LinkDownloadWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    private val context = applicationContext
    private val manager = context.getSystemService(NotificationManager::class.java)
    private val title = inputData.getString("title").orEmpty()
    private val dir = File(context.filesDir, "link_download/$id")
    private val downloadMode = inputData.getString("mode")?.let(DownloadMode::valueOf) ?: DownloadMode.VIDEO

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val url = inputData.getString("url") ?: return@withContext Result.failure()
        if (DownloadLinks.host(url).isBlank()) return@withContext Result.failure()
        val prefs = linkDownloadPrefs(context)
        if (prefs.contains("saved:$id")) return@withContext Result.success()
        try {
            try {
                setForeground(foreground(0))
                promoted = true
            } catch (_: IllegalStateException) {
                // A job resumed in the background can run without foreground promotion.
            }
            val target = transfer(url)
            val record = JSONObject().put("title", title).put("kind", downloadMode.name)
                .put("target", target).put("time", System.currentTimeMillis())
            prefs.edit().putString("saved:$id", record.toString()).remove("flow:$id").apply()
            dir.deleteRecursively()
            Result.success()
        } catch (cancel: CancellationException) {
            withContext(NonCancellable + Dispatchers.IO) {
                val work = runCatching {
                    WorkManager.getInstance(context).getWorkInfoById(id).get(3, java.util.concurrent.TimeUnit.SECONDS)
                }.getOrNull()
                if (work?.state == androidx.work.WorkInfo.State.CANCELLED) {
                    val flowId = inputData.getString("youtube")
                    if (flowId != null && prefs.getString("flow:$id", null) == "owned") {
                        downloadDependencies(context).flowController().cancel(flowId)
                    }
                    prefs.edit().remove("flow:$id").apply()
                    dir.deleteRecursively()
                }
            }
            throw cancel
        } catch (error: Exception) {
            val message = error.message.orEmpty().lowercase()
            val errorText = when {
                "no space" in message || "enospc" in message -> R.string.link_download_no_space
                "private" in message || "login" in message || "sign in" in message -> R.string.link_download_private
                "network" in message || "timed out" in message || "unable to download webpage" in message -> {
                    if (runAttemptCount < 3) return@withContext Result.retry()
                    R.string.link_download_network
                }
                else -> R.string.link_download_unsupported
            }
            dir.deleteRecursively()
            Result.failure(workDataOf("error" to errorText, "title" to title))
        }
    }

    private suspend fun transfer(url: String): String {
        val youtubeId = inputData.getString("youtube")
        dir.mkdirs()
        if (youtubeId != null) {
            val completed = transferThroughFlow(youtubeId)
            if (completed != null && DownloadFiles.exists(context, completed)) {
                if (downloadMode == DownloadMode.VIDEO) return "youtube:$youtubeId"
                return saveAudio(convertFlowAudio(context, completed, dir, downloadMode))
            }
        }
        if (downloadMode == DownloadMode.IMAGE) {
            val image = requireNotNull(inputData.getString("image"))
            val mime = downloadPin(image, File(dir, "image"))
            return publishDownload(context, File(dir, "image"), title, mime).toString()
        }
        val selected = inputData.getString("selector")
        val fallback = if (youtubeId != null) LinkExtractor.inspectExternal(context, url).firstOrNull() else null
        val height = inputData.getInt("height", 0)
        val audio = downloadMode != DownloadMode.VIDEO
        val selector = if (downloadMode == DownloadMode.M4A) {
            fallback?.m4aSelector ?: inputData.getString("m4a") ?: fallback?.audioSelector ?: inputData.getString("audio")
        } else if (audio) {
            fallback?.audioSelector ?: inputData.getString("audio")
        } else if (youtubeId == null) {
            selected
        } else {
            fallback?.formats?.let { formats ->
                formats.firstOrNull { height == 0 || it.height <= height }?.selector
            }
        }
        val request = LinkExtractor.request(url)
        val playlistIndex = inputData.getInt("playlist_index", 0)
        if (playlistIndex > 0) request.addOption("--playlist-items", playlistIndex)
        else request.addOption("--no-playlist")
        request
            .addOption("--continue")
            .addOption("--newline")
            .addOption("--progress")
            .addOption("-f", requireNotNull(selector))
            .addOption("-o", File(dir, "media.%(ext)s").absolutePath)
        if (audio) {
            request.addOption("-x")
                .addOption("--audio-format", downloadMode.name.lowercase())
                .addOption("--embed-metadata")
                .addOption("--embed-thumbnail")
            if (downloadMode == DownloadMode.MP3) request.addOption("--audio-quality", "320K")
        } else {
            request.addOption("--merge-output-format", "mkv")
        }
        coroutineScope {
            var previous = -1
            LinkExtractor.execute(context, request, id.toString()) { percent, _, line ->
                val value = percent.toInt().coerceIn(0, 100)
                if (previous != value) {
                    previous = value
                    val detail = ProgressDetails.find(line)?.value.orEmpty()
                    launch { reportProgress(value, detail) }
                }
            }
        }
        val file = dir.listFiles().orEmpty().firstOrNull {
            it.isFile && it.name.substringBeforeLast('.') == "media" &&
                it.extension.lowercase() in (if (audio) AudioExtensions else VideoExtensions)
        } ?: error("Missing output")
        if (!audio) {
            val mime = videoMime(file.extension)
            if (com.mochyy.mochymusic.video.vault.VideoVault.savesDownloads(context)) {
                // straight into the vault: no public copy is ever made. If it fails, it is saved the normal way.
                val stored = try {
                    com.mochyy.mochymusic.video.vault.VideoVault.importVideo(context, Uri.fromFile(file), title, mime)
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (_: Exception) {
                    null
                }
                if (stored != null) return "vault:${stored.id}"
            }
            return publishDownload(context, file, title, mime).toString()
        }
        return saveAudio(file)
    }

    private suspend fun saveAudio(file: File): String {
        if (!inputData.getBoolean("song", true)) {
            return publishDownload(context, file, title, audioMime(file.extension)).toString()
        }
        val output = File(context.filesDir, "link_audio/$id/${safeTitle(title)}.${file.extension}")
        output.parentFile?.mkdirs()
        file.copyTo(output, overwrite = true)
        val cover = File(dir, "cover.jpg").takeIf(File::isFile)?.let(Uri::fromFile)
        val song = try {
            importLocalAudio(context, downloadDependencies(context).musicDatabase(), Uri.fromFile(output), coverFile = cover)
        } catch (error: Exception) {
            output.delete()
            throw error
        }
        return "song:$song"
    }

    private suspend fun transferThroughFlow(videoId: String): String? = coroutineScope {
        val dependencies = downloadDependencies(context)
        val prefs = linkDownloadPrefs(context)
        val started = "flow:$id"
        if (!prefs.contains(started) || dependencies.flowDao().getDownloadWithItems(videoId) == null) {
            val outcome = dependencies.flowController().enqueue(
                DownloadRequest(
                    tags = DownloadTags(
                        kind = DownloadKind.VIDEO, videoId = videoId, title = title,
                        sourceUrl = inputData.getString("url"), thumbnailUrl = inputData.getString("thumbnail"),
                        channelName = inputData.getString("channel"), channelId = inputData.getString("channel_id"),
                    ),
                    audioOnly = downloadMode != DownloadMode.VIDEO,
                    targetHeight = inputData.getInt("height", 0),
                    videoItag = inputData.getInt("itag", 0).takeIf { it > 0 },
                    durationSeconds = inputData.getInt("duration", 0),
                ),
            )
            prefs.edit().putString(started, if (outcome.name == "QUEUED") "owned" else "shared").apply()
        }
        val row = dependencies.flowDao().getDownloadWithItemsFlow(videoId).filterNotNull().first {
            reportProgress((it.progress * 100).toInt().coerceIn(0, 100), "")
            it.overallStatus in setOf(DownloadItemStatus.COMPLETED, DownloadItemStatus.FAILED, DownloadItemStatus.CANCELLED)
        }
        if (row.overallStatus == DownloadItemStatus.CANCELLED) throw CancellationException()
        row.primaryFilePath.takeIf { row.overallStatus == DownloadItemStatus.COMPLETED && (downloadMode != DownloadMode.VIDEO || row.hasVideo) }
    }

    private suspend fun reportProgress(percent: Int, detail: String) {
        setProgress(workDataOf("progress" to percent, "detail" to detail, "title" to title))
        if (promoted) manager.notify(notificationId, foreground(percent).notification)
    }

    private var promoted = false

    private val notificationId get() = id.hashCode() and Int.MAX_VALUE

    private fun foreground(percent: Int): ForegroundInfo {
        val label = context.getString(R.string.link_downloads)
        manager.createNotificationChannel(NotificationChannel(NotificationChannelId, label, NotificationManager.IMPORTANCE_LOW))
        val notification = NotificationCompat.Builder(context, NotificationChannelId)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(title.ifBlank { label })
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(100, percent, percent == 0)
            .addAction(0, context.getString(android.R.string.cancel), WorkManager.getInstance(context).createCancelPendingIntent(id))
            .build()
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(notificationId, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(notificationId, notification)
        }
    }

    private suspend fun downloadPin(raw: String, file: File): String {
        val host = DownloadLinks.host(raw)
        require(DownloadLinks.belongsTo(host, "pinimg.com"))
        val connection = URI(raw).toURL().openConnection() as HttpURLConnection
        connection.instanceFollowRedirects = false
        connection.connectTimeout = 15_000
        connection.readTimeout = 20_000
        try {
            val mime = connection.contentType?.substringBefore(';').orEmpty()
            require(connection.responseCode == 200 && mime in ImageExtensions)
            connection.inputStream.use { input -> file.outputStream().use { output ->
                val buffer = ByteArray(64 * 1024)
                var total = 0L
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val size = input.read(buffer)
                    if (size < 0) break
                    total += size
                    require(total <= 50L * 1024 * 1024)
                    output.write(buffer, 0, size)
                }
            } }
            return mime
        } finally {
            connection.disconnect()
        }
    }

    private companion object {
        val ProgressDetails = Regex("""[\d.]+\s*[KMGT]i?B.*""")
        val AudioExtensions = setOf("mp3", "m4a", "opus")
        val VideoExtensions = setOf("mkv", "mp4", "webm", "mov", "m4v", "ts", "flv")
    }
}

private val ImageExtensions = mapOf("image/jpeg" to "jpg", "image/png" to "png", "image/webp" to "webp")
private fun audioMime(extension: String): String = when (extension.lowercase()) {
    "mp3" -> "audio/mpeg"
    "opus" -> "audio/ogg"
    else -> "audio/mp4"
}
internal fun videoMime(extension: String): String = when (extension.lowercase()) {
    "webm" -> "video/webm"
    "mkv" -> "video/x-matroska"
    "mov" -> "video/quicktime"
    "ts" -> "video/mp2t"
    "flv" -> "video/x-flv"
    else -> "video/mp4"
}
private fun safeTitle(title: String): String = title.replace(Regex("""[\\/:*?"<>|\p{Cntrl}%]"""), "_")
    .trim().take(110).trim('.').ifBlank { "Dezzy" }

private suspend fun publishDownload(context: Context, file: File, title: String, mime: String): Uri =
    publishMedia(context, title, ImageExtensions[mime] ?: file.extension, mime) { file.inputStream() }

internal suspend fun importPickedVideo(context: Context, source: Uri): Uri = withContext(Dispatchers.IO) {
    val resolver = context.contentResolver
    val name = resolver.query(source, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
        if (it.moveToFirst()) it.getString(0) else null
    } ?: "Video.mp4"
    val extension = name.substringAfterLast('.', "mp4")
    val mime = resolver.getType(source)?.takeIf { it.startsWith("video/") } ?: videoMime(extension)
    publishMedia(context, name.substringBeforeLast('.'), extension, mime) {
        checkNotNull(resolver.openInputStream(source))
    }
}

private suspend fun publishMedia(
    context: Context,
    title: String,
    extension: String,
    mime: String,
    input: () -> java.io.InputStream,
): Uri {
    val resolver = context.contentResolver
    val video = mime.startsWith("video/")
    val image = mime.startsWith("image/")
    val directory = when {
        video -> Environment.DIRECTORY_MOVIES
        image -> Environment.DIRECTORY_PICTURES
        else -> Environment.DIRECTORY_MUSIC
    }
    val collection = when {
        video -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        image -> MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        else -> MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
    }
    val modern = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
    val suffix = extension.takeIf { it.matches(Regex("[A-Za-z0-9]{1,8}")) } ?: "mp4"
    val name = "${safeTitle(title)}.$suffix"
    val values = ContentValues().apply {
        put(MediaStore.MediaColumns.DISPLAY_NAME, name)
        put(MediaStore.MediaColumns.MIME_TYPE, mime)
        if (modern) {
            put(MediaStore.MediaColumns.RELATIVE_PATH, "$directory/Dezzy")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        } else {
            val folder = File(Environment.getExternalStoragePublicDirectory(directory), "Dezzy")
            folder.mkdirs()
            val destination = generateSequence(0) { it + 1 }.map { index ->
                File(folder, if (index == 0) name else "${safeTitle(title)} ($index).$suffix")
            }.first { !it.exists() }
            put(MediaStore.MediaColumns.DATA, destination.absolutePath)
        }
    }
    val uri = checkNotNull(resolver.insert(collection, values))
    try {
        input().use { source ->
            checkNotNull(resolver.openOutputStream(uri)).use { output ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val read = source.read(buffer)
                    if (read < 0) break
                    output.write(buffer, 0, read)
                }
            }
        }
        if (modern) resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
    } catch (error: Exception) {
        resolver.delete(uri, null, null)
        throw error
    }
    return uri
}

/** Reuse the AAC stream Flow already fetched. FFmpeg comes from the same pinned Android package. */
private suspend fun convertFlowAudio(context: Context, path: String, dir: File, mode: DownloadMode): File {
    val extension = mode.name.lowercase()
    val copy = DownloadFiles.isDocument(path)
    val input = if (copy) {
        File(dir, "flow-input").also { target ->
            checkNotNull(context.contentResolver.openInputStream(Uri.parse(path))).use { source ->
                target.outputStream().use { output -> source.copyTo(output) }
            }
        }
    } else File(path)
    try {
        if (mode == DownloadMode.M4A && input.extension.equals("m4a", ignoreCase = true)) return input
        runCatching {
            val retriever = android.media.MediaMetadataRetriever()
            try {
                retriever.setDataSource(input.absolutePath)
                retriever.embeddedPicture?.let { File(dir, "cover.jpg").writeBytes(it) }
            } finally {
                retriever.release()
            }
        }
        FFmpeg.init(context)
        val binary = File(context.applicationInfo.nativeLibraryDir, "libffmpeg.so")
        // Like YoutubeDL.execute, the executable is in nativeLibraryDir and its companion
        // libraries are unpacked by FFmpeg.init into the no-backup package directory.
        val libraries = File(context.noBackupFilesDir, "${YoutubeDL.baseName}/packages/ffmpeg/usr/lib")
        val output = File(dir, "audio.$extension")
        val codec = when (mode) {
            DownloadMode.MP3 -> listOf("-c:a", "libmp3lame", "-b:a", "320k")
            DownloadMode.OPUS -> listOf("-c:a", "libopus")
            DownloadMode.M4A -> listOf("-c:a", "copy")
            else -> error("Invalid audio format")
        }
        val process = ProcessBuilder(
            listOf(binary.absolutePath, "-nostdin", "-loglevel", "error", "-y", "-i", input.absolutePath,
                "-map", "0:a:0", "-map_metadata", "0") + codec + output.absolutePath,
        ).apply {
            environment()["LD_LIBRARY_PATH"] = libraries.absolutePath
            redirectErrorStream(true)
            redirectOutput(File(dir, "ffmpeg.log"))
        }.start()
        try {
            check(runInterruptible { process.waitFor() } == 0 && output.length() > 0) { "Audio conversion failed" }
        } finally {
            process.destroy()
        }
        return output
    } finally {
        if (copy) input.delete()
    }
}
