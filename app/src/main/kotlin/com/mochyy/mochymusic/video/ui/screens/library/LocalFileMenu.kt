// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.ui.screens.library

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.text.format.Formatter
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.PlaylistPlay
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.FolderOff
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.QueuePlayNext
import androidx.compose.material.icons.outlined.Share
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.video.data.localmedia.LocalMediaItem
import com.mochyy.mochymusic.video.ui.components.shared.ArtworkThumbnail
import com.mochyy.mochymusic.video.ui.components.shared.quickactions.MediaDetailRows
import com.mochyy.mochymusic.video.ui.components.shared.quickactions.QuickActionsDefaults
import com.mochyy.mochymusic.video.ui.components.shared.quickactions.QuickActionsGroup
import com.mochyy.mochymusic.video.ui.components.shared.quickactions.QuickActionsHeader
import com.mochyy.mochymusic.video.ui.components.shared.quickactions.QuickActionsPageHeader
import com.mochyy.mochymusic.video.ui.components.shared.quickactions.QuickActionsPrimaryGroup
import com.mochyy.mochymusic.video.ui.components.shared.quickactions.QuickActionsSheet
import com.mochyy.mochymusic.video.ui.components.shared.quickactions.QuickPrimaryAction
import com.mochyy.mochymusic.video.ui.components.shared.quickactions.actionRow
import com.mochyy.mochymusic.video.utils.formatDurationMillis
import com.mochyy.mochymusic.video.utils.formatYouTubeRelativeTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private enum class LocalMenuPage { Actions, Details }

/** What the file menu can do; the screen owns queueing, sharing and deleting. */
internal class LocalFileActions(
    val onPlayNext: (LocalMediaItem) -> Unit,
    val onAddToQueue: (LocalMediaItem) -> Unit,
    val onShare: (List<LocalMediaItem>) -> Unit,
    val onHideFolder: (LocalMediaItem) -> Unit,
    val onMoveToVault: (LocalMediaItem) -> Unit,
    val onDelete: (List<LocalMediaItem>) -> Unit,
    val deleteMovesToTrash: Boolean,
)

/** The long-press menu for a file: queue, share, details, hide its folder or delete it. */
@Composable
internal fun LocalFileMenu(
    item: LocalMediaItem,
    actions: LocalFileActions,
    onDismiss: () -> Unit,
) {
    var page by rememberSaveable(item.id) { mutableStateOf(LocalMenuPage.Actions) }
    val context = LocalContext.current
    QuickActionsSheet(
        onDismiss = onDismiss,
        page = page,
        onBack = if (page == LocalMenuPage.Actions) null else ({ page = LocalMenuPage.Actions }),
    ) { sheet ->
        if (page == LocalMenuPage.Details) {
            QuickActionsPageHeader(
                title = stringResource(R.string.vid_details_metadata),
                onBack = { page = LocalMenuPage.Actions },
                onClose = sheet::close,
            )
            MediaDetailRows(details = localFileDetails(item))
            return@QuickActionsSheet
        }
        QuickActionsHeader(
            title = item.title,
            subtitle =
                listOf(item.folderName, Formatter.formatShortFileSize(context, item.sizeBytes))
                    .filter(String::isNotBlank)
                    .joinToString(" ${stringResource(R.string.vid_metadata_separator)} "),
        ) {
            if (item.isVideo) {
                LocalVideoThumbnail(item, isNew = false, modifier = Modifier, width = QuickActionsDefaults.VideoArtworkWidth)
            } else {
                ArtworkThumbnail(
                    thumbnailUrl = item.artworkUri,
                    size = QuickActionsDefaults.SquareArtworkSize,
                    placeholder = Icons.Outlined.MusicNote,
                )
            }
        }
        QuickActionsPrimaryGroup(
            listOf(
                QuickPrimaryAction(
                    icon = Icons.Outlined.QueuePlayNext,
                    label = stringResource(R.string.vid_play_next),
                    onClick = {
                        actions.onPlayNext(item)
                        sheet.close()
                    },
                ),
                QuickPrimaryAction(
                    icon = Icons.AutoMirrored.Outlined.PlaylistPlay,
                    label = stringResource(R.string.vid_add_to_queue),
                    onClick = {
                        actions.onAddToQueue(item)
                        sheet.close()
                    },
                ),
                QuickPrimaryAction(
                    icon = Icons.Outlined.Share,
                    label = stringResource(R.string.vid_share),
                    onClick = {
                        actions.onShare(listOf(item))
                        sheet.close()
                    },
                ),
            ),
        )
        QuickActionsGroup(
            title = null,
            rows =
                listOfNotNull(
                    actionRow("details", Icons.Outlined.Info, stringResource(R.string.vid_details_metadata)) { page = LocalMenuPage.Details },
                    if (item.isVideo) {
                        actionRow("vault", Icons.Outlined.Lock, stringResource(R.string.vault_move_to), stringResource(R.string.vault_move_supporting)) {
                            sheet.hideThen { actions.onMoveToVault(item) }
                        }
                    } else null,
                    item.folderName.takeIf { it.isNotBlank() }?.let { folder ->
                        actionRow("hide_folder", Icons.Outlined.FolderOff, stringResource(R.string.vid_local_menu_hide_folder), folder) {
                            sheet.hideThen { actions.onHideFolder(item) }
                        }
                    },
                    actionRow(
                        key = "delete",
                        icon = Icons.Outlined.Delete,
                        title = stringResource(R.string.vid_action_delete),
                        supporting =
                            stringResource(
                                if (actions.deleteMovesToTrash) R.string.vid_local_menu_delete_trash else R.string.vid_local_menu_delete_permanent,
                            ),
                        destructive = true,
                    ) { sheet.hideThen { actions.onDelete(listOf(item)) } },
                ),
        )
    }
}

