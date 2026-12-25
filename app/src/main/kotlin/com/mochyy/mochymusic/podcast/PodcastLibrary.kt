package com.mochyy.mochymusic.podcast

import android.content.Context
import android.util.AtomicFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import timber.log.Timber
import java.io.File

@Serializable
internal data class PodcastProgress(
    val positionMs: Long,
    val durationMs: Long,
    val playedAt: Long,
    val finished: Boolean,
)

@Serializable
internal data class PodcastSettings(
    val wifiOnly: Boolean = true,
    val autoLimit: Int = 3,
    val deletePlayed: Boolean = false,
    val skipSilence: Boolean = false,
)

@Serializable
internal data class PodcastIndex(
    val shows: Map<String, PodcastShow> = emptyMap(),
    val follows: Set<String> = emptySet(),
    val progress: Map<String, PodcastProgress> = emptyMap(),
    val queue: List<String> = emptyList(),
    val inbox: Set<String> = emptySet(),
    val autoFiles: Set<String> = emptySet(),
    val lastCheckedAt: Long = 0,
    val settings: PodcastSettings = PodcastSettings(),
)

internal data class PodcastLibraryState(
    val index: PodcastIndex = PodcastIndex(),
    val byShow: Map<String, List<PodcastEpisode>> = emptyMap(),
    val downloads: Map<String, Long> = emptyMap(),
) {
    val episodes: Map<String, PodcastEpisode> = byShow.values.flatten().associateBy { it.id }
    val followed: List<PodcastShow> = index.follows.mapNotNull(index.shows::get)
    val queued: List<PodcastEpisode> = index.queue.mapNotNull(episodes::get)
}

internal object PodcastLibrary {
    private val json = Json { ignoreUnknownKeys = true }
    private val mutex = Mutex()
    private val refreshMutex = Mutex()
    private val state = MutableStateFlow(PodcastLibraryState())
    val library = state.asStateFlow()
    private var loaded = false

    suspend fun load(context: Context): PodcastLibraryState = locked(context) { it }

    suspend fun saveFeed(context: Context, feed: PodcastFeed, follow: Boolean = false): PodcastShow =
        locked(context) { old ->
            val existing = old.index.shows[feed.show.id]
            val show = feed.show.copy(speed = existing?.speed ?: 1f,
                autoDownload = existing?.autoDownload ?: false, introSeconds = existing?.introSeconds ?: 0)
            val oldEpisodes = old.byShow[show.id].orEmpty()
            val oldIds = oldEpisodes.mapTo(HashSet()) { it.id }
            val episodes = (feed.episodes + oldEpisodes).distinctBy { it.id }.sortedByDescending { it.published }
            val followed = show.id in old.index.follows
            val news = when {
                followed -> feed.episodes.filterNot { it.id in oldIds }
                follow -> episodes.take(3).filterNot { it.id in old.index.progress }
                else -> emptyList()
            }
            val newIndex = old.index.copy(
                shows = old.index.shows + (show.id to show),
                follows = if (follow) old.index.follows + show.id else old.index.follows,
                inbox = old.index.inbox + news.map { it.id },
            )
            write(episodesFile(context, show.id), episodes)
            saveIndex(context, old.copy(byShow = old.byShow + (show.id to episodes)), newIndex)
            show
        }

    suspend fun follow(context: Context, showId: String, enabled: Boolean) {
        change(context) { old ->
            val index = old.index
            if (showId !in index.shows || enabled == (showId in index.follows)) return@change index
            val ids = old.byShow[showId].orEmpty().map { it.id }
            val follows = if (enabled) index.follows + showId else index.follows - showId
            val inbox = if (enabled) index.inbox + ids.filterNot { it in index.progress }.take(3) else index.inbox - ids.toSet()
            index.copy(follows = follows, inbox = inbox)
        }
        PodcastWork.scheduleRefresh(context)
    }

    suspend fun setShow(context: Context, showId: String, transform: (PodcastShow) -> PodcastShow) =
        change(context) { old ->
            val show = old.index.shows[showId] ?: return@change old.index
            old.index.copy(shows = old.index.shows + (showId to transform(show)))
        }

    suspend fun setSettings(context: Context, transform: (PodcastSettings) -> PodcastSettings) =
        change(context) { it.index.copy(settings = transform(it.index.settings)) }

    suspend fun toggleQueue(context: Context, id: String) = change(context) {
        val queue = it.index.queue
        it.index.copy(queue = if (id in queue) queue - id else if (id in it.episodes) queue + id else queue)
    }

    suspend fun removeFromQueue(context: Context, id: String) = change(context) {
        it.index.copy(queue = it.index.queue - id)
    }

    suspend fun clearQueue(context: Context) = change(context) { it.index.copy(queue = emptyList()) }

    suspend fun reorder(context: Context, id: String, target: String) = change(context) { old ->
        val queue = old.index.queue
        val to = queue.indexOf(target)
        if (to < 0 || id == target || id !in queue) return@change old.index
        old.index.copy(queue = queue.toMutableList().apply { remove(id); add(to, id) })
    }

