package com.mochyy.mochymusic.ui.screens.video

import androidx.compose.foundation.background
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.Brush
import com.mochyy.mochymusic.constants.PureBlackKey
import com.mochyy.mochymusic.modules.skin.ActiveSkin
import com.mochyy.mochymusic.movies.StreamArtwork
import com.mochyy.mochymusic.ui.component.GlassState
import com.mochyy.mochymusic.ui.component.glassRoot
import com.mochyy.mochymusic.ui.theme.CustomBackgroundStore
import com.mochyy.mochymusic.ui.theme.LocalAppPalette
import com.mochyy.mochymusic.utils.rememberPreference
import com.mochyy.mochymusic.video.ui.theme.LocalFlowBackdrop
import com.mochyy.mochymusic.video.ui.components.layout.navigation.LOCAL_MEDIA_TAB_ROUTE
import com.mochyy.mochymusic.video.utils.NetworkState

import android.annotation.SuppressLint
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.mochyy.mochymusic.LocalAppBarHeight
import com.mochyy.mochymusic.LocalHideAppChrome
import com.mochyy.mochymusic.LocalHideMusicMiniPlayer
import com.mochyy.mochymusic.video.data.shorts.queue.ShortsQueueSource
import com.mochyy.mochymusic.video.player.GlobalPlayerState
import com.mochyy.mochymusic.video.ui.LinkDestination
import com.mochyy.mochymusic.video.ui.StatusBarHeroState
import com.mochyy.mochymusic.video.ui.LocalStatusBarHero
import com.mochyy.mochymusic.video.ui.components.layout.FlowBottomInsets
import com.mochyy.mochymusic.video.ui.components.layout.LocalFlowBottomInsets
import com.mochyy.mochymusic.video.ui.components.layout.LocalFlowSnackbarHostState
import com.mochyy.mochymusic.video.ui.components.layout.navigation.DOWNLOADS_ROUTE
import com.mochyy.mochymusic.video.ui.components.layout.navigation.LOCAL_MEDIA_ROUTE
import com.mochyy.mochymusic.video.ui.components.layout.navigation.LocalMediaNavigator
import com.mochyy.mochymusic.video.ui.components.layout.navigation.MediaNavigator
import com.mochyy.mochymusic.video.ui.components.settings.LocalNewSettings
import com.mochyy.mochymusic.video.ui.components.settings.SettingsTarget
import com.mochyy.mochymusic.video.ui.components.videoplayer.PlayerSheetValue
import com.mochyy.mochymusic.video.ui.components.videoplayer.rememberPlayerDraggableState
import com.mochyy.mochymusic.video.ui.flowAppGraph
import com.mochyy.mochymusic.video.ui.linkDestination
import com.mochyy.mochymusic.video.ui.linkedVideo
import com.mochyy.mochymusic.video.ui.navigateToYoutubeChannel
import com.mochyy.mochymusic.video.ui.openShortsOrPlayer
import com.mochyy.mochymusic.video.ui.screens.home.HomeViewModel
import com.mochyy.mochymusic.video.ui.screens.player.VideoPlayerHost
import com.mochyy.mochymusic.video.ui.screens.player.VideoPlayerViewModel
import com.mochyy.mochymusic.video.data.local.SearchFilter
import com.mochyy.mochymusic.video.ui.screens.search.searchRoute
import com.mochyy.mochymusic.video.ui.screens.settings.rememberNewSettings
import com.mochyy.mochymusic.video.ui.screens.subscriptions.SubscriptionsViewModel
import com.mochyy.mochymusic.video.utils.YouTubeLink
import kotlinx.coroutines.launch

