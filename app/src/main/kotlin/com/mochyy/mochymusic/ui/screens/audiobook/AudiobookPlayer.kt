package com.mochyy.mochymusic.ui.screens.audiobook

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.navigation.NavController
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.ui.player.share.item.ItemShare
import com.mochyy.mochymusic.ui.player.share.item.audiobookShareItem
import com.mochyy.mochymusic.audiobook.*
import com.mochyy.mochymusic.playback.PlayerConnection
import com.mochyy.mochymusic.podcast.PodcastDirectory
import com.mochyy.mochymusic.podcast.PodcastPink
import com.mochyy.mochymusic.podcast.PodcastPlayButton
import com.mochyy.mochymusic.podcast.PodcastSpeedPicker
import com.mochyy.mochymusic.podcast.PodcastState
import com.mochyy.mochymusic.podcast.PodcastTimeline
import com.mochyy.mochymusic.podcast.SpokenChapterPanel
import com.mochyy.mochymusic.podcast.podcastClock
import com.mochyy.mochymusic.podcast.podcastLength
import com.mochyy.mochymusic.podcast.podcastRate
import com.mochyy.mochymusic.radio.LocalRadioColors
import com.mochyy.mochymusic.radio.RadioBackdrop
import com.mochyy.mochymusic.radio.RadioIconButton
import com.mochyy.mochymusic.radio.RadioPill
import com.mochyy.mochymusic.radio.radioOffline
import com.mochyy.mochymusic.ui.component.BottomSheet
import com.mochyy.mochymusic.ui.component.BottomSheetState
import com.mochyy.mochymusic.ui.component.CollapsedSwipe
import com.mochyy.mochymusic.ui.component.GlassState
import com.mochyy.mochymusic.ui.component.LocalMiniPillFrame
import com.mochyy.mochymusic.ui.component.glassRoot
import com.mochyy.mochymusic.ui.component.viaje.Viaje3d
import com.mochyy.mochymusic.ui.component.viaje.ViajePhase
import com.mochyy.mochymusic.ui.component.viaje.ViajeShade
import com.mochyy.mochymusic.ui.component.viaje.rememberViaje3d
import com.mochyy.mochymusic.ui.component.viaje.viajeLook
import com.mochyy.mochymusic.ui.screens.experiences.rememberReduceMotion
import com.mochyy.mochymusic.ui.player.menu.SleepTimerSheet
import com.mochyy.mochymusic.ui.theme.LocalAppPalette
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject

private object BookMiniSwipe : CollapsedSwipe {
    override fun onStart() = Unit
    override fun onDrag(travelledPx: Float, widthPx: Float) = Unit
    override fun onEnd(travelledPx: Float, velocityPx: Float, widthPx: Float, cancelled: Boolean) = Unit
}

