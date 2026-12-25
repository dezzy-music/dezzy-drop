// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.ui.screens.player.dialogs

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.os.ConfigurationCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.video.data.model.Comment
import com.mochyy.mochymusic.video.data.model.LiveChatMessage
import com.mochyy.mochymusic.video.data.model.Video
import com.mochyy.mochymusic.video.data.model.toVideo
import com.mochyy.mochymusic.video.innertube.models.response.VideoChapter
import com.mochyy.mochymusic.video.player.EnhancedPlayerManager
import com.mochyy.mochymusic.video.player.RepeatMode
import com.mochyy.mochymusic.video.player.state.EnhancedPlayerState
import com.mochyy.mochymusic.video.player.videoRepeatMode
import com.mochyy.mochymusic.video.ui.components.layout.navigation.LocalMediaNavigator
import com.mochyy.mochymusic.video.ui.components.shared.FlowDescriptionBottomSheet
import com.mochyy.mochymusic.video.ui.components.shared.FlowNoteEditorDialog
import com.mochyy.mochymusic.video.ui.components.shared.FlowSheetHeader
import com.mochyy.mochymusic.video.ui.components.shared.MediaDownloadPrompt
import com.mochyy.mochymusic.video.ui.components.shared.MediaSheetSlot
import com.mochyy.mochymusic.video.ui.components.shared.MediaSleepTimerSheet
import com.mochyy.mochymusic.video.ui.components.shared.commentTimestampToMs
import com.mochyy.mochymusic.video.ui.components.shared.defaultSheetExpandedHeight
import com.mochyy.mochymusic.video.ui.components.shared.oldestCommentsNote
import com.mochyy.mochymusic.video.ui.components.shared.quickactions.QuickActionUndo
import com.mochyy.mochymusic.video.ui.components.shared.quickactions.sharedQuickActionsViewModel
import com.mochyy.mochymusic.video.ui.components.shared.rememberDateDisplaySettings
import com.mochyy.mochymusic.video.ui.components.videoplayer.sheet.FlowChaptersBottomSheet
import com.mochyy.mochymusic.video.ui.components.videoplayer.sheet.FlowPlaylistQueueBottomSheet
import com.mochyy.mochymusic.video.ui.components.videoplayer.sheet.FlowTranscriptBottomSheet
import com.mochyy.mochymusic.video.ui.components.videoplayer.sheet.LiveChatList
import com.mochyy.mochymusic.video.ui.components.videoplayer.sheet.PlayerCommentsPanel
import com.mochyy.mochymusic.video.ui.components.videoplayer.sheet.PlayerPanelHeaderPadding
import com.mochyy.mochymusic.video.ui.components.videoplayer.sheet.TranscriptChapter
import com.mochyy.mochymusic.video.ui.screens.player.VideoPlayerViewModel
import com.mochyy.mochymusic.video.ui.screens.player.state.PlayerCommentsUiState
import com.mochyy.mochymusic.video.ui.screens.player.state.PlayerScreenState
import com.mochyy.mochymusic.video.ui.screens.player.state.TranscriptTrackChoice
import com.mochyy.mochymusic.video.ui.screens.player.state.VideoPlayerPreferencesState
import com.mochyy.mochymusic.video.ui.screens.player.state.VideoPlayerUiState
import com.mochyy.mochymusic.video.ui.screens.player.state.rememberPlayerCommentsTimedFollow
import com.mochyy.mochymusic.video.ui.screens.player.state.selectCommentSort
import com.mochyy.mochymusic.video.ui.screens.player.state.transcriptTrackUrl
import com.mochyy.mochymusic.video.ui.screens.player.state.visibleComments
import com.mochyy.mochymusic.video.utils.DateContext
import kotlinx.coroutines.launch

/**
 * The surfaces the portrait bottom-sheet slot, the landscape fullscreen side panel and the tablet
 * detail column all raise. Each is wired once here; `asSidePanel` picks the drawer geometry (no
 * vertical dismiss, fills the drawer) over the bottom-sheet geometry.
 */
