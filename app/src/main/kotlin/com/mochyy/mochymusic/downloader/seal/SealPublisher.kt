// Ported from Seal (github.com/JunkFood02/Seal), GPL-3.0, adapted for Dezzy.
// Seal moves finished files to a folder (FileUtil.moveFilesAndCreateThumbnail). Dezzy publishes them with
// MediaStore into Movies/Dezzy, Music/Dezzy and Pictures/Dezzy (or a folder picked with the system picker),
// exactly like the old downloader did.
package com.mochyy.mochymusic.downloader.seal

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import com.mochyy.mochymusic.db.MusicDatabase
import com.mochyy.mochymusic.importer.importLocalAudio
import com.mochyy.mochymusic.video.vault.VideoVault
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URI

@EntryPoint
@InstallIn(SingletonComponent::class)
interface SealDependencies {
    fun musicDatabase(): MusicDatabase
}

/** Where a file ended up, for the history list. */
data class SealPublished(val target: String, val kind: String)

object SealPublisher {
    val AudioExtensions = setOf("mp3", "m4a", "opus", "ogg", "aac", "flac", "wav", "weba")
    val VideoExtensions = setOf("mkv", "mp4", "webm", "mov", "m4v", "ts", "flv", "3gp", "avi")
    val SubtitleExtensions = setOf("srt", "vtt", "ass", "lrc")
    val ImageExtensions = mapOf("image/jpeg" to "jpg", "image/png" to "png", "image/webp" to "webp")

    fun audioMime(extension: String): String = when (extension.lowercase()) {
        "mp3" -> "audio/mpeg"
        "opus", "ogg" -> "audio/ogg"
        "flac" -> "audio/flac"
        "wav" -> "audio/wav"
        "weba" -> "audio/webm"
        else -> "audio/mp4"
    }

    fun videoMime(extension: String): String = when (extension.lowercase()) {
        "webm" -> "video/webm"
        "mkv" -> "video/x-matroska"
        "mov" -> "video/quicktime"
        "ts" -> "video/mp2t"
        "flv" -> "video/x-flv"
        "3gp" -> "video/3gpp"
        "avi" -> "video/x-msvideo"
        else -> "video/mp4"
    }

    /** No path tricks from titles: every character that can build a path is replaced. */
    fun safeTitle(title: String): String = title.replace(Regex("""[\\/:*?"<>|\p{Cntrl}%]"""), "_")
        .trim().take(110).trim('.').ifBlank { "Dezzy" }

    /** A relative folder from the work folder ("Site/Playlist") with each piece made safe. */
    fun safeFolder(relative: String): String =
        relative.split('/', '\\').filter { it.isNotBlank() && it != "." && it != ".." }.joinToString("/") { safeTitle(it) }

    private fun dependencies(context: Context) =
        EntryPointAccessors.fromApplication(context.applicationContext, SealDependencies::class.java)

