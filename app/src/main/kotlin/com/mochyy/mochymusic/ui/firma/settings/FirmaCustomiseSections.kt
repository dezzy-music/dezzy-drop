// FirmaCustomiseSections.kt
// Encargo 76, Parte D3: Las 17 tarjetas de apariencia de OpenTune en Dezzy Firma
// más la sección común de Letras V2, usando las tarjetas animadas de FirmaCustomiseCards.

package com.mochyy.mochymusic.ui.firma.settings

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.constants.AppleMusicLyricsBlurKey
import com.mochyy.mochymusic.constants.DarkModeKey
import com.mochyy.mochymusic.constants.DefaultOpenTabKey
import com.mochyy.mochymusic.constants.FirmaArtistCanvasModeKey
import com.mochyy.mochymusic.constants.FirmaCanvasMode
import com.mochyy.mochymusic.constants.FirmaCanvasModeKey
import com.mochyy.mochymusic.constants.FirmaDisableBlurKey
import com.mochyy.mochymusic.constants.FirmaDynamicMiniPlayerColorKey
import com.mochyy.mochymusic.constants.FirmaDynamicThemeKey
import com.mochyy.mochymusic.constants.FirmaHideStatusBarOnFullscreenKey
import com.mochyy.mochymusic.constants.FirmaHomeInactivityFadeKey
import com.mochyy.mochymusic.constants.FirmaKeepPlayerScreenAwakeKey
import com.mochyy.mochymusic.constants.FirmaLyricsV2Style
import com.mochyy.mochymusic.constants.FirmaLyricsV2StyleKey
import com.mochyy.mochymusic.constants.FirmaMiniPlayerStyle
import com.mochyy.mochymusic.constants.FirmaMiniPlayerStyleKey
import com.mochyy.mochymusic.constants.FirmaPlayerBackgroundStyle
import com.mochyy.mochymusic.constants.FirmaPlayerBackgroundStyleKey
import com.mochyy.mochymusic.constants.FirmaPureBlackKey
import com.mochyy.mochymusic.constants.FirmaRandomThemeKey
import com.mochyy.mochymusic.constants.FirmaShowCodecOnPlayerKey
import com.mochyy.mochymusic.constants.FirmaShowHomeCategoryChipsKey
import com.mochyy.mochymusic.constants.FirmaShowTagsInLibraryKey
import com.mochyy.mochymusic.constants.FirmaSliderStyle
import com.mochyy.mochymusic.constants.FirmaSliderStyleKey
import com.mochyy.mochymusic.constants.CoverDoubleTap
import com.mochyy.mochymusic.constants.CoverDoubleTapKey
import com.mochyy.mochymusic.constants.SeekBarStyleKey
import com.mochyy.mochymusic.ui.component.SeekBarStyle
import com.mochyy.mochymusic.constants.FirmaUseUnifiedDockKey
import com.mochyy.mochymusic.constants.FirmaVideoWallpaperEnabledKey
import com.mochyy.mochymusic.constants.FirmaVideoWallpaperLandscapeUriKey
import com.mochyy.mochymusic.constants.FirmaVideoWallpaperOpacityKey
import com.mochyy.mochymusic.constants.FirmaVideoWallpaperUriKey
import com.mochyy.mochymusic.constants.FirmaVisualizerStyle
import com.mochyy.mochymusic.constants.FirmaVisualizerStyleKey
import com.mochyy.mochymusic.constants.FirmaVisualizerSwipeKey
import com.mochyy.mochymusic.constants.FirmaWallpaperEnabledKey
import com.mochyy.mochymusic.constants.FirmaWallpaperLandscapeUriKey
import com.mochyy.mochymusic.constants.FirmaWallpaperOpacityKey
import com.mochyy.mochymusic.constants.FirmaWallpaperUriKey
import com.mochyy.mochymusic.constants.GridItemSize
import com.mochyy.mochymusic.constants.GridItemsSizeKey
import com.mochyy.mochymusic.constants.HidePlayerThumbnailKey
import com.mochyy.mochymusic.constants.LyricsClickKey
import com.mochyy.mochymusic.constants.LyricsLineSpacingKey
import com.mochyy.mochymusic.constants.LyricsScrollKey
import com.mochyy.mochymusic.constants.LyricsStandardBlurKey
import com.mochyy.mochymusic.constants.LyricsTextPositionKey
import com.mochyy.mochymusic.constants.LyricsTextSizeKey
import com.mochyy.mochymusic.constants.MiniPlayerBackgroundStyleKey
import com.mochyy.mochymusic.constants.PlayerButtonsStyle
import com.mochyy.mochymusic.constants.PlayerButtonsStyleKey
import com.mochyy.mochymusic.constants.PlayerStyle
import com.mochyy.mochymusic.constants.PlayerStyleKey
import com.mochyy.mochymusic.constants.RotatingThumbnailKey
import com.mochyy.mochymusic.constants.ShowArtistBackgroundVideoKey
import com.mochyy.mochymusic.constants.ShowArtistVideoKey
import com.mochyy.mochymusic.constants.ShowCachedPlaylistKey
import com.mochyy.mochymusic.constants.ShowCommentButtonKey
import com.mochyy.mochymusic.constants.ShowDownloadedPlaylistKey
import com.mochyy.mochymusic.constants.ShowLikedPlaylistKey
import com.mochyy.mochymusic.constants.ShowTopPlaylistKey
import com.mochyy.mochymusic.constants.SlimNavBarKey
import com.mochyy.mochymusic.constants.SwipeSensitivityKey
import com.mochyy.mochymusic.constants.SwipeThumbnailKey
import com.mochyy.mochymusic.constants.ThumbnailCornerRadiusKey
import com.mochyy.mochymusic.constants.UseLyricsV2Key
import com.mochyy.mochymusic.ui.screens.DarkMode
import com.mochyy.mochymusic.ui.screens.LyricsPosition
import com.mochyy.mochymusic.ui.screens.NavigationTab
import com.mochyy.mochymusic.ui.screens.gesture.BgFineTune
import com.mochyy.mochymusic.ui.screens.gesture.BgHeroActions
import com.mochyy.mochymusic.ui.screens.gesture.BgHeroButton
import com.mochyy.mochymusic.ui.screens.gesture.BgHeroPreview
import com.mochyy.mochymusic.ui.screens.gesture.BgIconTile
import com.mochyy.mochymusic.ui.screens.gesture.BgLookControls
import com.mochyy.mochymusic.ui.screens.gesture.BgMoodPills
import com.mochyy.mochymusic.ui.screens.gesture.BgPanelColors
import com.mochyy.mochymusic.ui.screens.gesture.BgPanelLabel
import com.mochyy.mochymusic.ui.screens.gesture.BgSlider
import com.mochyy.mochymusic.ui.screens.gesture.CanvasBackgroundPanel
import com.mochyy.mochymusic.ui.screens.gesture.nearly
import com.mochyy.mochymusic.ui.theme.BgLive
import com.mochyy.mochymusic.ui.theme.CustomBackgroundStore
import com.mochyy.mochymusic.utils.rememberEnumPreference
import com.mochyy.mochymusic.utils.rememberPreference
import kotlin.math.roundToInt

