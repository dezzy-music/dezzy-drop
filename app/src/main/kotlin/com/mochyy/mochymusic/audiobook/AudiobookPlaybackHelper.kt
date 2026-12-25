package com.mochyy.mochymusic.audiobook

import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import com.mochyy.mochymusic.modules.web.sectionRegistry
import com.mochyy.mochymusic.playback.PlayerConnection
import com.mochyy.mochymusic.podcast.podcastLink
import com.mochyy.mochymusic.radio.radioOffline
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

internal data class AudiobookSelection(
    val book: Audiobook,
    val items: List<MediaItem>,
    val start: Int,
    val positionMs: Long,
    val speed: Float,
)

internal object AudiobookPlayback {
    private val active = MutableStateFlow<Audiobook?>(null)
    val book = active.asStateFlow()

    fun select(book: Audiobook) { active.value = book }
    fun clear() { active.value = null }
}

object AudiobookPlaybackHelper {
    internal suspend fun playBook(
        playerConnection: PlayerConnection,
        repository: AudiobookRepository,
        book: Audiobook,
        startChapterIndex: Int,
        startPositionMs: Long,
        speed: Float = 1f,
    ): Boolean {
        if (book.chapters.isEmpty()) return false
        val wanted = startChapterIndex.coerceIn(0, book.chapters.lastIndex)
        val context = playerConnection.context
        val selection = withContext(Dispatchers.IO) {
            val offline = radioOffline(context)
            val allowsPlayback = audiobookModuleId(book.id)?.let { sectionRegistry(context).permitsSectionMedia(it, saving = false) } ?: true
            val available = book.chapters.mapNotNull { chapter ->
                val local = AudiobookDownloads.localFile(context, book, chapter)
                val legacy = AudiobookDownloads.legacyCacheId(book, chapter)
                    ?.takeIf(playerConnection.service::hasLegacyAudiobookAudio)
                val remote = podcastLink(chapter.audioUrl)
                val content = chapter.audioUrl.toUri().takeIf { it.scheme == "content" }
                val uri = local?.toUri() ?: content ?: remote?.toUri()
                if (uri == null || (offline || !allowsPlayback) && local == null && content == null && legacy == null) {
                    return@mapNotNull null
                }
                val metadata = MediaMetadata.Builder().setTitle(chapter.title)
                    .setArtist(book.author).setAlbumTitle(book.title).setArtworkUri(book.coverUrl?.toUri())
                    .setMediaType(MediaMetadata.MEDIA_TYPE_AUDIO_BOOK_CHAPTER).setIsPlayable(true).build()
                chapter.index to MediaItem.Builder().setMediaId(audiobookChapterMediaId(book.id, chapter.index))
                    .setUri(uri).setCustomCacheKey(legacy.takeIf { local == null && content == null })
                    .setMediaMetadata(metadata).build()
            }
            val index = available.indexOfFirst { it.first == wanted }
            if (index < 0) return@withContext null
            // Stop at the first missing chapter so partial offline books do not silently skip ahead.
            var first = index
            while (first > 0 && available[first - 1].first + 1 == available[first].first) first--
            var last = index
            while (last < available.lastIndex && available[last].first + 1 == available[last + 1].first) last++
            val playable = available.subList(first, last + 1)
            val length = book.chapters[wanted].durationMs
            val position = if (length > 0L) startPositionMs.coerceIn(0L, length) else startPositionMs.coerceAtLeast(0L)
            AudiobookSelection(book, playable.map { it.second }, index - first, position, speed)
        } ?: return false
        repository.keepBook(book)
        playerConnection.service.playAudiobook(selection)
        return true
    }

}
