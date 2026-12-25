// Ported from Seal (github.com/JunkFood02/Seal), GPL-3.0, adapted for Dezzy.
// Improvements marked "Seal Plus" are adapted from Seal Plus (github.com/MaheshTechnicals/Sealplus), GPL-3.0.
// Seal's Task.kt, TaskFactory.kt and DownloaderV2.kt: a list of tasks, at most three running at once,
// cancel, retry/resume, and a backup of unfinished tasks. Seal keeps the backup in MMKV, Dezzy in a JSON file.
package com.mochyy.mochymusic.downloader.seal

import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.text.format.Formatter
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import java.io.File
import java.security.MessageDigest
import java.util.UUID

@Serializable
sealed interface SealTaskType {
    @Serializable data object Url : SealTaskType
    @Serializable data class Playlist(val index: Int) : SealTaskType
    @Serializable data class Command(val template: CommandTemplate) : SealTaskType
    /** A Pinterest still image. */
    @Serializable data class Image(val imageUrl: String) : SealTaskType
    /** Only the picture of a video, in its best size (Seal Plus). */
    @Serializable data object Thumbnail : SealTaskType
}

@Serializable
data class SealTask(
    val url: String,
    val type: SealTaskType = SealTaskType.Url,
    val preferences: DownloadPreferences,
    val title: String = "",
    val thumbnail: String = "",
    val playlistUrl: String = "",
    val id: String = UUID.randomUUID().toString(),
    val created: Long = System.currentTimeMillis(),
    /** Set in the backup only: it was waiting its turn, so it goes back to the queue on the next start. */
    val queued: Boolean = false,
)

/** Seal Plus: what was waiting keeps its place after the app is closed; what was running can be resumed. */
internal fun SealTask.restoredState(): SealState = if (queued) SealState.Queued else SealState.Canceled(null)

/** Seal Plus: yt-dlp reports many times per second; the screen only needs a few. */
internal class SealThrottle(private val intervalMs: Long) {
    private var last: Long? = null

    fun allow(now: Long): Boolean {
        val before = last
        if (before != null && now - before < intervalMs) return false
        last = now
        return true
    }
}

sealed interface SealState {
    data object Queued : SealState
    data object WaitingWifi : SealState
    data object Fetching : SealState
    data class Running(val progress: Float, val detail: String) : SealState
    data class Canceled(val progress: Float?) : SealState
    data class Error(val kind: SealErrorKind, val message: String) : SealState
    data class Completed(val records: List<SealRecord>) : SealState
}

val SealState.active: Boolean
    get() = this is SealState.Queued || this is SealState.WaitingWifi || this is SealState.Fetching || this is SealState.Running

data class SealItem(val task: SealTask, val state: SealState, val info: VideoInfo? = null, val log: String = "") {
    val title: String get() = info?.title?.takeIf { it.isNotBlank() } ?: task.title.ifBlank { task.url }
    val thumbnail: String? get() = info?.thumbnail ?: task.thumbnail.ifBlank { null }
}

/** Stopped tasks worth trying again; "already downloaded" would only fail again. */
val SealItem.canRetry: Boolean
    get() = when (val state = state) {
        is SealState.Canceled -> true
        is SealState.Error -> state.kind != SealErrorKind.Archive
        else -> false
    }

/** The last command run, for the "Última ejecución" box. */
data class SealLastRun(val text: String, val ok: Boolean)

object SealDownloader {
    const val MAX_CONCURRENCY = 3
    private const val LOG_LIMIT = 60_000
    private const val PROGRESS_INTERVAL_MS = 200L
    private val progressDetails = Regex("""[\d.]+\s*[KMGT]i?B.*""")

    private lateinit var app: Context
    private var ready = false
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val jobs = java.util.concurrent.ConcurrentHashMap<String, Job>()
    private var waitJob: Job? = null

    private val mutableItems = MutableStateFlow<List<SealItem>>(emptyList())
    val items: StateFlow<List<SealItem>> = mutableItems

    private val mutableLastRun = MutableStateFlow<SealLastRun?>(null)
    val lastRun: StateFlow<SealLastRun?> = mutableLastRun

    @Synchronized
    fun init(context: Context) {
        if (ready) return
        app = context.applicationContext
        SealStore.init(app)
        restore()
        ready = true
        if (mutableItems.value.any { it.state is SealState.Queued }) pump()
    }

    // ---- creating tasks (Seal: TaskFactory)

    fun enqueue(task: SealTask, info: VideoInfo? = null) = enqueueAll(listOf(SealItem(task, SealState.Queued, info)))

