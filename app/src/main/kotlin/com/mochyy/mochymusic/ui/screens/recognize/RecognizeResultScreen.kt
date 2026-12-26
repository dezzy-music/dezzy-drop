// RecognizeResultScreen.kt: a recognized song (screens 3 and 4) in one scrolling list

package com.mochyy.mochymusic.ui.screens.recognize

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.mochyy.mochymusic.LocalDatabase
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.ui.player.share.item.ItemShare
import com.mochyy.mochymusic.ui.player.share.item.ShareItem
import com.mochyy.mochymusic.ui.player.share.item.ShareKind
import com.mochyy.mochymusic.db.entities.RecognitionHistory
import com.mochyy.mochymusic.lyrics.LyricsEntry
import com.mochyy.mochymusic.lyrics.LyricsUtils
import com.mochyy.mochymusic.models.MediaMetadata
import com.mochyy.mochymusic.module.catalog.WatchEndpoint
import com.mochyy.mochymusic.playback.queues.MomentQueue
import com.mochyy.mochymusic.playback.queues.YouTubeQueue
import com.mochyy.mochymusic.ui.component.LookDropdownMenu
import com.mochyy.mochymusic.ui.component.viaje.Viaje3dState
import com.mochyy.mochymusic.ui.component.viaje.ViajeBone
import com.mochyy.mochymusic.ui.component.viaje.ViajePill
import com.mochyy.mochymusic.ui.component.viaje.ViajeRound
import com.mochyy.mochymusic.ui.component.viaje.ViajeShade
import com.mochyy.mochymusic.ui.component.viaje.ViajeText
import com.mochyy.mochymusic.ui.component.viaje.ViajeTitle
import com.mochyy.mochymusic.ui.component.viaje.rememberViaje3d
import com.mochyy.mochymusic.ui.component.viaje.viajeShade
import com.mochyy.mochymusic.ui.menu.AddToPlaylistDialog
import com.mochyy.mochymusic.ui.screens.search.searchRoute
import com.mochyy.mochymusic.ui.screens.songdna.dnaBottomPadding
import com.mochyy.mochymusic.utils.makeTimeString
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch

@Composable
fun RecognizeResultScreen(
    navController: NavController,
    id: Long,
    viewModel: RecognizeViewModel = hiltViewModel(),
) {
    var loaded by remember { mutableStateOf(false) }
    val item by remember(id) { viewModel.item(id).onEach { loaded = true } }.collectAsStateWithLifecycle(initialValue = null)
    // leaving the result clears it from the shared state, so the next visit to Recognize starts clean
    DisposableEffect(Unit) { onDispose { viewModel.dismiss() } }

    val song = item
    if (song != null) {
        ResultStage(navController, song, viewModel)
        return
    }
    RecognizePage {
        if (loaded) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(stringResource(R.string.recognize_result_missing), color = palette.secondary, fontSize = 16.sp)
            }
        } else {
            Column(Modifier.align(Alignment.BottomStart).padding(start = 20.dp, bottom = dnaBottomPadding() + 120.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                ViajeBone(Modifier.size(width = 220.dp, height = 40.dp))
                ViajeBone(Modifier.size(width = 140.dp, height = 18.dp))
            }
        }
        BackButton(onClick = { navController.popBackStack() }, modifier = Modifier.align(Alignment.TopStart))
    }
}