private fun PlayerStyle.supportsOpenTuneBackground(): Boolean =
    this == PlayerStyle.FLAGSHIP || this == PlayerStyle.OPEN_CLASSIC || this == PlayerStyle.OPEN_MATRIX || this == PlayerStyle.GLASS || this == PlayerStyle.AURORA

@Composable
fun FirmaColorSection(onOpenPalettes: () -> Unit) {
    val cover = rememberFirmaSampleCover()
    val (dynamicColor, setDynamicColor) = rememberPreference(FirmaDynamicThemeKey, defaultValue = false)
    val (randomTheme, setRandomTheme) = rememberPreference(FirmaRandomThemeKey, defaultValue = false)
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        FirmaSectionHeading(stringResource(R.string.ap_section_color))
        FirmaEffectCard(
            title = stringResource(R.string.ap_dynamic_color),
            checked = dynamicColor,
            onCheckedChange = setDynamicColor,
            canReset = dynamicColor,
            onReset = { setDynamicColor(false) },
            preview = { onScreen -> FirmaColorPreview(dynamicColor, cover, onScreen) },
        ) {
            Text(stringResource(R.string.ap_dynamic_color_desc), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            FirmaMiniActionPill(
                label = stringResource(R.string.ap_open_palettes),
                selected = false,
                onClick = onOpenPalettes,
            )
        }
        FirmaEffectCard(
            title = stringResource(R.string.ap_random_theme),
            checked = randomTheme,
            onCheckedChange = setRandomTheme,
            canReset = randomTheme,
            onReset = { setRandomTheme(false) },
            preview = { onScreen -> FirmaColorPreview(randomTheme, cover, onScreen) },
        ) {
            Text(stringResource(R.string.ap_random_theme_desc), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun FirmaDarkModeSection() {
    val (darkMode, setDarkMode) = rememberEnumPreference(DarkModeKey, defaultValue = DarkMode.AUTO)
    val (pureBlack, setPureBlack) = rememberPreference(FirmaPureBlackKey, defaultValue = false)
    val systemDark = isSystemInDarkTheme()
    val effectiveDark = when (darkMode) {
        DarkMode.ON -> true
        DarkMode.OFF -> false
        DarkMode.AUTO -> systemDark
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        FirmaSectionHeading(stringResource(R.string.ap_section_dark))
        FirmaEffectCard(
            title = stringResource(R.string.ap_pure_black),
            checked = pureBlack,
            onCheckedChange = setPureBlack,
            canReset = pureBlack || darkMode != DarkMode.AUTO,
            onReset = {
                setPureBlack(false)
                setDarkMode(DarkMode.AUTO)
            },
            preview = { onScreen -> FirmaDarkPreview(effectiveDark, pureBlack, onScreen) },
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FirmaMiniActionPill(stringResource(R.string.ap_dark_auto), darkMode == DarkMode.AUTO, { setDarkMode(DarkMode.AUTO) })
                FirmaMiniActionPill(stringResource(R.string.ap_dark_light), darkMode == DarkMode.OFF, { setDarkMode(DarkMode.OFF) })
                FirmaMiniActionPill(stringResource(R.string.ap_dark_dark), darkMode == DarkMode.ON, { setDarkMode(DarkMode.ON) })
            }
            Text(stringResource(R.string.ap_pure_black_desc), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun FirmaBlurSection() {
    val (disableBlur, setDisableBlur) = rememberPreference(FirmaDisableBlurKey, defaultValue = false)
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        FirmaSectionHeading(stringResource(R.string.ap_section_blur))
        FirmaEffectCard(
            title = stringResource(R.string.ap_disable_blur),
            checked = disableBlur,
            onCheckedChange = setDisableBlur,
            canReset = disableBlur,
            onReset = { setDisableBlur(false) },
            preview = { onScreen -> FirmaBlurPreview(disableBlur, onScreen) },
        ) {
            Text(stringResource(R.string.ap_disable_blur_desc), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun FirmaWallpaperSection() {
    val context = LocalContext.current
    val (imgEnabled, setImgEnabled) = rememberPreference(FirmaWallpaperEnabledKey, defaultValue = false)
    val (imgPortrait, setImgPortrait) = rememberPreference(FirmaWallpaperUriKey, defaultValue = "")
    val (imgLandscape, setImgLandscape) = rememberPreference(FirmaWallpaperLandscapeUriKey, defaultValue = "")
    val (imgOpacity, setImgOpacity) = rememberPreference(FirmaWallpaperOpacityKey, defaultValue = 0.35f)
    val (vidEnabled, setVidEnabled) = rememberPreference(FirmaVideoWallpaperEnabledKey, defaultValue = false)
    val (vidPortrait, setVidPortrait) = rememberPreference(FirmaVideoWallpaperUriKey, defaultValue = "")
    val (vidLandscape, setVidLandscape) = rememberPreference(FirmaVideoWallpaperLandscapeUriKey, defaultValue = "")
    val (vidOpacity, setVidOpacity) = rememberPreference(FirmaVideoWallpaperOpacityKey, defaultValue = 0.35f)

    fun persist(uri: android.net.Uri?) {
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
    }
    val pickImgPortrait = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        persist(uri)
        if (uri != null) {
            setImgPortrait(uri.toString())
            setImgEnabled(true)
            setVidEnabled(false)
        }
    }
    val pickImgLandscape = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        persist(uri)
        if (uri != null) {
            setImgLandscape(uri.toString())
            setImgEnabled(true)
            setVidEnabled(false)
        }
    }
    val pickVidPortrait = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        persist(uri)
        if (uri != null) {
            setVidPortrait(uri.toString())
            setImgEnabled(false)
            setVidEnabled(true)
        }
    }
    val pickVidLandscape = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        persist(uri)
        if (uri != null) {
            setVidLandscape(uri.toString())
            setImgEnabled(false)
            setVidEnabled(true)
        }
    }

    // the photo or the video, whichever is on; the panel edits one at a time so they never pile up on Home
    var video by rememberSaveable { mutableStateOf(vidEnabled && !imgEnabled) }
    val appWallpaper by CustomBackgroundStore.config.collectAsState()
    val live = appWallpaper.enabled && appWallpaper.live != BgLive.NONE
    val enabled = if (live) true else if (video) vidEnabled else imgEnabled
    val portrait = if (video) vidPortrait else imgPortrait
    val landscape = if (video) vidLandscape else imgLandscape
    val opacity = if (video) vidOpacity else imgOpacity
    val setOpacity = if (video) setVidOpacity else setImgOpacity
    fun turn(on: Boolean, toVideo: Boolean = video) {
        if (live) CustomBackgroundStore.leaveLive(context)
        setImgEnabled(on && !toVideo)
        setVidEnabled(on && toVideo)
    }
    fun pickPortrait() {
        if (video) pickVidPortrait.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))
        else pickImgPortrait.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }
    fun pickLandscape() {
        if (video) pickVidLandscape.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))
        else pickImgLandscape.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }

    val scheme = MaterialTheme.colorScheme
    val colors = BgPanelColors(
        tile = scheme.surfaceContainerHighest,
        text = scheme.onSurface,
        sub = scheme.onSurfaceVariant,
        accent = scheme.primary,
        pickedBg = scheme.primary,
        pickedText = scheme.onPrimary,
    )
    val moods = listOf(0.2f, 0.35f, 0.6f, 1f)

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        FirmaSectionHeading(stringResource(R.string.ap_section_wallpaper), stringResource(R.string.ap_wallpaper_video_note))
        Column(
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(28.dp))
                .background(scheme.surfaceContainer)
                .padding(16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = stringResource(R.string.cbg_mode_image),
                    style = MaterialTheme.typography.titleMedium,
                    color = scheme.onSurface,
                    modifier = Modifier.weight(1f).padding(end = 12.dp),
                )
                Switch(
                    checked = enabled,
                    onCheckedChange = { turn(it) },
                    colors = SwitchDefaults.colors(checkedTrackColor = scheme.primary, checkedThumbColor = scheme.onPrimary),
                )
            }

            val shownUri = portrait.ifBlank { landscape }
            if (!live) BgHeroPreview(
                model = shownUri.ifBlank { null },
                imageAlpha = opacity,
                base = scheme.background,
                ink = scheme.onBackground,
                card = scheme.surfaceContainer,
            ) {
                BgHeroActions {
                    BgHeroButton(
                        label = stringResource(if (shownUri.isBlank()) R.string.ap_wallpaper_pick else R.string.cbg_change),
                        icon = R.drawable.insert_photo,
                        primary = true,
                        onClick = { if (portrait.isBlank() && landscape.isNotBlank()) pickLandscape() else pickPortrait() },
                    )
                    if (shownUri.isNotBlank()) {
                        BgHeroButton(
                            label = stringResource(R.string.ap_wallpaper_clear),
                            icon = R.drawable.hide_image,
                            primary = false,
                            onClick = {
                                if (video) { setVidPortrait(""); setVidLandscape("") } else { setImgPortrait(""); setImgLandscape("") }
                            },
                        )
                    }
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Max),
            ) {
                BgIconTile(
                    label = stringResource(R.string.cbg_photo),
                    icon = R.drawable.image,
                    selected = !live && !video,
                    colors = colors,
                    onClick = {
                        turn(enabled, toVideo = false)
                        video = false
                    },
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                )
                BgIconTile(
                    label = stringResource(R.string.cbg_video),
                    icon = R.drawable.videocam,
                    selected = !live && video,
                    colors = colors,
                    onClick = {
                        turn(enabled, toVideo = true)
                        video = true
                    },
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                )
                BgIconTile(
                    label = stringResource(R.string.cbg_source_canvas),
                    icon = R.drawable.slow_motion_video,
                    selected = live,
                    colors = colors,
                    onClick = { if (!live) CustomBackgroundStore.goLive(context, BgLive.SONG) },
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                )
            }

            if (live) {
                CanvasBackgroundPanel(colors)
                BgLookControls(appWallpaper, colors)
                return@Column
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FirmaMiniActionPill(stringResource(R.string.ap_wallpaper_portrait), portrait.isNotEmpty(), ::pickPortrait)
                FirmaMiniActionPill(stringResource(R.string.ap_wallpaper_landscape), landscape.isNotEmpty(), ::pickLandscape)
            }

            BgPanelLabel(stringResource(R.string.cbg_mood), colors)
            BgMoodPills(
                labels = listOf(
                    stringResource(R.string.cbg_mood_soft),
                    stringResource(R.string.cbg_mood_balanced),
                    stringResource(R.string.cbg_mood_vivid),
                    stringResource(R.string.cbg_mood_full),
                ),
                selectedIndex = moods.indexOfFirst { nearly(it, opacity) },
                colors = colors,
                onSelect = { setOpacity(moods[it]) },
            )
            BgFineTune(
                summary = stringResource(R.string.ap_wallpaper_opacity) + " " +
                    stringResource(R.string.ap_opacity_value, (opacity * 100f).roundToInt()),
                colors = colors,
            ) {
                BgSlider(stringResource(R.string.ap_wallpaper_opacity), opacity, 0.05f..1f, colors) { setOpacity(it) }
            }
        }
    }
}

