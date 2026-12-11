// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.ui.screens.playlists

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.video.data.model.PlaylistInfo
import com.mochyy.mochymusic.video.ui.components.shared.CollectionEditDialog
import com.mochyy.mochymusic.video.ui.components.shared.CollectionTarget
import com.mochyy.mochymusic.video.ui.components.shared.DeleteCollectionDialog
import com.mochyy.mochymusic.video.ui.components.shared.FlowAlertDialog
import com.mochyy.mochymusic.video.ui.components.shared.MergeIntoCollectionSheet

/** The dialog or sheet the playlist page has open, if any. */
internal sealed interface PlaylistDialog {
    data object Edit : PlaylistDialog

    data object Delete : PlaylistDialog

    data object AddAll : PlaylistDialog

    data class RemoveSelected(
        val ids: Set<String>,
    ) : PlaylistDialog
}

@Composable
internal fun PlaylistDetailDialogs(
    dialog: PlaylistDialog?,
    uiState: PlaylistDetailUiState,
    mergeTargets: List<PlaylistInfo>,
    viewModel: PlaylistDetailViewModel,
    onDismiss: () -> Unit,
    onDeleted: () -> Unit,
    onRemovedSelected: () -> Unit,
) {
    val downloadChoice by viewModel.downloadChoice.collectAsStateWithLifecycle()
    downloadChoice?.let { PlaylistDownloadSheet(it, onDownload = viewModel::confirmDownload, onDismiss = viewModel::dismissDownloadChoice) }

    when (dialog) {
        null -> {
            Unit
        }

        PlaylistDialog.Edit -> {
            CollectionEditDialog(
                title = stringResource(R.string.vid_edit_playlist_action),
                confirmLabel = stringResource(R.string.vid_action_save),
                initialName = uiState.playlistName,
                initialDescription = uiState.description,
                icon = Icons.Default.Edit,
                onDismiss = onDismiss,
                onConfirm = { name, description ->
                    viewModel.updatePlaylist(name, description)
                    onDismiss()
                },
            )
        }

        PlaylistDialog.Delete -> {
            DeleteCollectionDialog(
                collectionName = uiState.playlistName,
                onDismiss = onDismiss,
                onConfirm = {
                    viewModel.deletePlaylist()
                    onDismiss()
                    onDeleted()
                },
            )
        }

        PlaylistDialog.AddAll -> {
            var creating by remember { mutableStateOf(false) }
            MergeIntoCollectionSheet(
                targets =
                    remember(mergeTargets) {
                        mergeTargets.map {
                            CollectionTarget(id = it.id, name = it.name, thumbnailUrl = it.thumbnailUrl, itemCount = it.videoCount)
                        }
                    },
                placeholder = Icons.AutoMirrored.Filled.PlaylistPlay,
                itemCountLabel = { pluralStringResource(R.plurals.vid_videos_count_template, it, it) },
                createLabel = stringResource(R.string.vid_create_new_playlist),
                onSelect = { viewModel.mergeIntoPlaylist(it.id) },
                onCreateNew = { creating = true },
                onDismiss = onDismiss,
            )
            if (creating) {
                CollectionEditDialog(
                    title = stringResource(R.string.vid_create_new_playlist),
                    confirmLabel = stringResource(R.string.vid_create),
                    icon = Icons.AutoMirrored.Filled.PlaylistAdd,
                    onDismiss = { creating = false },
                    onConfirm = { name, description ->
                        viewModel.createAndMerge(name, description)
                        onDismiss()
                    },
                )
            }
        }

        is PlaylistDialog.RemoveSelected -> {
            val count = dialog.ids.size
            FlowAlertDialog(
                onDismissRequest = onDismiss,
                icon = { Icon(Icons.Default.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                title = { Text(pluralStringResource(R.plurals.vid_remove_selected_videos_title, count, count)) },
                text = {
                    Text(
                        stringResource(
                            when {
                                uiState.isLikes -> R.string.vid_remove_selected_likes_text
                                uiState.isWatchLater -> R.string.vid_remove_selected_watch_later_text
                                else -> R.string.vid_remove_selected_playlist_text
                            },
                        ),
                    )
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            viewModel.removeVideos(dialog.ids)
                            onDismiss()
                            onRemovedSelected()
                        },
                    ) { Text(text = stringResource(R.string.vid_remove), color = MaterialTheme.colorScheme.error) }
                },
                dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.vid_cancel)) } },
            )
        }
    }
}