@Composable
internal fun PlayerChaptersSheetHost(
    screenState: PlayerScreenState,
    chapters: List<VideoChapter>,
    thumbnailUrl: String,
    asSidePanel: Boolean,
    expandedHeight: Dp?,
    onDismiss: () -> Unit,
    collapsedHeight: Dp = 0.dp,
    onSheetProgressChange: (Float) -> Unit = {},
) {
    val chaptersPositionMs by remember {
        derivedStateOf { (screenState.currentPosition / 1_000L) * 1_000L }
    }
    FlowChaptersBottomSheet(
        chapters = chapters,
        currentPosition = chaptersPositionMs,
        durationMs = screenState.duration,
        onChapterClick = { newPosition ->
            EnhancedPlayerManager.getInstance().seekTo(newPosition, exact = true)
        },
        onDismiss = onDismiss,
        thumbnailUrl = thumbnailUrl,
        expandedHeight = expandedHeight,
        collapsedHeight = collapsedHeight,
        enableVerticalDismiss = !asSidePanel,
        onSheetProgressChange = onSheetProgressChange,
        modifier = if (asSidePanel) Modifier.fillMaxSize() else Modifier,
    )
}

@Composable
internal fun PlayerQueueSheetHost(
    asSidePanel: Boolean,
    expandedHeight: Dp?,
    onDismiss: () -> Unit,
    collapsedHeight: Dp = 0.dp,
    onSheetProgressChange: (Float) -> Unit = {},
    loadStreamsInPlayer: Boolean = false,
    footer: (@Composable () -> Unit)? = null,
) {
    val manager = EnhancedPlayerManager.getInstance()
    val queueVideos by manager.queueVideos.collectAsStateWithLifecycle(initialValue = emptyList())
    val currentQueueIndex by manager.currentQueueIndexState.collectAsStateWithLifecycle(initialValue = -1)
    val playerState by manager.playerState.collectAsStateWithLifecycle()
    val quickActions = sharedQuickActionsViewModel()
    val removedFromQueue = stringResource(R.string.vid_removed_from_queue)

    FlowPlaylistQueueBottomSheet(
        queueVideos = queueVideos,
        currentQueueIndex = currentQueueIndex,
        playlistTitle = playerState.queueTitle,
        repeatMode = videoRepeatMode(queueLoop = playerState.isQueueLooping, videoLoop = playerState.isLooping),
        isShuffled = playerState.isQueueShuffled,
        onRepeatModeChange = { mode ->
            manager.toggleLoop(mode == RepeatMode.ONE)
            if (playerState.isQueueLooping != (mode == RepeatMode.ALL)) manager.toggleQueueLoop(mode == RepeatMode.ALL)
        },
        onShuffleToggle = manager::toggleQueueShuffle,
        onPlayVideoAtIndex = { index -> manager.playVideoAtIndex(index, loadStreamsInPlayer = loadStreamsInPlayer) },
        onRemoveVideoAtIndex = { index ->
            manager.removeVideoAtIndex(index)?.let { removed ->
                quickActions.announce(removedFromQueue, QuickActionUndo.QueueRemoval(removed))
            }
        },
        onMoveVideoAtIndex = manager::moveVideoAtIndex,
        onDismiss = onDismiss,
        expandedHeight = expandedHeight,
        collapsedHeight = collapsedHeight,
        enableVerticalDismiss = !asSidePanel,
        onSheetProgressChange = onSheetProgressChange,
        modifier = if (asSidePanel) Modifier.fillMaxSize() else Modifier,
        footer = footer,
    )
}

