// shared pieces of the six players that come from OpenTune's player designs (Classic, Glass, Cinema poster, Deezer, Spotify, Aurora); shapes follow OpenTune (GPL-3.0), logic is Dezzy's

package com.mochyy.mochymusic.ui.player.styles

import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.modules.skin.SheetKind
import com.mochyy.mochymusic.ui.player.flagship.FollowPicture
import com.mochyy.mochymusic.ui.player.flagship.ToneAccent
import com.mochyy.mochymusic.ui.player.flagship.ToneDeep
import com.mochyy.mochymusic.ui.player.flagship.ToneSeamLeft
import com.mochyy.mochymusic.ui.player.flagship.ToneSeamRight
import com.mochyy.mochymusic.ui.player.flagship.rememberAmbientColors

/** six colours of the cover (the flagship's own tones), drifting to the next song's as it changes */
@Composable
internal fun rememberCoverPalette(url: String?): List<Color> {
    val ambient = rememberAmbientColors()
    FollowPicture(ambient, url)
    return listOf(
        ambient.tone(ToneAccent), ambient.tone(ToneSeamLeft), ambient.tone(ToneDeep),
        ambient.tone(ToneSeamRight), ambient.tone(ToneDeep), ambient.tone(ToneAccent),
    )
}

/** seconds on a clock that only runs while the style can be seen, so its animation stops when the player is closed; read it only while drawing */
@Composable
internal fun rememberOpenClock(running: Boolean): () -> Float {
    val time = remember { mutableFloatStateOf(0f) }
    val showing = rememberStyleShowing()
    LaunchedEffect(running, showing) {
        if (!running) return@LaunchedEffect
        snapshotFlow { showing() }.collect { shown ->
            if (!shown) return@collect
            while (true) {
                withInfiniteAnimationFrameNanos { time.floatValue = (it / 1_000_000_000.0).toFloat().rem(10_000f) }
            }
        }
    }
    return remember { { time.floatValue } }
}

@Composable
internal fun rememberLiked(): Boolean {
    val connection = LocalPlayerConnection.current ?: return false
    val song by connection.currentSong.collectAsState(initial = null)
    return song?.song?.liked == true
}

/** a cover, the row of songs sliding under it */
@Composable
internal fun OpenCover(carousel: com.mochyy.mochymusic.ui.player.SongCarousel?, url: String?, modifier: Modifier) {
    val openSelector = LocalOpenPlayerSelector.current
    val holdModifier = if (openSelector == null) modifier else modifier.pointerInput(openSelector) {
        detectTapGestures(onLongPress = { openSelector() })
    }
    com.mochyy.mochymusic.ui.player.CarouselPictures(carousel = carousel, fallbackUrl = url, modifier = holdModifier) { pictureUrl, pictureModifier ->
        if (pictureUrl != null) {
            AsyncImage(model = pictureUrl, contentDescription = null, contentScale = ContentScale.Crop, modifier = pictureModifier)
        }
    }
}

/** the cover, as large a square as fits its room, centred */
@Composable
internal fun OpenSquare(modifier: Modifier = Modifier, content: @Composable BoxScope.(side: Dp) -> Unit) {
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val side = minOf(maxWidth, maxHeight)
        Box(Modifier.size(side)) { content(side) }
    }
}

/** portrait: the cover in the room above, the controls under it; sideways: the cover left, the controls right */
@Composable
internal fun OpenLayout(
    landscape: Boolean,
    insets: StyleInsets,
    top: Dp = 64.dp,
    cover: @Composable BoxScope.() -> Unit,
    controls: @Composable ColumnScope.() -> Unit,
) {
    if (!landscape) {
        Column(
            Modifier.fillMaxSize().padding(start = 24.dp + insets.start, end = 24.dp + insets.end, top = insets.top + top, bottom = insets.bottom + 20.dp),
        ) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center, content = cover)
            Column(Modifier.fillMaxWidth().padding(top = 14.dp), content = controls)
        }
    } else {
        Row(
            Modifier.fillMaxSize().padding(start = 24.dp + insets.start, end = 24.dp + insets.end, top = 18.dp, bottom = 18.dp),
            horizontalArrangement = Arrangement.spacedBy(28.dp),
        ) {
            Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center, content = cover)
            Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.Center, content = controls)
        }
    }
}

