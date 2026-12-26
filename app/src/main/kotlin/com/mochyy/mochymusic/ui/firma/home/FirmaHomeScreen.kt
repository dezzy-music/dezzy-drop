/*
 * Dezzy Project Original (2026)
 * Dezzy (github.com/dezzy-music)
 * Licensed Under GPL-3.0 | see git history for contributors
 *
 * Ported from OpenTune: ui/screens/HomeScreen.kt, DezzyHomeHero.kt,
 * HomeDezzyComponents.kt, and selected pieces of HomeScreenComponents.kt
 * (SpotifyGreetingGrid, QuickPicksSection).
 * Connected to Dezzy's real HomeViewModel, MusicDatabase, and PlayerConnection.
 */

package com.mochyy.mochymusic.ui.firma.home

import com.mochyy.mochymusic.ui.component.playlistDrop
import com.mochyy.mochymusic.ui.component.selectableSong
import com.mochyy.mochymusic.ui.component.CoverSpot
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import com.mochyy.mochymusic.ui.component.SkeletonPullBar
import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.NotificationsNone
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.carousel.HorizontalMultiBrowseCarousel
import androidx.compose.material3.carousel.rememberCarouselState
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.mochyy.mochymusic.LocalPlayerAwareWindowInsets
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.constants.ProfilePicUriKey
import com.mochyy.mochymusic.db.entities.Album
import com.mochyy.mochymusic.db.entities.Artist
import com.mochyy.mochymusic.db.entities.EventWithSong
import com.mochyy.mochymusic.db.entities.LocalItem
import com.mochyy.mochymusic.db.entities.Playlist
import com.mochyy.mochymusic.db.entities.Song
import com.mochyy.mochymusic.models.toMediaMetadata
import com.mochyy.mochymusic.module.catalog.AlbumItem
import com.mochyy.mochymusic.module.catalog.ArtistItem
import com.mochyy.mochymusic.module.catalog.CatalogItem
import com.mochyy.mochymusic.module.catalog.HomePage
import com.mochyy.mochymusic.module.catalog.PlaylistItem
import com.mochyy.mochymusic.module.catalog.SongItem
import com.mochyy.mochymusic.playback.PlayerConnection
import com.mochyy.mochymusic.playback.queues.YouTubeQueue
import com.mochyy.mochymusic.social.SocialFeatures
import com.mochyy.mochymusic.ui.component.LocalMenuState
import com.mochyy.mochymusic.ui.component.PopupSheetState
import com.mochyy.mochymusic.ui.component.SkeletonRows
import com.mochyy.mochymusic.ui.firma.theme.LocalFirmaSystemBarColor
import com.mochyy.mochymusic.ui.menu.SongMenu
import com.mochyy.mochymusic.ui.screens.listentogether.ListenTogetherHomeCard
import com.mochyy.mochymusic.ui.screens.profiles.rememberProfilePopupAnchor
import com.mochyy.mochymusic.ui.screens.social.SocialHomeRow
import com.mochyy.mochymusic.utils.rememberPreference
import com.mochyy.mochymusic.viewmodels.HomeViewModel
import java.time.LocalDate
import java.util.Calendar

private enum class FirmaHomeFilter(@StringRes val labelRes: Int) {
    ForYou(R.string.firma_home_for_you),
    Music(R.string.firma_home_music),
    Community(R.string.firma_home_community),
}

private data class FirmaListeningStats(
    val streakDays: Int,
    val todayMinutes: Int,
    val resumeEvent: EventWithSong?,
)

private sealed interface FirmaShortcut {
    data object Liked : FirmaShortcut
    data object Dj : FirmaShortcut
    data object AddPlaylist : FirmaShortcut
    data class PlaylistSlot(val playlist: Playlist) : FirmaShortcut
    data class SongSlot(val song: Song) : FirmaShortcut
}