@Composable
internal fun PlayerDescriptionSheetHost(
    video: Video,
    uiState: VideoPlayerUiState,
    viewModel: VideoPlayerViewModel,
    asSidePanel: Boolean,
    expandedHeight: Dp?,
    onDismiss: () -> Unit,
    onChaptersClick: (() -> Unit)? = null,
    onTranscriptClick: (() -> Unit)? = null,
    onChannelClick: ((String) -> Unit)? = null,
    hasTranscriptTrack: Boolean = false,
    collapsedHeight: Dp = 0.dp,
    onSheetProgressChange: (Float) -> Unit = {},
    showClose: Boolean = true,
) {
    val descriptionPage by viewModel.descriptionState.collectAsStateWithLifecycle()
    val videoNote by viewModel.videoNote.collectAsStateWithLifecycle()
    val videoNotesEnabled by viewModel.videoNotesEnabled.collectAsStateWithLifecycle()
    var showNoteEditor by rememberSaveable(video.id) { mutableStateOf(false) }
    val navigator = LocalMediaNavigator.current
    LaunchedEffect(video.id) {
        viewModel.loadDescription(video.id)
    }
    FlowDescriptionBottomSheet(
        video = video,
        onHashtagClick = { tag -> navigator.openSearch("#$tag") },
        descriptionPage = descriptionPage,
        tags = (listOfNotNull(video.category) + video.tags).distinct(),
        showLikes = uiState.ratingsAllowed || video.likeCount > 0L,
        isLive = uiState.isLive,
        chapterCount = uiState.chapters.size,
        onChaptersClick = onChaptersClick,
        onTranscriptClick = onTranscriptClick?.takeIf { hasTranscriptTrack },
        note = videoNote.takeIf { videoNotesEnabled },
        onEditNote = { showNoteEditor = true }.takeIf { videoNotesEnabled },
        onChannelClick = onChannelClick,
        artworkUrl = video.thumbnailUrl,
        onSeekMs = { EnhancedPlayerManager.getInstance().seekTo(it, exact = true) },
        expandedHeight = expandedHeight,
        collapsedHeight = collapsedHeight,
        enableVerticalDismiss = !asSidePanel,
        showClose = showClose,
        onSheetProgressChange = onSheetProgressChange,
        onDismiss = onDismiss,
        modifier = if (asSidePanel) Modifier.fillMaxSize() else Modifier,
    )

    if (showNoteEditor && videoNotesEnabled) {
        val insertPositionMs = remember { EnhancedPlayerManager.getInstance().getCurrentPosition().takeUnless { video.isLive } }
        FlowNoteEditorDialog(
            initialText = videoNote.orEmpty(),
            title = stringResource(R.string.vid_note_video_title),
            onSave = { text -> viewModel.saveVideoNote(video.id, text) },
            onDismiss = { showNoteEditor = false },
            insertPositionMs = insertPositionMs,
        )
    }
}

@Composable
internal fun PlayerTranscriptSheetHost(
    viewModel: VideoPlayerViewModel,
    screenState: PlayerScreenState,
    playerState: EnhancedPlayerState,
    prefs: VideoPlayerPreferencesState,
    chapters: List<VideoChapter>,
    artworkUrl: String?,
    exportTitle: String?,
    asSidePanel: Boolean,
    expandedHeight: Dp?,
    onDismiss: () -> Unit,
    collapsedHeight: Dp = 0.dp,
    onSheetProgressChange: (Float) -> Unit = {},
) {
    val transcript by viewModel.transcriptState.collectAsStateWithLifecycle()
    val appLanguage = ConfigurationCompat.getLocales(LocalConfiguration.current)[0]?.toLanguageTag()
    val trackUrl = transcriptTrackUrl(playerState, screenState, prefs, appLanguage)
    val tracks = playerState.availableSubtitles
    val scope = rememberCoroutineScope()
    LaunchedEffect(trackUrl) {
        viewModel.loadTranscript(trackUrl)
    }
    val transcriptChapters =
        remember(chapters) {
            chapters.map { chapter ->
                TranscriptChapter(startMs = chapter.startTimeSeconds.toLong() * 1000L, title = chapter.title)
            }
        }
    FlowTranscriptBottomSheet(
        cues = transcript.cues,
        isLoading = transcript.isLoading,
        currentPositionMs = { screenState.currentPosition },
        artworkUrl = artworkUrl,
        onSeekMs = { EnhancedPlayerManager.getInstance().seekTo(it, exact = true) },
        onDismiss = onDismiss,
        chapters = transcriptChapters,
        tracks = tracks,
        selectedTrackUrl = trackUrl,
        onTrackSelected = { url ->
            screenState.selectedTranscriptUrl = url
            TranscriptTrackChoice.languageToRemember(tracks, url)?.let { language ->
                scope.launch { prefs.preferences.setTranscriptLanguage(language) }
            }
        },
        exportTitle = exportTitle,
        expandedHeight = expandedHeight,
        collapsedHeight = collapsedHeight,
        enableVerticalDismiss = !asSidePanel,
        onSheetProgressChange = onSheetProgressChange,
        modifier = if (asSidePanel) Modifier.fillMaxSize() else Modifier,
    )
}

