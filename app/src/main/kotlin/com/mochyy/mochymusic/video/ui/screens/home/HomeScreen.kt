// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.ui.screens.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.constants.ProfilePicUriKey
import com.mochyy.mochymusic.constants.UsernameKey
import com.mochyy.mochymusic.ui.theme.AppThemeState
import com.mochyy.mochymusic.utils.rememberPreference
import com.mochyy.mochymusic.viewmodels.UserProfileViewModel
import com.mochyy.mochymusic.video.data.local.HomeFeedColumns
import com.mochyy.mochymusic.video.data.local.HomeViewMode
import com.mochyy.mochymusic.video.data.local.PlayerPreferences
import com.mochyy.mochymusic.video.data.local.VideoHistoryEntry
import com.mochyy.mochymusic.video.data.model.Video
import com.mochyy.mochymusic.video.data.shorts.queue.ShortsQueueSource
import com.mochyy.mochymusic.video.player.DeepFlowManager
import com.mochyy.mochymusic.video.ui.OnTabReselected
import com.mochyy.mochymusic.video.ui.TabScrollEventBus
import com.mochyy.mochymusic.video.ui.components.layout.LocalFlowBottomInsets
import com.mochyy.mochymusic.video.ui.components.layout.floatAboveBottomChrome
import com.mochyy.mochymusic.video.ui.components.layout.navigation.FlowTab
import com.mochyy.mochymusic.video.ui.components.layout.topbar.FlowScrollAwayLayout
import com.mochyy.mochymusic.video.ui.components.layout.topbar.FlowTopBar
import com.mochyy.mochymusic.video.ui.components.layout.topbar.rememberFlowScrollAwayState
import com.mochyy.mochymusic.video.ui.components.rememberFeedGridLayout
import com.mochyy.mochymusic.video.ui.components.shared.FlowPullToRefreshBox
import com.mochyy.mochymusic.video.ui.components.shared.card.LocalVideoCardThumbnailOverlay
import com.mochyy.mochymusic.video.ui.screens.home.chips.HomeChipRow
import com.mochyy.mochymusic.video.ui.utils.reachUnderStatusBar
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

private const val MILLIS_PER_SECOND = 1000L