@Composable
fun FirmaInactivitySection() {
    val (fade, setFade) = rememberPreference(FirmaHomeInactivityFadeKey, defaultValue = false)
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        FirmaSectionHeading(stringResource(R.string.ap_section_inactivity))
        FirmaEffectCard(
            title = stringResource(R.string.ap_inactivity_fade),
            checked = fade,
            onCheckedChange = setFade,
            canReset = fade,
            onReset = { setFade(false) },
            preview = { onScreen -> FirmaInactivityPreview(fade, onScreen) },
        ) {
            Text(stringResource(R.string.ap_inactivity_fade_desc), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun FirmaNavBarSection() {
    val (unifiedDock, setUnifiedDock) = rememberPreference(FirmaUseUnifiedDockKey, defaultValue = false)
    val (slimNav, setSlimNav) = rememberPreference(SlimNavBarKey, defaultValue = false)
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        FirmaSectionHeading(stringResource(R.string.ap_section_nav))
        FirmaEffectCard(
            title = stringResource(R.string.ap_unified_dock),
            checked = unifiedDock,
            onCheckedChange = setUnifiedDock,
            canReset = unifiedDock,
            onReset = { setUnifiedDock(false) },
            preview = { onScreen -> FirmaNavBarPreview(unifiedDock, slimNav, onScreen) },
        ) {
            Text(stringResource(R.string.ap_unified_dock_desc), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        FirmaEffectCard(
            title = stringResource(R.string.ap_slim_nav),
            checked = slimNav,
            onCheckedChange = setSlimNav,
            canReset = slimNav,
            onReset = { setSlimNav(false) },
            preview = { onScreen -> FirmaNavBarPreview(unifiedDock, slimNav, onScreen) },
        ) {
            Text(stringResource(R.string.ap_slim_nav_desc), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun FirmaMiniPlayerSection() {
    val cover = rememberFirmaSampleCover()
    val (styleRaw, setStyleRaw) = rememberPreference(FirmaMiniPlayerStyleKey, defaultValue = FirmaMiniPlayerStyle.PILL.name)
    val style = runCatching { FirmaMiniPlayerStyle.valueOf(styleRaw) }.getOrDefault(FirmaMiniPlayerStyle.PILL)
    val (dynamicColor, setDynamicColor) = rememberPreference(FirmaDynamicMiniPlayerColorKey, defaultValue = false)
    val (bgStyle, setBgStyle) = rememberPreference(MiniPlayerBackgroundStyleKey, defaultValue = "DEFAULT")
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        FirmaStylePagerSection(
            title = stringResource(R.string.ap_section_mini),
            items = FirmaMiniPlayerStyle.entries,
            selected = style,
            defaultValue = FirmaMiniPlayerStyle.PILL,
            labelOf = {
                stringResource(
                    when (it) {
                        FirmaMiniPlayerStyle.PILL -> R.string.ap_mini_pill
                        FirmaMiniPlayerStyle.CARD -> R.string.ap_mini_card
                        FirmaMiniPlayerStyle.GLASS -> R.string.ap_mini_glass
                        FirmaMiniPlayerStyle.COMPACT -> R.string.ap_mini_compact
                        FirmaMiniPlayerStyle.GLOW_ANIMATED -> R.string.ap_mini_glow
                    },
                )
            },
            onSelect = { setStyleRaw(it.name) },
        ) { item, onScreen -> FirmaMiniPlayerPreview(item, dynamicColor, cover, onScreen) }
        FirmaEffectCard(
            title = stringResource(R.string.ap_mini_dynamic_color),
            checked = dynamicColor,
            onCheckedChange = setDynamicColor,
            canReset = dynamicColor || bgStyle != "DEFAULT",
            onReset = { setDynamicColor(false); setBgStyle("DEFAULT") },
            preview = { onScreen -> FirmaMiniPlayerPreview(style, dynamicColor, cover, onScreen) },
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FirmaMiniActionPill(stringResource(R.string.ap_mini_bg_default), bgStyle == "DEFAULT", { setBgStyle("DEFAULT") })
                FirmaMiniActionPill(stringResource(R.string.ap_mini_bg_gradient), bgStyle == "GRADIENT", { setBgStyle("GRADIENT") })
                FirmaMiniActionPill(stringResource(R.string.ap_mini_bg_blur), bgStyle == "BLUR", { setBgStyle("BLUR") })
            }
        }
    }
}

@Composable
fun FirmaPlayerBackgroundSection() {
    val cover = rememberFirmaSampleCover()
    val playerStyle by rememberEnumPreference(PlayerStyleKey, defaultValue = PlayerStyle.FLAGSHIP)
    val supported = playerStyle.supportsOpenTuneBackground()
    val (bgRaw, setBgRaw) = rememberPreference(FirmaPlayerBackgroundStyleKey, defaultValue = FirmaPlayerBackgroundStyle.DEFAULT.name)
    val bgStyle = runCatching { FirmaPlayerBackgroundStyle.valueOf(bgRaw) }.getOrDefault(FirmaPlayerBackgroundStyle.DEFAULT)
    FirmaStylePagerSection(
        title = stringResource(R.string.ap_section_player_bg),
        items = FirmaPlayerBackgroundStyle.entries,
        selected = bgStyle,
        defaultValue = FirmaPlayerBackgroundStyle.DEFAULT,
        enabled = supported,
        disabledHint = stringResource(R.string.ap_style_hint, "Flagship / Classic / Glass / Aurora / Matrix"),
        labelOf = {
            stringResource(
                when (it) {
                    FirmaPlayerBackgroundStyle.DEFAULT -> R.string.ap_pbg_default
                    FirmaPlayerBackgroundStyle.GRADIENT -> R.string.ap_pbg_gradient
                    FirmaPlayerBackgroundStyle.CUSTOM -> R.string.ap_pbg_custom
                    FirmaPlayerBackgroundStyle.BLUR -> R.string.ap_pbg_blur
                    FirmaPlayerBackgroundStyle.COLORING -> R.string.ap_pbg_coloring
                    FirmaPlayerBackgroundStyle.BLUR_GRADIENT -> R.string.ap_pbg_blur_gradient
                    FirmaPlayerBackgroundStyle.GLOW -> R.string.ap_pbg_glow
                    FirmaPlayerBackgroundStyle.GLOW_ANIMATED -> R.string.ap_pbg_glow_animated
                },
            )
        },
        onSelect = { setBgRaw(it.name) },
    ) { item, onScreen -> FirmaPlayerBgPreview(item, cover, onScreen) }
}

@Composable
fun FirmaSliderSection() {
    // the same setting every player reads: the app's own bar plus the twelve Dezzy ones
    val (saved, setSaved) = rememberEnumPreference(SeekBarStyleKey, defaultValue = SeekBarStyle.DEFAULT)
    val items = remember { listOf(SeekBarStyle.DEFAULT) + SeekBarStyle.entries.filter { it.isDezzy } }
    FirmaStylePagerSection(
        title = stringResource(R.string.ap_section_slider),
        items = items,
        selected = if (saved in items) saved else SeekBarStyle.DEFAULT,
        defaultValue = SeekBarStyle.DEFAULT,
        labelOf = { stringResource(it.labelRes) },
        onSelect = { setSaved(it) },
    ) { item, onScreen -> FirmaSeekBarPreview(item, onScreen) }
}

@Composable
fun FirmaButtonsSection() {
    val (buttonsStyle, setButtonsStyle) = rememberEnumPreference(PlayerButtonsStyleKey, defaultValue = PlayerButtonsStyle.DEFAULT)
    FirmaStylePagerSection(
        title = stringResource(R.string.ap_section_buttons),
        items = PlayerButtonsStyle.entries,
        selected = buttonsStyle,
        defaultValue = PlayerButtonsStyle.DEFAULT,
        labelOf = {
            stringResource(
                when (it) {
                    PlayerButtonsStyle.DEFAULT -> R.string.ap_btn_default
                    PlayerButtonsStyle.PRIMARY -> R.string.ap_btn_primary
                    PlayerButtonsStyle.TERTIARY -> R.string.ap_btn_tertiary
                },
            )
        },
        onSelect = setButtonsStyle,
    ) { item, onScreen -> FirmaButtonsPreview(item, onScreen) }
}

@Composable
fun FirmaArtworkSection(onOpenMyPlayers: () -> Unit = {}) {
    val cover = rememberFirmaSampleCover()
    val (radius, setRadius) = rememberPreference(ThumbnailCornerRadiusKey, defaultValue = 25f)
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        FirmaSectionHeading(stringResource(R.string.ap_section_artwork))
        FirmaSliderCard(
            title = stringResource(R.string.ap_cover_radius),
            value = radius,
            valueRange = 0f..45f,
            valueText = stringResource(R.string.ap_cover_radius_value, radius.roundToInt()),
            defaultValue = 25f,
            onValueChange = setRadius,
            preview = { onScreen -> FirmaArtworkPreview(false, false, true, radius, cover, onScreen) },
        )
        // the same setting Mochy's player settings change: what a double tap on the cover does
        val (doubleTap, setDoubleTap) = rememberEnumPreference(CoverDoubleTapKey, defaultValue = CoverDoubleTap.PAUSE)
        FirmaStylePagerSection(
            title = stringResource(R.string.player_double_tap_cover),
            items = CoverDoubleTap.entries,
            selected = doubleTap,
            defaultValue = CoverDoubleTap.PAUSE,
            labelOf = {
                stringResource(
                    when (it) {
                        CoverDoubleTap.PAUSE -> R.string.player_double_tap_pause
                        CoverDoubleTap.LIKE -> R.string.player_double_tap_like
                        CoverDoubleTap.NOTHING -> R.string.player_double_tap_nothing
                    },
                )
            },
            onSelect = setDoubleTap,
        ) { item, _ ->
            androidx.compose.foundation.layout.Box(
                Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface),
                contentAlignment = Alignment.Center,
            ) {
                if (item != CoverDoubleTap.NOTHING) {
                    androidx.compose.material3.Icon(
                        painter = androidx.compose.ui.res.painterResource(
                            if (item == CoverDoubleTap.LIKE) R.drawable.ic_untitled_heart else R.drawable.ic_untitled_pause,
                        ),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(28.dp),
                    )
                }
            }
        }
        // the designs saved or received for the players with pieces to swap, the same page Mochy's player settings open
        FirmaMiniActionPill(label = stringResource(R.string.pe_my_players), onClick = onOpenMyPlayers)
    }
}

@Composable
fun FirmaCanvasSection() {
    val cover = rememberFirmaSampleCover()
    val (songRaw, setSongRaw) = rememberPreference(FirmaCanvasModeKey, defaultValue = FirmaCanvasMode.APPLE_WITH_FALLBACK.name)
    val (artistRaw, setArtistRaw) = rememberPreference(FirmaArtistCanvasModeKey, defaultValue = FirmaCanvasMode.APPLE_WITH_FALLBACK.name)
    val songMode = runCatching { FirmaCanvasMode.valueOf(songRaw) }.getOrDefault(FirmaCanvasMode.APPLE_WITH_FALLBACK)
    val artistMode = runCatching { FirmaCanvasMode.valueOf(artistRaw) }.getOrDefault(FirmaCanvasMode.APPLE_WITH_FALLBACK)
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        FirmaStylePagerSection(
            title = stringResource(R.string.ap_canvas_song),
            items = FirmaCanvasMode.entries,
            selected = songMode,
            defaultValue = FirmaCanvasMode.APPLE_WITH_FALLBACK,
            labelOf = { canvasLabel(it) },
            onSelect = { setSongRaw(it.name) },
        ) { item, onScreen -> FirmaSimpleTogglePreview(item != FirmaCanvasMode.NONE, cover, onScreen) }
        FirmaStylePagerSection(
            title = stringResource(R.string.ap_canvas_artist),
            items = FirmaCanvasMode.entries,
            selected = artistMode,
            defaultValue = FirmaCanvasMode.APPLE_WITH_FALLBACK,
            labelOf = { canvasLabel(it) },
            onSelect = { setArtistRaw(it.name) },
        ) { item, onScreen -> FirmaSimpleTogglePreview(item != FirmaCanvasMode.NONE, cover, onScreen) }
    }
}

@Composable
private fun canvasLabel(mode: FirmaCanvasMode): String = stringResource(
    when (mode) {
        FirmaCanvasMode.APPLE_WITH_FALLBACK -> R.string.ap_canvas_apple_fb
        FirmaCanvasMode.APPLE -> R.string.ap_canvas_apple
        FirmaCanvasMode.SPOTIFY_WITH_FALLBACK -> R.string.ap_canvas_spotify_fb
        FirmaCanvasMode.SPOTIFY -> R.string.ap_canvas_spotify
        FirmaCanvasMode.NONE -> R.string.ap_canvas_none
    },
)

@Composable
fun FirmaPlayerExtrasSection() {
    val cover = rememberFirmaSampleCover()
    val (keepAwake, setKeepAwake) = rememberPreference(FirmaKeepPlayerScreenAwakeKey, defaultValue = false)
    val (hideStatus, setHideStatus) = rememberPreference(FirmaHideStatusBarOnFullscreenKey, defaultValue = false)
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        FirmaSectionHeading(stringResource(R.string.ap_section_player_extras))
        FirmaEffectCard(stringResource(R.string.ap_keep_awake), keepAwake, setKeepAwake, canReset = keepAwake, onReset = { setKeepAwake(false) }, preview = { onScreen -> FirmaSimpleTogglePreview(keepAwake, cover, onScreen) })
        FirmaEffectCard(stringResource(R.string.ap_hide_status_bar), hideStatus, setHideStatus, canReset = hideStatus, onReset = { setHideStatus(false) }, preview = { onScreen -> FirmaSimpleTogglePreview(hideStatus, cover, onScreen) })
    }
}

@Composable
fun FirmaVisualizerSection() {
    val (swipe, setSwipe) = rememberPreference(FirmaVisualizerSwipeKey, defaultValue = true)
    val (styleRaw, setStyleRaw) = rememberPreference(FirmaVisualizerStyleKey, defaultValue = FirmaVisualizerStyle.BARS.name)
    val style = runCatching { FirmaVisualizerStyle.valueOf(styleRaw) }.getOrDefault(FirmaVisualizerStyle.BARS)
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        FirmaStylePagerSection(
            title = stringResource(R.string.ap_section_visualizer),
            items = FirmaVisualizerStyle.entries,
            selected = style,
            defaultValue = FirmaVisualizerStyle.BARS,
            labelOf = {
                stringResource(
                    when (it) {
                        FirmaVisualizerStyle.BARS -> R.string.ap_vis_bars
                        FirmaVisualizerStyle.WAVE -> R.string.ap_vis_wave
                        FirmaVisualizerStyle.MIRROR -> R.string.ap_vis_mirror
                        FirmaVisualizerStyle.DOTS -> R.string.ap_vis_dots
                    },
                )
            },
            onSelect = { setStyleRaw(it.name) },
        ) { item, onScreen -> FirmaVisualizerPreview(item, onScreen) }
        FirmaEffectCard(
            title = stringResource(R.string.ap_vis_swipe),
            checked = swipe,
            onCheckedChange = setSwipe,
            canReset = !swipe,
            onReset = { setSwipe(true) },
            preview = { onScreen -> FirmaVisualizerPreview(style, onScreen) },
        )
    }
}

/** Tarjeta común de Letras (solo controles con lector real conectado; Letras V2 queda documentada en el informe). */
@Composable
fun FirmaLyricsV2SharedSection() {
    val (size, setSize) = rememberPreference(LyricsTextSizeKey, defaultValue = 26f)
    val (spacing, setSpacing) = rememberPreference(LyricsLineSpacingKey, defaultValue = 1.3f)
    val (appleBlur, setAppleBlur) = rememberPreference(AppleMusicLyricsBlurKey, defaultValue = true)
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Spacer(Modifier.height(20.dp))
        FirmaSectionHeading(stringResource(R.string.ap_section_lyrics_v2))
        FirmaSliderCard(
            title = stringResource(R.string.ap_lyrics_size),
            value = size,
            valueRange = 18f..36f,
            valueText = stringResource(R.string.ap_lyrics_size_value, size.roundToInt()),
            defaultValue = 26f,
            onValueChange = setSize,
            preview = { onScreen -> FirmaLyricsV2Preview(FirmaLyricsV2Style.LIQUID_FLOW, LyricsPosition.CENTER, size, onScreen) },
        )
        FirmaSliderCard(
            title = stringResource(R.string.ap_lyrics_spacing),
            value = spacing,
            valueRange = 1.0f..2.0f,
            valueText = "${"%.1f".format(spacing)}x",
            defaultValue = 1.3f,
            onValueChange = setSpacing,
            preview = { onScreen -> FirmaLyricsV2Preview(FirmaLyricsV2Style.LIQUID_FLOW, LyricsPosition.CENTER, size, onScreen) },
        )
        FirmaEffectCard(
            title = stringResource(R.string.ap_lyrics_apple_blur),
            checked = appleBlur,
            onCheckedChange = setAppleBlur,
            canReset = !appleBlur,
            onReset = { setAppleBlur(true) },
            preview = { onScreen -> FirmaLyricsV2Preview(FirmaLyricsV2Style.LIQUID_FLOW, LyricsPosition.CENTER, size, onScreen) },
        )
    }
}