/** Track details MediaStore doesn't keep, read from the file when the Details page opens. */
private data class TrackDetails(
    val codec: String? = null,
    val frameRate: Int? = null,
    val bitrateKbps: Long? = null,
)

@Composable
private fun localFileDetails(item: LocalMediaItem): List<Pair<String, String>> {
    val context = LocalContext.current
    val track by produceState(TrackDetails(), item.contentUri) { value = readTrackDetails(context, Uri.parse(item.contentUri)) }
    val lines = mutableListOf<Pair<String, String?>>()
    lines += stringResource(R.string.vid_title_label) to item.title
    lines += stringResource(R.string.vid_local_detail_folder) to item.path.ifBlank { item.folderName }
    if (item.width > 0 &&
        item.height > 0
    ) {
        lines +=
            stringResource(R.string.vid_local_detail_resolution) to
            stringResource(R.string.vid_local_detail_resolution_value, item.width, item.height)
    }
    lines += stringResource(R.string.vid_duration) to item.durationMs.takeIf { it > 0 }?.let(::formatDurationMillis)
    lines += stringResource(R.string.vid_file_size) to Formatter.formatShortFileSize(context, item.sizeBytes)
    lines += stringResource(R.string.vid_mime_type) to item.mimeType.takeIf(String::isNotBlank)
    lines += stringResource(R.string.vid_codec_label) to track.codec
    lines +=
        stringResource(R.string.vid_local_detail_frame_rate) to
        track.frameRate?.let { stringResource(R.string.vid_local_detail_fps, it.toString()) }
    lines += stringResource(R.string.vid_bitrate_label) to track.bitrateKbps?.let { "$it ${stringResource(R.string.vid_kbps)}" }
    lines += stringResource(R.string.vid_local_detail_added) to item.dateAddedMs.takeIf { it > 0 }?.let { formatYouTubeRelativeTime(it) }
    if (!item.isVideo) {
        lines += stringResource(R.string.vid_artist_label) to item.artist.takeIf(String::isNotBlank)
        lines += stringResource(R.string.vid_album_label) to item.album.takeIf(String::isNotBlank)
    }
    return lines.mapNotNull { (label, value) -> value?.let { label to it } }
}

private suspend fun readTrackDetails(
    context: Context,
    uri: Uri,
): TrackDetails =
    withContext(Dispatchers.IO) {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(context, uri, null)
            val formats = (0 until extractor.trackCount).map(extractor::getTrackFormat)
            val main =
                formats.firstOrNull { it.getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true }
                    ?: formats.firstOrNull { it.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true }
            TrackDetails(
                codec = main?.getString(MediaFormat.KEY_MIME)?.substringAfter('/'),
                frameRate = main?.numberOrNull(MediaFormat.KEY_FRAME_RATE)?.toInt(),
                bitrateKbps = main?.numberOrNull(MediaFormat.KEY_BIT_RATE)?.toLong()?.let { it / 1_000L },
            )
        } catch (_: Exception) {
            TrackDetails()
        } finally {
            extractor.release()
        }
    }

/** Containers store rates as either an int or a float; read whichever this one used. */
private fun MediaFormat.numberOrNull(key: String): Number? {
    if (!containsKey(key)) return null
    return runCatching { getInteger(key) }.getOrNull() ?: runCatching { getFloat(key) }.getOrNull()
}
