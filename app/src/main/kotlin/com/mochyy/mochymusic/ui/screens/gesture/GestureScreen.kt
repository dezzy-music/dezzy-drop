// GestureScreen.kt

package com.mochyy.mochymusic.ui.screens.gesture

import android.widget.Toast
import androidx.compose.animation.Crossfade
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import com.mochyy.mochymusic.ui.component.statusBarShade
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.annotation.StringRes
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import com.mochyy.mochymusic.LocalPlayerAwareWindowInsets
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.cast.TvStyle
import com.mochyy.mochymusic.constants.CastTvStyleKey
import com.mochyy.mochymusic.constants.HomeStyle
import com.mochyy.mochymusic.constants.HomeStyleKey
import com.mochyy.mochymusic.constants.PlayerStyle
import com.mochyy.mochymusic.constants.PlayerStyleKey
import com.mochyy.mochymusic.constants.PlaylistStyle
import com.mochyy.mochymusic.constants.PlaylistStyleKey
import com.mochyy.mochymusic.constants.SwipeLeftActionKey
import com.mochyy.mochymusic.constants.TimeMachineHomeCardKey
import com.mochyy.mochymusic.constants.SwipeRightActionKey
import com.mochyy.mochymusic.constants.ThumbnailCornerRadiusKey
import com.mochyy.mochymusic.ui.component.DefaultSwipeLeft
import com.mochyy.mochymusic.ui.component.DefaultSwipeRight
import com.mochyy.mochymusic.ui.component.HomeCardCornerRadius
import com.mochyy.mochymusic.ui.component.LocalMenuState
import com.mochyy.mochymusic.ui.component.LocalPlayerBottomSheetState
import com.mochyy.mochymusic.ui.component.SheetIcon
import com.mochyy.mochymusic.ui.component.SheetOptionRow
import com.mochyy.mochymusic.ui.component.SongSwipeAction
import com.mochyy.mochymusic.ui.component.bleedHorizontally
import com.mochyy.mochymusic.ui.screens.audiolab.LabBackButton
import com.mochyy.mochymusic.ui.screens.audiolab.LabCard
import com.mochyy.mochymusic.ui.screens.audiolab.LabColors
import com.mochyy.mochymusic.ui.theme.CircleShape
import com.mochyy.mochymusic.ui.theme.InterFontFamily
import com.mochyy.mochymusic.constants.PlayerSwipeDownAnywhereKey
import com.mochyy.mochymusic.constants.PlayerSwipeUpFollowsKey
import com.mochyy.mochymusic.ui.screens.audiolab.LabToggleRow
import com.mochyy.mochymusic.ui.theme.RoundedCornerShape
import com.mochyy.mochymusic.utils.rememberEnumPreference
import com.mochyy.mochymusic.utils.rememberPreference
import com.mochyy.mochymusic.ui.utils.stableStatusBars
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.drawscope.Stroke
import com.mochyy.mochymusic.ui.component.LocalSettingsScroll
import com.mochyy.mochymusic.ui.component.SettingsHighlight
import com.mochyy.mochymusic.ui.component.SettingsPlacement
import com.mochyy.mochymusic.ui.component.SettingsScroll
import com.mochyy.mochymusic.ui.component.reveal
import com.mochyy.mochymusic.ui.component.SubSettingsSearchBar
import com.mochyy.mochymusic.ui.screens.settings.BottomBarHighlightKey
import com.mochyy.mochymusic.ui.screens.settings.TopBarHighlightKey
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filter

private val CardPadding = 20.dp

// what a search result or the player's "TV style" row points at to land on the TV section
const val TvStylesHighlightKey = "TV styles"

// past this the page stops widening, so a tablet reads like a wide phone; landscape spreads into two columns
private val PageMaxWidth = 680.dp
private val LandscapePageMaxWidth = 1080.dp

private val PageTitleStyleCache = com.mochyy.mochymusic.ui.theme.headingTextStyle(
    TextStyle(fontWeight = FontWeight.Bold, fontSize = 34.sp, lineHeight = 38.sp, letterSpacing = (-0.04).em),
)
private val PageTitleStyle: TextStyle get() = PageTitleStyleCache.current()

@Composable
fun GestureScreen(navController: NavController) = CustomisationScreen(navController)

// Which app face a customise section belongs to (Encargo 76, Parte D1).
enum class CustomiseFace { MOCHY, FIRMA, AMBAS }

