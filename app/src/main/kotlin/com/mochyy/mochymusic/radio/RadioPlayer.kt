package com.mochyy.mochymusic.radio

import android.net.Uri
import android.text.format.DateFormat
import android.widget.Toast
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import androidx.navigation.NavController
import com.mochyy.mochymusic.LocalDatabase
import com.mochyy.mochymusic.LocalSyncUtils
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.ui.player.share.item.ItemShare
import com.mochyy.mochymusic.ui.player.share.item.ShareItem
import com.mochyy.mochymusic.ui.player.share.item.ShareKind
import com.mochyy.mochymusic.ui.player.share.item.ShareRow
import com.mochyy.mochymusic.backend.CatalogBackend
import com.mochyy.mochymusic.models.toMediaMetadata
import com.mochyy.mochymusic.module.catalog.SearchFilter
import com.mochyy.mochymusic.module.catalog.SongItem
import com.mochyy.mochymusic.musicmap.ChartSongMatcher
import com.mochyy.mochymusic.playback.PlayerConnection
import com.mochyy.mochymusic.ui.component.BottomSheet
import com.mochyy.mochymusic.ui.component.BottomSheetState
import com.mochyy.mochymusic.ui.component.CollapsedSwipe
import com.mochyy.mochymusic.ui.component.LocalMiniPillFrame
import com.mochyy.mochymusic.ui.component.SkeletonMark
import com.mochyy.mochymusic.ui.player.menu.SleepTimerSheet
import com.mochyy.mochymusic.ui.theme.LocalAppPalette
import com.mochyy.mochymusic.video.data.engagement.SharedLikeBridge
import java.util.Date
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private object LiveRadioSwipe : CollapsedSwipe {
    override fun onStart() = Unit
    override fun onDrag(travelledPx: Float, widthPx: Float) = Unit
    override fun onEnd(travelledPx: Float, velocityPx: Float, widthPx: Float, cancelled: Boolean) = Unit
}

