// RecognizeResultScreen.kt: a recognized song (screens 3 and 4) in one scrolling list

package com.mochyy.mochymusic.ui.screens.recognize

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.LocalDatabase
import com.mochyy.mochymusic.LocalPlayerAwareWindowInsets
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.db.entities.RecognitionHistory
import com.mochyy.mochymusic.db.entities.SongEntity
import com.mochyy.mochymusic.playback.queues.YouTubeQueue
import com.mochyy.mochymusic.ui.menu.AddToPlaylistDialog
import com.mochyy.mochymusic.ui.screens.search.searchRoute
import com.mochyy.mochymusic.module.catalog.WatchEndpoint
import kotlinx.coroutines.flow.onEach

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

    RecognizePage {
        val song = item
        if (song == null) {
            if (loaded) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(stringResource(R.string.recognize_result_missing), color = palette.secondary, fontSize = 16.sp)
                }
            }
        } else {
            ResultList(navController, song, viewModel)
        }
        BackButton(onClick = { navController.popBackStack() }, modifier = Modifier.align(Alignment.TopStart))
    }
}

@Composable
private fun ResultList(navController: NavController, song: RecognitionHistory, viewModel: RecognizeViewModel) {
    val context = LocalContext.current
    val database = LocalDatabase.current
    val playerConnection = LocalPlayerConnection.current
    var addToPlaylist by remember { mutableStateOf(false) }
    val lyrics = remember(song.id) { viewModel.lyricsFor(song.id) }
    val cover = song.coverArtHqUrl ?: song.coverArtUrl
    val bottom = LocalPlayerAwareWindowInsets.current.asPaddingValues().calculateBottomPadding()
    val videoId = song.youtubeVideoId?.takeIf { it.isNotBlank() }

    fun open(url: String) {
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, url.toUri()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    if (addToPlaylist && videoId != null) {
        AddToPlaylistDialog(
            isVisible = true,
            onGetSong = {
                // a song already in the library is left as it is
                database.withTransaction { insert(SongEntity(id = videoId, title = song.title, thumbnailUrl = cover)) }
                listOf(videoId)
            },
            onDismiss = { addToPlaylist = false },
            topSongId = videoId,
            topSongArtworkUrl = cover,
        )
    }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = bottom + 32.dp),
    ) {
        item {
            Box(
                Modifier
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Peach.copy(alpha = 0.35f), Color.Transparent)))
                    .padding(top = 56.dp, bottom = 16.dp, start = 24.dp, end = 24.dp),
                contentAlignment = Alignment.Center,
            ) {
                AsyncImage(
                    model = cover,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .widthIn(max = 320.dp)
                        .fillMaxWidth()
                        .aspectRatio(1f)
                        .clip(RoundedCornerShape(24.dp))
                        .background(palette.tile),
                )
            }
        }
        item {
            Column(Modifier.padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    stringResource(R.string.recognize_found),
                    color = Peach,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(4.dp))
                Heading(song.title, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center, size = 28)
                Spacer(Modifier.height(4.dp))
                Text(song.artist, color = palette.secondary, fontSize = 18.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(20.dp))
                PillButton(
                    stringResource(R.string.recognize_play_in_app),
                    onClick = {
                        if (videoId != null) {
                            playerConnection?.playQueue(YouTubeQueue(WatchEndpoint(videoId = videoId)))
                        } else {
                            navController.navigate(searchRoute("${song.title} ${song.artist}"))
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    container = Color.White,
                    content = Color.Black,
                    icon = Icons.Rounded.PlayArrow,
                )
                Spacer(Modifier.height(16.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    val saved = stringResource(R.string.recognize_saved)
                    ActionItem(
                        icon = if (song.liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                        label = stringResource(R.string.recognize_save),
                        tint = if (song.liked) Peach else palette.primary,
                        state = if (song.liked) saved else null,
                        onClick = { viewModel.setLiked(song.id, !song.liked) },
                    )
                    if (videoId != null) {
                        ActionItem(Icons.Rounded.PlaylistAdd, stringResource(R.string.recognize_add_to_list), palette.primary) { addToPlaylist = true }
                    }
                    ActionItem(Icons.Rounded.Mic, stringResource(R.string.recognize_another), palette.primary) {
                        navController.navigate("recognize") { popUpTo("recognize/result/{id}") { inclusive = true } }
                    }
                }
            }
        }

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
                Heading(stringResource(R.string.recognize_lyrics), modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp), size = 20)
            }
            items(lyrics) { line ->
                Text(
                    line,
                    color = palette.primary,
                    fontSize = 16.sp,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 2.dp),
                )
            }
        }

        item {
            Column(Modifier.padding(horizontal = 24.dp, vertical = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                song.shazamUrl?.takeIf { it.isNotBlank() }?.let { url ->
                    PillButton(stringResource(R.string.recognize_open_shazam), { open(url) }, Modifier.fillMaxWidth(), filled = false, icon = Icons.AutoMirrored.Rounded.OpenInNew)
                }
                song.spotifyUrl?.takeIf { it.isNotBlank() }?.let { url ->
                    PillButton(stringResource(R.string.recognize_open_spotify), { open(url) }, Modifier.fillMaxWidth(), filled = false, icon = Icons.AutoMirrored.Rounded.OpenInNew)
                }
                song.appleMusicUrl?.takeIf { it.isNotBlank() }?.let { url ->
                    PillButton(stringResource(R.string.recognize_open_apple_music), { open(url) }, Modifier.fillMaxWidth(), filled = false, icon = Icons.AutoMirrored.Rounded.OpenInNew)
                }
                val shareLabel = stringResource(R.string.recognize_share)
                PillButton(
                    shareLabel,
                    onClick = {
                        val text = listOfNotNull(
                            context.getString(R.string.recognize_share_text, song.title, song.artist),
                            song.shazamUrl?.takeIf { it.isNotBlank() },
                        ).joinToString("\n")
                        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
                        runCatching { context.startActivity(Intent.createChooser(send, shareLabel).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    filled = false,
                    icon = Icons.Rounded.Share,
                )
            }
        }
    }
}

@Composable
private fun ActionItem(icon: ImageVector, label: String, tint: Color, state: String? = null, onClick: () -> Unit) {
    Column(
        Modifier
            .heightIn(min = 64.dp)
            .widthIn(min = 72.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { if (state != null) stateDescription = state }
            .padding(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(48.dp).background(palette.tile, CircleShape), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(24.dp))
        }
        Spacer(Modifier.height(4.dp))
        Text(label, color = palette.secondary, fontSize = 12.sp, textAlign = TextAlign.Center)
    }
}