// the customize page's parts in order, with what a search or a settings result can find each one by
private enum class CustomiseSection(
    @StringRes val titleRes: Int,
    val keys: List<String>,
    val words: String,
    val face: CustomiseFace,
) {
    // Solo Mochy
    THEME(R.string.customise_theme, listOf("Theme", "Dark mode", "Light mode", "Pure black", "Dezzy", "Custom background", "Fondo propio"), "theme dark light system warm paper pure black oled appearance dezzy background custom wallpaper transparent gallery pinterest clip video vertical", CustomiseFace.MOCHY),
    HOME(R.string.customise_home_styles, listOf("Home styles"), "home styles mochyy listen now hop in hero", CustomiseFace.MOCHY),
    PLAYLIST(R.string.customise_playlist_styles, listOf("Playlist styles"), "playlist styles flow classic minimal header", CustomiseFace.MOCHY),
    ROUNDING(R.string.customise_cover_rounding, listOf("Cover rounding"), "cover rounding corner radius square rounded art", CustomiseFace.MOCHY),
    BLUR(R.string.appearance_blur, listOf("Blur", "Progressive blur", "Blur quality", "Blur strength"), "blur glass frosted progressive flat quality low high strength px", CustomiseFace.MOCHY),
    ELEMENT_BLUR(R.string.customise_element_blur, listOf("Element blur"), "element blur lyrics lines cover zoom titles menus page swipes", CustomiseFace.MOCHY),

    // Solo Dezzy Firma (apariencia de OpenTune con vistas animadas)
    FIRMA_COLOR(R.string.ap_section_color, listOf("Firma color", "Color from cover", "Random palette"), "firma color palette dynamic cover random theme creator", CustomiseFace.FIRMA),
    FIRMA_DARK(R.string.ap_section_dark, listOf("Firma dark mode", "Firma pure black"), "firma dark light system pure black oled", CustomiseFace.FIRMA),
    FIRMA_BLUR(R.string.ap_section_blur, listOf("Firma blur", "Disable blur"), "firma blur disable solid bar", CustomiseFace.FIRMA),
    FIRMA_WALLPAPER(R.string.ap_section_wallpaper, listOf("Firma wallpaper", "Video wallpaper"), "firma wallpaper background image video gallery opacity portrait landscape", CustomiseFace.FIRMA),
    FIRMA_INACTIVITY(R.string.ap_section_inactivity, listOf("Firma inactivity"), "firma inactivity fade dim idle home", CustomiseFace.FIRMA),
    FIRMA_NAV(R.string.ap_section_nav, listOf("Firma bottom bar", "Smart dock", "Slim bar"), "firma dock unified slim nav bar bottom", CustomiseFace.FIRMA),
    FIRMA_MINI(R.string.ap_section_mini, listOf("Firma mini player"), "firma mini player pill card glass compact glow dynamic", CustomiseFace.FIRMA),
    FIRMA_PLAYER_BG(R.string.ap_section_player_bg, listOf("Firma player background"), "firma player background gradient blur glow custom coloring", CustomiseFace.FIRMA),
    FIRMA_SLIDER(R.string.ap_section_slider, listOf("Firma progress bar", "Firma slider"), "firma slider progress bar wavy thick circular neon capsule waveform aurora dotted shooting star", CustomiseFace.FIRMA),
    FIRMA_BUTTONS(R.string.ap_section_buttons, listOf("Firma buttons"), "firma player buttons primary secondary normal", CustomiseFace.FIRMA),
    FIRMA_ARTWORK(R.string.ap_section_artwork, listOf("Firma artwork"), "firma cover artwork hide rotate square radius swipe sensitivity", CustomiseFace.FIRMA),
    FIRMA_CANVAS(R.string.ap_section_canvas, listOf("Firma canvas"), "firma canvas apple spotify animated artwork artist", CustomiseFace.FIRMA),
    FIRMA_PLAYER_EXTRAS(R.string.ap_section_player_extras, listOf("Firma player options"), "firma keep awake comments codec hide status bar", CustomiseFace.FIRMA),
    FIRMA_VISUALIZER(R.string.ap_section_visualizer, listOf("Firma visualizer"), "firma visualizer bars wave mirror dots swipe", CustomiseFace.FIRMA),
    FIRMA_HOME_LIB(R.string.ap_section_home_lib, listOf("Firma home library"), "firma default tab chips tags grid size library home", CustomiseFace.FIRMA),
    FIRMA_AUTO_PL(R.string.ap_section_auto_pl, listOf("Firma auto playlists"), "firma liked downloaded top cached playlist", CustomiseFace.FIRMA),
    FIRMA_ARTIST(R.string.ap_section_artist, listOf("Firma artist profile"), "firma artist video background profile", CustomiseFace.FIRMA),

    // En las dos caras
    ICONS(R.string.customise_icons, listOf("Icons", "App icon"), "icon icons app launcher home screen dezzy d star anime svg material you white black dark transparent", CustomiseFace.AMBAS),
    FONT(R.string.customise_font, listOf(FontHighlightKey), "font typeface ttf otf import system heading subheading global bold italic light customizer 폰트 글꼴", CustomiseFace.AMBAS),
    PLAYER(R.string.customise_player_styles, listOf("Player styles"), "player styles flagship turntable ipod poster timeline lyrics editor customize", CustomiseFace.AMBAS),
    ANIMATION(R.string.appearance_animation, listOf("Animation", "Animation speed"), "animation speed motion transitions off faster slower", CustomiseFace.AMBAS),
    LYRICS(R.string.appearance_lyrics_animation, listOf("Lyrics animation", "Lyrics V2"), "lyrics animation v2 liquid flow spotlight depth 3d chromatic glass geometric typewriter heatmap minimal bounce size spacing blur click scroll", CustomiseFace.AMBAS),
    TOP_BAR(R.string.customise_top_bar, listOf(TopBarHighlightKey), "top bar status bar player clock battery icons hide", CustomiseFace.AMBAS),
    BOTTOM_BAR(R.string.customise_bottom_bar, listOf(BottomBarHighlightKey), "bottom bar navigation bar nav buttons gesture handle back home recents player hide", CustomiseFace.AMBAS),
    GESTURE(R.string.customise_gesture, listOf("Gesture", "Swipe right", "Swipe left", "Swipe down anywhere to close"), "gesture swipe left right slide songs player close down", CustomiseFace.AMBAS),
    TV(R.string.customise_tv_styles, listOf(TvStylesHighlightKey), "tv television chromecast cast screen style lyrics cover polaroid video subtitles subtitled normal", CustomiseFace.AMBAS),
    WIDGETS(R.string.customise_widgets, listOf("Widgets"), "widget widgets home screen launcher style vinyl disc cover lyrics polaroid bar controls recent", CustomiseFace.AMBAS);

    // launcher icons only switch on android 8+, where launchers draw adaptive icons
    val available: Boolean get() = this != ICONS || android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O

    // Part F rule 6: never expose a setting that has no live reader wired yet.
    // These 5 Firma sections stay ready in FirmaCustomiseSections.kt until their player/visualizer engines read them.
    val connected: Boolean
        get() = this !in setOf(
            FIRMA_PLAYER_BG,
            FIRMA_SLIDER,
            FIRMA_BUTTONS,
            FIRMA_CANVAS,
            FIRMA_VISUALIZER,
        )

    fun visibleFor(isFirma: Boolean): Boolean = when (face) {
        CustomiseFace.AMBAS -> true
        CustomiseFace.FIRMA -> isFirma
        CustomiseFace.MOCHY -> !isFirma
    }

    // every word typed has to show up in the section's english words, its names, or its title in the app's language
    fun matches(query: String, shownTitle: String): Boolean {
        val words = query.trim().lowercase().split(' ').filter { it.isNotBlank() }
        if (words.isEmpty()) return true
        val haystack = (this.words + " " + keys.joinToString(" ") + " " + shownTitle).lowercase()
        return words.all { it in haystack }
    }
}

