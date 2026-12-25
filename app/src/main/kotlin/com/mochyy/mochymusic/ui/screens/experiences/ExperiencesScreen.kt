/*
 * Dezzy Project Original (2026)
 * Dezzy (github.com/dezzy-music)
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.mochyy.mochymusic.ui.screens.experiences

import android.net.Uri
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.navigation.NavController
import com.mochyy.mochymusic.LocalAppBarHeight
import com.mochyy.mochymusic.LocalDatabase
import com.mochyy.mochymusic.LocalPlayerAwareWindowInsets
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.audiobook.Audiobook
import com.mochyy.mochymusic.audiobook.AudiobookProgress
import com.mochyy.mochymusic.audiobook.AudiobookRepository
import com.mochyy.mochymusic.downloader.LinkDownloadsRoute
import com.mochyy.mochymusic.ui.component.LocalMenuState
import com.mochyy.mochymusic.ui.component.SectionDrawerEntry
import com.mochyy.mochymusic.ui.component.SectionDrawerScaffold
import com.mochyy.mochymusic.ui.component.SectionTopBar
import com.mochyy.mochymusic.ui.screens.Screens
import com.mochyy.mochymusic.ui.screens.recap.loadRewarpYear
import com.mochyy.mochymusic.ui.screens.recap.rewrapYearFor
import com.mochyy.mochymusic.ui.screens.recap.showRewarpStory
import com.mochyy.mochymusic.ui.screens.recap.toStoredMillis
import com.mochyy.mochymusic.ui.screens.settings.SettingsListRoute
import com.mochyy.mochymusic.ui.theme.LocalAppPalette
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Experiences that are finished but not shown for now; take a key out of here to bring its card back. */
private val HiddenExperiences = setOf(
    "extras_loop", "extras_radio_edit", "extras_practice", "extras_blind", "extras_diary", "extras_day_capsule",
    "extras_archaeology", "clima", "linternas", "alarma", "capsula", "dedicatoria",
)

private data class ExperienceLink(
    val key: String,
    @DrawableRes val icon: Int,
    val title: String,
    val subtitle: String,
    val route: String,
)

@HiltViewModel
class ExperiencesViewModel @Inject constructor(repository: AudiobookRepository) : ViewModel() {
    val userShelf: StateFlow<List<Audiobook>> = repository.userShelf
    val progressMap: StateFlow<Map<String, AudiobookProgress>> = repository.progressMap
}

internal fun experienceTransformKey(route: String): String? {
    val base = route.substringBefore('?').substringBefore('/')
    return when (base) {
        "music_map", "time_machine", "song_dna", "audiobooks", "audiobook", "stats", "roulette", "dj" -> "experience/$base"
        // their inner pages keep the normal transition
        "podcasts", "radio" -> if (route == base) "experience/$base" else null
        else -> null
    }
}

