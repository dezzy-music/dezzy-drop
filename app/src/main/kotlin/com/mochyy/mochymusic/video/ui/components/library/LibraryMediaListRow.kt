// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.ui.components.library

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import com.mochyy.mochymusic.video.data.localmedia.LocalMediaIds
import com.mochyy.mochymusic.video.data.model.Video
import com.mochyy.mochymusic.video.ui.components.shared.MediaRow
import com.mochyy.mochymusic.video.ui.components.shared.MediaThumbnailDefaults
import com.mochyy.mochymusic.video.ui.components.shared.card.LocalVideoCardPreferences
import com.mochyy.mochymusic.video.ui.components.shared.card.VideoCardThumbnail
import com.mochyy.mochymusic.video.ui.components.shared.card.rememberVideoCardState
import com.mochyy.mochymusic.video.ui.components.shared.quickactions.VideoQuickActionsBottomSheet

@Composable
internal fun LibraryMediaListRow(
    video: Video,
    title: String,
    onVideoClick: () -> Unit,
    removeLabel: String,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    durationSeconds: Int? = null,
    thumbnailWidth: Dp = MediaThumbnailDefaults.VideoWidth,
    showWatchProgress: Boolean = LocalVideoCardPreferences.current.showWatchProgress,
    action: @Composable () -> Unit,
) {
    val isLocal = LocalMediaIds.isLocal(video.id)
    var showMenu by remember { mutableStateOf(false) }
    val state = rememberVideoCardState(video)
    MediaRow(
        title = state.title.ifBlank { title },
        modifier = modifier,
        subtitle = subtitle,
        onClick = onVideoClick,
        onLongClick = if (isLocal) null else ({ showMenu = true }),
        trailing = { action() },
    ) {
        VideoCardThumbnail(
            state = state,
            isUpcoming = false,
            shape = MaterialTheme.shapes.small,
            width = thumbnailWidth,
            durationSeconds = durationSeconds ?: 0,
            showWatchProgress = showWatchProgress,
        )
    }
        if (showMenu) {
            VideoQuickActionsBottomSheet(
                video = video,
                title = state.title.ifBlank { title },
                onDismiss = { showMenu = false },
                onRemoveFromCollection = onRemove,
                removeFromCollectionLabel = removeLabel,
        )
    }
}
