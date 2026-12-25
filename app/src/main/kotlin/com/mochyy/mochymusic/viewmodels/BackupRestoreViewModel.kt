// BackupRestoreViewModel.kt

package com.mochyy.mochymusic.viewmodels

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.lifecycle.ViewModel
import com.mochyy.mochymusic.MainActivity
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.db.InternalDatabase
import com.mochyy.mochymusic.db.MusicDatabase
import com.mochyy.mochymusic.db.entities.ArtistEntity
import com.mochyy.mochymusic.db.entities.Song
import com.mochyy.mochymusic.db.entities.SongEntity
import com.mochyy.mochymusic.extensions.div
import com.mochyy.mochymusic.extensions.tryOrNull
import com.mochyy.mochymusic.extensions.zipInputStream
import com.mochyy.mochymusic.extensions.zipOutputStream
import com.mochyy.mochymusic.playback.MusicService
import com.mochyy.mochymusic.playback.MusicService.Companion.PERSISTENT_QUEUE_FILE
import com.mochyy.mochymusic.utils.reportException
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import timber.log.Timber
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import javax.inject.Inject
import kotlin.system.exitProcess
import com.mochyy.mochymusic.i18n.appText

data class CsvImportState(
    val previewRows: List<List<String>> = emptyList(),
    val artistColumnIndex: Int = 0,
    val titleColumnIndex: Int = 1,
    val urlColumnIndex: Int = -1,
    val hasHeader: Boolean = true,
)

data class ConvertedSongLog(
    val title: String,
    val artists: String,
)