@Composable
internal fun PlayerDownloadSheetHost(
    video: Video,
    uiState: VideoPlayerUiState,
    playerState: EnhancedPlayerState,
    asSidePanel: Boolean,
    expandedHeight: Dp?,
    onDismiss: () -> Unit,
    collapsedHeight: Dp = 0.dp,
    onSheetProgressChange: (Float) -> Unit = {},
) {
    MediaDownloadPrompt(
        streamSizes = uiState.streamSizes,
        videoFormats = uiState.innerTubeVideoFormats,
        audioFormats = uiState.innerTubeAudioFormats,
        video = video,
        subtitles = playerState.availableSubtitles,
        currentPlayingHeight = playerState.effectiveQuality,
        onDismiss = onDismiss,
        slot =
            MediaSheetSlot(
                expandedHeight = expandedHeight ?: defaultSheetExpandedHeight(),
                collapsedHeight = collapsedHeight,
                asSidePanel = asSidePanel,
                onProgressChange = onSheetProgressChange,
            ),
    )
}

@Composable
internal fun PlayerSleepTimerSheetHost(
    asSidePanel: Boolean,
    expandedHeight: Dp?,
    onDismiss: () -> Unit,
    collapsedHeight: Dp = 0.dp,
    onSheetProgressChange: (Float) -> Unit = {},
) {
    MediaSleepTimerSheet(
        onDismiss = onDismiss,
        expandedHeight = expandedHeight ?: defaultSheetExpandedHeight(),
        collapsedHeight = collapsedHeight,
        enableVerticalDismiss = !asSidePanel,
        asBottomSheet = !asSidePanel,
        onSheetProgressChange = onSheetProgressChange,
        modifier = if (asSidePanel) Modifier.fillMaxSize() else Modifier,
    )
}

@Composable
internal fun PlayerCommentsPanelHost(
    videoId: String,
    screenState: PlayerScreenState,
    viewModel: VideoPlayerViewModel,
    commentsUiState: PlayerCommentsUiState,
    artworkUrl: String?,
    onNavigateToChannel: (String) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    canFollowVideo: Boolean = true,
) {
    PlayerCommentsPanel(
        comments = commentsUiState.visibleComments(screenState),
        isLoading = commentsUiState.isLoading,
        isLoadingMore = commentsUiState.isLoadingMore,
        hasMore = commentsUiState.hasMore,
        selectedFilter = screenState.commentSortFilter,
        sortOptions = commentsUiState.sortOptions,
        sortNote = oldestCommentsNote(screenState.commentSortFilter, commentsUiState.oldestCapped, commentsUiState.comments.size),
        totalText = commentsUiState.totalText,
        artworkUrl = artworkUrl,
        showTimed = true,
        timedFollow = if (canFollowVideo) rememberPlayerCommentsTimedFollow(viewModel, screenState) else null,
        onFilterChanged = { filter ->
            commentsUiState.selectCommentSort(filter, videoId, screenState, viewModel)
        },
        onSeekMs = { EnhancedPlayerManager.getInstance().seekTo(it, exact = true) },
        onLoadReplies = { viewModel.loadCommentReplies(it) },
        onLoadMoreReplies = { viewModel.loadMoreCommentReplies(it) },
        onAuthorClick = { authorChannelRef ->
            onClose()
            onNavigateToChannel(authorChannelRef)
        },
        onLoadMore = { viewModel.loadMoreComments(videoId) },
        onClose = onClose,
        modifier = modifier,
        listState = screenState.commentsListState,
        threadState = screenState.commentThreads,
        isDisabled = commentsUiState.isDisabled,
    )
}

@Composable
internal fun PlayerLiveChatColumn(
    messages: List<LiveChatMessage>,
    isLoading: Boolean,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    isReplay: Boolean = false,
) {
    Column(modifier.fillMaxHeight()) {
        FlowSheetHeader(
            title = stringResource(if (isReplay) R.string.vid_chat_replay else R.string.vid_live_chat),
            onClose = onClose,
            contentPadding = PlayerPanelHeaderPadding,
            closeButtonSize = null,
            inSidePane = true,
        )
        LiveChatList(
            messages = messages,
            isLoading = isLoading,
            modifier = Modifier.fillMaxWidth().weight(1f),
        )
    }
}
