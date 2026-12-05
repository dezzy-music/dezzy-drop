package com.mochyy.mochymusic.ui.screens.video

import android.annotation.SuppressLint
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.mochyy.mochymusic.video.data.shorts.queue.ShortsQueueSource
import com.mochyy.mochymusic.video.player.GlobalPlayerState
import com.mochyy.mochymusic.video.ui.LinkDestination
import com.mochyy.mochymusic.video.ui.StatusBarHeroState
import com.mochyy.mochymusic.video.ui.LocalStatusBarHero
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
import com.mochyy.mochymusic.video.ui.navigateToYoutubeChannel
import com.mochyy.mochymusic.video.ui.openShortsOrPlayer
import com.mochyy.mochymusic.video.ui.screens.home.HomeViewModel
import com.mochyy.mochymusic.video.ui.screens.player.VideoPlayerHost
import com.mochyy.mochymusic.video.ui.screens.player.VideoPlayerViewModel
import com.mochyy.mochymusic.video.data.local.SearchFilter
import com.mochyy.mochymusic.video.ui.screens.search.searchRoute
import com.mochyy.mochymusic.video.ui.screens.settings.rememberNewSettings
import com.mochyy.mochymusic.video.utils.YouTubeLink

@SuppressLint("UnusedMaterial3ScaffoldPaddingParameter")
@androidx.annotation.OptIn(UnstableApi::class)
@Composable
fun VideosScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val activity = context as ComponentActivity
    val navController = rememberNavController()
    val homeViewModel: HomeViewModel = hiltViewModel()
    val playerViewModel: VideoPlayerViewModel = hiltViewModel(activity)
    val playerUiStateResult = playerViewModel.uiState.collectAsStateWithLifecycle()
    val activeVideo by GlobalPlayerState.currentVideo.collectAsStateWithLifecycle()
    val playerSheetState = rememberPlayerDraggableState()
    val playerVisibleState = remember { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }
    val statusBarHero = remember { StatusBarHeroState() }

    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = remember { mutableStateOf("home") }
    LaunchedEffect(backStackEntry) {
        currentRoute.value = backStackEntry?.destination?.route ?: "home"
    }

    LaunchedEffect(activeVideo) {
        if (activeVideo != null) {
            playerVisibleState.value = true
        }
    }

    val mediaNavigator =
        remember(navController, playerViewModel, playerSheetState) {
            object : MediaNavigator {
                override fun openChannel(channelId: String) {
                    if (playerSheetState.currentValue == PlayerSheetValue.Expanded) playerSheetState.collapse()
                    navController.navigateToYoutubeChannel(channelId)
                }

                override fun openArtist(artistId: String) = openChannel(artistId)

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
                            navController.openShortsOrPlayer(ShortsQueueSource.SeededFeed(dest.videoId), false)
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
    ) {
        Scaffold(
            modifier = modifier.fillMaxSize(),
            snackbarHost = { SnackbarHost(snackbarHostState) },
        ) { innerPadding ->
            Box(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
            ) {
                NavHost(
                    navController = navController,
                    startDestination = "home",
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
                        openDownloads = { navController.navigate(DOWNLOADS_ROUTE) },
                        openLocalMedia = { navController.navigate(LOCAL_MEDIA_ROUTE) },
                    )
                }

                VideoPlayerHost(
                    video = activeVideo,
                    isVisible = playerVisibleState.value,
                    playerSheetState = playerSheetState,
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
