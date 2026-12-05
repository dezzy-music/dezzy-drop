// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.ui.screens.library

import androidx.annotation.StringRes
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.video.data.video.DownloadedVideo

/** How the Downloads lists are ordered. */
enum class DownloadSort(
    @param:StringRes val labelRes: Int,
) {
    NEWEST(R.string.vid_downloads_sort_newest),
    OLDEST(R.string.vid_downloads_sort_oldest),
    LARGEST(R.string.vid_downloads_sort_largest),
    TITLE(R.string.vid_downloads_sort_title),
    CHANNEL(R.string.vid_downloads_sort_channel),
}

/** Space the downloads take, and what is left on the volume they are saved to. */
data class DownloadStorage(
    val videoBytes: Long = 0L,
    val musicBytes: Long = 0L,
    val freeBytes: Long = 0L,
) {
    val usedBytes: Long get() = videoBytes + musicBytes
}

internal fun List<DownloadedVideo>.filterAndSort(
    query: String,
    sort: DownloadSort,
): List<DownloadedVideo> =
    filter { matches(query, it.video.title, it.video.channelName) }
        .sortedWith(
            when (sort) {
                DownloadSort.NEWEST -> compareByDescending { it.downloadedAt }
                DownloadSort.OLDEST -> compareBy { it.downloadedAt }
                DownloadSort.LARGEST -> compareByDescending { it.fileSize }
                DownloadSort.TITLE -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.video.title }
                DownloadSort.CHANNEL -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.video.channelName }
            },
        )

private fun matches(
    query: String,
    vararg fields: String,
): Boolean {
    val needle = query.trim()
    return needle.isEmpty() || fields.any { it.contains(needle, ignoreCase = true) }
}
