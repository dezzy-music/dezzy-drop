package com.mochyy.mochymusic.podcast

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import com.mochyy.mochymusic.ui.screens.songdna.dnaBottomPadding
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.ui.player.share.item.ItemShare
import com.mochyy.mochymusic.ui.player.share.item.ShareItem
import com.mochyy.mochymusic.ui.player.share.item.ShareKind
import com.mochyy.mochymusic.ui.player.share.item.shareableFeed
import com.mochyy.mochymusic.ui.player.share.item.ShareRow
import com.mochyy.mochymusic.radio.LocalRadioColors
import com.mochyy.mochymusic.radio.RadioBackdrop
import com.mochyy.mochymusic.radio.RadioIconButton
import com.mochyy.mochymusic.radio.RadioPill
import com.mochyy.mochymusic.radio.radioOffline
import com.mochyy.mochymusic.ui.component.viaje.Viaje3d
import com.mochyy.mochymusic.ui.component.viaje.ViajeLook
import com.mochyy.mochymusic.ui.component.viaje.ViajePhase
import com.mochyy.mochymusic.ui.component.viaje.ViajeShade
import com.mochyy.mochymusic.ui.component.viaje.rememberViaje3d
import com.mochyy.mochymusic.ui.component.viaje.viajeLook
import com.mochyy.mochymusic.ui.component.viaje.viajeShade
import com.mochyy.mochymusic.ui.screens.experiences.rememberReduceMotion
import org.json.JSONArray
import org.json.JSONObject
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private enum class ShowFilter { All, Unplayed, Downloaded }

