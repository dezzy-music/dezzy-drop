// Ported from Seal (github.com/JunkFood02/Seal), GPL-3.0, adapted for Dezzy.
// Improvements marked "Seal Plus" are adapted from Seal Plus (github.com/MaheshTechnicals/Sealplus), GPL-3.0.
// Seal's downloads page (DownloadPageV2 / TaskLogPage / history list): running downloads with progress and
// cancel, the finished list with filters and a row menu, and the page host of the downloader route.
package com.mochyy.mochymusic.downloader.seal

import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import androidx.core.content.FileProvider
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.LocalDatabase
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.extensions.toMediaItem
import com.mochyy.mochymusic.playback.queues.ListQueue
import com.mochyy.mochymusic.ui.component.SubSettingsScaffold
import com.mochyy.mochymusic.ui.screens.Screens
import com.mochyy.mochymusic.ui.screens.video.VideoLaunchBridge
import com.mochyy.mochymusic.ui.theme.RoundedCornerShape
import com.mochyy.mochymusic.video.data.localmedia.LocalMediaItem
import com.mochyy.mochymusic.video.data.localmedia.toVideo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** The page host of the downloader route. */
@Composable
internal fun SealHost(navController: NavController) {
    val context = LocalContext.current
    LaunchedEffect(Unit) {
        SealDownloader.init(context)
        SealEngine.warmUp(context)
        SealEngine.autoUpdate(context)
    }
    DisposableEffect(Unit) { onDispose { SealRouter.reset() } }
    BackHandler(SealRouter.stack.size > 1) { SealRouter.pop() }
    val leave = { if (!SealRouter.pop()) navController.navigateUp() }
    when (val page = SealRouter.current) {
        SealPage.Home -> SealHomePage(navController, onBack = { navController.navigateUp() })
        is SealPage.Formats -> SealFormatsPage(page.request, leave)
        is SealPage.Playlist -> SealPlaylistPage(page.request, leave)
        is SealPage.Log -> SealLogPage(page.taskId, leave)
        else -> SealSettingsHost(page, leave)
    }
}