/** The song found over its 3D drawing; scrolling up shows everything else known about it, and [LyricsStage] takes its place for the lyrics. */
@Composable
private fun ResultStage(navController: NavController, entry: RecognitionHistory, viewModel: RecognizeViewModel) {
    val context = LocalContext.current
    val playerConnection = LocalPlayerConnection.current
    val scope = rememberCoroutineScope()
    val database = LocalDatabase.current
    val list = rememberLazyListState()
    val viaje = rememberViaje3d()
    val found = remember(entry.id) { viewModel.foundFor(entry.id) }
    val moment = found?.moment
    val song by produceState<MediaMetadata?>(null, entry.id) { value = viewModel.songOf(entry) }
    val cover = entry.coverArtHqUrl ?: entry.coverArtUrl
    var showLyrics by rememberSaveable { mutableStateOf(false) }
    var addToPlaylist by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    val shareLabel = stringResource(R.string.recognize_share)
    val another: () -> Unit = { navController.navigate("recognize") { popUpTo("recognize/result/{id}") { inclusive = true } } }
    val share: () -> Unit = {
        val text = listOfNotNull(
            context.getString(R.string.recognize_share_text, entry.title, entry.artist),
            entry.shazamUrl?.takeIf { it.isNotBlank() },
        ).joinToString("\n")
        ItemShare.open(
            ShareItem(
                kind = ShareKind.RECOGNIZED,
                title = entry.title,
                subtitle = entry.artist,
                imageUrl = cover,
                open = mapOf("q" to "${entry.title} ${entry.artist}".trim().take(150)),
                text = text,
            ),
        )
    }

    // where the song outside goes, once a second, until it would have ended
    val outside by produceState<Long?>(null, moment, song?.duration) {
        val lengthMs = song?.duration?.takeIf { it > 0 }?.let { it * 1000L } ?: LongestSongMs
        while (moment != null) {
            value = moment.nowMs().takeIf { it < lengthMs }
            if (value == null) break
            delay(500)
        }
    }

    fun play(then: () -> Unit = {}) {
        scope.launch {
            val playing = song ?: viewModel.songOf(entry)
            if (playing == null) {
                navController.navigate(searchRoute("${entry.title} ${entry.artist}"))
                return@launch
            }
            // it goes on where the one outside goes, the time it takes to load included
            val queue = if (moment != null && outside != null) MomentQueue(playing) { moment.nowMs() }
            else YouTubeQueue(WatchEndpoint(videoId = playing.id), playing)
            playerConnection?.playQueue(queue)
            then()
        }
    }

    val toSave = song
    if (addToPlaylist && toSave != null) {
        AddToPlaylistDialog(
            isVisible = true,
            onGetSong = {
                // a song already in the library is left as it is
                database.withTransaction { insert(toSave) }
                listOf(toSave.id)
            },
            onDismiss = { addToPlaylist = false },
            topSongId = toSave.id,
            topSongArtworkUrl = cover,
        )
    }

    cover?.let { viaje.covers["r${entry.id}"] = it }
    val id = "r${entry.id}"
    val scene = if (showLyrics) "va('letra',{id:'$id',on:true})" else "va('hallada',{id:'$id'})"
    BackHandler(showLyrics) { showLyrics = false }
    // the glass only while the song is in place: further down the details pass under the bars instead
    val resting by remember { derivedStateOf { list.firstVisibleItemIndex == 0 && list.firstVisibleItemScrollOffset < 8 } }
    RecognizeStage(viaje, scene, cover = id.takeIf { cover != null }, icon = R.drawable.graphic_eq, glass = showLyrics || resting, toEdge = !showLyrics) {
        if (showLyrics) {
            LyricsStage(entry, song, outside, viaje, viewModel, onClose = { showLyrics = false }, onShare = share, onPlay = { play() })
            return@RecognizeStage
        }
        LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = dnaBottomPadding())) {
            item(key = "found") {
                // a little of what follows peeks out, so it's seen that there is more
                Box(Modifier.fillParentMaxHeight(0.95f).fillMaxWidth()) {
                    ViajeShade(420.dp, Modifier.align(Alignment.BottomCenter), below = dnaBottomPadding() + 40.dp, soft = resting && com.mochyy.mochymusic.ui.component.viaje.viajeGlass(viaje))
                    Column(
                        Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        val seconds = found?.seconds ?: 0
                        ViajeText(
                            if (seconds > 0) pluralStringResource(R.plurals.recon_found_in, seconds, seconds) else stringResource(R.string.recognize_found),
                            size = 14,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            ViajeTitle(entry.title, Modifier.weight(1f), size = 46)
                            ViajeRound(
                                if (entry.liked) R.drawable.favorite else R.drawable.favorite_border,
                                stringResource(if (entry.liked) R.string.recognize_saved else R.string.recognize_save),
                                { viewModel.setLiked(entry.id, !entry.liked) },
                            )
                        }
                        ViajeText(entry.artist, size = 18, maxLines = 2)
                        ViajePill(
                            outside?.let { stringResource(R.string.recon_go_on_from, makeTimeString(it)) } ?: stringResource(R.string.recognize_play_in_app),
                            { play() },
                            Modifier.fillMaxWidth(),
                            R.drawable.play,
                            main = true,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ViajePill(stringResource(R.string.recognize_lyrics), { showLyrics = true }, Modifier.weight(1f), R.drawable.lyrics)
                            ViajePill(stringResource(R.string.recon_to_dj), { play { navController.navigate("dj") } }, Modifier.weight(1f), R.drawable.graphic_eq)
                            ViajePill(stringResource(R.string.recognize_save), { addToPlaylist = true }, Modifier.weight(1f), R.drawable.add, enabled = song != null)
                        }
                    }
                }
            }
            details(entry, viewModel.lyricsFor(entry.id), another, share)
        }
        StageTop({ navController.popBackStack() }) {
            Box {
                ViajeRound(R.drawable.more_vert, stringResource(R.string.recognize_more_options), { menu = true }, size = 48.dp)
                LookDropdownMenu(menu, { menu = false }, defaultContainerColor = palette.menuSurface) {
                    StageMenuItem(stringResource(R.string.recognize_another)) { menu = false; another() }
                    StageMenuItem(shareLabel) { menu = false; share() }
                    StageMenuItem(stringResource(R.string.recon_about_song)) { menu = false; scope.launch { list.animateScrollToItem(1) } }
                }
            }
        }
    }
}