private fun computeListeningStats(events: List<EventWithSong>, nowPlayingId: String?): FirmaListeningStats {
    if (events.isEmpty()) return FirmaListeningStats(0, 0, null)
    val today = LocalDate.now()
    val activeDates = events.map { it.event.timestamp.toLocalDate() }.toSet()

    // Streak: consecutive days ending today (or yesterday if nothing played today yet).
    var cursor = when {
        today in activeDates -> today
        today.minusDays(1) in activeDates -> today.minusDays(1)
        else -> null
    }
    var streak = 0
    while (cursor != null && cursor in activeDates) {
        streak++
        cursor = cursor.minusDays(1)
    }

    val todayMs = events
        .asSequence()
        .filter { it.event.timestamp.toLocalDate() == today }
        .sumOf { it.event.playTime.coerceAtLeast(0L) }
    val todayMinutes = (todayMs / 60_000L).toInt()

    // Last song left partially played (excluding the song currently playing).
    val resume = events.firstOrNull { entry ->
        val durationMs = entry.song.song.duration * 1000L
        val played = entry.event.playTime
        entry.song.id != nowPlayingId && durationMs > 0L && played > 5_000L && played < (durationMs - 10_000L)
    }

    return FirmaListeningStats(streakDays = streak, todayMinutes = todayMinutes, resumeEvent = resume)
}

@Composable
private fun rememberFirmaGreeting(): String {
    val hour = remember { Calendar.getInstance().get(Calendar.HOUR_OF_DAY) }
    return when {
        hour < 12 -> stringResource(R.string.firma_greet_morning)
        hour < 19 -> stringResource(R.string.firma_greet_afternoon)
        else -> stringResource(R.string.firma_greet_evening)
    }
}

