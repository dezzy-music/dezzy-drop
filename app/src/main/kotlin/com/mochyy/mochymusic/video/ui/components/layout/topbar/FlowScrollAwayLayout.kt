// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.ui.components.layout.topbar

import com.mochyy.mochymusic.video.ui.theme.flowPageBackground
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.animate
import androidx.compose.animation.rememberSplineBasedDecay
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.statusBars
import androidx.compose.material3.BottomAppBarDefaults
import androidx.compose.material3.BottomAppBarState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberBottomAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import com.mochyy.mochymusic.video.ui.LocalStatusBarHero
import com.mochyy.mochymusic.video.ui.components.layout.navigation.flowUsesNavigationRail
import com.mochyy.mochymusic.video.ui.theme.statusBarScrim
import com.mochyy.mochymusic.video.ui.utils.rememberTouchExplorationEnabled
import kotlin.math.roundToInt

/** How far a [FlowScrollAwayLayout]'s header has scrolled away. Saved with the screen, so Back restores it. */
@OptIn(ExperimentalMaterial3Api::class)
@Stable
class FlowScrollAwayState internal constructor(
    internal val barState: BottomAppBarState,
) {
    /** How far up the header has moved, in px, 0 when fully shown. Read in layout or draw only. */
    val headerOffsetPx: Float
        get() = barState.heightOffset

    /** Brings the header back, as a tab reselect or a chip change does. */
    suspend fun show(animationSpec: AnimationSpec<Float>) {
        if (barState.heightOffset == 0f) return
        animate(barState.heightOffset, 0f, animationSpec = animationSpec) { value, _ -> barState.heightOffset = value }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun rememberFlowScrollAwayState(): FlowScrollAwayState {
    val barState = rememberBottomAppBarState()
    return remember(barState) { FlowScrollAwayState(barState) }
}

/**
 * A feed whose header (the top bar and anything under it, such as chips) slides away as the feed
 * scrolls down and comes back on the way up, snapping shown or hidden on release.
 *
 * It must start at the window's top edge: give the screen's outermost container (its Scaffold, which
 * clips its content) [reachUnderStatusBar]. The header's background runs up under the status bar,
 * so the status bar is solid while the header is shown; as the header slides away under the status
 * bar's translucent scrim, the feed shows through it. The header is laid over the feed and moved in
 * the layout phase; the feed keeps its full size and is never measured again while the header
 * moves. [content] receives the header's height, status bar included, as its top padding.
 *
 * The header stays put when [hideOnScroll] is off, with a screen reader exploring by touch, and on
 * windows with the rail.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FlowScrollAwayLayout(
    header: @Composable ColumnScope.() -> Unit,
    modifier: Modifier = Modifier,
    state: FlowScrollAwayState = rememberFlowScrollAwayState(),
    hideOnScroll: Boolean = true,
    content: @Composable (topPadding: Dp) -> Unit,
) {
    val density = LocalDensity.current
    val statusBarTopPx = WindowInsets.statusBars.getTop(density)
    val statusBarTop = with(density) { statusBarTopPx.toDp() }
    val pinned = !hideOnScroll || rememberTouchExplorationEnabled() || flowUsesNavigationRail()
    val canScroll = rememberUpdatedState(!pinned)
    val motion = MaterialTheme.motionScheme
    val behavior =
        BottomAppBarDefaults.exitAlwaysScrollBehavior(
            state = state.barState,
            canScroll = { canScroll.value },
            snapAnimationSpec = motion.fastSpatialSpec(),
            flingAnimationSpec = rememberSplineBasedDecay(),
        )
    LaunchedEffect(pinned) { if (pinned) state.barState.heightOffset = 0f }

    val statusBarHero = LocalStatusBarHero.current
    val claim = remember { Any() }
    DisposableEffect(statusBarHero) {
        statusBarHero?.claim(claim, themedIcons = true)
        onDispose { statusBarHero?.release(claim) }
    }

    var headerHeightPx by rememberSaveable { mutableIntStateOf(0) }
    val headerHeight =
        if (headerHeightPx > 0) with(density) { headerHeightPx.toDp() } else statusBarTop + TopAppBarDefaults.TopAppBarExpandedHeight
    val scrim = MaterialTheme.colorScheme.statusBarScrim
    val ground = flowPageBackground()
    // over a wallpaper the page has no colour of its own, so the header brings a shade or the feed's text would show through it
    val shade = com.mochyy.mochymusic.ui.theme.LocalAppPalette.current.let { if (it.isDark) Color.Black else Color.White }

    Box(
        modifier =
            modifier
                .fillMaxSize()
                .nestedScroll(behavior.nestedScrollConnection)
                .drawWithContent {
                    drawContent()
                    drawRect(scrim, size = Size(size.width, statusBarTopPx.toFloat()))
                },
    ) {
        content(headerHeight)
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .onSizeChanged { size ->
                        headerHeightPx = size.height
                        state.barState.heightOffsetLimit = -size.height.toFloat()
                    }.offset { IntOffset(0, state.barState.heightOffset.roundToInt()) }
                    .background(
                        if (ground == Color.Transparent) {
                            Brush.verticalGradient(0f to shade.copy(alpha = 0.94f), 0.82f to shade.copy(alpha = 0.86f), 1f to Color.Transparent)
                        } else {
                            SolidColor(ground)
                        },
                    ),
        ) {
            Spacer(Modifier.height(statusBarTop))
            header()
        }
    }
}
