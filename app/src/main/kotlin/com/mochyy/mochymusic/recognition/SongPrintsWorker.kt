// SongPrintsWorker.kt: goes through the songs saved on this phone and leaves their prints ready, so the recognizer works without internet

package com.mochyy.mochymusic.recognition

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.core.net.toUri
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.ContentMetadata
import androidx.media3.exoplayer.offline.Download
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.mochyy.mochymusic.db.MusicDatabase
import com.mochyy.mochymusic.lyrics.AudioPrinter
import com.mochyy.mochymusic.playback.DownloadUtil
import com.mochyy.mochymusic.playback.audio.StreamPcmDecoder
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.util.concurrent.TimeUnit

@EntryPoint
@InstallIn(SingletonComponent::class)
internal interface RecognitionWorkEntryPoint {
    fun downloadUtil(): DownloadUtil
    fun database(): MusicDatabase
    fun songSearch(): SongSearch
}

@OptIn(UnstableApi::class)
class SongPrintsWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result = withContext(Dispatchers.Default) {
        val context = applicationContext
        val tools = EntryPointAccessors.fromApplication(context, RecognitionWorkEntryPoint::class.java)
        val songs = savedSongs(context, tools)
        SongPrints.keepOnly(context, songs.keys)
        val started = SystemClock.elapsedRealtime()
        for ((id, song) in songs) {
            if (SongPrints.has(context, id)) continue
            // android stops a job at ten minutes; the rest of the songs go in the next one
            if (SystemClock.elapsedRealtime() - started > WorkMs) {
                schedule(context, again = true)
                break
            }
            val printer = AudioPrinter()
            val read = try {
                StreamPcmDecoder.decode(song.first, song.second, id, SongLimitUs) { pcm, channels, rate, at -> printer.feed(pcm, channels, rate, at) }
                true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.tag("Recognize").w(e, "couldn't take the prints of a song")
                false
            }
            SongPrints.save(context, id, if (read) printer.finish() else null)
        }
        Result.success()
    }

    // what can be read with no internet: finished downloads and the phone's own song files
    private suspend fun savedSongs(context: Context, tools: RecognitionWorkEntryPoint): Map<String, Pair<DataSource.Factory, Uri>> {
        val downloads = tools.downloadUtil()
        val cache = downloads.downloadCache
        val cached = DataSource.Factory { CacheDataSource(cache, null) }
        val files = DefaultDataSource.Factory(context)
        return buildMap {
            for (download in downloads.downloads.value.values) {
                if (download.state != Download.STATE_COMPLETED) continue
                val id = download.request.id
                val length = ContentMetadata.getContentLength(cache.getContentMetadata(id))
                if (length > 0 && cache.isCached(id, 0, length)) put(id, cached to id.toUri())
            }
            for (song in tools.database().localSongsByRowIdAsc().first()) {
                song.song.localUri?.let { put(song.id, files to it.toUri()) }
            }
        }
    }

    companion object {
        private const val Name = "dezzy-recognize-prints"
        private const val NameAgain = "dezzy-recognize-prints-again"
        private const val WorkMs = 8 * 60_000L

        // a mix of hours would fill the whole job
        private const val SongLimitUs = 15 * 60_000_000L

        /** Asks for the missing prints to be taken when the phone has battery to spare. */
        fun schedule(context: Context, delayMinutes: Long = 0, again: Boolean = false) {
            WorkManager.getInstance(context).enqueueUniqueWork(
                if (again) NameAgain else Name,
                if (again) ExistingWorkPolicy.APPEND_OR_REPLACE else ExistingWorkPolicy.KEEP,
                OneTimeWorkRequestBuilder<SongPrintsWorker>()
                    .setInitialDelay(if (again) 1 else delayMinutes, TimeUnit.MINUTES)
                    .setConstraints(Constraints.Builder().setRequiresBatteryNotLow(true).build())
                    .build(),
            )
        }
    }
}
