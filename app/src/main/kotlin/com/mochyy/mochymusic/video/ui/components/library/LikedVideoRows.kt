// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.ui.components.library

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.video.data.local.LikedVideoInfo
import com.mochyy.mochymusic.video.data.model.Video
import com.mochyy.mochymusic.video.data.model.toVideo
import com.mochyy.mochymusic.video.ui.components.library.LibraryMediaListRow
import com.mochyy.mochymusic.video.ui.components.shared.MediaKind
import com.mochyy.mochymusic.video.ui.components.shared.MediaRowAction

@Composable
internal fun LikedRow(
    like: LikedVideoInfo,
    musicQueue: List<Video>,
    onVideoClick: (Video) -> Unit,
    onMusicClick: (Video, List<Video>) -> Unit,
    onUnlike: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val video = remember(like) { like.toVideo() }
    val unlikeLabel = stringResource(R.string.vid_unlike)

    LibraryMediaListRow(
        video = video,
        title = like.title,
        onVideoClick = { onVideoClick(video) },
        removeLabel = unlikeLabel,
        onRemove = onUnlike,
        modifier = modifier,
        subtitle = like.channelName.takeIf { it.isNotBlank() },
    ) {
        MediaRowAction(
            icon = Icons.Filled.ThumbUp,
            contentDescription = unlikeLabel,
            onClick = onUnlike,
            tint = MaterialTheme.colorScheme.primary,
        )
    }
}

internal fun MediaKind.emptyTitleRes(): Int =
    when (this) {
        MediaKind.Videos -> R.string.vid_empty_liked_videos
        MediaKind.Music -> R.string.vid_empty_liked_music
    }

internal fun MediaKind.emptyBodyRes(): Int =
    when (this) {
        MediaKind.Videos -> R.string.vid_empty_liked_body
        MediaKind.Music -> R.string.vid_empty_liked_music_body
    }
