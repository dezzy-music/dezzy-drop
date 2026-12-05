// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.ui.components.library

import com.mochyy.mochymusic.video.data.local.LikedVideoInfo
import com.mochyy.mochymusic.video.data.local.VideoHistoryEntry
import com.mochyy.mochymusic.video.data.model.Video
import com.mochyy.mochymusic.video.data.model.toVideo
import com.mochyy.mochymusic.video.data.video.DownloadedVideo

internal const val LIBRARY_SHELF_ITEM_LIMIT = 20

internal sealed interface LibraryMediaItem {
    val key: String

    data class VideoItem(
        val video: Video,
    ) : LibraryMediaItem {
        override val key: String = "video:${video.id}"
    }

    data class DownloadedVideoItem(
        val download: DownloadedVideo,
    ) : LibraryMediaItem {
        override val key: String = "downloaded-video:${download.video.id}"
    }
}

internal fun VideoHistoryEntry.toLibraryMediaItem(): LibraryMediaItem = LibraryMediaItem.VideoItem(toVideo())

internal fun LikedVideoInfo.toLibraryMediaItem(): LibraryMediaItem = LibraryMediaItem.VideoItem(toVideo())
