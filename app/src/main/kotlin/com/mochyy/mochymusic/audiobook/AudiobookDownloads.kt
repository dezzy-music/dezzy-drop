package com.mochyy.mochymusic.audiobook

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.modules.web.sectionRegistry
import com.mochyy.mochymusic.playback.SpokenDownloadResult
import com.mochyy.mochymusic.playback.downloadSpokenAudio
import com.mochyy.mochymusic.playback.spokenAudioOnWifi
import com.mochyy.mochymusic.playback.spokenDownloadNotification
import com.mochyy.mochymusic.podcast.PodcastLibrary
import com.mochyy.mochymusic.podcast.podcastId
import com.mochyy.mochymusic.utils.OfflineMode
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.File
import java.io.IOException
import java.net.URI

@EntryPoint
@InstallIn(SingletonComponent::class)
interface AudiobookWorkEntryPoint {
    fun audiobookRepository(): AudiobookRepository
}

internal object AudiobookDownloads {
    const val Tag = "dezzy-audiobooks-download"
    const val BookTag = "dezzy-audiobook:"
    const val InputBook = "audiobook"
    private val changes = MutableStateFlow(0)
    val revision = changes.asStateFlow()

    suspend fun enqueue(context: Context, book: Audiobook, repository: AudiobookRepository) {
        if (book.chapters.none { it.audioUrl.startsWith("https://") || it.audioUrl.startsWith("http://") }) return
        if (!permitsSaving(context, book.id)) throw IOException(context.getString(R.string.lib_transfer_failed_no_source))
        repository.keepBook(book)
        val wifi = PodcastLibrary.load(context).index.settings.wifiOnly
        val constraint = Constraints.Builder().setRequiredNetworkType(
            if (wifi) NetworkType.UNMETERED else NetworkType.CONNECTED,
        ).build()
        val tag = BookTag + book.id
        WorkManager.getInstance(context).enqueueUniqueWork(tag, ExistingWorkPolicy.KEEP,
            OneTimeWorkRequestBuilder<AudiobookDownloadWorker>()
                .setInputData(workDataOf(InputBook to book.id)).setConstraints(constraint).addTag(Tag).addTag(tag).build())
    }

    fun cancel(context: Context, bookId: String) {
        WorkManager.getInstance(context).cancelUniqueWork(BookTag + bookId)
    }

    suspend fun remove(context: Context, book: Audiobook) = withContext(Dispatchers.IO) {
        val dir = directory(context, book.id)
        dir.listFiles()?.filter { it.extension == "audio" }?.forEach { it.delete() }
        changed()
    }

    fun localFile(context: Context, book: Audiobook, chapter: AudiobookChapter): File? {
        if (chapter.audioUrl.startsWith("file:")) {
            val local = runCatching { File(URI(chapter.audioUrl)) }.getOrNull()
            if (local != null && local.isFile && local.length() > 0L) return local
        }
        return target(context, book.id, chapter.id).takeIf { it.isFile && it.length() > 0L }
    }

    fun count(context: Context, book: Audiobook, legacy: (String) -> Boolean = { false }): Int =
        book.chapters.count { localFile(context, book, it) != null || legacyCacheId(book, it)?.let(legacy) == true }

    fun legacyCacheId(book: Audiobook, chapter: AudiobookChapter): String? =
        (chapter.legacyIndex ?: chapter.index.takeIf { book.source == AudiobookSource.LIBRIVOX })
            ?.let { audiobookChapterMediaId(book.id, it) }

    fun changed() { changes.update { it + 1 } }

    fun permitsSaving(context: Context, bookId: String): Boolean =
        audiobookModuleId(bookId)?.let { sectionRegistry(context).permitsSectionMedia(it, saving = true) } ?: true

    fun target(context: Context, bookId: String, chapterId: String): File =
        File(directory(context, bookId), podcastId(chapterId) + ".audio")

    private fun directory(context: Context, bookId: String): File =
        File(context.filesDir, "audiobooks/downloads/${podcastId(bookId)}")
}

class AudiobookDownloadWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val context = applicationContext
        val id = inputData.getString(AudiobookDownloads.InputBook) ?: return@withContext Result.failure()
        val repository = EntryPointAccessors.fromApplication(context, AudiobookWorkEntryPoint::class.java).audiobookRepository()
        repository.load()
        val book = repository.knownBook(id) ?: return@withContext Result.failure()
        if (book.chapters.isEmpty()) return@withContext Result.failure()
        if (!AudiobookDownloads.permitsSaving(context, id)) return@withContext Result.failure()
        PodcastLibrary.load(context)
        fun canDownload() = !OfflineMode.isOn &&
            (!PodcastLibrary.library.value.index.settings.wifiOnly || context.spokenAudioOnWifi())
        if (!canDownload()) return@withContext Result.retry()
        try {
            setForeground(spokenDownloadNotification("dezzy-audiobook-downloads", R.string.ab_tab_audiobooks,
                R.string.ab_downloading, book.title, R.string.book_cancel, 80_000))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Timber.w(e, "Audiobook download notification unavailable")
        }
        try {
            for (chapter in book.chapters) {
                coroutineContext.ensureActive()
                if (AudiobookDownloads.localFile(context, book, chapter) != null) continue
                if (!AudiobookDownloads.permitsSaving(context, id)) return@withContext Result.failure()
                if (!canDownload()) return@withContext Result.retry()
                val target = AudiobookDownloads.target(context, id, chapter.id)
                val temp = File.createTempFile("chapter-", ".part", target.parentFile?.apply { mkdirs() })
                try {
                    when (downloadSpokenAudio(chapter.audioUrl, temp) { canDownload() && AudiobookDownloads.permitsSaving(context, id) }) {
                        SpokenDownloadResult.Retry -> return@withContext if (AudiobookDownloads.permitsSaving(context, id)) Result.retry() else Result.failure()
                        SpokenDownloadResult.Unavailable -> return@withContext Result.failure()
                        SpokenDownloadResult.Complete -> Unit
                    }
                    coroutineContext.ensureActive()
                    if (!AudiobookDownloads.permitsSaving(context, id)) return@withContext Result.failure()
                    if (temp.length() <= 0 || !temp.renameTo(target)) return@withContext Result.failure()
                    AudiobookDownloads.changed()
                } finally {
                    temp.delete()
                }
            }
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Timber.w(e, "Could not download audiobook")
            if (runAttemptCount >= 4) Result.failure() else Result.retry()
        }
    }
}
