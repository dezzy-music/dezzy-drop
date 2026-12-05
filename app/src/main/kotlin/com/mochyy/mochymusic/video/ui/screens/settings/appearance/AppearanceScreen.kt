// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.ui.screens.settings.appearance

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ViewList
import androidx.compose.material.icons.outlined.Animation
import androidx.compose.material.icons.outlined.AppShortcut
import androidx.compose.material.icons.outlined.Autorenew
import androidx.compose.material.icons.outlined.EdgesensorHigh
import androidx.compose.material.icons.outlined.FiberNew
import androidx.compose.material.icons.outlined.Gradient
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material.icons.outlined.TextRotationNone
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.Tv
import androidx.compose.material.icons.outlined.Vibration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.video.data.local.HomeFeedColumns
import com.mochyy.mochymusic.video.data.local.HomeViewMode
import com.mochyy.mochymusic.video.data.local.LoadingAnimation
import com.mochyy.mochymusic.video.data.local.VideoCardStyle
import com.mochyy.mochymusic.video.ui.components.settings.SettingsDestination
import com.mochyy.mochymusic.video.ui.components.settings.SettingsPage
import com.mochyy.mochymusic.video.ui.components.settings.SettingsTarget
import com.mochyy.mochymusic.video.ui.components.settings.choice
import com.mochyy.mochymusic.video.ui.components.settings.nav
import com.mochyy.mochymusic.video.ui.components.settings.switch
import com.mochyy.mochymusic.video.ui.components.settings.toggleGroup
import com.mochyy.mochymusic.video.ui.components.shared.FlowChoice
import com.mochyy.mochymusic.video.ui.components.shared.FlowChoiceDialog
import com.mochyy.mochymusic.video.ui.components.shared.FlowToggleOption
import com.mochyy.mochymusic.video.ui.screens.settings.index.AppearanceIndex
import com.mochyy.mochymusic.video.ui.screens.settings.index.DestinationIndex
import com.mochyy.mochymusic.video.ui.screens.settings.index.NewSettingsPolicy
import com.mochyy.mochymusic.video.ui.theme.GridItemSize
import kotlinx.coroutines.launch

