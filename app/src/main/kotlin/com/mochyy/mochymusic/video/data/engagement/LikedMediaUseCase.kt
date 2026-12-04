// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.data.engagement

import com.mochyy.mochymusic.video.data.local.LikedVideoInfo
import com.mochyy.mochymusic.video.data.local.LikedVideosRepository
import javax.inject.Inject

class LikedMediaUseCase
    @Inject
    constructor(
        private val likes: LikedVideosRepository,
    ) {
        suspend fun unlike(videoIds: Collection<String>): List<LikedVideoInfo> = likes.takeLikes(videoIds)

        suspend fun restore(taken: List<LikedVideoInfo>) {
            likes.restoreLikes(taken)
        }
    }
