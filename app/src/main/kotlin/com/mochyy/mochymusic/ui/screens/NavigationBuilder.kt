// NavigationBuilder.kt

package com.mochyy.mochymusic.ui.screens

import com.mochyy.mochymusic.social.SocialFeatures
import kotlinx.coroutines.flow.first

import android.app.Activity
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import com.mochyy.mochymusic.db.entities.FormatEntity
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.composable as navigationComposable
import androidx.navigation.compose.dialog
import com.mochyy.mochymusic.ui.theme.CircleShape
import com.mochyy.mochymusic.ui.theme.RoundedCornerShape
import com.mochyy.mochymusic.ui.utils.motionEnter
import com.mochyy.mochymusic.ui.utils.motionExit
import androidx.navigation.navArgument
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.LocalDatabase
import com.mochyy.mochymusic.constants.DarkModeKey
import com.mochyy.mochymusic.ui.theme.ForceDarkTheme
import com.mochyy.mochymusic.constants.PlaylistSortType
import com.mochyy.mochymusic.constants.PureBlackKey
import com.mochyy.mochymusic.db.entities.ArtistEntity
import com.mochyy.mochymusic.db.entities.SongArtistMap
import com.mochyy.mochymusic.db.entities.SongEntity
import com.mochyy.mochymusic.ui.component.ContainerCloseEasing
import com.mochyy.mochymusic.ui.component.ContainerCloseMillis
import com.mochyy.mochymusic.ui.component.containerTransformTarget
import com.mochyy.mochymusic.ui.screens.experiences.experienceTransformKey
import com.mochyy.mochymusic.ui.screens.experiences.rememberReduceMotion
import com.mochyy.mochymusic.ui.component.ContainerOpenDamping
import com.mochyy.mochymusic.ui.component.ContainerOpenStiffness
import com.mochyy.mochymusic.ui.component.LocalNavAnimatedContentScope
import com.mochyy.mochymusic.ui.component.NavigationTitle
import com.mochyy.mochymusic.ui.component.containerTransformTarget
import com.mochyy.mochymusic.ui.screens.artist.ArtistAlbumsScreen
import com.mochyy.mochymusic.ui.screens.artist.ArtistItemsScreen
import com.mochyy.mochymusic.ui.screens.artist.ArtistScreen
import com.mochyy.mochymusic.ui.screens.artist.ArtistSongsScreen
import com.mochyy.mochymusic.ui.screens.playlist.AutoPlaylistScreen
import com.mochyy.mochymusic.ui.screens.playlist.CachePlaylistScreen
import com.mochyy.mochymusic.ui.screens.playlist.LocalPlaylistScreen
import com.mochyy.mochymusic.ui.screens.playlist.OnlinePlaylistScreen
import com.mochyy.mochymusic.ui.screens.playlist.TopPlaylistScreen
import com.mochyy.mochymusic.ui.screens.search.GenreScreen
import com.mochyy.mochymusic.ui.screens.search.OnlineSearchResult
import com.mochyy.mochymusic.ui.screens.search.SearchScreen
import com.mochyy.mochymusic.utils.rememberEnumPreference
import com.mochyy.mochymusic.utils.rememberPreference
import com.mochyy.mochymusic.ui.screens.settings.ProfileScreen
import com.mochyy.mochymusic.ui.screens.library.LibraryAlbumsScreen
import com.mochyy.mochymusic.ui.screens.SectionDetailScreen
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.mochyy.mochymusic.viewmodels.HomeViewModel
import com.mochyy.mochymusic.ui.screens.library.LibraryArtistsScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDateTime
import java.util.UUID

private val CoverRoutes = listOf("album/", "local_playlist/", "online_playlist/", "auto_playlist/", "module_store/")

private fun String?.opensFromCover(): Boolean = this != null && (CoverRoutes.any { startsWith(it) } || experienceTransformKey(this) != null)

// home moves on the card's clocks, the open spring going out and the close ease coming back, the tiny threshold keeps the spring from snapping the last 1% of the scale at the end
private val HomeRecedeSpring = spring(
    dampingRatio = ContainerOpenDamping,
    stiffness = ContainerOpenStiffness,
    visibilityThreshold = 0.001f,
)
private val HomeReturnEase = tween<Float>(ContainerCloseMillis, easing = ContainerCloseEasing)

/** Library screens recede like Home when a cover opens from them, and come back on the same clock. */
private fun libraryExitTo(route: String?): androidx.compose.animation.ExitTransition? =
    if (route.opensFromCover()) {
        scaleOut(HomeRecedeSpring, targetScale = 0.92f) + fadeOut(HomeRecedeSpring, targetAlpha = 0.45f)
    } else {
        null
    }

/** coming back from a cover page: the same clock as Home; anything else keeps the default */
private fun coverReturnFrom(route: String?): androidx.compose.animation.EnterTransition? =
    if (route.opensFromCover()) {
        scaleIn(HomeReturnEase, initialScale = 0.92f) + fadeIn(HomeReturnEase, initialAlpha = 0.45f)
    } else {
        null
    }

// a screen an album or playlist can be opened from, like the library's pages, search, an artist or home's section pages, it hands its transition scope to its covers so the page grows out of the tapped one and sinks back while the page is open like home does
private fun NavGraphBuilder.coverSourceComposable(
    route: String,
    arguments: List<androidx.navigation.NamedNavArgument> = emptyList(),
    content: @Composable androidx.compose.animation.AnimatedContentScope.(androidx.navigation.NavBackStackEntry) -> Unit,
) = composable(
    route = route,
    arguments = arguments,
    exitTransition = { libraryExitTo(targetState.destination.route) },
    popEnterTransition = { coverReturnFrom(initialState.destination.route) },
) { entry ->
    CompositionLocalProvider(LocalNavAnimatedContentScope provides this) {
        content(entry)
    }
}

private fun resolvedSettingsGridRoute(entry: androidx.navigation.NavBackStackEntry): String? {
    val route = entry.destination.route ?: return null
    if (route == com.mochyy.mochymusic.ui.screens.settings.modules.ModulePageRoutePattern) {
        val id = entry.arguments?.getString("id") ?: return null
        val page = entry.arguments?.getString("page") ?: return null
        return com.mochyy.mochymusic.ui.screens.settings.modules.modulePageRoute(id, page)
    }
    return route
}

