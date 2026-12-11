// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.ui.screens.player.content

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import com.mochyy.mochymusic.video.data.local.PlayerRelatedCardStyle
import com.mochyy.mochymusic.video.data.model.RelatedCollection
import com.mochyy.mochymusic.video.data.model.Video
import com.mochyy.mochymusic.video.player.EnhancedPlayerState
import com.mochyy.mochymusic.video.ui.components.videoplayer.sheet.LiveChatPreview
import com.mochyy.mochymusic.video.ui.screens.player.VideoPlayerViewModel
import com.mochyy.mochymusic.video.ui.screens.player.dialogs.PlayerChaptersSheetHost
import com.mochyy.mochymusic.video.ui.screens.player.dialogs.PlayerCommentsPanelHost
import com.mochyy.mochymusic.video.ui.screens.player.dialogs.PlayerDescriptionSheetHost
import com.mochyy.mochymusic.video.ui.screens.player.dialogs.PlayerDownloadSheetHost
import com.mochyy.mochymusic.video.ui.screens.player.dialogs.PlayerLiveChatColumn
import com.mochyy.mochymusic.video.ui.screens.player.dialogs.PlayerQueueSheetHost
import com.mochyy.mochymusic.video.ui.screens.player.dialogs.PlayerSettingsSheetHost
import com.mochyy.mochymusic.video.ui.screens.player.dialogs.PlayerSleepTimerSheetHost
import com.mochyy.mochymusic.video.ui.screens.player.dialogs.PlayerTranscriptSheetHost
import com.mochyy.mochymusic.video.ui.screens.player.state.BindRelatedFocus
import com.mochyy.mochymusic.video.ui.screens.player.state.PlayerScreenState
import com.mochyy.mochymusic.video.ui.screens.player.state.PlayerSheet
import com.mochyy.mochymusic.video.ui.screens.player.state.RestingPaneContent
import com.mochyy.mochymusic.video.ui.screens.player.state.VideoPlayerPreferencesState
import com.mochyy.mochymusic.video.ui.screens.player.state.VideoPlayerUiState
import com.mochyy.mochymusic.video.ui.screens.player.state.hasTranscriptTrack
import com.mochyy.mochymusic.video.ui.screens.player.state.rememberPlayerCommentsUiState
import com.mochyy.mochymusic.video.ui.screens.player.state.restingSidePane
import kotlinx.coroutines.launch

private val QueueCardHorizontalPadding = 12.dp
private val QueueCardVerticalPadding = 8.dp

/**
 * Supporting pane of the wide player layout. Comments, live chat, the description, the transcript,
 * the chapters, the queue, the download sheet, the settings sheet with every page it owns and the
 * sleep timer take the pane over when opened, so the video stays visible instead of being covered by
 * a bottom sheet (#918); otherwise it shows what [restingSidePane] picks.
 */
