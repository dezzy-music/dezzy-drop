package com.mochyy.mochymusic.podcast

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.modules.web.sectionRegistry
import com.mochyy.mochymusic.playback.SpokenDownloadResult
import com.mochyy.mochymusic.playback.downloadSpokenAudio
import com.mochyy.mochymusic.playback.spokenAudioOnWifi
import com.mochyy.mochymusic.playback.spokenDownloadNotification
import com.mochyy.mochymusic.utils.OfflineMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.IOException
import java.util.concurrent.TimeUnit

internal object PodcastWork {
    private const val Periodic = "dezzy-podcasts-periodic"
    private const val OnOpen = "dezzy-podcasts-on-open"
    const val DownloadTag = "dezzy-podcasts-download"
    const val EpisodeTag = "dezzy-podcast:"
    const val EpisodeKey = "episode"
    const val AutomaticKey = "automatic"

    suspend fun scheduleRefresh(context: Context, appOpened: Boolean = false) {
        val library = PodcastLibrary.load(context)
        val manager = WorkManager.getInstance(context)
        if (library.followed.isEmpty()) {
            manager.cancelUniqueWork(Periodic)
            manager.cancelUniqueWork(OnOpen)
            return
        }
        val connected = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
        manager.enqueueUniquePeriodicWork(Periodic, ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<PodcastRefreshWorker>(6, TimeUnit.HOURS)
                .setInitialDelay(6, TimeUnit.HOURS).setConstraints(connected).build())
        if (appOpened && System.currentTimeMillis() - library.index.lastCheckedAt >= 3_600_000L) {
            manager.enqueueUniqueWork(OnOpen, ExistingWorkPolicy.KEEP,
                OneTimeWorkRequestBuilder<PodcastRefreshWorker>().setConstraints(connected).build())
        }
    }

    suspend fun download(context: Context, id: String, automatic: Boolean = false) {
        val library = PodcastLibrary.load(context)
        if (id in library.downloads || id !in library.episodes) return
        val wifiOnly = library.index.settings.wifiOnly || automatic
        val constraint = Constraints.Builder().setRequiredNetworkType(
            if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED,
        ).build()
        val tag = EpisodeTag + id
        WorkManager.getInstance(context).enqueueUniqueWork(tag, ExistingWorkPolicy.KEEP,
            OneTimeWorkRequestBuilder<PodcastDownloadWorker>()
                .setConstraints(constraint)
                .setInputData(workDataOf(EpisodeKey to id, AutomaticKey to automatic))
                .addTag(tag)
                .addTag(DownloadTag)
                .build())
    }

    suspend fun removeDownload(context: Context, id: String) {
        WorkManager.getInstance(context).cancelUniqueWork(EpisodeTag + id)
        PodcastLibrary.deleteDownload(context, id)
    }

    suspend fun fillAutomaticDownloads(context: Context) {
        val library = PodcastLibrary.load(context)
        val index = library.index
        val wanted = library.followed.filter { it.autoDownload }.flatMap { show ->
            library.byShow[show.id].orEmpty().take(index.settings.autoLimit)
                .filterNot { index.progress[it.id]?.finished == true }
        }.mapTo(HashSet()) { it.id }
        for (id in index.autoFiles - wanted) {
            if (PodcastPlayback.current.value?.episode?.id != id) removeDownload(context, id)
        }
        for (id in wanted - library.downloads.keys) download(context, id, automatic = true)
    }
}

class PodcastRefreshWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result = try {
        if (!OfflineMode.isOn) PodcastLibrary.refresh(applicationContext)
        Result.success()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Timber.w(e, "Could not refresh podcasts")
        Result.retry()
    }
}

class PodcastDownloadWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val id = inputData.getString(PodcastWork.EpisodeKey) ?: return@withContext Result.failure()
        val automatic = inputData.getBoolean(PodcastWork.AutomaticKey, false)
        val state = PodcastLibrary.load(applicationContext)
        val episode = state.episodes[id] ?: return@withContext Result.failure()
        if (id in state.downloads) return@withContext Result.success()
        val modules = sectionRegistry(applicationContext)
        val feed = state.index.shows[episode.showId]?.feed
        fun permitsSaving() = modules.permitsPodcastAddress(episode.audio, saving = true) &&
            (feed == null || modules.permitsPodcastAddress(feed, saving = true))
        if (!permitsSaving()) return@withContext Result.failure()
        if (automatic) {
            val show = state.index.shows[episode.showId]
            val newest = state.byShow[episode.showId].orEmpty().take(state.index.settings.autoLimit)
            if (show == null || !show.autoDownload || show.id !in state.index.follows ||
                newest.none { it.id == id } || state.index.progress[id]?.finished == true
            ) return@withContext Result.success()
        }
        if (!canDownload(automatic)) return@withContext Result.retry()
        val foreground = PodcastDirectory.available {
            setForeground(spokenDownloadNotification("dezzy-podcast-downloads", R.string.podcast_downloads,
                R.string.podcast_download_running, episode.title, R.string.podcast_cancel, 40_000))
        }
        if (foreground.isFailure) Timber.w(foreground.exceptionOrNull(), "Podcast download notification unavailable")
        val temporary = try {
            PodcastLibrary.newPartial(applicationContext, id)
        } catch (e: IOException) {
            Timber.w(e, "Could not create podcast download")
            return@withContext Result.failure()
        }
        try {
            when (downloadSpokenAudio(episode.audio, temporary) { canDownload(automatic) && permitsSaving() }) {
                SpokenDownloadResult.Retry -> return@withContext if (permitsSaving()) Result.retry() else Result.failure()
                SpokenDownloadResult.Unavailable -> return@withContext Result.failure()
                SpokenDownloadResult.Complete -> Unit
            }
            coroutineContext.ensureActive()
            if (!permitsSaving()) return@withContext Result.failure()
            if (PodcastLibrary.finishDownload(applicationContext, id, temporary, automatic)) Result.success() else Result.failure()
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            Timber.w(e, "Could not download podcast")
            if (runAttemptCount >= 4) Result.failure() else Result.retry()
        } finally {
            temporary.delete()
        }
    }

    private fun canDownload(automatic: Boolean): Boolean {
        if (OfflineMode.isOn) return false
        if (!automatic && !PodcastLibrary.library.value.index.settings.wifiOnly) return true
        return applicationContext.spokenAudioOnWifi()
    }
}