@Composable
internal fun PodcastShowScreen(navController: NavController, url: String) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val library by PodcastLibrary.library.collectAsState()
    val bottom = dnaBottomPadding()
    val work = rememberPodcastWork()
    val play = rememberPodcastPlay()
    val feed = podcastLink(url)
    val id = feed?.let(::podcastId)
    val show = id?.let(library.index.shows::get)
    val followed = id != null && id in library.index.follows
    val episodes = id?.let(library.byShow::get).orEmpty()
    var search by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf(ShowFilter.All) }
    var settings by remember { mutableStateOf(false) }
    var expandedDescription by rememberSaveable { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var retry by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableIntStateOf(0) }

    LaunchedEffect(feed, retry) {
        val cached = PodcastLibrary.load(context)
        if (feed == null) {
            error = R.string.podcast_feed_error
        } else if (id == null || id !in cached.index.shows || retry > 0) {
            error = 0
            loading = true
            val result = PodcastDirectory.available { PodcastLibrary.saveFeed(context, PodcastNetwork.feed(context, feed)) }
            if (result.isFailure) error = if (radioOffline(context)) R.string.podcast_offline else R.string.podcast_feed_error
        }
        loading = false
    }
    val visible = episodes.filter { episode ->
        (when (filter) {
            ShowFilter.All -> true
            ShowFilter.Unplayed -> library.index.progress[episode.id]?.finished != true
            ShowFilter.Downloaded -> episode.id in library.downloads
        }) && (query.isBlank() || episode.title.contains(query.trim(), true) || episode.description.contains(query.trim(), true))
    }
    // the stairs of episodes in 3D behind the page; if it fails the old artwork comes back
    val viaje = rememberViaje3d()
    val viajeUp = viaje.phase != ViajePhase.Failed
    val look = viajeLook()
    val stairs = remember(episodes, library.index.progress, library.index.inbox) {
        val shown = episodes.take(8)
        val longest = shown.maxOfOrNull { it.durationMs }?.coerceAtLeast(1L) ?: 1L
        JSONArray().also { rows ->
            shown.forEach { e ->
                val p = library.index.progress[e.id]
                val row = JSONObject().put("n", e.id in library.index.inbox).put("w", if (e.durationMs > 0) (e.durationMs.toDouble() / longest).coerceIn(0.25, 1.0) else 0.6)
                if (p != null) row.put("p", if (p.finished) 1.0 else if (p.durationMs > 0) (p.positionMs.toDouble() / p.durationMs).coerceIn(0.0, 1.0) else 0.0)
                rows.put(row)
            }
        }.toString()
    }
    LaunchedEffect(viaje.phase, show?.id, show?.image, stairs) {
        if (viaje.phase != ViajePhase.Ready || show == null) return@LaunchedEffect
        show.image?.let { viaje.covers["show"] = it }
        viaje.call("cancion('show')")
        viaje.call("va('escalera',{eps:$stairs})")
    }
    RadioBackdrop(station = null, modifier = Modifier.fillMaxSize(), artwork = show?.image, title = show?.title) {
        val colors = LocalRadioColors.current
        if (viajeUp) {
            Box(Modifier.fillMaxWidth().fillMaxHeight(0.52f).align(Alignment.TopCenter)) {
                Viaje3d("podcast", viaje, look, rememberReduceMotion(), Modifier.fillMaxSize())
                ViajeShade(140.dp, Modifier.align(Alignment.BottomCenter), color = when (look) {
                    ViajeLook.Dark -> Color.Black
                    ViajeLook.Light -> Color(0xFFF4F2F3)
                    ViajeLook.Clear -> viajeShade()
                })
            }
        }
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            PodcastHeader(if (show == null) stringResource(R.string.podcast_title) else "", { navController.popBackStack() }) {
                if (show != null) RadioIconButton(R.drawable.share, R.string.share) {
                    // only a feed that is surely public goes in the link; a private one has the listener's key in it
                    val publicFeed = shareableFeed(show.feed)
                    ItemShare.open(
                        ShareItem(
                            kind = ShareKind.PODCAST,
                            title = show.title,
                            subtitle = show.author.ifBlank { null },
                            detail = show.category.ifBlank { null },
                            imageUrl = show.image,
                            rows = episodes.take(5).map { ShareRow(it.title) },
                            open = publicFeed?.let { mapOf("feed" to it) }.orEmpty(),
                            text = show.title,
                        ),
                    )
                }
                RadioIconButton(R.drawable.search_outline, R.string.podcast_search_show) {
                    search = !search
                    if (!search) query = ""
                }
                Box {
                    RadioIconButton(R.drawable.more_vert, R.string.podcast_more) { menu = true }
                    DropdownMenu(menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text(stringResource(R.string.podcast_refresh)) }, onClick = { menu = false; retry++ })
                        if (show != null) DropdownMenuItem(text = { Text(stringResource(R.string.podcast_settings)) }, onClick = {
                            menu = false
                            settings = true
                        })
                    }
                }
            }
            LazyColumn(Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = bottom + 18.dp),
            ) {
                if (search) item {
                    PodcastSearchField(query, { query = it }, stringResource(R.string.podcast_search_show))
                    Spacer(Modifier.height(10.dp))
                }
                if (show != null) item {
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                        if (viajeUp) Spacer(Modifier.height((LocalConfiguration.current.screenHeightDp * 0.3f).dp)) else PodcastArtwork(show.image, show.title, Modifier.size(176.dp)
                            .shadow(18.dp, RoundedCornerShape(26.dp)), 26.dp)
                        Text(show.title, Modifier.padding(top = 14.dp), fontSize = 24.sp, fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        val detail = listOf(show.author, show.category).filter(String::isNotBlank).joinToString(" · ")
                        if (detail.isNotBlank()) Text(detail, color = colors.secondary, fontSize = 14.sp, textAlign = TextAlign.Center)
                        Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            RadioPill(stringResource(if (followed) R.string.podcast_following else R.string.podcast_follow),
                                selected = followed) { scope.launch { PodcastLibrary.follow(context, show.id, !followed) } }
                            episodes.firstOrNull()?.let { latest ->
                                RadioPill(stringResource(R.string.podcast_latest), icon = R.drawable.play) { play(latest, null) }
                            }
                            RadioIconButton(R.drawable.settings, R.string.podcast_settings) { settings = true }
                        }
                        if (show.description.isNotBlank()) {
                            Text(show.description, color = colors.secondary, fontSize = 13.sp, lineHeight = 18.sp,
                                maxLines = if (expandedDescription) Int.MAX_VALUE else 2,
                                overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth().padding(top = 12.dp)
                                    .clickable { expandedDescription = !expandedDescription })
                            if (!expandedDescription && show.description.length > 90) {
                                Text(stringResource(R.string.podcast_read_more), fontSize = 13.sp, fontWeight = FontWeight.Bold,
                                    modifier = Modifier.align(Alignment.Start).clickable { expandedDescription = true })
                            }
                        }
                    }
                    LazyRow(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(ShowFilter.entries) { option ->
                            val label = when (option) {
                                ShowFilter.All -> stringResource(R.string.podcast_episodes_count, episodes.size)
                                ShowFilter.Unplayed -> stringResource(R.string.podcast_unplayed)
                                ShowFilter.Downloaded -> stringResource(R.string.podcast_downloaded)
                            }
                            RadioPill(label, selected = filter == option) { filter = option }
                        }
                    }
                }
                if (loading) item { PodcastState(R.string.podcast_loading) }
                if (error != 0) item { PodcastState(error) { retry++ } }
                if (show != null && !loading && visible.isEmpty()) item { PodcastState(R.string.podcast_empty_episodes) }
                items(visible, key = { it.id }) { episode ->
                    PodcastEpisodeRow(episode, library, work[episode.id], { play(episode, null) })
                }
            }
        }
        if (settings && show != null) PodcastShowSettings(show, { settings = false }) { updated ->
            scope.launch {
                PodcastLibrary.setShow(context, show.id) { current ->
                    current.copy(speed = updated.speed, autoDownload = updated.autoDownload, introSeconds = updated.introSeconds)
                }
                PodcastWork.fillAutomaticDownloads(context)
            }
        }
    }
}

@Composable
private fun PodcastShowSettings(show: PodcastShow, close: () -> Unit, apply: (PodcastShow) -> Unit) {
    var speed by remember(show.id) { mutableFloatStateOf(show.speed) }
    var auto by remember(show.id) { mutableStateOf(show.autoDownload) }
    var intro by remember(show.id) { mutableIntStateOf(show.introSeconds) }
    var showSpeeds by remember { mutableStateOf(false) }
    if (showSpeeds) {
        PodcastSpeedPicker(speed, { showSpeeds = false }) { speed = it }
    } else AlertDialog(
        onDismissRequest = close,
        title = { Text(stringResource(R.string.podcast_settings)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.podcast_speed), Modifier.weight(1f))
                    OutlinedButton(onClick = { showSpeeds = true }) { Text(podcastRate(speed)) }
                }
                PodcastSwitch(stringResource(R.string.podcast_auto_show), auto) { auto = it }
                Text(stringResource(R.string.podcast_intro, intro))
                Slider(value = intro.toFloat(), onValueChange = { intro = (it / 5f).roundToInt() * 5 },
                    valueRange = 0f..180f, steps = 35)
            }
        },
        confirmButton = {
            TextButton(onClick = { apply(show.copy(speed = speed, autoDownload = auto, introSeconds = intro)); close() }) {
                Text(stringResource(R.string.podcast_done))
            }
        },
        dismissButton = { TextButton(onClick = close) { Text(stringResource(R.string.podcast_cancel)) } },
    )
}
