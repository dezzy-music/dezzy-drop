// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.ui.components.videoplayer.subtitle

import androidx.compose.ui.graphics.Color

enum class SubtitleEdgeType {
    NONE,
    OUTLINE,
    DROP_SHADOW,
    RAISED,
    DEPRESSED,
}

data class SubtitleStyle(
    val fontSize: Float = 18f,
    val textColor: Color = Color.White,
    val backgroundColor: Color = Color.Black.copy(alpha = 0.6f),
    val edgeType: SubtitleEdgeType = SubtitleEdgeType.OUTLINE,
    val edgeColor: Color = Color.Black,
    val windowColor: Color = Color.Transparent,
    val isBold: Boolean = false,
    val bottomPadding: Float = DEFAULT_BOTTOM_PADDING,
    val fullscreenBottomPadding: Float = 36f,
    val verticalFullscreenBottomPadding: Float = 48f,
) {
    companion object {
        const val DEFAULT_BOTTOM_PADDING = 24f
    }
}
