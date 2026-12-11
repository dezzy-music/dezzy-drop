package com.mochyy.mochymusic.video.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

internal val LocalFlowBackdrop = staticCompositionLocalOf { false }

@Composable
internal fun flowPageBackground(): Color =
    if (LocalFlowBackdrop.current) Color.Transparent else MaterialTheme.colorScheme.background
