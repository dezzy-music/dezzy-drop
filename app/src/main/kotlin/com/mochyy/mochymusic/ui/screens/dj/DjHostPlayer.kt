// DjHostPlayer.kt: the player while the host is on air. Only the DJ is shown, never the queue, and the one thing to touch is the skip button

package com.mochyy.mochymusic.ui.screens.dj

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.dj.DjPhase
import com.mochyy.mochymusic.playback.PlayerConnection
import com.mochyy.mochymusic.ui.component.BottomSheet
import com.mochyy.mochymusic.ui.component.BottomSheetState
import com.mochyy.mochymusic.ui.component.CollapsedSwipe
import com.mochyy.mochymusic.ui.component.LocalMiniPillFrame
import com.mochyy.mochymusic.ui.theme.InterFontFamily
import com.mochyy.mochymusic.ui.theme.LocalAppPalette
import com.mochyy.mochymusic.ui.theme.rememberCoverThemeColor
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

// a sideways swipe on the small player changes nothing while the host is on air
private object HostMiniSwipe : CollapsedSwipe {
    override fun onStart() = Unit
    override fun onDrag(travelledPx: Float, widthPx: Float) = Unit
    override fun onEnd(travelledPx: Float, velocityPx: Float, widthPx: Float, cancelled: Boolean) = Unit
}

/** true while a session of the host is on; only its start and its end recompose the caller */
@Composable
internal fun rememberDjHostOnAir(connection: PlayerConnection): Boolean {
    val state = connection.service.djSession.state
    val onAir by remember(state) { state.map { it.active }.distinctUntilChanged() }.collectAsState(state.value.active)
    return onAir
}

@Composable
internal fun DjHostPlayerSheet(state: BottomSheetState, modifier: Modifier, pureBlack: Boolean, connection: PlayerConnection) {
    val frame = LocalMiniPillFrame.current
    val palette = LocalAppPalette.current
    BottomSheet(
        state = state, modifier = modifier, pureBlack = pureBlack, isPillTransition = true,
        collapsedSwipe = HostMiniSwipe, collapsedContent = {},
        sharedContent = {
            if (state.progress < 0.45f) {
                DjHostMiniRow(
                    connection = connection,
                    ink = palette.primary,
                    faint = palette.secondary,
                    onExpand = { state.expandSoft() },
                    modifier = Modifier.padding(start = frame.start, end = frame.end).height(frame.height).background(palette.card),
                )
            }
        },
    ) {
        if (state.progress > 0.25f) DjViajeStage(connection, state::collapseSoft) { DjHostStage(connection, state::collapseSoft) }
    }
}

/** the small player of both faces: the cover, who is on air and the skip button */
@Composable
internal fun DjHostMiniRow(connection: PlayerConnection, ink: Color, faint: Color, onExpand: () -> Unit, modifier: Modifier = Modifier) {
    val state by connection.service.djSession.state.collectAsState()
    val song by connection.mediaMetadata.collectAsState()
    Row(
        modifier.fillMaxWidth().clickable(onClick = onExpand).padding(start = 9.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AsyncImage(song?.thumbnailUrl, null, Modifier.size(40.dp).clip(CircleShape), contentScale = ContentScale.Crop)
        Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
            Text(song?.title.orEmpty(), fontSize = 14.sp, color = ink, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(stringResource(R.string.dj_card_on_air, state.djName), fontSize = 12.sp, color = faint, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        IconButton(onClick = connection.service.djSession::skipSong, modifier = Modifier.size(48.dp)) {
            Icon(painterResource(R.drawable.skip_next), stringResource(R.string.dj_host_skip), Modifier.size(26.dp), tint = ink)
        }
    }
}

@Composable
private fun DjHostStage(connection: PlayerConnection, collapse: () -> Unit) {
    val session = connection.service.djSession
    val state by session.state.collectAsState()
    val song by connection.mediaMetadata.collectAsState()
    val playing by connection.isPlaying.collectAsState()
    val cover by rememberCoverThemeColor(song?.thumbnailUrl)
    val light = animateColorAsState(roomLight(cover ?: Color(0xFF3D5F9C)), tween(900), label = "djHostLight")
    val speaking = state.phase == DjPhase.SPEAKING
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        DjPortrait(
            pose = DjPortraitPose.MIC,
            light = { light.value },
            level = { if (speaking) session.voiceLevel() else 0f },
            modifier = Modifier.fillMaxSize(),
        )
        Spacer(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    0f to Color.Black.copy(alpha = 0.45f),
                    0.16f to Color.Transparent,
                    0.5f to Color.Transparent,
                    0.78f to Color.Black.copy(alpha = 0.88f),
                    1f to Color.Black,
                ),
            ),
        )
        Box(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 12.dp).height(56.dp)) {
            IconButton(onClick = collapse, modifier = Modifier.align(Alignment.CenterStart).size(48.dp)) {
                Icon(painterResource(R.drawable.expand_more), stringResource(R.string.dj_host_close), Modifier.size(28.dp), tint = Color.White)
            }
            Box(Modifier.align(Alignment.Center)) { LivePill(stringResource(R.string.dj_card_on_air, state.djName)) }
        }
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding().padding(start = 24.dp, end = 24.dp, bottom = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val words = state.script.orEmpty()
            if (words.isNotEmpty() && (speaking || state.askingTaste || state.offline)) {
                DjScript(
                    script = words,
                    durationMs = state.voiceDurationMs,
                    session = session,
                    modifier = Modifier.fillMaxWidth(),
                    fontSize = 25.sp,
                    lineHeight = 29.sp,
                    pageWords = 12,
                )
            } else {
                Text(
                    song?.title.orEmpty(),
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 25.sp,
                    lineHeight = 29.sp,
                    color = Color.White,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    song?.artists?.joinToString(", ") { it.name }.orEmpty(),
                    fontFamily = InterFontFamily,
                    fontSize = 15.sp,
                    color = Color.White.copy(alpha = 0.78f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            Spacer(Modifier.height(22.dp))
            // the only button. If a call or the headphones stopped the music, it brings it back instead
            val label = stringResource(if (playing || speaking) R.string.dj_host_skip else R.string.dj_host_resume)
            Row(
                Modifier
                    .height(56.dp)
                    .clip(CircleShape)
                    .background(Color.White)
                    .clickable { if (playing || speaking) session.skipSong() else connection.togglePlayPauseHere() }
                    .padding(horizontal = 26.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(painterResource(if (playing || speaking) R.drawable.skip_next else R.drawable.play), null, Modifier.size(24.dp), tint = Color.Black)
                Text(label, Modifier.padding(start = 8.dp), fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, color = Color.Black, maxLines = 1)
            }
        }
    }
}
