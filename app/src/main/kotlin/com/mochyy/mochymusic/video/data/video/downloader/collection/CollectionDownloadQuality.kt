// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow). SPDX-License-Identifier: GPL-3.0-only
package com.mochyy.mochymusic.video.data.video.downloader.collection

import com.mochyy.mochymusic.video.data.local.entity.DownloadWithItems
import com.mochyy.mochymusic.video.data.model.Video
import com.mochyy.mochymusic.video.data.video.DownloadBatchQuality
import com.mochyy.mochymusic.video.data.video.downloader.request.DownloadRequest
import com.mochyy.mochymusic.video.data.video.downloader.request.toDownloadRequest
import com.mochyy.mochymusic.video.data.video.downloader.tags.DownloadKind

/** The quality a downloaded playlist's videos are queued at, and what the playlist page asks before queueing them. */
internal object CollectionDownloadQuality {
    /**
     * What videos new to a downloaded playlist download as: audio when every video downloaded into it
     * so far is audio-only. Songs are left out, since they download as audio whatever was picked.
     */
    fun forAdditions(members: List<DownloadWithItems>): DownloadBatchQuality {
        val videos = members.filter { it.download.kind != DownloadKind.MUSIC }
        return if (videos.isNotEmpty() &&
            videos.all { it.isAudioOnly }
        ) {
            DownloadBatchQuality.AUDIO_ONLY
        } else {
            DownloadBatchQuality.SAME_AS_DOWNLOADS
        }
    }

    /** The choice the download sheet opens on: the playlist's own kind for its new videos, else the last choice. */
    fun preselect(
        last: DownloadBatchQuality,
        additions: DownloadBatchQuality?,
    ): DownloadBatchQuality =
        when {
            additions == null -> last
            additions.audioOnly -> DownloadBatchQuality.AUDIO_ONLY
            last.audioOnly -> DownloadBatchQuality.SAME_AS_DOWNLOADS
            else -> last
        }

    /** The quality to download at without asking, or null when the sheet should ask. */
    fun withoutAsking(
        askEveryTime: Boolean,
        additions: DownloadBatchQuality?,
    ): DownloadBatchQuality? = if (askEveryTime) null else additions ?: DownloadBatchQuality.SAME_AS_DOWNLOADS
}

/** The request for one video of a downloaded playlist at [quality]. */
internal fun Video.collectionDownloadRequest(
    collectionId: String,
    quality: DownloadBatchQuality,
): DownloadRequest =
    toDownloadRequest(audioOnly = quality.audioOnly, targetHeight = quality.targetHeight, collectionId = collectionId)