// settings > customisation: adapts cleanly into a two-column layout with safe cutout insets in landscape
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CustomisationScreen(navController: NavController) {
    var query by rememberSaveable { mutableStateOf("") }
    val fontSectionState = rememberFontSectionState()
    val statusTop = WindowInsets.stableStatusBars.asPaddingValues().calculateTopPadding()
    val bottomInset = LocalPlayerAwareWindowInsets.current.asPaddingValues().calculateBottomPadding()
    val direction = LocalLayoutDirection.current
    val sideInsets = WindowInsets.navigationBarsIgnoringVisibility.union(WindowInsets.displayCutout).asPaddingValues()
    val startInset = sideInsets.calculateStartPadding(direction)
    val endInset = sideInsets.calculateEndPadding(direction)
    val titles = CustomiseSection.entries.associateWith { stringResource(it.titleRes) }
    val appFace by rememberEnumPreference(com.mochyy.mochymusic.constants.AppFaceKey, defaultValue = com.mochyy.mochymusic.constants.AppFace.DEZZY)
    val isFirma = appFace == com.mochyy.mochymusic.constants.AppFace.FIRMA
    val shown = CustomiseSection.entries.filter {
        it.available && it.visibleFor(isFirma) && it.connected && it.matches(query, titles.getValue(it))
    }
    val scroll = rememberScrollState()
    val settingsScroll = remember(scroll, statusTop) { SettingsScroll(scroll, statusTop + 16.dp) }

    CompositionLocalProvider(LocalSettingsScroll provides settingsScroll) {
        BoxWithConstraints(
            contentAlignment = Alignment.TopCenter,
            modifier = Modifier
                .fillMaxSize()
                .background(LabColors.Page)
                .statusBarShade(LabColors.Page, statusTop)
                .verticalScroll(scroll),
        ) {
            val landscape = maxWidth > maxHeight && maxWidth >= 600.dp
            Column(
                modifier = Modifier
                    .widthIn(max = if (landscape) LandscapePageMaxWidth else PageMaxWidth)
                    .fillMaxWidth()
                    .padding(
                        start = startInset + CustomisePageMargin,
                        end = endInset + CustomisePageMargin,
                        top = statusTop + if (landscape) 12.dp else 18.dp,
                        bottom = bottomInset + 32.dp,
                    ),
            ) {
                if (landscape) {
                    // compact top bar in landscape so the search box sits beside the title instead of eating vertical space
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        LabBackButton(onBack = { navController.navigateUp() })
                        Text(
                            text = stringResource(R.string.customise_title),
                            style = PageTitleStyle.copy(fontSize = 26.sp, lineHeight = 30.sp),
                            color = LabColors.Primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.weight(1f))
                        Box(Modifier.widthIn(max = 320.dp).fillMaxWidth()) {
                            SubSettingsSearchBar(query = query, onQueryChange = { query = it })
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                } else {
                    LabBackButton(onBack = { navController.navigateUp() })
                    Spacer(Modifier.height(14.dp))
                    Text(text = stringResource(R.string.customise_title), style = PageTitleStyle, color = LabColors.Primary)
                    Spacer(Modifier.height(16.dp))
                    SubSettingsSearchBar(query = query, onQueryChange = { query = it })
                    Spacer(Modifier.height(18.dp))
                }

                // Face selector always sits at the top of Customisation so switching hides/reveals face-specific cards cleanly.
                com.mochyy.mochymusic.ui.firma.settings.FirmaAppFaceSection(
                    onOpenPalettePicker = {
                        navController.navigate(com.mochyy.mochymusic.ui.firma.settings.FirmaPalettePickerRoute)
                    },
                    modifier = Modifier.padding(bottom = 12.dp),
                )

                androidx.compose.animation.AnimatedContent(
                    targetState = isFirma to shown,
                    transitionSpec = {
                        androidx.compose.animation.fadeIn(tween(220)) togetherWith
                            androidx.compose.animation.fadeOut(tween(160))
                    },
                    label = "customiseFaceSections",
                ) { (_, sectionsForFace) ->
                Column(Modifier.fillMaxWidth()) {
                if (sectionsForFace.isEmpty()) {
                    Text(
                        text = stringResource(R.string.customise_nothing_matches, query),
                        fontFamily = InterFontFamily,
                        fontSize = 15.sp,
                        color = LabColors.Secondary,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 12.dp),
                    )
                } else if (landscape && sectionsForFace.size > 1) {
                    // two balanced columns in landscape so cards use the wide screen cleanly without crowding
                    val left = sectionsForFace.filterIndexed { index, _ -> index % 2 == 0 }
                    val right = sectionsForFace.filterIndexed { index, _ -> index % 2 == 1 }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(20.dp),
                        verticalAlignment = Alignment.Top,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(Modifier.weight(1f)) {
                            left.forEachIndexed { index, section ->
                                if (index > 0) SectionRule()
                                Column(Modifier.highlightTarget(section.keys)) {
                                    CustomiseSectionContent(section, fontSectionState, navController, bleedPager = false)
                                }
                            }
                        }
                        Column(Modifier.weight(1f)) {
                            right.forEachIndexed { index, section ->
                                if (index > 0) SectionRule()
                                Column(Modifier.highlightTarget(section.keys)) {
                                    CustomiseSectionContent(section, fontSectionState, navController, bleedPager = false)
                                }
                            }
                        }
                    }
                } else {
                    sectionsForFace.forEachIndexed { index, section ->
                        if (index > 0) SectionRule()
                        Column(Modifier.highlightTarget(section.keys)) {
                            CustomiseSectionContent(section, fontSectionState, navController, bleedPager = !landscape)
                        }
                    }
                }
                }
                }
            }
        }
    }
}

