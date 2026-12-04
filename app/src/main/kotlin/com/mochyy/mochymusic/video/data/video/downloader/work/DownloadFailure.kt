// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.data.video.downloader.work

import androidx.annotation.StringRes
import com.mochyy.mochymusic.R
import java.util.concurrent.ConcurrentHashMap

/** Why a download stopped for good, so its row can say what its notification says (#2550). */
enum class DownloadFailure(
    @param:StringRes val message: Int,
) {
    UNAVAILABLE(R.string.vid_download_failed_unavailable),
    NO_AUDIO(R.string.vid_download_failed_no_audio),
    REFUSED(R.string.vid_download_failed_refused),
    TRY_AGAIN(R.string.vid_download_failed_try_again),
    DISK_FULL(R.string.vid_download_failed_disk_full),
    MERGE(R.string.vid_download_failed_merge),
    UNREADABLE(R.string.vid_download_failed_unreadable),
    SAVE(R.string.vid_download_failed_save),
    CRASHED(R.string.vid_download_status_failed),
}

internal fun FetchFailure.asDownloadFailure(): DownloadFailure =
    when (this) {
        FetchFailure.UNAVAILABLE -> DownloadFailure.UNAVAILABLE
        FetchFailure.NO_COMPATIBLE_AUDIO -> DownloadFailure.NO_AUDIO
        FetchFailure.REFUSED -> DownloadFailure.REFUSED
        FetchFailure.LENGTH_UNKNOWN, FetchFailure.NETWORK -> DownloadFailure.TRY_AGAIN
        FetchFailure.DISK_FULL -> DownloadFailure.DISK_FULL
    }

/**
 * The last failure of each download in this process. Progress updates are not replayed, so a
 * Downloads screen opened after a background download failed reads its reason from here.
 */
class DownloadFailureMemory {
    private val failures = ConcurrentHashMap<String, DownloadFailure>()

    fun record(
        videoId: String,
        failure: DownloadFailure?,
    ) {
        if (failure != null) failures[videoId] = failure else failures.remove(videoId)
    }

    fun snapshot(): Map<String, DownloadFailure> = HashMap(failures)
}
