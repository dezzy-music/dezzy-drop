package com.mochyy.mochymusic.ui.screens.library

import android.content.Context
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.navigation.NavController
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.audiobook.AudiobookRepository
import com.mochyy.mochymusic.podcast.PodcastLibrary
import com.mochyy.mochymusic.radio.RadioStore
import com.mochyy.mochymusic.ui.screens.Screens
import com.mochyy.mochymusic.ui.screens.video.VideoLaunchBridge
import com.mochyy.mochymusic.video.data.local.LikedVideosRepository
import com.mochyy.mochymusic.video.data.local.PlaylistRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

// hands the video lists and the audiobook shelf to the cards below, the podcast and radio stores are plain objects read straight from the screen
@HiltViewModel
class LibraryStreamViewModel @Inject constructor(
    @ApplicationContext context: Context,
    playlists: PlaylistRepository,
    val audiobooks: AudiobookRepository,
) : ViewModel() {
    val savedVideos = playlists.getVideoOnlyWatchLaterFlow()
    val likedVideos = LikedVideosRepository.getInstance(context).getLikedVideosFlow()
    val videoPlaylists = playlists.getUserCreatedVideoPlaylistsFlow()
}

/** Cards for the video, audiobook, podcast and radio libraries; each one hides itself when it has nothing and opens the screen that already exists for it. */
@Composable
fun LibraryStreamCards(navController: NavController) {
    val context = LocalContext.current
    val viewModel: LibraryStreamViewModel = hiltViewModel()
    LaunchedEffect(Unit) {
        RadioStore.load(context)
        PodcastLibrary.load(context)
    }
    val saved by viewModel.savedVideos.collectAsState(initial = emptyList())
    val liked by viewModel.likedVideos.collectAsState(initial = emptyList())
    val videoLists by viewModel.videoPlaylists.collectAsState(initial = emptyList())
    val books by viewModel.audiobooks.userShelf.collectAsState()
    val podcasts by PodcastLibrary.library.collectAsState()
    val radios by RadioStore.library.collectAsState()

    // the Videos tab opens on the page asked for, like the local library link does
    val openVideos = { route: String ->
        VideoLaunchBridge.requestRoute(route)
        navController.navigate(Screens.Videos.route) { launchSingleTop = true }
    }
    val entries = buildList {
        if (saved.isNotEmpty()) add(LibraryCardEntry(stringResource(R.string.library_card_saved_videos), saved.size,
            saved.take(4).map { it.thumbnailUrl }, { openVideos("playlist/${PlaylistRepository.WATCH_LATER_ID}") }))
        if (liked.isNotEmpty()) add(LibraryCardEntry(stringResource(R.string.library_card_liked_videos), liked.size,
            liked.take(4).map { it.thumbnail }, { openVideos("playlist/${PlaylistRepository.LIKED_VIDEOS_ID}") }))
        if (videoLists.isNotEmpty()) add(LibraryCardEntry(stringResource(R.string.library_card_video_playlists), videoLists.size,
            videoLists.take(4).map { it.thumbnailUrl }, { openVideos("playlists") }))
        if (books.isNotEmpty()) add(LibraryCardEntry(stringResource(R.string.library_card_audiobooks), books.size,
            books.take(4).map { it.coverUrl }, { navController.navigate("audiobooks/library") }))
        if (podcasts.followed.isNotEmpty()) add(LibraryCardEntry(stringResource(R.string.library_card_podcasts), podcasts.followed.size,
            podcasts.followed.take(4).map { it.image }, { navController.navigate("podcasts") }))
        if (radios.favorites.isNotEmpty()) add(LibraryCardEntry(stringResource(R.string.library_card_radios), radios.favorites.size,
            radios.favorites.take(4).map { it.favicon.takeIf(String::isNotBlank) }, { navController.navigate("radio") }))
    }
    if (entries.isEmpty()) return
    Spacer(Modifier.height(10.dp))
    LibraryCardGrid(entries)
}
