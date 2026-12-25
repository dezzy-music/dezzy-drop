package com.mochyy.mochymusic.ui.screens.extras

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import com.mochyy.mochymusic.LocalDatabase
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.db.entities.PlaylistEntity
import com.mochyy.mochymusic.db.entities.PlaylistSongMap
import com.mochyy.mochymusic.db.entities.Song
import com.mochyy.mochymusic.extensions.toMediaItem
import com.mochyy.mochymusic.extras.BlindMask
import com.mochyy.mochymusic.extras.BlindTasting
import com.mochyy.mochymusic.extras.Candidate
import com.mochyy.mochymusic.extras.Rating
import com.mochyy.mochymusic.playback.queues.ListQueue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** what the player had before the tasting took it over */
private class PlayerBefore(val items: List<androidx.media3.common.MediaItem>, val index: Int, val position: Long, val playing: Boolean)

/** a tasting: Loading until the library is read, then Rounds */
private sealed interface Tasting {
    data object Loading : Tasting
    data object NeedSongs : Tasting
    class Rounds(val songs: List<Song>) : Tasting
}

@Composable
fun BlindTastingScreen(navController: NavController) {
    val database = LocalDatabase.current
    val pc = LocalPlayerConnection.current
    val context = androidx.compose.ui.platform.LocalContext.current
    var round by remember { mutableIntStateOf(0) }
    var tasting by remember { mutableStateOf<Tasting>(Tasting.Loading) }
    var ratings by remember { mutableStateOf<List<Rating>>(emptyList()) }
    var stars by remember { mutableFloatStateOf(3f) }
    var saved by remember { mutableStateOf(false) }
    val neutral = stringResource(R.string.exp_blind_title)
    val holder = remember { arrayOfNulls<PlayerBefore>(1) }
    fun giveBack() {
        val b = holder[0]
        holder[0] = null
        BlindMask.off()
        if (pc == null || b == null) return
        if (b.items.isEmpty()) {
            pc.player.pause()
            pc.player.clearMediaItems()
        } else {
            pc.playQueue(ListQueue(title = null, items = b.items, startIndex = b.index.coerceAtLeast(0), position = b.position.coerceAtLeast(0L)))
            if (!b.playing) {
                kotlinx.coroutines.MainScope().launch {
                    kotlinx.coroutines.delay(700)
                    pc.player.pause()
                }
            }
        }
    }

    LaunchedEffect(round) {
        tasting = Tasting.Loading
        ratings = emptyList()
        saved = false
        stars = 3f
        val picked = withContext(Dispatchers.IO) {
            val all = database.allSongs().first().filter {
                (it.song.inLibrary != null || it.song.liked) && !it.song.isVideo && (it.song.duration <= 0 || it.song.duration >= 90)
            }
            if (all.size < 6) return@withContext null
            val chosen = BlindTasting.pick(all.map { Candidate(it.id, it.song.totalPlayTime) })
            val byId = all.associateBy { it.id }
            chosen.mapNotNull { byId[it.id] }
        }
        tasting = if (picked == null) Tasting.NeedSongs else Tasting.Rounds(picked)
    }

    val current = tasting
    val step = ratings.size
    // each new song starts a third of the way in, where a song is usually already itself
    LaunchedEffect(current, step) {
        if (current is Tasting.Rounds && step < current.songs.size && pc != null) {
            val song = current.songs[step]
            val position = if (song.song.duration > 0) song.song.duration * 1000L / 3 else 0L
            if (holder[0] == null) {
                // what was in the player before, to hand back when the tasting ends or the person leaves
                val p = pc.player
                holder[0] = PlayerBefore(
                    List(p.mediaItemCount) { p.getMediaItemAt(it) },
                    p.currentMediaItemIndex,
                    p.currentPosition,
                    p.playWhenReady,
                )
            }
            BlindMask.on(neutral)
            // the item carries a neutral title and no cover, so the notification and the lock screen do not give the song away
            val hidden = song.toMediaItem().let { item ->
                item.buildUpon().setMediaMetadata(
                    androidx.media3.common.MediaMetadata.Builder()
                        .setTitle(neutral)
                        .setDisplayTitle(neutral)
                        .setMediaType(androidx.media3.common.MediaMetadata.MEDIA_TYPE_MUSIC)
                        .setIsBrowsable(false)
                        .setIsPlayable(true)
                        .build(),
                ).build()
            }
            pc.playQueue(ListQueue(title = null, items = listOf(hidden), position = position))
        }
    }
    // when the songs are over, the player goes back to what it had; leaving the screen does the same
    LaunchedEffect(current, step) {
        if (current is Tasting.Rounds && step >= current.songs.size) giveBack()
    }
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { giveBack() } }

    ExtrasPage(title = stringResource(R.string.exp_blind_title), onBack = { navController.popBackStack() }) {
        when (current) {
            Tasting.Loading -> Unit
            Tasting.NeedSongs -> ExtrasHint(stringResource(R.string.blind_need_songs))
            is Tasting.Rounds -> {
                val total = current.songs.size
                if (step < total) {
                    val song = current.songs[step]
                    fun record(known: Boolean) {
                        ratings = ratings + Rating(song.id, song.song.totalPlayTime, stars.roundToInt(), known)
                        stars = 3f
                    }
                    Column(
                        Modifier.fillMaxSize().padding(horizontal = 24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Text(stringResource(R.string.blind_step, step + 1, total), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        GiftBox(Modifier.size(220.dp))
                        Text(stringResource(R.string.blind_how_much), fontSize = 24.sp, fontWeight = FontWeight.Bold)
                        Text(stringResource(R.string.blind_stars, stars.roundToInt()), fontSize = 28.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                        Slider(value = stars, onValueChange = { stars = it }, valueRange = 1f..5f, steps = 3)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(stringResource(R.string.blind_not_for_me), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(stringResource(R.string.blind_love), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            ExtrasButton(stringResource(R.string.blind_i_know), { record(true) }, Modifier.weight(1f), primary = false)
                            ExtrasButton(
                                stringResource(if (step == total - 1) R.string.blind_finish else R.string.blind_next),
                                { record(false) },
                                Modifier.weight(1f),
                            )
                        }
                        ExtrasHint(stringResource(R.string.blind_volume_note))
                    }
                } else {
                    val byId = remember(current) { current.songs.associateBy { it.id } }
                    val result = remember(ratings) { BlindTasting.result(ratings) }
                    Column(Modifier.fillMaxSize().padding(horizontal = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (!result.enough) {
                            ExtrasHint(stringResource(R.string.blind_not_enough))
                        } else {
                            val favorite = byId[result.favoriteId]
                            Text(
                                if (result.surprise) stringResource(R.string.blind_surprise_title, favorite?.song?.title.orEmpty())
                                else stringResource(R.string.blind_match_title),
                                fontSize = 28.sp,
                                fontWeight = FontWeight.Bold,
                                lineHeight = 32.sp,
                            )
                            Text(
                                if (result.surprise) stringResource(R.string.blind_surprise_body)
                                else stringResource(R.string.blind_match_body, favorite?.song?.title.orEmpty()),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(stringResource(R.string.blind_most_played), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(stringResource(R.string.blind_blind), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            CrossingLines(
                                leftIds = result.byPlays,
                                rightIds = result.byBlind,
                                thumbs = result.byPlays.associateWith { byId[it]?.song?.thumbnailUrl },
                                favoriteId = result.favoriteId,
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            if (result.enough) {
                                ExtrasButton(
                                    stringResource(if (saved) R.string.blind_saved else R.string.blind_save_favs),
                                    {
                                        val playlist = PlaylistEntity(
                                            name = context.getString(R.string.blind_playlist_name),
                                            bookmarkedAt = java.time.LocalDateTime.now(),
                                            isEditable = true,
                                            isLocal = true,
                                        )
                                        val ids = result.byBlind.take(3)
                                        database.transaction {
                                            insert(playlist)
                                            ids.forEachIndexed { i, id -> insert(PlaylistSongMap(songId = id, playlistId = playlist.id, position = i)) }
                                        }
                                        saved = true
                                    },
                                    Modifier.weight(1f),
                                    enabled = !saved,
                                )
                            }
                            ExtrasButton(stringResource(R.string.blind_another), { round++ }, Modifier.weight(1f), primary = false)
                        }
                    }
                }
            }
        }
    }
}

/** two columns of covers and a curve for each song from where it is by plays to where it is blind; the blind favorite is drawn in the accent */
@Composable
private fun CrossingLines(leftIds: List<String>, rightIds: List<String>, thumbs: Map<String, String?>, favoriteId: String?) {
    val accent = MaterialTheme.colorScheme.primary
    val muted = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f)
    val item = 44.dp
    val gap = 12.dp
    val rows = leftIds.size
    Box(Modifier.fillMaxWidth().height((item + gap) * rows)) {
        Canvas(Modifier.fillMaxSize()) {
            val step = (item + gap).toPx()
            val x1 = item.toPx() + 6.dp.toPx()
            val x2 = size.width - item.toPx() - 6.dp.toPx()
            leftIds.forEachIndexed { i, id ->
                val j = rightIds.indexOf(id)
                if (j < 0) return@forEachIndexed
                val y1 = i * step + item.toPx() / 2
                val y2 = j * step + item.toPx() / 2
                val path = Path().apply {
                    moveTo(x1, y1)
                    cubicTo((x1 + x2) / 2, y1, (x1 + x2) / 2, y2, x2, y2)
                }
                drawPath(path, if (id == favoriteId) accent else muted, style = Stroke(width = if (id == favoriteId) 3.dp.toPx() else 1.5.dp.toPx()))
            }
        }
        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.SpaceBetween) {
            Column(verticalArrangement = Arrangement.spacedBy(gap)) { leftIds.forEach { ExtrasCover(thumbs[it], item, corner = 8.dp) } }
            Column(verticalArrangement = Arrangement.spacedBy(gap)) { rightIds.forEach { ExtrasCover(thumbs[it], item, corner = 8.dp) } }
        }
    }
}

/** the wrapped song: kraft paper, a ribbon and a bow, the colors of the sketch */
@Composable
private fun GiftBox(modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val paper = Color(0xFFC9A26B)
        val ribbon = Color(0xFFF3E6C8)
        drawRoundRect(paper, cornerRadius = CornerRadius(16.dp.toPx()))
        drawRect(ribbon, Offset(size.width * 0.46f, 0f), Size(size.width * 0.08f, size.height))
        drawRect(ribbon, Offset(0f, size.height * 0.46f), Size(size.width, size.height * 0.08f))
        drawCircle(ribbon, size.width * 0.09f, Offset(size.width * 0.41f, size.height * 0.42f))
        drawCircle(ribbon, size.width * 0.09f, Offset(size.width * 0.59f, size.height * 0.42f))
        drawCircle(Color(0xFFE2D2AE), size.width * 0.05f, center)
    }
}