@SuppressLint("UnusedMaterial3ScaffoldPaddingParameter")
@androidx.annotation.OptIn(UnstableApi::class)
@Composable
fun VideosScreen(
    modifier: Modifier = Modifier,
    onOpenMusicArtist: (String) -> Unit = {},
) {
    val context = LocalContext.current
    val activity = context as ComponentActivity
    val navController = rememberNavController()
    val homeViewModel: HomeViewModel = hiltViewModel()
    val subscriptionsViewModel: SubscriptionsViewModel = hiltViewModel()
    val subscriptionsState by subscriptionsViewModel.uiState.collectAsStateWithLifecycle()
    val playerViewModel: VideoPlayerViewModel = hiltViewModel(activity)
    val playerUiStateResult = playerViewModel.uiState.collectAsStateWithLifecycle()
    val activeVideo by GlobalPlayerState.currentVideo.collectAsStateWithLifecycle()
    val playerSheetState = rememberPlayerDraggableState()
    val playerVisibleState = remember { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }
    val statusBarHero = remember { StatusBarHeroState() }
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val drawerGlass = remember { GlassState() }
    val palette = LocalAppPalette.current
    val scope = rememberCoroutineScope()

    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = remember { mutableStateOf("home") }
    LaunchedEffect(backStackEntry) {
        currentRoute.value = backStackEntry?.destination?.route ?: "home"
    }
    val currentPlaylistId = backStackEntry?.arguments?.getString("playlistId")
    val isInShorts = currentRoute.value.startsWith("shorts")
    val isVideoActive = activeVideo != null && playerVisibleState.value
    val isVideoExpanded = isVideoActive && playerSheetState.currentValue == PlayerSheetValue.Expanded
    val isFullscreenChromeHidden = isVideoExpanded || isInShorts
    val canSwipeDrawer = !isVideoExpanded && !isInShorts

    val hideAppChrome = LocalHideAppChrome.current
    val hideMusicMiniPlayer = LocalHideMusicMiniPlayer.current
    LaunchedEffect(isFullscreenChromeHidden) {
        hideAppChrome.value = isFullscreenChromeHidden
    }
    LaunchedEffect(isVideoActive) {
        hideMusicMiniPlayer.value = isVideoActive
    }
    DisposableEffect(Unit) {
        onDispose {
            hideAppChrome.value = false
            hideMusicMiniPlayer.value = false
        }
    }

    val systemBottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val appBarHeight = LocalAppBarHeight.current
    val systemInsetState = rememberUpdatedState(systemBottomInset)
    val barHeightState = rememberUpdatedState(appBarHeight)
    val barShownState = rememberUpdatedState(!isFullscreenChromeHidden)
    val miniPlayerHeightState = rememberUpdatedState(64.dp)
    val miniPlayerShownState = rememberUpdatedState(isVideoActive && !isVideoExpanded)
    val flowBottomInsets = remember {
        FlowBottomInsets(
            systemInset = systemInsetState,
            barHeight = barHeightState,
            barShown = barShownState,
            miniPlayerHeight = miniPlayerHeightState,
            miniPlayerShown = miniPlayerShownState,
            barFraction = { if (barShownState.value) 1f else 0f },
            miniPlayerFraction = { if (miniPlayerShownState.value) 1f else 0f },
        )
    }
    val videoBottomPadding = if (isFullscreenChromeHidden) systemBottomInset else systemBottomInset + appBarHeight

    BackHandler(enabled = drawerState.isOpen) {
        scope.launch { drawerState.close() }
    }

    LaunchedEffect(activeVideo) {
        if (activeVideo != null) {
            playerVisibleState.value = true
        }
    }

    val initialRoute = remember {
        if (VideoLaunchBridge.pendingLocalLibrary.value || !NetworkState.isOnline(context)) LOCAL_MEDIA_TAB_ROUTE else "home"
    }
    val pendingLocalLibrary by VideoLaunchBridge.pendingLocalLibrary.collectAsStateWithLifecycle()
    LaunchedEffect(pendingLocalLibrary, backStackEntry) {
        if (pendingLocalLibrary && backStackEntry != null) {
            VideoLaunchBridge.consumeLocalLibrary()
            if (backStackEntry?.destination?.route != LOCAL_MEDIA_TAB_ROUTE) {
                navController.navigate(LOCAL_MEDIA_ROUTE) { launchSingleTop = true }
            }
        }
    }
    val pendingRoute by VideoLaunchBridge.pendingRoute.collectAsStateWithLifecycle()
    LaunchedEffect(pendingRoute, backStackEntry) {
        val route = pendingRoute ?: return@LaunchedEffect
        if (backStackEntry == null) return@LaunchedEffect
        VideoLaunchBridge.consumeRoute()
        navController.navigate(route) { launchSingleTop = true }
    }
    val pendingLocalVideo by VideoLaunchBridge.pendingLocalVideo.collectAsStateWithLifecycle()
    LaunchedEffect(pendingLocalVideo) {
        val video = pendingLocalVideo ?: return@LaunchedEffect
        VideoLaunchBridge.consumeLocalVideo()
        playerVisibleState.value = true
        playerViewModel.playVideo(video)
        playerSheetState.expand()
    }

    val pendingLaunch by VideoLaunchBridge.pending.collectAsStateWithLifecycle()
    LaunchedEffect(pendingLaunch) {
        val req = pendingLaunch ?: return@LaunchedEffect
        VideoLaunchBridge.consume()
        playerVisibleState.value = true
        playerViewModel.playVideo(
            video = linkedVideo(req.videoId),
            startPositionMs = req.startPositionMs,
        )
        playerSheetState.expand()
    }

    val pendingChannel by VideoLaunchBridge.pendingChannel.collectAsStateWithLifecycle()
    LaunchedEffect(pendingChannel) {
        val channelId = pendingChannel ?: return@LaunchedEffect
        VideoLaunchBridge.consumeChannel()
        if (playerSheetState.currentValue == PlayerSheetValue.Expanded) {
            playerSheetState.collapse()
        }
        navController.navigateToYoutubeChannel(channelId)
    }

    val pendingSearch by VideoLaunchBridge.pendingSearch.collectAsStateWithLifecycle()
    LaunchedEffect(pendingSearch) {
        val searchQuery = pendingSearch ?: return@LaunchedEffect
        VideoLaunchBridge.consumeSearch()
        if (playerSheetState.currentValue == PlayerSheetValue.Expanded) {
            playerSheetState.collapse()
        }
        navController.navigate(searchRoute(searchQuery, SearchFilter(), 0))
    }

    val disableShortsPlayer by playerViewModel.disableShortsPlayer.collectAsStateWithLifecycle(initialValue = false)
    val currentDisableShortsPlayer = rememberUpdatedState(disableShortsPlayer)
    val mediaNavigator =
        remember(navController, playerViewModel, playerSheetState) {
            object : MediaNavigator {
                override fun openChannel(channelId: String) {
                    if (playerSheetState.currentValue == PlayerSheetValue.Expanded) playerSheetState.collapse()
                    navController.navigateToYoutubeChannel(channelId)
                }

                override fun openArtist(artistId: String) {
                    if (playerSheetState.currentValue == PlayerSheetValue.Expanded) playerSheetState.collapse()
                    onOpenMusicArtist(artistId)
                }

                override fun openAlbum(albumId: String) = Unit

                override fun openMusicPlaylist(playlistId: String) = Unit

                override fun openEqualizer() = Unit

                override fun openSettings(target: SettingsTarget) {
                    if (playerSheetState.currentValue == PlayerSheetValue.Expanded) playerSheetState.collapse()
                    navController.navigate("settings?target=${target.encode()}")
                }

                override fun openLink(link: YouTubeLink): Boolean {
                    if (playerSheetState.currentValue == PlayerSheetValue.Expanded) playerSheetState.collapse()
                    return when (val dest = linkDestination(link)) {
                        is LinkDestination.Video -> {
                            navController.navigate("player/${dest.videoId}")
                            true
                        }
                        is LinkDestination.Short -> {
                            navController.openShortsOrPlayer(
                                ShortsQueueSource.SeededFeed(dest.videoId),
                                currentDisableShortsPlayer.value,
                            )
                            true
                        }
                        is LinkDestination.Page -> {
                            navController.navigate(dest.route)
                            true
                        }
                        null -> false
                    }
                }

                override fun openSearch(query: String) {
                    if (playerSheetState.currentValue == PlayerSheetValue.Expanded) playerSheetState.collapse()
                    navController.navigate(searchRoute(query, SearchFilter(), 0))
                }
            }
        }

    CompositionLocalProvider(
        LocalFlowSnackbarHostState provides snackbarHostState,
        LocalMediaNavigator provides mediaNavigator,
        LocalNewSettings provides rememberNewSettings(),
        LocalStatusBarHero provides statusBarHero,
        LocalFlowBottomInsets provides flowBottomInsets,
    ) {
        ModalNavigationDrawer(
            drawerState = drawerState,
            gesturesEnabled = canSwipeDrawer,
            scrimColor = Color.Black.copy(alpha = 0.60f),
            drawerContent = {
                VideosDrawerContent(
                    glass = drawerGlass,
                    currentRoute = currentRoute.value,
                    currentPlaylistId = currentPlaylistId,
                    subscribedChannels = subscriptionsState.subscribedChannels,
                    newUploadChannelIds = subscriptionsState.newUploadChannelIds,
                    onNavigateRoute = { route ->
                        scope.launch { drawerState.close() }
                        navController.navigate(route) {
                            launchSingleTop = true
                        }
                    },
                    onOpenShorts = {
                        scope.launch { drawerState.close() }
                        navController.openShortsOrPlayer(ShortsQueueSource.Feed, false)
                    },
                    onOpenChannel = { channelId ->
                        scope.launch { drawerState.close() }
                        navController.navigateToYoutubeChannel(channelId)
                    },
                )
            },
        ) {
            Box(modifier = modifier.fillMaxSize().glassRoot(drawerGlass)) {
                val customBackground by CustomBackgroundStore.config.collectAsStateWithLifecycle()
                val home by homeViewModel.uiState.collectAsStateWithLifecycle()
                val pureBlack by rememberPreference(PureBlackKey, false)
                val hasCustom = customBackground.enabled && !customBackground.localFilePath.isNullOrBlank()
                val module = ActiveSkin.appBackground
                val hasModule = module != null &&
                    (module.background.screens.isEmpty() || "videos" in module.background.screens)
                val base = if (pureBlack && palette.isDark) Color.Black else palette.page
                val artwork = home.videos.firstOrNull()?.thumbnailUrl?.takeIf { it.isNotBlank() }
                if (!isVideoExpanded) {
                    // with a wallpaper, MainActivity already draws it exactly as on Home: nothing on top
                    if (!hasCustom && !hasModule) {
                        Box(Modifier.fillMaxSize().background(base))
                        if (!(pureBlack && palette.isDark) && artwork != null) {
                            StreamArtwork(artwork)
                            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
                                0f to base.copy(alpha = 0.55f),
                                0.45f to base.copy(alpha = 0.45f),
                                0.8f to base,
                                1f to base,
                            )))
                        }
                    }
                }
                Scaffold(
                    modifier = Modifier.fillMaxSize(),
                    containerColor = if (isVideoExpanded) Color.Black else Color.Transparent,
                    contentWindowInsets = WindowInsets.systemBars.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
                    snackbarHost = { SnackbarHost(snackbarHostState) },
                ) { innerPadding ->
                    val contentPadding =
                        if (isInShorts) {
                            PaddingValues(bottom = flowBottomInsets.systemBottom)
                        } else {
                            innerPadding
                        }
                    Box(
                        modifier =
                            Modifier
                                .fillMaxSize()
                                // settings is a solid page, so the strip behind the clock is solid too
                                .background(if (currentRoute.value.startsWith("settings")) MaterialTheme.colorScheme.background else Color.Transparent)
                                .padding(contentPadding),
                    ) {
                        CompositionLocalProvider(LocalFlowBackdrop provides !isVideoExpanded) {
                            MaterialTheme(colorScheme = MaterialTheme.colorScheme.copy(outlineVariant = Color.Transparent)) {
                                NavHost(
                                    navController = navController,
                                    startDestination = initialRoute,
                                ) {
                                    flowAppGraph(
                                        navController = navController,
                                        mediaNavigator = mediaNavigator,
                                        currentRoute = currentRoute,
                                        playerSheetState = playerSheetState,
                                        homeViewModel = homeViewModel,
                                        playerViewModel = playerViewModel,
                                        playerUiStateResult = playerUiStateResult,
                                        playerVisibleState = playerVisibleState,
                                        defaultStartRoute = initialRoute,
                                        openDownloads = { navController.navigate(DOWNLOADS_ROUTE) },
                                        openLocalMedia = { navController.navigate(LOCAL_MEDIA_ROUTE) },
                                        openMovies = { com.mochyy.mochymusic.movies.openLiveTv(context) },
                                        onOpenDrawer = { scope.launch { drawerState.open() } },
                                    )
                                }
                            }
                        }
                    }
                }

                VideoPlayerHost(
                    video = activeVideo,
                    isVisible = playerVisibleState.value,
                    playerSheetState = playerSheetState,
                    bottomPadding = videoBottomPadding,
                    onClose = {
                        playerVisibleState.value = false
                        playerViewModel.clearVideo()
                    },
                    onMinimize = { playerSheetState.collapse() },
                    onNavigateToChannel = { channelId -> mediaNavigator.openChannel(channelId) },
                    onNavigateToShorts = { shortId ->
                        playerSheetState.collapse()
                        navController.openShortsOrPlayer(ShortsQueueSource.SeededFeed(shortId), false)
                    },
                    onNavigateToPlaylist = { playlistId ->
                        playerSheetState.collapse()
                        navController.navigate("playlist/$playlistId")
                    },
                )
            }
        }
    }
}
