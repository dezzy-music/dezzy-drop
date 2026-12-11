// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow). SPDX-License-Identifier: GPL-3.0-only
package com.mochyy.mochymusic.video.ui.screens.playlists

import com.mochyy.mochymusic.video.data.local.LikedVideoInfo
import com.mochyy.mochymusic.video.data.local.LikedVideosRepository
import com.mochyy.mochymusic.video.data.local.PlaylistRepository
import com.mochyy.mochymusic.video.data.model.Video
import com.mochyy.mochymusic.video.data.repository.YouTubeRepository
import com.mochyy.mochymusic.video.utils.PerformanceDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore

private const val ENRICHMENT_STUB_LIMIT = 50
private const val ENRICHMENT_CHUNK_SIZE = 5
private const val ENRICHMENT_CHUNK_DELAY_MS = 300L

/** Fills in, once each and one pass at a time, playlist rows saved without a title and likes saved without a channel. */
internal class PlaylistStubEnrichment(
    private val scope: CoroutineScope,
    private val youTubeRepository: YouTubeRepository,
    private val repository: PlaylistRepository,
    private val likedVideos: LikedVideosRepository,
) {
    private val attempted = HashSet<String>()
    private val semaphore = Semaphore(1)

    /**
     * Likes saved before they carried a channel and length get them once, so rows show a
     * duration and the channel opens; a like already filled in is never fetched again.
     */
    fun completeLikeDetails(likes: List<LikedVideoInfo>) {
        val sparse = likes.filter { it.channelId.isNullOrBlank() && it.videoId !in attempted }.take(ENRICHMENT_STUB_LIMIT)
        if (sparse.isEmpty() || !semaphore.tryAcquire()) return
        attempted.addAll(sparse.map { it.videoId })
        scope.launch(PerformanceDispatcher.networkIO) {
            try {
                sparse.chunked(ENRICHMENT_CHUNK_SIZE).forEach { chunk ->
                    chunk.forEach { like ->
                        val video = runCatching { youTubeRepository.getVideo(like.videoId) }.getOrNull() ?: return@forEach
                        likedVideos.updateDetails(like.withDetailsOf(video))
                    }
                    delay(ENRICHMENT_CHUNK_DELAY_MS)
                }
            } finally {
                semaphore.release()
            }
        }
    }

    fun enrichStubs(videos: List<Video>) {
        val stubs =
            videos
                .asSequence()
                .filter { it.title.isEmpty() && it.id !in attempted }
                .take(ENRICHMENT_STUB_LIMIT)
                .toList()
        if (stubs.isEmpty()) return
        if (!semaphore.tryAcquire()) return
        attempted.addAll(stubs.map { it.id })
        scope.launch(PerformanceDispatcher.networkIO) {
            try {
                stubs.chunked(ENRICHMENT_CHUNK_SIZE).forEach { chunk ->
                    chunk.forEach { video ->
                        try {
                            val refreshed = youTubeRepository.getVideo(video.id) ?: return@forEach
                            repository.updateVideoMetadata(refreshed)
                        } catch (_: Exception) {
                        }
                    }
                    delay(ENRICHMENT_CHUNK_DELAY_MS)
                }
            } finally {
                semaphore.release()
            }
        }
    }
}
