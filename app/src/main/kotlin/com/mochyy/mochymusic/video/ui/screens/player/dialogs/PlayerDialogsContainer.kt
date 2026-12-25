// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.ui.screens.player.dialogs

import android.app.Activity
import android.content.ContextWrapper
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.cast.CastHub
import com.mochyy.mochymusic.video.data.localmedia.LocalMediaIds
import com.mochyy.mochymusic.video.data.model.Video
import com.mochyy.mochymusic.video.player.EnhancedPlayerManager
import com.mochyy.mochymusic.video.player.dlna.DlnaCastManager
import com.mochyy.mochymusic.video.player.state.EnhancedPlayerState
import com.mochyy.mochymusic.video.ui.components.shared.DlnaDevicePickerDialog
import com.mochyy.mochymusic.video.ui.screens.player.VideoPlayerViewModel
import com.mochyy.mochymusic.video.ui.screens.player.state.PlayerScreenState
import com.mochyy.mochymusic.video.ui.screens.player.state.PlayerSheet
import com.mochyy.mochymusic.video.ui.screens.player.state.VideoPlayerPreferencesState
import com.mochyy.mochymusic.video.ui.screens.player.state.VideoPlayerUiState
import kotlinx.coroutines.launch

@Composable
internal fun PlayerDialogsContainer(
    screenState: PlayerScreenState,
    playerState: EnhancedPlayerState,
    uiState: VideoPlayerUiState,
    video: Video,
    viewModel: VideoPlayerViewModel,
    prefs: VideoPlayerPreferencesState,
    hostedInSidePanel: Boolean = false,
    mediaSheetExpandedHeight: Dp? = null,
    mediaSheetCollapsedHeight: Dp = 0.dp,
    onMediaSheetProgressChange: (Float) -> Unit = {},
) {
    val playerPreferences = prefs.preferences
    val coroutineScope = rememberCoroutineScope()

    if (screenState.activeSheet == PlayerSheet.Download && !hostedInSidePanel) {
        PlayerDownloadSheetHost(
            video = video,
            uiState = uiState,
            playerState = playerState,
            asSidePanel = false,
            expandedHeight = mediaSheetExpandedHeight,
            collapsedHeight = mediaSheetCollapsedHeight,
            onSheetProgressChange = onMediaSheetProgressChange,
            onDismiss = { screenState.closeSheet() },
        )
    }

    if (screenState.isSettingsOpen && !hostedInSidePanel) {
        PlayerSettingsSheetHost(
            screenState = screenState,
            playerState = playerState,
            uiState = uiState,
            viewModel = viewModel,
            playerPreferences = playerPreferences,
            scope = coroutineScope,
            rememberPlaybackSpeed = prefs.rememberPlaybackSpeed,
            ambientModeEnabled = prefs.ambientModeEnabled,
            ambientGlowEnabled = prefs.ambientGlowEnabled,
            groupedQualitySelectorEnabled = prefs.groupedQualitySelectorEnabled,
            rememberSubtitleLanguage = { language ->
                coroutineScope.launch { playerPreferences.setPreferredSubtitleLanguage(language) }
            },
            asSidePanel = false,
            expandedHeight = mediaSheetExpandedHeight,
            collapsedHeight = mediaSheetCollapsedHeight,
            pipAspectRatio = null,
            onSheetProgressChange = onMediaSheetProgressChange,
            onDismiss = { screenState.closeSheet() },
        )
    }

    // with the Dezzy tv connection available the cast button opens the same "Dispositivos" sheet as the music player; otherwise the dlna list below
    val castContext = LocalContext.current
    val castActivity = generateSequence(castContext) { (it as? ContextWrapper)?.baseContext }.filterIsInstance<Activity>().firstOrNull()
    val dezzyCast = screenState.activeSheet == PlayerSheet.Dlna && castActivity != null && CastHub.takesVideoCasts()
    if (dezzyCast && castActivity != null) {
        LaunchedEffect(Unit) {
            val player = EnhancedPlayerManager.getInstance()
            val onStarted: () -> Unit = { Handler(Looper.getMainLooper()).post { player.pauseOnPhone() } }
            val onEnded: () -> Unit = { player.finishedOnTv(video.id) }
            val thumbnail = video.thumbnailUrl.takeIf { it.isNotBlank() }
            // a video kept on the phone goes to the tv from its own file
            val fileUri = LocalMediaIds.videoUri(video.id)
            if (fileUri != null) {
                CastHub.castLocalVideo(
                    activity = castActivity,
                    videoId = video.id,
                    uri = fileUri.toString(),
                    audioOrdinal = player.selectedLocalAudioOrdinal(),
                    title = video.title,
                    author = video.channelName,
                    thumbnailUrl = thumbnail,
                    startMs = player.getCurrentPosition(),
                    onStarted = onStarted,
                    onEnded = onEnded,
                )
            } else {
                CastHub.castYouTubeVideo(
                    activity = castActivity,
                    videoId = video.id,
                    title = video.title,
                    author = video.channelName,
                    thumbnailUrl = thumbnail,
                    durationMs = video.duration * 1000L,
                    startMs = player.getCurrentPosition(),
                    onStarted = onStarted,
                    onEnded = onEnded,
                )
            }
            screenState.closeSheet()
        }
    } else if (screenState.activeSheet == PlayerSheet.Dlna) {
        val dlnaDevices by DlnaCastManager.devices.collectAsStateWithLifecycle()
        val isDlnaDiscovering by DlnaCastManager.isDiscovering.collectAsStateWithLifecycle()
        val context = LocalContext.current
        DlnaDevicePickerDialog(
            devices = dlnaDevices,
            isDiscovering = isDlnaDiscovering,
            isCasting = DlnaCastManager.isCasting,
            title = video.title,
            onDeviceSelected = { device ->
                val playerManager = EnhancedPlayerManager.getInstance()
                val currentPlayerUrl =
                    playerManager
                        .getPlayer()
                        ?.currentMediaItem
                        ?.localConfiguration
                        ?.uri
                        ?.toString()
                val (videoOnlyStreams, muxedStreams) = playerManager.getCastVideoStreams().partition { it.isVideoOnly }
                val casting =
                    DlnaCastManager.castStreamInfo(
                        device = device,
                        title = video.title,
                        currentPlayerUrl = currentPlayerUrl,
                        videoOnlyStreams = videoOnlyStreams,
                        audioStreams = playerManager.getCastAudioStreams(),
                        muxedStreams = muxedStreams,
                        durationSeconds = playerManager.getDuration() / 1000,
                    )
                if (casting) {
                    playerManager.pause()
                } else {
                    Toast.makeText(context, R.string.vid_dlna_cast_no_stream, Toast.LENGTH_SHORT).show()
                }
                screenState.closeSheet()
            },
            onStopCasting = {
                DlnaCastManager.disconnect()
                screenState.closeSheet()
            },
            onDismiss = {
                DlnaCastManager.stopDiscovery()
                screenState.closeSheet()
            },
        )
    }
}
