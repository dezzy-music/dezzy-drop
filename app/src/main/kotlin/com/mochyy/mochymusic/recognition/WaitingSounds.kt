// WaitingSounds.kt: sounds heard with no internet (or that nobody knew) wait here and are searched by themselves later

package com.mochyy.mochymusic.recognition

import android.app.PendingIntent
import android.content.Context
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.utils.AppIcons
import com.mochyy.mochymusic.utils.OfflineMode
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.TimeUnit

internal object WaitingSounds {
    private const val Name = "dezzy-recognize-waiting"
    private const val NameLater = "dezzy-recognize-waiting-later"

    // 20 seconds take 640 KB
    private const val Most = 20

    /** Searched this many times without a match, a sound is let go. */
    const val MaxTries = 3

    private val _count = MutableStateFlow(0)
    val count: StateFlow<Int> = _count.asStateFlow()

    private fun folder(context: Context) = File(context.filesDir, "recognize/waiting")

    /** The sounds waiting, oldest first. A name says when it was heard and how many times it has been searched. */
    fun files(context: Context): List<File> =
        folder(context).listFiles()?.filter { it.extension == "pcm" }?.sortedBy { it.name }.orEmpty().also { _count.value = it.size }

    suspend fun add(context: Context, samples: ShortArray, later: Boolean) = withContext(Dispatchers.IO) {
        val folder = folder(context).apply { mkdirs() }
        val name = "${System.currentTimeMillis()}_0"
        val part = File(folder, "$name.part")
        part.writeBytes(ByteBuffer.allocate(samples.size * 2).order(ByteOrder.LITTLE_ENDIAN).also { it.asShortBuffer().put(samples) }.array())
        part.renameTo(File(folder, "$name.pcm"))
        files(context).dropLast(Most).forEach { it.delete() }
        files(context)
        schedule(context, later)
    }

    fun read(file: File): ShortArray {
        val shorts = ByteBuffer.wrap(file.readBytes()).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        return ShortArray(shorts.remaining()).also { shorts.get(it) }
    }

    fun triesOf(file: File): Int = file.nameWithoutExtension.substringAfter('_', "0").toIntOrNull() ?: 0

    fun tried(file: File) {
        val tries = triesOf(file) + 1
        if (tries >= MaxTries) file.delete()
        else file.renameTo(File(file.parentFile, "${file.name.substringBefore('_')}_$tries.pcm"))
    }

    /** Searches them as soon as there is internet, or in a few hours when the server already said it doesn't know them. */
    fun schedule(context: Context, later: Boolean, fromWork: Boolean = false) {
        WorkManager.getInstance(context).enqueueUniqueWork(
            if (later) NameLater else Name,
            // the job that asks for the next one must not cancel itself
            if (fromWork) ExistingWorkPolicy.APPEND_OR_REPLACE else ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<WaitingSoundsWorker>()
                .setInitialDelay(if (later) 6 * 60L else 0L, TimeUnit.MINUTES)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build(),
        )
    }
}

class WaitingSoundsWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val context = applicationContext
        val search = EntryPointAccessors.fromApplication(context, RecognitionWorkEntryPoint::class.java).songSearch()
        for (file in WaitingSounds.files(context)) {
            if (OfflineMode.isOn) return@withContext Result.retry()
            val samples = runCatching { WaitingSounds.read(file) }.getOrNull()?.takeIf { it.isNotEmpty() }
            if (samples == null) {
                file.delete()
                continue
            }
            val sound = HeardSound(samples, SystemClock.elapsedRealtime())
            var answer: SearchAnswer = SearchAnswer.NoMatch
            for (treatment in Treatments) {
                answer = search.onServer(sound, treatment)
                if (answer !is SearchAnswer.NoMatch) break
            }
            when (val last = answer) {
                is SearchAnswer.Found -> {
                    val id = search.remember(last.result)
                    file.delete()
                    tell(context, id, last.result.title, last.result.artist)
                }
                SearchAnswer.NoMatch -> WaitingSounds.tried(file)
                SearchAnswer.Unreachable -> {
                    WaitingSounds.files(context)
                    return@withContext Result.retry()
                }
            }
        }
        if (WaitingSounds.files(context).isNotEmpty()) WaitingSounds.schedule(context, later = true, fromWork = true)
        Result.success()
    }

    private fun tell(context: Context, historyId: Long, title: String, artist: String) {
        RecognizeNotices.ensureChannels(context)
        val open = PendingIntent.getActivity(
            context,
            historyId.toInt(),
            RecognizeIntents.open(context, historyId),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notice = NotificationCompat.Builder(context, RecognizeNotices.ResultChannel)
            .setContentTitle(title)
            .setContentText(context.getString(R.string.recon_waiting_found, artist))
            .setContentIntent(open)
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
        // without the notification permission this does nothing; the song is in the history anyway
        runCatching { NotificationManagerCompat.from(context).notify("recognize-later", historyId.toInt(), AppIcons.applySmallIcon(notice, context).build()) }
    }

    private companion object {
        val Treatments = listOf(Treatment(12_000), Treatment(12_000, clean = true), Treatment(12_000, speed = 1.25), Treatment(12_000, speed = 0.85))
    }
}
