// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.ui.screens.player.effects

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import com.mochyy.mochymusic.video.ui.components.videoplayer.subtitle.SubtitleStyle
import com.mochyy.mochymusic.video.ui.screens.player.state.PlayerScreenState

/**
 * Mirrors the persisted subtitle style onto the screen state. Which track plays, including turning
 * captions on automatically, is the player's own decision.
 */
@Composable
internal fun PlayerSubtitleEffects(
    screenState: PlayerScreenState,
    savedSubtitleStyle: SubtitleStyle,
) {
    LaunchedEffect(savedSubtitleStyle) {
        if (screenState.subtitleStyle != savedSubtitleStyle) {
            screenState.subtitleStyle = savedSubtitleStyle
        }
    }
}
