// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package com.mochyy.mochymusic.video.ui.components.shared

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.mochyy.mochymusic.ui.component.SkeletonMark
import com.mochyy.mochymusic.ui.component.SkeletonRows

/** The small loading mark for buttons and gaps: a bar with a shine, never a turning circle. */
@Composable
fun FlowSpinner(
    modifier: Modifier = Modifier.size(width = 72.dp, height = 24.dp),
    color: Color = Color.Unspecified,
) {
    SkeletonMark(modifier = modifier, color = color)
}

/**
 * Full-surface loading state: the skeleton of the rows on their way. Only ever composed while a surface has
 * nothing else to show, so its shine runs while it is on screen and leaves the tree with it.
 */
@Composable
fun FlowLoadingIndicator(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.fillMaxSize().clipToBounds(),
        contentAlignment = Alignment.TopCenter,
    ) {
        SkeletonRows(modifier = Modifier.padding(top = 16.dp), count = 5)
    }
}

/**
 * Inline loading row for a feed continuation or a paged list tail.
 */
@Composable
fun FlowFeedProgress(modifier: Modifier = Modifier) {
    Box(modifier = modifier.fillMaxWidth().padding(vertical = 16.dp), contentAlignment = Alignment.Center) {
        SkeletonRows(count = 2)
    }
}