@HiltViewModel
class BackupRestoreViewModel @Inject constructor(
    val database: MusicDatabase,
) : ViewModel() {
    fun backup(context: Context, uri: Uri) {
        runCatching {
            context.applicationContext.contentResolver.openOutputStream(uri)?.use {
                it.buffered().zipOutputStream().use { outputStream ->
                    (context.filesDir / "datastore" / SETTINGS_FILENAME).inputStream().buffered()
                        .use { inputStream ->
                            outputStream.putNextEntry(ZipEntry(SETTINGS_FILENAME))
                            inputStream.copyTo(outputStream)
                        }
                    runBlocking(Dispatchers.IO) {
                        database.checkpoint()
                    }
                    FileInputStream(database.openHelper.writableDatabase.path).use { inputStream ->
                        outputStream.putNextEntry(ZipEntry(InternalDatabase.DB_NAME))
                        inputStream.copyTo(outputStream)
                    }
                    runCatching {
                        val videoDb = com.mochyy.mochymusic.video.data.local.AppDatabase.device(context)
                        val liveVideo = videoDb.openHelper.writableDatabase
                        runBlocking(Dispatchers.IO) {
                            liveVideo.query("PRAGMA wal_checkpoint(TRUNCATE)").use { it.moveToFirst() }
                        }
                        val videoPath = liveVideo.path
                        if (!videoPath.isNullOrBlank()) {
                            FileInputStream(videoPath).use { inputStream ->
                                outputStream.putNextEntry(ZipEntry(com.mochyy.mochymusic.video.data.local.AppDatabase.DEFAULT_NAME))
                                inputStream.copyTo(outputStream)
                            }
                        }
                    }
                    val datastoreDir = context.filesDir / "datastore"
                    com.mochyy.mochymusic.importer.transfer.TransferArchive.VideoDataStores.forEach { name ->
                        val storeFile = java.io.File(datastoreDir, "$name.preferences_pb")
                        if (storeFile.exists()) {
                            storeFile.inputStream().use { inputStream ->
                                outputStream.putNextEntry(ZipEntry("video_datastore/$name.preferences_pb"))
                                inputStream.copyTo(outputStream)
                            }
                        }
                    }
                    com.mochyy.mochymusic.movies.MoviesPlayback.exportMoviesBackupJson(context)?.let { moviesJson ->
                        outputStream.putNextEntry(ZipEntry(MOVIES_BACKUP_ENTRY))
                        outputStream.write(moviesJson.toByteArray(Charsets.UTF_8))
                    }
                }
            }
        }.onSuccess {
            com.mochyy.mochymusic.ui.component.TopToaster.show(context.getString(R.string.backup_create_success), iconRes = R.drawable.backup)
        }.onFailure {
            reportException(it)
            com.mochyy.mochymusic.ui.component.TopToaster.error(context.getString(R.string.backup_create_failed))
        }
    }

    fun restore(context: Context, uri: Uri) {
        runCatching {
            Timber.tag("RESTORE").i("Starting restore from URI: $uri")
            context.applicationContext.contentResolver.openInputStream(uri)?.use { raw ->
                raw.zipInputStream().use { inputStream ->
                    var entry = tryOrNull { inputStream.nextEntry }
                    var foundAny = false
                    while (entry != null) {
                        Timber.tag("RESTORE").i("Found zip entry: ${entry.name}")
                        when (entry.name) {
                            SETTINGS_FILENAME -> {
                                Timber.tag("RESTORE").i("Restoring settings to datastore")
                                foundAny = true
                                (context.filesDir / "datastore" / SETTINGS_FILENAME).outputStream()
                                    .use { outputStream ->
                                        inputStream.copyTo(outputStream)
                                    }
                            }
                            InternalDatabase.DB_NAME -> {
                                Timber.tag("RESTORE").i("Restoring DB (entry = ${entry.name})")
                                foundAny = true

                                val dbPath = database.openHelper.writableDatabase.path
                                runBlocking(Dispatchers.IO) { database.checkpoint() }
                                database.close()
                                Timber.tag("RESTORE").i("Overwriting DB at path: $dbPath")
                                FileOutputStream(dbPath).use { outputStream ->
                                    inputStream.copyTo(outputStream)
                                }
                                Timber.tag("RESTORE").i("DB overwrite complete")
                            }
                            com.mochyy.mochymusic.video.data.local.AppDatabase.DEFAULT_NAME -> {
                                foundAny = true
                                val videoDb = com.mochyy.mochymusic.video.data.local.AppDatabase.device(context)
                                val videoDbPath = context.getDatabasePath(com.mochyy.mochymusic.video.data.local.AppDatabase.DEFAULT_NAME).path
                                runCatching {
                                    runBlocking(Dispatchers.IO) {
                                        videoDb.openHelper.writableDatabase.query("PRAGMA wal_checkpoint(TRUNCATE)").use { it.moveToFirst() }
                                    }
                                    videoDb.close()
                                }
                                listOf("-wal", "-shm", "-journal").forEach { suffix ->
                                    java.io.File(videoDbPath + suffix).delete()
                                }
                                java.io.File(videoDbPath).parentFile?.mkdirs()
                                FileOutputStream(videoDbPath).use { outputStream ->
                                    inputStream.copyTo(outputStream)
                                }
                            }
                            MOVIES_BACKUP_ENTRY -> {
                                val json = inputStream.bufferedReader().readText()
                                if (com.mochyy.mochymusic.movies.MoviesPlayback.importMoviesBackupJson(context, json)) {
                                    foundAny = true
                                }
                            }
                            else -> {
                                if (entry.name.startsWith("video_datastore/")) {
                                    val fileName = entry.name.removePrefix("video_datastore/")
                                    val allowed = com.mochyy.mochymusic.importer.transfer.TransferArchive.VideoDataStores.map { "$it.preferences_pb" }.toSet()
                                    if (fileName in allowed) {
                                        foundAny = true
                                        val target = java.io.File(context.filesDir / "datastore", fileName)
                                        target.parentFile?.mkdirs()
                                        target.outputStream().use { outputStream ->
                                            inputStream.copyTo(outputStream)
                                        }
                                    }
                                } else {
                                    Timber.tag("RESTORE").i("Skipping unexpected entry: ${entry.name}")
                                }
                            }
                        }
                        entry = tryOrNull { inputStream.nextEntry }
                    }
                    if (!foundAny) {
                        Timber.tag("RESTORE").w("No expected entries found in archive")
                    }
                }
            } ?: run {
                Timber.tag("RESTORE").e("Could not open input stream for uri: $uri")
            }

            context.stopService(Intent(context, MusicService::class.java))
            context.filesDir.resolve(PERSISTENT_QUEUE_FILE).delete()
            context.startActivity(Intent(context, MainActivity::class.java))
            exitProcess(0)
        }.onFailure {
            reportException(it)
            Timber.tag("RESTORE").e(it, "Restore failed")
            com.mochyy.mochymusic.ui.component.TopToaster.error(context.getString(R.string.restore_failed))
        }
    }

    fun previewCsvFile(context: Context, uri: Uri): CsvImportState {
        val previewRows = mutableListOf<List<String>>()
        val csvState: CsvImportState
        runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val lines = stream.bufferedReader().readLines()
                val rowsToPreview = lines.take(6).map { parseCsvLine(it) }
                previewRows.addAll(rowsToPreview)

                val hasHeader = lines.isNotEmpty() && lines[0].contains(",")
                csvState = CsvImportState(
                    previewRows = previewRows,
                    hasHeader = hasHeader,
                )
                return csvState
            }
        }.onFailure {
            reportException(it)
            Toast.makeText(context, context.getString(R.string.import_notice_preview_failed), Toast.LENGTH_SHORT).show()
        }
        return CsvImportState()
    }

    fun importPlaylistFromCsv(
        context: Context,
        uri: Uri,
        columnMapping: CsvImportState,
        onProgress: (Int) -> Unit = {},
        onLogUpdate: (List<ConvertedSongLog>) -> Unit = {},
    ): ArrayList<Song> {
        val songs = arrayListOf<Song>()
        val recentLogs = mutableListOf<ConvertedSongLog>()

        runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val lines = stream.bufferedReader().readLines()
                val startIndex = if (columnMapping.hasHeader) 1 else 0
                val totalLines = lines.size - startIndex

                lines.drop(startIndex).forEachIndexed { index, line ->
                    val parts = parseCsvLine(line)

                    if (parts.isNotEmpty()) {
                        if (columnMapping.artistColumnIndex < parts.size && columnMapping.titleColumnIndex < parts.size) {
                            val title = parts[columnMapping.titleColumnIndex].trim()
                            val artistStr = parts[columnMapping.artistColumnIndex].trim()
                            val url = if (columnMapping.urlColumnIndex >= 0 && columnMapping.urlColumnIndex < parts.size) {
                                parts[columnMapping.urlColumnIndex].trim()
                            } else {
                                ""
                            }

                            if (title.isNotEmpty() && artistStr.isNotEmpty()) {
                                val artists = artistStr.split(";", ",").map { it.trim() }
                                    .filter { it.isNotEmpty() }
                                    .map { ArtistEntity(id = "", name = it) }

                                val mockSong = Song(
                                    song = SongEntity(
                                        id = "",
                                        title = title,
                                    ),
                                    unorderedArtists = artists,
                                )
                                songs.add(mockSong)

                                val logEntry = ConvertedSongLog(
                                    title = title,
                                    artists = artists.joinToString(", ") { it.name },
                                )
                                recentLogs.add(0, logEntry)
                                if (recentLogs.size > 3) {
                                    recentLogs.removeAt(recentLogs.size - 1)
                                }
                                onLogUpdate(recentLogs.toList())
                            }
                        }
                    }

                    val progress = ((index + 1) * 100) / totalLines
                    onProgress(progress.coerceIn(0, 99))
                }
            }
        }.onFailure {
            reportException(it)
            Timber.tag("CSV_IMPORT").e(it, "CSV import failed")
            Toast.makeText(
                context,
                appText(R.string.csv_import_failed),
                Toast.LENGTH_SHORT
            ).show()
        }

        if (songs.isEmpty()) {
            Toast.makeText(
                context,
                appText(R.string.txt_no_songs_found_invalid_file),
                Toast.LENGTH_SHORT
            ).show()
        }
        return songs
    }

    fun importPlaylistFromCsv(context: Context, uri: Uri): ArrayList<Song> {

        return importPlaylistFromCsv(context, uri, CsvImportState())
    }

    private fun parseCsvLine(line: String): List<String> {
        val result = mutableListOf<String>()
        var current = StringBuilder()
        var inQuotes = false

        for (char in line) {
            when {
                char == '"' -> inQuotes = !inQuotes
                char == ',' && !inQuotes -> {
                    result.add(current.toString())
                    current = StringBuilder()
                }
                else -> current.append(char)
            }
        }
        result.add(current.toString())
        return result.map { it.trim().trim('"') }
    }

    fun loadM3UOnline(
        context: Context,
        uri: Uri,
    ): ArrayList<Song> {
        val songs = ArrayList<Song>()

        runCatching {
            context.applicationContext.contentResolver.openInputStream(uri)?.use { stream ->
                val lines = stream.bufferedReader().readLines()
                if (lines.first().startsWith("#EXTM3U")) {
                    lines.forEachIndexed { _, rawLine ->
                        if (rawLine.startsWith("#EXTINF:")) {

                            val artists =
                                rawLine.substringAfter("#EXTINF:").substringAfter(',').substringBefore(" - ").split(';')
                            val title = rawLine.substringAfter("#EXTINF:").substringAfter(',').substringAfter(" - ")

                            val mockSong = Song(
                                song = SongEntity(
                                    id = "",
                                    title = title,
                                ),
                                unorderedArtists = artists.map { ArtistEntity("", it) },
                            )
                            songs.add(mockSong)

                        }
                    }
                }
            }
        }

        if (songs.isEmpty()) {
            Toast.makeText(
                context,
                appText(R.string.txt_no_songs_found_invalid_file),
                Toast.LENGTH_SHORT
            ).show()
        }
        return songs
    }

    companion object {
        const val SETTINGS_FILENAME = "settings.preferences_pb"
        const val MOVIES_BACKUP_ENTRY = "movies/cloudstream_backup.json"
    }
}
