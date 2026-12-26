package com.mochyy.mochymusic.ui.player

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.constants.CoverDoubleTap
import com.mochyy.mochymusic.constants.CoverDoubleTapKey
import com.mochyy.mochymusic.utils.rememberEnumPreference
import kotlin.math.roundToInt

/**
 * What a double tap on the cover (or the empty screen of the alternate styles) does, following the setting.
 * The setting is read when the double tap happens, so changing it never recomposes a player.
 * [position] is the tap in window coordinates; without it the last touch is used. A double tap never unlikes.
 */
@Composable
fun rememberCoverDoubleTap(likeBurst: LikeBurstState? = LocalLikeBurst.current): (Offset?) -> Unit {
    val mode = rememberEnumPreference(CoverDoubleTapKey, CoverDoubleTap.PAUSE)
    val connection = LocalPlayerConnection.current
    return remember(connection, likeBurst) {
        { position: Offset? ->
            if (connection != null) when (mode.value) {
                CoverDoubleTap.PAUSE -> {
                    val wasPlaying = connection.uiState.transportState.value.isPlaying
                    connection.togglePlayPause()
                    likeBurst?.pulsePlayPause(nowPlaying = !wasPlaying)
                }
                CoverDoubleTap.LIKE -> {
                    val liked = connection.uiState.trackInfo.value.liked
                    if (likeBurst != null) {
                        val at = position ?: likeBurst.lastTouch
                            ?: Offset(likeBurst.windowSize.width / 2f, likeBurst.windowSize.height / 2f)
                        likeBurst.likeFromDoubleTap(at, liked, connection::toggleLike)
                    } else if (!liked) {
                        connection.toggleLike()
                    }
                }
                CoverDoubleTap.NOTHING -> Unit
            }
            Unit
        }
    }
}

/** The short play or pause icon where the double tap landed: grows and fades in about 350 ms, hosted by the like overlay. */
@Composable
internal fun PausePulseLayer(state: LikeBurstState, windowOffset: Offset) {
    val id = state.pulseId
    if (id == 0) return
    key(id) {
        val progress = remember { Animatable(0f) }
        LaunchedEffect(Unit) { progress.animateTo(1f, tween(durationMillis = 350, easing = LinearEasing)) }
        val p = progress.value
        // no early return here: leaving key() that way cannot be packaged in the release build
        if (p < 1f) {
            val half = with(LocalDensity.current) { 32.dp.toPx() }
            val centre = state.pulseCenter - windowOffset
            Box(
                modifier = Modifier
                    .offset { IntOffset((centre.x - half).roundToInt(), (centre.y - half).roundToInt()) }
                    .size(64.dp)
                    .graphicsLayer {
                        alpha = 1f - p
                        val s = 0.8f + 0.5f * p
                        scaleX = s
                        scaleY = s
                    }
                    .background(Color.Black.copy(alpha = 0.45f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(if (state.pulsePlaying) R.drawable.ic_untitled_play else R.drawable.ic_untitled_pause),
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(30.dp),
                )
            }
        }
    }
}