/** title and artist riding the row of songs, with the heart at the end */
@Composable
internal fun OpenTitleRow(
    carousel: com.mochyy.mochymusic.ui.player.SongCarousel?,
    track: StyleTrack,
    ink: Color,
    inkSoft: Color,
    heart: Color,
    preview: Boolean,
    titleSize: Float = 22f,
    centered: Boolean = false,
) {
    val connection = LocalPlayerConnection.current
    val liked = rememberLiked()
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) {
            StyleSongs(carousel, track, StyleLyrics(null, emptyList())) { song, slotModifier ->
                Column(slotModifier, horizontalAlignment = if (centered) Alignment.CenterHorizontally else Alignment.Start) {
                    Text(song.track.title, color = ink, fontSize = titleSize.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(song.track.artist, color = inkSoft, fontSize = (titleSize * 0.68f).sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        if (!centered) {
            val likeTarget = com.mochyy.mochymusic.ui.player.rememberLikeTarget()
            Icon(
                painter = painterResource(if (liked) R.drawable.ic_untitled_heart else R.drawable.ic_untitled_heart_unfill),
                contentDescription = null,
                tint = if (liked) heart else inkSoft,
                modifier = likeTarget.modifier
                    .size(34.dp)
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, enabled = !preview) {
                        likeTarget.like(liked) { connection?.toggleLike() }
                    }
                    .padding(5.dp),
            )
        }
    }
}

/** the real seek bar (the user's own bar style) on the player, a still one on a selector card */
@Composable
internal fun OpenSeekBar(preview: Boolean) {
    if (preview) com.mochyy.mochymusic.ui.player.SeekBarStill(0.4f, "1:24", "3:41")
    else com.mochyy.mochymusic.ui.player.PlayerProgressSlider(horizontalPadding = 0.dp)
}

/** a plain bar in one ink, for the light looks the white seek bar can't be read on */
@Composable
internal fun OpenInkBar(ink: Color, position: LivePosition, duration: Long, preview: Boolean) {
    val connection = LocalPlayerConnection.current
    val interactive = LocalStyleInteractive.current
    Column(Modifier.fillMaxWidth()) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(28.dp)
                .pointerInput(preview, duration, interactive) {
                    if (preview) return@pointerInput
                    fun seek(x: Float) {
                        if (interactive()) connection?.player?.seekTo((x / size.width * duration).toLong().coerceIn(0L, duration))
                    }
                    detectTapGestures { seek(it.x) }
                }
                .pointerInput(preview, duration, interactive) {
                    if (preview) return@pointerInput
                    detectHorizontalDragGestures { change, _ ->
                        change.consume()
                        if (interactive()) connection?.player?.seekTo((change.position.x / size.width * duration).toLong().coerceIn(0L, duration))
                    }
                }
                .drawBehind {
                    val f = (if (preview) 0.4f else position.positionMs().toFloat() / duration).coerceIn(0f, 1f)
                    val h = 4.dp.toPx()
                    val y = (size.height - h) / 2
                    drawRoundRect(ink.copy(alpha = 0.22f), Offset(0f, y), Size(size.width, h), androidx.compose.ui.geometry.CornerRadius(h))
                    drawRoundRect(ink, Offset(0f, y), Size(size.width * f, h), androidx.compose.ui.geometry.CornerRadius(h))
                    drawCircle(ink, 7.dp.toPx(), Offset(size.width * f, size.height / 2))
                },
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            if (preview) Text("1:24", color = ink.copy(alpha = 0.6f), fontSize = 11.sp)
            else PlayedTime(position, ink.copy(alpha = 0.6f), androidx.compose.ui.text.TextStyle(fontSize = 11.sp), Modifier)
            Text(com.mochyy.mochymusic.utils.makeTimeString(if (preview) 221_000L else duration), color = ink.copy(alpha = 0.6f), fontSize = 11.sp)
        }
    }
}

