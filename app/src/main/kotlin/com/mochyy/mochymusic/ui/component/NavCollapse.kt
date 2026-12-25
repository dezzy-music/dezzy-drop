// NavCollapse.kt: the smart nav bar. Scrolling down folds the tabs into two round buttons (the tab you are in, and Search)
// and the mini player slides down into the space between them; scrolling up, or a tap on the tab button, brings the bar back.

package com.mochyy.mochymusic.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import com.mochyy.mochymusic.LocalGlassState
import com.mochyy.mochymusic.ui.screens.Screens

/** What the bars at the bottom are doing right now, so a page can leave them exactly the room they take. */
internal object BottomBars {
    /** The tabs are folded into two round buttons and the mini player sits in their row. */
    var folded by mutableStateOf(false)

    /** There is a mini player over the tabs (a song is loaded). */
    var mini by mutableStateOf(false)

    /** What this face's bars take on top of the usual height. */
    var extra by mutableStateOf(0.dp)
}

/** The room the tabs and the mini player take right now: it grows when a song is playing and shrinks when they fold or hide. */
@Composable
internal fun barsBottomPadding(): Dp {
    if (com.mochyy.mochymusic.LocalHideAppChrome.current.value) return WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val usual = com.mochyy.mochymusic.LocalPlayerAwareWindowInsets.current.asPaddingValues().calculateBottomPadding()
    // a page can put the mini player away and keep the tabs
    if (BottomBars.mini && com.mochyy.mochymusic.LocalHideMusicMiniPlayer.current.value) return usual - com.mochyy.mochymusic.constants.MiniPlayerHeight
    val whole = usual + BottomBars.extra
    return if (BottomBars.folded) whole - NavCollapsedMiniDrop else whole
}

/** How far the finger has to travel, in one direction, before the bar folds or unfolds. */
private val CollapseThreshold = 48.dp

/** The two round buttons of the folded bar, and the gap between a button and the mini player. */
private val CollapsedButtonSize = 52.dp
private val CollapsedGap = 10.dp

/** How far the mini player's pill pulls in from each side while the bar is folded. */
val NavCollapsedInset = CollapsedButtonSize + CollapsedGap

/** The mini player sits this far lower while the bar is folded: the 8dp it floats above the tabs, less the row's own 80dp. */
val NavCollapsedMiniDrop = 72.dp

/**
 * Watches every list under it. A run of [CollapseThreshold] downwards folds the bar, the same run upwards unfolds it;
 * turning round part way starts the count again. It never takes any of the scroll, so lists scroll as before.
 */
@Stable
class NavCollapseConnection(
    private val thresholdPx: Float,
    private val enabled: () -> Boolean,
) : NestedScrollConnection {
    var folded by mutableStateOf(false)
        private set

    private var run = 0f

    fun unfold() {
        folded = false
        run = 0f
    }

    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        if (!enabled()) return Offset.Zero
        val dy = available.y
        if ((run > 0f && dy < 0f) || (run < 0f && dy > 0f)) run = 0f
        run += dy
        if (run <= -thresholdPx && !folded) {
            folded = true
            run = 0f
        } else if (run >= thresholdPx && folded) {
            folded = false
            run = 0f
        }
        return Offset.Zero
    }
}

@Composable
fun rememberNavCollapseConnection(enabled: () -> Boolean): NavCollapseConnection {
    val thresholdPx = with(LocalDensity.current) { CollapseThreshold.toPx() }
    val currentEnabled = androidx.compose.runtime.rememberUpdatedState(enabled)
    return remember(thresholdPx) { NavCollapseConnection(thresholdPx) { currentEnabled.value() } }
}

/** The mini player's frame pulled in from both sides by [t] (0 = as is, 1 = folded). */
fun MiniPillFrame.pulledIn(t: Float): MiniPillFrame =
    if (t <= 0f) this else MiniPillFrame(
        start = lerp(start, start + NavCollapsedInset, t),
        end = lerp(end, end + NavCollapsedInset, t),
        merged = merged,
        withPrevious = withPrevious,
        height = height,
        foldProgress = t.coerceIn(0f, 1f),
    )

/**
 * The folded bar's two buttons, drawn in the bar's own glass: [activeTab] on the left (a tap unfolds the bar and goes
 * there) and Search on the right. [fade] is 0 while the tabs show and 1 once they have folded away; the buttons come
 * in over the second half of it, after the tabs have faded out.
 */
@Composable
internal fun CollapsedNavButtons(
    activeTab: Screens?,
    searchTab: Screens?,
    selectedTabRoute: String,
    pureBlack: Boolean,
    onActiveTabClick: (Screens) -> Unit,
    onSearchClick: (Screens) -> Unit,
    fade: () -> Float,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Horizontal))
            .padding(horizontal = 24.dp)
            .graphicsLayer { alpha = ((fade() - 0.5f) / 0.5f).coerceIn(0f, 1f) },
    ) {
        if (activeTab != null) {
            CollapsedNavButton(
                screen = activeTab,
                lit = false,
                pureBlack = pureBlack,
                onClick = { onActiveTabClick(activeTab) },
                modifier = Modifier.align(Alignment.CenterStart),
            )
        }
        if (searchTab != null) {
            CollapsedNavButton(
                screen = searchTab,
                lit = searchTab.route == selectedTabRoute,
                pureBlack = pureBlack,
                onClick = { onSearchClick(searchTab) },
                modifier = Modifier.align(Alignment.CenterEnd),
            )
        }
    }
}

@Composable
private fun CollapsedNavButton(
    screen: Screens,
    lit: Boolean,
    pureBlack: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val glassState = LocalGlassState.current ?: remember { GlassState() }
    val accentWash = rememberChromeAccentWash()
    val moduleGlass = rememberChromeModuleGlass()
    // the same two icons as the tab itself; the filled one is the "you are here" look
    val (_, litIcon) = when (screen) {
        Screens.Settings -> rememberAppTabPainters()
        Screens.Experiences -> androidx.compose.ui.res.painterResource(screen.iconIdInactive) to
            androidx.compose.ui.res.painterResource(screen.iconIdActive)
        else -> coil3.compose.rememberAsyncImagePainter(model = screen.iconIdInactive) to
            coil3.compose.rememberAsyncImagePainter(model = screen.iconIdActive)
    }
    val title = stringResource(screen.titleId)
    Box(
        modifier = modifier
            .size(CollapsedButtonSize)
            .then(if (moduleGlass?.shadow == false) Modifier else Modifier.dropShadow(CircleShape, ChromeShadow))
            .clip(CircleShape)
            .drawWithContent {
                drawContent()
                if (moduleGlass?.outline != false) drawChromeOutline(Offset.Zero, size, cornerRadius = size.height / 2f)
            }
            .clickable(role = Role.Tab, onClickLabel = title, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        FrostedChromeGlass(
            state = glassState,
            pureBlack = pureBlack,
            accentWash = accentWash,
            modifier = Modifier.matchParentSize(),
        )
        if (lit) {
            Box(Modifier.matchParentSize().padding(4.dp).clip(CircleShape).background(ChromeHighlightColor))
        }
        Icon(
            painter = litIcon,
            contentDescription = title,
            tint = com.mochyy.mochymusic.ui.theme.AppThemeState.palette.primary,
            modifier = Modifier.size(22.dp),
        )
    }
}