    suspend fun applyOrder(context: Context, requested: List<String>) = change(context) { old ->
        val queue = old.index.queue
        old.index.copy(queue = requested.filter { it in queue } + queue.filterNot { it in requested })
    }

    suspend fun saveProgress(context: Context, id: String, progress: PodcastProgress) = locked(context) { old ->
        if (id !in old.episodes || (old.index.progress[id]?.playedAt ?: 0) > progress.playedAt) return@locked
        val index = old.index.copy(
            progress = old.index.progress + (id to progress),
            inbox = old.index.inbox - id,
            queue = if (progress.finished) old.index.queue - id else old.index.queue,
        )
        saveIndex(context, old, index)
        if (progress.finished && index.settings.deletePlayed && id in old.downloads) {
            deleteLocked(context, state.value, id)
        }
    }

    suspend fun refresh(context: Context): Boolean = refreshMutex.withLock {
        val current = load(context)
        if (current.followed.isEmpty()) return@withLock true
        val now = System.currentTimeMillis()
        if (now - current.index.lastCheckedAt in 0L until 3_600_000L) return@withLock true
        change(context) { it.index.copy(lastCheckedAt = now) }
        var allOk = true
        for (show in current.followed) {
            val outcome = PodcastDirectory.available {
                val feed = PodcastNetwork.feed(context, show.feed)
                saveFeed(context, feed)
            }
            if (outcome.isFailure) {
                allOk = false
                Timber.w(outcome.exceptionOrNull(), "Podcast feed refresh failed")
            }
        }
        PodcastWork.fillAutomaticDownloads(context)
        allOk
    }

    fun downloadFile(context: Context, id: String): File? =
        id.takeIf(::isValidId)?.let { File(downloadDir(context), "$it.audio") }?.takeIf { it.isFile && it.length() > 0L }

    fun newPartial(context: Context, id: String): File {
        require(isValidId(id))
        return File.createTempFile("$id-", ".part", downloadDir(context).apply { mkdirs() })
    }

    suspend fun finishDownload(context: Context, id: String, partial: File, automatic: Boolean): Boolean =
        locked(context) { old ->
            val episode = old.episodes[id] ?: return@locked false
            val show = old.index.shows[episode.showId]
            if (automatic && (show == null || !show.autoDownload || show.id !in old.index.follows)) return@locked false
            val target = File(downloadDir(context), "$id.audio")
            if (partial.length() <= 0L || !partial.renameTo(target)) return@locked false
            val auto = if (automatic) old.index.autoFiles + id else old.index.autoFiles - id
            saveIndex(context, old.copy(downloads = old.downloads + (id to target.length())), old.index.copy(autoFiles = auto))
            true
        }

    suspend fun deleteDownload(context: Context, id: String) = locked(context) { deleteLocked(context, it, id) }

    private fun deleteLocked(context: Context, old: PodcastLibraryState, id: String) {
        if (downloadFile(context, id)?.delete() == false) return
        saveIndex(context, old.copy(downloads = old.downloads - id), old.index.copy(autoFiles = old.index.autoFiles - id))
    }

    private suspend fun change(context: Context, transform: (PodcastLibraryState) -> PodcastIndex) =
        locked(context) { old ->
            val next = transform(old)
            if (next != old.index) saveIndex(context, old, next)
        }

    private suspend fun <T> locked(context: Context, operation: (PodcastLibraryState) -> T): T =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                if (!loaded) {
                    val index = read<PodcastIndex>(indexFile(context)) ?: PodcastIndex()
                    val shows = index.shows.keys.filter(::isValidId)
                    val episodes = shows.associateWith { read<List<PodcastEpisode>>(episodesFile(context, it)).orEmpty() }
                    val downloads = episodes.values.flatten().mapNotNull { episode ->
                        downloadFile(context, episode.id)?.let { episode.id to it.length() }
                    }.toMap()
                    state.value = PodcastLibraryState(index, episodes, downloads)
                    loaded = true
                }
                operation(state.value)
            }
        }

    private fun saveIndex(context: Context, library: PodcastLibraryState, index: PodcastIndex) {
        write(indexFile(context), index)
        state.value = library.copy(index = index)
    }

    private inline fun <reified T> read(file: AtomicFile): T? = try {
        json.decodeFromString(file.readFully().decodeToString())
    } catch (_: java.io.FileNotFoundException) {
        null
    } catch (e: Exception) {
        Timber.w(e, "Could not read podcast data")
        null
    }

    private inline fun <reified T> write(file: AtomicFile, value: T) {
        val output = file.startWrite()
        try {
            output.write(json.encodeToString(value).encodeToByteArray())
            file.finishWrite(output)
        } catch (e: Exception) {
            file.failWrite(output)
            throw e
        }
    }

    private val idPattern = Regex("[0-9a-f]{32}")
    private fun isValidId(value: String) = idPattern.matches(value)
    private fun root(context: Context) = File(context.filesDir, "podcasts")
    private fun indexFile(context: Context) = AtomicFile(File(root(context), "library.json"))
    private fun episodesFile(context: Context, showId: String) = AtomicFile(File(root(context), "episodes/$showId.json"))
    private fun downloadDir(context: Context) = File(root(context), "downloads")
}
