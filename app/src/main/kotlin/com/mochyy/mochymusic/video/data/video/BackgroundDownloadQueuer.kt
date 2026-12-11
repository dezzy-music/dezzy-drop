// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.data.video

import com.mochyy.mochymusic.video.data.model.Video
import com.mochyy.mochymusic.video.data.video.downloader.collection.CollectionSpec
import com.mochyy.mochymusic.video.data.video.downloader.collection.DownloadedCollections
import com.mochyy.mochymusic.video.data.video.downloader.collection.collectionDownloadRequest
import com.mochyy.mochymusic.video.data.video.downloader.request.toDownloadRequest
import com.mochyy.mochymusic.video.data.video.downloader.work.DownloadController
import com.mochyy.mochymusic.video.data.video.downloader.work.EnqueueOutcome
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/** A "Download all" in progress: how many of [total] videos have been looked at so far. */
data class DownloadBatch(
    val collectionId: String,
    val total: Int,
    val processed: Int = 0,
    val queued: Int = 0,
    val skipped: Int = 0,
) {
    val isFinished: Boolean get() = processed >= total

    fun record(outcome: QueueOutcome): DownloadBatch =
        copy(
            processed = processed + 1,
            queued = queued + if (outcome == QueueOutcome.QUEUED) 1 else 0,
            skipped = skipped + if (outcome == QueueOutcome.ALREADY_PRESENT) 1 else 0,
        )
}

/** What happened to one video handed to [BackgroundDownloadQueuer.queue]. */
enum class QueueOutcome {
    QUEUED,
    ALREADY_PRESENT,
    UNAVAILABLE,
}

/**
 * Queues downloads with no dialog, at the default download quality and codec unless a batch names
 * its own: "Download all" on a playlist or album. Queueing only writes the request; streams are
 * resolved when each download's turn comes, so a long batch never runs on URLs that expired while it waited.
 */
@Singleton
class BackgroundDownloadQueuer
    @Inject
    constructor(
        private val controller: DownloadController,
        private val collections: DownloadedCollections,
    ) {
        // Outlives the screen that asked, so leaving a playlist doesn't drop the rest of its videos.
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        private val _batches = MutableStateFlow<Map<String, DownloadBatch>>(emptyMap())
        val batches: StateFlow<Map<String, DownloadBatch>> = _batches.asStateFlow()

        /** Queues every video of a collection, skipping what is already downloaded or queued. */
        fun queueAll(
            collectionId: String,
            videos: List<Video>,
        ) = runBatch(collectionId, videos.distinctBy { it.id }) { queue(it) }

        /**
         * Downloads a playlist as one item saved in its own folder. [complete] says [videos] is the
         * whole list, so anything no longer in it can be marked as removed from the playlist. Only
         * the [picked] videos are downloaded, at [quality]; the rest stay out of the collection until picked.
         */
        fun queueCollection(
            spec: CollectionSpec,
            videos: List<Video>,
            complete: Boolean,
            picked: Set<String>,
            quality: DownloadBatchQuality = DownloadBatchQuality.SAME_AS_DOWNLOADS,
        ) {
            val byId = videos.associateBy { it.id }
            val collectionId = collections.storedId(spec)
            runCollection(spec, videos.map { it.id }, complete, picked) { id, _ ->
                controller.enqueue(byId.getValue(id).collectionDownloadRequest(collectionId, quality)).toQueueOutcome()
            }
        }

        private fun runCollection(
            spec: CollectionSpec,
            ids: List<String>,
            complete: Boolean,
            picked: Set<String>? = null,
            work: suspend (id: String, position: Int) -> QueueOutcome,
        ) {
            if (_batches.value[spec.id]?.isFinished == false) return
            scope.launch {
                val positions = ids.distinct().withIndex().associate { (index, id) -> id to index }
                val toQueue = collections.prepare(spec, ids, complete, picked)
                runBatch(spec.id, toQueue, allowEmpty = true) { id -> work(id, positions.getValue(id)) }
            }
        }

        private fun <T> runBatch(
            collectionId: String,
            items: List<T>,
            allowEmpty: Boolean = false,
            work: suspend (T) -> QueueOutcome,
        ) {
            if (items.isEmpty() && !allowEmpty) return
            val started = DownloadBatch(collectionId, total = items.size)
            var accepted = false
            _batches.update { batches ->
                if (batches[collectionId]?.isFinished == false) {
                    batches
                } else {
                    accepted = true
                    batches + (collectionId to started)
                }
            }
            if (!accepted) return
            scope.launch {
                items.forEach { item ->
                    val outcome = runCatching { work(item) }.getOrDefault(QueueOutcome.UNAVAILABLE)
                    _batches.update { batches ->
                        val batch = batches[collectionId] ?: return@update batches
                        batches + (collectionId to batch.record(outcome))
                    }
                }
            }
        }

        /** Forgets a finished batch once its result has been shown. */
        fun clearBatch(collectionId: String) {
            _batches.update { batches -> if (batches[collectionId]?.isFinished == true) batches - collectionId else batches }
        }

        /**
         * Queues [video]; a song goes in as music, so it lands in the music folder with its tags. A
         * null [targetHeight] is the default download quality.
         */
        suspend fun queue(
            video: Video,
            audioOnly: Boolean = false,
            targetHeight: Int? = null,
        ): QueueOutcome =
            controller.enqueue(video.toDownloadRequest(audioOnly = audioOnly, targetHeight = targetHeight)).toQueueOutcome()

        private fun EnqueueOutcome.toQueueOutcome(): QueueOutcome =
            when (this) {
                EnqueueOutcome.QUEUED -> QueueOutcome.QUEUED
                EnqueueOutcome.ALREADY_DOWNLOADED, EnqueueOutcome.ALREADY_QUEUED -> QueueOutcome.ALREADY_PRESENT
            }
    }
