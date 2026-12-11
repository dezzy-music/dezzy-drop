package com.mochyy.mochymusic.audiobook

import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import com.mochyy.mochymusic.playback.PlayerConnection
import com.mochyy.mochymusic.playback.queues.ListQueue

object AudiobookPlaybackHelper {

    fun playBook(
        playerConnection: PlayerConnection,
        book: Audiobook,
        startChapterIndex: Int,
        startPositionMs: Long,
        speed: Float = 1.0f,
    ) {
        if (book.chapters.isEmpty()) return
        val safeIdx = startChapterIndex.coerceIn(0, book.chapters.lastIndex)
        val items = book.chapters.map { chapter ->
            val mediaId = audiobookChapterMediaId(book.id, chapter.index)
            val meta = MediaMetadata.Builder()
                .setTitle(chapter.title)
                .setArtist(book.author)
                .setAlbumTitle(book.title)
                .setArtworkUri(book.coverUrl?.toUri())
                .build()
            MediaItem.Builder()
                .setMediaId(mediaId)
                .setUri(chapter.audioUrl.toUri())
                .setCustomCacheKey(mediaId)
                .setMediaMetadata(meta)
                .build()
        }

        // Stop DJ session if active so it never talks over an audiobook
        runCatching { playerConnection.service.djSession.stop() }
        playerConnection.player.shuffleModeEnabled = false

        playerConnection.playQueue(
            ListQueue(
                title = book.title,
                items = items,
                startIndex = safeIdx,
                position = startPositionMs.coerceAtLeast(0L),
                disableShuffle = true,
            )
        )
        if (speed != 1.0f) {
            runCatching { playerConnection.player.setPlaybackSpeed(speed.coerceIn(0.5f, 3.0f)) }
        }
    }
}