// a song whose length isn't known is taken to have ended after this
private const val LongestSongMs = 6 * 60_000L

/** The lyrics in time with the song: with the one playing in the app, or else with the one outside. */
@Composable
private fun BoxScope.LyricsStage(
    entry: RecognitionHistory,
    song: MediaMetadata?,
    outside: Long?,
    viaje: Viaje3dState,
    viewModel: RecognizeViewModel,
    onClose: () -> Unit,
    onShare: () -> Unit,
    onPlay: () -> Unit,
) {
    val connection = LocalPlayerConnection.current
    val plain = remember(entry.id) { viewModel.lyricsFor(entry.id).orEmpty() }
    val lines by produceState<List<LyricsEntry>?>(null, song) { if (song != null) value = viewModel.linesOf(song) }
    val now by produceState<Long?>(null, outside, song, connection) {
        while (true) {
            value = if (song != null && connection?.mediaMetadata?.value?.id == song.id) connection.player.currentPosition else outside
            delay(250)
        }
    }
    val lengthMs = song?.duration?.takeIf { it > 0 }?.let { it * 1000L }
    val fraction = now?.let { at -> lengthMs?.let { (at.toFloat() / it).coerceIn(0f, 1f) } } ?: 0f
    val step = (fraction * 400).toInt()
    LaunchedEffect(step, viaje.phase) { viaje.call("p(${step / 400f})") }

    val timed = lines?.takeIf { all -> all.any { it.time > 0 } }
    val at = now
    StageBottom(shade = 520.dp, soft = com.mochyy.mochymusic.ui.component.viaje.viajeGlass(viaje)) {
        val loaded = lines
        when {
            loaded == null && plain.isEmpty() -> repeat(3) { ViajeBone(Modifier.fillMaxWidth(if (it == 1) 0.85f else 0.6f).height(26.dp)) }
            timed != null && at != null -> {
                val current = LyricsUtils.findCurrentLineIndex(timed, at)
                for (i in current - 1..current + 1) {
                    ViajeText(
                        timed.getOrNull(i)?.text.orEmpty(),
                        size = if (i == current) 28 else 20,
                        color = palette.primary.copy(alpha = if (i == current) 1f else 0.45f),
                        maxLines = 3,
                    )
                }
            }
            else -> {
                // no times to follow, or nothing sounding: the whole lyrics to read
                val text = loaded?.map { it.text }?.filter { it.isNotBlank() }.orEmpty().ifEmpty { plain }
                if (text.isEmpty()) ViajeText(stringResource(R.string.recon_no_lyrics), size = 20, maxLines = 4)
                else LazyColumn(Modifier.fillMaxWidth().heightIn(max = 220.dp)) { items(text) { ViajeText(it, Modifier.padding(vertical = 3.dp), size = 18, color = palette.primary, maxLines = 6) } }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            SongCover(entry.coverArtHqUrl ?: entry.coverArtUrl)
            Column(Modifier.weight(1f)) {
                ViajeText(entry.title, color = palette.primary, maxLines = 1)
                ViajeText(entry.artist, size = 14, maxLines = 1)
            }
            if (at != null) ViajeText(listOfNotNull(makeTimeString(at), lengthMs?.let { makeTimeString(it) }).joinToString(" / "), size = 14, maxLines = 1)
        }
        ViajePill(stringResource(R.string.recon_go_on), onPlay, Modifier.fillMaxWidth(), R.drawable.play, main = true)
    }
    StageTop(onClose, R.drawable.expand_more) { ViajeRound(R.drawable.share, stringResource(R.string.recognize_share), onShare, size = 48.dp) }
}

/** What the song is and where else it can be opened, under the drawing. */
private fun LazyListScope.details(song: RecognitionHistory, lyrics: List<String>?, onAnother: () -> Unit, onShare: () -> Unit) {
    val facts = listOfNotNull(
        song.album?.takeIf { it.isNotBlank() }?.let { R.string.recognize_album to it },
        song.releaseDate?.takeIf { it.isNotBlank() }?.let { R.string.recognize_released to it },
        song.label?.takeIf { it.isNotBlank() }?.let { R.string.recognize_label to it },
        song.genre?.takeIf { it.isNotBlank() }?.let { R.string.recognize_genre to it },
    )
    if (facts.isNotEmpty()) {
        item {
            Column(
                Modifier
                    .background(viajeShade())
                    .padding(horizontal = 24.dp, vertical = 20.dp)
                    .fillMaxWidth()
                    .background(palette.tile, RoundedCornerShape(20.dp))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                facts.forEach { (label, value) ->
                    Column {
                        Text(stringResource(label), color = palette.secondary, fontSize = 12.sp)
                        Text(value, color = palette.primary, fontSize = 16.sp)
                    }
                }
            }
        }
    }

    if (lyrics != null) {
        item {
            Heading(stringResource(R.string.recognize_lyrics), modifier = Modifier.fillMaxWidth().background(viajeShade()).padding(horizontal = 24.dp, vertical = 8.dp), size = 20)
        }
        items(lyrics) { line ->
            Text(
                line,
                color = palette.primary,
                fontSize = 16.sp,
                modifier = Modifier.fillMaxWidth().background(viajeShade()).padding(horizontal = 24.dp, vertical = 2.dp),
            )
        }
    }

    item {
        val context = LocalContext.current
        fun open(url: String) {
            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, url.toUri()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }
        Column(Modifier.fillMaxWidth().background(viajeShade()).padding(horizontal = 24.dp, vertical = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            song.shazamUrl?.takeIf { it.isNotBlank() }?.let { url ->
                PillButton(stringResource(R.string.recognize_open_shazam), { open(url) }, Modifier.fillMaxWidth(), filled = false, icon = Icons.AutoMirrored.Rounded.OpenInNew)
            }
            song.spotifyUrl?.takeIf { it.isNotBlank() }?.let { url ->
                PillButton(stringResource(R.string.recognize_open_spotify), { open(url) }, Modifier.fillMaxWidth(), filled = false, icon = Icons.AutoMirrored.Rounded.OpenInNew)
            }
            song.appleMusicUrl?.takeIf { it.isNotBlank() }?.let { url ->
                PillButton(stringResource(R.string.recognize_open_apple_music), { open(url) }, Modifier.fillMaxWidth(), filled = false, icon = Icons.AutoMirrored.Rounded.OpenInNew)
            }
            PillButton(stringResource(R.string.recognize_another), onAnother, Modifier.fillMaxWidth(), filled = false, icon = Icons.Rounded.Mic)
            PillButton(stringResource(R.string.recognize_share), onShare, Modifier.fillMaxWidth(), filled = false, icon = Icons.Rounded.Share)
        }
    }
}