// a settings page that expands out of its grid card when opened from the Settings grid redesign, while keeping normal transitions from list view, search, recommendations, or nested links
private fun NavGraphBuilder.settingsGridComposable(
    route: String,
    arguments: List<androidx.navigation.NamedNavArgument> = emptyList(),
    exitTransition: NavExit? = null,
    popEnterTransition: NavEnter? = null,
    content: @Composable androidx.compose.animation.AnimatedContentScope.(androidx.navigation.NavBackStackEntry) -> Unit,
) = composable(
    route = route,
    arguments = arguments,
    enterTransition = {
        val fromGrid = initialState.destination.route == com.mochyy.mochymusic.ui.screens.settings.SettingsListRoute &&
            com.mochyy.mochymusic.ui.screens.settings.SettingsGridTransition.claimForEntry(
                targetState,
                resolvedSettingsGridRoute(targetState),
            )
        if (fromGrid) fadeIn(tween(260)) else null
    },
    exitTransition = exitTransition,
    popEnterTransition = popEnterTransition,
    popExitTransition = {
        val toSettingsGrid = targetState.destination.route == com.mochyy.mochymusic.ui.screens.settings.SettingsListRoute &&
            com.mochyy.mochymusic.ui.screens.settings.SettingsGridTransition.keyForEntry(initialState.id) != null
        if (toSettingsGrid) {
            scaleOut(
                animationSpec = tween(260),
                targetScale = 0.82f,
                transformOrigin = TransformOrigin(0.5f, 0.22f),
            ) + fadeOut(tween(180))
        } else {
            null
        }
    },
) { entry ->
    val resolved = resolvedSettingsGridRoute(entry)
    val gridTransformKey = remember(entry.id, resolved) {
        com.mochyy.mochymusic.ui.screens.settings.SettingsGridTransition.claimForEntry(entry, resolved)
        com.mochyy.mochymusic.ui.screens.settings.SettingsGridTransition.keyForEntry(entry.id)
    }
    val customBg = com.mochyy.mochymusic.modules.skin.ActiveSkin.appBackground?.let { bg ->
        bg.background.screens.isEmpty() || route in bg.background.screens || "settings" in bg.background.screens
    } == true
    CompositionLocalProvider(LocalNavAnimatedContentScope provides this) {
        if (gridTransformKey != null) {
            Box(
                Modifier
                    .fillMaxSize()
                    .containerTransformTarget(
                        key = gridTransformKey,
                        sourceCornerRadius = com.mochyy.mochymusic.ui.screens.settings.SettingsGridCardCornerRadius,
                        requireSource = true,
                    )
                    .background(if (customBg) androidx.compose.ui.graphics.Color.Transparent else androidx.compose.ui.graphics.Color.Black),
            ) {
                content(entry)
            }
        } else {
            content(entry)
        }
    }
}

private fun libraryReturnFrom(route: String?): androidx.compose.animation.EnterTransition =
    if (route.opensFromCover()) {
        scaleIn(HomeReturnEase, initialScale = 0.92f) + fadeIn(HomeReturnEase, initialAlpha = 0.45f)
    } else {
        fadeIn(tween(150))
    }

private typealias NavEnter =
    androidx.compose.animation.AnimatedContentTransitionScope<androidx.navigation.NavBackStackEntry>.() -> androidx.compose.animation.EnterTransition?
private typealias NavExit =
    androidx.compose.animation.AnimatedContentTransitionScope<androidx.navigation.NavBackStackEntry>.() -> androidx.compose.animation.ExitTransition?

// every page of this graph goes through here instead of straight to the composable so its own transitions answer settings appearance animation, off means the page swaps in place, with the same defaults as navigation's
private fun NavGraphBuilder.composable(
    route: String,
    arguments: List<androidx.navigation.NamedNavArgument> = emptyList(),
    enterTransition: NavEnter? = null,
    exitTransition: NavExit? = null,
    popEnterTransition: NavEnter? = enterTransition,
    popExitTransition: NavExit? = exitTransition,
    useModuleTakeover: Boolean = true,
    content: @Composable androidx.compose.animation.AnimatedContentScope.(androidx.navigation.NavBackStackEntry) -> Unit,
) = navigationComposable(
    route = route,
    arguments = arguments,
    enterTransition = { motionEnter { enterTransition?.invoke(this) } },
    exitTransition = { motionExit { exitTransition?.invoke(this) } },
    popEnterTransition = { motionEnter { popEnterTransition?.invoke(this) } },
    popExitTransition = { motionExit { popExitTransition?.invoke(this) } },
    // a module's page can stand in for any page here, every route at once (ModuleTakeover)
    content = { entry ->
        val scope = this
        val experience = experienceTransformKey(route)
        val page: @Composable () -> Unit = {
            if (experience == null || rememberReduceMotion()) {
                scope.content(entry)
            } else {
                CompositionLocalProvider(LocalNavAnimatedContentScope provides scope) {
                    Box(Modifier.fillMaxSize().containerTransformTarget(experience, 24.dp)) { scope.content(entry) }
                }
            }
        }
        if (useModuleTakeover) {
            com.mochyy.mochymusic.ui.screens.settings.modules.ModuleTakeover(route, entry) { page() }
        } else {
            page()
        }
    },
)

private fun NavGraphBuilder.socialComposable(
    navController: NavHostController,
    route: String,
    arguments: List<androidx.navigation.NamedNavArgument> = emptyList(),
    socialTransitions: Boolean = true,
    content: @Composable androidx.compose.animation.AnimatedContentScope.(androidx.navigation.NavBackStackEntry) -> Unit,
) = composable(
    route = route,
    arguments = arguments,
    enterTransition = if (socialTransitions) ({ fadeIn(tween(250)) + slideInHorizontally { it / 6 } }) else null,
    exitTransition = if (socialTransitions) ({ fadeOut(tween(200)) }) else null,
    popEnterTransition = if (socialTransitions) ({ fadeIn(tween(250)) }) else null,
    popExitTransition = if (socialTransitions) ({ fadeOut(tween(200)) + slideOutHorizontally { it / 6 } }) else null,
    useModuleTakeover = SocialFeatures.Enabled,
    content = { entry ->
        if (SocialFeatures.Enabled) {
            content(entry)
        } else {
            androidx.compose.runtime.LaunchedEffect(entry) {
                navController.currentBackStackEntryFlow.first { it == entry }
                navController.popBackStack()
            }
        }
    },
)