// Below this a preview has shown too little to be worth resuming from; the video opens as any other.
private const val MIN_HANDOFF_POSITION_MS = 1_000L

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    onVideoClick: (Video) -> Unit,
    onOpenPreview: (Video, positionMs: Long) -> Unit,
    onShortClick: (ShortsQueueSource) -> Unit,
    onSearchClick: () -> Unit,
    showSearchAction: Boolean = true,
    onNavigateToHistory: () -> Unit = {},
    onOpenShortsFeed: () -> Unit = {},
    onPlayMix: (videos: List<Video>, title: String) -> Unit = { _, _ -> },
    onOpenDownloads: (() -> Unit)? = null,
    onOpenLocalMedia: (() -> Unit)? = null,
    onOpenMovies: (() -> Unit)? = null,
    onOpenDrawer: () -> Unit = {},
    onOpenYou: () -> Unit = {},
    modifier: Modifier = Modifier,
    viewModel: HomeViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val preferences = remember(context) { PlayerPreferences(context) }
    val topBarHideOnScroll by preferences.topBarHideOnScroll.collectAsStateWithLifecycle(initialValue = true)
    val homeViewMode by preferences.homeViewMode.collectAsStateWithLifecycle(initialValue = HomeViewMode.GRID)
    val homeFeedColumns by preferences.homeFeedColumns.collectAsStateWithLifecycle(initialValue = HomeFeedColumns.AUTO)
    val homeFeedEnabled by preferences.homeFeedEnabled.collectAsStateWithLifecycle(initialValue = true)
    val refreshHomeOnReselect by preferences.refreshHomeOnReselect.collectAsStateWithLifecycle(initialValue = true)
    val showAppLogoIcon by preferences.showAppLogoIcon.collectAsStateWithLifecycle(initialValue = true)
    val deepFlowActive by preferences.deepFlowActive.collectAsStateWithLifecycle(initialValue = false)

    val gridStates = rememberHomeGridStates()
    val coroutineScope = rememberCoroutineScope()
    val chips by viewModel.chips.collectAsStateWithLifecycle()
    val headerState = rememberFlowScrollAwayState()
    val headerSpec = MaterialTheme.motionScheme.fastSpatialSpec<Float>()
    val snackbarHostState = remember { SnackbarHostState() }
    val refreshFailed = stringResource(R.string.vid_home_refresh_failed)
    val retryLabel = stringResource(R.string.vid_retry)

    LaunchedEffect(viewModel) {
        viewModel.refreshFailures.collectLatest {
            val result = snackbarHostState.showSnackbar(refreshFailed, actionLabel = retryLabel, duration = SnackbarDuration.Short)
            if (result == SnackbarResult.ActionPerformed) viewModel.refreshFeed()
        }
    }

    HomeFeedEffects(
        viewModel = viewModel,
        uiState = uiState,
        chips = chips,
        gridStates = gridStates,
        homeFeedEnabled = homeFeedEnabled,
        refreshHomeOnReselect = refreshHomeOnReselect,
    )

    val previewViewModel: HomePreviewViewModel = hiltViewModel()
    HomePreviewEffects(
        viewModel = previewViewModel,
        gridState = gridStates.feed,
        videos = uiState.videos,
        enabled = homeFeedEnabled && chips.isAll && homeViewMode != HomeViewMode.LIST,
    )
    val openVideo: (Video) -> Unit = { video ->
        val previewedTo = previewViewModel.openAt(video.id)
        if (previewedTo != null && previewedTo >= MIN_HANDOFF_POSITION_MS) onOpenPreview(video, previewedTo) else onVideoClick(video)
    }
    val previewOverlay =
        rememberHomePreviewOverlay(previewViewModel) { videoId ->
            uiState.videos.firstOrNull { it.id == videoId }?.let(openVideo)
        }

    val haptic = LocalHapticFeedback.current
    val homeLabel = stringResource(R.string.vid_nav_home)
    val deepFlowLabel = stringResource(R.string.vid_deep_flow_mode_title)
    val reselectHome: () -> Unit = { TabScrollEventBus.emitScrollToTop(FlowTab.Home.route) }
    val toggleDeepFlow: () -> Unit = {
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        coroutineScope.launch { DeepFlowManager.toggle(context) }
    }
    val logoClicks = Modifier.homeLogoClicks(homeLabel, deepFlowLabel, onClick = reselectHome, onLongClick = toggleDeepFlow)
    OnTabReselected(FlowTab.Home.route) { headerState.show(headerSpec) }

    Scaffold(
        modifier = modifier.fillMaxSize().reachUnderStatusBar(),
        contentWindowInsets = WindowInsets(0.dp),
        snackbarHost = {
            SnackbarHost(snackbarHostState, Modifier.floatAboveBottomChrome(LocalFlowBottomInsets.current))
        },
    ) { padding ->
        FlowScrollAwayLayout(
            modifier = Modifier.padding(padding),
            state = headerState,
            hideOnScroll = topBarHideOnScroll,
            header = {
                FlowTopBar(
                    title = {
                        Text(
                            stringResource(R.string.vid_app_name_uppercase),
                            modifier = logoClicks,
                            style =
                                MaterialTheme.typography.titleLarge.copy(
                                    fontWeight = FontWeight.ExtraBold,
                                    letterSpacing = 1.sp,
                                ),
                        )
                    },
                    leading = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            IconButton(onClick = onOpenDrawer) {
                                Icon(
                                    imageVector = Icons.Filled.Menu,
                                    contentDescription = stringResource(R.string.videos_drawer_menu),
                                    modifier = Modifier.size(24.dp),
                                )
                            }
                            if (showAppLogoIcon) {
                                Icon(
                                    painter = painterResource(R.drawable.nav_d_filled),
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(28.dp).then(logoClicks),
                                )
                            }
                        }
                    },
                    actions = {
                        if (showSearchAction) {
                            IconButton(onClick = onSearchClick) {
                                Icon(
                                    Icons.Outlined.Search,
                                    contentDescription = stringResource(R.string.vid_search),
                                )
                            }
                        }
                        val profileVm: UserProfileViewModel = hiltViewModel()
                        val socialProfile by profileVm.socialProfile.collectAsStateWithLifecycle()
                        val profilePic by rememberPreference(ProfilePicUriKey, defaultValue = "")
                        val username by rememberPreference(UsernameKey, defaultValue = "")
                        val avatar = socialProfile?.picture?.takeIf { it.isNotBlank() }
                            ?: profilePic.takeIf { it.isNotBlank() }
                        val initial = (socialProfile?.name?.takeIf { it.isNotBlank() }
                            ?: username.takeIf { it.isNotBlank() }
                            ?: "M").first().uppercase()
                        IconButton(onClick = onOpenYou) {
                            if (avatar != null) {
                                AsyncImage(
                                    model = avatar,
                                    contentDescription = stringResource(R.string.vid_library),
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.size(30.dp).clip(CircleShape),
                                )
                            } else {
                                androidx.compose.foundation.layout.Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(30.dp)
                                        .clip(CircleShape)
                                        .background(AppThemeState.palette.pillActiveBg),
                                ) {
                                    Text(
                                        text = initial,
                                        color = AppThemeState.palette.pillActiveText,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                            }
                        }
                    },
                )
                if (onOpenLocalMedia != null || onOpenMovies != null || (homeFeedEnabled && chips.chips.size > 1)) {
                    HomeChipRow(
                        state = chips,
                        onOpenLocalMedia = onOpenLocalMedia,
                        onOpenMovies = onOpenMovies,
                        onSelect = { key ->
                            coroutineScope.launch { headerState.show(headerSpec) }
                            viewModel.selectChip(key)
                        },
                    )
                }
            },
        ) { topPadding ->
            ResettableHomePullToRefreshBox(
                resetKey = uiState.isLoading && uiState.videos.isEmpty(),
                isRefreshing = if (chips.isAll) uiState.isRefreshing else chips.isRefreshing,
                onRefresh = { if (chips.isAll) viewModel.refreshFeed() else viewModel.refreshSelectedChip() },
                indicatorTopPadding = topPadding,
                modifier = Modifier.fillMaxSize(),
            ) {
                CompositionLocalProvider(LocalVideoCardThumbnailOverlay provides previewOverlay) {
                    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                        HomeFeedBody(
                            viewModel = viewModel,
                            uiState = uiState,
                            chips = chips,
                            gridStates = gridStates,
                            feedLayout = rememberFeedGridLayout(maxWidth, homeFeedColumns),
                            isListView = homeViewMode == HomeViewMode.LIST,
                            homeFeedEnabled = homeFeedEnabled,
                            onVideoClick = openVideo,
                            onPlayMix = onPlayMix,
                            onShortClick = onShortClick,
                            onNavigateToHistory = onNavigateToHistory,
                            onOpenShortsFeed = onOpenShortsFeed,
                            onOpenDownloads = onOpenDownloads,
                            topPadding = topPadding,
                            headerOffsetPx = { headerState.headerOffsetPx },
                        )
                    }
                }
            }
        }
    }
}

// Deliberately not data/model's VideoHistoryEntry.toVideo(): that one carries isShort, which would
// reroute a resumed short to the Shorts player instead of the video player.
internal fun VideoHistoryEntry.toResumeVideo(): Video =
    Video(
        id = videoId,
        title = title,
        channelName = channelName,
        channelId = channelId,
        thumbnailUrl = thumbnailUrl,
        duration = (duration / MILLIS_PER_SECOND).toInt(),
        viewCount = 0L,
        uploadDate = "",
    )

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ResettableHomePullToRefreshBox(
    resetKey: Boolean,
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    indicatorTopPadding: Dp,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    key(resetKey) {
        FlowPullToRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = onRefresh,
            indicatorTopPadding = indicatorTopPadding,
            modifier = modifier,
            content = content,
        )
    }
}
