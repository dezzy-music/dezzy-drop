package com.mochyy.mochymusic.podcast

import android.os.StatFs
import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import androidx.work.WorkInfo
import com.mochyy.mochymusic.LocalAppBarHeight
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.radio.LocalRadioColors
import com.mochyy.mochymusic.radio.RadioBackdrop
import com.mochyy.mochymusic.radio.RadioCard
import com.mochyy.mochymusic.radio.RadioIconButton
import com.mochyy.mochymusic.radio.RadioPill
import kotlinx.coroutines.launch
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

private enum class PodcastTab(val label: Int) {
    Home(R.string.podcast_home), Shows(R.string.podcast_shows), Queue(R.string.podcast_queue), Downloads(R.string.podcast_downloads),
}

@Composable
internal fun PodcastScreen(navController: NavController) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val library by PodcastLibrary.library.collectAsState()
    val current by PodcastPlayback.current.collectAsState()
    val tasks = rememberPodcastWork()
    val play = rememberPodcastPlay()
    val bottom = LocalAppBarHeight.current
    var loaded by remember { mutableStateOf(false) }
    var tab by rememberSaveable { mutableStateOf(PodcastTab.Home) }
    var pickSpeed by remember { mutableStateOf(false) }
    var resumeSpeed by remember { mutableStateOf<Float?>(null) }

    LaunchedEffect(context) {
        PodcastLibrary.load(context)
        loaded = true
    }

    val resume = library.index.progress.entries.asSequence().filter { !it.value.finished }
        .sortedByDescending { it.value.playedAt }.mapNotNull { library.episodes[it.key] }.firstOrNull()
    val resumeShow = resume?.let { library.index.shows[it.showId] }
    val speed = resumeSpeed ?: resumeShow?.speed ?: 1f
    val cover = current?.episode?.image ?: resume?.image ?: library.followed.firstOrNull()?.image
    val title = current?.show?.title ?: resumeShow?.title ?: library.followed.firstOrNull()?.title
    fun openDiscovery() { navController.navigate("podcasts/discover") { launchSingleTop = true } }

    RadioBackdrop(station = null, modifier = Modifier.fillMaxSize(), artwork = cover, title = title) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            PodcastHeader(stringResource(R.string.podcast_title), { navController.popBackStack() }) {
                RadioIconButton(R.drawable.search_outline, R.string.podcast_discover, onClick = ::openDiscovery)
            }
            LazyRow(
                contentPadding = PaddingValues(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(top = 16.dp, bottom = 8.dp),
            ) {
                items(PodcastTab.entries) {
                    RadioPill(stringResource(it.label), selected = it == tab) { tab = it }
                }
            }
            when {
                !loaded -> Box(Modifier.padding(horizontal = 20.dp)) { PodcastState(R.string.podcast_loading) }
                tab == PodcastTab.Queue -> PodcastQueue(library, current, tasks, bottom, play)
                else -> key(tab) {
                    val inbox = library.index.inbox.mapNotNull(library.episodes::get).sortedByDescending { it.published }
                    val downloaded = library.episodes.values.filter { episode ->
                        episode.id in library.downloads || tasks[episode.id] in
                            listOf(WorkInfo.State.ENQUEUED, WorkInfo.State.RUNNING, WorkInfo.State.FAILED)
                    }.sortedByDescending { it.published }
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 6.dp, bottom = bottom + 18.dp),
                    ) {
                        when (tab) {
                            PodcastTab.Home -> {
                                if (resume != null && resumeShow != null) {
                                    item {
                                        PodcastResume(resume, resumeShow, library.index.progress.getValue(resume.id),
                                            speed, library.queued.size, { play(resume, speed) },
                                            { pickSpeed = true }, { tab = PodcastTab.Queue })
                                    }
                                }
                                item {
                                    PodcastSection(stringResource(R.string.podcast_shows),
                                        if (library.followed.isNotEmpty()) ({ tab = PodcastTab.Shows }) else null)
                                    if (library.followed.isEmpty()) {
                                        RadioPill(stringResource(R.string.podcast_first), selected = true, onClick = ::openDiscovery)
                                    } else {
                                        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                            items(library.followed, key = { it.id }) { show ->
                                                val unread = library.byShow[show.id].orEmpty().count { it.id in library.index.inbox }
                                                PodcastShelfCover(show, unread) { navController.openPodcast(show.feed) }
                                            }
                                        }
                                    }
                                }
                                if (library.followed.isNotEmpty()) item {
                                    PodcastSection(stringResource(R.string.podcast_new_for_you))
                                    if (inbox.isEmpty()) PodcastState(R.string.podcast_empty_inbox)
                                }
                                items(inbox, key = { it.id }) { episode ->
                                    PodcastEpisodeRow(episode, library, tasks[episode.id], { play(episode, null) }, showName = true)
                                }
                            }
                            PodcastTab.Shows -> {
                                if (library.followed.isEmpty()) item {
                                    RadioPill(stringResource(R.string.podcast_first), selected = true, onClick = ::openDiscovery)
                                }
                                items(library.followed, key = { it.id }) { show ->
                                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                                        .clickable { navController.openPodcast(show.feed) }.padding(vertical = 8.dp),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                        PodcastArtwork(show.image, show.title, Modifier.size(62.dp))
                                        Column(Modifier.weight(1f)) {
                                            Text(show.title, fontWeight = FontWeight.Bold)
                                            if (show.author.isNotBlank()) Text(show.author, color = LocalRadioColors.current.secondary, fontSize = 13.sp)
                                        }
                                        PodcastBadge(library.byShow[show.id].orEmpty().count { it.id in library.index.inbox })
                                    }
                                }
                            }
                            PodcastTab.Downloads -> {
                                item { PodcastDownloadSettings(library) }
                                if (downloaded.isEmpty()) item { PodcastState(R.string.podcast_empty_downloads) }
                                items(downloaded, key = { it.id }) { episode ->
                                    PodcastEpisodeRow(episode, library, tasks[episode.id], { play(episode, null) }, showName = true)
                                }
                            }
                            PodcastTab.Queue -> Unit
                        }
                    }
                }
            }
        }
        if (pickSpeed) PodcastSpeedPicker(speed, { pickSpeed = false }) { value ->
            resumeSpeed = value
            resumeShow?.let { show -> scope.launch { PodcastLibrary.setShow(context, show.id) { it.copy(speed = value) } } }
        }
    }
}