@Composable
internal fun RadioPlayerSheet(
    state: BottomSheetState,
    navController: NavController,
    modifier: Modifier,
    pureBlack: Boolean,
    connection: PlayerConnection,
    station: RadioStation,
) {
    val track by RadioStore.track.collectAsState()
    val playing by connection.isPlaying.collectAsState()
    val frame = LocalMiniPillFrame.current
    val palette = LocalAppPalette.current
    BottomSheet(
        state = state,
        modifier = modifier,
        isPillTransition = true,
        pureBlack = pureBlack,
        collapsedSwipe = LiveRadioSwipe,
        collapsedContent = {},
        sharedContent = {
            if (state.progress < 0.45f) {
                Row(
                    Modifier.fillMaxWidth().padding(start = frame.start, end = frame.end).height(frame.height)
                        .background(palette.card).clickable { state.expandSoft() }.padding(start = 9.dp, end = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    StationLogo(station, Modifier.size(40.dp), RoundedCornerShape(10.dp), lettering = 17)
                    Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                        Text(station.name, color = palette.primary, fontSize = 14.sp, fontWeight = FontWeight.Bold,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(track?.let { listOf(it.title, it.artist).filter(String::isNotBlank).joinToString(" · ") }
                            ?: stringResource(R.string.radio_live), color = palette.secondary, fontSize = 12.sp,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    RadioIconButton(if (playing) R.drawable.pause else R.drawable.play,
                        if (playing) R.string.radio_pause else R.string.radio_play, tint = palette.primary) {
                        connection.togglePlayPauseHere()
                    }
                }
            }
        },
    ) {
        if (state.progress > 0.25f) {
            RadioPlayerContent(station, track, playing, connection, navController, state::collapseSoft)
        }
    }
}

@Composable
private fun RadioPlayerContent(
    station: RadioStation,
    track: RadioTrack?,
    playing: Boolean,
    connection: PlayerConnection,
    navController: NavController,
    onCollapse: () -> Unit,
) {
    val context = LocalContext.current
    val database = LocalDatabase.current
    val sync = LocalSyncUtils.current
    val scope = rememberCoroutineScope()
    val library by RadioStore.library.collectAsState()
    val playbackState by connection.playbackState.collectAsState()
    val error by connection.error.collectAsState()
    val favorite = library.favorites.any { it.id == station.id }
    var sleep by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var saving by remember(station.id) { mutableStateOf<RadioTrack?>(null) }
    var saved by remember(station.id) { mutableStateOf(emptySet<RadioTrack>()) }
    val history = library.tracks[station.id].orEmpty()
    val clock = remember(context) { DateFormat.getTimeFormat(context) }

    fun share() {
        val link = "https://www.radio-browser.info/history/${Uri.encode(station.id)}"
        ItemShare.open(
            ShareItem(
                kind = ShareKind.RADIO,
                title = station.name,
                subtitle = track?.let { listOf(it.title, it.artist).filter(String::isNotBlank).joinToString(" · ") }?.ifBlank { null },
                detail = listOf(station.location, station.genres.firstOrNull().orEmpty()).filter(String::isNotBlank).joinToString(" · ").ifBlank { null },
                imageUrl = station.logo,
                rows = history.take(5).map { ShareRow(it.title, it.artist) },
                open = buildMap {
                    put("n", station.name)
                    if (!station.id.startsWith("module:")) put("id", station.id)
                },
                text = "${station.name}\n$link",
            ),
        )
    }

    fun save(song: RadioTrack) {
        if (saving != null) return
        saving = song
        scope.launch {
            val message = try {
                val result = CatalogBackend.search(song.query, SearchFilter.FILTER_SONG).getOrThrow()
                    .items.filterIsInstance<SongItem>().firstOrNull { item ->
                        ChartSongMatcher.titlesMatch(song.title, item.title) &&
                            (song.artist.isBlank() || item.artists.any { ChartSongMatcher.artistsMatch(song.artist, it.name) })
                    }
                if (result == null) {
                    R.string.radio_song_missing
                } else {
                    val metadata = result.toMediaMetadata()
                    var changed = false
                    database.withTransaction {
                        val existing = getSongByIdBlocking(metadata.id)?.song
                        when {
                            existing?.liked == true -> Unit
                            existing != null -> {
                                update(existing.toggleLike())
                                changed = true
                            }
                            else -> {
                                insert(metadata) { it.toggleLike() }
                                changed = true
                            }
                        }
                    }
                    if (changed) {
                        database.getSongById(metadata.id)?.song?.let {
                            sync.likeSong(it)
                            SharedLikeBridge.syncFromMusic(context, it, result.artists.joinToString(", ") { artist -> artist.name })
                        }
                    }
                    saved = saved + song
                    R.string.radio_song_saved
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (radioOffline(context)) R.string.radio_offline else R.string.radio_song_error
            } finally {
                saving = null
            }
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        }
    }

    RadioBackdrop(station, Modifier.fillMaxSize(), expanded = true, playing = playing) {
        val colors = LocalRadioColors.current
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            Box(Modifier.fillMaxWidth().height(54.dp).padding(horizontal = 8.dp)) {
                RadioIconButton(R.drawable.expand_more, R.string.radio_close, Modifier.align(Alignment.CenterStart),
                    onClick = onCollapse)
                Box(Modifier.align(Alignment.Center)) { RadioLiveLabel() }
                Box(Modifier.align(Alignment.CenterEnd)) {
                    RadioIconButton(R.drawable.more_vert, R.string.radio_more) { menu = true }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text(stringResource(R.string.radio_share)) }, onClick = {
                            menu = false
                            share()
                        })
                        DropdownMenuItem(text = { Text(stringResource(R.string.radio_title)) }, onClick = {
                            menu = false
                            onCollapse()
                            navController.navigate("radio") { launchSingleTop = true }
                        })
                    }
                }
            }
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 24.dp, bottom = 30.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                item {
                    StationDisc(station, 250.dp, playing)
                    Spacer(Modifier.height(22.dp))
                }
                item {
                    Text(track?.title ?: station.name, fontWeight = FontWeight.Bold, fontSize = 24.sp,
                        textAlign = TextAlign.Center, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    if (!track?.artist.isNullOrBlank()) {
                        Spacer(Modifier.height(2.dp))
                        Text(track?.artist.orEmpty(), color = colors.secondary, fontSize = 15.sp, textAlign = TextAlign.Center)
                    }
                }
                item {
                    val details = listOf(station.name.takeIf { track != null }.orEmpty(),
                        station.genres.firstOrNull().orEmpty(), station.location)
                        .filter(String::isNotBlank).joinToString(" · ")
                    if (details.isNotBlank()) {
                        Text(if (track == null) details else stringResource(R.string.radio_on_station, details),
                            color = colors.secondary, fontSize = 13.sp, textAlign = TextAlign.Center,
                            modifier = Modifier.padding(top = 8.dp))
                    }
                    if (error != null || playbackState == Player.STATE_ENDED) {
                        val failure = if (radioOffline(context)) R.string.radio_offline else R.string.radio_station_down
                        Text(stringResource(failure), color = colors.text, fontSize = 13.sp,
                            textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp))
                    }
                }
                item {
                    Row(
                        Modifier.fillMaxWidth().padding(top = 18.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                    ) {
                        val likeTarget = com.mochyy.mochymusic.ui.player.rememberLikeTarget()
                        androidx.compose.foundation.layout.Box(modifier = likeTarget.modifier) {
                            RadioPlayerAction(
                                R.string.radio_favorite,
                                if (favorite) R.drawable.favorite else R.drawable.favorite_border,
                                tint = if (favorite) colors.accent else colors.text,
                            ) {
                                likeTarget.like(favorite) { RadioStore.toggleFavorite(context, station) }
                            }
                        }
                        RadioPlayerAction(R.string.radio_sleep, R.drawable.sleep_timer,
                            tint = if (connection.service.sleepTimer.isActive) colors.accent else colors.text) { sleep = true }
                        RadioPlayerAction(R.string.radio_share, R.drawable.share, onClick = ::share)
                    }
                }
                item {
                    Row(
                        Modifier.padding(vertical = 18.dp), horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (track != null) RadioPill(stringResource(R.string.radio_search_song)) {
                            onCollapse()
                            navController.navigate("search/${Uri.encode(track.query)}")
                        }
                        val buttonFill = if (colors.text == Color.White && colors.accent.luminance() > 0.40f) colors.accent else colors.text
                        RadioIconButton(if (playing) R.drawable.pause else R.drawable.play,
                            if (playing) R.string.radio_pause else R.string.radio_play,
                            modifier = Modifier.size(68.dp).clip(CircleShape).background(buttonFill),
                            tint = if (buttonFill.luminance() > 0.40f) Color.Black else Color.White) {
                            if (error != null || playbackState == Player.STATE_ENDED) {
                                onCollapse()
                                navController.navigate("radio") { launchSingleTop = true }
                            } else {
                                connection.togglePlayPauseHere()
                            }
                        }
                    }
                }
                item {
                    RadioCard(Modifier.fillMaxWidth(), RoundedCornerShape(22.dp)) {
                        Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                            Text(stringResource(R.string.radio_track_history), fontSize = 12.sp,
                                fontWeight = FontWeight.Bold, color = colors.secondary)
                            if (history.isEmpty()) Text(stringResource(R.string.radio_history_empty), fontSize = 13.sp,
                                color = colors.secondary, modifier = Modifier.padding(top = 7.dp))
                            history.forEach { song ->
                                Row(Modifier.heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Text(clock.format(Date(song.playedAt)), color = colors.secondary, fontSize = 12.sp)
                                    Column(Modifier.weight(1f)) {
                                        Text(song.title, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 2,
                                            overflow = TextOverflow.Ellipsis)
                                        if (song.artist.isNotBlank()) Text(song.artist, fontSize = 12.sp, color = colors.secondary,
                                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    if (saving == song) SkeletonMark(modifier = Modifier.size(18.dp))
                                    else if (song in saved) Icon(painterResource(R.drawable.favorite),
                                        stringResource(R.string.radio_song_saved), Modifier.size(20.dp), tint = colors.accent)
                                    else Text(stringResource(R.string.radio_save_song), fontSize = 13.sp, fontWeight = FontWeight.Bold,
                                        modifier = Modifier.clip(CircleShape).clickable(enabled = saving == null) { save(song) }.padding(8.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
        if (sleep) SleepTimerSheet(allowEndOfSong = false, onDismiss = { sleep = false })
    }
}

@Composable
private fun RadioPlayerAction(label: Int, @DrawableRes icon: Int, tint: Color = LocalRadioColors.current.text, onClick: () -> Unit) {
    val colors = LocalRadioColors.current
    Column(
        Modifier.width(70.dp).clip(RoundedCornerShape(22.dp)).clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        RadioCard(Modifier.size(52.dp), CircleShape) {
            Icon(painterResource(icon), null, Modifier.align(Alignment.Center).size(20.dp), tint = tint)
        }
        Spacer(Modifier.height(6.dp))
        Text(stringResource(label), fontSize = 12.sp, color = colors.secondary, textAlign = TextAlign.Center)
    }
}
