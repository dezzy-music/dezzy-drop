// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.ui.screens.shorts

import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.ui.theme.BgClip
import com.mochyy.mochymusic.ui.theme.CustomBackgroundStore
import com.mochyy.mochymusic.ui.theme.HorizontalMediaException
import com.mochyy.mochymusic.video.data.comments.CommentsPager
import com.mochyy.mochymusic.video.data.comments.VideoCommentsSource
import com.mochyy.mochymusic.video.data.engagement.FeedInvalidationBus
import com.mochyy.mochymusic.video.data.engagement.FeedbackUndo
import com.mochyy.mochymusic.video.data.engagement.VideoEngagementUseCase
import com.mochyy.mochymusic.video.data.engagement.VideoFeedbackUseCase
import com.mochyy.mochymusic.video.data.feed.FeedPrefetchQueue
import com.mochyy.mochymusic.video.data.local.PlayerPreferences
import com.mochyy.mochymusic.video.data.local.PlaylistRepository
import com.mochyy.mochymusic.video.data.model.Comment
import com.mochyy.mochymusic.video.data.model.ShortVideo
import com.mochyy.mochymusic.video.data.model.toVideo
import com.mochyy.mochymusic.video.data.recommendation.FlowNeuroEngine
import com.mochyy.mochymusic.video.data.recommendation.InteractionType
import com.mochyy.mochymusic.video.data.repository.YouTubeRepository
import com.mochyy.mochymusic.video.data.shorts.ShortAudioTrack
import com.mochyy.mochymusic.video.data.shorts.ShortPlaybackStreams
import com.mochyy.mochymusic.video.data.shorts.ShortVideoQuality
import com.mochyy.mochymusic.video.data.shorts.ShortsCommentsSource
import com.mochyy.mochymusic.video.data.shorts.ShortsFeedRepository
import com.mochyy.mochymusic.video.data.shorts.ShortsMetadataRepository
import com.mochyy.mochymusic.video.data.shorts.ShortsStreamResolver
import com.mochyy.mochymusic.video.data.shorts.ShortsWatchHistory
import com.mochyy.mochymusic.video.data.shorts.queue.ShortsQueueChange
import com.mochyy.mochymusic.video.data.shorts.queue.ShortsQueueController
import com.mochyy.mochymusic.video.data.shorts.queue.ShortsQueueLoaderFactory
import com.mochyy.mochymusic.video.data.shorts.queue.ShortsQueueSource
import com.mochyy.mochymusic.video.data.shorts.queue.openAtVideoId
import com.mochyy.mochymusic.video.data.stats.VideoStatsRecorder
import com.mochyy.mochymusic.video.data.video.downloader.transfer.RangeDownloader
import com.mochyy.mochymusic.video.data.video.downloader.transfer.StreamRole
import com.mochyy.mochymusic.video.data.video.downloader.transfer.TransferJob
import com.mochyy.mochymusic.video.data.video.downloader.transfer.TransferResult
import com.mochyy.mochymusic.video.data.video.downloader.transfer.TransferStream
import com.mochyy.mochymusic.video.innertube.models.YouTubeClient
import com.mochyy.mochymusic.video.innertube.models.response.PlayerResponse
import com.mochyy.mochymusic.video.innertube.pages.VideoCommentSort
import com.mochyy.mochymusic.video.innertube.pages.VideoDescriptionPage
import com.mochyy.mochymusic.video.player.stream.StreamSizeEstimator
import com.mochyy.mochymusic.video.utils.LoadErrorKind
import com.mochyy.mochymusic.video.utils.PerformanceDispatcher
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