    /** Seal Plus: several links at once. */
    fun enqueueTasks(tasks: List<SealTask>) = enqueueAll(tasks.map { SealItem(it, SealState.Queued) })

    private fun enqueueAll(added: List<SealItem>) {
        mutableItems.update { it + added }
        persist()
        pump()
    }

    fun cancel(id: String) {
        val item = mutableItems.value.firstOrNull { it.task.id == id } ?: return
        val progress = (item.state as? SealState.Running)?.progress?.takeIf { it >= 0 }
        if (item.state.active) {
            set(id) { it.copy(state = SealState.Canceled(progress)) }
            jobs.remove(id)?.cancel()
            SealEngine.cancelProcess(id)
            persist()
            pump()
        }
    }

    fun cancelAll() = mutableItems.value.filter { it.state.active }.forEach { cancel(it.task.id) }

    /** Resume: the work folder is kept, yt-dlp continues the partial file. */
    fun retry(id: String) {
        val item = mutableItems.value.firstOrNull { it.task.id == id } ?: return
        if (item.state is SealState.Canceled || item.state is SealState.Error) {
            set(id) { it.copy(state = SealState.Queued) }
            persist()
            pump()
        }
    }

    /** Seal Plus: one tap for everything that failed or was canceled. */
    fun retryAll() {
        mutableItems.update { list -> list.map { if (it.canRetry) it.copy(state = SealState.Queued) else it } }
        persist()
        pump()
    }

    fun remove(id: String) {
        cancel(id)
        mutableItems.update { list -> list.filterNot { it.task.id == id } }
        workRoot(id).deleteRecursively()
        persist()
    }

    fun clearFinished() {
        mutableItems.update { list -> list.filter { it.state.active || it.state is SealState.Error || it.state is SealState.Canceled } }
        persist()
    }

    // ---- scheduler (Seal: DownloaderV2Impl)

    @Synchronized
    private fun pump() {
        if (!ready) return
        val allowed = SealPrefs.isNetworkAvailableForDownload(app)
        var running = jobs.size
        var started = false
        mutableItems.value.filter { it.state is SealState.Queued || it.state is SealState.WaitingWifi }.sortedBy { it.task.created }
            .forEach { item ->
                if (!allowed && item.task.type !is SealTaskType.Image) {
                    set(item.task.id) { it.copy(state = SealState.WaitingWifi) }
                } else if (running < MAX_CONCURRENCY && !jobs.containsKey(item.task.id)) {
                    running++
                    started = true
                    set(item.task.id) { it.copy(state = SealState.Fetching) }
                    val job = scope.launch(Dispatchers.IO, start = CoroutineStart.LAZY) { runTask(item.task.id) }
                    jobs[item.task.id] = job
                    job.start()
                } else if (item.state is SealState.WaitingWifi) {
                    set(item.task.id) { it.copy(state = SealState.Queued) }
                }
            }
        // The backup must know what already left the queue, so it is not started by itself after a crash.
        if (started) persist()
        if (mutableItems.value.any { it.state is SealState.WaitingWifi } && waitJob?.isActive != true) {
            waitJob = scope.launch { delay(4000); pump() }
        }
        if (mutableItems.value.any { it.state.active }) startService()
    }

    private fun startService() {
        runCatching { ContextCompat.startForegroundService(app, Intent(app, SealDownloadService::class.java)) }
    }

    private fun set(id: String, change: (SealItem) -> SealItem) {
        mutableItems.update { list -> list.map { if (it.task.id == id) change(it) else it } }
    }

    private fun item(id: String) = mutableItems.value.firstOrNull { it.task.id == id }

    private suspend fun runTask(id: String) {
        val task = item(id)?.task ?: return
        val own = currentCoroutineContext()[Job]
        try {
            val records = when (val type = task.type) {
                is SealTaskType.Image -> downloadImage(task, type.imageUrl, task.title, "Pinterest")
                SealTaskType.Thumbnail -> downloadThumbnail(task)
                is SealTaskType.Command -> runCommand(task, type)
                else -> runDownload(task)
            }
            set(id) { it.copy(state = SealState.Completed(records)) }
            workRoot(id).deleteRecursively()
        } catch (cancel: CancellationException) {
            // resumed right away: the state already belongs to the new run
            if (jobs[id] === own && item(id)?.state?.active == true) set(id) { it.copy(state = SealState.Canceled(null)) }
            throw cancel
        } catch (error: Exception) {
            val kind = SealEngine.classify(error)
            if (kind == SealErrorKind.Archive) workRoot(id).deleteRecursively()
            set(id) { it.copy(state = SealState.Error(kind, error.message.orEmpty().take(600))) }
        } finally {
            if (own != null) jobs.remove(id, own)
            persist()
            pump()
        }
    }

