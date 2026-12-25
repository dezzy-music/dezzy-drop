// MomentQueue.kt: a song that starts at a given second, followed by its radio

package com.mochyy.mochymusic.playback.queues

import androidx.media3.common.MediaItem
import com.mochyy.mochymusic.extensions.toMediaItem
import com.mochyy.mochymusic.models.MediaMetadata
import com.mochyy.mochymusic.module.catalog.WatchEndpoint

/** [positionMs] is asked for at the last moment, so a song sounding outside goes on right where it is. */
class MomentQueue(private val song: MediaMetadata, private val positionMs: () -> Long) : Queue {
    private val radio = YouTubeQueue(WatchEndpoint(videoId = song.id), song)

    // with one the player would start the song from the beginning while the rest loads
    override val preloadItem: MediaMetadata? = null

    override suspend fun getInitialStatus(): Queue.Status {
        val status = runCatching { radio.getInitialStatus() }.getOrNull()
        val index = status?.items?.indexOfFirst { it.mediaId == song.id } ?: -1
        // with no internet the song plays alone
        return if (status == null || index < 0) {
            Queue.Status(title = song.title, items = listOf(song.toMediaItem()), mediaItemIndex = 0, position = positionMs())
        } else {
            status.copy(mediaItemIndex = index, position = positionMs())
        }
    }

    override fun hasNextPage(): Boolean = radio.hasNextPage()

    override suspend fun nextPage(): List<MediaItem> = radio.nextPage()
}