@Composable
private fun rememberDjDaySubtitle(): String {
    val hour = remember { Calendar.getInstance().get(Calendar.HOUR_OF_DAY) }
    return when {
        hour < 12 -> stringResource(R.string.firma_home_dj_morning)
        hour < 19 -> stringResource(R.string.firma_home_dj_afternoon)
        else -> stringResource(R.string.firma_home_dj_evening)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FirmaHomeScreen(
    navController: NavController,
    viewModel: HomeViewModel = hiltViewModel(),
) {
    val playerConnection = LocalPlayerConnection.current
    val menuState = LocalMenuState.current
    val haptic = LocalHapticFeedback.current
    val listState = rememberLazyListState()

    val isRefreshing by viewModel.isRefreshing.collectAsState()
    val isLoading by viewModel.isLoading.collectAsState()
    val quickPicksRaw by viewModel.quickPicks.collectAsState()
    val keepListening by viewModel.keepListening.collectAsState()
    val forgottenFavorites by viewModel.forgottenFavorites.collectAsState()
    val localPlaylists by viewModel.localPlaylists.collectAsState()
    val accountPlaylists by viewModel.accountPlaylists.collectAsState()
    val recentHistorySongs by viewModel.recentHistorySongs.collectAsState()
    val homePage by viewModel.homePage.collectAsState()
    val accountName by viewModel.accountName.collectAsState()
    val accountImageUrl by viewModel.accountImageUrl.collectAsState()
    val profilePicUri by rememberPreference(ProfilePicUriKey, defaultValue = "")

    val mediaMetadata = playerConnection?.mediaMetadata?.collectAsState()?.value
    val isPlaying = playerConnection?.isEffectivelyPlaying?.collectAsState()?.value == true

    // Real play events from Dezzy's database for streak, today minutes, and "Pick up where you left off".
    val recentEvents by remember(viewModel.database) {
        viewModel.database.recentEvents(250)
    }.collectAsState(initial = emptyList())

    val stats = remember(recentEvents, mediaMetadata?.id) {
        computeListeningStats(recentEvents, mediaMetadata?.id)
    }

    val quickSongs = remember(quickPicksRaw, recentHistorySongs, forgottenFavorites) {
        val fromQuick = quickPicksRaw.orEmpty().filterIsInstance<Song>()
        (fromQuick + recentHistorySongs.orEmpty() + forgottenFavorites.orEmpty())
            .distinctBy { it.id }
    }

    val shortcuts = remember(localPlaylists, quickSongs) {
        buildList {
            add(FirmaShortcut.Liked)
            add(FirmaShortcut.Dj)
            val playlists = localPlaylists.orEmpty()
            playlists.take(4).forEach { add(FirmaShortcut.PlaylistSlot(it)) }
            // Requested improvement: show "Add playlist" at most ONCE, and only if < 4 playlists.
            if (size < 6 && playlists.size < 4) {
                add(FirmaShortcut.AddPlaylist)
            }
            val remaining = 6 - size
            if (remaining > 0) {
                quickSongs.take(remaining).forEach { add(FirmaShortcut.SongSlot(it)) }
            }
        }
    }

    var selectedFilter by rememberSaveable { mutableStateOf(FirmaHomeFilter.ForYou) }

    // Pagination for the Music tab when scrolling near the end of homePage sections.
    val reachedBottom by remember {
        derivedStateOf {
            val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            val total = listState.layoutInfo.totalItemsCount
            total > 0 && lastVisible >= total - 3
        }
    }
    LaunchedEffect(reachedBottom, selectedFilter, homePage?.continuation) {
        if (selectedFilter == FirmaHomeFilter.Music && reachedBottom) {
            homePage?.continuation?.let { viewModel.loadMoreYouTubeItems(it) }
        }
    }

    // Soft top wash fading down into the page background (grey in monochrome, theme tint in other palettes).
    val barColor = LocalFirmaSystemBarColor.current
    val cs = MaterialTheme.colorScheme
    val topWash = if (cs.background.luminance() > 0.5f) {
        // the bars now wear the strong primary colour, so the page keeps its soft wash of before
        (if (barColor == com.mochyy.mochymusic.ui.firma.theme.FirmaMonochromeBarColor) barColor else cs.surfaceContainer).copy(alpha = 0.72f)
    } else {
        cs.primaryContainer.copy(alpha = 0.34f)
    }

    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val bottomPadding = LocalPlayerAwareWindowInsets.current.asPaddingValues().calculateBottomPadding()
    val avatarUrl = profilePicUri.ifBlank { accountImageUrl }

    // Encargo 76: Firma image/video wallpaper (muted, paused off-screen & battery saver) + inactivity fade
    val cfg = LocalConfiguration.current
    val isLandscape = cfg.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
    val wpEnabled by com.mochyy.mochymusic.utils.rememberPreference(com.mochyy.mochymusic.constants.FirmaWallpaperEnabledKey, defaultValue = false)
    val wpPortrait by com.mochyy.mochymusic.utils.rememberPreference(com.mochyy.mochymusic.constants.FirmaWallpaperUriKey, defaultValue = "")
    val wpLandscape by com.mochyy.mochymusic.utils.rememberPreference(com.mochyy.mochymusic.constants.FirmaWallpaperLandscapeUriKey, defaultValue = "")
    val wpOpacity by com.mochyy.mochymusic.utils.rememberPreference(com.mochyy.mochymusic.constants.FirmaWallpaperOpacityKey, defaultValue = 0.35f)
    val vidWpEnabled by com.mochyy.mochymusic.utils.rememberPreference(com.mochyy.mochymusic.constants.FirmaVideoWallpaperEnabledKey, defaultValue = false)
    val vidWpPortrait by com.mochyy.mochymusic.utils.rememberPreference(com.mochyy.mochymusic.constants.FirmaVideoWallpaperUriKey, defaultValue = "")
    val vidWpLandscape by com.mochyy.mochymusic.utils.rememberPreference(com.mochyy.mochymusic.constants.FirmaVideoWallpaperLandscapeUriKey, defaultValue = "")
    val vidWpOpacity by com.mochyy.mochymusic.utils.rememberPreference(com.mochyy.mochymusic.constants.FirmaVideoWallpaperOpacityKey, defaultValue = 0.35f)
    val inactivityFade by com.mochyy.mochymusic.utils.rememberPreference(com.mochyy.mochymusic.constants.FirmaHomeInactivityFadeKey, defaultValue = false)
    var idleDimmed by remember { mutableStateOf(false) }
    var touchTick by remember { mutableStateOf(0) }
    LaunchedEffect(inactivityFade, touchTick) {
        idleDimmed = false
        if (inactivityFade) {
            kotlinx.coroutines.delay(12_000L)
            idleDimmed = true
        }
    }
    val homeAlpha by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (idleDimmed) 0.45f else 1f,
        animationSpec = androidx.compose.animation.core.tween(600),
        label = "firmaHomeInactivity",
    )
    val wpUri = (if (isLandscape) wpLandscape.ifBlank { wpPortrait } else wpPortrait.ifBlank { wpLandscape })
    val vidUri = (if (isLandscape) vidWpLandscape.ifBlank { vidWpPortrait } else vidWpPortrait.ifBlank { vidWpLandscape })
    // the playing song or a clip already moves behind the whole app: here the page only has to let it through
    val appWallpaper by com.mochyy.mochymusic.ui.theme.CustomBackgroundStore.config.collectAsState()
    val liveBehind = appWallpaper.showsLive
    val ctx = LocalContext.current
    val powerSave = remember(ctx) {
        (ctx.getSystemService(android.content.Context.POWER_SERVICE) as? android.os.PowerManager)?.isPowerSaveMode == true
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(if (liveBehind) Color.Transparent else cs.background)
            .pointerInput(inactivityFade) {
                if (!inactivityFade) return@pointerInput
                awaitPointerEventScope {
                    while (true) {
                        awaitPointerEvent(PointerEventPass.Initial)
                        touchTick++
                    }
                }
            }
            .graphicsLayer { alpha = homeAlpha },
    ) {
        if (!liveBehind && wpEnabled && wpUri.isNotBlank()) {
            AsyncImage(
                model = wpUri,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().graphicsLayer { alpha = wpOpacity.coerceIn(0f, 1f) },
            )
        }
        if (!liveBehind && vidWpEnabled && vidUri.isNotBlank() && !powerSave) {
            val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
            var videoViewRef by remember { mutableStateOf<android.widget.VideoView?>(null) }
            androidx.compose.runtime.DisposableEffect(lifecycleOwner, videoViewRef) {
                val obs = androidx.lifecycle.LifecycleEventObserver { _, event ->
                    val vv = videoViewRef ?: return@LifecycleEventObserver
                    when (event) {
                        androidx.lifecycle.Lifecycle.Event.ON_PAUSE,
                        androidx.lifecycle.Lifecycle.Event.ON_STOP -> runCatching { vv.pause() }
                        androidx.lifecycle.Lifecycle.Event.ON_RESUME -> runCatching { vv.start() }
                        else -> Unit
                    }
                }
                lifecycleOwner.lifecycle.addObserver(obs)
                onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
            }
            androidx.compose.ui.viewinterop.AndroidView(
                factory = { viewCtx ->
                    android.widget.VideoView(viewCtx).apply {
                        videoViewRef = this
                        setVideoURI(android.net.Uri.parse(vidUri))
                        setOnPreparedListener { mp ->
                            mp.setVolume(0f, 0f)
                            mp.isLooping = true
                            start()
                        }
                    }
                },
                onRelease = { vv ->
                    videoViewRef = null
                    runCatching { vv.stopPlayback() }
                },
                modifier = Modifier.fillMaxSize().graphicsLayer { alpha = vidWpOpacity.coerceIn(0f, 1f) },
            )
        }
        // Subtle fading top backdrop from screen 1–3 of the approved mockup.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(statusTop + 260.dp)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(if (liveBehind) Color.Transparent else topWash, if (liveBehind || (wpEnabled && wpUri.isNotBlank()) || (vidWpEnabled && vidUri.isNotBlank())) Color.Transparent else cs.background),
                    ),
                ),
        )

        val pullState = rememberPullToRefreshState()
        PullToRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = viewModel::refresh,
            state = pullState,
            indicator = { SkeletonPullBar(pullState, isRefreshing, Modifier.align(Alignment.TopCenter).padding(top = statusTop)) },
            modifier = Modifier.fillMaxSize(),
        ) {
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(
                    top = statusTop + 8.dp,
                    bottom = bottomPadding + 24.dp,
                ),
                modifier = Modifier.fillMaxSize(),
            ) {
                item(key = "firma_top_bar") {
                    FirmaHomeTopBar(
                        streakDays = stats.streakDays,
                        todayMinutes = stats.todayMinutes,
                        accountName = accountName,
                        avatarUrl = avatarUrl,
                        navController = navController,
                        menuState = menuState,
                        onNotificationsClick = {
                            val target = if (SocialFeatures.Enabled) "social/activity" else "history"
                            navController.navigate(target)
                        },
                    )
                }

                item(key = "firma_filters") {
                    FirmaHomeFilterChips(
                        selected = selectedFilter,
                        onSelect = { selectedFilter = it },
                    )
                }

                when (selectedFilter) {
                    FirmaHomeFilter.ForYou -> {
                        item(key = "firma_shortcuts") {
                            FirmaShortcutGrid(
                                items = shortcuts,
                                navController = navController,
                                playerConnection = playerConnection,
                            )
                        }

                        stats.resumeEvent?.let { event ->
                            item(key = "firma_resume") {
                                FirmaResumeCard(
                                    event = event,
                                    onResume = {
                                        playerConnection?.playQueue(
                                            YouTubeQueue.radio(event.song.toMediaMetadata()),
                                        )
                                    },
                                )
                            }
                        }

                        if (quickSongs.isNotEmpty()) {
                            item(key = "firma_quick_picks_header") {
                                FirmaSectionHeader(title = stringResource(R.string.firma_home_quick_picks))
                            }
                            item(key = "firma_quick_picks") {
                                FirmaQuickPicksCarousel(
                                    songs = quickSongs.take(18),
                                    nowPlayingId = mediaMetadata?.id,
                                    isPlaying = isPlaying,
                                    playerConnection = playerConnection,
                                    navController = navController,
                                    menuState = menuState,
                                    haptic = haptic,
                                )
                            }
                        }

                        keepListening?.takeIf { it.isNotEmpty() }?.let { items ->
                            item(key = "firma_keep_listening_header") {
                                FirmaSectionHeader(title = stringResource(R.string.firma_home_keep_listening))
                            }
                            item(key = "firma_keep_listening") {
                                FirmaLocalItemsRow(
                                    items = items.take(16),
                                    navController = navController,
                                    playerConnection = playerConnection,
                                )
                            }
                        }

                        forgottenFavorites?.takeIf { it.isNotEmpty() }?.let { favs ->
                            item(key = "firma_forgotten_header") {
                                FirmaSectionHeader(title = stringResource(R.string.firma_home_forgotten_favorites))
                            }
                            item(key = "firma_forgotten") {
                                FirmaLocalItemsRow(
                                    items = favs.take(16),
                                    navController = navController,
                                    playerConnection = playerConnection,
                                )
                            }
                        }

                        accountPlaylists?.takeIf { it.isNotEmpty() }?.let { playlists ->
                            item(key = "firma_yt_playlists_header") {
                                FirmaSectionHeader(title = stringResource(R.string.firma_home_your_playlists))
                            }
                            item(key = "firma_yt_playlists") {
                                FirmaCatalogItemsRow(
                                    items = playlists.take(16),
                                    navController = navController,
                                    playerConnection = playerConnection,
                                )
                            }
                        }

                        firmaHomePageSections(
                            homePage = homePage,
                            navController = navController,
                            playerConnection = playerConnection,
                            prefix = "foryou",
                        )

                        if (isLoading && quickSongs.isEmpty()) {
                            item(key = "firma_loading") {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 32.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    SkeletonRows()
                                }
                            }
                        }
                    }

                    FirmaHomeFilter.Music -> {
                        firmaHomePageSections(
                            homePage = homePage,
                            navController = navController,
                            playerConnection = playerConnection,
                            prefix = "music",
                        )
                        if (isLoading) {
                            item(key = "firma_music_loading") {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 24.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    SkeletonRows()
                                }
                            }
                        }
                    }

                    FirmaHomeFilter.Community -> {
                        item(key = "firma_community_desc") {
                            Text(
                                text = stringResource(R.string.firma_home_most_discussed),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                            )
                        }
                        if (SocialFeatures.Enabled) {
                            item(key = "firma_social_row") {
                                SocialHomeRow(navController = navController)
                            }
                        }
                        item(key = "firma_listen_together_card") {
                            Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                                ListenTogetherHomeCard(onClick = { navController.navigate("listen_together") })
                            }
                        }
                        if (!SocialFeatures.Enabled) {
                            item(key = "firma_community_empty") {
                                Surface(
                                    shape = RoundedCornerShape(20.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainer,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 8.dp),
                                ) {
                                    Column(
                                        modifier = Modifier.padding(20.dp),
                                        verticalArrangement = Arrangement.spacedBy(12.dp),
                                    ) {
                                        Text(
                                            text = stringResource(R.string.firma_home_community_empty),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        Button(onClick = { navController.navigate("listen_together") }) {
                                            Text(text = stringResource(R.string.firma_home_open_rooms))
                                        }
                                    }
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
private fun FirmaHomeTopBar(
    streakDays: Int,
    todayMinutes: Int,
    accountName: String,
    avatarUrl: String?,
    navController: NavController,
    menuState: PopupSheetState,
    onNotificationsClick: () -> Unit,
) {
    val subtitle = buildList {
        if (streakDays > 0) {
            add(
                if (streakDays == 1) stringResource(R.string.firma_home_streak_one)
                else stringResource(R.string.firma_home_streak_count, streakDays),
            )
        }
        if (todayMinutes > 0) {
            add(stringResource(R.string.firma_home_today_minutes, todayMinutes))
        }
    }.joinToString(", ").ifEmpty { stringResource(R.string.firma_home_listening_prompt) }

    val (anchorMod, openPopup) = rememberProfilePopupAnchor(
        anchorId = "firma_home",
        navController = navController,
        popupSheets = menuState,
        showEditHome = false,
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = rememberFirmaGreeting(),
                style = MaterialTheme.typography.headlineMedium,
                fontSize = 28.sp,
                fontWeight = FontWeight.Normal,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                fontSize = 14.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        IconButton(onClick = onNotificationsClick) {
            Icon(
                imageVector = Icons.Rounded.NotificationsNone,
                contentDescription = stringResource(R.string.firma_home_notifications),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        com.mochyy.mochymusic.assistant.ui.AssistantMicButton(tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Box(
            modifier = anchorMod
                .size(36.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer)
                .clickable(onClick = openPopup),
            contentAlignment = Alignment.Center,
        ) {
            if (!avatarUrl.isNullOrBlank()) {
                AsyncImage(
                    model = avatarUrl,
                    contentDescription = stringResource(R.string.firma_account),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                val initial = accountName.trim().firstOrNull()?.uppercaseChar()?.toString()
                if (initial != null && accountName != "Guest") {
                    Text(
                        text = initial,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                } else {
                    Icon(
                        painter = painterResource(R.drawable.person),
                        contentDescription = stringResource(R.string.firma_account),
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun FirmaHomeFilterChips(
    selected: FirmaHomeFilter,
    onSelect: (FirmaHomeFilter) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FirmaHomeFilter.entries.forEach { filter ->
            val isSelected = filter == selected
            FilterChip(
                selected = isSelected,
                onClick = { onSelect(filter) },
                label = {
                    Text(
                        text = stringResource(filter.labelRes),
                        style = MaterialTheme.typography.labelLarge,
                    )
                },
                leadingIcon = if (isSelected) {
                    {
                        Icon(
                            painter = painterResource(R.drawable.check),
                            contentDescription = null,
                            modifier = Modifier.size(FilterChipDefaults.IconSize),
                        )
                    }
                } else {
                    null
                },
                shape = RoundedCornerShape(10.dp),
            )
        }
    }
}

@Composable
private fun FirmaShortcutGrid(
    items: List<FirmaShortcut>,
    navController: NavController,
    playerConnection: PlayerConnection?,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items.chunked(2).forEach { pair ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                pair.forEach { slot ->
                    FirmaShortcutTile(
                        slot = slot,
                        navController = navController,
                        playerConnection = playerConnection,
                        modifier = Modifier.weight(1f),
                    )
                }
                if (pair.size == 1) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun FirmaShortcutTile(
    slot: FirmaShortcut,
    navController: NavController,
    playerConnection: PlayerConnection?,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    val djSub = rememberDjDaySubtitle()

    val onClick: () -> Unit = {
        when (slot) {
            FirmaShortcut.Liked -> navController.navigate("auto_playlist/liked")
            FirmaShortcut.Dj -> navController.navigate("dj") { launchSingleTop = true }
            FirmaShortcut.AddPlaylist -> navController.navigate("library/playlists")
            is FirmaShortcut.PlaylistSlot -> navController.navigate("local_playlist/${slot.playlist.id}")
            is FirmaShortcut.SongSlot -> playerConnection?.playQueue(
                YouTubeQueue.radio(slot.song.toMediaMetadata()),
            )
        }
    }

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = cs.surfaceContainerHigh,
        modifier = modifier
            .heightIn(min = 56.dp)
            .playlistDrop((slot as? FirmaShortcut.PlaylistSlot)?.playlist)
            .selectableSong((slot as? FirmaShortcut.SongSlot)?.song?.id, CoverSpot(56.dp)) {
                (slot as FirmaShortcut.SongSlot).song.toMediaMetadata()
            },
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            when (slot) {
                FirmaShortcut.Liked -> {
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .background(
                                Brush.linearGradient(listOf(Color(0xFF450AF5), Color(0xFFC4EFD9))),
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.favorite),
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                    Text(
                        text = stringResource(R.string.firma_liked_songs),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Normal,
                        color = cs.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 10.dp),
                    )
                }

                FirmaShortcut.Dj -> {
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .background(cs.primary),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.auto_awesome),
                            contentDescription = null,
                            tint = cs.onPrimary,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                    Column(modifier = Modifier.padding(horizontal = 10.dp)) {
                        Text(
                            text = stringResource(R.string.firma_home_dj_title),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Normal,
                            color = cs.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = djSub,
                            style = MaterialTheme.typography.labelSmall,
                            color = cs.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                FirmaShortcut.AddPlaylist -> {
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .background(cs.surfaceContainerHighest),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.add),
                            contentDescription = null,
                            tint = cs.onSurfaceVariant,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                    Text(
                        text = stringResource(R.string.firma_home_add_playlist),
                        style = MaterialTheme.typography.labelLarge,
                        color = cs.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 10.dp),
                    )
                }

                is FirmaShortcut.PlaylistSlot -> {
                    AsyncImage(
                        model = slot.playlist.thumbnailUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(56.dp)
                            .background(cs.surfaceContainerHighest),
                    )
                    Text(
                        text = slot.playlist.title,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Normal,
                        color = cs.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 10.dp),
                    )
                }

                is FirmaShortcut.SongSlot -> {
                    AsyncImage(
                        model = slot.song.thumbnailUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(56.dp)
                            .background(cs.surfaceContainerHighest),
                    )
                    Text(
                        text = slot.song.song.title,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Normal,
                        color = cs.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 10.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun FirmaResumeCard(
    event: EventWithSong,
    onResume: () -> Unit,
) {
    val song = event.song
    val listenedMs = event.event.playTime.coerceAtLeast(0L)
    val durationMs = (song.song.duration * 1000L).coerceAtLeast(0L)
    val progress = if (durationMs > 0L) (listenedMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f

    ElevatedCard(
        onClick = onResume,
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.elevatedCardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
        ),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = stringResource(R.string.firma_home_continue_listening),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                AsyncImage(
                    model = song.song.thumbnailUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(64.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                )
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = song.song.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Normal,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = song.artists.joinToString { it.name },
                        style = MaterialTheme.typography.bodyMedium,
                        fontSize = 14.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (progress > 0f) {
                Spacer(Modifier.height(14.dp))
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(CircleShape),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                )
            }
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = if (progress > 0f) {
                        stringResource(
                            R.string.firma_home_listened_of,
                            formatFirmaClock(listenedMs),
                            formatFirmaClock(durationMs),
                        )
                    } else {
                        stringResource(R.string.firma_home_last_listen)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                FilledTonalButton(onClick = onResume) {
                    Icon(
                        painter = painterResource(R.drawable.play),
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(text = stringResource(R.string.firma_home_resume))
                }
            }
        }
    }
}

@Composable
private fun FirmaSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.Normal,
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 8.dp)
            .semantics { heading() },
    )
}

// "Selecciones rápidas" as in OpenTune: a Material 3 multi-browse carousel, one big card (about 75 % of the width) and narrower strips that widen as it is swiped
@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun FirmaQuickPicksCarousel(
    songs: List<Song>,
    nowPlayingId: String?,
    isPlaying: Boolean,
    playerConnection: PlayerConnection?,
    navController: NavController,
    menuState: PopupSheetState,
    haptic: HapticFeedback,
) {
    val context = LocalContext.current
    val bigCardWidth = LocalConfiguration.current.screenWidthDp.dp * 0.75f
    val shape = RoundedCornerShape(28.dp)

    HorizontalMultiBrowseCarousel(
        state = rememberCarouselState { songs.size },
        preferredItemWidth = bigCardWidth,
        itemSpacing = 8.dp,
        contentPadding = PaddingValues(horizontal = 16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .height(bigCardWidth * 1.15f),
    ) { index ->
        val song = songs[index]
        val isActive = song.id == nowPlayingId
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .maskClip(shape)
                .combinedClickable(
                    onClick = {
                        if (isActive) {
                            playerConnection?.togglePlayPause()
                        } else {
                            playerConnection?.playQueue(YouTubeQueue.radio(song.toMediaMetadata()))
                        }
                    },
                    onLongClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        menuState.show {
                            SongMenu(
                                originalSong = song,
                                navController = navController,
                                onDismiss = menuState::dismiss,
                            )
                        }
                    },
                ),
        ) {
            AsyncImage(
                model = ImageRequest.Builder(context)
                    .data(song.song.thumbnailUrl)
                    .crossfade(true)
                    .build(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.Transparent,
                                Color.Transparent,
                                Color.Black.copy(alpha = 0.62f),
                            ),
                        ),
                    ),
            )
            if (isActive && isPlaying) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(12.dp)
                        .size(32.dp)
                        .background(MaterialTheme.colorScheme.primary, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.volume_up),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(16.dp),
            ) {
                Text(
                    text = song.song.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Normal,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Clip,
                    softWrap = false,
                )
                Text(
                    text = song.artists.joinToString { it.name },
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Normal,
                    color = Color.White.copy(alpha = 0.78f),
                    maxLines = 1,
                    overflow = TextOverflow.Clip,
                    softWrap = false,
                )
            }
        }
    }
}

@Composable
private fun FirmaLocalItemsRow(
    items: List<LocalItem>,
    navController: NavController,
    playerConnection: PlayerConnection?,
) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(items, key = { it.id }) { item ->
            val isArtist = item is Artist
            Column(
                modifier = Modifier
                    .width(136.dp)
                    .playlistDrop(item as? Playlist)
                    .selectableSong((item as? Song)?.id) { (item as Song).toMediaMetadata() }
                    .clip(RoundedCornerShape(14.dp))
                    .clickable {
                        when (item) {
                            is Song -> playerConnection?.playQueue(YouTubeQueue.radio(item.toMediaMetadata()))
                            is Album -> navController.navigate("album/${item.id}")
                            is Artist -> navController.navigate("artist/${item.id}")
                            is Playlist -> navController.navigate("local_playlist/${item.id}")
                        }
                    },
            ) {
                AsyncImage(
                    model = item.thumbnailUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(136.dp)
                        .clip(if (isArtist) CircleShape else RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Normal,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val subtitle = when (item) {
                    is Song -> item.artists.joinToString { it.name }
                    is Album -> item.artists.joinToString { it.name }
                    is Playlist -> item.songCount.toString()
                    is Artist -> stringResource(R.string.firma_search_entity_artist)
                }
                if (subtitle.isNotBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

private fun LazyListScope.firmaHomePageSections(
    homePage: HomePage?,
    navController: NavController,
    playerConnection: PlayerConnection?,
    prefix: String,
) {
    val sections = homePage?.sections.orEmpty().filter { it.items.isNotEmpty() }
    sections.forEachIndexed { idx, section ->
        item(key = "${prefix}_title_$idx") {
            FirmaSectionHeader(title = section.title)
        }
        item(key = "${prefix}_row_$idx") {
            FirmaCatalogItemsRow(
                items = section.items,
                navController = navController,
                playerConnection = playerConnection,
            )
        }
    }
}

@Composable
private fun FirmaCatalogItemsRow(
    items: List<CatalogItem>,
    navController: NavController,
    playerConnection: PlayerConnection?,
) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(items, key = { it.id }) { item ->
            val isArtist = item is ArtistItem
            Column(
                modifier = Modifier
                    .width(136.dp)
                    .selectableSong((item as? SongItem)?.id) { (item as SongItem).toMediaMetadata() }
                    .clip(RoundedCornerShape(14.dp))
                    .clickable {
                        when (item) {
                            is SongItem -> playerConnection?.playQueue(YouTubeQueue.radio(item.toMediaMetadata()))
                            is AlbumItem -> navController.navigate("album/${item.id}")
                            is ArtistItem -> navController.navigate("artist/${item.id}")
                            is PlaylistItem -> navController.navigate("online_playlist/${item.id}")
                        }
                    },
            ) {
                AsyncImage(
                    model = item.thumbnail,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(136.dp)
                        .clip(if (isArtist) CircleShape else RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Normal,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val subtitle = when (item) {
                    is SongItem -> item.artists.joinToString { it.name }
                    is AlbumItem -> item.artists?.joinToString { it.name }.orEmpty()
                    is PlaylistItem -> item.author?.name.orEmpty()
                    is ArtistItem -> stringResource(R.string.firma_search_entity_artist)
                }
                if (subtitle.isNotBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

private fun formatFirmaClock(ms: Long): String {
    val totalSeconds = (ms / 1000L).coerceAtLeast(0L)
    return "%d:%02d".format(totalSeconds / 60L, totalSeconds % 60L)
}