    /**
     * Publishes one finished file. [folder] is the extra sub folder ("Carpeta aparte", chapters).
     * Returns where to find it later.
     */
    suspend fun publish(
        context: Context,
        file: File,
        title: String,
        folder: String,
        prefs: DownloadPreferences,
        taskId: String,
        audioHint: Boolean,
    ): SealPublished = withContext(Dispatchers.IO) {
        val extension = file.extension.lowercase()
        val isVideo = extension in VideoExtensions && !audioHint
        val subFolder = safeFolder(folder)
        if (prefs.privateDirectory) {
            val target = File(SealStore.root(context), "private/${subFolder}").also { it.mkdirs() }
                .let { File(it, "${safeTitle(title)}.$extension") }
            val free = generateSequence(0) { it + 1 }.map { i ->
                if (i == 0) target else File(target.parentFile, "${target.nameWithoutExtension} ($i).$extension")
            }.first { !it.exists() }
            file.copyTo(free)
            return@withContext SealPublished(Uri.fromFile(free).toString(), if (isVideo) SEAL_KIND_VIDEO else SEAL_KIND_AUDIO)
        }
        if (isVideo) {
            if (VideoVault.savesDownloads(context)) {
                // Straight into the vault: no public copy is ever made. If it fails, it is saved the normal way.
                val stored = try {
                    VideoVault.importVideo(context, Uri.fromFile(file), title, videoMime(extension))
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (_: Exception) {
                    null
                }
                if (stored != null) return@withContext SealPublished("vault:${stored.id}", SEAL_KIND_VIDEO)
            }
            val uri = publishToTreeOrMedia(context, file, title, subFolder, videoMime(extension), prefs.videoTreeUri)
            return@withContext SealPublished(uri.toString(), SEAL_KIND_VIDEO)
        }
        if (prefs.saveToLibrary && prefs.audioTreeUri.isEmpty()) {
            return@withContext SealPublished(saveAudio(context, file, title, taskId), SEAL_KIND_AUDIO)
        }
        val uri = publishToTreeOrMedia(context, file, title, subFolder, audioMime(extension), prefs.audioTreeUri)
        SealPublished(uri.toString(), SEAL_KIND_AUDIO)
    }

    /** Subtitles and thumbnails: kept next to the downloads, never indexed as songs or videos. */
    suspend fun publishExtra(context: Context, file: File, title: String, folder: String) = withContext(Dispatchers.IO) {
        val extension = file.extension.lowercase()
        val mime = when (extension) {
            "png" -> "image/png"
            "jpg", "jpeg" -> "image/jpeg"
            "webp" -> "image/webp"
            else -> "application/octet-stream"
        }
        val name = file.nameWithoutExtension.ifBlank { title }
        runCatching { publishMedia(context, name, extension, mime, safeFolder(folder)) { file.inputStream() } }
    }

    private suspend fun publishToTreeOrMedia(
        context: Context,
        file: File,
        title: String,
        folder: String,
        mime: String,
        tree: String,
    ): Uri {
        if (tree.isNotEmpty()) {
            runCatching { return publishToTree(context, Uri.parse(tree), file, title, folder, mime) }
                .onFailure { if (it is CancellationException) throw it }
        }
        return publishMedia(context, title, file.extension, mime, folder) { file.inputStream() }
    }

    /** Copy a file into a folder the user picked (Storage Access Framework), creating sub folders if needed. */
    private suspend fun publishToTree(context: Context, tree: Uri, file: File, title: String, folder: String, mime: String): Uri {
        val resolver = context.contentResolver
        var parent = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        for (piece in folder.split('/').filter { it.isNotEmpty() }) {
            parent = findChild(context, tree, parent, piece)
                ?: checkNotNull(DocumentsContract.createDocument(resolver, parent, DocumentsContract.Document.MIME_TYPE_DIR, piece))
        }
        val suffix = file.extension.takeIf { it.matches(Regex("[A-Za-z0-9]{1,8}")) } ?: "bin"
        val document = checkNotNull(DocumentsContract.createDocument(resolver, parent, mime, "${safeTitle(title)}.$suffix"))
        try {
            file.inputStream().use { source ->
                checkNotNull(resolver.openOutputStream(document)).use { output -> copy(source, output) }
            }
        } catch (error: Exception) {
            runCatching { DocumentsContract.deleteDocument(resolver, document) }
            throw error
        }
        return document
    }

    private fun findChild(context: Context, tree: Uri, parent: Uri, name: String): Uri? {
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, DocumentsContract.getDocumentId(parent))
        context.contentResolver.query(
            children,
            arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE),
            null, null, null,
        )?.use { cursor ->
            while (cursor.moveToNext()) {
                if (cursor.getString(1) == name && cursor.getString(2) == DocumentsContract.Document.MIME_TYPE_DIR) {
                    return DocumentsContract.buildDocumentUriUsingTree(tree, cursor.getString(0))
                }
            }
        }
        return null
    }

    private suspend fun copy(source: InputStream, output: java.io.OutputStream) {
        val buffer = ByteArray(64 * 1024)
        while (true) {
            currentCoroutineContext().ensureActive()
            val read = source.read(buffer)
            if (read < 0) break
            output.write(buffer, 0, read)
        }
    }

    /** Same as the old downloader: copy into the app and index it as a song of the Library. */
    private suspend fun saveAudio(context: Context, file: File, title: String, taskId: String): String {
        val output = File(context.filesDir, "link_audio/${taskId.hashCode().toUInt()}/${safeTitle(title)}.${file.extension}")
        output.parentFile?.mkdirs()
        file.copyTo(output, overwrite = true)
        val song = try {
            importLocalAudio(context, dependencies(context).musicDatabase(), Uri.fromFile(output))
        } catch (error: Exception) {
            output.delete()
            throw error
        }
        return "song:$song"
    }

    /** Publishes a picked video (used by "Import videos"). */
    suspend fun importPickedVideo(context: Context, source: Uri): Uri = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val name = resolver.query(source, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        } ?: "Video.mp4"
        val extension = name.substringAfterLast('.', "mp4")
        val mime = resolver.getType(source)?.takeIf { it.startsWith("video/") } ?: videoMime(extension)
        publishMedia(context, name.substringBeforeLast('.'), extension, mime, "") {
            checkNotNull(resolver.openInputStream(source))
        }
    }

    suspend fun publishMedia(
        context: Context,
        title: String,
        extension: String,
        mime: String,
        folder: String,
        input: () -> InputStream,
    ): Uri {
        val resolver = context.contentResolver
        val video = mime.startsWith("video/")
        val image = mime.startsWith("image/")
        val audio = mime.startsWith("audio/")
        val modern = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
        val directory = when {
            video -> Environment.DIRECTORY_MOVIES
            image -> Environment.DIRECTORY_PICTURES
            audio -> Environment.DIRECTORY_MUSIC
            else -> if (modern) Environment.DIRECTORY_DOWNLOADS else Environment.DIRECTORY_DOWNLOADS
        }
        val collection = when {
            video -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            image -> MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            audio -> MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
            else -> if (modern) MediaStore.Downloads.EXTERNAL_CONTENT_URI else MediaStore.Files.getContentUri("external")
        }
        val suffix = extension.takeIf { it.matches(Regex("[A-Za-z0-9]{1,8}")) } ?: "mp4"
        val base = safeTitle(title)
        val relative = listOf("Dezzy", safeFolder(folder)).filter { it.isNotEmpty() }.joinToString("/")
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, "$base.$suffix")
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            if (modern) {
                put(MediaStore.MediaColumns.RELATIVE_PATH, "$directory/$relative")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            } else {
                val folderFile = File(Environment.getExternalStoragePublicDirectory(directory), relative)
                folderFile.mkdirs()
                val destination = generateSequence(0) { it + 1 }.map { index ->
                    File(folderFile, if (index == 0) "$base.$suffix" else "$base ($index).$suffix")
                }.first { !it.exists() }
                @Suppress("DEPRECATION")
                put(MediaStore.MediaColumns.DATA, destination.absolutePath)
            }
        }
        val uri = checkNotNull(resolver.insert(collection, values))
        try {
            input().use { source -> checkNotNull(resolver.openOutputStream(uri)).use { output -> copy(source, output) } }
            if (modern) resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
        } catch (error: Exception) {
            resolver.delete(uri, null, null)
            throw error
        }
        return uri
    }

    // ---- Pinterest still images (kept from the old downloader: only pinimg.com, no redirects, 50 MB cap)

    suspend fun downloadPin(raw: String, file: File): String {
        val host = SealUrls.host(raw)
        require(host == "pinimg.com" || host.endsWith(".pinimg.com"))
        return downloadImage(raw, file, redirects = false)
    }

    /** The picture of a video, exactly as the site serves it. */
    suspend fun downloadThumbnail(raw: String, file: File): String =
        downloadImage(raw.replaceFirst("http://", "https://"), file, redirects = true)

    private suspend fun downloadImage(raw: String, file: File, redirects: Boolean): String {
        require(SealUrls.isWebUrl(raw))
        val connection = URI(raw).toURL().openConnection() as HttpURLConnection
        connection.instanceFollowRedirects = redirects
        connection.connectTimeout = 15_000
        connection.readTimeout = 20_000
        try {
            val mime = connection.contentType?.substringBefore(';')?.trim()?.lowercase().orEmpty().let { if (it == "image/jpg") "image/jpeg" else it }
            require(connection.responseCode == 200 && mime in ImageExtensions)
            connection.inputStream.use { input ->
                file.outputStream().use { output ->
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
                }
            }
            return mime
        } finally {
            connection.disconnect()
        }
    }
}