@Composable
private fun CustomiseSectionContent(
    section: CustomiseSection,
    fontSectionState: FontSectionState,
    navController: NavController,
    bleedPager: Boolean = true,
) {
    val pagerBleed = if (bleedPager) Modifier.bleedHorizontally(CustomisePageMargin) else Modifier
    when (section) {
        CustomiseSection.THEME -> ThemeSection(
            onOpenFirmaPalettes = {
                navController.navigate(com.mochyy.mochymusic.ui.firma.settings.FirmaPalettePickerRoute)
            },
        )
        CustomiseSection.ICONS -> IconsSection()
        CustomiseSection.FONT -> FontSection(fontSectionState)
        CustomiseSection.ROUNDING -> {
            val (coverRadiusPx, onCoverRadiusChange) = rememberPreference(ThumbnailCornerRadiusKey, defaultValue = DefaultCoverRadius)
            CoverRoundingSection(
                radiusPx = coverRadiusPx,
                onRadiusChange = { next ->
                    onCoverRadiusChange(next)
                    HomeCardCornerRadius = next.dp
                },
            )
        }
        CustomiseSection.PLAYLIST -> {
            val (coverRadiusPx) = rememberPreference(ThumbnailCornerRadiusKey, defaultValue = 25f)
            val (playlistStyle, onPlaylistStyleChange) = rememberEnumPreference(PlaylistStyleKey, defaultValue = PlaylistStyle.FLOW)
            StylePagerSection(
                category = stringResource(R.string.customise_playlist_styles),
                styles = PlaylistStyle.entries,
                selected = playlistStyle,
                nameOf = { it.displayName },
                onSelect = onPlaylistStyleChange,
                modifier = pagerBleed,
            ) { PlaylistStylePreview(style = it, coverRadius = coverRadiusPx.dp) }
        }
        CustomiseSection.PLAYER -> PlayerSection()
        CustomiseSection.HOME -> {
            val (coverRadiusPx) = rememberPreference(ThumbnailCornerRadiusKey, defaultValue = 25f)
            val (homeStyle, onHomeStyleChange) = rememberEnumPreference(HomeStyleKey, defaultValue = HomeStyle.MOCHYY)
            StylePagerSection(
                category = stringResource(R.string.customise_home_styles),
                styles = HomeStyle.entries,
                selected = homeStyle,
                nameOf = { it.displayName },
                onSelect = onHomeStyleChange,
                modifier = pagerBleed,
            ) { HomeStylePreview(style = it, coverRadius = coverRadiusPx.dp) }
            val (yearAgoCard, onYearAgoCard) = rememberPreference(TimeMachineHomeCardKey, defaultValue = true)
            Spacer(Modifier.height(14.dp))
            LabCard(padding = 20.dp) {
                LabToggleRow(
                    title = stringResource(R.string.timemachine_home_setting),
                    subtitle = stringResource(R.string.timemachine_home_setting_desc),
                    checked = yearAgoCard,
                    onCheckedChange = onYearAgoCard,
                )
            }
        }
        CustomiseSection.TV -> TvSection(modifier = pagerBleed)
        CustomiseSection.WIDGETS -> com.mochyy.mochymusic.widget.estilo.WidgetsSection()
        CustomiseSection.BLUR -> BlurSection()
        CustomiseSection.ELEMENT_BLUR -> ElementBlurSection()
        CustomiseSection.ANIMATION -> AnimationSection()
        CustomiseSection.LYRICS -> {
            LyricsStyleSection(modifier = pagerBleed)
            com.mochyy.mochymusic.ui.firma.settings.FirmaLyricsV2SharedSection()
        }
        CustomiseSection.FIRMA_COLOR -> com.mochyy.mochymusic.ui.firma.settings.FirmaColorSection(
            onOpenPalettes = { navController.navigate(com.mochyy.mochymusic.ui.firma.settings.FirmaPalettePickerRoute) },
        )
        CustomiseSection.FIRMA_DARK -> com.mochyy.mochymusic.ui.firma.settings.FirmaDarkModeSection()
        CustomiseSection.FIRMA_BLUR -> com.mochyy.mochymusic.ui.firma.settings.FirmaBlurSection()
        CustomiseSection.FIRMA_WALLPAPER -> com.mochyy.mochymusic.ui.firma.settings.FirmaWallpaperSection()
        CustomiseSection.FIRMA_INACTIVITY -> com.mochyy.mochymusic.ui.firma.settings.FirmaInactivitySection()
        CustomiseSection.FIRMA_NAV -> com.mochyy.mochymusic.ui.firma.settings.FirmaNavBarSection()
        CustomiseSection.FIRMA_MINI -> com.mochyy.mochymusic.ui.firma.settings.FirmaMiniPlayerSection()
        CustomiseSection.FIRMA_PLAYER_BG -> com.mochyy.mochymusic.ui.firma.settings.FirmaPlayerBackgroundSection()
        CustomiseSection.FIRMA_SLIDER -> com.mochyy.mochymusic.ui.firma.settings.FirmaSliderSection()
        CustomiseSection.FIRMA_BUTTONS -> com.mochyy.mochymusic.ui.firma.settings.FirmaButtonsSection()
        CustomiseSection.FIRMA_ARTWORK -> com.mochyy.mochymusic.ui.firma.settings.FirmaArtworkSection(
            onOpenMyPlayers = { navController.navigate(com.mochyy.mochymusic.ui.player.pieces.MyPlayersRoute) },
        )
        CustomiseSection.FIRMA_CANVAS -> com.mochyy.mochymusic.ui.firma.settings.FirmaCanvasSection()
        CustomiseSection.FIRMA_PLAYER_EXTRAS -> com.mochyy.mochymusic.ui.firma.settings.FirmaPlayerExtrasSection()
        CustomiseSection.FIRMA_VISUALIZER -> com.mochyy.mochymusic.ui.firma.settings.FirmaVisualizerSection()
        CustomiseSection.FIRMA_HOME_LIB -> com.mochyy.mochymusic.ui.firma.settings.FirmaHomeAndLibrarySection()
        CustomiseSection.FIRMA_AUTO_PL -> com.mochyy.mochymusic.ui.firma.settings.FirmaAutoPlaylistsSection()
        CustomiseSection.FIRMA_ARTIST -> com.mochyy.mochymusic.ui.firma.settings.FirmaArtistProfileSection()
        CustomiseSection.TOP_BAR -> TopBarSection()
        CustomiseSection.BOTTOM_BAR -> BottomBarSection()
        CustomiseSection.GESTURE -> GestureSection()
    }
}

