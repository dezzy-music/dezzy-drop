package com.mochyy.mochymusic.podcast

import android.content.Context
import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import com.mochyy.mochymusic.modules.web.sectionRegistry
import com.mochyy.mochymusic.utils.OfflineMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber

private const val PodcastPrefix = "podcast:"

internal fun String?.isPodcastMediaId(): Boolean = this?.startsWith(PodcastPrefix) == true

internal val PodcastEpisode.mediaId: String get() = PodcastPrefix + id

internal data class PlayingPodcast(
    val show: PodcastShow,
    val episode: PodcastEpisode,
    val positionMs: Long,
    val durationMs: Long,
    val embeddedChapters: List<PodcastChapter> = emptyList(),
)

internal data class PodcastSelection(
    val playing: PlayingPodcast,
    val item: MediaItem,
    val speed: Float,
)

internal object PodcastPlayback {
    private val io = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val active = MutableStateFlow<PlayingPodcast?>(null)
    val current = active.asStateFlow()
    private var lastSavedAt = 0L

    suspend fun selection(context: Context, id: String, speed: Float? = null): PodcastSelection? {
        val library = PodcastLibrary.load(context)
        val episode = library.episodes[id] ?: return null
        val show = library.index.shows[episode.showId] ?: return null
        val progress = library.index.progress[id]
        val position = progress?.takeUnless { it.finished }?.positionMs
            ?: (show.introSeconds * 1000L).coerceAtMost((episode.durationMs - 1).takeIf { it >= 0L } ?: Long.MAX_VALUE)
        val duration = progress?.durationMs?.takeIf { it > 0 } ?: episode.durationMs
        val local = withContext(Dispatchers.IO) { PodcastLibrary.downloadFile(context, id) }
        if (local == null) {
            if (OfflineMode.isOn) return null
            val allowed = withContext(Dispatchers.IO) {
                val modules = sectionRegistry(context)
                modules.permitsPodcastAddress(show.feed, saving = false) && modules.permitsPodcastAddress(episode.audio, saving = false)
            }
            if (!allowed) return null
        }
        val metadata = MediaMetadata.Builder().setTitle(episode.title).setArtist(show.title)
            .setAlbumTitle(show.title).setArtworkUri(episode.image?.toUri())
            .setMediaType(MediaMetadata.MEDIA_TYPE_PODCAST_EPISODE).setIsPlayable(true).build()
        val item = MediaItem.Builder().setMediaId(episode.mediaId)
            .setUri(local?.toUri() ?: episode.audio.toUri()).setMediaMetadata(metadata).build()
        return PodcastSelection(PlayingPodcast(show, episode, position, duration), item, speed ?: show.speed)
    }

    fun select(podcast: PlayingPodcast) {
        active.value = podcast
    }

    fun clear() {
        active.value = null
    }

    fun position(id: String?, pos: Long, duration: Long) {
        val podcast = active.value?.takeIf { it.episode.mediaId == id } ?: return
        active.value = podcast.copy(positionMs = pos.coerceAtLeast(0L),
            durationMs = duration.takeIf { it > 0L } ?: podcast.durationMs)
    }

    fun chapters(id: String?, chapters: List<PodcastChapter>) {
        val podcast = active.value?.takeIf { it.episode.mediaId == id } ?: return
        if (chapters.isNotEmpty()) active.value = podcast.copy(embeddedChapters = chapters)
    }

    fun persist(context: Context, id: String?, positionMs: Long, durationMs: Long) {
        val progress = progress(id, positionMs, durationMs, finished = false) ?: return
        val app = context.applicationContext
        io.launch {
            try {
                PodcastLibrary.saveProgress(app, progress.first, progress.second)
            } catch (e: Exception) {
                Timber.w(e, "Could not save podcast position")
            }
        }
    }

    suspend fun finish(context: Context, id: String?, positionMs: Long, durationMs: Long) {
        val progress = progress(id, positionMs, durationMs, finished = true) ?: return
        PodcastLibrary.saveProgress(context, progress.first, progress.second)
    }

    private fun progress(id: String?, pos: Long, duration: Long, finished: Boolean): Pair<String, PodcastProgress>? {
        val podcast = active.value?.takeIf { it.episode.mediaId == id } ?: return null
        val length = duration.takeIf { it > 0L } ?: podcast.durationMs
        if (!finished && podcast.positionMs >= length && length > 0L && pos >= length) return null
        lastSavedAt = System.currentTimeMillis().coerceAtLeast(lastSavedAt + 1)
        return podcast.episode.id to PodcastProgress(pos.coerceAtLeast(0L), length, lastSavedAt, finished)
    }
}
