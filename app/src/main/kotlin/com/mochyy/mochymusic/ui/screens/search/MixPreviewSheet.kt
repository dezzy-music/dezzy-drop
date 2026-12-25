// MixPreviewSheet.kt
// Encargo 72, part D: tapping an official YouTube Music mix (Supermix, Mix 1-6...) opens this bottom sheet first,
// with the first songs, and from here the mix plays or its full page opens.

package com.mochyy.mochymusic.ui.screens.search

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.LocalDatabase
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.backend.CatalogBackend
import com.mochyy.mochymusic.module.catalog.PlaylistItem
import com.mochyy.mochymusic.module.catalog.SongItem
import com.mochyy.mochymusic.module.catalog.WatchEndpoint
import com.mochyy.mochymusic.playback.queues.YouTubePlaylistQueue
import com.mochyy.mochymusic.playback.queues.YouTubeQueue
import com.mochyy.mochymusic.ui.menu.toggleSavedPlaylist
import com.mochyy.mochymusic.ui.theme.CircleShape
import com.mochyy.mochymusic.ui.theme.RoundedCornerShape
import com.mochyy.mochymusic.utils.makeTimeString
import kotlinx.coroutines.CancellationException

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MixPreviewSheet(mix: PlaylistItem, navController: NavController, onDismiss: () -> Unit) {
    val isFirma = rememberIsFirma()
    val scheme = MaterialTheme.colorScheme
    val sheetBg = if (isFirma) scheme.surface else com.mochyy.mochymusic.ui.theme.AppThemeState.palette.page
    val sheetInk = if (isFirma) scheme.onSurface else SearchColors.Primary
    val sheetSubInk = if (isFirma) scheme.onSurfaceVariant else SearchColors.Secondary
    val sheetTile = if (isFirma) scheme.secondaryContainer else SearchColors.Tile
    val sheetTileInk = if (isFirma) scheme.onSecondaryContainer else SearchColors.Primary
    val sheetAccent = if (isFirma) scheme.primary else SearchColors.Primary
    val sheetOnAccent = if (isFirma) scheme.onPrimary else com.mochyy.mochymusic.ui.theme.AppThemeState.palette.page
    val sheetOutline = if (isFirma) scheme.outline else SearchColors.Divider
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val database = LocalDatabase.current
    val player = LocalPlayerConnection.current

    var loading by remember(mix.id) { mutableStateOf(true) }
    var failed by remember(mix.id) { mutableStateOf(false) }
    var songs by remember(mix.id) { mutableStateOf<List<SongItem>>(emptyList()) }
    var continuation by remember(mix.id) { mutableStateOf<String?>(null) }
    var loadedPlaylist by remember(mix.id) { mutableStateOf<PlaylistItem?>(null) }
    val dbPlaylist by database.playlistByBrowseId(mix.id).collectAsState(initial = null)

    // the mix loads only now that its sheet is open; a failure shows inside the sheet
    LaunchedEffect(mix.id) {
        loading = true
        failed = false
        try {
            CatalogBackend.playlist(mix.id)
                .onSuccess { page ->
                    songs = page.songs
                    continuation = page.songsContinuation
                    loadedPlaylist = page.playlist
                }
                .onFailure { failed = true }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            failed = true
        }
        loading = false
    }

    val playAll: (Boolean) -> Unit = { shuffle ->
        val connection = player
        if (connection != null) {
            if (songs.isNotEmpty()) {
                connection.playQueue(
                    YouTubePlaylistQueue(
                        playlistId = mix.id,
                        playlistTitle = mix.title,
                        initialSongs = if (shuffle) songs.shuffled() else songs,
                        initialContinuation = continuation,
                    ),
                )
            } else {
                val endpoint = (if (shuffle) mix.shuffleEndpoint else null)
                    ?: mix.playEndpoint ?: mix.radioEndpoint ?: WatchEndpoint(playlistId = mix.id)
                connection.playQueue(YouTubeQueue(endpoint))
            }
            onDismiss()
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = sheetBg,
        contentColor = sheetInk,
    ) {
        com.mochyy.mochymusic.ui.player.LikeBurstHost {
        Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding()) {
            // the official cover, blurred, behind the sharp one
            Box(Modifier.fillMaxWidth()) {
                Box(Modifier.matchParentSize()) {
                    AsyncImage(
                        model = mix.thumbnail,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.matchParentSize().blur(40.dp),
                    )
                    Box(
                        Modifier.matchParentSize().background(
                            Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.25f), sheetBg)),
                        ),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 20.dp),
                    verticalAlignment = Alignment.Bottom,
                ) {
                    AsyncImage(
                        model = mix.thumbnail,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(128.dp).clip(RoundedCornerShape(24.dp)).background(sheetTile),
                    )
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.usearch_mix_kind),
                            fontSize = 12.sp,
                            color = Color.White.copy(alpha = 0.85f),
                        )
                        Text(
                            text = mix.title,
                            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Normal),
                            color = Color.White,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val count = mix.songCountText ?: songs.takeIf { it.isNotEmpty() }?.let { stringResource(R.string.usearch_mix_songs, it.size) }
                        if (count != null) {
                            Text(text = count, fontSize = 12.sp, color = Color.White.copy(alpha = 0.8f))
                        }
                        if (songs.isNotEmpty()) {
                            Spacer(Modifier.height(8.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                songs.distinctBy { it.thumbnail }.take(4).forEachIndexed { i, song ->
                                    AsyncImage(
                                        model = song.thumbnail,
                                        contentDescription = null,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .offset(x = (-6 * i).dp)
                                            .size(24.dp)
                                            .clip(CircleShape)
                                            .border(1.5.dp, sheetBg, CircleShape)
                                            .background(sheetTile),
                                    )
                                }
                                Spacer(Modifier.width(2.dp))
                                Text(
                                    text = songs.flatMap { it.artists }.map { it.name }.distinct().take(3).joinToString(", "),
                                    fontSize = 12.sp,
                                    color = Color.White.copy(alpha = 0.85f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }

            // play, shuffle, save
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .height(56.dp)
                        .clip(CircleShape)
                        .background(sheetAccent)
                        .clickable { playAll(false) },
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(painterResource(R.drawable.play), null, tint = sheetOnAccent, modifier = Modifier.size(24.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.usearch_mix_play), color = sheetOnAccent, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                }
                SheetRoundButton(R.drawable.shuffle, stringResource(R.string.usearch_mix_shuffle), sheetTile, sheetTileInk) {
                    playAll(true)
                }
                val saved = dbPlaylist?.playlist?.bookmarkedAt != null
                val saveLikeTarget = com.mochyy.mochymusic.ui.player.rememberLikeTarget()
                Box(modifier = saveLikeTarget.modifier) {
                    SheetRoundButton(
                        icon = if (saved) R.drawable.favorite else R.drawable.favorite_border,
                        description = stringResource(if (saved) R.string.usearch_mix_saved else R.string.usearch_mix_save),
                        container = sheetTile,
                        content = if (saved) Color(0xFFFF4F7B) else sheetTileInk,
                    ) {
                        saveLikeTarget.like(saved) {
                            database.toggleSavedPlaylist(loadedPlaylist ?: mix, dbPlaylist, songs, scope)
                        }
                    }
                }
            }

            Text(
                text = stringResource(R.string.usearch_mix_first),
                fontSize = 12.sp,
                color = sheetSubInk,
                modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 6.dp),
            )
            when {
                loading -> Box(Modifier.fillMaxWidth().height(120.dp), contentAlignment = Alignment.Center) { SearchLoadingDots() }
                failed -> Text(
                    text = stringResource(R.string.usearch_mix_error),
                    color = scheme.error,
                    fontSize = 13.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(24.dp),
                )
                else -> songs.take(5).forEachIndexed { index, song ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                player?.playQueue(
                                    YouTubePlaylistQueue(
                                        playlistId = mix.id,
                                        playlistTitle = mix.title,
                                        initialSongs = songs,
                                        initialContinuation = continuation,
                                        startIndex = index,
                                    ),
                                )
                                onDismiss()
                            }
                            .padding(horizontal = 20.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        AsyncImage(
                            model = song.thumbnail,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(52.dp).clip(RoundedCornerShape(12.dp)).background(sheetTile),
                        )
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = song.title,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = song.artists.joinToString { it.name },
                                fontSize = 12.sp,
                                color = sheetSubInk,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        song.duration?.let {
                            Text(text = makeTimeString(it * 1000L), fontSize = 12.sp, color = sheetSubInk)
                        }
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 14.dp)
                    .height(52.dp)
                    .clip(CircleShape)
                    .border(BorderStroke(1.dp, sheetOutline), CircleShape)
                    .clickable {
                        navController.navigate("online_playlist/${mix.id}")
                        onDismiss()
                    },
                contentAlignment = Alignment.Center,
            ) {
                Text(stringResource(R.string.usearch_mix_full), color = sheetAccent, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            }
        }
        }
    }
}

@Composable
private fun SheetRoundButton(icon: Int, description: String, container: Color, content: Color, onClick: () -> Unit) {
    Box(
        modifier = Modifier.size(56.dp).clip(CircleShape).background(container).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(icon), description, tint = content, modifier = Modifier.size(24.dp))
    }
}