// the screens Dezzy draws on a Chromecast or Roku
@Composable
private fun TvSection(modifier: Modifier = Modifier) {
    val (styleName, setStyleName) = rememberPreference(CastTvStyleKey, TvStyle.COVER.name)
    val style = TvStyle.of(styleName)
    val carouselSelected = if (style == TvStyle.LYRICS) TvStyle.COVER else style
    val names =
        TvStyle.choices.associateWith {
            stringResource(
                when (it) {
                    TvStyle.LYRICS -> R.string.tvc_style_lyrics
                    TvStyle.COVER -> R.string.tvc_style_cover
                    TvStyle.POLAROID -> R.string.tvc_style_polaroid
                    TvStyle.VIDEO -> R.string.tvc_style_video
                    TvStyle.RING -> R.string.tv_style_ring
                    TvStyle.PULSE -> R.string.tv_style_pulse
                },
            )
        }
    Column(modifier = modifier) {
        StylePagerSection(
            category = stringResource(R.string.customise_tv_styles),
            styles = TvStyle.choices,
            selected = carouselSelected,
            nameOf = { names.getValue(it) },
            onSelect = { picked ->
                if (picked == TvStyle.COVER && style == TvStyle.LYRICS) {
                    setStyleName(TvStyle.LYRICS.name)
                } else {
                    setStyleName(picked.name)
                }
            },
        ) { cardStyle ->
            TvStylePreview(
                style = if (cardStyle == TvStyle.COVER && style == TvStyle.LYRICS) TvStyle.LYRICS else cardStyle,
            )
        }
        if (carouselSelected == TvStyle.COVER) {
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            ) {
                listOf(
                    TvStyle.COVER to R.string.tv_style_cover_only,
                    TvStyle.LYRICS to R.string.tv_style_cover_with_lyrics,
                ).forEach { (option, labelRes) ->
                    val isSelected = style == option
                    androidx.compose.material3.FilterChip(
                        selected = isSelected,
                        onClick = { setStyleName(option.name) },
                        label = {
                            Text(
                                text = stringResource(labelRes),
                                maxLines = 1,
                            )
                        },
                    )
                }
            }
        }
    }
}