@Composable
internal fun AudiobookPlayerSheet(
    state: BottomSheetState, navController: NavController, modifier: Modifier, pureBlack: Boolean,
    connection: PlayerConnection, book: Audiobook,
) {
    val frame = LocalMiniPillFrame.current
    val palette = LocalAppPalette.current
    val playing by connection.isPlaying.collectAsState()
    val error by connection.error.collectAsState()
    val playback by connection.playbackState.collectAsState()
    val repository = connection.service.audiobookRepository
    val launcher = bookLauncher(repository)
    var chapter by remember(book.id) {
        mutableIntStateOf(parseAudiobookChapterIndex(connection.player.currentMediaItem?.mediaId) ?: 0)
    }
    DisposableEffect(connection, book.id) {
        val player = connection.player
        val listener = object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: androidx.media3.common.MediaItem?, reason: Int) {
                if (parseAudiobookBookId(mediaItem?.mediaId) == book.id) {
                    parseAudiobookChapterIndex(mediaItem?.mediaId)?.let { chapter = it }
                }
            }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }
    val part = book.chapters.getOrNull(chapter) ?: book.chapters.firstOrNull() ?: return
    fun toggle() {
        if (error != null || playback == Player.STATE_ENDED) launcher.play(book, expand = false)
        else connection.togglePlayPauseHere()
    }
    BottomSheet(state = state, modifier = modifier, pureBlack = pureBlack, isPillTransition = true,
        collapsedSwipe = BookMiniSwipe, collapsedContent = {},
        sharedContent = {
            if (state.progress < 0.45f) {
                Row(Modifier.fillMaxWidth().padding(start = frame.start, end = frame.end).height(frame.height)
                    .background(palette.card).clickable { state.expandSoft() }.padding(start = 9.dp, end = 6.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                        BookCover(book.title, book.author, book.coverUrl, width = 25.dp)
                    }
                    Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                        Text(book.title, fontSize = 14.sp, color = palette.primary, fontWeight = FontWeight.Bold,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(part.title, fontSize = 12.sp, color = palette.secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    RadioIconButton(if (playing) R.drawable.pause else R.drawable.play,
                        if (playing) R.string.book_pause else R.string.book_play, tint = palette.primary, onClick = ::toggle)
                }
            }
        },
    ) {
        if (state.progress > 0.25f) key(book.id) {
            BookPlayerContent(book, part, connection, navController, playing, error != null, ::toggle, state::collapseSoft)
        }
    }
}

@Composable
private fun BookPlayerContent(
    book: Audiobook, part: AudiobookChapter, connection: PlayerConnection, navController: NavController,
    playing: Boolean, failure: Boolean, toggle: () -> Unit, collapse: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val repository = connection.service.audiobookRepository
    val saved by repository.bookmarks.collectAsState()
    val markers = saved.filter { it.bookId == book.id }
    val launcher = bookLauncher(repository)
    val downloads = rememberBookDownloads()
    val glass = remember { GlassState() }
    val timer = connection.service.sleepTimer
    var chaptersOpen by remember { mutableStateOf(false) }
    var markerTab by remember { mutableStateOf(false) }
    var markerPoint by remember { mutableStateOf<Pair<AudiobookChapter, Long>?>(null) }
    var markerName by remember { mutableStateOf("") }
    var speedOpen by remember { mutableStateOf(false) }
    var sleepOpen by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var speed by remember { mutableFloatStateOf(connection.player.playbackParameters.speed) }
    val position by produceState(connection.effectivePositionMs, connection, part.index) {
        while (true) {
            if (connection.player.currentMediaItem?.mediaId == audiobookChapterMediaId(book.id, part.index)) {
                value = connection.effectivePositionMs
            }
            delay(200L)
        }
    }
    val duration = connection.effectiveDurationMs.takeIf { it > 0L } ?: part.durationMs
    val listened = book.listenedMs(part.index, position)
    val percent = if (book.totalDurationMs > 0L) (100.0 * listened / book.totalDurationMs).toInt().coerceIn(0, 100) else null
    val remainingTimer by produceState(0, timer.triggerTime, timer.isPaused, timer.remainingMillisWhenPaused) {
        while (true) {
            val remaining = when {
                timer.isPaused -> timer.remainingMillisWhenPaused
                timer.isRunning -> timer.triggerTime - System.currentTimeMillis()
                else -> 0L
            }
            value = ((remaining.coerceAtLeast(0L) + 59_999L) / 60_000L).toInt()
            if (!timer.isRunning) break
            delay(1_000L)
        }
    }

    DisposableEffect(connection.player) {
        val player = connection.player
        val listener = object : Player.Listener {
            override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) {
                speed = playbackParameters.speed
            }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }

    fun seek(time: Long) {
        if (connection.player.currentMediaItem?.mediaId == audiobookChapterMediaId(book.id, part.index)) {
            connection.seekToHere(time.coerceIn(0L, duration.takeIf { it > 0L } ?: Long.MAX_VALUE))
        }
    }
    fun playChapter(chapter: Int, time: Long = 0L) {
        val index = (0 until connection.player.mediaItemCount).firstOrNull { i ->
            connection.player.getMediaItemAt(i).mediaId == audiobookChapterMediaId(book.id, chapter)
        }
        if (index == null || failure) launcher.play(book, chapter, time, speed, expand = false)
        else {
            connection.service.transport.cancel()
            connection.player.seekTo(index, time)
            connection.playHere()
        }
        chaptersOpen = false
    }

    // the 3D night: a moon whose ring fills with the chapter, over hills painted with the cover's colours
    val viaje = rememberViaje3d()
    val ready = viaje.phase == ViajePhase.Ready
    val night3d = viaje.phase != ViajePhase.Failed
    val reduceMotion = rememberReduceMotion()
    val fill = if (duration > 0L) (position.toFloat() / duration).coerceIn(0f, 1f) else 0f
    val fillStep = (fill * 500f).toInt()
    LaunchedEffect(ready, book.id) {
        if (!ready) return@LaunchedEffect
        book.coverUrl?.let { viaje.covers[book.id] = it }
        viaje.call("va('noche',${JSONObject().put("pct", fill.toDouble())})")
        viaje.call("cancion(${JSONObject.quote(book.id)})")
    }
    LaunchedEffect(ready, fillStep) { if (ready) viaje.call("prog(${fillStep / 500f})") }
    LaunchedEffect(ready, playing) { if (ready) viaje.call("suena($playing)") }

    BackHandler(enabled = chaptersOpen) { chaptersOpen = false }
    Box(Modifier.fillMaxSize()) {
        RadioBackdrop(station = null, modifier = Modifier.fillMaxSize().glassRoot(glass), expanded = true,
            playing = playing, artwork = book.coverUrl, title = book.title) {
            val colors = LocalRadioColors.current
            if (night3d) {
                androidx.compose.runtime.CompositionLocalProvider(
                    com.mochyy.mochymusic.ui.component.LocalSceneGlass provides remember(glass) { listOf(glass) },
                ) { Viaje3d("audiolibro", viaje, viajeLook(), reduceMotion, Modifier.fillMaxSize()) }
                ViajeShade(380.dp, Modifier.align(Alignment.BottomCenter))
            }
            Column(Modifier.fillMaxSize().statusBarsPadding()) {
                Box(Modifier.fillMaxWidth().height(54.dp).padding(horizontal = 8.dp)) {
                    RadioIconButton(R.drawable.expand_more, R.string.book_close, Modifier.align(Alignment.CenterStart), onClick = collapse)
                    Text(book.title, Modifier.align(Alignment.Center).padding(horizontal = 45.dp), fontSize = 13.sp,
                        fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Box(Modifier.align(Alignment.CenterEnd)) {
                        RadioIconButton(R.drawable.more_vert, R.string.book_more) { menu = true }
                        DropdownMenu(menu, onDismissRequest = { menu = false }) {
                            DropdownMenuItem(text = { Text(stringResource(R.string.ab_tab_audiobooks)) }, onClick = {
                                menu = false
                                collapse()
                                navController.openBook(book)
                            })
                            DropdownMenuItem(text = { Text(stringResource(R.string.share)) }, onClick = {
                                menu = false
                                ItemShare.open(audiobookShareItem(book))
                            })
                            DropdownMenuItem(text = { Text(stringResource(R.string.book_bookmarks, markers.size)) }, onClick = {
                                menu = false
                                markerTab = true
                                chaptersOpen = true
                            })
                        }
                    }
                }
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 28.dp)) {
                    item {
                        if (night3d) Spacer(Modifier.height((LocalConfiguration.current.screenHeightDp.dp - 80.dp - 340.dp).coerceAtLeast(160.dp)))
                        else Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                            BookCover(book.title, book.author, book.coverUrl, width = 210.dp)
                        }
                        Text(stringResource(R.string.book_chapter_number, part.index + 1, book.chapters.size),
                            Modifier.fillMaxWidth().padding(top = 22.dp), fontSize = 13.sp, textAlign = TextAlign.Center,
                            color = colors.secondary)
                        Text(part.title, Modifier.fillMaxWidth().padding(top = 2.dp), fontSize = 22.sp,
                            textAlign = TextAlign.Center, fontWeight = FontWeight.Bold)
                        if (failure) PodcastState(if (radioOffline(context)) R.string.book_offline else R.string.book_play_error)
                        Spacer(Modifier.height(6.dp))
                        PodcastTimeline(position, duration, emptyList(), Modifier.fillMaxWidth(), ::seek)
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(podcastClock(position), fontSize = 12.sp, color = colors.secondary)
                            Box(Modifier.weight(1f), contentAlignment = Alignment.TopCenter) {
                                if (percent != null) Text(stringResource(R.string.book_book_progress, percent,
                                    podcastLength(book.totalDurationMs - listened)), fontSize = 12.sp,
                                    textAlign = TextAlign.Center, color = colors.secondary)
                            }
                            if (duration > 0) Text("−${podcastClock(duration - position)}", fontSize = 12.sp, color = colors.secondary)
                        }
                        Row(Modifier.fillMaxWidth().padding(top = 18.dp), horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically) {
                            RadioPill(podcastRate(speed)) { speedOpen = true }
                            BookSkip(false) { seek(position - 30_000L) }
                            PodcastPlayButton(playing, toggle, 74.dp)
                            BookSkip(true) { seek(position + 30_000L) }
                            if (timer.pauseWhenSongEnd) RadioPill(stringResource(R.string.book_sleep_chip), selected = true) { sleepOpen = true }
                            else if (remainingTimer > 0) RadioPill(stringResource(R.string.book_sleep_minutes, remainingTimer)) { sleepOpen = true }
                            else RadioIconButton(R.drawable.sleep_timer, R.string.ab_sleep) { sleepOpen = true }
                        }
                        LazyRow(Modifier.padding(top = 18.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            item {
                                RadioPill(stringResource(R.string.ab_chapters)) {
                                    markerTab = false
                                    chaptersOpen = true
                                }
                            }
                            item {
                                RadioPill(stringResource(R.string.book_bookmark)) {
                                    markerName = ""
                                    markerPoint = part to position
                                }
                            }
                            item { BookDownloadButton(book, repository, downloads) }
                        }
                    }
                }
            }
            if (sleepOpen) SleepTimerSheet(endLabel = R.string.book_sleep_end, endStatus = R.string.book_sleep_status,
                endAtChapter = true, onDismiss = { sleepOpen = false })
            if (speedOpen) PodcastSpeedPicker(speed, { speedOpen = false }) { chosen ->
                connection.player.setPlaybackSpeed(chosen)
                repository.saveProgress(book.id, part.index, position, chosen, part.id)
            }
            markerPoint?.let { (chapter, time) ->
                AlertDialog(
                    onDismissRequest = { markerPoint = null },
                    title = { Text(stringResource(R.string.book_bookmark_add)) },
                    text = {
                        OutlinedTextField(markerName, { markerName = it.take(100) }, singleLine = true,
                            label = { Text(stringResource(R.string.book_bookmark_name)) })
                    },
                    confirmButton = {
                        TextButton(enabled = markerName.isNotBlank(), onClick = {
                            val name = markerName
                            scope.launch {
                                val result = PodcastDirectory.available { repository.addBookmark(book, chapter, time, name) }
                                if (result.isSuccess) {
                                    markerPoint = null
                                    markerTab = true
                                    chaptersOpen = true
                                } else {
                                    context.bookToast(R.string.book_bookmark_error)
                                }
                            }
                        }) { Text(stringResource(R.string.book_save)) }
                    },
                    dismissButton = { TextButton(onClick = { markerPoint = null }) { Text(stringResource(R.string.book_cancel)) } },
                )
            }
        }
        if (chaptersOpen) {
            SpokenChapterPanel(glass, { chaptersOpen = false }) {
                CompositionLocalProvider(LocalRadioColors provides com.mochyy.mochymusic.radio.RadioColors(
                    text = Color.White, secondary = Color.White.copy(alpha = 0.65f), card = Color(0xFF19191C),
                    pill = Color.White.copy(alpha = 0.14f), accent = PodcastPink, coverStyle = false, glass = null,
                )) {
                    Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        RadioPill(stringResource(R.string.book_chapters_count, book.chapters.size), selected = !markerTab) { markerTab = false }
                        RadioPill(stringResource(R.string.book_bookmarks, markers.size), selected = markerTab) { markerTab = true }
                        Spacer(Modifier.weight(1f))
                        RadioIconButton(R.drawable.close, R.string.book_close, tint = Color.White) { chaptersOpen = false }
                    }
                    LazyColumn(Modifier.fillMaxSize()) {
                        if (!markerTab) items(book.chapters, key = { it.id }) { chapter ->
                            val current = chapter.index == part.index
                            val heard = chapter.index < part.index
                            val tone = Color.White.copy(alpha = if (heard) 0.5f else 1f)
                            Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(RoundedCornerShape(16.dp))
                                .background(if (current) Color.White.copy(alpha = 0.14f) else Color.Transparent)
                                .clickable { playChapter(chapter.index) }.padding(horizontal = 10.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text((chapter.index + 1).toString(), Modifier.width(20.dp), fontSize = 13.sp, color = tone)
                                Column(Modifier.weight(1f)) {
                                    Text(chapter.title, fontSize = 15.sp, color = tone, fontWeight = FontWeight.Bold, maxLines = 2)
                                    if (chapter.durationMs > 0L) Text(podcastLength(chapter.durationMs), fontSize = 12.sp,
                                        color = tone.copy(alpha = if (heard) 0.40f else 0.65f))
                                }
                                if (current || heard) Text(if (current) "▮▮" else "✓", color = PodcastPink, fontWeight = FontWeight.Bold)
                            }
                        } else {
                            if (markers.isEmpty()) item { PodcastState(R.string.book_bookmarks_empty) }
                            items(markers, key = { it.id }) { marker ->
                                val matched = book.chapters.firstOrNull { it.id == marker.chapterId }?.index
                                val index = matched ?: marker.chapterIndex.coerceIn(0, book.chapters.lastIndex)
                                Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(RoundedCornerShape(16.dp))
                                    .clickable { playChapter(index, marker.positionMs) }.padding(horizontal = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Text("◆", color = PodcastPink)
                                    Column(Modifier.weight(1f)) {
                                        Text(marker.name, fontSize = 15.sp, color = Color.White, fontWeight = FontWeight.Bold)
                                        Text(stringResource(R.string.book_bookmark_point, index + 1, podcastClock(marker.positionMs)),
                                            fontSize = 13.sp, color = Color.White.copy(alpha = 0.65f))
                                    }
                                    RadioIconButton(R.drawable.close, R.string.book_bookmark_delete, tint = Color.White) {
                                        scope.launch { repository.removeBookmark(marker.id) }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BookSkip(forward: Boolean, action: () -> Unit) {
    val label = stringResource(if (forward) R.string.book_forward else R.string.book_rewind)
    IconButton(onClick = action, modifier = Modifier.size(42.dp)) {
        Text(if (forward) "+30" else "−30", Modifier.semantics { contentDescription = label },
            fontSize = 15.sp, fontWeight = FontWeight.Bold)
    }
}