@Composable
private fun PodcastResume(
    episode: PodcastEpisode,
    show: PodcastShow,
    progress: PodcastProgress,
    speed: Float,
    queueCount: Int,
    play: () -> Unit,
    changeSpeed: () -> Unit,
    openQueue: () -> Unit,
) {
    val colors = LocalRadioColors.current
    RadioCard(Modifier.fillMaxWidth(), RoundedCornerShape(26.dp), artwork = episode.image, title = show.title) {
        Column(Modifier.padding(14.dp)) {
            Text(stringResource(R.string.podcast_continue_title), color = colors.secondary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                PodcastArtwork(episode.image, episode.title, Modifier.size(96.dp), 18.dp)
                Column(Modifier.weight(1f)) {
                    Text(show.title, color = colors.secondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(episode.title, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (progress.durationMs > 0L) {
                        Text(stringResource(R.string.podcast_remaining, podcastLength(progress.durationMs - progress.positionMs)),
                            Modifier.padding(top = 6.dp), color = colors.secondary, fontSize = 13.sp)
                        PodcastBar(progress.positionMs.toFloat() / progress.durationMs,
                            Modifier.fillMaxWidth().padding(top = 8.dp))
                    }
                }
            }
            Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                RadioPill(stringResource(R.string.podcast_continue), selected = true, icon = R.drawable.play, onClick = play)
                RadioPill(podcastRate(speed), onClick = changeSpeed)
                RadioPill(stringResource(R.string.podcast_queue_count, queueCount), onClick = openQueue)
            }
        }
    }
}

@Composable
private fun PodcastShelfCover(show: PodcastShow, count: Int, open: () -> Unit) {
    Column(Modifier.width(96.dp).clip(RoundedCornerShape(18.dp)).clickable(onClick = open)) {
        Box {
            PodcastArtwork(show.image, show.title, Modifier.size(96.dp), 18.dp)
            Box(Modifier.align(Alignment.TopEnd)) { PodcastBadge(count) }
        }
        Text(show.title, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 6.dp))
    }
}

