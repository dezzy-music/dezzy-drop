package com.mochyy.mochymusic.ui.screens.extras

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.MediaItem
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.crossmix.TrackAnalysis
import com.mochyy.mochymusic.extras.PartKind
import com.mochyy.mochymusic.extras.SongGrid
import com.mochyy.mochymusic.ui.screens.experiences.experiencePageColor
import kotlin.math.abs
import kotlin.math.roundToInt

/** the same page frame for every Extras screen: the theme's background (clear when there is a wallpaper), a back arrow and a title */
@Composable
internal fun ExtrasPage(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    // the page ends in a list that leaves the bars their room by itself, so its rows can pass under them
    listToEdge: Boolean = false,
    actions: @Composable RowScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    androidx.compose.runtime.DisposableEffect(Unit) {
        com.mochyy.mochymusic.extras.AutoRadioEdit.screens.incrementAndGet()
        onDispose { com.mochyy.mochymusic.extras.AutoRadioEdit.screens.decrementAndGet() }
    }
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(experiencePageColor())
            .statusBarsPadding()
            .padding(bottom = if (listToEdge) 0.dp else com.mochyy.mochymusic.ui.component.barsBottomPadding()),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) {
                    Icon(painterResource(R.drawable.arrow_back), contentDescription = stringResource(R.string.extras_back))
                }
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    modifier = Modifier.weight(1f),
                )
                Row(modifier = Modifier.size(width = 48.dp, height = 48.dp), verticalAlignment = Alignment.CenterVertically) { actions() }
            }
            content()
        }
    }
}

@Composable
internal fun ExtrasButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, primary: Boolean = true, enabled: Boolean = true) {
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier = modifier
            .height(52.dp)
            .clip(CircleShape)
            .background(if (primary) scheme.primary else scheme.surfaceContainerHigh)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = (if (primary) scheme.onPrimary else scheme.onSurface).copy(alpha = if (enabled) 1f else 0.4f),
            fontWeight = FontWeight.SemiBold,
            fontSize = 15.sp,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
    }
}

@Composable
internal fun ExtrasCover(url: String?, size: Dp, modifier: Modifier = Modifier, corner: Dp = 12.dp) {
    AsyncImage(
        model = url,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = modifier.size(size).clip(RoundedCornerShape(corner)).background(MaterialTheme.colorScheme.surfaceContainerHighest),
    )
}

@Composable
internal fun ExtrasHint(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp),
    )
}

@Composable
internal fun partName(kind: PartKind, number: Int): String = when (kind) {
    PartKind.Intro -> stringResource(R.string.part_intro)
    PartKind.Chorus -> stringResource(R.string.part_chorus)
    PartKind.Bridge -> stringResource(R.string.part_bridge)
    PartKind.Final -> stringResource(R.string.part_final)
    PartKind.Numbered -> stringResource(R.string.part_numbered, number)
}

/** 3:07 */
internal fun clock(ms: Long): String {
    val s = (ms / 1000L).coerceAtLeast(0L)
    return "%d:%02d".format(s / 60, s % 60)
}

/** what the Extras screens know about the song playing right now */
internal class CurrentSong(val item: MediaItem, val id: String, val title: String, val artist: String, val thumb: String?, val durationMs: Long)

@Composable
internal fun rememberCurrentSong(): CurrentSong? {
    val pc = LocalPlayerConnection.current ?: return null
    val meta by pc.mediaMetadata.collectAsState()
    val m = meta ?: return null
    val item = pc.player.currentMediaItem ?: return null
    val playerMs = pc.player.duration.takeIf { it > 0 && it != androidx.media3.common.C.TIME_UNSET }
    val duration = playerMs ?: (m.duration * 1000L)
    return CurrentSong(item, m.id, m.title, m.artists.joinToString { it.name }, m.thumbnailUrl, duration)
}

internal class SongRead(val analysis: TrackAnalysis?, val grid: SongGrid?, val loading: Boolean)

