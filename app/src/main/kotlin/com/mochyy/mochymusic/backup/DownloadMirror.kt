// DownloadMirror.kt

package com.mochyy.mochymusic.backup

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.os.Environment
import androidx.media3.database.DatabaseProvider
import com.mochyy.mochymusic.importer.transfer.TransferArchive
import com.mochyy.mochymusic.importer.transfer.TransferRestore
import com.mochyy.mochymusic.importer.transfer.snapshotDatabase
import com.mochyy.mochymusic.playback.DownloadUtil
import com.mochyy.mochymusic.playback.StoragePlaces
import com.mochyy.mochymusic.playback.StoredKind
import com.mochyy.mochymusic.video.data.local.dao.DownloadDao
import com.mochyy.mochymusic.video.data.local.entity.DownloadItemEntity
import com.mochyy.mochymusic.video.data.local.entity.DownloadItemStatus
import com.mochyy.mochymusic.video.data.video.VideoDownloadManager
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONObject
import timber.log.Timber
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/** measures, uploads and restores downloaded songs + videos to/from a WebDAV server */
@Singleton
class DownloadMirror @Inject constructor(
    @ApplicationContext private val context: Context,
    private val databaseProvider: DatabaseProvider,
    private val downloadUtil: DownloadUtil,
    private val downloadDao: DownloadDao,
) {
    data class Sizes(val songsBytes: Long, val videosBytes: Long)

    private data class RemoteFile(val remotePath: String, val bytes: Long)

    suspend fun measureSizes(): Sizes = withContext(Dispatchers.IO) {
        val songsBytes = runCatching {
            StoragePlaces.dir(context, StoredKind.Downloads)
                .walkTopDown()
                .filter { it.isFile }
                .sumOf { it.length() }
        }.getOrDefault(0L)

        val videosBytes = runCatching {
            videoFiles().sumOf { (_, file) -> file.length() }
        }.getOrDefault(0L)

        Sizes(songsBytes = songsBytes, videosBytes = videosBytes)
    }

    internal suspend fun uploadAll(
        cloud: WebDavCloud,
        onProgress: (doneBytes: Long, totalBytes: Long, doneFiles: Int, totalFiles: Int) -> Unit,
    ) {
        val songDir = withContext(Dispatchers.IO) { StoragePlaces.dir(context, StoredKind.Downloads) }
        val songFiles = withContext(Dispatchers.IO) {
            songDir.walkTopDown()
                .filter { it.isFile }
                .map { file -> "$SongsRemoteDir/${file.relativeTo(songDir).invariantSeparatorsPath}" to file }
                .toList()
        }
        val videoFiles = withContext(Dispatchers.IO) {
            videoFiles().map { (item, file) ->
                val name = item.fileName.ifBlank { file.name }
                "$VideosRemoteDir/$name" to file
            }.distinctBy { it.first }
        }

        val remoteSizes = HashMap<String, Long>()
        collectRemoteFiles(cloud, SongsRemoteDir).forEach { remoteSizes[it.remotePath] = it.bytes }
        collectRemoteFiles(cloud, VideosRemoteDir).forEach { remoteSizes[it.remotePath] = it.bytes }

        val toUpload = (songFiles + videoFiles).filter { (remotePath, file) ->
            remoteSizes[remotePath] != file.length()
        }.toMutableList()

        // snapshot media.db only if we have song downloads, and always upload it last so it never references missing chunks
        val mediaSnapshot = if (songFiles.isNotEmpty()) snapshotMediaDb() else null
        try {
            if (mediaSnapshot != null) {
                toUpload += ("$SongsRemoteDir/$MediaDbName" to mediaSnapshot)
            }
            if (toUpload.isEmpty()) {
                onProgress(0L, 0L, 0, 0)
                return
            }

            val totalBytes = toUpload.sumOf { it.second.length() }.coerceAtLeast(1L)
            val totalFiles = toUpload.size
            var doneBytes = 0L
            var doneFiles = 0
            onProgress(0L, totalBytes, 0, totalFiles)

            for ((remotePath, file) in toUpload) {
                val fileSize = file.length()
                var lastFileSent = 0L
                cloud.uploadPath(remotePath, file) { sent ->
                    lastFileSent = sent.coerceIn(0L, fileSize)
                    onProgress(doneBytes + lastFileSent, totalBytes, doneFiles, totalFiles)
                }
                doneBytes += fileSize
                doneFiles++
                onProgress(doneBytes, totalBytes, doneFiles, totalFiles)
            }
        } finally {
            mediaSnapshot?.delete()
        }
    }

    /** returns true when songs were staged and require an app restart */
    internal suspend fun downloadAll(
        cloud: WebDavCloud,
        onProgress: (doneBytes: Long, totalBytes: Long, doneFiles: Int, totalFiles: Int) -> Unit,
    ): Boolean {
        val remoteSongs = collectRemoteFiles(cloud, SongsRemoteDir)
        val remoteVideos = collectRemoteFiles(cloud, VideosRemoteDir)
        val allRemote = remoteSongs + remoteVideos
        if (allRemote.isEmpty()) return false

        val totalBytes = allRemote.sumOf { it.bytes.coerceAtLeast(0L) }.coerceAtLeast(1L)
        val totalFiles = allRemote.size
        var doneBytes = 0L
        var doneFiles = 0
        onProgress(0L, totalBytes, 0, totalFiles)

        val videoItemsByName = withContext(Dispatchers.IO) {
            downloadDao.getAllDownloadsWithItemsOnce()
                .flatMap { it.items }
                .associateBy { it.fileName.ifBlank { File(it.filePath).name } }
        }
        val fallbackVideoDir = withContext(Dispatchers.IO) {
            File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), VideoDownloadManager.VIDEO_DIR).apply { mkdirs() }
        }

        // 1. Videos: restore to original filePath if writable, else fallback dir and updateFilePath
        for (remote in remoteVideos) {
            val fileName = remote.remotePath.substringAfterLast('/')
            val item = videoItemsByName[fileName]
            val target = resolveVideoTarget(item, fileName, fallbackVideoDir)
            if (!target.exists() || target.length() != remote.bytes) {
                cloud.downloadPath(remote.remotePath, target, remote.bytes) { frac ->
                    val current = doneBytes + (remote.bytes * frac).toLong()
                    onProgress(current, totalBytes, doneFiles, totalFiles)
                }
            }
            if (item != null && item.filePath != target.absolutePath) {
                withContext(Dispatchers.IO) {
                    downloadDao.updateItemLocation(item.id, target.absolutePath, target.name)
                }
            }
            doneBytes += remote.bytes.coerceAtLeast(0L)
            doneFiles++
            onProgress(doneBytes, totalBytes, doneFiles, totalFiles)
        }

        // 2. Songs: stage into TransferRestore.stagingDir so applyPending swaps download/ + media.db on restart
        var stagedSongs = false
        if (remoteSongs.isNotEmpty()) {
            val staging = TransferRestore.stagingDir(context)
            withContext(Dispatchers.IO) { staging.mkdirs() }
            for (remote in remoteSongs) {
                val rel = remote.remotePath.removePrefix("$SongsRemoteDir/")
                val target = if (rel == MediaDbName) {
                    File(staging, TransferArchive.MediaEntry)
                } else {
                    File(staging, "${TransferArchive.FilesPrefix}${StoredKind.Downloads.folder}/$rel")
                }
                if (!target.exists() || target.length() != remote.bytes) {
                    cloud.downloadPath(remote.remotePath, target, remote.bytes) { frac ->
                        val current = doneBytes + (remote.bytes * frac).toLong()
                        onProgress(current, totalBytes, doneFiles, totalFiles)
                    }
                }
                stagedSongs = true
                doneBytes += remote.bytes.coerceAtLeast(0L)
                doneFiles++
                onProgress(doneBytes, totalBytes, doneFiles, totalFiles)
            }
            withContext(Dispatchers.IO) {
                File(staging, TransferRestore.ReadyMarker).writeText(
                    JSONObject().put("downloadsOnly", true).toString(),
                )
            }
        }
        return stagedSongs
    }

    private suspend fun collectRemoteFiles(cloud: WebDavCloud, folderPath: String): List<RemoteFile> {
        val result = mutableListOf<RemoteFile>()
        val queue = ArrayDeque<String>()
        queue.add(folderPath)
        while (queue.isNotEmpty()) {
            val current = queue.removeFirst()
            val entries = cloud.listPath(current)
            for (entry in entries) {
                val childPath = "$current/${entry.name}"
                if (entry.isFolder) {
                    queue.add(childPath)
                } else {
                    result += RemoteFile(childPath, entry.bytes)
                }
            }
        }
        return result
    }

    private suspend fun videoFiles(): List<Pair<DownloadItemEntity, File>> =
        downloadDao.getAllDownloadsWithItemsOnce()
            .flatMap { it.items }
            .filter { it.status == DownloadItemStatus.COMPLETED && it.filePath.isNotBlank() }
            .mapNotNull { item ->
                val file = File(item.filePath)
                if (file.isFile) item to file else null
            }

    private fun resolveVideoTarget(item: DownloadItemEntity?, fileName: String, fallbackDir: File): File {
        val original = item?.filePath?.takeIf { it.isNotBlank() }?.let(::File)
        if (original != null && canWriteTarget(original)) return original
        return File(fallbackDir, fileName)
    }

    private fun canWriteTarget(target: File): Boolean = runCatching {
        val parent = target.parentFile ?: return@runCatching false
        if (!parent.exists() && !parent.mkdirs()) return@runCatching false
        if (target.exists()) return@runCatching target.canWrite()
        val probe = File(parent, ".mochy_write_probe_${System.nanoTime()}")
        if (probe.createNewFile()) {
            probe.delete()
            true
        } else {
            false
        }
    }.getOrDefault(false)

    private suspend fun snapshotMediaDb(): File? = withDownloadsPaused {
        val work = File(context.cacheDir, "cloud_backup").apply { mkdirs() }
        val media = File(work, MediaDbName)
        media.delete()
        val liveMedia = databaseProvider.writableDatabase
        val ok = runCatching {
            snapshotDatabase(
                source = File(liveMedia.path),
                target = media,
                begin = liveMedia::beginTransaction,
                end = liveMedia::endTransaction,
                vacuumInto = { path -> liveMedia.execSQL("VACUUM INTO ?", arrayOf(path)) },
                checkpoint = { liveMedia.rawQuery("PRAGMA wal_checkpoint(TRUNCATE)", null).use { it.moveToFirst() } },
            )
            dropStreamingCacheIndex(media)
        }.onFailure { Timber.tag(Tag).w(it, "Couldn't snapshot media.db") }.isSuccess
        if (ok && media.exists()) media else null
    }

    private suspend fun <T> withDownloadsPaused(block: suspend () -> T): T {
        val manager = downloadUtil.downloadManager
        val wasPaused = withContext(Dispatchers.Main) { manager.downloadsPaused.also { manager.pauseDownloads() } }
        if (!wasPaused) delay(400)
        try {
            return block()
        } finally {
            if (!wasPaused) withContext(Dispatchers.Main) { manager.resumeDownloads() }
        }
    }

    private fun dropStreamingCacheIndex(media: File) {
        val uids = StoragePlaces.dir(context, StoredKind.SongCache).listFiles { file -> file.name.endsWith(".uid") }
            ?.map { it.name.removeSuffix(".uid") }.orEmpty()
        if (uids.isEmpty()) return
        SQLiteDatabase.openDatabase(media.path, null, SQLiteDatabase.OPEN_READWRITE).use { db ->
            for (uid in uids) {
                if (!uid.all { it.isLetterOrDigit() }) continue
                runCatching { db.execSQL("DROP TABLE IF EXISTS ExoPlayerCacheIndex$uid") }
                runCatching { db.execSQL("DROP TABLE IF EXISTS ExoPlayerCacheFileMetadata$uid") }
                runCatching { db.execSQL("DELETE FROM ExoPlayerVersions WHERE instance_uid = ?", arrayOf(uid)) }
            }
        }
    }

    companion object {
        private const val Tag = "DownloadMirror"
        const val DownloadsRemoteDir = "descargas"
        const val SongsRemoteDir = "$DownloadsRemoteDir/canciones"
        const val VideosRemoteDir = "$DownloadsRemoteDir/videos"
        const val MediaDbName = "media.db"
    }
}