/** Everything about how Flow looks: theme, icon, layout, and the sub-pages for finer control. */
@Composable
internal fun AppearanceScreen(
    onBack: (() -> Unit)?,
    highlight: String?,
    onNavigate: (SettingsTarget) -> Unit,
    viewModel: AppearanceViewModel = hiltViewModel(),
) {
    val haptics by viewModel.haptics.collectAsStateWithLifecycle()
    val homeViewMode by viewModel.homeViewMode.collectAsStateWithLifecycle()
    val homeColumns by viewModel.homeColumns.collectAsStateWithLifecycle()
    val gridItemSize by viewModel.gridItemSize.collectAsStateWithLifecycle()
    val libraryPreviews by viewModel.libraryPreviews.collectAsStateWithLifecycle()
    val separatePlaylists by viewModel.separatePlaylists.collectAsStateWithLifecycle()
    val appLogo by viewModel.appLogo.collectAsStateWithLifecycle()
    val topBarProfile by viewModel.topBarProfile.collectAsStateWithLifecycle()
    val topBarHideOnScroll by viewModel.topBarHideOnScroll.collectAsStateWithLifecycle()
    val videoCardStyle by viewModel.videoCardStyle.collectAsStateWithLifecycle()
    val groupBadges by viewModel.groupBadges.collectAsStateWithLifecycle()
    val cardLikeButtons by viewModel.cardLikeButtons.collectAsStateWithLifecycle()
    val cardMarkWatched by viewModel.cardMarkWatched.collectAsStateWithLifecycle()

    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    var showNewSettingsDialog by rememberSaveable { mutableStateOf(false) }
    var showLoadingAnimationDialog by rememberSaveable { mutableStateOf(false) }
    val highlightNewSettings by viewModel.newSettingsHighlight.collectAsStateWithLifecycle()
    val viewModeOptions =
        listOf(
            FlowToggleOption(HomeViewMode.GRID, stringResource(R.string.vid_content_settings_layout_grid), Icons.Outlined.GridView),
            FlowToggleOption(
                HomeViewMode.LIST,
                stringResource(R.string.vid_content_settings_layout_list),
                Icons.AutoMirrored.Outlined.ViewList,
            ),
        )
    val columnOptions =
        HomeFeedColumns.entries.map { columns ->
            FlowToggleOption(
                columns,
                columns.fixedCount?.toString() ?: stringResource(R.string.vid_content_settings_home_columns_auto),
            )
        }
    val cardStyleOptions =
        listOf(
            FlowToggleOption(VideoCardStyle.ROUNDED, stringResource(R.string.vid_settings_video_card_style_rounded)),
            FlowToggleOption(VideoCardStyle.FULL_WIDTH, stringResource(R.string.vid_settings_video_card_style_full_width)),
        )
    val artworkOptions =
        listOf(
            FlowToggleOption(GridItemSize.BIG, stringResource(R.string.vid_content_settings_grid_big_title)),
            FlowToggleOption(GridItemSize.SMALL, stringResource(R.string.vid_content_settings_grid_small_title)),
        )

    SettingsPage(
        title = stringResource(R.string.vid_appearance_title),
        onBack = onBack,
        highlight = highlight,
        snackbarHostState = snackbarHostState,
    ) {
        group(key = "appearance.style", header = R.string.vid_settings_section_style) {
            switch(
                AppearanceIndex.skeletonGradient,
                viewModel.skeletonGradient,
                viewModel::setSkeletonGradient,
                icon = Icons.Outlined.Gradient,
            )
            choice(AppearanceIndex.loadingAnimation, onClick = { showLoadingAnimationDialog = true }, icon = Icons.Outlined.Animation) {
                val animation by viewModel.loadingAnimation.collectAsStateWithLifecycle()
                stringResource(loadingAnimationLabel(animation))
            }
            switch(
                AppearanceIndex.marquee,
                viewModel.marqueeEnabled,
                viewModel::setMarqueeEnabled,
                icon = Icons.Outlined.TextRotationNone,
            )
            switch(
                AppearanceIndex.classicLoadingIndicator,
                viewModel.classicLoadingIndicator,
                viewModel::setClassicLoadingIndicator,
                icon = Icons.Outlined.Autorenew,
            )
            switch(AppearanceIndex.haptics, haptics, viewModel::setHaptics, icon = Icons.Outlined.Vibration)
            switch(
                AppearanceIndex.hapticsIgnoreSystem,
                viewModel.hapticsIgnoreSystem,
                viewModel::setHapticsIgnoreSystem,
                enabled = haptics,
                icon = Icons.Outlined.EdgesensorHigh,
            )
            switch(
                AppearanceIndex.highlightNewSettings,
                viewModel.newSettingsHighlight,
                viewModel::setNewSettingsHighlight,
                icon = Icons.Outlined.FiberNew,
            )
            if (highlightNewSettings) {
                choice(AppearanceIndex.highlightNewSettingsDays, onClick = { showNewSettingsDialog = true }, icon = Icons.Outlined.Timer) {
                    val days by viewModel.newSettingsDays.collectAsStateWithLifecycle()
                    newSettingsDaysLabel(days)
                }
            }
        }
        group(key = "appearance.layout", header = R.string.vid_settings_section_layout) {
            toggleGroup(AppearanceIndex.homeViewMode, viewModeOptions, homeViewMode, viewModel::setHomeViewMode)
            if (homeViewMode == HomeViewMode.GRID) {
                toggleGroup(AppearanceIndex.homeColumns, columnOptions, homeColumns, viewModel::setHomeColumns)
            }
            toggleGroup(AppearanceIndex.musicArtworkSize, artworkOptions, gridItemSize, viewModel::setGridItemSize)
            switch(AppearanceIndex.libraryPreviews, libraryPreviews, viewModel::setLibraryPreviews)
            switch(AppearanceIndex.separatePlaylists, separatePlaylists, viewModel::setSeparatePlaylists)
            switch(AppearanceIndex.appLogo, appLogo, viewModel::setAppLogo)
            switch(AppearanceIndex.topBarProfile, topBarProfile, viewModel::setTopBarProfile)
            switch(
                AppearanceIndex.settingsInProfileMenu,
                viewModel.settingsInProfileMenu,
                viewModel::setSettingsInProfileMenu,
                enabled = topBarProfile,
            )
            switch(AppearanceIndex.topBarHideOnScroll, topBarHideOnScroll, viewModel::setTopBarHideOnScroll)
            toggleGroup(AppearanceIndex.videoCardStyle, cardStyleOptions, videoCardStyle, viewModel::setVideoCardStyle)
            switch(AppearanceIndex.groupBadges, groupBadges, viewModel::setGroupBadges)
        }
        group(key = "appearance.cards", header = R.string.vid_settings_section_video_cards) {
            switch(AppearanceIndex.cardLikeButtons, cardLikeButtons, viewModel::setCardLikeButtons)
            switch(AppearanceIndex.cardWatchProgress, viewModel.cardWatchProgress, viewModel::setCardWatchProgress)
            switch(AppearanceIndex.cardMarkWatched, cardMarkWatched, viewModel::setCardMarkWatched)
        }
        group(key = "appearance.more", header = R.string.vid_settings_section_more) {
            listOf(
                SettingsDestination.NAVIGATION_BAR,
                SettingsDestination.DATE_TIME,
                SettingsDestination.PLAYER_APPEARANCE,
            ).forEach { destination ->
                nav(DestinationIndex.entry(destination), onClick = { onNavigate(SettingsTarget(destination)) })
            }
        }
    }

    if (showNewSettingsDialog) {
        val days by viewModel.newSettingsDays.collectAsStateWithLifecycle()
        FlowChoiceDialog(
            title = stringResource(R.string.vid_settings_highlight_new_days_title),
            options = NewSettingsPolicy.DAY_OPTIONS.map { FlowChoice(it, newSettingsDaysLabel(it)) },
            selected = days,
            onSelect = viewModel::setNewSettingsDays,
            onDismiss = { showNewSettingsDialog = false },
        )
    }

    if (showLoadingAnimationDialog) {
        val animation by viewModel.loadingAnimation.collectAsStateWithLifecycle()
        FlowChoiceDialog(
            title = stringResource(R.string.vid_settings_loading_animation_title),
            options = LoadingAnimation.entries.map { FlowChoice(it, stringResource(loadingAnimationLabel(it))) },
            selected = animation,
            onSelect = viewModel::setLoadingAnimation,
            onDismiss = { showLoadingAnimationDialog = false },
        )
    }
}

@Composable
private fun newSettingsDaysLabel(days: Int): String = pluralStringResource(R.plurals.vid_settings_highlight_new_days, days, days)

private fun loadingAnimationLabel(animation: LoadingAnimation): Int =
    when (animation) {
        LoadingAnimation.PULSE -> R.string.vid_loading_animation_pulse
        LoadingAnimation.SUBTLE_PULSE -> R.string.vid_loading_animation_subtle_pulse
        LoadingAnimation.SHIMMER -> R.string.vid_loading_animation_shimmer
    }
