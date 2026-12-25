// TvControlCard.kt

package com.mochyy.mochymusic.ui.player.menu

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.ui.component.RemoteFocus
import com.mochyy.mochymusic.ui.theme.CircleShape
import com.mochyy.mochymusic.ui.theme.RoundedCornerShape
import com.mochyy.mochymusic.utils.makeTimeString
import kotlinx.coroutines.delay

/**
 * The one control card the change-playback sheet shows while a tv or another Dezzy is playing: its name and Disconnect, the song,
 * the seek bar, previous / play / next and the volume. What the device can't do arrives as null or false and is left out.
 */
@Composable
internal fun TvControlCard(
    deviceIcon: ImageVector,
    name: String,
    status: String,
    onDisconnect: () -> Unit,
    title: String?,
    subtitle: String?,
    artworkUrl: String?,
    playing: Boolean,
    positionMs: Long,
    durationMs: Long,
    live: Boolean,
    canSkip: Boolean,
    onPrevious: () -> Unit,
    onToggle: () -> Unit,
    onNext: () -> Unit,
    onSeek: (Long) -> Unit,
    volume: Float?,
    onVolume: (Float) -> Unit,
) {
    val palette = com.mochyy.mochymusic.ui.theme.AppThemeState.palette
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(MenuRowSurface)
                .padding(horizontal = 14.dp, vertical = 8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(imageVector = deviceIcon, contentDescription = null, tint = palette.primary, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = name,
                    color = palette.primary,
                    fontSize = 14.sp,
                    lineHeight = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(text = status, color = palette.secondary, fontSize = 12.sp, lineHeight = 16.sp)
            }
            Spacer(Modifier.width(8.dp))
            // the pill is small to look at, its touch area still reaches 48 dp
            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    Modifier
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = RemoteFocus,
                            onClick = onDisconnect,
                        ),
            ) {
                Text(
                    text = stringResource(R.string.tvc_disconnect),
                    color = palette.primary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier =
                        Modifier
                            .clip(CircleShape)
                            .background(palette.rowSelected)
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                )
            }
        }

        if (title != null) {
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier =
                        Modifier
                            .size(52.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(palette.rowSelected),
                ) {
                    if (artworkUrl != null) {
                        AsyncImage(
                            model = artworkUrl,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxHeight().fillMaxWidth(),
                        )
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = title,
                        color = palette.primary,
                        fontSize = 15.sp,
                        lineHeight = 19.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (!subtitle.isNullOrBlank()) {
                        Text(
                            text = subtitle,
                            color = palette.secondary,
                            fontSize = 12.sp,
                            lineHeight = 16.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }

        if (live) {
            Spacer(Modifier.height(10.dp))
            Text(
                text = stringResource(R.string.tvc_live),
                color = palette.secondary,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
            )
        } else if (durationMs > 0L) {
            Spacer(Modifier.height(2.dp))
            TvSeekBar(positionMs = positionMs, durationMs = durationMs, onSeek = onSeek)
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceEvenly,
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
        ) {
            if (canSkip) {
                ControlButton(Icons.Rounded.SkipPrevious, stringResource(R.string.remote_previous), onPrevious)
            }
            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    Modifier
                        .size(56.dp)
                        .clip(CircleShape)
                        .background(palette.pillActiveBg)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = RemoteFocus,
                            onClick = onToggle,
                        ),
            ) {
                Icon(
                    imageVector = if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = stringResource(R.string.remote_play_pause),
                    tint = palette.pillActiveText,
                    modifier = Modifier.size(32.dp),
                )
            }
            if (canSkip) {
                ControlButton(Icons.Rounded.SkipNext, stringResource(R.string.remote_next), onNext)
            }
        }

        if (volume != null) {
            val volumeLabel = stringResource(R.string.tvc_volume)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 6.dp),
            ) {
                Icon(painterResource(R.drawable.volume_down), contentDescription = null, tint = palette.secondary, modifier = Modifier.size(16.dp))
                LineSlider(
                    value = volume,
                    onValueChange = onVolume,
                    touchHeight = 48.dp,
                    modifier = Modifier.weight(1f).semantics { contentDescription = volumeLabel },
                )
                Icon(painterResource(R.drawable.volume_up), contentDescription = null, tint = palette.secondary, modifier = Modifier.size(16.dp))
            }
        } else {
            Spacer(Modifier.height(6.dp))
        }
    }
}

