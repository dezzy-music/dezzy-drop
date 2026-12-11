package com.mochyy.mochymusic.ui.screens.library

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.mochyy.mochymusic.LocalPlayerAwareWindowInsets
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.ui.component.detail.PlaylistTrackRow
import com.mochyy.mochymusic.ui.screens.Screens
import com.mochyy.mochymusic.ui.screens.playlist.GeneratedNoResults
import com.mochyy.mochymusic.ui.screens.playlist.GeneratedPlaylistPage
import com.mochyy.mochymusic.ui.screens.video.VideoLaunchBridge
import com.mochyy.mochymusic.ui.utils.backToMain
import com.mochyy.mochymusic.viewmodels.LibraryHomeViewModel

@Composable
fun LibraryDownloadedVideosScreen(
    navController: NavController,
    viewModel: LibraryHomeViewModel = hiltViewModel(),
) {
    val downloadedVideos by viewModel.downloadedVideos.collectAsStateWithLifecycle()
    val title = stringResource(R.string.library_downloaded_videos)
    var query by remember { mutableStateOf(TextFieldValue()) }
    val listState = rememberLazyListState()

    val filtered =
        remember(downloadedVideos, query.text) {
            val q = query.text.trim()
            if (q.isBlank()) {
                downloadedVideos
            } else {
                downloadedVideos.filter {
                    it.download.title.contains(q, ignoreCase = true) ||
                        it.download.uploader.contains(q, ignoreCase = true)
                }
            }
        }

    val totalSeconds = remember(downloadedVideos) { downloadedVideos.sumOf { it.download.duration.coerceAtLeast(0L).toInt() } }

    fun openVideo(videoId: String) {
        VideoLaunchBridge.requestPlay(videoId)
        navController.navigate(Screens.Videos.route)
    }

    GeneratedPlaylistPage(
        title = title,
        coverUrl = downloadedVideos.firstOrNull { it.download.thumbnailUrl.isNotBlank() }?.download?.thumbnailUrl,
        stats = "${downloadedVideos.size} • ${listeningTime(totalSeconds)}",
        lazyListState = listState,
        contentPadding =
            LocalPlayerAwareWindowInsets.current
                .only(WindowInsetsSides.Bottom)
                .union(WindowInsets.ime)
                .asPaddingValues(),
        isPlaying = false,
        onPlayClick = { downloadedVideos.firstOrNull()?.let { openVideo(it.download.videoId) } },
        onShuffleClick = { downloadedVideos.randomOrNull()?.let { openVideo(it.download.videoId) } },
        query = query,
        onQueryChange = { query = it },
        searchPlaceholder = stringResource(R.string.library_downloaded_videos_search),
        onBackClick = { navController.navigateUp() },
        onBackLongClick = { navController.backToMain() },
    ) {
        if (filtered.isEmpty()) {
            item(key = "empty", contentType = "empty") {
                if (query.text.isNotBlank()) GeneratedNoResults(query.text) else LibraryEmptyState()
            }
        }
        items(filtered, key = { "dl_video_${it.download.videoId}" }, contentType = { "track" }) { item ->
            val dl = item.download
            val durationText =
                dl.duration.takeIf { it > 0L }?.let { sec ->
                    val m = sec / 60
                    val s = sec % 60
                    "$m:${s.toString().padStart(2, '0')}"
                }
            val subtitle = listOfNotNull(dl.uploader.takeIf { it.isNotBlank() }, durationText).joinToString("  •  ")
            PlaylistTrackRow(
                thumbnailUrl = dl.thumbnailUrl,
                songId = dl.videoId,
                title = dl.title,
                subtitle = subtitle,
                isActive = false,
                isPlaying = false,
                onClick = { openVideo(dl.videoId) },
                onLongClick = { openVideo(dl.videoId) },
                onMenuClick = { openVideo(dl.videoId) },
            )
        }
        item(key = "bottom_spacer", contentType = "spacer") { Spacer(Modifier.height(50.dp)) }
    }
}
