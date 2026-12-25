package com.mochyy.mochymusic.ui.player.video

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.mochyy.mochymusic.ui.component.SkeletonMark
import kotlinx.coroutines.delay

// a quick hiccup shouldn't flash a loader, only a real wait
private const val ShowAfterMs = 350L

// a soft bar that shines while the video waits on the network; fades in after a moment and out the instant the picture moves again
@Composable
fun VideoLoadingIndicator(
    loading: Boolean,
    modifier: Modifier = Modifier,
) {
    val alpha = remember { Animatable(0f) }
    var shining by remember { mutableStateOf(false) }
    LaunchedEffect(loading) {
        if (loading) {
            delay(ShowAfterMs)
            shining = true
            alpha.animateTo(1f, tween(260, easing = FastOutSlowInEasing))
        } else {
            alpha.animateTo(0f, tween(200, easing = FastOutSlowInEasing))
            shining = false
        }
    }
    // composed only while it shows, so its shine never runs behind a playing video
    if (!shining) return
    Box(
        modifier = modifier
            .graphicsLayer { this.alpha = alpha.value }
            .background(Color.Black.copy(alpha = 0.32f), CircleShape)
            .padding(horizontal = 14.dp, vertical = 6.dp),
    ) {
        SkeletonMark(modifier = Modifier.size(width = 92.dp, height = 18.dp), color = Color.White)
    }
}