    // ---- the three kinds of task

    private suspend fun runDownload(task: SealTask): List<SealRecord> {
        val id = task.id
        val type = task.type
        val index = (type as? SealTaskType.Playlist)?.index
        val info = item(id)?.info ?: SealEngine.fetchVideo(app, task.url, index, task.preferences, id)
            .also { fetched -> set(id) { it.copy(info = fetched) } }
        val (out, temp) = workDirs(id)
        val args = SealOptions.downloadArgs(
            info, task.playlistUrl, index ?: 0, task.preferences, SealEngine.env(app), out.absolutePath, temp.absolutePath,
        )
        run(task, listOf(task.url), args, captureLog = false)
        return publishAll(task, info, out)
    }

    private suspend fun runCommand(task: SealTask, type: SealTaskType.Command): List<SealRecord> {
        val id = task.id
        val (out, temp) = workDirs(id)
        val urls = SealOptions.splitUrls(task.url)
        require(urls.isNotEmpty())
        val args = SealOptions.commandArgs(type.template, task.preferences, SealEngine.env(app), out.absolutePath, temp.absolutePath)
        try {
            run(task, urls, args, captureLog = true)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            mutableLastRun.value = SealLastRun(item(id)?.log.orEmpty(), false)
            writeLastRun()
            throw error
        }
        mutableLastRun.value = SealLastRun(item(id)?.log.orEmpty(), true)
        writeLastRun()
        return publishAll(task, null, out)
    }