@Composable
private fun PodcastBadge(count: Int) {
    if (count == 0) return
    Box(Modifier.height(22.dp).widthIn(min = 22.dp).background(PodcastPink, CircleShape).padding(horizontal = 4.dp),
        contentAlignment = Alignment.Center) {
        Text(count.toString(), fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, color = Color.White)
    }
}

@Composable
internal fun PodcastSection(title: String, all: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), fontSize = 17.sp, fontWeight = FontWeight.Bold)
        if (all != null) Text(stringResource(R.string.podcast_see_all), Modifier
            .clickable(onClick = all).padding(4.dp), fontSize = 13.sp, color = LocalRadioColors.current.secondary)
    }
}

@Composable
private fun PodcastQueue(
    library: PodcastLibraryState,
    current: PlayingPodcast?,
    tasks: Map<String, WorkInfo.State>,
    bottom: androidx.compose.ui.unit.Dp,
    play: (PodcastEpisode, Float?) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val colors = LocalRadioColors.current
    val listState = rememberLazyListState()
    var draggingOrder by remember { mutableStateOf<List<String>?>(null) }
    val order = draggingOrder ?: library.index.queue
    val ordered = order.mapNotNull(library.episodes::get)
    val reorder = rememberReorderableLazyListState(listState) { from, to ->
        val fromId = from.key as? String ?: return@rememberReorderableLazyListState
        val toId = to.key as? String ?: return@rememberReorderableLazyListState
        val updated = (draggingOrder ?: library.index.queue).toMutableList()
        val target = updated.indexOf(toId)
        if (target >= 0 && updated.remove(fromId)) {
            updated.add(target, fromId)
            draggingOrder = updated
        }
    }
    LaunchedEffect(reorder.isAnyItemDragging) {
        if (!reorder.isAnyItemDragging) {
            val desired = draggingOrder ?: return@LaunchedEffect
            PodcastLibrary.applyOrder(context, desired)
            draggingOrder = null
        }
    }
    val total = ordered.sumOf { episode ->
        val progress = library.index.progress[episode.id]
        val duration = progress?.durationMs?.takeIf { it > 0L } ?: episode.durationMs
        (duration - (progress?.takeUnless { it.finished }?.positionMs ?: 0L)).coerceAtLeast(0L)
    }
    LazyColumn(state = listState,
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = bottom + 16.dp),
        modifier = Modifier.fillMaxSize()) {
        item {
            Row(Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.podcast_your_queue, podcastLength(total)), Modifier.weight(1f),
                    fontSize = 17.sp, fontWeight = FontWeight.Bold)
                if (ordered.isNotEmpty()) Text(stringResource(R.string.podcast_clear_queue), Modifier
                    .clickable { scope.launch { PodcastLibrary.clearQueue(context) } }.padding(6.dp),
                    fontSize = 13.sp, color = colors.secondary)
            }
            if (ordered.isEmpty()) PodcastState(R.string.podcast_empty_queue)
        }
        items(ordered, key = { it.id }) { episode ->
            ReorderableItem(reorder, key = episode.id) { dragging ->
                val dragLabel = stringResource(R.string.podcast_queue_reorder)
                val upLabel = stringResource(R.string.podcast_move_up)
                val downLabel = stringResource(R.string.podcast_move_down)
                val index = order.indexOf(episode.id)
                val actions = listOfNotNull(
                    order.getOrNull(index - 1)?.let { id -> CustomAccessibilityAction(upLabel) {
                        scope.launch { PodcastLibrary.reorder(context, episode.id, id) }; true
                    } },
                    order.getOrNull(index + 1)?.let { id -> CustomAccessibilityAction(downLabel) {
                        scope.launch { PodcastLibrary.reorder(context, episode.id, id) }; true
                    } },
                )
                val shape = RoundedCornerShape(
                    topStart = if (index == 0) 22.dp else 0.dp,
                    topEnd = if (index == 0) 22.dp else 0.dp,
                    bottomStart = if (index == order.lastIndex) 22.dp else 0.dp,
                    bottomEnd = if (index == order.lastIndex) 22.dp else 0.dp,
                )
                RadioCard(Modifier.fillMaxWidth(), shape) {
                    Row(Modifier.fillMaxWidth().heightIn(min = 72.dp).then(
                        if (dragging) Modifier.background(colors.pill) else Modifier,
                    ).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(painterResource(R.drawable.queue_drag_handle), dragLabel, Modifier
                            .size(28.dp).draggableHandle().semantics { customActions = actions }, tint = colors.secondary)
                        PodcastArtwork(episode.image, episode.title, Modifier.size(52.dp), 12.dp)
                        Column(Modifier.weight(1f).clickable { play(episode, null) }.padding(horizontal = 10.dp)) {
                            Text(if (current?.episode?.id == episode.id) stringResource(R.string.podcast_now)
                                else library.index.shows[episode.showId]?.title.orEmpty(),
                                fontSize = 12.sp, color = colors.secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(episode.title, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            val duration = library.index.progress[episode.id]?.durationMs?.takeIf { it > 0L } ?: episode.durationMs
                            val remaining = duration - (library.index.progress[episode.id]?.takeUnless { it.finished }?.positionMs ?: 0L)
                            val time = if (remaining in 1L until duration) stringResource(R.string.podcast_remaining, podcastLength(remaining))
                            else if (duration > 0L) podcastLength(duration) else ""
                            val details = when {
                                episode.id in library.downloads -> stringResource(R.string.podcast_downloaded)
                                tasks[episode.id] == WorkInfo.State.ENQUEUED -> stringResource(R.string.podcast_download_wait)
                                else -> ""
                            }
                            val info = listOf(time, details).filter(String::isNotBlank).joinToString(" · ")
                            if (info.isNotBlank()) Text(info, fontSize = 12.sp, color = colors.secondary)
                        }
                        RadioIconButton(R.drawable.close, R.string.podcast_queue_remove, tint = colors.secondary) {
                            scope.launch { PodcastLibrary.removeFromQueue(context, episode.id) }
                        }
                    }
                }
            }
        }
        item { PodcastDownloadSettings(library) }
    }
}