@Composable
internal fun PlayerDetailSideColumn(
    video: Video,
    uiState: VideoPlayerUiState,
    playerState: EnhancedPlayerState,
    viewModel: VideoPlayerViewModel,
    screenState: PlayerScreenState,
    prefs: VideoPlayerPreferencesState,
    commentsEnabled: Boolean,
    showRelatedVideos: Boolean,
    relatedCardStyle: PlayerRelatedCardStyle,
    relatedCollections: List<RelatedCollection>,
    onVideoClick: (Video) -> Unit,
    onPlaylistClick: (String) -> Unit,
    onChannelClick: (String) -> Unit,
    modifier: Modifier = Modifier,
    queueCard: (@Composable () -> Unit)? = null,
) {
    val commentsUiState = rememberPlayerCommentsUiState(viewModel)
    val showsRelatedSkeleton = rememberRelatedSkeleton(video, uiState, screenState)
    val scope = rememberCoroutineScope()
    val playerPreferences = prefs.preferences
    val closeSheet = { screenState.closeSheet() }
    val closeLiveChat = {
        screenState.showLiveChatPanel = false
        screenState.closeSheet()
    }
    val resting =
        restingSidePane(
            liveChatAvailable = uiState.isLiveChatAvailable,
            liveChatOpen = screenState.showLiveChatPanel,
            showRelatedVideos = showRelatedVideos,
            commentsEnabled = commentsEnabled,
            commentsClosed = screenState.sidePaneCommentsClosed,
            isLive = uiState.isLive,
        )
    val closeComments = { screenState.sidePaneCommentsClosed = true }
    // Closing the comments the Comments card opened would land on the same comments at rest.
    val closeCommentsSheet = {
        screenState.closeSheet()
        if (resting.content == RestingPaneContent.COMMENTS) closeComments()
    }

    BoxWithConstraints(modifier) {
        val paneHeight = maxHeight
        val paneModifier = Modifier.fillMaxSize()
        when {
            screenState.activeSheet == PlayerSheet.Comments() && commentsEnabled -> {
                BackHandler(onBack = closeCommentsSheet)
                PaneContentColor {
                    PlayerCommentsPanelHost(
                        videoId = video.id,
                        screenState = screenState,
                        viewModel = viewModel,
                        commentsUiState = commentsUiState,
                        artworkUrl = video.thumbnailUrl,
                        onNavigateToChannel = onChannelClick,
                        onClose = closeSheet,
                        modifier = paneModifier,
                    )
                }
            }

            screenState.activeSheet == PlayerSheet.LiveChat() && uiState.isLiveChatAvailable -> {
                BackHandler(onBack = closeLiveChat)
                PaneContentColor {
                    PlayerLiveChatColumn(
                        messages = uiState.liveChatMessages,
                        isLoading = uiState.isLiveChatLoading,
                        onClose = closeLiveChat,
                        modifier = paneModifier,
                        isReplay = !uiState.isLive,
                    )
                }
            }

            screenState.isSettingsOpen -> {
                BackHandler(onBack = closeSheet)
                PlayerSettingsSheetHost(
                    screenState = screenState,
                    playerState = playerState,
                    uiState = uiState,
                    viewModel = viewModel,
                    playerPreferences = playerPreferences,
                    scope = scope,
                    rememberPlaybackSpeed = prefs.rememberPlaybackSpeed,
                    ambientModeEnabled = prefs.ambientModeEnabled,
                    ambientGlowEnabled = prefs.ambientGlowEnabled,
                    groupedQualitySelectorEnabled = prefs.groupedQualitySelectorEnabled,
                    rememberSubtitleLanguage = { language ->
                        scope.launch { playerPreferences.setPreferredSubtitleLanguage(language) }
                    },
                    asSidePanel = true,
                    expandedHeight = paneHeight,
                    onDismiss = closeSheet,
                )
            }

            screenState.activeSheet == PlayerSheet.Description -> {
                BackHandler(onBack = closeSheet)
                PlayerDescriptionSheetHost(
                    video = video,
                    uiState = uiState,
                    viewModel = viewModel,
                    asSidePanel = true,
                    expandedHeight = paneHeight,
                    onDismiss = closeSheet,
                    hasTranscriptTrack = hasTranscriptTrack(playerState),
                    onChaptersClick = { screenState.open(PlayerSheet.Chapters) },
                    onTranscriptClick = { screenState.open(PlayerSheet.Transcript) },
                    onChannelClick = onChannelClick,
                )
            }

            screenState.activeSheet == PlayerSheet.Transcript -> {
                BackHandler(onBack = closeSheet)
                PlayerTranscriptSheetHost(
                    viewModel = viewModel,
                    screenState = screenState,
                    playerState = playerState,
                    prefs = prefs,
                    chapters = uiState.chapters,
                    artworkUrl = video.thumbnailUrl,
                    exportTitle = video.title,
                    asSidePanel = true,
                    expandedHeight = paneHeight,
                    onDismiss = closeSheet,
                )
            }

            screenState.activeSheet == PlayerSheet.Chapters -> {
                BackHandler(onBack = closeSheet)
                PlayerChaptersSheetHost(
                    screenState = screenState,
                    chapters = uiState.chapters,
                    thumbnailUrl = video.thumbnailUrl,
                    asSidePanel = true,
                    expandedHeight = paneHeight,
                    onDismiss = closeSheet,
                )
            }

            screenState.activeSheet == PlayerSheet.Queue -> {
                BackHandler(onBack = closeSheet)
                PlayerQueueSheetHost(
                    asSidePanel = true,
                    expandedHeight = paneHeight,
                    onDismiss = closeSheet,
                )
            }

            screenState.activeSheet == PlayerSheet.Download -> {
                BackHandler(onBack = closeSheet)
                PlayerDownloadSheetHost(
                    video = video,
                    uiState = uiState,
                    playerState = playerState,
                    asSidePanel = true,
                    expandedHeight = paneHeight,
                    onDismiss = closeSheet,
                )
            }

            screenState.activeSheet == PlayerSheet.SleepTimer -> {
                BackHandler(onBack = closeSheet)
                PlayerSleepTimerSheetHost(
                    asSidePanel = true,
                    expandedHeight = paneHeight,
                    onDismiss = closeSheet,
                )
            }

            else -> {
                Column(paneModifier) {
                    if (queueCard != null) {
                        Box(Modifier.padding(horizontal = QueueCardHorizontalPadding, vertical = QueueCardVerticalPadding)) {
                            queueCard()
                        }
                    }
                    if (resting.liveChatEntry && resting.content != RestingPaneContent.RELATED) {
                        LiveChatPreview(onClick = { screenState.showLiveChatPanel = true }, isReplay = !uiState.isLive)
                    }
                    BoxWithConstraints(
                        Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                    ) {
                        val restingHeight = maxHeight
                        when (resting.content) {
                            RestingPaneContent.LIVE_CHAT -> {
                                PaneContentColor {
                                    PlayerLiveChatColumn(
                                        messages = uiState.liveChatMessages,
                                        isLoading = uiState.isLiveChatLoading,
                                        onClose = { screenState.showLiveChatPanel = false },
                                        modifier = paneModifier,
                                        isReplay = !uiState.isLive,
                                    )
                                }
                            }

                            RestingPaneContent.COMMENTS -> {
                                PaneContentColor {
                                    PlayerCommentsPanelHost(
                                        videoId = video.id,
                                        screenState = screenState,
                                        viewModel = viewModel,
                                        commentsUiState = commentsUiState,
                                        artworkUrl = video.thumbnailUrl,
                                        onNavigateToChannel = onChannelClick,
                                        onClose = closeComments,
                                        modifier = paneModifier,
                                    )
                                }
                            }

                            RestingPaneContent.DESCRIPTION -> {
                                PlayerDescriptionSheetHost(
                                    video = video,
                                    uiState = uiState,
                                    viewModel = viewModel,
                                    asSidePanel = true,
                                    expandedHeight = restingHeight,
                                    showClose = false,
                                    onDismiss = closeSheet,
                                    hasTranscriptTrack = hasTranscriptTrack(playerState),
                                    onChaptersClick = { screenState.open(PlayerSheet.Chapters) },
                                    onTranscriptClick = { screenState.open(PlayerSheet.Transcript) },
                                    onChannelClick = onChannelClick,
                                )
                            }

                            RestingPaneContent.RELATED -> {
                                val relatedListState = rememberLazyListState()
                                BindRelatedFocus(
                                    focus = screenState.relatedFocus,
                                    listState = relatedListState,
                                    firstIndex = if (uiState.isLiveChatAvailable) 1 else 0,
                                    enabled = !showsRelatedSkeleton && uiState.relatedVideos.isNotEmpty(),
                                )
                                LazyColumn(
                                    modifier = paneModifier,
                                    state = relatedListState,
                                    contentPadding = PaddingValues(bottom = 80.dp),
                                ) {
                                    if (uiState.isLiveChatAvailable) {
                                        item {
                                            LiveChatPreview(onClick = { screenState.showLiveChatPanel = true }, isReplay = !uiState.isLive)
                                        }
                                    }
                                    if (showsRelatedSkeleton) {
                                        relatedVideosSkeleton(video.thumbnailUrl, relatedCardStyle)
                                    } else {
                                        relatedVideosContent(
                                            relatedVideos = uiState.relatedVideos,
                                            onVideoClick = onVideoClick,
                                            cardStyle = relatedCardStyle,
                                            firstCardModifier = Modifier.focusRequester(screenState.relatedFocus.firstCard),
                                            upNextVideoId = uiState.labelledUpNext(playerState.hasNext),
                                            collections = relatedCollections,
                                            onPlaylistClick = onPlaylistClick,
                                        )
                                        if (uiState.relatedVideos.isNotEmpty()) {
                                            relatedVideosFooter(
                                                continuation = uiState.relatedContinuation,
                                                append = uiState.relatedAppend,
                                                enabled = screenState.isPlayerExpanded,
                                                onLoadMore = { viewModel.loadMoreRelated(video.id) },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** The pane draws on the page background, not a Surface, so untinted panel icons need a content colour. */
@Composable
private fun PaneContentColor(content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface, content = content)
}