@Composable
fun ExperiencesScreen(navController: NavController, viewModel: ExperiencesViewModel = hiltViewModel()) {
    val database = LocalDatabase.current
    val playerConnection = LocalPlayerConnection.current
    val menuState = LocalMenuState.current
    val palette = LocalAppPalette.current
    val reduceMotion = rememberReduceMotion()
    val bottomBarHeight = LocalAppBarHeight.current
    val look = rememberExperienceLook()
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    val today = remember { LocalDate.now() }
    val rewrapSeasonYear = remember(today) { rewrapYearFor(today) }
    val useAnytime = rewrapSeasonYear == null
    val fallbackRecapYear = rewrapSeasonYear ?: if (today.monthValue == 1) today.year - 1 else today.year
    val recapYear by produceState(fallbackRecapYear, database, today, useAnytime) {
        val loadedYear = withContext(Dispatchers.IO) {
            loadRewarpYear(database, today, anytime = useAnytime)?.first?.range?.year
        }
        value = loadedYear ?: fallbackRecapYear
    }
    val weekStart = remember(today) { today.minusDays(6).toStoredMillis() }
    val weekEnd = remember(today) { today.plusDays(1).toStoredMillis() }
    val weekMs by remember(database, weekStart, weekEnd) {
        database.getTotalPlayTimeInRange(weekStart, weekEnd)
    }.collectAsState(initial = 0L)
    val weekPlayTime = (weekMs ?: 0L).coerceAtLeast(0L)

    val mediaMetadata by remember(playerConnection) {
        playerConnection?.mediaMetadata ?: flowOf(null)
    }.collectAsState(initial = null)
    val topSong by remember(database) {
        database.mostPlayedSongs(fromTimeStamp = 0L, limit = 2)
    }.collectAsState(initial = emptyList())
    val recentSong = topSong.firstOrNull()?.song
    val yearCovers = topSong.mapNotNull { it.song.thumbnailUrl }
    val dnaSongId = mediaMetadata?.id ?: recentSong?.id
    val dnaSongTitle = mediaMetadata?.title ?: recentSong?.title

    val shelf by viewModel.userShelf.collectAsState()
    val progress by viewModel.progressMap.collectAsState()
    val inProgressBook = remember(shelf, progress) {
        val byId = shelf.associateBy { it.id }
        progress.values.asSequence()
            .filter { !it.finished && (it.chapterIndex > 0 || it.positionMs > 0L) }
            .sortedByDescending { it.updatedAtMs }
            .mapNotNull { byId[it.bookId] }
            .firstOrNull()
    }

    // the finished ones that stay hidden for now, see HiddenExperiences
    val tiles = listOf(
        ExperienceLink(
            key = "extras_loop",
            icon = R.drawable.repeat,
            title = stringResource(R.string.exp_loop_title),
            subtitle = stringResource(R.string.exp_loop_subtitle),
            route = "extras_loop",
        ),
        ExperienceLink(
            key = "extras_radio_edit",
            icon = R.drawable.edit,
            title = stringResource(R.string.exp_radio_edit_title),
            subtitle = stringResource(R.string.exp_radio_edit_subtitle),
            route = "extras_radio_edit",
        ),
        ExperienceLink(
            key = "extras_practice",
            icon = R.drawable.speed,
            title = stringResource(R.string.exp_practice_title),
            subtitle = stringResource(R.string.exp_practice_subtitle),
            route = "extras_practice",
        ),
        ExperienceLink(
            key = "extras_blind",
            icon = R.drawable.sparks,
            title = stringResource(R.string.exp_blind_title),
            subtitle = stringResource(R.string.exp_blind_subtitle),
            route = "extras_blind",
        ),
        ExperienceLink(
            key = "extras_diary",
            icon = R.drawable.history,
            title = stringResource(R.string.exp_diary_title),
            subtitle = stringResource(R.string.exp_diary_subtitle),
            route = "extras_diary",
        ),
        ExperienceLink(
            key = "extras_day_capsule",
            icon = R.drawable.image,
            title = stringResource(R.string.exp_capsule_title),
            subtitle = stringResource(R.string.exp_capsule_subtitle),
            route = "extras_day_capsule",
        ),
        ExperienceLink(
            key = "extras_archaeology",
            icon = R.drawable.explore_outlined,
            title = stringResource(R.string.exp_dig_title),
            subtitle = stringResource(R.string.exp_dig_subtitle),
            route = "extras_archaeology",
        ),
        ExperienceLink(
            key = "clima",
            icon = R.drawable.cloud,
            title = stringResource(R.string.extras_tile_clima),
            subtitle = stringResource(R.string.extras_tile_clima_sub),
            route = "clima",
        ),
        ExperienceLink(
            key = "linternas",
            icon = R.drawable.auto_awesome,
            title = stringResource(R.string.extras_tile_torch),
            subtitle = stringResource(R.string.extras_tile_torch_sub),
            route = "linternas",
        ),
        ExperienceLink(
            key = "alarma",
            icon = R.drawable.timer,
            title = stringResource(R.string.extras_tile_alarm),
            subtitle = stringResource(R.string.extras_tile_alarm_sub),
            route = "alarma",
        ),
        ExperienceLink(
            key = "capsula",
            icon = R.drawable.lock,
            title = stringResource(R.string.extras_tile_capsule),
            subtitle = stringResource(R.string.extras_tile_capsule_sub),
            route = "capsula",
        ),
        ExperienceLink(
            key = "dedicatoria",
            icon = R.drawable.mic,
            title = stringResource(R.string.extras_tile_dedic),
            subtitle = stringResource(R.string.extras_tile_dedic_sub),
            route = "dedicatoria",
        ),
    )

    val links = listOf(
        ExperienceLink(
            key = "universal_downloader",
            icon = R.drawable.download,
            title = stringResource(R.string.exp_ot_downloader_title),
            subtitle = stringResource(R.string.exp_ot_downloader_subtitle),
            route = LinkDownloadsRoute,
        ),
        ExperienceLink(
            key = "history",
            icon = R.drawable.history,
            title = stringResource(R.string.exp_ot_history_title),
            subtitle = stringResource(R.string.exp_ot_history_subtitle),
            route = "history",
        ),
        ExperienceLink(
            key = "downloads",
            icon = R.drawable.download,
            title = stringResource(R.string.exp_ot_downloads_title),
            subtitle = stringResource(R.string.exp_ot_downloads_subtitle),
            route = "auto_playlist/downloaded",
        ),
        ExperienceLink(
            key = "together",
            icon = R.drawable.group,
            title = stringResource(R.string.exp_ot_together_title),
            subtitle = stringResource(R.string.exp_ot_together_subtitle),
            route = "listen_together",
        ),
        ExperienceLink(
            key = "recognize",
            icon = R.drawable.mic,
            title = stringResource(R.string.exp_ot_recognize_title),
            subtitle = stringResource(R.string.exp_ot_recognize_subtitle),
            route = "recognize",
        ),
    )

    val scrollToTop: () -> Unit = {
        scope.launch {
            if (reduceMotion) listState.scrollToItem(0) else listState.animateScrollToItem(0)
        }
    }

    val drawerEntries = listOf(
        SectionDrawerEntry.Nav(
            iconRes = R.drawable.sparks,
            label = stringResource(R.string.section_drawer_experiences),
            selected = true,
            onClick = scrollToTop,
        ),
        SectionDrawerEntry.Nav(
            iconRes = R.drawable.ic_audiobooks_outline,
            label = stringResource(R.string.section_drawer_audiobooks),
            onClick = { navController.navigate("audiobooks") { launchSingleTop = true } },
        ),
        SectionDrawerEntry.Nav(
            iconRes = R.drawable.graphic_eq,
            label = stringResource(R.string.section_drawer_podcasts),
            onClick = { navController.navigate("podcasts") { launchSingleTop = true } },
        ),
        SectionDrawerEntry.Nav(
            iconRes = R.drawable.radio,
            label = stringResource(R.string.section_drawer_radio),
            onClick = { navController.navigate("radio") { launchSingleTop = true } },
        ),
        SectionDrawerEntry.SpacerGap(),
        SectionDrawerEntry.Nav(
            iconRes = R.drawable.language,
            label = stringResource(R.string.section_drawer_map),
            onClick = { navController.navigate("music_map") { launchSingleTop = true } },
        ),
        SectionDrawerEntry.Nav(
            iconRes = R.drawable.restore,
            label = stringResource(R.string.section_drawer_time_machine),
            onClick = { navController.navigate("time_machine") { launchSingleTop = true } },
        ),
        SectionDrawerEntry.Nav(
            iconRes = R.drawable.ic_dz_dj,
            label = stringResource(R.string.section_drawer_dj),
            onClick = { navController.navigate("dj") { launchSingleTop = true } },
        ),
    )
    val drawerFooter = SectionDrawerEntry.Nav(
        iconRes = R.drawable.settings,
        label = stringResource(R.string.section_drawer_settings),
        onClick = { navController.navigate(SettingsListRoute) { launchSingleTop = true } },
    )

    SectionDrawerScaffold(
        entries = drawerEntries,
        footerEntry = drawerFooter,
        modifier = Modifier.fillMaxSize(),
    ) { openDrawer, _ ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(experiencePageColor())
                .statusBarsPadding(),
        ) {
            SectionTopBar(
                anchorId = "experiences",
                navController = navController,
                onOpenMenu = openDrawer,
                onLogoClick = scrollToTop,
                onSearchClick = { navController.navigate(Screens.Search.route) { launchSingleTop = true } },
                searchDescription = stringResource(R.string.search),
                tint = palette.primary,
            )

            val baseInsets = LocalPlayerAwareWindowInsets.current
                .only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)
                .asPaddingValues()

            BoxWithConstraints(Modifier.fillMaxSize()) {
                // everything is drawn for a 360 dp phone and grows with the screen, up to a readable width on tablets
                val content = minOf(maxWidth - 32.dp, 560.dp)
                val side = (maxWidth - content) / 2
                val scale = ((content - 10.dp) / 318.dp).coerceAtLeast(0.8f)
                fun transform(route: String) = if (reduceMotion) null else experienceTransformKey(route)
                fun drift(key: String) = Modifier.sceneDrift(listState, key, reduceMotion)

                LazyColumn(
                    state = listState,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(
                        start = side,
                        end = side,
                        top = 4.dp,
                        bottom = maxOf(baseInsets.calculateBottomPadding(), bottomBarHeight) + 16.dp,
                    ),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    item(key = "section_title") {
                        Text(
                            text = stringResource(R.string.exp_tab_experiences),
                            style = MaterialTheme.typography.headlineLarge,
                            fontSize = if (look.mochy) 36.sp else 32.sp,
                            fontWeight = if (look.mochy) FontWeight.ExtraBold else FontWeight.Bold,
                            letterSpacing = if (look.mochy) (-0.055).em else 0.sp,
                            color = palette.primary,
                            modifier = Modifier
                                .padding(bottom = 4.dp)
                                .semantics { heading() },
                        )
                    }
                    item(key = "dj") {
                        ExperienceDjCard(look, scale, drift("dj"), transform("dj")) { navController.navigate("dj") }
                    }

                    item(key = "head_music") { ExperienceHeading(stringResource(R.string.exp_ot_head_music), look) }
                    item(key = "music") {
                        ExperiencePair {
                            ExperienceSceneCard(
                                scene = ExperienceScene.Tunnel,
                                title = stringResource(R.string.exp_ot_time_machine_title),
                                subtitle = stringResource(R.string.exp_ot_time_machine_subtitle),
                                look = look,
                                scale = scale,
                                drift = drift("music"),
                                transformKey = transform("time_machine"),
                                onClick = { navController.navigate("time_machine") },
                                modifier = Modifier.weight(1f),
                                height = (248 * scale).dp + 10.dp,
                            )
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                ExperienceYearCard(
                                    title = stringResource(R.string.exp_ot_year_title),
                                    subtitle = stringResource(R.string.exp_ot_year_subtitle, recapYear),
                                    covers = yearCovers,
                                    look = look,
                                    scale = scale,
                                    onClick = { menuState.showRewarpStory(anytime = useAnytime) },
                                )
                                ExperienceSceneCard(
                                    scene = ExperienceScene.Month,
                                    title = formatExperienceListenTime(weekPlayTime),
                                    subtitle = stringResource(R.string.exp_ot_week_subtitle),
                                    look = look,
                                    scale = scale,
                                    drift = drift("music"),
                                    transformKey = transform("stats"),
                                    onClick = { navController.navigate("stats") },
                                )
                            }
                        }
                    }
                    item(key = "song_dna") {
                        ExperienceSceneCard(
                            scene = ExperienceScene.Dna,
                            title = stringResource(R.string.exp_ot_dna_title),
                            subtitle = dnaSongTitle ?: stringResource(R.string.exp_ot_dna_empty),
                            badge = stringResource(R.string.exp_ot_dna_beta),
                            enabled = dnaSongId != null,
                            look = look,
                            scale = scale,
                            drift = drift("song_dna"),
                            transformKey = if (dnaSongId == null) null else transform("song_dna"),
                            onClick = { dnaSongId?.let { navController.navigate("song_dna/${Uri.encode(it)}") } },
                        )
                    }
                    item(key = "roulette") {
                        ExperienceSceneCard(
                            scene = ExperienceScene.Turntable,
                            title = stringResource(R.string.exp_ot_roulette_title),
                            subtitle = stringResource(R.string.exp_ot_roulette_subtitle),
                            look = look,
                            scale = scale,
                            drift = drift("roulette"),
                            transformKey = transform("roulette"),
                            onClick = { navController.navigate("roulette") },
                        )
                    }

                    item(key = "head_world") { ExperienceHeading(stringResource(R.string.exp_ot_head_world), look) }
                    item(key = "world") {
                        ExperiencePair {
                            ExperienceSceneCard(
                                scene = ExperienceScene.Globe,
                                title = stringResource(R.string.exp_ot_map_title),
                                subtitle = stringResource(R.string.exp_ot_map_subtitle),
                                look = look,
                                scale = scale,
                                drift = drift("world"),
                                transformKey = transform("music_map"),
                                onClick = { navController.navigate("music_map") },
                                modifier = Modifier.weight(1f),
                            )
                            ExperienceSceneCard(
                                scene = ExperienceScene.Radio,
                                title = stringResource(R.string.exp_ot_radio_title),
                                subtitle = stringResource(R.string.exp_ot_radio_subtitle),
                                look = look,
                                scale = scale,
                                drift = drift("world"),
                                transformKey = transform("radio"),
                                onClick = { navController.navigate("radio") },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }

                    item(key = "head_stories") { ExperienceHeading(stringResource(R.string.exp_ot_head_stories), look) }
                    item(key = "stories") {
                        ExperiencePair {
                            ExperienceSceneCard(
                                scene = ExperienceScene.Shelf,
                                title = stringResource(R.string.exp_ot_audiobooks_title),
                                subtitle = inProgressBook?.title ?: stringResource(R.string.exp_ot_audiobooks_catalog),
                                look = look,
                                scale = scale,
                                drift = drift("stories"),
                                transformKey = transform("audiobooks"),
                                onClick = { navController.navigate("audiobooks") },
                                modifier = Modifier.weight(1f),
                            )
                            ExperienceSceneCard(
                                scene = ExperienceScene.Doors,
                                title = stringResource(R.string.exp_ot_podcasts_title),
                                subtitle = stringResource(R.string.exp_ot_podcasts_subtitle),
                                look = look,
                                scale = scale,
                                drift = drift("stories"),
                                transformKey = transform("podcasts"),
                                onClick = { navController.navigate("podcasts") },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }

                    item(key = "head_more") { ExperienceHeading(stringResource(R.string.exp_ot_more_title), look) }
                    item(key = "more") {
                        val rows = links + tiles.filterNot { it.key in HiddenExperiences }
                        ExperienceSurface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(look.corner),
                            surface = look.card,
                        ) {
                            Column {
                                rows.forEachIndexed { index, link ->
                                    ExperienceToolRow(link.icon, link.title, link.subtitle, look, index > 0) {
                                        navController.navigate(link.route)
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

/** Two cards side by side, each half of the width. */
@Composable
private fun ExperiencePair(content: @Composable RowScope.() -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), content = content)
}

/** «38 h 12 min», «45 min» o «0 min» a partir de milisegundos. */
@Composable
internal fun formatExperienceListenTime(ms: Long): String {
    val totalMinutes = (ms / 60_000L).coerceAtLeast(0L)
    val hours = totalMinutes / 60
    val minutes = totalMinutes % 60
    return when {
        hours == 0L -> stringResource(R.string.exp_ot_time_minutes, minutes)
        minutes == 0L -> stringResource(R.string.exp_ot_time_hours, hours)
        else -> stringResource(R.string.exp_ot_time_hours_minutes, hours, minutes)
    }
}