@Composable
private fun PodcastDownloadSettings(library: PodcastLibraryState) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val colors = LocalRadioColors.current
    val settings = library.index.settings
    val used = library.downloads.values.sum()
    val available = remember(context, used) { StatFs(context.filesDir.path).availableBytes }
    PodcastSection(stringResource(R.string.podcast_auto_download))
    RadioCard(Modifier.fillMaxWidth(), RoundedCornerShape(22.dp)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            PodcastSwitch(stringResource(R.string.podcast_wifi), settings.wifiOnly) { enabled ->
                scope.launch { PodcastLibrary.setSettings(context) { it.copy(wifiOnly = enabled) } }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.podcast_retention, settings.autoLimit), color = colors.secondary,
                    fontSize = 13.sp, modifier = Modifier.weight(1f))
                RadioPill("−") {
                    scope.launch {
                        PodcastLibrary.setSettings(context) { it.copy(autoLimit = (it.autoLimit - 1).coerceAtLeast(1)) }
                        PodcastWork.fillAutomaticDownloads(context)
                    }
                }
                Spacer(Modifier.width(5.dp))
                RadioPill("+") {
                    scope.launch {
                        PodcastLibrary.setSettings(context) { it.copy(autoLimit = (it.autoLimit + 1).coerceAtMost(20)) }
                        PodcastWork.fillAutomaticDownloads(context)
                    }
                }
            }
            PodcastSwitch(stringResource(R.string.podcast_delete_played), settings.deletePlayed) { enabled ->
                scope.launch { PodcastLibrary.setSettings(context) { it.copy(deletePlayed = enabled) } }
            }
            PodcastBar(used.toFloat() / (used + available).coerceAtLeast(1L), Modifier.fillMaxWidth(), 6.dp)
            Text(stringResource(R.string.podcast_bytes, Formatter.formatShortFileSize(context, used),
                Formatter.formatShortFileSize(context, available)), fontSize = 12.sp, color = colors.secondary)
        }
    }
}

@Composable
internal fun PodcastSwitch(label: String, checked: Boolean, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(label, Modifier.weight(1f), fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        Switch(checked = checked, onCheckedChange = change, colors = androidx.compose.material3.SwitchDefaults.colors(
            checkedTrackColor = PodcastPink, checkedThumbColor = Color.White,
        ))
    }
}