@Composable
fun FirmaHomeAndLibrarySection() {
    val (openTab, setOpenTab) = rememberEnumPreference(DefaultOpenTabKey, defaultValue = NavigationTab.HOME)
    val (gridSize, setGridSize) = rememberEnumPreference(GridItemsSizeKey, defaultValue = GridItemSize.BIG)
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        FirmaSectionHeading(stringResource(R.string.ap_section_home_lib))
        FirmaEffectCard(
            title = stringResource(R.string.ap_open_tab),
            checked = gridSize == GridItemSize.BIG,
            onCheckedChange = { setGridSize(if (it) GridItemSize.BIG else GridItemSize.SMALL) },
            canReset = openTab != NavigationTab.HOME || gridSize != GridItemSize.BIG,
            onReset = { setOpenTab(NavigationTab.HOME); setGridSize(GridItemSize.BIG) },
            preview = { onScreen -> FirmaGridPreview(gridSize, onScreen) },
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                FirmaMiniActionPill(stringResource(R.string.ap_tab_home), openTab == NavigationTab.HOME, { setOpenTab(NavigationTab.HOME) })
                FirmaMiniActionPill(stringResource(R.string.ap_tab_search), openTab == NavigationTab.SEARCH, { setOpenTab(NavigationTab.SEARCH) })
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FirmaMiniActionPill(stringResource(R.string.ap_grid_big), gridSize == GridItemSize.BIG, { setGridSize(GridItemSize.BIG) })
                FirmaMiniActionPill(stringResource(R.string.ap_grid_small), gridSize == GridItemSize.SMALL, { setGridSize(GridItemSize.SMALL) })
            }
        }
    }
}

