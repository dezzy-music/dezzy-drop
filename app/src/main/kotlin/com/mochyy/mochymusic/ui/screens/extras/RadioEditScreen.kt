package com.mochyy.mochymusic.ui.screens.extras

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.extras.ExtrasStore
import com.mochyy.mochymusic.extras.LoopDriver
import com.mochyy.mochymusic.extras.RadioEdit
import com.mochyy.mochymusic.extras.Segment
import com.mochyy.mochymusic.extras.SegmentLooper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun RadioEditScreen(navController: NavController) {
    val pc = LocalPlayerConnection.current
    val context = LocalContext.current
    val song = rememberCurrentSong()
    val read = rememberSongRead(song)
    val scope = rememberCoroutineScope()
    ExtrasPage(title = stringResource(R.string.exp_radio_edit_title), onBack = { navController.popBackStack() }) {
        if (song == null || pc == null) {
            ExtrasHint(stringResource(R.string.extras_nothing_playing_hint))
            return@ExtrasPage
        }
        val grid = read.grid
        if (grid == null) {
            ExtrasHint(stringResource(if (read.loading) R.string.extras_reading else R.string.extras_no_beats))
            return@ExtrasPage
        }
        val auto = remember(grid) { RadioEdit.auto(grid) }
        var pieces by remember(grid) { mutableStateOf(auto) }
        var saved by remember(grid) { mutableStateOf(false) }
        // 0 nothing playing from here, 1 the whole edit, 2 only the joins
        var mode by remember { mutableIntStateOf(0) }
        var round by remember { mutableIntStateOf(0) }

        LaunchedEffect(song.id, grid) {
            val cuts = withContext(Dispatchers.IO) { ExtrasStore(context).radioEdit(song.id) }
            if (cuts != null) pieces = RadioEdit.withCuts(auto, cuts)
        }
        LaunchedEffect(mode, round) {
            if (mode == 0) return@LaunchedEffect
            val kept = RadioEdit.keptSegments(pieces)
            val plan = if (mode == 1) kept else buildList {
                kept.zipWithNext().forEach { (a, b) ->
                    add(Segment(maxOf(a.startMs, a.endMs - 3_000L), a.endMs))
                    add(Segment(b.startMs, minOf(b.endMs, b.startMs + 3_000L)))
                }
            }
            if (plan.isNotEmpty()) {
                runCatching { LoopDriver(pc.player, SegmentLooper(plan, loop = false), blend = { true }, onChange = {}).run() }
            }
            mode = 0
        }

        val removed = RadioEdit.removedMs(pieces)
        val keptMs = RadioEdit.keptMs(pieces)
        val scheme = MaterialTheme.colorScheme
        Column(
            modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                IconButton(onClick = { pieces = auto; saved = false }) {
                    Icon(painterResource(R.drawable.undo), contentDescription = stringResource(R.string.radio_reset))
                }
            }
            Text(clock(keptMs), fontSize = 64.sp, fontWeight = FontWeight.Bold)
            Text(
                text = when {
                    removed > 0 -> stringResource(R.string.radio_less, clock(removed))
                    !grid.hasBars -> stringResource(R.string.radio_no_bars)
                    else -> stringResource(R.string.radio_already_short)
                },
                color = scheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Row(Modifier.fillMaxWidth().height(250.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                pieces.forEachIndexed { index, p ->
                    Column(Modifier.weight(maxOf(p.lengthMs, 6_000L).toFloat()), horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(
                            Modifier.weight(1f).fillMaxWidth()
                                .let { if (p.removed) it.rotate(if (index % 2 == 0) -5f else 5f).alpha(0.28f) else it }
                                .clip(RoundedCornerShape(10.dp))
                                .background(scheme.surfaceContainerHighest)
                                .clickable(enabled = grid.hasBars) {
                                    pieces = pieces.toMutableList().also { it[index] = p.copy(removed = !p.removed) }
                                    saved = false
                                },
                        ) {
                            AsyncImage(song.thumb, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                        }
                        Text(
                            partName(p.kind, p.number),
                            fontSize = 10.sp,
                            maxLines = 1,
                            color = scheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                }
            }
            if (grid.hasBars) ExtrasHint(stringResource(R.string.radio_tap_hint))
            Row(
                Modifier.fillMaxWidth().clip(CircleShape).background(scheme.surfaceContainer).padding(4.dp),
            ) {
                listOf(1 to stringResource(R.string.radio_your_version, clock(keptMs)), 0 to stringResource(R.string.radio_original, clock(grid.durationMs)))
                    .forEach { (value, label) ->
                        val selected = (mode == 1) == (value == 1)
                        Box(
                            Modifier.weight(1f).clip(CircleShape)
                                .background(if (selected) scheme.primary else androidx.compose.ui.graphics.Color.Transparent)
                                .clickable { mode = value; round++ }
                                .padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(label, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = if (selected) scheme.onPrimary else scheme.onSurfaceVariant)
                        }
                    }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ExtrasButton(
                    stringResource(if (mode == 2) R.string.radio_stop_cuts else R.string.radio_hear_cuts),
                    { mode = if (mode == 2) 0 else 2; round++ },
                    Modifier.weight(1f),
                    primary = false,
                    enabled = removed > 0,
                )
                ExtrasButton(
                    stringResource(if (saved) R.string.radio_saved else R.string.radio_save),
                    {
                        scope.launch(Dispatchers.IO) { ExtrasStore(context).saveRadioEdit(song.id, RadioEdit.cuts(pieces)) }
                        saved = true
                    },
                    Modifier.weight(1f),
                    enabled = removed > 0 && !saved,
                )
            }
            androidx.compose.runtime.remember { com.mochyy.mochymusic.extras.AutoRadioEdit.load(context) }
            val useOriginal by com.mochyy.mochymusic.extras.AutoRadioEdit.useOriginal.collectAsState()
            ExtrasRow(
                title = stringResource(R.string.radio_auto_title),
                subtitle = stringResource(if (useOriginal) R.string.radio_auto_off else R.string.radio_auto_on),
            ) {
                androidx.compose.material3.Switch(
                    checked = !useOriginal,
                    onCheckedChange = { com.mochyy.mochymusic.extras.AutoRadioEdit.setUseOriginal(context, !it) },
                )
            }
        }
    }
}