// the player has its own editor (covering both portrait and landscape cover styles), so this card opens it directly
@Composable
private fun PlayerSection() {
    val context = LocalContext.current
    val playerConnection = LocalPlayerConnection.current
    val playerSheetState = LocalPlayerBottomSheetState.current
    val playerStyle by rememberEnumPreference(PlayerStyleKey, defaultValue = PlayerStyle.FLAGSHIP)
    val playFirst = stringResource(R.string.customise_play_first)
    PlayerStyleCard(
        selected = playerStyle,
        onOpenEditor = {
            val hasMedia = playerConnection?.player?.currentMediaItem != null
            // the radio, a podcast, an audiobook and the DJ bring players of their own, with no styles to choose from
            val ownPlayer = com.mochyy.mochymusic.radio.RadioStore.station.value != null ||
                com.mochyy.mochymusic.podcast.PodcastPlayback.current.value != null ||
                com.mochyy.mochymusic.audiobook.AudiobookPlayback.book.value != null ||
                playerConnection?.service?.djSession?.state?.value?.active == true
            if (hasMedia && !ownPlayer) {
                playerSheetState?.expandSoft()
                playerConnection?.requestPlayerStudio()
            } else {
                Toast.makeText(context, playFirst, Toast.LENGTH_SHORT).show()
            }
        },
    )
}

