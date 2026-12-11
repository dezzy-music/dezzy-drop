// Screens.kt

package com.mochyy.mochymusic.ui.screens

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import com.mochyy.mochymusic.R

@Immutable
sealed class Screens(
    @StringRes val titleId: Int,
    val iconIdInactive: Int,
    val iconIdActive: Int,
    val route: String,
) {
    object Home : Screens(
        titleId = R.string.home,
        iconIdInactive = R.raw.home,
        iconIdActive = R.raw.home_filled,
        route = "home"
    )

    object Search : Screens(
        titleId = R.string.search,
        iconIdInactive = R.raw.search,
        iconIdActive = R.raw.search_filled,
        route = "search_input"
    )

    object Library : Screens(
        titleId = R.string.your_library,
        iconIdInactive = R.raw.lib,
        iconIdActive = R.raw.lib_fill,
        route = "library"
    )

    object Videos : Screens(
        titleId = R.string.videos_tab,
        iconIdInactive = R.raw.videos,
        iconIdActive = R.raw.videos_filled,
        route = "videos"
    )

    object Experiences : Screens(
        titleId = R.string.exp_tab_experiences,
        iconIdInactive = R.drawable.sparks,
        iconIdActive = R.drawable.sparks,
        route = "experiences"
    )

    object Settings : Screens(
        titleId = R.string.settings,
        iconIdInactive = R.drawable.nav_d_outline,
        iconIdActive = R.drawable.nav_d_filled,
        route = "settings"
    )

    companion object {
        val MainScreens = listOf(Home, Search, Library, Videos, Experiences)
    }
}

enum class NavigationTab {
    HOME, SEARCH
}

enum class DarkMode {
    AUTO, ON, OFF
}

enum class LyricsPosition {
    LEFT, CENTER, RIGHT
}

enum class OptionStats {
    WEEKS, MONTHS, YEARS, CONTINUOUS
}