private fun openRecord(
    record: SealRecord,
    navController: NavController,
    context: android.content.Context,
    scope: kotlinx.coroutines.CoroutineScope,
    player: com.mochyy.mochymusic.playback.PlayerConnection?,
    database: com.mochyy.mochymusic.db.MusicDatabase,
) {
    val uri = Uri.parse(record.target)
    when (uri.scheme) {
        "youtube" -> {
            VideoLaunchBridge.requestPlay(uri.schemeSpecificPart)
            navController.navigate(Screens.Videos.route) { launchSingleTop = true }
        }
        "song" -> scope.launch {
            val song = database.song(uri.schemeSpecificPart).first()
            if (song != null) player?.playQueue(ListQueue(title = record.title, items = listOf(song.toMediaItem())))
        }
        "vault" -> {
            navController.navigate(Screens.Videos.route) { launchSingleTop = true }
        }
        else -> {
            val viewable = if (uri.scheme == "file") {
                runCatching {
                    FileProvider.getUriForFile(context, "${context.packageName}.FileProvider", File(requireNotNull(uri.path)))
                }.getOrNull() ?: return
            } else uri
            if (record.kind == SEAL_KIND_VIDEO && uri.scheme == "content") {
                val id = uri.lastPathSegment?.toLongOrNull() ?: return
                VideoLaunchBridge.requestLocalVideo(
                    LocalMediaItem(id, true, record.target, record.title, durationMs = 0, sizeBytes = 0, dateAddedMs = 0).toVideo(),
                )
                navController.navigate(Screens.Videos.route) { launchSingleTop = true }
            } else {
                val type = when (record.kind) {
                    SEAL_KIND_IMAGE -> "image/*"
                    SEAL_KIND_VIDEO -> "video/*"
                    else -> "audio/*"
                }
                runCatching {
                    context.startActivity(
                        Intent(Intent.ACTION_VIEW).setDataAndType(viewable, type).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
                }
            }
        }
    }
}

private fun deletableTarget(record: SealRecord) = Uri.parse(record.target).scheme in setOf("content", "file")

private fun deleteTarget(context: android.content.Context, record: SealRecord) {
    val uri = Uri.parse(record.target)
    runCatching {
        when (uri.scheme) {
            "content" -> context.contentResolver.delete(uri, null, null)
            "file" -> File(requireNotNull(uri.path)).delete()
        }
    }
}

@Composable
private fun SealRecordRow(
    record: SealRecord,
    onOpen: () -> Unit,
    onShare: () -> Unit,
    onRetry: () -> Unit,
    onCopy: () -> Unit,
    onDelete: () -> Unit,
) {
    val p = sealPalette
    var menu by remember { mutableStateOf(false) }
    val uri = Uri.parse(record.target)
    val cover: Any? = record.thumbnail.ifBlank { null } ?: uri.takeIf { it.scheme == "content" && record.kind != SEAL_KIND_AUDIO }
    SealCard(Modifier.padding(bottom = 6.dp), onOpen) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (cover != null) {
                AsyncImage(
                    cover, null, Modifier.width(72.dp).height(48.dp).clip(RoundedCornerShape(10.dp)), contentScale = ContentScale.Crop,
                )
                Spacer(Modifier.width(12.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(record.title, color = p.primary, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (record.detail.isNotBlank()) Text(record.detail, color = p.secondary, style = MaterialTheme.typography.bodySmall)
            }
            Box {
                SealIconButton(R.drawable.more_vert, stringResource(R.string.seal_more), { menu = true })
                DropdownMenu(menu, { menu = false }, containerColor = p.menuSurface) {
                    @Composable
                    fun item(label: Int, action: () -> Unit) = DropdownMenuItem(
                        text = { Text(stringResource(label), color = p.primary) },
                        onClick = { menu = false; action() },
                    )
                    item(R.string.seal_open_file, onOpen)
                    item(R.string.seal_share, onShare)
                    if (record.url.isNotBlank()) {
                        item(R.string.seal_restart, onRetry)
                        item(R.string.seal_copy_link, onCopy)
                    }
                    item(R.string.seal_remove, onDelete)
                }
            }
        }
    }
}

@Composable
internal fun SealHomePage(navController: NavController, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val player = LocalPlayerConnection.current
    val database = LocalDatabase.current
    val p = sealPalette
    val items by SealDownloader.items.collectAsState()
    val history by SealStore.history.collectAsState()
    var filter by remember { mutableStateOf(0) }
    var link by remember { mutableStateOf("") }
    var removing by remember { mutableStateOf<SealRecord?>(null) }
    var alsoDelete by remember { mutableStateOf(false) }

    fun openSheet(text: String) {
        val links = SealUrls.findAll(text).distinct()
        if (links.isEmpty()) {
            Toast.makeText(context, R.string.seal_error_other, Toast.LENGTH_SHORT).show()
        } else {
            com.mochyy.mochymusic.downloader.LinkDownloadOpener.pending.value =
                com.mochyy.mochymusic.downloader.LinkDownloadOpener.Open(links.joinToString("\n"), false)
            link = ""
        }
    }

    SubSettingsScaffold(stringResource(R.string.seal_downloads), onBack) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            SealIconButton(R.drawable.settings, stringResource(R.string.seal_settings), { SealRouter.push(SealPage.Settings) })
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SealField(
                link, { link = it }, stringResource(R.string.seal_paste_link), Modifier.weight(1f),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { openSheet(link) }),
            )
            SealButton(stringResource(R.string.seal_paste), {
                val text = context.getSystemService(ClipboardManager::class.java).primaryClip
                    ?.run { if (itemCount > 0) getItemAt(0).text?.toString() else null }.orEmpty()
                openSheet(text.ifBlank { link })
            })
        }
        Text(
            stringResource(R.string.seal_many_links_hint), color = p.secondary, style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(start = 4.dp, top = 6.dp),
        )

        val shown = items.filter { it.state !is SealState.Completed }
        val retryable = shown.count { it.canRetry }
        if (retryable > 1) {
            SealButton(
                stringResource(R.string.seal_retry_all, retryable), { SealDownloader.retryAll() },
                Modifier.fillMaxWidth().padding(top = 10.dp), primary = false,
            )
        }
        shown.forEach { item ->
            SealCard(Modifier.padding(top = 10.dp), if (item.task.type is SealTaskType.Command) ({ SealRouter.push(SealPage.Log(item.task.id)) }) else null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(item.title, color = p.primary, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        val status = when (val state = item.state) {
                            SealState.Queued -> stringResource(R.string.seal_status_enqueued)
                            SealState.WaitingWifi -> stringResource(R.string.seal_status_waiting_wifi)
                            SealState.Fetching -> stringResource(R.string.seal_status_fetching)
                            is SealState.Running -> state.detail.ifBlank { stringResource(R.string.seal_status_downloading) }
                            is SealState.Canceled -> stringResource(R.string.seal_status_canceled)
                            is SealState.Error -> sealErrorText(state.kind)
                            is SealState.Completed -> ""
                        }
                        Text(status, color = p.secondary, style = MaterialTheme.typography.bodySmall, maxLines = 2)
                    }
                    when (val state = item.state) {
                        is SealState.Canceled, is SealState.Error -> {
                            SealIconButton(R.drawable.refresh, stringResource(R.string.seal_restart), { SealDownloader.retry(item.task.id) })
                            SealIconButton(R.drawable.close, stringResource(R.string.seal_remove), { SealDownloader.remove(item.task.id) })
                        }
                        else -> SealIconButton(R.drawable.close, stringResource(R.string.seal_cancel), { SealDownloader.cancel(item.task.id) })
                    }
                }
                val progress = when (val state = item.state) {
                    is SealState.Running -> state.progress
                    is SealState.Canceled -> state.progress ?: 0f
                    is SealState.Error -> 0f
                    else -> -1f
                }
                if (item.state.active || item.state is SealState.Canceled) {
                    Spacer(Modifier.height(8.dp))
                    SealProgressBar(progress)
                }
                (item.state as? SealState.Error)?.takeIf { it.message.isNotBlank() }?.let { error ->
                    Spacer(Modifier.height(6.dp))
                    SealButton(stringResource(R.string.seal_copy_report), { copySealText(context, error.message) }, primary = false)
                }
            }
        }

        SealSectionTitle(stringResource(R.string.seal_downloaded))
        SealChipRow {
            listOf(R.string.seal_all, R.string.seal_type_audio, R.string.seal_type_video, R.string.seal_lists).forEachIndexed { index, label ->
                SealChip(stringResource(label), filter == index, { filter = index })
            }
        }
        Spacer(Modifier.height(8.dp))
        val visible = history.filter {
            when (filter) {
                1 -> it.kind == SEAL_KIND_AUDIO
                2 -> it.kind == SEAL_KIND_VIDEO
                3 -> it.fromPlaylist
                else -> true
            }
        }
        if (visible.isEmpty()) SealEmptyHint(stringResource(R.string.seal_empty))
        visible.forEach { record ->
            SealRecordRow(
                record,
                onOpen = { openRecord(record, navController, context, scope, player, database) },
                onShare = {
                    val uri = Uri.parse(record.target)
                    val intent = Intent(Intent.ACTION_SEND)
                    if (uri.scheme == "content") {
                        intent.setType(when (record.kind) { SEAL_KIND_VIDEO -> "video/*"; SEAL_KIND_IMAGE -> "image/*"; else -> "audio/*" })
                            .putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    } else {
                        intent.setType("text/plain").putExtra(Intent.EXTRA_TEXT, record.url.ifBlank { record.title })
                    }
                    runCatching { context.startActivity(Intent.createChooser(intent, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                },
                onRetry = {
                    SealDownloader.init(context)
                    val type = when {
                        record.kind != SEAL_KIND_IMAGE -> SealTaskType.Url
                        record.extractor == "Pinterest" -> SealTaskType.Image(record.thumbnail)
                        else -> SealTaskType.Thumbnail
                    }
                    SealDownloader.enqueue(SealTask(record.url, type, SealEngine.preferences(context), title = record.title))
                },
                onCopy = { copySealText(context, record.url) },
                onDelete = { alsoDelete = false; removing = record },
            )
        }
        Spacer(Modifier.height(10.dp))
        SealNavRow(stringResource(R.string.link_download_flow), null, { navController.navigate("library/downloaded_videos") })
        Spacer(Modifier.height(24.dp))
    }

    removing?.let { record ->
        val canDelete = deletableTarget(record)
        AlertDialog(
            onDismissRequest = { removing = null },
            containerColor = p.card,
            title = { Text(stringResource(R.string.seal_remove_title), color = p.primary) },
            text = {
                Column {
                    Text(
                        stringResource(
                            if (!canDelete) R.string.seal_remove_keeps_file
                            else if (alsoDelete) R.string.seal_remove_with_file else R.string.seal_remove_list_only,
                            record.title,
                        ),
                        color = p.secondary,
                    )
                    if (canDelete) {
                        Spacer(Modifier.height(10.dp))
                        SealSwitchRow(stringResource(R.string.seal_delete_file), null, alsoDelete, { alsoDelete = it })
                    }
                }
            },
            confirmButton = {
                SealButton(stringResource(R.string.seal_remove), {
                    val target = removing
                    removing = null
                    if (target != null) scope.launch {
                        if (alsoDelete && deletableTarget(target)) withContext(Dispatchers.IO) { deleteTarget(context, target) }
                        SealStore.removeRecord(target.id)
                    }
                })
            },
            dismissButton = { SealButton(stringResource(R.string.seal_cancel), { removing = null }, primary = false) },
        )
    }
}

/** Seal: TaskLogPage. Shows what yt-dlp printed; cookies are never part of it. */
@Composable
internal fun SealLogPage(taskId: String?, onBack: () -> Unit) {
    val context = LocalContext.current
    val items by SealDownloader.items.collectAsState()
    val last by SealDownloader.lastRun.collectAsState()
    val text = items.firstOrNull { it.task.id == taskId }?.log?.takeIf { it.isNotBlank() } ?: last?.text.orEmpty()
    SubSettingsScaffold(stringResource(R.string.seal_log), onBack) {
        SealLogBox(text)
        Spacer(Modifier.height(12.dp))
        SealButton(stringResource(R.string.seal_copy_log), { copySealText(context, text) }, primary = false, enabled = text.isNotBlank())
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
internal fun SealLogBox(text: String) {
    val p = sealPalette
    val shape = RoundedCornerShape(16.dp)
    Box(
        Modifier.fillMaxWidth().heightIn(min = 120.dp, max = 360.dp).clip(shape)
            .background(p.field).padding(12.dp),
    ) {
        Text(
            text.ifBlank { stringResource(R.string.seal_no_log) }, color = p.primary,
            style = MaterialTheme.typography.bodySmall.copy(fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace),
            modifier = Modifier.verticalScroll(rememberScrollState()),
        )
    }
}