@OptIn(ExperimentalMaterial3Api::class)
fun NavGraphBuilder.navigationBuilder(
    navController: NavHostController,
    scrollBehavior: TopAppBarScrollBehavior,
    activity: Activity,
    snackbarHostState: SnackbarHostState
) {
    composable(
        route = Screens.Home.route,
        // opening a cover, home sinks back and dims while the card grows toward you then comes forward again on the way back in step with the card so a back swipe scrubs both
        exitTransition = {
            if (targetState.destination.route.opensFromCover()) {
                scaleOut(HomeRecedeSpring, targetScale = 0.92f) + fadeOut(HomeRecedeSpring, targetAlpha = 0.45f)
            } else {
                null
            }
        },
        popEnterTransition = {
            if (initialState.destination.route.opensFromCover()) {
                scaleIn(HomeReturnEase, initialScale = 0.92f) + fadeIn(HomeReturnEase, initialAlpha = 0.45f)
            } else {
                fadeIn(tween(150))
            }
        },
    ) {

        CompositionLocalProvider(LocalNavAnimatedContentScope provides this) {
            val appFace by rememberEnumPreference(
                com.mochyy.mochymusic.constants.AppFaceKey,
                com.mochyy.mochymusic.constants.AppFace.DEZZY,
            )
            if (appFace == com.mochyy.mochymusic.constants.AppFace.FIRMA) {
                com.mochyy.mochymusic.ui.firma.home.FirmaHomeScreen(navController = navController)
            } else {
                HomeScreen(navController = navController, snackbarHostState = snackbarHostState)
            }
        }
    }

    coverSourceComposable(
        route = "section_detail/{sectionId}",
        arguments = listOf(
            navArgument("sectionId") {
                type = NavType.StringType
            },
        ),
    ) { backStackEntry ->
        val sectionId = backStackEntry.arguments?.getString("sectionId") ?: return@coverSourceComposable

        val homeViewModel: HomeViewModel = hiltViewModel(navController.getBackStackEntry(Screens.Home.route))
        SectionDetailScreen(
            navController = navController,
            sectionId = sectionId,
            homeViewModel = homeViewModel
        )
    }

    coverSourceComposable("history") {
        HistoryScreen(navController = navController)
    }

    composable(
        route = "coming_soon/{sectionTitle}",
        arguments = listOf(
            navArgument("sectionTitle") {
                type = NavType.StringType
            },
        ),
    ) { backStackEntry ->
        val sectionTitle = backStackEntry.arguments?.getString("sectionTitle") ?: return@composable
        ComingSoonScreen(navController = navController, sectionTitle = sectionTitle)
    }

    coverSourceComposable(Screens.Search.route) {
        val pureBlackEnabled by rememberPreference(PureBlackKey, defaultValue = false)
        val useDarkTheme = com.mochyy.mochymusic.ui.theme.rememberUseDarkTheme()
        val pureBlack = remember(pureBlackEnabled, useDarkTheme) {
            pureBlackEnabled && useDarkTheme
        }
        SearchScreen(
            navController = navController,
            pureBlack = pureBlack
        )
    }

    composable(
        route = "library",
        // a playlist opening from its cover: the Library sinks back while it grows, as Home does
        exitTransition = { libraryExitTo(targetState.destination.route) },
        popEnterTransition = { libraryReturnFrom(initialState.destination.route) },
    ) {
        val pureBlackEnabled by rememberPreference(PureBlackKey, defaultValue = false)
        val useDarkTheme = com.mochyy.mochymusic.ui.theme.rememberUseDarkTheme()
        val appFace by rememberEnumPreference(
            com.mochyy.mochymusic.constants.AppFaceKey,
            com.mochyy.mochymusic.constants.AppFace.DEZZY,
        )
        CompositionLocalProvider(LocalNavAnimatedContentScope provides this) {
            if (appFace == com.mochyy.mochymusic.constants.AppFace.FIRMA) {
                com.mochyy.mochymusic.ui.firma.library.FirmaLibraryScreen(navController = navController)
            } else {
                com.mochyy.mochymusic.ui.screens.library.LibraryHomeScreen(
                    navController = navController,
                    pureBlack = remember(pureBlackEnabled, useDarkTheme) { pureBlackEnabled && useDarkTheme },
                )
            }
        }
    }

    coverSourceComposable("library/songs") {
        com.mochyy.mochymusic.ui.screens.library.LibrarySongsScreen(navController = navController)
    }

    composable(
        route = "library/playlists",
        exitTransition = { libraryExitTo(targetState.destination.route) },
        popEnterTransition = { libraryReturnFrom(initialState.destination.route) },
    ) {
        // the scope a playlist's cover needs to grow into its page, as on Home
        CompositionLocalProvider(LocalNavAnimatedContentScope provides this) {
            com.mochyy.mochymusic.ui.screens.library.LibraryPlaylistsScreen(navController = navController)
        }
    }

    coverSourceComposable("library/added") {
        com.mochyy.mochymusic.ui.screens.library.LibraryRecentlyAddedScreen(navController = navController)
    }

    composable(com.mochyy.mochymusic.downloader.LinkDownloadsRoute) {
        com.mochyy.mochymusic.downloader.LinkDownloadsScreen(navController)
    }
    coverSourceComposable("library/downloaded_videos") {
        com.mochyy.mochymusic.ui.screens.library.LibraryDownloadedVideosScreen(navController = navController)
    }

    // one genre from the Library's Genres tab: the songs on the phone tagged with it
    coverSourceComposable(
        route = "local_genre/{name}",
        arguments = listOf(navArgument("name") { type = NavType.StringType }),
    ) {
        com.mochyy.mochymusic.ui.screens.library.LibraryGenreScreen(navController = navController)
    }

    // the library's local and cached tabs open these, the same pages again counting only that tab's songs
    com.mochyy.mochymusic.viewmodels.LibraryShelfKind.entries.forEach { shelf ->
        coverSourceComposable("library/${shelf.key}/added") {
            com.mochyy.mochymusic.ui.screens.library.LibraryRecentlyAddedScreen(navController = navController, shelf = shelf)
        }

        coverSourceComposable("library/${shelf.key}/albums") {
            com.mochyy.mochymusic.ui.screens.library.LibraryAlbumsScreen(navController = navController, shelf = shelf)
        }

        coverSourceComposable("library/${shelf.key}/artists") {
            com.mochyy.mochymusic.ui.screens.library.LibraryArtistsScreen(navController = navController, shelf = shelf)
        }

        composable(
            route = "library/${shelf.key}/playlists",
            exitTransition = { libraryExitTo(targetState.destination.route) },
            popEnterTransition = { libraryReturnFrom(initialState.destination.route) },
        ) {
            CompositionLocalProvider(LocalNavAnimatedContentScope provides this) {
                com.mochyy.mochymusic.ui.screens.library.LibraryPlaylistsScreen(navController = navController, shelf = shelf)
            }
        }
    }

    // Everything one service brought in, whatever playlist it went into: Imported from Spotify.
    coverSourceComposable(
        route = "library/imported/{source}",
        arguments = listOf(navArgument("source") { type = NavType.StringType }),
    ) {
        com.mochyy.mochymusic.ui.screens.library.LibraryImportedScreen(navController = navController)
    }

    // The Imported tab's Playlists cards: the playlists one service brought in.
    composable(
        route = "library/imported/{source}/playlists",
        arguments = listOf(navArgument("source") { type = NavType.StringType }),
        exitTransition = { libraryExitTo(targetState.destination.route) },
        popEnterTransition = { libraryReturnFrom(initialState.destination.route) },
    ) { entry ->
        CompositionLocalProvider(LocalNavAnimatedContentScope provides this) {
            com.mochyy.mochymusic.ui.screens.library.LibraryPlaylistsScreen(
                navController = navController,
                source = com.mochyy.mochymusic.importer.ImportSource.fromKey(entry.arguments?.getString("source")),
            )
        }
    }

    // the Imported tab's Albums cards: the albums one service's songs come from
    coverSourceComposable(
        route = "library/imported/{source}/albums",
        arguments = listOf(navArgument("source") { type = NavType.StringType }),
    ) {
        com.mochyy.mochymusic.ui.screens.library.LibraryAlbumsScreen(
            navController = navController,
            source = com.mochyy.mochymusic.importer.ImportSource.fromKey(it.arguments?.getString("source")),
        )
    }

    composable(Screens.Settings.route) {
        ProfileScreen(navController = navController)
    }

    composable(Screens.Videos.route) {
        com.mochyy.mochymusic.ui.screens.video.VideosScreen(
            onOpenMusicArtist = { artistId ->
                navController.navigate("artist/$artistId")
            },
        )
    }

    coverSourceComposable(Screens.Experiences.route) {
        com.mochyy.mochymusic.ui.screens.experiences.ExperiencesScreen(navController = navController)
    }
    composable("radio") {
        com.mochyy.mochymusic.radio.RadioScreen(navController)
    }
    composable("podcasts") {
        com.mochyy.mochymusic.podcast.PodcastScreen(navController)
    }
    composable("podcasts/discover") {
        com.mochyy.mochymusic.podcast.PodcastDiscoverScreen(navController)
    }
    composable("podcasts/show/{feed}", arguments = listOf(navArgument("feed") { type = NavType.StringType })) { entry ->
        entry.arguments?.getString("feed")?.let { url ->
            com.mochyy.mochymusic.podcast.PodcastShowScreen(navController, url)
        }
    }

    composable("audiobooks") {
        com.mochyy.mochymusic.ui.screens.audiobook.AudiobooksHubScreen(navController)
    }
    composable(
        route = "audiobooks/search?language={language}&genre={genre}",
        arguments = listOf(
            navArgument("language") { type = NavType.StringType; defaultValue = "" },
            navArgument("genre") { type = NavType.StringType; defaultValue = "" },
        ),
    ) { entry ->
        com.mochyy.mochymusic.ui.screens.audiobook.AudiobookSearchScreen(
            navController, entry.arguments?.getString("language"), entry.arguments?.getString("genre"),
        )
    }
    composable("audiobooks/library") {
        com.mochyy.mochymusic.ui.screens.audiobook.AudiobookLibraryScreen(navController)
    }

    composable(
        route = "music_map?search={search}",
        arguments = listOf(navArgument("search") { type = NavType.BoolType; defaultValue = false }),
    ) { entry ->
        com.mochyy.mochymusic.ui.screens.musicmap.MusicMapScreen(
            navController = navController,
            startSearch = entry.arguments?.getBoolean("search") == true,
        )
    }

    composable(com.mochyy.mochymusic.ui.player.pieces.MyPlayersRoute) {
        com.mochyy.mochymusic.ui.player.pieces.MyPlayersScreen(navController = navController)
    }

    composable("roulette") {
        com.mochyy.mochymusic.ui.screens.experiences.ExperiencesRouletteScreen(navController = navController)
    }

    composable("extras_loop") { com.mochyy.mochymusic.ui.screens.extras.LoopScreen(navController) }
    composable("extras_radio_edit") { com.mochyy.mochymusic.ui.screens.extras.RadioEditScreen(navController) }
    composable("extras_practice") { com.mochyy.mochymusic.ui.screens.extras.PracticeScreen(navController) }
    composable("extras_blind") { com.mochyy.mochymusic.ui.screens.extras.BlindTastingScreen(navController) }
    composable("extras_diary") { com.mochyy.mochymusic.ui.screens.extras.DiaryScreen(navController) }
    composable("extras_day_capsule") { com.mochyy.mochymusic.ui.screens.extras.CapsuleScreen(navController) }
    composable("extras_archaeology") { com.mochyy.mochymusic.ui.screens.extras.ArchaeologyScreen(navController) }

    composable("clima") { com.mochyy.mochymusic.ui.screens.extras.ClimaScreen(navController) }
    composable("linternas") { com.mochyy.mochymusic.ui.screens.extras.LinternasScreen(navController) }
    composable("alarma") { com.mochyy.mochymusic.ui.screens.extras.AlarmaScreen(navController) }
    composable("capsula") { com.mochyy.mochymusic.ui.screens.extras.CapsulaScreen(navController) }
    composable("dedicatoria") { com.mochyy.mochymusic.ui.screens.extras.DedicatoriaScreen(navController) }

    composable(
        route = "where_plays/{songId}?title={title}&artist={artist}&thumb={thumb}",
        arguments = listOf(
            navArgument("songId") { type = NavType.StringType },
            navArgument("title") { type = NavType.StringType; defaultValue = "" },
            navArgument("artist") { type = NavType.StringType; defaultValue = "" },
            navArgument("thumb") { type = NavType.StringType; defaultValue = "" },
        ),
    ) { entry ->
        com.mochyy.mochymusic.ui.screens.musicmap.WhereSongPlaysScreen(
            navController = navController,
            songId = entry.arguments?.getString("songId").orEmpty(),
            titleHint = entry.arguments?.getString("title").orEmpty(),
            artistHint = entry.arguments?.getString("artist").orEmpty(),
            thumbHint = entry.arguments?.getString("thumb").orEmpty(),
        )
    }

    composable(
        route = "audiobook/{bookId}",
        arguments = listOf(navArgument("bookId") { type = NavType.StringType }),
    ) { entry ->
        com.mochyy.mochymusic.ui.screens.audiobook.AudiobookDetailScreen(
            bookId = entry.arguments?.getString("bookId").orEmpty(),
            navController = navController,
        )
    }

    composable("stats") {
        com.mochyy.mochymusic.ui.screens.recap.StatsScreen(navController = navController)
    }

    composable(
        route = "time_machine?year={year}&month={month}",
        arguments = listOf(
            navArgument("year") { type = NavType.IntType; defaultValue = 0 },
            navArgument("month") { type = NavType.IntType; defaultValue = 0 },
        ),
    ) { entry ->
        com.mochyy.mochymusic.ui.screens.timemachine.TimeMachineScreen(
            navController = navController,
            startYear = entry.arguments?.getInt("year") ?: 0,
            startMonth = entry.arguments?.getInt("month") ?: 0,
        )
    }

    // Song DNA: the sheet of one song, the mix with a related artist, and the plays of the song month by month
    composable(
        route = "song_dna/{songId}",
        arguments = listOf(navArgument("songId") { type = NavType.StringType }),
    ) { entry ->
        com.mochyy.mochymusic.ui.screens.songdna.SongDnaScreen(navController, entry.arguments?.getString("songId").orEmpty())
    }

    composable(
        route = "song_dna_mix/{songId}",
        arguments = listOf(navArgument("songId") { type = NavType.StringType }),
    ) { entry ->
        com.mochyy.mochymusic.ui.screens.songdna.SongDnaMixScreen(navController, entry.arguments?.getString("songId").orEmpty())
    }

    composable(
        route = "song_dna_history/{songId}",
        arguments = listOf(navArgument("songId") { type = NavType.StringType }),
    ) { entry ->
        com.mochyy.mochymusic.ui.screens.songdna.SongDnaHistoryScreen(navController, entry.arguments?.getString("songId").orEmpty())
    }

    composable("cipher_settings") {
        com.mochyy.mochymusic.ui.screens.settings.CipherSettingsScreen(navController = navController)
    }

    composable("playback_diagnostics") {
        com.mochyy.mochymusic.ui.screens.settings.PlaybackDiagnosticsScreen(navController = navController)
    }

    composable(
        route = com.mochyy.mochymusic.ui.screens.settings.SettingsListRoute,
        // in Grid view, opening a category card sinks settings back and dims it just like Home when opening an album/playlist; list view keeps normal navigation
        exitTransition = {
            if (com.mochyy.mochymusic.ui.screens.settings.SettingsGridTransition.claimForEntry(targetState, resolvedSettingsGridRoute(targetState))) {
                scaleOut(HomeRecedeSpring, targetScale = 0.92f) + fadeOut(HomeRecedeSpring, targetAlpha = 0.45f)
            } else {
                null
            }
        },
        popEnterTransition = {
            if (com.mochyy.mochymusic.ui.screens.settings.SettingsGridTransition.keyForEntry(initialState.id) != null) {
                scaleIn(HomeReturnEase, initialScale = 0.92f) + fadeIn(HomeReturnEase, initialAlpha = 0.45f)
            } else {
                null
            }
        },
    ) {
        // on a wide screen the list itself stays at the left (MainActivity), so this side waits for a pick
        if (com.mochyy.mochymusic.ui.utils.isWideLayout()) {
            com.mochyy.mochymusic.ui.screens.settings.SettingsPanePlaceholder()
        } else {
            CompositionLocalProvider(LocalNavAnimatedContentScope provides this) {
                com.mochyy.mochymusic.ui.screens.settings.MochySettingsScreen(navController = navController)
            }
        }
    }

    // app behaviour kept general's route, so old links and search results still land on it
    settingsGridComposable("general_settings") {
        com.mochyy.mochymusic.ui.screens.settings.AppBehaviourSettingsScreen(navController = navController)
    }

    settingsGridComposable(com.mochyy.mochymusic.ui.screens.settings.SecuritySettingsRoute) {
        com.mochyy.mochymusic.ui.screens.settings.SecuritySettingsScreen(navController = navController)
    }

    settingsGridComposable(com.mochyy.mochymusic.assistant.ui.AssistantRoute) {
        com.mochyy.mochymusic.assistant.ui.AssistantScreen(navController)
    }
    composable("assistant/voices") { com.mochyy.mochymusic.assistant.ui.VoicesScreen(navController) }
    composable("assistant/name") { com.mochyy.mochymusic.assistant.ui.NameScreen(navController) }
    composable("assistant/say") { com.mochyy.mochymusic.assistant.ui.WhatToSayScreen(navController) }
    composable("assistant/missed") { com.mochyy.mochymusic.assistant.ui.MissedScreen(navController) }
    composable("assistant/taught") { com.mochyy.mochymusic.assistant.ui.TaughtScreen(navController) }
    composable("assistant/help") { com.mochyy.mochymusic.assistant.ui.HelpLearnScreen(navController) }
    composable(
        "assistant/teach?phrase={phrase}",
        arguments = listOf(navArgument("phrase") { type = NavType.StringType; defaultValue = "" }),
    ) { entry -> com.mochyy.mochymusic.assistant.ui.TeachScreen(navController, entry.arguments?.getString("phrase").orEmpty()) }

    settingsGridComposable(com.mochyy.mochymusic.ui.screens.settings.PlaybackSettingsRoute) {
        com.mochyy.mochymusic.ui.screens.settings.PlaybackSettingsScreen(navController = navController)
    }

    settingsGridComposable(com.mochyy.mochymusic.ui.screens.settings.NowPlayingSettingsRoute) {
        com.mochyy.mochymusic.ui.screens.settings.NowPlayingSettingsScreen(navController = navController)
    }

    composable(
        route = com.mochyy.mochymusic.ui.screens.devices.SteeredSettingsRoute,
        arguments = listOf(navArgument("section") { type = NavType.StringType }),
    ) { entry ->
        val section = entry.arguments?.getString("section").orEmpty()
        com.mochyy.mochymusic.ui.screens.devices.SteeredSettingsCategoryScreen(
            navController = navController,
            sectionId = section,
        )
    }

    settingsGridComposable(com.mochyy.mochymusic.ui.screens.settings.integrations.IntegrationsRoute) {
        com.mochyy.mochymusic.ui.screens.settings.integrations.IntegrationsScreen(navController = navController)
    }



    // one service's manage page, for every integration module
    composable(
        route = com.mochyy.mochymusic.ui.screens.settings.integrations.IntegrationManageRoutePattern,
        arguments = listOf(navArgument("id") { type = NavType.StringType }),
    ) { entry ->
        com.mochyy.mochymusic.ui.screens.settings.integrations.IntegrationManageScreen(
            navController = navController,
            serviceId = entry.arguments?.getString("id").orEmpty(),
        )
    }

    composable(com.mochyy.mochymusic.ui.screens.settings.integrations.discord.DiscordRoute) {
        com.mochyy.mochymusic.ui.screens.settings.integrations.discord.DiscordScreen(navController = navController)
    }

    composable(com.mochyy.mochymusic.ui.screens.settings.integrations.backup.BackupRoute) {
        com.mochyy.mochymusic.ui.screens.settings.integrations.backup.BackupScreen(navController = navController)
    }

    composable(
        route = com.mochyy.mochymusic.ui.screens.settings.integrations.ScrobbleServiceRoute,
        arguments = listOf(navArgument("site") { type = NavType.StringType }),
    ) { entry ->
        val site = com.mochyy.mochymusic.scrobble.ScrobbleSite.entries
            .find { it.name == entry.arguments?.getString("site") }
            ?: com.mochyy.mochymusic.scrobble.ScrobbleSite.LASTFM
        com.mochyy.mochymusic.ui.screens.settings.integrations.ScrobbleServiceScreen(navController = navController, site = site)
    }

    composable(com.mochyy.mochymusic.ui.screens.settings.ProxySettingsRoute) {
        com.mochyy.mochymusic.ui.screens.settings.ProxySettingsScreen(navController = navController)
    }

    composable(com.mochyy.mochymusic.ui.screens.settings.AppUpdatesRoute) {
        com.mochyy.mochymusic.ui.screens.settings.AppUpdatesScreen(navController = navController)
    }

    composable("crossmix_settings") {
        com.mochyy.mochymusic.ui.screens.settings.CrossmixSettingsScreen(navController = navController)
    }

    composable(
        route = "developer_space?person={person}",
        arguments = listOf(navArgument("person") { type = NavType.IntType; defaultValue = 0 }),
    ) { entry ->
        val person = entry.arguments?.getInt("person") ?: 0
        com.mochyy.mochymusic.ui.screens.settings.devspace.DeveloperSpaceScreen(
            navController = navController,
            initialPage = person,
        )
    }

    composable(com.mochyy.mochymusic.ui.screens.settings.devspace.DevPlaygroundRoute) {
        com.mochyy.mochymusic.ui.screens.settings.devspace.DevPlaygroundScreen(navController = navController)
    }

    settingsGridComposable(com.mochyy.mochymusic.ui.screens.settings.storage.StorageRoute) {
        com.mochyy.mochymusic.ui.screens.settings.storage.StorageScreen(navController = navController)
    }

    composable("experimental_settings") {
        com.mochyy.mochymusic.ui.screens.settings.ExperimentalSettingsScreen(navController = navController)
    }

    composable(com.mochyy.mochymusic.ui.screens.settings.importsync.ImportSyncRoute) {
        com.mochyy.mochymusic.ui.screens.settings.importsync.ImportSyncScreen(navController = navController)
    }

    composable(com.mochyy.mochymusic.ui.screens.settings.importsync.ImportProvidersRoute) {
        com.mochyy.mochymusic.ui.screens.settings.importsync.ImportProvidersScreen(navController = navController)
    }

    composable(com.mochyy.mochymusic.ui.screens.settings.importsync.ImportTuneMyMusicRoute) {
        com.mochyy.mochymusic.ui.screens.settings.importsync.TuneMyMusicImportScreen(navController = navController)
    }

    composable(com.mochyy.mochymusic.ui.screens.settings.importsync.ImportProgressRoute) {
        com.mochyy.mochymusic.ui.screens.settings.importsync.ImportProgressScreen(navController = navController)
    }

    composable(com.mochyy.mochymusic.ui.screens.settings.importsync.YouTubeSyncRoute) {
        com.mochyy.mochymusic.ui.screens.settings.importsync.YouTubeSyncScreen(navController = navController)
    }

    composable(
        route = com.mochyy.mochymusic.ui.screens.settings.importsync.AccountImportRoutePattern,
        arguments = listOf(
            navArgument("service") { type = NavType.StringType },
            // what a Re-sync opened the page for, and the services Re-sync all goes on to
            navArgument("resync") {
                type = NavType.StringType
                nullable = true
                defaultValue = null
            },
            navArgument("then") {
                type = NavType.StringType
                nullable = true
                defaultValue = null
            },
        ),
    ) {
        com.mochyy.mochymusic.ui.screens.settings.importsync.AccountImportScreen(navController = navController)
    }


    composable("equalizer") {
        com.mochyy.mochymusic.ui.screens.equalizer.EqualizerScreen(navController = navController)
    }

    composable("gesture_settings") {
        com.mochyy.mochymusic.ui.screens.gesture.GestureScreen(navController = navController)
    }

    settingsGridComposable("customisation_settings") {
        com.mochyy.mochymusic.ui.screens.gesture.CustomisationScreen(navController = navController)
    }

    settingsGridComposable("audio_lab") {
        com.mochyy.mochymusic.ui.screens.audiolab.AudioLabScreen(navController = navController)
    }

    composable("dj") {
        com.mochyy.mochymusic.ui.screens.dj.Dj3dScreen(navController = navController)
    }

    composable("dj_settings") {
        com.mochyy.mochymusic.ui.screens.dj.DjSettingsScreen(navController = navController)
    }

    composable("dj_models") {
        com.mochyy.mochymusic.ui.screens.dj.DjModelsScreen(navController = navController)
    }

    composable("listen_together") {
        com.mochyy.mochymusic.ui.screens.listentogether.ListenTogetherEntryScreen(navController = navController)
    }

    composable("listen_together/create") {
        com.mochyy.mochymusic.ui.screens.listentogether.ListenTogetherCreateScreen(navController = navController)
    }

    composable("listen_together/room") {
        com.mochyy.mochymusic.ui.screens.listentogether.ListenTogetherRoomScreen(navController = navController)
    }

    composable("listen_together/chat") {
        com.mochyy.mochymusic.ui.screens.listentogether.ListenTogetherChatScreen(navController = navController)
    }

    composable("listen_together/people") {
        com.mochyy.mochymusic.ui.screens.listentogether.ListenTogetherPeopleScreen(navController = navController)
    }

    composable("listen_together/proposals") {
        com.mochyy.mochymusic.ui.screens.listentogether.ListenTogetherProposalsScreen(navController = navController)
    }

    composable(com.mochyy.mochymusic.ui.firma.settings.FirmaPalettePickerRoute) {
        val sheetState = com.mochyy.mochymusic.ui.component.LocalPlayerBottomSheetState.current
        com.mochyy.mochymusic.ui.firma.settings.FirmaPalettePickerScreen(
            navController = navController,
            onOpenPlayer = { sheetState?.expandSoft() },
        )
    }

    composable(com.mochyy.mochymusic.ui.firma.settings.FirmaThemeCreatorRoute) {
        com.mochyy.mochymusic.ui.firma.settings.FirmaThemeCreatorScreen(navController = navController)
    }

    // Clips: short music videos from Loops ("Para ti"); create and Loops sign-in are their own pages
    socialComposable(navController, "clips", socialTransitions = false) {
        com.mochyy.mochymusic.ui.screens.clips.ClipsScreen(navController = navController)
    }

    socialComposable(navController, "clips/create", socialTransitions = false) {
        com.mochyy.mochymusic.ui.screens.clips.ClipsCreateScreen(navController = navController)
    }

    socialComposable(navController, "clips/loops-login", socialTransitions = false) {
        com.mochyy.mochymusic.ui.screens.clips.LoopsLoginScreen(navController = navController)
    }

    socialComposable(navController, "social/welcome") {
        com.mochyy.mochymusic.ui.screens.social.SocialWelcomeScreen(navController = navController)
    }

    socialComposable(navController, "social/key") {
        com.mochyy.mochymusic.ui.screens.social.SocialKeyScreen(navController = navController)
    }

    socialComposable(navController, "social/restore") {
        com.mochyy.mochymusic.ui.screens.social.SocialRestoreScreen(navController = navController)
    }

    socialComposable(navController, "social/me") {
        com.mochyy.mochymusic.ui.screens.profile.UserProfileScreenRoute(navController = navController)
    }

    socialComposable(navController, "social/edit") {
        com.mochyy.mochymusic.ui.screens.social.SocialEditScreen(navController = navController)
    }

    socialComposable(navController, "social/user/{pubkey}") {
        com.mochyy.mochymusic.ui.screens.social.SocialProfileScreen(navController = navController)
    }

    socialComposable(navController, "social/card") {
        com.mochyy.mochymusic.ui.screens.social.SocialCardScreen(navController = navController)
    }

    socialComposable(navController, "social/card/{pubkey}") {
        com.mochyy.mochymusic.ui.screens.social.SocialCardScreen(navController = navController)
    }

    socialComposable(navController, "social/scan") {
        com.mochyy.mochymusic.ui.screens.social.SocialScanScreen(navController = navController)
    }

    socialComposable(navController, "social/friends") {
        com.mochyy.mochymusic.ui.screens.social.SocialFriendsScreen(navController = navController)
    }

    socialComposable(navController, "social/add") {
        com.mochyy.mochymusic.ui.screens.social.SocialAddScreen(navController = navController)
    }

    socialComposable(navController, "social/requests") {
        com.mochyy.mochymusic.ui.screens.social.SocialRequestsScreen(navController = navController)
    }

    socialComposable(navController, "social/chats") {
        com.mochyy.mochymusic.ui.screens.social.SocialChatsScreen(navController = navController)
    }

    socialComposable(navController, "social/chat/{pubkey}") {
        com.mochyy.mochymusic.ui.screens.social.SocialChatScreen(navController = navController)
    }

    socialComposable(navController, "social/group/new") {
        com.mochyy.mochymusic.ui.screens.social.SocialNewGroupScreen(navController = navController)
    }

    // the chat of a group: the same screen as a chat with one person, which shows the group parts when the id is a group
    socialComposable(navController, "social/group/{id}") {
        com.mochyy.mochymusic.ui.screens.social.SocialChatScreen(navController = navController)
    }

    socialComposable(navController, "social/settings/calls") {
        com.mochyy.mochymusic.ui.screens.calls.CallSettingsScreen(navController = navController)
    }

    // a voice call: "new" with ?peer= starts one, an id opens the ringing or running one
    socialComposable(
        navController,
        route = "call/{id}?answer={answer}&peer={peer}&video={video}",
        socialTransitions = false,
        arguments = listOf(
            navArgument("id") { type = NavType.StringType },
            navArgument("answer") { type = NavType.BoolType; defaultValue = false },
            navArgument("video") { type = NavType.BoolType; defaultValue = false },
            navArgument("peer") { type = NavType.StringType; nullable = true; defaultValue = null },
        ),
    ) {
        com.mochyy.mochymusic.ui.screens.calls.CallScreen(navController = navController)
    }

    socialComposable(navController, "social/settings") {
        com.mochyy.mochymusic.ui.screens.social.SocialSettingsScreen(navController = navController)
    }

    socialComposable(navController, "social/privacy") {
        com.mochyy.mochymusic.ui.screens.social.SocialPrivacyScreen(navController = navController)
    }

    socialComposable(navController, "social/notifications") {
        com.mochyy.mochymusic.ui.screens.social.SocialNotificationsScreen(navController = navController)
    }

    socialComposable(navController, "social/feed") {
        com.mochyy.mochymusic.ui.screens.social.SocialFeedScreen(navController = navController)
    }

    socialComposable(navController, "social/liked") {
        com.mochyy.mochymusic.ui.screens.social.LikedPostsScreen(navController = navController)
    }

    socialComposable(navController, "social/post/{id}") {
        com.mochyy.mochymusic.ui.screens.social.SocialPostScreen(navController = navController)
    }

    socialComposable(
        navController,
        route = "social/compose?song={song}",
        arguments = listOf(navArgument("song") { type = NavType.BoolType; defaultValue = false }),
    ) {
        com.mochyy.mochymusic.ui.screens.social.SocialComposeScreen(navController = navController)
    }

    socialComposable(navController, "social/activity") {
        com.mochyy.mochymusic.ui.screens.social.SocialActivityScreen(navController = navController)
    }

    socialComposable(navController, "social/nearby") {
        com.mochyy.mochymusic.ui.screens.social.SocialNearbyScreen(navController = navController)
    }

    socialComposable(navController, "social/map") {
        com.mochyy.mochymusic.ui.screens.social.SocialMapScreen(navController = navController)
    }

    socialComposable(navController, "social/report/{pubkey}") {
        com.mochyy.mochymusic.ui.screens.social.SocialReportScreen(navController = navController)
    }

    socialComposable(navController, "social/blocked") {
        com.mochyy.mochymusic.ui.screens.social.SocialPeopleListScreen(navController = navController, blocked = true)
    }

    socialComposable(navController, "social/muted") {
        com.mochyy.mochymusic.ui.screens.social.SocialPeopleListScreen(navController = navController, blocked = false)
    }

    composable("connect") {
        com.mochyy.mochymusic.ui.screens.connect.ConnectRadarScreen(navController = navController)
    }

    composable("connect/device/{id}") { entry ->
        com.mochyy.mochymusic.ui.screens.connect.ConnectDeviceScreen(
            navController = navController,
            deviceId = entry.arguments?.getString("id").orEmpty(),
        )
    }

    composable("connect/session") {
        com.mochyy.mochymusic.ui.screens.connect.ConnectSessionScreen(navController = navController)
    }

    composable("connect/link") { entry ->
        com.mochyy.mochymusic.ui.screens.connect.ConnectLinkScreen(navController = navController, entry = entry)
    }

    composable("connect/scan") {
        com.mochyy.mochymusic.ui.screens.connect.ConnectScanScreen(
            navController = navController,
            title = androidx.compose.ui.res.stringResource(com.mochyy.mochymusic.R.string.connect_scan_computer),
        )
    }

    composable("recognize") {
        com.mochyy.mochymusic.ui.screens.recognize.RecognizeScreen(navController = navController)
    }

    composable("recognize/result/{id}") { entry ->
        com.mochyy.mochymusic.ui.screens.recognize.RecognizeResultScreen(
            navController = navController,
            id = entry.arguments?.getString("id")?.toLongOrNull() ?: -1L,
        )
    }

    composable("recognize/party") {
        com.mochyy.mochymusic.ui.screens.recognize.RecognizePartyScreen(navController = navController)
    }

    composable("recognize/words") {
        com.mochyy.mochymusic.ui.screens.recognize.RecognizeWordsScreen(navController = navController)
    }

    composable("recognize/history") {
        com.mochyy.mochymusic.ui.screens.recognize.RecognizeHistoryScreen(navController = navController)
    }

    composable("audio_fx") {
        com.mochyy.mochymusic.ui.screens.audiolab.AudioFxScreen(navController = navController)
    }

    composable("audio_stage") {
        com.mochyy.mochymusic.ui.screens.audiolab.stage.StageScreen(navController = navController)
    }

    composable("audio_mixer") {
        com.mochyy.mochymusic.ui.screens.audiolab.mixer.MixerScreen(navController = navController)
    }

    composable("audio_mixer_bus/{id}", arguments = listOf(navArgument("id") { type = NavType.IntType })) { entry ->
        com.mochyy.mochymusic.ui.screens.audiolab.mixer.BusScreen(navController = navController, busId = entry.arguments?.getInt("id") ?: 0)
    }

    composable("audio_liveprog/{uid}", arguments = listOf(navArgument("uid") { type = NavType.LongType })) { entry ->
        com.mochyy.mochymusic.ui.screens.audiolab.mixer.LiveprogEditorScreen(navController = navController, uid = entry.arguments?.getLong("uid") ?: 0L)
    }

    composable("audio_quality") {
        com.mochyy.mochymusic.ui.screens.audiolab.AudioQualityScreen(navController = navController)
    }

    composable("audio_pass") {
        com.mochyy.mochymusic.ui.screens.audiolab.AudioPassScreen(navController = navController)
    }

    settingsGridComposable(com.mochyy.mochymusic.ui.screens.settings.modules.ModulesRoute) {
        com.mochyy.mochymusic.ui.screens.settings.modules.ModulesScreen(navController = navController)
    }
    // one shelf of the module manager
    composable(
        route = com.mochyy.mochymusic.ui.screens.settings.modules.ModuleCategoryRoutePattern,
        arguments = listOf(navArgument("id") { type = NavType.StringType }),
    ) { entry ->
        com.mochyy.mochymusic.ui.screens.settings.modules.ModuleCategoryScreen(
            navController = navController,
            category = com.mochyy.mochymusic.modules.ModuleCategory.fromWire(entry.arguments?.getString("id")) ?: com.mochyy.mochymusic.modules.ModuleCategory.Sources,
        )
    }
    // the node editor, opened on one slot's node when a setting sent us here
    settingsGridComposable(
        route = com.mochyy.mochymusic.ui.screens.settings.appmanager.AppManagerRoutePattern,
        arguments = listOf(navArgument("focus") { type = NavType.StringType; nullable = true; defaultValue = null }),
    ) { entry ->
        com.mochyy.mochymusic.ui.screens.settings.appmanager.AppManagerScreen(
            navController = navController,
            focus = com.mochyy.mochymusic.modules.graph.Slot.fromWire(entry.arguments?.getString("focus")),
        )
    }
    // expands from the Module store card in Settings grid, and also acts as a cover source when a module opens its store page
    settingsGridComposable(
        route = com.mochyy.mochymusic.ui.screens.settings.modules.ModuleBrowserRoute,
        exitTransition = { libraryExitTo(targetState.destination.route) },
        popEnterTransition = { coverReturnFrom(initialState.destination.route) },
    ) {
        com.mochyy.mochymusic.ui.screens.settings.modules.ModuleBrowserScreen(navController = navController)
    }
    // one of the store's charts on its own page, on the store's own list so it never asks the feed again
    coverSourceComposable(
        route = com.mochyy.mochymusic.ui.screens.settings.modules.ModuleChartRoutePattern,
        arguments = listOf(navArgument("chart") { type = NavType.StringType }),
    ) { entry ->
        val browser = remember(entry) { navController.getBackStackEntry(com.mochyy.mochymusic.ui.screens.settings.modules.ModuleBrowserRoute) }
        com.mochyy.mochymusic.ui.screens.settings.modules.ModuleChartScreen(
            navController = navController,
            chart = com.mochyy.mochymusic.modules.browser.StoreChart.fromWire(entry.arguments?.getString("chart"))
                ?: com.mochyy.mochymusic.modules.browser.StoreChart.Popular,
            viewModel = hiltViewModel(browser),
        )
    }
    composable(
        route = com.mochyy.mochymusic.ui.screens.settings.modules.ModuleStoreRoutePattern,
        arguments = listOf(navArgument("post") { type = NavType.StringType }),
        enterTransition = { fadeIn(tween(300)) },
        popExitTransition = {
            scaleOut(animationSpec = tween(260), targetScale = 0.82f, transformOrigin = TransformOrigin(0.5f, 0.22f)) + fadeOut(tween(180))
        },
    ) { entry ->
        // the store page borrows the browser's list, so opening a module never waits on the feed again
        val browser = remember(entry) { navController.getBackStackEntry(com.mochyy.mochymusic.ui.screens.settings.modules.ModuleBrowserRoute) }
        CompositionLocalProvider(LocalNavAnimatedContentScope provides this) {
            com.mochyy.mochymusic.ui.screens.settings.modules.ModuleStoreScreen(
                navController = navController,
                post = entry.arguments?.getString("post").orEmpty(),
                viewModel = hiltViewModel(browser),
            )
        }
    }

    composable(
        route = com.mochyy.mochymusic.ui.screens.settings.modules.ModuleRoutePattern,
        arguments = listOf(navArgument("id") { type = NavType.StringType }),
    ) { entry ->
        com.mochyy.mochymusic.ui.screens.settings.modules.ModuleScreen(
            navController = navController,
            id = entry.arguments?.getString("id").orEmpty(),
        )
    }

    settingsGridComposable(
        route = com.mochyy.mochymusic.ui.screens.settings.modules.ModulePageRoutePattern,
        arguments = listOf(navArgument("id") { type = NavType.StringType }, navArgument("page") { type = NavType.StringType }),
    ) { entry ->
        com.mochyy.mochymusic.ui.screens.settings.modules.ModulePageScreen(
            navController = navController,
            id = entry.arguments?.getString("id").orEmpty(),
            pageId = entry.arguments?.getString("page").orEmpty(),
        )
    }

    composable(
        route = "browse/{browseId}",
        arguments = listOf(
            navArgument("browseId") {
                type = NavType.StringType
            }
        )
    ) {
        BrowseScreen(
            navController,
            scrollBehavior,
            it.arguments?.getString("browseId")
        )
    }

    composable(
        route = "search/{query}",
        arguments = listOf(
            navArgument("query") {
                type = NavType.StringType
            },
        ),
        enterTransition = {
            fadeIn(tween(250))
        },
        exitTransition = {
            when {
                targetState.destination.route.opensFromCover() -> libraryExitTo(targetState.destination.route)
                targetState.destination.route?.startsWith("search/") == true -> fadeOut(tween(200))
                else -> fadeOut(tween(200)) + slideOutHorizontally { -it / 2 }
            }
        },
        popEnterTransition = {
            when {
                initialState.destination.route.opensFromCover() -> coverReturnFrom(initialState.destination.route)
                initialState.destination.route?.startsWith("search/") == true -> fadeIn(tween(250))
                else -> fadeIn(tween(250)) + slideInHorizontally { -it / 2 }
            }
        },
        popExitTransition = {
            fadeOut(tween(200))
        },
    ) {
        CompositionLocalProvider(LocalNavAnimatedContentScope provides this) {
            OnlineSearchResult(navController)
        }
    }

    composable(
        route = "album/{albumId}",
        arguments = listOf(
            navArgument("albumId") {
                type = NavType.StringType
            },
        ),

        enterTransition = { fadeIn(tween(300)) },
        exitTransition = { libraryExitTo(targetState.destination.route) ?: fadeOut(tween(200)) },
        popEnterTransition = { coverReturnFrom(initialState.destination.route) ?: fadeIn(tween(300)) },

        popExitTransition = {
            scaleOut(
                animationSpec = tween(260),
                targetScale = 0.82f,
                transformOrigin = TransformOrigin(0.5f, 0.22f),
            ) + fadeOut(tween(180))
        },
    ) {
        CompositionLocalProvider(LocalNavAnimatedContentScope provides this) {
            AlbumScreen(navController, scrollBehavior)
        }
    }

    coverSourceComposable(
        route = "artist/{artistId}",
        arguments = listOf(
            navArgument("artistId") {
                type = NavType.StringType
            },
        ),
    ) {
        ArtistScreen(navController, scrollBehavior)
    }

    coverSourceComposable(
        route = "artist/{artistId}/songs",
        arguments = listOf(
            navArgument("artistId") {
                type = NavType.StringType
            },
        ),
    ) {
        ArtistSongsScreen(navController, scrollBehavior)
    }

    coverSourceComposable(
        route = "artist/{artistId}/albums",
        arguments = listOf(
            navArgument("artistId") {
                type = NavType.StringType
            }
        )
    ) {
        ArtistAlbumsScreen(navController, scrollBehavior)
    }

    // "similar to <artist>": the artists, playlists and songs around one artist, from its page
    coverSourceComposable(
        route = "artist/{artistId}/similar",
        arguments = listOf(
            navArgument("artistId") {
                type = NavType.StringType
            },
        ),
    ) {
        com.mochyy.mochymusic.ui.screens.artist.ArtistSimilarScreen(navController)
    }

    coverSourceComposable(
        route = "artist/{artistId}/items?browseId={browseId}?params={params}",
        arguments = listOf(
            navArgument("artistId") {
                type = NavType.StringType
            },
            navArgument("browseId") {
                type = NavType.StringType
                nullable = true
            },
            navArgument("params") {
                type = NavType.StringType
                nullable = true
            },
        ),
    ) {
        ArtistItemsScreen(navController, scrollBehavior)
    }

    composable(
        route = "online_playlist/{playlistId}",
        arguments = listOf(
            navArgument("playlistId") {
                type = NavType.StringType
            },
        ),
        enterTransition = { fadeIn(tween(300)) },
        exitTransition = { libraryExitTo(targetState.destination.route) ?: fadeOut(tween(200)) },
        popEnterTransition = { coverReturnFrom(initialState.destination.route) ?: fadeIn(tween(300)) },

        popExitTransition = {
            scaleOut(
                animationSpec = tween(260),
                targetScale = 0.82f,
                transformOrigin = TransformOrigin(0.5f, 0.22f),
            ) + fadeOut(tween(180))
        },
    ) {
        CompositionLocalProvider(LocalNavAnimatedContentScope provides this) {
            OnlinePlaylistScreen(navController, scrollBehavior)
        }
    }

    composable(
        route = "local_playlist/{playlistId}?mixIt={mixIt}",
        arguments = listOf(
            navArgument("playlistId") {
                type = NavType.StringType
            },
            navArgument("mixIt") {
                type = NavType.BoolType
                defaultValue = false
            },
        ),
        enterTransition = { fadeIn(tween(300)) },
        exitTransition = { libraryExitTo(targetState.destination.route) ?: fadeOut(tween(200)) },
        popEnterTransition = { coverReturnFrom(initialState.destination.route) ?: fadeIn(tween(300)) },

        popExitTransition = {
            scaleOut(
                animationSpec = tween(260),
                targetScale = 0.82f,
                transformOrigin = TransformOrigin(0.5f, 0.22f),
            ) + fadeOut(tween(180))
        },
    ) {
        CompositionLocalProvider(LocalNavAnimatedContentScope provides this) {
            LocalPlaylistScreen(navController, scrollBehavior)
        }
    }

    composable(
        route = "auto_playlist/{playlist}",
        arguments = listOf(
            navArgument("playlist") {
                type = NavType.StringType
            },
        ),
        enterTransition = { fadeIn(tween(300)) },
        exitTransition = { libraryExitTo(targetState.destination.route) ?: fadeOut(tween(200)) },
        popEnterTransition = { coverReturnFrom(initialState.destination.route) ?: fadeIn(tween(300)) },

        popExitTransition = {
            scaleOut(
                animationSpec = tween(260),
                targetScale = 0.82f,
                transformOrigin = TransformOrigin(0.5f, 0.22f),
            ) + fadeOut(tween(180))
        },
    ) {
        CompositionLocalProvider(LocalNavAnimatedContentScope provides this) {
            AutoPlaylistScreen(navController, scrollBehavior)
        }
    }

    composable(
        route = "cache_playlist/{playlist}",
        arguments = listOf(
            navArgument("playlist") {
                type = NavType.StringType
            },
        ),
    ) {
        CachePlaylistScreen(navController, scrollBehavior)
    }

    composable(
        route = "top_playlist/{top}",
        arguments = listOf(
            navArgument("top") {
                type = NavType.StringType
            },
        ),
    ) {
        TopPlaylistScreen(navController, scrollBehavior)
    }

    coverSourceComposable(
        route = "genre/{browseId}?params={params}",
        arguments = listOf(
            navArgument("browseId") {
                type = NavType.StringType
            },
            navArgument("params") {
                type = NavType.StringType
                nullable = true
            },
        ),
    ) {
        val pureBlackEnabled by rememberPreference(PureBlackKey, defaultValue = false)
        val useDarkTheme = com.mochyy.mochymusic.ui.theme.rememberUseDarkTheme()
        GenreScreen(
            navController = navController,
            pureBlack = remember(pureBlackEnabled, useDarkTheme) {
                pureBlackEnabled && useDarkTheme
            },
        )
    }

    composable(
        route = "youtube_browse/{browseId}?params={params}",
        arguments = listOf(
            navArgument("browseId") {
                type = NavType.StringType
                nullable = true
            },
            navArgument("params") {
                type = NavType.StringType
                nullable = true
            },
        ),
    ) {
        YouTubeBrowseScreen(navController)
    }

    coverSourceComposable("library/albums") {
        com.mochyy.mochymusic.ui.screens.library.LibraryAlbumsScreen(navController = navController)
    }

    coverSourceComposable("library/artists") {
        com.mochyy.mochymusic.ui.screens.library.LibraryArtistsScreen(navController = navController)
    }
}
