// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.data.video.downloader.work

import com.mochyy.mochymusic.video.data.local.dao.DownloadDao
import com.mochyy.mochymusic.video.data.video.downloader.request.DownloadRequest
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class DownloadLyrics
    @Inject
    constructor(
        private val downloadDao: DownloadDao,
    ) {
        suspend fun addTo(request: DownloadRequest): DownloadRequest = request

        companion object {
            const val TAG = "DownloadLyrics"
        }
    }