    /** Seal Plus: the name comes from the video's information, the picture is the biggest one there is. */
    private suspend fun downloadThumbnail(task: SealTask): List<SealRecord> {
        val id = task.id
        if (SealPins.isPinterest(task.url)) {
            SealPins.inspect(task.url)?.let { return downloadImage(task, it.imageUrl, it.title, "Pinterest") }
        }
        val youtubeId = SealThumbnails.youtubeId(task.url)
        val info = item(id)?.info ?: try {
            SealEngine.fetchVideo(app, task.url, null, task.preferences, id).also { fetched -> set(id) { it.copy(info = fetched) } }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (error: Exception) {
            // A YouTube picture can be found without the video's information.
            if (youtubeId == null) throw error else null
        }
        val picture = SealThumbnails.best(youtubeId, info?.thumbnail) ?: error("No thumbnail")
        val title = info?.title?.takeIf { it.isNotBlank() } ?: youtubeId ?: "Dezzy"
        return downloadImage(task, picture, title, info?.extractorKey?.takeIf { it.isNotBlank() } ?: "Youtube")
    }

    private suspend fun downloadImage(task: SealTask, imageUrl: String, name: String, extractor: String): List<SealRecord> {
        val (out, _) = workDirs(task.id)
        val file = File(out, "image")
        val mime = if (extractor == "Pinterest") SealPublisher.downloadPin(imageUrl, file) else SealPublisher.downloadThumbnail(imageUrl, file)
        val extension = SealPublisher.ImageExtensions[mime] ?: "jpg"
        val title = name.ifBlank { extractor }
        val uri = SealPublisher.publishMedia(app, title, extension, mime, "") { file.inputStream() }
        val record = SealRecord(
            id = task.id, title = title, url = task.url, thumbnail = imageUrl, target = uri.toString(),
            kind = SEAL_KIND_IMAGE, detail = extension.uppercase(), extractor = extractor,
        )
        if (!task.preferences.privateMode) SealStore.addRecord(record)
        return listOf(record)
    }

    private suspend fun run(task: SealTask, urls: List<String>, args: SealArgs, captureLog: Boolean) {
        val id = task.id
        var last = -1f
        val log = StringBuffer()
        val progressThrottle = SealThrottle(PROGRESS_INTERVAL_MS)
        val logThrottle = SealThrottle(PROGRESS_INTERVAL_MS)
        try {
          SealEngine.execute(app, urls, args, id) { percent, _, line ->
            val now = SystemClock.elapsedRealtime()
            if (captureLog && line.isNotBlank() && log.length < LOG_LIMIT) {
                log.appendLine(line.trim())
                if (logThrottle.allow(now)) set(id) { it.copy(log = log.toString()) }
            }
            if (percent != last && (percent >= 100f || progressThrottle.allow(now))) {
                last = percent
                val detail = progressDetails.find(line)?.value.orEmpty()
                // a late line of a canceled download must not bring it back
                set(id) { if (!it.state.active) it else it.copy(state = SealState.Running(if (percent < 0) -1f else (percent / 100f).coerceIn(0f, 1f), detail)) }
            }
          }
        } finally {
            if (captureLog) set(id) { it.copy(log = log.toString()) }
        }
    }

    // ---- publishing (Seal moves files to a folder; Dezzy publishes them with MediaStore)

    private suspend fun publishAll(task: SealTask, info: VideoInfo?, out: File): List<SealRecord> = withContext(Dispatchers.IO) {
        val files = out.walkTopDown().filter { it.isFile }.toList()
        val prefs = task.preferences
        val records = ArrayList<SealRecord>()
        val media = files.filter { it.extension.lowercase() in SealPublisher.AudioExtensions + SealPublisher.VideoExtensions }
        require(media.isNotEmpty() || files.any { it.extension.lowercase() in SealPublisher.SubtitleExtensions }) { "Missing output" }
        media.forEachIndexed { index, file ->
            val folder = file.parentFile?.relativeTo(out)?.path.orEmpty()
            val title = file.nameWithoutExtension
            val audio = file.extension.lowercase() in SealPublisher.AudioExtensions
            val published = SealPublisher.publish(app, file, title, folder, prefs, task.id + index, audio)
            val record = SealRecord(
                id = if (index == 0) task.id else "${task.id}#$index",
                title = if (media.size == 1) info?.title?.takeIf { it.isNotBlank() } ?: title else title,
                author = info?.uploader.orEmpty(), url = task.url, thumbnail = info?.thumbnail.orEmpty(),
                target = published.target, kind = published.kind, detail = detailFor(file, info, published.kind),
                extractor = info?.extractorKey.orEmpty(), fromPlaylist = task.type is SealTaskType.Playlist,
            )
            if (!prefs.privateMode) SealStore.addRecord(record)
            records += record
        }
        // Subtitles and pictures that were asked for are kept next to the downloads.
        files.filter { it !in media }.forEach { file ->
            val extension = file.extension.lowercase()
            val wanted = (extension in SealPublisher.SubtitleExtensions && !prefs.embedSubtitle) ||
                (extension in SealPublisher.SubtitleExtensions && prefs.keepSubtitle) ||
                (extension == "png" && prefs.createThumbnail)
            if (wanted && !prefs.privateDirectory) {
                SealPublisher.publishExtra(app, file, file.nameWithoutExtension, file.parentFile?.relativeTo(out)?.path.orEmpty())
            }
        }
        records
    }

    private fun detailFor(file: File, info: VideoInfo?, kind: String): String {
        val size = Formatter.formatShortFileSize(app, file.length())
        val extension = file.extension.uppercase()
        val quality = if (kind == SEAL_KIND_VIDEO) {
            (info?.requestedDownloads?.firstOrNull()?.height ?: info?.height)?.toInt()?.takeIf { it > 0 }?.let { "${it}p" }
        } else null
        return listOfNotNull(quality ?: extension, size).joinToString(" · ")
    }

    // ---- files

    private fun hash(id: String) = MessageDigest.getInstance("SHA-1").digest(id.toByteArray()).joinToString("") { "%02x".format(it) }.take(16)

    private fun workRoot(id: String) = File(SealStore.root(app), "work/${hash(id)}")

    private fun workDirs(id: String): Pair<File, File> {
        val root = workRoot(id)
        return File(root, "out").also { it.mkdirs() } to File(root, "tmp").also { it.mkdirs() }
    }

    // ---- backup of unfinished tasks (Seal: PreferenceUtil.TASK_LIST)

    @Synchronized
    private fun persist() {
        val unfinished = mutableItems.value.filter { it.state !is SealState.Completed }
            .map { it.task.copy(queued = it.state is SealState.Queued || it.state is SealState.WaitingWifi) }
        runCatching { SealStore.writeTasks(SealEngine.json.encodeToString(ListSerializer(SealTask.serializer()), unfinished)) }
    }

    private fun restore() {
        val text = SealStore.readTasks() ?: return
        val tasks = runCatching { SealEngine.json.decodeFromString(ListSerializer(SealTask.serializer()), text) }.getOrNull().orEmpty()
        // What was running when the app closed comes back as canceled, ready to resume; what was waiting goes on waiting.
        mutableItems.value = tasks.map { SealItem(it, it.restoredState()) }
        runCatching { File(SealStore.root(app), "last_run.txt").takeIf { it.isFile }?.readText() }.getOrNull()?.let {
            mutableLastRun.value = SealLastRun(it.removePrefix("ok\n").removePrefix("fail\n"), it.startsWith("ok\n"))
        }
    }

    private fun writeLastRun() {
        val run = mutableLastRun.value ?: return
        runCatching { File(SealStore.root(app), "last_run.txt").writeText((if (run.ok) "ok\n" else "fail\n") + run.text) }
    }
}
