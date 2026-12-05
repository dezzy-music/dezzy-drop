// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.ui.screens.player.content

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.video.data.model.Video
import com.mochyy.mochymusic.video.data.model.VideoCollaborator
import com.mochyy.mochymusic.video.data.model.needsCollaboratorResolution
import com.mochyy.mochymusic.video.data.model.toVideo
import com.mochyy.mochymusic.video.data.repository.VideoCollaboratorResolver
import com.mochyy.mochymusic.video.ui.components.rememberDeArrowResult
import com.mochyy.mochymusic.video.ui.components.shared.card.LocalVideoCardPreferences
import com.mochyy.mochymusic.video.ui.components.shared.card.rememberKnownOriginalTitle
import com.mochyy.mochymusic.video.ui.components.shared.rememberDateDisplaySettings
import com.mochyy.mochymusic.video.ui.screens.player.state.VideoPlayerUiState
import com.mochyy.mochymusic.video.utils.DateContext

/**
 * Display values derived from the played [Video] and the loaded stream info.
 */
@Immutable
internal data class PlayerVideoMetadata(
    val resolvedVideoTitle: String,
    val resolvedCollaborators: List<VideoCollaborator>,
    val resolvedChannelName: String,
    val streamUploadDate: String?,
    val dialogVideo: Video,
)

@Composable
internal fun rememberPlayerVideoMetadata(
    video: Video,
    uiState: VideoPlayerUiState,
    deArrowEnabled: Boolean,
    context: Context,
): PlayerVideoMetadata {
    val deArrowResult = rememberDeArrowResult(video, deArrowEnabled, useRandomFrame = false)
    val cachedOriginal = rememberKnownOriginalTitle(video.id, LocalVideoCardPreferences.current.originalTitlesEnabled)
    val resolvedVideoTitle = deArrowResult?.title ?: cachedOriginal ?: video.title
    val needsCollaboratorResolution = video.needsCollaboratorResolution()
    val resolvedCollaborators by produceState(
        initialValue = video.collaborators,
        key1 = video.id,
        key2 = video.collaborators,
        key3 = needsCollaboratorResolution,
    ) {
        value =
            if (needsCollaboratorResolution) {
                VideoCollaboratorResolver.resolve(video.id)
            } else {
                video.collaborators
            }
    }
    val resolvedChannelName =
        remember(video.channelName, resolvedCollaborators) {
            resolvedCollaborators
                .map { it.name }
                .filter { it.isNotBlank() }
                .takeIf { it.size > 1 }
                ?.joinToString(" ${context.getString(R.string.vid_conjunction_and)} ")
                ?: video.channelName
        }
    val dateSettings = rememberDateDisplaySettings()
    val streamUploadDate =
        remember(video.uploadDate, uiState.isArchivedLivestream, dateSettings) {
            val rawDate = video.uploadDate.takeIf { it.isNotBlank() } ?: return@remember null
            if (uiState.isArchivedLivestream && !rawDate.startsWith("Streamed", ignoreCase = true)) {
                context.getString(R.string.vid_streamed_date_template, rawDate)
            } else {
                rawDate
            }
        }
    val dialogVideo = video

    return PlayerVideoMetadata(
        resolvedVideoTitle = resolvedVideoTitle,
        resolvedCollaborators = resolvedCollaborators,
        resolvedChannelName = resolvedChannelName,
        streamUploadDate = streamUploadDate,
        dialogVideo = dialogVideo,
    )
}