@HiltViewModel
// @Stable: without it the compiler walks this whole object graph again for every lambda (hours in a full build)
@androidx.compose.runtime.Stable
class ShortsViewModel
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val repository: YouTubeRepository,
        private val feed: ShortsFeedRepository,
        private val streams: ShortsStreamResolver,
        private val metadata: ShortsMetadataRepository,
        private val engagement: VideoEngagementUseCase,
        private val playlistRepository: PlaylistRepository,
        private val watchHistory: ShortsWatchHistory,
        private val queueFactory: ShortsQueueLoaderFactory,
        private val playerPreferences: PlayerPreferences,
        private val videoStats: VideoStatsRecorder,
        private val feedback: VideoFeedbackUseCase,
        private val downloader: RangeDownloader,
    ) : ViewModel() {
        private val _uiState = MutableStateFlow(ShortsUiState())
        val uiState: StateFlow<ShortsUiState> = _uiState.asStateFlow()

        private var queue: ShortsQueueController? = null
        private var loadedSource: ShortsQueueSource? = null
        private var loadJob: Job? = null

        private val prefetch =
            FeedPrefetchQueue(
                prefetchAheadItemCount = PREFETCH_AHEAD_REELS,
                triggerRemainingItems = PREFETCH_TRIGGER_REMAINING,
            )

        private val comments =
            CommentsPager(
                source = ShortsCommentsSource(metadata, fallback = VideoCommentsSource(repository)),
                scope = viewModelScope,
                fetchTimeoutMs = COMMENTS_FETCH_TIMEOUT_MS,
            )

        val commentsState: StateFlow<List<Comment>> = comments.comments
        val isLoadingComments: StateFlow<Boolean> = comments.isLoading
        val commentSortOptions: StateFlow<List<VideoCommentSort>> = comments.sortOptions
        val isLoadingMoreComments: StateFlow<Boolean> = comments.isLoadingMore
        val hasMoreComments: StateFlow<Boolean> = comments.hasMore
        val commentTotalText: StateFlow<String?> = comments.totalText
        val commentsDisabled: StateFlow<Boolean> = comments.isDisabled

        val oldestCommentsCapped: StateFlow<Boolean> = comments.oldestCapped

        private val enricher =
            ShortsReelEnricher(
                scope = viewModelScope,
                repository = repository,
                feed = feed,
                metadata = metadata,
                playerPreferences = playerPreferences,
                shorts = { _uiState.value.shorts },
                queue = { queue },
                publishQueue = ::publishQueue,
            )

        private val watchSignals = ShortsWatchSignals(viewModelScope, watchHistory, videoStats)

        private val engagementState = ShortsEngagementState(viewModelScope, engagement, playlistRepository)

        private val _restoredPage = MutableSharedFlow<Int>(extraBufferCapacity = 1)

        /** The page a short an Undo put back sits on; the pager keeps the short it shows, so it has to be moved there. */
        val restoredPage: SharedFlow<Int> = _restoredPage.asSharedFlow()

        private val _snackbarMessage = MutableStateFlow<ShortsMessage?>(null)
        val snackbarMessage: StateFlow<ShortsMessage?> = _snackbarMessage.asStateFlow()

        fun clearSnackbar() {
            _snackbarMessage.value = null
        }

        init {
            engagementState.collectSavedShorts()
            viewModelScope.launch {
                FeedInvalidationBus.events.collect { event ->
                    if (event is FeedInvalidationBus.Event.ChannelBlocked) dropChannel(event.channelId)
                }
            }
        }

        /** Mirrors the controller's state into [uiState], the single thing the screen observes. */
        private fun publishQueue() {
            val controller = queue ?: return
            _uiState.value =
                _uiState.value.copy(
                    shorts = controller.items.value,
                    currentIndex = controller.currentIndex.value,
                    isLoadingMore = controller.isLoadingMore.value,
                )
        }

        fun isVideoLikedState(videoId: String): StateFlow<Boolean> = engagementState.isLiked(videoId)

        fun isChannelSubscribedState(channelId: String): StateFlow<Boolean> = engagementState.isSubscribed(channelId)

        fun isShortSavedState(videoId: String): StateFlow<Boolean> = engagementState.isSaved(videoId)

        /**
         * Opens the queue for [source]. Every surface funnels through here; which loader that needs,
         * and whether the algorithmic feed follows it, is [ShortsQueueLoaderFactory]'s decision.
         *
         * Idempotent for the same source: re-entering the screen must not refetch or reset the
         * position. A different source rebuilds, because a reused back stack entry hands this
         * ViewModel a new source rather than a new ViewModel.
         */
        fun load(source: ShortsQueueSource) {
            if (source == loadedSource && (queue != null || _uiState.value.isLoading)) return
            loadJob?.cancel()
            loadedSource = source

            val resolved = queueFactory.resolve(source)
            val controller = queueFactory.create(resolved)
            queue = controller
            _uiState.value = ShortsUiState(isLoading = true)

            // Resolving the tapped short's streams starts now rather than after the queue loads, so
            // playback is not gated on whichever network call the source happens to need.
            resolved.openAtVideoId?.let { prefetchPlaybackStreams(listOf(it)) }
            val openedEarly = controller.openOnStartEarly(resolved.openAtVideoId)
            if (openedEarly) publishQueue()

            loadJob =
                viewModelScope.launch(PerformanceDispatcher.networkIO) {
                    try {
                        controller.loadInitial(resolved.openAtVideoId)
                        _uiState.value = _uiState.value.copy(isLoading = false)
                        publishQueue()

                        val items = controller.items.value
                        val at = controller.currentIndex.value
                        prefetchPlaybackStreams(listOfNotNull(items.getOrNull(at)?.id, items.getOrNull(at + 1)?.id))
                        onScreenVisible()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.e(TAG, "Error loading shorts queue", e)
                        if (openedEarly) {
                            // The opened short is already playing; paging retries the feed later.
                            _uiState.value = _uiState.value.copy(isLoading = false)
                            return@launch
                        }
                        queue = null
                        _uiState.value =
                            _uiState.value.copy(
                                isLoading = false,
                                error = context.getString(LoadErrorKind.of(e).messageRes(R.string.vid_error_failed_to_load_shorts)),
                            )
                    }
                }
        }

        fun retry(source: ShortsQueueSource) {
            queue = null
            loadedSource = null
            _uiState.value = _uiState.value.copy(error = null)
            load(source)
        }

        fun loadMoreShorts() {
            val controller = queue ?: return
            // A short opened early is on screen while the first page loads; paging waits for that page.
            if (_uiState.value.isLoading || !controller.hasMore || controller.isLoadingMore.value) return

            viewModelScope.launch(PerformanceDispatcher.networkIO) {
                _uiState.value = _uiState.value.copy(isLoadingMore = true)
                val before = controller.items.value.size
                try {
                    controller.loadMore()
                } catch (e: Exception) {
                    Log.e(TAG, "Error loading more shorts", e)
                } finally {
                    _uiState.value = _uiState.value.copy(isLoadingMore = false)
                    publishQueue()
                }
                val after = controller.items.value.size
                if (after > before && prefetch.currentRequest(after) != null) loadMoreShorts()
            }
        }

        private fun prefetchPlaybackStreams(videoIds: List<String>) {
            if (videoIds.isEmpty()) return
            viewModelScope.launch(PerformanceDispatcher.networkIO) {
                val targetHeight =
                    shortsTargetHeight(
                        isWifi = isOnWifi(context),
                        wifiQuality = playerPreferences.shortsQualityWifi.first(),
                        cellularQuality = playerPreferences.shortsQualityCellular.first(),
                    )
                val preferredLang = playerPreferences.preferredAudioLanguage.first()
                videoIds.forEach { id ->
                    launch { runCatching { getPlaybackStreams(id, targetHeight, preferredLang) } }
                }
            }
        }

        /**
         * The pager's single report of where the user is. Also the only place that decides to page
         * ahead.
         */
        fun updateCurrentIndex(index: Int) {
            val controller = queue ?: return
            controller.setCurrentIndex(index)
            _uiState.value = _uiState.value.copy(currentIndex = controller.currentIndex.value)

            prefetch
                .onViewportChanged(currentItemCount = controller.items.value.size, lastVisibleItemIndex = index)
                ?.let { loadMoreShorts() }
        }

        /** A reel counts as seen once it has actually been on screen for a moment, never when fetched. */
        fun onReelShown(videoId: String) {
            viewModelScope.launch(PerformanceDispatcher.diskIO) { feed.recordShown(videoId) }
        }

        /**
         * Streams for [videoId]; the `/player` response that carries them also names the reel, so
         * the queue learns its title, channel and view count from the same request.
         */
        suspend fun getPlaybackStreams(
            videoId: String,
            targetHeight: Int,
            preferredAudioLanguage: String,
        ): ShortPlaybackStreams? {
            val resolved = streams.resolve(videoId, targetHeight, preferredAudioLanguage) ?: return null
            resolved.details?.let { enricher.applyDetails(videoId, it) }
            return resolved
        }

        suspend fun availableQualities(videoId: String): List<ShortVideoQuality> = streams.availableQualities(videoId)

        suspend fun availableAudioTracks(videoId: String): List<ShortAudioTrack> = streams.availableAudioTracks(videoId)

        suspend fun downloadFormats(
            videoId: String,
        ): Pair<List<PlayerResponse.StreamingData.Format>, List<PlayerResponse.StreamingData.Format>> = streams.downloadFormats(videoId)

        /** Total download size per `(resolution, codec)` pair. Pure: nothing here goes to the network. */
        suspend fun streamSizesFor(
            videoId: String,
            videoFormats: List<PlayerResponse.StreamingData.Format>,
            audioFormats: List<PlayerResponse.StreamingData.Format>,
        ): Map<String, Long> = StreamSizeEstimator.fromInnerTubeFormats(videoFormats, audioFormats, streams.durationMs(videoId) ?: 0L)

        fun loadShortDetails(videoId: String) = enricher.loadDetails(videoId)

        fun loadShortDescription(videoId: String) = enricher.loadDescription(videoId)

        val shortDescriptionPages: StateFlow<Map<String, VideoDescriptionPage>> = enricher.descriptionPages

        suspend fun toggleLike(short: ShortVideo) = engagementState.toggleLike(short)

        suspend fun toggleSubscription(
            channelId: String,
            channelName: String,
            channelThumbnail: String,
        ) = engagementState.toggleSubscription(channelId, channelName, channelThumbnail)

        fun toggleSaveShort(short: ShortVideo) = engagementState.toggleSave(short)

        fun recordShortProgress(
            short: ShortVideo,
            positionMs: Long,
            durationMs: Long,
        ) = watchSignals.recordProgress(short, positionMs, durationMs)

        fun recordShortAbandoned(
            short: ShortVideo,
            positionMs: Long,
            durationMs: Long,
        ) = watchSignals.recordAbandoned(short, positionMs, durationMs)

        fun recordShortWatched(
            short: ShortVideo,
            positionMs: Long,
            durationMs: Long,
        ) = watchSignals.recordWatched(short, positionMs, durationMs)

        fun loadComments(videoId: String) = comments.load(videoId)

        fun selectCommentSort(
            videoId: String,
            sort: VideoCommentSort,
        ) = comments.selectSort(videoId, sort)

        fun selectOldestComments(
            videoId: String,
            newest: VideoCommentSort,
        ) = comments.selectOldest(videoId, newest)

        fun selectTimedComments(
            videoId: String,
            orders: List<VideoCommentSort>,
        ) = comments.selectTimed(videoId, orders)

        fun loadMoreComments(videoId: String) = comments.loadMore(videoId)

        fun loadCommentReplies(comment: Comment) {
            val currentShort = _uiState.value.shorts.getOrNull(_uiState.value.currentIndex) ?: return
            comments.loadReplies(currentShort.id, comment)
        }

        private val _backgroundClip = MutableStateFlow<BgClip?>(null)

        /** The short brought to the phone to go behind the app, waiting for its piece to be chosen. */
        val backgroundClip: StateFlow<BgClip?> = _backgroundClip.asStateFlow()
        private var backgroundJob: Job? = null

        /** Brings [short]'s picture, without its sound, to put it behind the app. */
        fun useAsBackground(short: ShortVideo) {
            if (backgroundJob?.isActive == true) return
            backgroundJob =
                viewModelScope.launch(PerformanceDispatcher.networkIO) {
                    _snackbarMessage.value = ShortsMessage(context.getString(R.string.cbg_clip_preparing))
                    val file = CustomBackgroundStore.clipDownloadFile(context)
                    try {
                        val mp4 =
                            streams.downloadFormats(short.id).first
                                .filter { !it.url.isNullOrBlank() && it.mimeType.startsWith("video/mp4") }
                        fun side(format: PlayerResponse.StreamingData.Format) = minOf(format.width ?: 0, format.height ?: 0)
                        // behind the app 720 is plenty, and H.264 is what every phone plays without effort
                        val format =
                            mp4
                                .filter { side(it) in 1..BACKGROUND_MAX_SIDE }
                                .maxWithOrNull(compareBy({ "avc1" in it.mimeType }, ::side, { it.bitrate }))
                                ?: mp4.filter { side(it) > 0 }.minByOrNull(::side)
                                ?: error("No video to download")
                        val stream = TransferStream(StreamRole.VIDEO, format.url.orEmpty(), file, format.itag, format.contentLength ?: 0L)
                        val result = downloader.run(TransferJob(short.id, listOf(stream), BACKGROUND_THREADS, YouTubeClient.USER_AGENT_WEB))
                        if (result != TransferResult.Completed) error("Download ended on $result")
                        _backgroundClip.value = CustomBackgroundStore.importClip(context, file, short.title).getOrThrow()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.e(TAG, "Error bringing the short as background", e)
                        val message = if (e is HorizontalMediaException) R.string.cbg_horizontal_rejected else R.string.cbg_clip_failed
                        _snackbarMessage.value = ShortsMessage(context.getString(message))
                    } finally {
                        file.delete()
                    }
                }
        }

        fun backgroundClipDone(used: Boolean) {
            _backgroundClip.value = null
            if (used) _snackbarMessage.value = ShortsMessage(context.getString(R.string.cbg_clip_ready))
        }

        /** Opens a related chain from [short] and interleaves its first page right after the current reel. */
        fun wantMoreLikeThis(short: ShortVideo) {
            viewModelScope.launch(PerformanceDispatcher.networkIO) {
                try {
                    FlowNeuroEngine.onVideoInteraction(short.toVideo(), InteractionType.LIKED)
                    val page = feed.chainFrom(short)
                    if (queue?.mergeDiscovery(page) != ShortsQueueChange.None) publishQueue()
                    _snackbarMessage.value = ShortsMessage(context.getString(R.string.vid_shorts_showing_more_like_this))
                } catch (e: Exception) {
                    Log.e(TAG, "Error signaling want more", e)
                }
            }
        }

        /** A reel the user stayed on becomes a weak seed for the chains that follow this session. */
        fun onReelDwelled(short: ShortVideo) = feed.noteDwell(short)

        fun onScreenVisible() {
            prefetch
                .onVisible(currentItemCount = queue?.items?.value?.size ?: 0, feedReady = queue != null)
                ?.let { loadMoreShorts() }
        }

        fun onScreenHidden() = prefetch.onHidden()

        /** "Don't show this channel": the same permanent block the Home feed's sheet applies. */
        fun blockChannel(short: ShortVideo) {
            viewModelScope.launch(PerformanceDispatcher.networkIO) {
                try {
                    val index = queue?.items?.value?.indexOfFirst { it.id == short.id } ?: -1
                    val blocked = feedback.blockChannel(short.toVideo())
                    dropChannel(blocked.channelId)
                    _snackbarMessage.value =
                        ShortsMessage(context.getString(R.string.vid_channel_blocked_toast, blocked.channelName)) {
                            undoBlockChannel(short, index, blocked.channelId)
                        }
                } catch (e: Exception) {
                    Log.e(TAG, "Error blocking channel", e)
                    _snackbarMessage.value = ShortsMessage(context.getString(R.string.vid_quick_actions_error_template, e.message))
                }
            }
        }

        private fun undoBlockChannel(
            short: ShortVideo,
            index: Int,
            channelId: String,
        ) {
            viewModelScope.launch(PerformanceDispatcher.networkIO) {
                try {
                    feedback.unblockChannel(channelId)
                    restoreAt(short, index)
                } catch (e: Exception) {
                    Log.e(TAG, "Error undoing the channel block", e)
                }
            }
        }

        private fun restoreAt(
            short: ShortVideo,
            index: Int,
        ) {
            val change = if (index >= 0) queue?.restore(short, index) else null
            if (change != null && change != ShortsQueueChange.None) publishQueue()
            if (change == ShortsQueueChange.CurrentItemChanged) _restoredPage.tryEmit(index)
        }

        private fun dropChannel(channelId: String) {
            feed.evictChannel(channelId)
            if (queue?.removeChannel(channelId) != ShortsQueueChange.None) publishQueue()
        }

        fun notInterested(short: ShortVideo) {
            viewModelScope.launch(PerformanceDispatcher.networkIO) {
                try {
                    val index = queue?.items?.value?.indexOfFirst { it.id == short.id } ?: -1
                    val undo = feedback.markNotInterested(short.toVideo())

                    queue?.remove(short.id)
                    publishQueue()

                    _snackbarMessage.value =
                        ShortsMessage(context.getString(R.string.vid_shorts_showing_less_like_this)) { undoNotInterested(short, index, undo) }
                } catch (e: Exception) {
                    Log.e(TAG, "Error marking not interested", e)
                }
            }
        }

        private fun undoNotInterested(
            short: ShortVideo,
            index: Int,
            undo: FeedbackUndo,
        ) {
            viewModelScope.launch(PerformanceDispatcher.networkIO) {
                try {
                    feedback.undo(undo)
                    restoreAt(short, index)
                } catch (e: Exception) {
                    Log.e(TAG, "Error undoing not interested", e)
                }
            }
        }

        companion object {
            private const val TAG = "ShortsViewModel"

            /** Reels kept loaded past the one on screen, and how few remaining arm the next page. */
            private const val PREFETCH_AHEAD_REELS = 12
            private const val PREFETCH_TRIGGER_REMAINING = 6

            private const val BACKGROUND_MAX_SIDE = 720
            private const val BACKGROUND_THREADS = 2

            private const val COMMENTS_FETCH_TIMEOUT_MS = 10_000L
        }
    }

/** A confirmation for the Shorts snackbar, with an Undo when the action can be taken back. */
class ShortsMessage(
    val text: String,
    val undo: (() -> Unit)? = null,
)