@Composable
fun FirmaAutoPlaylistsSection() {
    val cover = rememberFirmaSampleCover()
    val (liked, setLiked) = rememberPreference(ShowLikedPlaylistKey, defaultValue = true)
    val (downloaded, setDownloaded) = rememberPreference(ShowDownloadedPlaylistKey, defaultValue = true)
    val (top, setTop) = rememberPreference(ShowTopPlaylistKey, defaultValue = true)
    val (cached, setCached) = rememberPreference(ShowCachedPlaylistKey, defaultValue = true)
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        FirmaSectionHeading(stringResource(R.string.ap_section_auto_pl))
        FirmaEffectCard(stringResource(R.string.ap_pl_liked), liked, setLiked, canReset = !liked, onReset = { setLiked(true) }, preview = { onScreen -> FirmaSimpleTogglePreview(liked, cover, onScreen) })
        FirmaEffectCard(stringResource(R.string.ap_pl_downloaded), downloaded, setDownloaded, canReset = !downloaded, onReset = { setDownloaded(true) }, preview = { onScreen -> FirmaSimpleTogglePreview(downloaded, cover, onScreen) })
        FirmaEffectCard(stringResource(R.string.ap_pl_top), top, setTop, canReset = !top, onReset = { setTop(true) }, preview = { onScreen -> FirmaSimpleTogglePreview(top, cover, onScreen) })
        FirmaEffectCard(stringResource(R.string.ap_pl_cached), cached, setCached, canReset = !cached, onReset = { setCached(true) }, preview = { onScreen -> FirmaSimpleTogglePreview(cached, cover, onScreen) })
    }
}

@Composable
fun FirmaArtistProfileSection() {
    val cover = rememberFirmaSampleCover()
    val (video, setVideo) = rememberPreference(ShowArtistVideoKey, defaultValue = true)
    val (bgVideo, setBgVideo) = rememberPreference(ShowArtistBackgroundVideoKey, defaultValue = true)
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        FirmaSectionHeading(stringResource(R.string.ap_section_artist))
        FirmaEffectCard(stringResource(R.string.ap_artist_video), video, setVideo, canReset = !video, onReset = { setVideo(true) }, preview = { onScreen -> FirmaSimpleTogglePreview(video, cover, onScreen) })
        FirmaEffectCard(stringResource(R.string.ap_artist_bg_video), bgVideo, setBgVideo, canReset = !bgVideo, onReset = { setBgVideo(true) }, preview = { onScreen -> FirmaSimpleTogglePreview(bgVideo, cover, onScreen) })
    }
}
