package com.mochyy.mochymusic.podcast

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.navigation.NavController
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.ui.player.share.item.ItemShare
import com.mochyy.mochymusic.ui.player.share.item.ShareItem
import com.mochyy.mochymusic.ui.player.share.item.ShareKind
import com.mochyy.mochymusic.ui.player.share.item.shareableFeed
import com.mochyy.mochymusic.playback.PlayerConnection
import com.mochyy.mochymusic.radio.LocalRadioColors
import com.mochyy.mochymusic.radio.RadioBackdrop
import com.mochyy.mochymusic.radio.RadioCard
import com.mochyy.mochymusic.radio.RadioIconButton
import com.mochyy.mochymusic.radio.RadioPill
import com.mochyy.mochymusic.radio.radioOffline
import com.mochyy.mochymusic.ui.component.BottomSheet
import com.mochyy.mochymusic.ui.component.BottomSheetState
import com.mochyy.mochymusic.ui.component.CollapsedSwipe
import com.mochyy.mochymusic.ui.component.GlassPillBackground
import com.mochyy.mochymusic.ui.component.GlassState
import com.mochyy.mochymusic.ui.component.LocalMiniPillFrame
import com.mochyy.mochymusic.ui.component.glassRoot
import com.mochyy.mochymusic.ui.component.viaje.Viaje3d
import com.mochyy.mochymusic.ui.component.viaje.ViajeLook
import com.mochyy.mochymusic.ui.component.viaje.ViajePhase
import com.mochyy.mochymusic.ui.component.viaje.ViajeShade
import com.mochyy.mochymusic.ui.component.viaje.rememberViaje3d
import com.mochyy.mochymusic.ui.component.viaje.viajeLook
import com.mochyy.mochymusic.ui.component.viaje.viajeShade
import com.mochyy.mochymusic.ui.screens.experiences.rememberReduceMotion
import com.mochyy.mochymusic.ui.player.menu.SleepTimerSheet
import com.mochyy.mochymusic.ui.theme.LocalAppPalette
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToLong

private object PodcastMiniSwipe : CollapsedSwipe {
    override fun onStart() = Unit
    override fun onDrag(travelledPx: Float, widthPx: Float) = Unit
    override fun onEnd(travelledPx: Float, velocityPx: Float, widthPx: Float, cancelled: Boolean) = Unit
}