@Composable
private fun ControlButton(icon: ImageVector, description: String, onClick: () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier =
            Modifier
                .size(48.dp)
                .clip(CircleShape)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = RemoteFocus,
                    onClick = onClick,
                ),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            tint = com.mochyy.mochymusic.ui.theme.AppThemeState.palette.primary,
            modifier = Modifier.size(28.dp),
        )
    }
}

/** The song's bar and its two times. Dragging shows the finger's spot and seeks once, on release; the playing position doesn't pull it back. */
@Composable
private fun TvSeekBar(positionMs: Long, durationMs: Long, onSeek: (Long) -> Unit) {
    val palette = com.mochyy.mochymusic.ui.theme.AppThemeState.palette
    val description = stringResource(R.string.tvc_seek_bar)
    var dragging by remember { mutableStateOf<Float?>(null) }
    // where it was let go, held a moment so the bar doesn't hop back before the tv reports the new spot
    var held by remember { mutableStateOf<Float?>(null) }
    var widthPx by remember { mutableFloatStateOf(0f) }
    val latestSeek by rememberUpdatedState(onSeek)
    val latestDuration by rememberUpdatedState(durationMs)
    LaunchedEffect(held) {
        if (held != null) {
            delay(1200)
            held = null
        }
    }
    val fraction = dragging ?: held ?: (positionMs.toFloat() / durationMs).coerceIn(0f, 1f)

    fun at(x: Float): Float = if (widthPx > 0f) (x / widthPx).coerceIn(0f, 1f) else 0f

    fun commit(f: Float) {
        held = f
        latestSeek((f * latestDuration).toLong())
    }

    Column(Modifier.fillMaxWidth()) {
        Box(
            contentAlignment = Alignment.CenterStart,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .height(40.dp)
                    .semantics { contentDescription = description }
                    .onSizeChanged { widthPx = it.width.toFloat() }
                    .pointerInput(Unit) { detectTapGestures { offset -> commit(at(offset.x)) } }
                    .pointerInput(Unit) {
                        detectHorizontalDragGestures(
                            onDragStart = { offset -> dragging = at(offset.x) },
                            onHorizontalDrag = { change, _ -> dragging = at(change.position.x) },
                            onDragEnd = {
                                dragging?.let(::commit)
                                dragging = null
                            },
                            onDragCancel = { dragging = null },
                        )
                    },
        ) {
            Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(50)).background(palette.divider))
            Box(Modifier.fillMaxWidth(fraction).height(6.dp).clip(RoundedCornerShape(50)).background(palette.primary))
        }
        Row(Modifier.fillMaxWidth()) {
            Text(makeTimeString((fraction * durationMs).toLong()), color = palette.secondary, fontSize = 11.sp)
            Spacer(Modifier.weight(1f))
            Text(makeTimeString(durationMs), color = palette.secondary, fontSize = 11.sp)
        }
    }
}

/** "TV style" row under the control card: the style that's on, and a way into the page that changes it. */
@Composable
internal fun TvStyleRow(summary: String, onClick: () -> Unit) {
    val palette = com.mochyy.mochymusic.ui.theme.AppThemeState.palette
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(MenuRowSurface)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = RemoteFocus,
                    onClick = onClick,
                ).padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Icon(Icons.Rounded.Palette, contentDescription = null, tint = palette.primary, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.tvc_tv_style),
                color = palette.primary,
                fontSize = 14.sp,
                lineHeight = 18.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Text(text = summary, color = palette.secondary, fontSize = 12.sp, lineHeight = 16.sp)
        }
        Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = palette.secondary, modifier = Modifier.size(22.dp))
    }
}