/** shuffle, previous, play, next, repeat with Dezzy's icons; [playShape] and [playFill] dress the play button */
@Composable
internal fun OpenTransport(
    ink: Color,
    playFill: Color,
    playInk: Color,
    playShape: androidx.compose.ui.graphics.Shape,
    modeColor: Color,
    playSize: Dp = 64.dp,
    modes: Boolean = true,
) {
    if (com.mochyy.mochymusic.ui.utils.isTvLayout()) return
    val connection = LocalPlayerConnection.current
    val transport = connection?.uiState?.transportState?.collectAsState()?.value
    val playing = transport?.isPlaying ?: true
    val skip = 48.dp
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        if (modes) OpenIcon(com.mochyy.mochymusic.ui.component.shuffleIcon(transport?.smartShuffle == true), if (transport?.shuffleModeEnabled == true) modeColor else ink.copy(alpha = 0.6f)) { connection?.toggleShuffle() }
        OpenIcon(R.drawable.ic_untitled_skip_previous, ink, skip, 30.dp) { connection?.seekToPrevious() }
        Box(
            Modifier.size(playSize).clip(playShape).background(playFill).clickable { connection?.togglePlayPause() },
            contentAlignment = Alignment.Center,
        ) {
            Icon(painterResource(if (playing) R.drawable.ic_untitled_pause else R.drawable.ic_untitled_play), null, tint = playInk, modifier = Modifier.size(playSize * 0.46f))
        }
        OpenIcon(R.drawable.ic_untitled_skip_next, ink, skip, 30.dp) { connection?.seekToNext() }
        if (modes) OpenIcon(
            if (transport?.repeatMode == Player.REPEAT_MODE_ONE) R.drawable.repeat_one else R.drawable.repeat,
            if (transport != null && transport.repeatMode != Player.REPEAT_MODE_OFF) modeColor else ink.copy(alpha = 0.6f),
        ) { connection?.toggleRepeat() }
    }
}

@Composable
internal fun OpenIcon(icon: Int, tint: Color, box: Dp = 40.dp, glyph: Dp = 22.dp, onClick: () -> Unit) {
    Box(
        Modifier.size(box).clip(CircleShape).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(painterResource(icon), null, tint = tint, modifier = Modifier.size(glyph)) }
}

/** lyrics, the output and the timer, and the queue, opening Dezzy's own pages */
@Composable
internal fun OpenExtrasRow(ink: Color, actions: StyleActions, lyrics: Boolean = true, output: Boolean = true) {
    if (com.mochyy.mochymusic.ui.utils.isTvLayout()) return
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
        if (lyrics) OpenIcon(R.drawable.lyrics, ink.copy(alpha = 0.75f)) { actions.onLyrics?.invoke() }
        if (output) com.mochyy.mochymusic.ui.component.DevicesButton(onClick = { actions.onOpenSheet?.invoke(SheetKind.Output) }, tint = ink.copy(alpha = 0.75f))
        OpenIcon(R.drawable.timer, ink.copy(alpha = 0.75f)) { actions.onOpenSheet?.invoke(SheetKind.SleepTimer) }
        OpenIcon(R.drawable.queue_music, ink.copy(alpha = 0.75f)) { actions.onQueue?.invoke() }
    }
}

/** the menu every one of the six wears: the chevron at the top, opening down */
@Composable
internal fun BoxScope.OpenMenu(
    open: Boolean,
    setOpen: (Boolean) -> Unit,
    tones: StyleTones,
    actions: StyleActions,
    insets: StyleInsets,
    extras: List<StyleMenuExtra> = emptyList(),
) {
    StyleMenu(
        open = open, onOpenChange = setOpen, tones = tones, actions = actions,
        atBottom = false, end = 22.dp + insets.end, edge = insets.top + 14.dp,
        buttonSize = 40.dp, pill = true, queue = true, extras = extras,
    )
}