@Composable
internal fun PodcastPlayerSheet(
    state: BottomSheetState,
    navController: NavController,
    modifier: Modifier,
    pureBlack: Boolean,
    connection: PlayerConnection,
    active: PlayingPodcast,
) {
    val frame = LocalMiniPillFrame.current
    val palette = LocalAppPalette.current
    val playing by connection.isPlaying.collectAsState()
    val error by connection.error.collectAsState()
    val playback by connection.playbackState.collectAsState()
    val play = rememberPodcastPlay()
    fun toggle() {
        if (error != null || playback == Player.STATE_ENDED) play(active.episode, null)
        else connection.togglePlayPauseHere()
    }
    BottomSheet(
        state = state, modifier = modifier, pureBlack = pureBlack, isPillTransition = true,
        collapsedSwipe = PodcastMiniSwipe, collapsedContent = {},
        sharedContent = {
            if (state.progress < 0.45f) {
                Row(Modifier.fillMaxWidth().padding(start = frame.start, end = frame.end).height(frame.height)
                    .background(palette.card).clickable { state.expandSoft() }.padding(start = 9.dp, end = 6.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    PodcastArtwork(active.episode.image, active.episode.title, Modifier.size(40.dp), 10.dp)
                    Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                        Text(active.episode.title, fontSize = 14.sp, color = palette.primary, fontWeight = FontWeight.Bold,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(active.show.title, fontSize = 12.sp, color = palette.secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    RadioIconButton(if (playing) R.drawable.pause else R.drawable.play,
                        if (playing) R.string.podcast_pause else R.string.podcast_play, tint = palette.primary, onClick = ::toggle)
                }
            }
        },
    ) {
        if (state.progress > 0.25f) key(active.episode.id) {
            PodcastPlayerContent(active, connection, navController, playing, error != null, ::toggle, state::collapseSoft)
        }
    }
}

@Composable
private fun PodcastPlayerContent(
    active: PlayingPodcast,
    connection: PlayerConnection,
    navController: NavController,
    playing: Boolean,
    failure: Boolean,
    toggle: () -> Unit,
    collapse: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val locale = LocalConfiguration.current.locales[0]
    val library by PodcastLibrary.library.collectAsState()
    val episode = active.episode
    var chaptersOpen by remember { mutableStateOf(false) }
    var transcriptOpen by remember { mutableStateOf(false) }
    var sleepOpen by remember { mutableStateOf(false) }
    var speedOpen by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var transcriptError by remember { mutableStateOf(false) }
    var transcriptLoading by remember { mutableStateOf(false) }
    var transcript by remember { mutableStateOf<List<PodcastCue>>(emptyList()) }
    var externalChapters by remember { mutableStateOf<List<PodcastChapter>>(emptyList()) }
    var speed by remember { mutableFloatStateOf(connection.player.playbackParameters.speed) }
    val glass = remember { GlassState() }

    val currentTime by produceState(active.positionMs, connection, episode.id) {
        while (true) {
            if (connection.player.currentMediaItem?.mediaId == episode.mediaId) value = connection.effectivePositionMs
            delay(200L)
        }
    }
    val duration = connection.effectiveDurationMs.takeIf { it > 0L } ?: active.durationMs
    val chapters = (externalChapters.ifEmpty { episode.chapters.ifEmpty { active.embeddedChapters } })
        .filter { duration <= 0L || it.timeMs < duration }
    val chapterIndex = chapters.indexOfLast { it.timeMs <= currentTime }
    val timer = connection.service.sleepTimer
    val skipSilence = library.index.settings.skipSilence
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
    LaunchedEffect(episode.chapterUrl) {
        episode.chapterUrl?.let { url ->
            externalChapters = PodcastDirectory.available { PodcastExtras.chapters(url) }.getOrNull().orEmpty()
        }
    }
    LaunchedEffect(transcriptOpen, locale, episode.transcripts) {
        if (transcriptOpen && transcript.isEmpty()) {
            transcriptError = false
            transcriptLoading = true
            val result = PodcastDirectory.available { PodcastExtras.transcript(episode.transcripts, locale) }
            transcript = result.getOrNull().orEmpty()
            transcriptError = transcript.isEmpty()
            transcriptLoading = false
        }
    }
    fun seek(positionMs: Long) {
        if (connection.player.currentMediaItem?.mediaId == episode.mediaId) {
            connection.seekToHere(positionMs.coerceIn(0L, duration.takeIf { it > 0L } ?: Long.MAX_VALUE))
        }
    }
    fun skip(delta: Long) { seek(currentTime + delta) }

    // the talk scene in 3D behind the controls; if it fails the cover art comes back
    val viaje = rememberViaje3d()
    val viajeUp = viaje.phase != ViajePhase.Failed
    val look = viajeLook()
    val chapterCount = chapters.size
    val fraction = if (duration > 0L) (currentTime.toFloat() / duration).coerceIn(0f, 1f) else 0f
    LaunchedEffect(viaje.phase, episode.id, episode.image, chapterCount, chapterIndex) {
        if (viaje.phase != ViajePhase.Ready) return@LaunchedEffect
        episode.image?.let { viaje.covers["ep"] = it }
        viaje.call("cancion('ep')")
        viaje.call("va('charla',{n:$chapterCount,i:${chapterIndex.coerceAtLeast(0)}})")
    }
    LaunchedEffect(viaje.phase, playing) { viaje.call("suena($playing)") }
    LaunchedEffect(viaje.phase, (fraction * 200).toInt()) { viaje.call("adelanta($fraction)") }
    BackHandler(enabled = chaptersOpen || transcriptOpen) {
        if (chaptersOpen) chaptersOpen = false else transcriptOpen = false
    }
    Box(Modifier.fillMaxSize()) {
        RadioBackdrop(station = null, modifier = Modifier.fillMaxSize().glassRoot(glass), expanded = true,
            playing = playing, artwork = episode.image, title = active.show.title) {
            val colors = LocalRadioColors.current
            if (transcriptOpen) {
                PodcastTranscriptView(episode, transcript, transcriptLoading, transcriptError, currentTime, duration,
                    playing, { transcriptOpen = false }, ::seek, ::skip, toggle)
            } else {
                if (viajeUp) {
                    Box(Modifier.fillMaxWidth().height(430.dp).align(Alignment.TopCenter)) {
                        androidx.compose.runtime.CompositionLocalProvider(
                            com.mochyy.mochymusic.ui.component.LocalSceneGlass provides remember(glass) { listOf(glass) },
                        ) { Viaje3d("podcast", viaje, look, rememberReduceMotion(), Modifier.fillMaxSize()) }
                        ViajeShade(130.dp, Modifier.align(Alignment.BottomCenter), color = when (look) {
                            ViajeLook.Dark -> Color.Black
                            ViajeLook.Light -> Color(0xFFF4F2F3)
                            ViajeLook.Clear -> viajeShade()
                        })
                    }
                }
                Column(Modifier.fillMaxSize().statusBarsPadding()) {
                    Box(Modifier.fillMaxWidth().height(54.dp).padding(horizontal = 8.dp)) {
                        RadioIconButton(R.drawable.expand_more, R.string.podcast_close, Modifier.align(Alignment.CenterStart), onClick = collapse)
                        Text(active.show.title, Modifier.align(Alignment.Center).padding(horizontal = 48.dp), fontSize = 13.sp,
                            fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Box(Modifier.align(Alignment.CenterEnd)) {
                            RadioIconButton(R.drawable.more_vert, R.string.podcast_more) { menu = true }
                            DropdownMenu(menu, onDismissRequest = { menu = false }) {
                                DropdownMenuItem(text = { Text(stringResource(R.string.podcast_shows)) }, onClick = {
                                    menu = false
                                    collapse()
                                    navController.openPodcast(active.show.feed)
                                })
                                DropdownMenuItem(text = { Text(stringResource(R.string.share)) }, onClick = {
                                    menu = false
                                    // only a feed that is surely public goes in the link; a private one has the listener's key in it
                                    val publicFeed = shareableFeed(active.show.feed)
                                    ItemShare.open(
                                        ShareItem(
                                            kind = ShareKind.PODCAST,
                                            title = episode.title,
                                            subtitle = active.show.title,
                                            imageUrl = episode.image ?: active.show.image,
                                            open = publicFeed?.let { mapOf("feed" to it) }.orEmpty(),
                                            text = episode.title,
                                        ),
                                    )
                                })
                                DropdownMenuItem(text = {
                                    Text(stringResource(if (episode.id in library.index.queue) R.string.podcast_queue_remove else R.string.podcast_queue_add))
                                }, onClick = {
                                    menu = false
                                    scope.launch { PodcastLibrary.toggleQueue(context, episode.id) }
                                })
                            }
                        }
                    }
                    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 28.dp)) {
                        item {
                            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                if (viajeUp) Spacer(Modifier.widthIn(max = 300.dp).fillMaxWidth().aspectRatio(1f)) else PodcastArtwork(episode.image, episode.title, Modifier.widthIn(max = 300.dp).fillMaxWidth()
                                    .aspectRatio(1f).shadow(24.dp, RoundedCornerShape(28.dp)), 28.dp)
                            }
                            Spacer(Modifier.height(20.dp))
                            if (chapterIndex >= 0) {
                                val title = chapters[chapterIndex].title.ifBlank {
                                    stringResource(R.string.podcast_chapter_untitled, chapterIndex + 1)
                                }
                                Text(stringResource(R.string.podcast_chapter_number, chapterIndex + 1, chapters.size, title),
                                    fontSize = 13.sp, color = colors.secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Text(episode.title, Modifier.padding(top = 2.dp), fontSize = 22.sp, fontWeight = FontWeight.Bold)
                            if (failure) PodcastState(if (radioOffline(context)) R.string.podcast_offline else R.string.podcast_play_error)
                        }
                        item {
                            Spacer(Modifier.height(8.dp))
                            PodcastTimeline(currentTime, duration, chapters, Modifier.fillMaxWidth(), ::seek)
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(podcastClock(currentTime), fontSize = 12.sp, color = colors.secondary)
                                if (duration > 0L) Text("−${podcastClock(duration - currentTime)}", fontSize = 12.sp, color = colors.secondary)
                            }
                            Row(Modifier.fillMaxWidth().padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween) {
                                RadioPill(podcastRate(speed)) { speedOpen = true }
                                PodcastSkipButton(false) { skip(-15_000L) }
                                PodcastPlayButton(playing, toggle, 74.dp)
                                PodcastSkipButton(true) { skip(30_000L) }
                                if (remainingTimer > 0) RadioPill(stringResource(R.string.podcast_sleep_minutes, remainingTimer)) { sleepOpen = true }
                                else RadioIconButton(R.drawable.sleep_timer, R.string.podcast_sleep) { sleepOpen = true }
                            }
                            LazyRow(Modifier.padding(top = 18.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (chapters.isNotEmpty()) item {
                                    RadioPill(stringResource(R.string.podcast_chapters)) { chaptersOpen = true }
                                }
                                if (episode.transcripts.isNotEmpty()) item {
                                    RadioPill(stringResource(R.string.podcast_transcript)) { transcriptOpen = true }
                                }
                                item {
                                    RadioPill(stringResource(R.string.podcast_skip_silence), selected = skipSilence) {
                                        val wanted = !skipSilence
                                        connection.player.skipSilenceEnabled = wanted
                                        scope.launch { PodcastLibrary.setSettings(context) { it.copy(skipSilence = wanted) } }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            if (speedOpen) PodcastSpeedPicker(speed, { speedOpen = false }) { chosen ->
                connection.player.setPlaybackSpeed(chosen)
                scope.launch { PodcastLibrary.setShow(context, active.show.id) { it.copy(speed = chosen) } }
            }
            if (sleepOpen) SleepTimerSheet(onDismiss = { sleepOpen = false })
            if (chaptersOpen && chapters.isEmpty()) SideEffect { chaptersOpen = false }
        }
        if (chaptersOpen && chapters.isNotEmpty()) PodcastChapterSheet(
            glass, episode, chapters, chapterIndex, duration, { chaptersOpen = false }, ::seek,
        )
    }
}

@Composable
private fun PodcastSkipButton(forward: Boolean, action: () -> Unit) {
    IconButton(onClick = action, modifier = Modifier.size(43.dp)) {
        val name = stringResource(if (forward) R.string.podcast_forward else R.string.podcast_rewind)
        Text(if (forward) "+30" else "−15",
            modifier = Modifier.semantics { contentDescription = name },
            fontSize = 15.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
internal fun PodcastTimeline(
    position: Long,
    duration: Long,
    chapters: List<PodcastChapter>,
    modifier: Modifier,
    seek: (Long) -> Unit,
) {
    val colors = LocalRadioColors.current
    var dragging by remember { mutableStateOf<Float?>(null) }
    val progress = dragging ?: if (duration > 0L) (position.toFloat() / duration).coerceIn(0f, 1f) else 0f
    val latestSeek by rememberUpdatedState(seek)
    val boundaries = remember(chapters, duration) {
        if (duration <= 0L) listOf(0f, 1f)
        else (listOf(0f) + chapters.map { (it.timeMs.toFloat() / duration).coerceIn(0f, 1f) } + 1f).distinct()
    }
    val interaction = if (duration > 0L) Modifier.semantics {
        progressBarRangeInfo = ProgressBarRangeInfo(progress, 0f..1f)
        setProgress { fraction -> latestSeek((fraction.coerceIn(0f, 1f) * duration).roundToLong()); true }
    }.pointerInput(duration) {
        detectTapGestures { latestSeek(((it.x / size.width).coerceIn(0f, 1f) * duration).roundToLong()) }
    }.pointerInput(duration) {
        detectDragGestures(
            onDragStart = { dragging = (it.x / size.width).coerceIn(0f, 1f) },
            onDrag = { change, _ ->
                change.consume()
                dragging = (change.position.x / size.width).coerceIn(0f, 1f)
            },
            onDragEnd = {
                dragging?.let { latestSeek((it * duration).roundToLong()) }
                dragging = null
            },
            onDragCancel = { dragging = null },
        )
    } else Modifier
    Canvas(modifier.height(30.dp).then(interaction)) {
        val height = 6.dp.toPx()
        boundaries.zipWithNext().forEachIndexed { index, (start, end) ->
            val left = start * size.width
            val raw = (end - start) * size.width
            val width = raw - if (index < boundaries.size - 2) minOf(4.dp.toPx(), raw / 3) else 0f
            val top = (size.height - height) / 2
            val radius = CornerRadius(height / 2)
            drawRoundRect(colors.pill, Offset(left, top), Size(width, height), radius)
            val filled = (progress * size.width - left).coerceIn(0f, width)
            if (filled > 0f) drawRoundRect(colors.text, Offset(left, top), Size(filled, height), radius)
        }
    }
}

@Composable
private fun BoxScope.PodcastChapterSheet(
    glass: GlassState,
    episode: PodcastEpisode,
    chapters: List<PodcastChapter>,
    current: Int,
    duration: Long,
    close: () -> Unit,
    seek: (Long) -> Unit,
) {
    SpokenChapterPanel(glass, close) {
        Row(Modifier.fillMaxWidth().padding(vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.podcast_chapters), Modifier.weight(1f), fontSize = 18.sp, color = Color.White,
                fontWeight = FontWeight.Bold)
            Text(stringResource(R.string.podcast_chapter_summary, chapters.size, podcastLength(duration)),
                fontSize = 12.sp, color = Color.White.copy(alpha = 0.70f))
            RadioIconButton(R.drawable.close, R.string.podcast_close, tint = Color.White, onClick = close)
        }
        LazyColumn(Modifier.fillMaxSize()) {
            itemsIndexed(chapters, key = { _, chapter -> chapter.timeMs }) { index, chapter ->
                val text = Color.White.copy(alpha = if (index < current) 0.52f else 1f)
                Row(Modifier.fillMaxWidth().heightIn(min = 66.dp).clip(RoundedCornerShape(18.dp))
                    .background(if (index == current) Color.White.copy(alpha = 0.14f) else Color.Transparent)
                    .clickable { seek(chapter.timeMs); close() }.padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    val title = chapter.title.ifBlank { stringResource(R.string.podcast_chapter_untitled, index + 1) }
                    PodcastArtwork(chapter.image ?: episode.image, title, Modifier.size(46.dp), 10.dp)
                    Column(Modifier.weight(1f)) {
                        Text(title, color = text, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 2)
                        Text(podcastClock(chapter.timeMs), color = text.copy(alpha = 0.60f), fontSize = 13.sp)
                    }
                    if (index <= current) Text(if (index == current) "▮▮" else "✓", color = PodcastPink, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
internal fun BoxScope.SpokenChapterPanel(glass: GlassState, close: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = 0.42f)).clickable(onClick = close))
    val shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp)
    Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().fillMaxHeight(0.69f).clip(shape)) {
        GlassPillBackground(state = glass, tint = Color(0xE619191C), foundationColor = Color(0xFF19191C),
            blurRadius = { 30f }, shape = shape, modifier = Modifier.matchParentSize())
        Column(Modifier.fillMaxSize().navigationBarsPadding().padding(horizontal = 16.dp)) {
            Box(Modifier.align(Alignment.CenterHorizontally).padding(top = 12.dp).size(40.dp, 5.dp)
                .background(Color.White.copy(alpha = 0.30f), CircleShape))
            content()
        }
    }
}

@Composable
private fun PodcastTranscriptView(
    episode: PodcastEpisode,
    cues: List<PodcastCue>,
    loading: Boolean,
    failed: Boolean,
    position: Long,
    duration: Long,
    playing: Boolean,
    close: () -> Unit,
    seek: (Long) -> Unit,
    skip: (Long) -> Unit,
    toggle: () -> Unit,
) {
    val colors = LocalRadioColors.current
    val context = LocalContext.current
    var search by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    val list = rememberLazyListState()
    val current = cues.indexOfLast { (it.startMs ?: Long.MAX_VALUE) <= position }.takeIf { index ->
        cues.getOrNull(index)?.endMs?.let { position < it } != false
    } ?: -1
    val matches = remember(cues, query) { cues.withIndex().filter { it.value.text.contains(query, ignoreCase = true) } }
    LaunchedEffect(current, search) {
        if (!search && current >= 0) list.animateScrollToItem((current - 1).coerceAtLeast(0))
    }
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().height(54.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            RadioIconButton(R.drawable.expand_more, R.string.podcast_close, onClick = close)
            PodcastArtwork(episode.image, episode.title, Modifier.size(40.dp), 10.dp)
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(episode.title, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(stringResource(R.string.podcast_transcript), fontSize = 12.sp, color = colors.secondary)
            }
            RadioIconButton(R.drawable.search_outline, R.string.podcast_transcript_search) {
                search = !search
                if (!search) query = ""
            }
        }
        if (search) Box(Modifier.padding(horizontal = 20.dp)) {
            PodcastSearchField(query, { query = it }, stringResource(R.string.podcast_transcript_search))
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = list,
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 48.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (loading) item { PodcastState(R.string.podcast_loading) }
            if (failed) item { PodcastState(if (radioOffline(context)) R.string.podcast_offline else R.string.podcast_no_transcript) }
            if (search && !loading && !failed && matches.isEmpty()) item { PodcastState(R.string.podcast_empty_transcript_search) }
            itemsIndexed(matches, key = { _, cue -> cue.index }) { _, (index, cue) ->
                val timestamp = cue.startMs
                val highlighted = current == index || timestamp == null
                val touch = if (timestamp == null) Modifier else Modifier.clickable { seek(timestamp) }
                Column(Modifier.fillMaxWidth().then(touch).padding(vertical = 2.dp)) {
                    if (timestamp != null) Text(podcastClock(timestamp), fontSize = 12.sp, color = colors.secondary)
                    Text(cue.text, fontSize = if (highlighted) 22.sp else 19.sp,
                        fontWeight = FontWeight.Bold, lineHeight = if (highlighted) 29.sp else 25.sp,
                        color = colors.text.copy(alpha = if (highlighted) 1f else if (index < current) 0.42f else 0.57f))
                }
            }
        }
        RadioCard(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 20.dp), RoundedCornerShape(30.dp)) {
            Row(Modifier.fillMaxWidth().height(70.dp).padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PodcastSkipButton(false) { skip(-15_000L) }
                PodcastTimeline(position, duration, emptyList(), Modifier.weight(1f), seek)
                PodcastSkipButton(true) { skip(30_000L) }
                PodcastPlayButton(playing, toggle, 50.dp)
            }
        }
    }
}