/** reads the song's real analysis (cached when it was already heard, otherwise read now); [loading] is true while that happens */
@Composable
internal fun rememberSongRead(song: CurrentSong?): SongRead {
    val pc = LocalPlayerConnection.current
    var read by remember(song?.id) { mutableStateOf(SongRead(null, null, song != null)) }
    LaunchedEffect(song?.id, pc) {
        if (song == null || pc == null) return@LaunchedEffect
        val cached = pc.cachedTrackAnalysis(song.id)?.takeIf { it.complete }
        val analysis = cached ?: runCatching { pc.analyzeTrackForMixIt(song.item) }.getOrNull()
        read = SongRead(analysis, analysis?.let { SongGrid.from(it, song.durationMs) }, false)
    }
    return read
}

private const val WaveBars = 90

/** the song's shape in [WaveBars] bars: the real wave when [analysis] has it, flat neutral bars while it is being worked out */
internal fun waveBars(analysis: TrackAnalysis?, durationMs: Long): FloatArray? {
    if (analysis == null || durationMs <= 0L || (analysis.waveform.isEmpty() && analysis.energy.isEmpty())) return null
    val out = FloatArray(WaveBars) { i ->
        analysis.waveformSlice(durationMs * i / WaveBars, durationMs * (i + 1) / WaveBars).first
    }
    val peak = (out.maxOrNull() ?: 0f).coerceAtLeast(0.01f)
    return FloatArray(WaveBars) { (out[it] / peak).coerceIn(0.06f, 1f) }
}

/** the wave with two handles; [start] and [end] are fractions 0..1 of the song, [playhead] the current place or null */
@Composable
internal fun WaveSelector(
    bars: FloatArray?,
    start: Float,
    end: Float,
    onChange: (Float, Float) -> Unit,
    onChangeFinished: () -> Unit,
    modifier: Modifier = Modifier,
    playhead: Float? = null,
    accent: Color = MaterialTheme.colorScheme.primary,
    height: Dp = 110.dp,
) {
    val muted = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.28f)
    val currentStart by rememberUpdatedState(start)
    val currentEnd by rememberUpdatedState(end)
    val notify by rememberUpdatedState(onChange)
    val finished by rememberUpdatedState(onChangeFinished)
    var dragging by remember { mutableStateOf(0) }
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { at ->
                        val f = at.x / size.width
                        dragging = if (abs(f - currentStart) <= abs(f - currentEnd)) 1 else 2
                    },
                    onDragEnd = { finished() },
                    onDragCancel = { finished() },
                ) { change, _ ->
                    val f = (change.position.x / size.width).coerceIn(0f, 1f)
                    if (dragging == 1) notify(f.coerceAtMost(currentEnd - 0.02f).coerceAtLeast(0f), currentEnd)
                    else notify(currentStart, f.coerceAtLeast(currentStart + 0.02f).coerceAtMost(1f))
                }
            },
    ) {
        val n = WaveBars
        val slot = size.width / n
        val barW = slot * 0.55f
        for (i in 0 until n) {
            val frac = (i + 0.5f) / n
            val h = (bars?.get(i) ?: 0.3f) * size.height * 0.9f
            val inside = frac in start..end
            drawRoundRect(
                color = if (inside && bars != null) accent else muted,
                topLeft = Offset(i * slot + (slot - barW) / 2f, (size.height - h) / 2f),
                size = Size(barW, h),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(barW / 2f),
            )
        }
        for (f in listOf(start, end)) {
            drawCircle(accent, radius = 9.dp.toPx(), center = Offset(f * size.width, size.height / 2f))
        }
        playhead?.let {
            drawLine(Color.White.copy(alpha = 0.9f), Offset(it * size.width, 0f), Offset(it * size.width, size.height), strokeWidth = 2.dp.toPx())
        }
    }
}

internal fun Float.toPercentInt(): Int = (this * 100f).roundToInt()


@Composable
internal fun ExtrasChip(text: String, selected: Boolean, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(if (selected) scheme.primary else scheme.surfaceContainerHigh)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 9.dp),
    ) {
        Text(text, color = if (selected) scheme.onPrimary else scheme.onSurface, fontWeight = FontWeight.Medium, fontSize = 14.sp, maxLines = 1)
    }
}

/** a rounded row with a title, a small line under it and something on the right */
@Composable
internal fun ExtrasRow(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    onClick: (() -> Unit)? = null,
    trailing: @Composable () -> Unit,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .let { if (onClick != null) it.clickable(onClick = onClick) else it }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.Medium, fontSize = 15.sp)
            if (subtitle != null) Text(subtitle, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        trailing()
    }
}
