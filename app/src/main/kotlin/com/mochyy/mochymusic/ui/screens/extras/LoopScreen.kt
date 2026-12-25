package com.mochyy.mochymusic.ui.screens.extras

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.extras.LoopDriver
import com.mochyy.mochymusic.extras.SegmentLooper
import com.mochyy.mochymusic.extras.Segment
import com.mochyy.mochymusic.extras.SongParts
import kotlinx.coroutines.delay
import kotlin.math.cos
import kotlin.math.sin

private val StopChoices = listOf<Int?>(null, 2, 4, 8, 16)

@Composable
fun LoopScreen(navController: NavController) {
    val pc = LocalPlayerConnection.current
    val song = rememberCurrentSong()
    val read = rememberSongRead(song)
    ExtrasPage(
        title = stringResource(R.string.exp_loop_title),
        onBack = { navController.popBackStack() },
    ) {
        if (song == null || pc == null) {
            ExtrasHint(stringResource(R.string.extras_nothing_playing_hint))
            return@ExtrasPage
        }
        val duration = song.durationMs.coerceAtLeast(1L)
        val grid = read.grid
        val parts = remember(grid) { grid?.let { SongParts.split(it) } ?: emptyList() }
        val bars = remember(read.analysis, duration) { waveBars(read.analysis, duration) }

        var start by remember(song.id, grid) {
            val first = parts.maxByOrNull { it.energy }
            mutableFloatStateOf(first?.let { it.startMs.toFloat() / duration } ?: 0.3f)
        }
        var end by remember(song.id, grid) {
            val first = parts.maxByOrNull { it.energy }
            mutableFloatStateOf(first?.let { minOf(it.endMs, it.startMs + 30_000L).toFloat() / duration } ?: 0.5f)
        }
        var blend by remember { mutableStateOf(true) }
        var stopIndex by remember { mutableIntStateOf(0) }
        var running by remember { mutableStateOf(false) }
        var previewing by remember { mutableIntStateOf(0) }
        var looper by remember { mutableStateOf<SegmentLooper?>(null) }
        var lap by remember { mutableIntStateOf(1) }
        var leaving by remember { mutableStateOf(false) }
        var progress by remember { mutableFloatStateOf(0f) }
        val isPlaying by pc.isPlaying.collectAsState()

        val startMs = (start * duration).toLong()
        val endMs = (end * duration).toLong()

        fun snap() {
            if (grid == null || !grid.hasBars) return
            val s = grid.nearestBar(startMs)
            var e = grid.nearestBar(endMs)
            if (e <= s) e = grid.barAtOrAfter(s + 1).takeIf { it > s } ?: (s + 2_000L)
            start = s.toFloat() / duration
            end = (e.toFloat() / duration).coerceAtMost(1f)
        }

        // the loop: runs while the person is on this screen and has pressed Start, and puts the player back when it ends
        LaunchedEffect(running) {
            if (!running) return@LaunchedEffect
            val l = SegmentLooper(listOf(Segment(startMs, endMs)), loop = true, stopAfterLaps = StopChoices[stopIndex])
            looper = l
            lap = 1
            leaving = false
            try {
                LoopDriver(pc.player, l, blend = { blend }, onChange = { lap = l.lap }).run()
            } finally {
                running = false
                looper = null
            }
        }
        // a short listen to the join: the last seconds of the stretch, then its first seconds
        LaunchedEffect(previewing) {
            if (previewing == 0 || running) return@LaunchedEffect
            val tail = minOf(3_000L, (endMs - startMs) / 2)
            val plan = listOf(Segment(endMs - tail, endMs), Segment(startMs, startMs + tail))
            runCatching { LoopDriver(pc.player, SegmentLooper(plan, loop = false), blend = { blend }, onChange = {}).run() }
        }
        LaunchedEffect(running) {
            while (running) {
                val span = (endMs - startMs).coerceAtLeast(1L)
                progress = ((pc.player.currentPosition - startMs).toFloat() / span).coerceIn(0f, 1f)
                delay(100)
            }
        }

        if (running) {
            RunningLoop(
                song = song,
                lap = lap,
                partText = stringResource(
                    R.string.loop_running_sub,
                    parts.firstOrNull { kotlin.math.abs(it.startMs - startMs) < 1_500 && kotlin.math.abs(it.endMs - endMs) < 1_500 }
                        ?.let { partName(it.kind, it.number) }
                        ?: stringResource(R.string.loop_part_range, clock(startMs), clock(endMs)),
                    ((endMs - startMs) / 1000L).toInt(),
                ),
                progress = progress,
                playing = isPlaying,
                leaving = leaving,
                onPlayPause = { if (pc.player.isPlaying) pc.player.pause() else pc.player.play() },
                onContinue = { leaving = true; looper?.requestFinish() },
                onStop = { running = false },
            )
            return@ExtrasPage
        }

        Column(modifier = Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ExtrasCover(song.thumb, 56.dp)
                Column {
                    Text(song.title, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, maxLines = 1)
                    Text(song.artist, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                }
            }
            Spacer(Modifier.height(4.dp))
            WaveSelector(
                bars = bars,
                start = start,
                end = end,
                onChange = { s, e -> start = s; end = e },
                onChangeFinished = ::snap,
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(clock(startMs), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (grid != null && grid.hasBars) {
                    Text(
                        pluralStringResource(R.plurals.loop_bars, grid.barsBetween(startMs, endMs), grid.barsBetween(startMs, endMs)),
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Medium,
                    )
                }
                Text(clock(endMs), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            when {
                read.loading -> ExtrasHint(stringResource(R.string.extras_reading))
                grid == null || !grid.hasBars -> ExtrasHint(stringResource(R.string.extras_no_beats))
                else -> ExtrasHint(stringResource(R.string.loop_pick_hint))
            }
            if (parts.isNotEmpty()) {
                Text(stringResource(R.string.loop_parts_title), fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    parts.forEach { p ->
                        ExtrasChip(
                            text = partName(p.kind, p.number),
                            selected = kotlin.math.abs(p.startMs - startMs) < 1_500 && kotlin.math.abs(p.endMs - endMs) < 1_500,
                            onClick = {
                                start = p.startMs.toFloat() / duration
                                end = minOf(p.endMs, p.startMs + 40_000L).toFloat() / duration
                            },
                        )
                    }
                }
            }
            ExtrasRow(
                title = stringResource(R.string.loop_blend),
                subtitle = stringResource(R.string.loop_blend_sub),
            ) { Switch(checked = blend, onCheckedChange = { blend = it }) }
            ExtrasRow(
                title = stringResource(R.string.loop_stop_after),
                onClick = { stopIndex = (stopIndex + 1) % StopChoices.size },
            ) {
                val laps = StopChoices[stopIndex]
                Text(
                    if (laps == null) stringResource(R.string.loop_never) else pluralStringResource(R.plurals.loop_laps, laps, laps),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ExtrasButton(stringResource(R.string.loop_hear_join), { previewing++ }, Modifier.weight(1f), primary = false)
                ExtrasButton(stringResource(R.string.loop_start), { running = true }, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun RunningLoop(
    song: CurrentSong,
    lap: Int,
    partText: String,
    progress: Float,
    playing: Boolean,
    leaving: Boolean,
    onPlayPause: () -> Unit,
    onContinue: () -> Unit,
    onStop: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier = Modifier.padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Box(Modifier.size(280.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(280.dp)) {
                val ticks = 72
                val lit = (ticks * progress).toInt()
                val radius = size.minDimension / 2f
                for (i in 0 until ticks) {
                    val a = Math.toRadians(i * 360.0 / ticks - 90.0)
                    val from = Offset(center.x + (radius - 14.dp.toPx()) * cos(a).toFloat(), center.y + (radius - 14.dp.toPx()) * sin(a).toFloat())
                    val to = Offset(center.x + radius * cos(a).toFloat(), center.y + radius * sin(a).toFloat())
                    drawLine(
                        color = if (i <= lit) scheme.primary else scheme.onSurface.copy(alpha = 0.25f),
                        start = from,
                        end = to,
                        strokeWidth = 3.dp.toPx(),
                        cap = StrokeCap.Round,
                    )
                }
            }
            ExtrasCover(song.thumb, 220.dp, corner = 110.dp)
        }
        val likeConnection = LocalPlayerConnection.current
        val likeTarget = com.mochyy.mochymusic.ui.player.rememberLikeTarget()
        val liked = likeConnection?.currentSong?.collectAsState(null)?.value?.song?.liked == true
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(song.title, fontWeight = FontWeight.SemiBold, fontSize = 20.sp, maxLines = 1)
                Text(song.artist, fontSize = 14.sp, color = scheme.onSurfaceVariant, maxLines = 1)
            }
            if (likeConnection != null) {
                Box(
                    Modifier.size(44.dp).clip(CircleShape).then(likeTarget.modifier)
                        .clickable { likeTarget.like(liked, likeConnection::toggleLike) },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painterResource(if (liked) R.drawable.favorite else R.drawable.favorite_border),
                        contentDescription = null,
                        tint = if (liked) scheme.primary else scheme.onSurfaceVariant,
                    )
                }
            }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.loop_lap, lap), fontWeight = FontWeight.Bold, fontSize = 34.sp)
                Text(partText, fontSize = 13.sp, color = scheme.onSurfaceVariant)
            }
            Box(
                Modifier.size(64.dp).clip(CircleShape).background(scheme.primary).clickable(onClick = onPlayPause),
                contentAlignment = Alignment.Center,
            ) {
                Icon(painterResource(if (playing) R.drawable.pause else R.drawable.play), null, tint = scheme.onPrimary)
            }
        }
        ExtrasButton(stringResource(R.string.loop_continue), onContinue, Modifier.fillMaxWidth(), enabled = !leaving)
        Text(
            stringResource(if (leaving) R.string.loop_leaving else R.string.loop_continue_hint),
            fontSize = 12.sp,
            color = scheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        ExtrasButton(stringResource(R.string.loop_stop), onStop, Modifier.fillMaxWidth(), primary = false)
    }
}