@Composable
private fun GestureSection() {
    val (right, setRight) = rememberEnumPreference(SwipeRightActionKey, defaultValue = DefaultSwipeRight)
    val (left, setLeft) = rememberEnumPreference(SwipeLeftActionKey, defaultValue = DefaultSwipeLeft)
    Column {
        Text(
            text = stringResource(R.string.customise_gesture),
            style = TextStyle(
                fontFamily = InterFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 24.sp,
                letterSpacing = (-0.05).em,
            ),
            color = LabColors.Primary,
        )
        Spacer(Modifier.height(14.dp))
        SwipeCard(
            title = stringResource(R.string.customise_swipe_right),
            subtitle = stringResource(R.string.customise_swipe_right_desc),
            toRight = true,
            action = right,
            onPick = setRight,
        )
        Spacer(Modifier.height(14.dp))
        SwipeCard(
            title = stringResource(R.string.customise_swipe_left),
            subtitle = stringResource(R.string.customise_swipe_left_desc),
            toRight = false,
            action = left,
            onPick = setLeft,
        )
        Spacer(Modifier.height(14.dp))
        PlayerGestureCard()
    }
}

// a section a search result or a related row points at scrolls into view and its outline flashes once
@Composable
private fun Modifier.highlightTarget(keys: List<String>): Modifier {
    val requester = remember { BringIntoViewRequester() }
    val flash = remember { Animatable(0f) }
    val settingsScroll = LocalSettingsScroll.current
    val density = LocalDensity.current
    val flashColor = LabColors.Primary
    val placement = remember { SettingsPlacement() }
    LaunchedEffect(keys) {
        // watched, not keyed on: clearing the request restarted the effect and cut it off before it scrolled
        snapshotFlow { SettingsHighlight.pending }.filter { it in keys }.collect {
            SettingsHighlight.pending = null
            // let the page finish opening first, or it scrolls while still sliding in
            delay(320)
            val target = placement.coords
            if (settingsScroll != null && target != null) settingsScroll.reveal(target, density) else requester.bringIntoView()
            flash.animateTo(1f, tween(220))
            flash.animateTo(0f, tween(900))
        }
    }
    return this
        .bringIntoViewRequester(requester)
        .onPlaced { placement.coords = it }
        .drawWithContent {
            drawContent()
            val a = flash.value
            if (a > 0f) {
                drawRoundRect(
                    color = flashColor.copy(alpha = 0.9f * a),
                    cornerRadius = CornerRadius(22.dp.toPx()),
                    style = Stroke(width = 2.dp.toPx()),
                )
            }
        }
}

