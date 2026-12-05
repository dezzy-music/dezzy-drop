// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.ui

import androidx.compose.ui.res.stringResource
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.video.data.localmedia.toVideo
import com.mochyy.mochymusic.video.ui.components.layout.navigation.LOCAL_MEDIA_ROUTE
import com.mochyy.mochymusic.video.ui.components.layout.navigation.LOCAL_MEDIA_TAB_ROUTE
import com.mochyy.mochymusic.video.ui.components.settings.SettingsDestination
import com.mochyy.mochymusic.video.ui.components.settings.SettingsTarget
import com.mochyy.mochymusic.video.ui.screens.library.LocalMediaScreen
import com.mochyy.mochymusic.video.ui.screens.player.VideoPlayerViewModel

/** The local media page, opened from Library with a back arrow, and as the Local media tab without one. */
internal fun NavGraphBuilder.localMediaRoutes(
    navController: NavHostController,
    playerViewModel: VideoPlayerViewModel,
    onMusicStarted: () -> Unit,
) {
    listOf(LOCAL_MEDIA_ROUTE, LOCAL_MEDIA_TAB_ROUTE).forEach { route ->
        page(route) {
            val localTitle = stringResource(R.string.vid_local_media_title)
            LocalMediaScreen(
                onBackClick = if (route == LOCAL_MEDIA_ROUTE) ({ navController.popBackStack() }) else null,
                onPlayVideos = { items, index, shuffle ->
                    playerViewModel.playPlaylist(items.map { it.toVideo() }, index, localTitle, shuffle)
                },
                onPlayMusic = { _, _, _ -> },
                onOpenSettings = {
                    navController.navigate("settings?target=${SettingsTarget(SettingsDestination.LOCAL_MEDIA).encode()}")
                },
            )
        }
    }
}
