package com.mochyy.mochymusic.ui.screens.extras

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.PlaybackParameters
import androidx.navigation.NavController
import com.mochyy.mochymusic.LocalDatabase
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.db.entities.LyricsEntity
import com.mochyy.mochymusic.extras.LoopDriver
import com.mochyy.mochymusic.extras.PracticeMath
import com.mochyy.mochymusic.extras.Segment
import com.mochyy.mochymusic.extras.SegmentLooper
import com.mochyy.mochymusic.lyrics.LyricsEntry
import com.mochyy.mochymusic.lyrics.LyricsUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

@Composable
fun PracticeScreen(navController: NavController) {
    val pc = LocalPlayerConnection.current
    val database = LocalDatabase.current
    val song = rememberCurrentSong()
    val read = rememberSongRead(song)
    ExtrasPage(title = stringResource(R.string.exp_practice_title), onBack = { navController.popBackStack() }) {
        if (song == null || pc == null) {
            ExtrasHint(stringResource(R.string.extras_nothing_playing_hint))
            return@ExtrasPage
        }
        val scheme = MaterialTheme.colorScheme
        val duration = song.durationMs.coerceAtLeast(1L)
        val bars = remember(read.analysis, duration) { waveBars(read.analysis, duration) }
        var start by remember(song.id) { mutableFloatStateOf(0.3f) }
        var end by remember(song.id) { mutableFloatStateOf(0.45f) }
        var committedStart by remember(song.id) { mutableFloatStateOf(0.3f) }
        var committedEnd by remember(song.id) { mutableFloatStateOf(0.45f) }
        var loopOn by remember(song.id) { mutableStateOf(false) }
        var speedIndex by remember { mutableIntStateOf(PracticeMath.Speeds.indexOf(1f)) }
        var semitones by remember { mutableIntStateOf(0) }
        var position by remember { mutableLongStateOf(0L) }
        var lyrics by remember(song.id) { mutableStateOf<List<LyricsEntry>>(emptyList()) }
        val isPlaying by pc.isPlaying.collectAsState()
        val speed = PracticeMath.Speeds[speedIndex]

        // slower and a key change are the player's own speed and pitch; the way it was comes back when the screen closes
        DisposableEffect(pc) {
            val before = pc.player.playbackParameters
            onDispose { pc.player.playbackParameters = before }
        }
        LaunchedEffect(speed, semitones) {
            pc.player.playbackParameters = PlaybackParameters(speed, PracticeMath.pitchFactor(semitones))
        }
        LaunchedEffect(loopOn, committedStart, committedEnd, song.id) {
            if (!loopOn) return@LaunchedEffect
            val s = (committedStart * duration).toLong()
            val e = (committedEnd * duration).toLong()
            LoopDriver(pc.player, SegmentLooper(listOf(Segment(s, e)), loop = true), blend = { true }, onChange = {}).run()
        }
        LaunchedEffect(song.id) {
            val raw = withContext(Dispatchers.IO) {
                database.lyrics(song.id).first()?.takeIf { it.stillStands() && it.lyrics != LyricsEntity.LYRICS_NOT_FOUND }?.lyrics
            }
            lyrics = raw?.let { text -> withContext(Dispatchers.Default) { LyricsUtils.parseLyricsCached(text) } }
                ?.takeIf { l -> l.map { it.time }.distinct().size > 1 } ?: emptyList()
        }
        LaunchedEffect(Unit) {
            while (true) {
                position = pc.player.currentPosition
                delay(150)
            }
        }

        Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ExtrasCover(song.thumb, 52.dp)
                Column {
                    Text(song.title, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, maxLines = 1)
                    Text(song.artist, fontSize = 13.sp, color = scheme.onSurfaceVariant, maxLines = 1)
                }
            }
            val index = lyrics.indexOfLast { it.time <= position }
            if (lyrics.isEmpty()) {
                Text(stringResource(R.string.practice_no_lyrics), color = scheme.onSurfaceVariant, fontSize = 14.sp)
            } else {
                Text(lyrics.getOrNull(index)?.text.orEmpty(), fontSize = 22.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, minLines = 2)
                Text(lyrics.getOrNull(index + 1)?.text.orEmpty(), fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = scheme.primary, maxLines = 2, minLines = 2)
            }
            WaveSelector(
                bars = bars,
                start = start,
                end = end,
                onChange = { s, e -> start = s; end = e },
                onChangeFinished = { committedStart = start; committedEnd = end },
                playhead = (position.toFloat() / duration).coerceIn(0f, 1f),
            )
            ExtrasHint(stringResource(if (loopOn) R.string.practice_loop_range else R.string.practice_mark_hint, clock((start * duration).toLong()), clock((end * duration).toLong())))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ExtrasChip(
                    text = stringResource(R.string.practice_loop_range, clock((start * duration).toLong()), clock((end * duration).toLong())),
                    selected = loopOn,
                    onClick = {
                        committedStart = start
                        committedEnd = end
                        loopOn = !loopOn
                    },
                )
                Box(Modifier.weight(1f))
                Box(
                    Modifier.size(64.dp).clip(CircleShape).background(scheme.primary)
                        .clickable { if (pc.player.isPlaying) pc.player.pause() else pc.player.play() },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(painterResource(if (isPlaying) R.drawable.pause else R.drawable.play), null, tint = scheme.onPrimary)
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Stepper(
                    label = stringResource(R.string.practice_speed),
                    value = "${PracticeMath.percent(speed)}%",
                    onMinus = { if (speedIndex > 0) speedIndex-- },
                    onPlus = { if (speedIndex < PracticeMath.Speeds.lastIndex) speedIndex++ },
                    modifier = Modifier.weight(1f),
                )
                Stepper(
                    label = stringResource(R.string.practice_pitch),
                    value = if (semitones == 0) stringResource(R.string.practice_original) else stringResource(R.string.practice_key_shift, semitones),
                    onMinus = { if (semitones > PracticeMath.MinSemitones) semitones-- },
                    onPlus = { if (semitones < PracticeMath.MaxSemitones) semitones++ },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun Stepper(label: String, value: String, onMinus: () -> Unit, onPlus: () -> Unit, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier = modifier.clip(androidx.compose.foundation.shape.RoundedCornerShape(18.dp)).background(scheme.surfaceContainer).padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(label, fontSize = 12.sp, color = scheme.onSurfaceVariant)
        Text(value, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.padding(top = 6.dp)) {
            StepButton("-", onMinus)
            StepButton("+", onPlus)
        }
    }
}

@Composable
private fun StepButton(text: String, onClick: () -> Unit) {
    Box(
        Modifier.size(40.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(text, fontSize = 20.sp, fontWeight = FontWeight.Bold) }
}
