// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.ui.components.videoplayer.controls

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.mochyy.mochymusic.video.ui.theme.PlayerScrimEdgeGradient

@Composable
internal fun PortraitFullscreenEdgeScrims(modifier: Modifier = Modifier) {
    Box(modifier = modifier) {
        Box(
            modifier =
                Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .fillMaxHeight(0.24f)
                    .playerEdgeScrim(ScrimEdge.Top, PlayerScrimEdgeGradient),
        )
        Box(
            modifier =
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .fillMaxHeight(0.24f)
                    .playerEdgeScrim(ScrimEdge.Bottom, PlayerScrimEdgeGradient),
        )
    }
}
