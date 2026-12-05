// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.ui

import androidx.compose.ui.res.stringResource
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.video.player.GlobalPlayerState
import com.mochyy.mochymusic.video.ui.components.layout.navigation.DOWNLOADS_ROUTE
import com.mochyy.mochymusic.video.ui.components.layout.navigation.DOWNLOADS_TAB_ROUTE
import com.mochyy.mochymusic.video.ui.components.layout.navigation.MediaNavigator
import com.mochyy.mochymusic.video.ui.screens.library.DownloadsScreen
import com.mochyy.mochymusic.video.ui.screens.player.VideoPlayerViewModel

/** The downloads page, opened over a screen with a back arrow, and as the Downloads tab without one. */
internal fun NavGraphBuilder.downloadsRoutes(
    navController: NavHostController,
    mediaNavigator: MediaNavigator,
    playerViewModel: VideoPlayerViewModel,
    onMusicStarted: () -> Unit,
) {
    listOf(DOWNLOADS_ROUTE, DOWNLOADS_TAB_ROUTE).forEach { route ->
        page(route) {
            val downloadsTitle = stringResource(R.string.vid_library_downloads_label)
            DownloadsScreen(
                onBackClick = if (route == DOWNLOADS_ROUTE) ({ navController.popBackStack() }) else null,
                onVideoClick = { videos, index ->
                    val videoList = videos.map { it.video }
                    playerViewModel.playPlaylist(videoList, index, downloadsTitle)
                    GlobalPlayerState.setCurrentVideo(videoList[index])
                },
                onMusicClick = { _, _ -> },
                onOpenCollection = { summary ->
                    if (summary.collection.kind.isMusic) {
                        mediaNavigator.openMusicPlaylist(summary.collection.id)
                    } else {
                        navController.navigate("playlist/${summary.collection.id}")
                    }
                },
                onHomeClick = {
                    navController.navigate("home") {
                        popUpTo("home") { inclusive = true }
                    }
                },
            )
        }
    }
}
