/*
 * Dezzy Project Original (2026)
 * Dezzy (github.com/dezzy-music)
 * Licensed Under GPL-3.0 | see git history for contributors
 * Ported from OpenTune (ui/component/DezzyNavigationBar.kt)
 */

package com.mochyy.mochymusic.ui.firma

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import com.mochyy.mochymusic.constants.FirmaDisableBlurKey
import com.mochyy.mochymusic.constants.FirmaUseUnifiedDockKey
import com.mochyy.mochymusic.constants.SlimNavBarKey
import com.mochyy.mochymusic.utils.rememberPreference
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.ui.screens.Screens

// the line icons of each tab (not selected, selected); a tab Dezzy adds later and isn't listed here still gets the Dezzy "D"
private fun firmaNavIcons(screen: Screens): Pair<Int, Int> = when (screen) {
    Screens.Home -> R.drawable.home_outlined to R.drawable.home_filled
    Screens.Search -> R.drawable.search_outline to R.drawable.search_filled
    Screens.Library -> R.drawable.firma_nav_library to R.drawable.firma_nav_library
    Screens.Videos -> R.drawable.firma_nav_videos to R.drawable.firma_nav_videos
    Screens.Experiences -> R.drawable.sparks to R.drawable.sparks
    else -> R.drawable.nav_d_outline to R.drawable.nav_d_filled
}

/**
 * Material 3 bottom navigation bar for Dezzy Firma, as in OpenTune: every icon 24 dp, the selected one inside a
 * 64x32 dp pill, regular text under it, on solid black. Its tabs are Dezzy's own ([Screens.MainScreens]), in their order.
 */
@Composable
fun FirmaNavigationBar(
    currentRoute: String?,
    pureBlack: Boolean,
    bottomInset: Dp,
    onDestinationClick: (Screens, Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val slimNav by rememberPreference(SlimNavBarKey, defaultValue = false)
    val unifiedDock by rememberPreference(FirmaUseUnifiedDockKey, defaultValue = false)
    val disableBlur by rememberPreference(FirmaDisableBlurKey, defaultValue = false)
    val baseContainer = if (pureBlack || dark) Color.Black else MaterialTheme.colorScheme.surfaceContainer
    val containerColor = if (!disableBlur && !pureBlack) baseContainer.copy(alpha = 0.88f) else baseContainer
    val barModifier = modifier
        .then(if (unifiedDock) Modifier.clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)) else Modifier)
        .then(if (slimNav) Modifier.height(60.dp + bottomInset) else Modifier)
    NavigationBar(
        modifier = barModifier,
        containerColor = containerColor,
        contentColor = MaterialTheme.colorScheme.onSurface,
        tonalElevation = 0.dp,
        windowInsets = WindowInsets(bottom = bottomInset),
    ) {
        Screens.MainScreens.forEach { dest ->
            val selected = currentRoute == dest.route ||
                (dest == Screens.Search && currentRoute?.startsWith("search/") == true)
            val (iconInactive, iconActive) = firmaNavIcons(dest)
            NavigationBarItem(
                selected = selected,
                onClick = { onDestinationClick(dest, selected) },
                icon = {
                    Icon(
                        painter = painterResource(if (selected) iconActive else iconInactive),
                        contentDescription = stringResource(dest.titleId),
                        modifier = Modifier.size(24.dp),
                    )
                },
                label = {
                    Text(
                        text = stringResource(dest.titleId),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Normal,
                        textAlign = TextAlign.Center,
                        autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(
                            minFontSize = 8.sp,
                            maxFontSize = MaterialTheme.typography.labelMedium.fontSize,
                            stepSize = 0.5.sp,
                        ),
                        softWrap = false,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                alwaysShowLabel = true,
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    selectedTextColor = MaterialTheme.colorScheme.onSurface,
                    indicatorColor = MaterialTheme.colorScheme.secondaryContainer,
                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                ),
            )
        }
    }
}