@Composable
private fun SectionRule() {
    HorizontalDivider(
        thickness = 1.dp,
        color = LabColors.StageLine,
        modifier = Modifier.padding(top = 18.dp, bottom = 20.dp),
    )
}

@Composable
private fun SwipeCard(
    title: String,
    subtitle: String,
    toRight: Boolean,
    action: SongSwipeAction,
    onPick: (SongSwipeAction) -> Unit,
) {
    val sheets = LocalMenuState.current
    LabCard(padding = CardPadding) {
        Text(
            title,
            fontFamily = InterFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 20.sp,
            letterSpacing = (-0.02).em,
            color = LabColors.Primary,
        )
        Text(
            subtitle,
            fontFamily = InterFontFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 13.sp,
            color = LabColors.Secondary,
            modifier = Modifier.padding(top = 2.dp),
        )
        Spacer(Modifier.height(20.dp))
        // the demo runs edge to edge, like the mock: the row slides off the card's side
        SwipePreview(action, toRight, Modifier.bleedHorizontally(CardPadding))
        Spacer(Modifier.height(20.dp))
        ActionDropdown(action) {
            sheets.show {
                ActionPicker(selected = action) { picked ->
                    onPick(picked)
                    sheets.dismiss()
                }
            }
        }
    }
}

@Composable
private fun ActionDropdown(action: SongSwipeAction, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(LabColors.Row)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp),
    ) {
        ActionOptionBadge(action = action)
        Crossfade(targetState = action, animationSpec = tween(180), modifier = Modifier.weight(1f), label = "swipeAction") { shown ->
            Text(
                stringResource(shown.title),
                fontFamily = InterFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp,
                letterSpacing = (-0.01).em,
                color = LabColors.Primary,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(minFontSize = 11.sp, maxFontSize = 15.sp),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
            )
        }
        Icon(
            painter = painterResource(R.drawable.expand_more),
            contentDescription = null,
            tint = LabColors.Secondary,
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
private fun ActionPicker(selected: SongSwipeAction, onPick: (SongSwipeAction) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 12.dp)) {
        SongSwipeAction.entries.forEach { option ->
            SheetOptionRow(
                title = stringResource(option.title),
                onClick = { onPick(option) },
                leading = { ActionOptionBadge(action = option) },
                trailing = {
                    if (option == selected) SheetIcon(R.drawable.check, size = 18.dp)
                },
            )
        }
    }
}

// colored circle badge so each gesture option shows its pill color in the selector and sheet
@Composable
private fun ActionOptionBadge(action: SongSwipeAction) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(28.dp)
            .clip(CircleShape)
            .background(action.color.copy(alpha = 0.22f)),
    ) {
        Icon(
            painter = painterResource(action.icon),
            contentDescription = null,
            tint = action.color,
            modifier = Modifier.size(16.dp),
        )
    }
}

// the open player's own gestures, out of the box only its top strip and its cover close it with a swipe down so a crooked swipe over the controls cant throw it away, and this brings back closing it from anywhere for those who'd rather not reach for the top of a tall phone
@Composable
private fun PlayerGestureCard() {
    val (anywhere, setAnywhere) = rememberPreference(PlayerSwipeDownAnywhereKey, defaultValue = false)
    val (follows, setFollows) = rememberPreference(PlayerSwipeUpFollowsKey, defaultValue = true)
    LabCard(padding = CardPadding) {
        Text(
            stringResource(R.string.customise_player_gestures),
            fontFamily = InterFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 20.sp,
            letterSpacing = (-0.02).em,
            color = LabColors.Primary,
        )
        Text(
            stringResource(R.string.customise_player_gestures_desc),
            fontFamily = InterFontFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 13.sp,
            color = LabColors.Secondary,
            modifier = Modifier.padding(top = 2.dp),
        )
        Spacer(Modifier.height(14.dp))
        LabToggleRow(
            title = stringResource(R.string.customise_swipe_down_anywhere),
            checked = anywhere,
            onCheckedChange = setAnywhere,
        )
        LabToggleRow(
            title = stringResource(R.string.customise_swipe_up_follows),
            checked = follows,
            onCheckedChange = setFollows,
        )
    }
}
