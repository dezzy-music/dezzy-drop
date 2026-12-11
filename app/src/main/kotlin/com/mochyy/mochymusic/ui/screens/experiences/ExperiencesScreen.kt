/*
 * Dezzy Project Original (2026)
 * Dezzy (github.com/dezzy-music)
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.mochyy.mochymusic.ui.screens.experiences

import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.LocalAppBarHeight
import com.mochyy.mochymusic.LocalDatabase
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.audiobook.Audiobook
import com.mochyy.mochymusic.audiobook.AudiobookProgress
import com.mochyy.mochymusic.audiobook.AudiobookRepository
import com.mochyy.mochymusic.constants.PlayerCoverStyle
import com.mochyy.mochymusic.musicmap.MusicMapCountries
import com.mochyy.mochymusic.musicmap.MusicMapRepository
import com.mochyy.mochymusic.ui.component.containerTransformSource
import com.mochyy.mochymusic.ui.component.pressBounce
import com.mochyy.mochymusic.ui.launch.launchRise
import com.mochyy.mochymusic.ui.player.customize.DiscCover
import com.mochyy.mochymusic.ui.player.customize.DiscTonearm
import com.mochyy.mochymusic.ui.screens.audiobook.BookCover
import com.mochyy.mochymusic.ui.screens.musicmap.GlobeChart
import com.mochyy.mochymusic.ui.screens.musicmap.MapGlassButton
import com.mochyy.mochymusic.ui.screens.musicmap.MapGreen
import com.mochyy.mochymusic.ui.screens.musicmap.WorldGlobe
import com.mochyy.mochymusic.ui.screens.recap.toStoredMillis
import com.mochyy.mochymusic.ui.theme.InterFontFamily
import com.mochyy.mochymusic.ui.theme.LocalAppPalette
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.withContext
import java.time.LocalDate
import javax.inject.Inject
import kotlin.math.absoluteValue

internal fun pickDailyFeaturedIndex(date: LocalDate, count: Int): Int =
    if (count <= 0) 0 else (date.toEpochDay().absoluteValue % count.toLong()).toInt()

@HiltViewModel
class ExperiencesViewModel @Inject constructor(repository: AudiobookRepository) : ViewModel() {
    val userShelf: StateFlow<List<Audiobook>> = repository.userShelf
    val librivoxCatalog: StateFlow<List<Audiobook>> = repository.librivoxCatalog
    val englishCatalog: StateFlow<List<Audiobook>> = repository.englishCatalog
    val progressMap: StateFlow<Map<String, AudiobookProgress>> = repository.progressMap
}

private enum class ExperienceId { MAP, TIME_MACHINE, SONG_DNA, AUDIOBOOKS, PODCASTS, RADIO, YOUR_WEEK, ROULETTE, DJ }

private data class Experience(
    val id: ExperienceId,
    val title: String,
    val detail: String,
    val accent: Color,
    val route: String?,
    val eyebrow: String? = null,
)

private data class PastListening(val covers: List<String> = emptyList(), val songTitle: String? = null)

private const val DayMillis = 86_400_000L
private val ExperienceShape = RoundedCornerShape(24.dp)

internal fun experienceTransformKey(route: String): String? {
    val base = route.substringBefore('?').substringBefore('/')
    return when (base) {
        "music_map", "time_machine", "song_dna", "audiobooks", "audiobook", "stats", "roulette", "dj" -> "experience/$base"
        else -> null
    }
}

@Composable
fun ExperiencesScreen(navController: NavController, viewModel: ExperiencesViewModel = hiltViewModel()) {
    val palette = LocalAppPalette.current
    val hasWallpaper = LocalExperienceWallpaper.current != null
    val context = LocalContext.current
    val database = LocalDatabase.current
    val player = LocalPlayerConnection.current
    val bottom = LocalAppBarHeight.current
    val reduceMotion = rememberReduceMotion()
    val list = rememberLazyListState()
    val today = remember { LocalDate.now() }
    val weekStart = today.minusDays(6).toStoredMillis()
    val end = today.plusDays(1).toStoredMillis()
    val weekMs by remember(database, weekStart, end) {
        database.getTotalPlayTimeInRange(weekStart, end)
    }.collectAsState(initial = 0L)
    val week by produceState(emptyList<Long>(), database, weekStart, end, weekMs) {
        value = withContext(Dispatchers.IO) {
            val days = LongArray(7)
            database.recapEvents(weekStart, end).forEach { play ->
                val index = ((play.timestamp - weekStart) / DayMillis).toInt()
                if (index in days.indices) days[index] += play.playTime.coerceAtLeast(0L)
            }
            days.toList()
        }
    }
    val past by produceState(PastListening(), database, today) {
        value = withContext(Dispatchers.IO) {
            val date = today.minusYears(1)
            val plays = database.recapEvents(date.minusDays(3).toStoredMillis(), date.plusDays(4).toStoredMillis())
            val ids = plays.groupingBy { it.songId }.eachCount().entries.sortedByDescending { it.value }.take(6).map { it.key }
            if (ids.isEmpty()) return@withContext PastListening()
            val byId = database.getSongsByIds(ids).associateBy { it.song.id }
            val songs = ids.mapNotNull(byId::get)
            PastListening(songs.mapNotNull { it.song.thumbnailUrl }.distinct().take(2), songs.firstOrNull()?.song?.title)
        }
    }
    val playing by remember(player) { player?.mediaMetadata ?: flowOf(null) }.collectAsState(initial = null)
    val recent by remember(database, weekStart) { database.mostPlayedSongs(weekStart, limit = 1) }.collectAsState(emptyList())
    val recentSong = recent.firstOrNull()?.song
    val dnaId = playing?.id ?: recentSong?.id
    val dnaName = playing?.title ?: recentSong?.title
    val dnaCover = playing?.thumbnailUrl ?: recentSong?.thumbnailUrl

    val shelf by viewModel.userShelf.collectAsState()
    val library by viewModel.librivoxCatalog.collectAsState()
    val english by viewModel.englishCatalog.collectAsState()
    val progress by viewModel.progressMap.collectAsState()
    val book = remember(shelf, library, english, progress) {
        val byId = (shelf + library + english).associateBy { it.id }
        progress.values.asSequence().filter { it.chapterIndex > 0 || it.positionMs > 0 }
            .sortedByDescending { it.updatedAtMs }.mapNotNull { byId[it.bookId] }.firstOrNull()
    }

    val charts by MusicMapRepository.worldCharts.collectAsState()
    LaunchedEffect(context) { MusicMapRepository.refreshWorldCharts(context) }
    val region by produceState("MX", context) { value = MusicMapRepository.resolveUserCountryCode(context) }
    val pins = remember(charts.charts, region) {
        charts.charts.mapNotNull { (code, bundle) ->
            val country = MusicMapCountries.find(code) ?: return@mapNotNull null
            bundle.entries.firstOrNull()?.let { GlobeChart(country, it) }
        }.sortedBy { if (it.country.code == region) 0 else 1 }
    }
    val first = pins.firstOrNull { it.country.code == region } ?: pins.firstOrNull()
    val minutes = (weekMs ?: 0L).coerceAtLeast(0L) / 60_000
    val weekTime = stringResource(R.string.expv2_duration, minutes / 60, minutes % 60)
    val mapDetail = first?.let { stringResource(R.string.expv2_top_song, it.country.name, it.entry.title) }
        ?: stringResource(if (charts.loading) R.string.map_loading else R.string.mapv2_unavailable)

    val experiences = listOf(
        Experience(ExperienceId.MAP, stringResource(R.string.exp_title_map), mapDetail, MapGreen, "music_map"),
        Experience(ExperienceId.TIME_MACHINE, stringResource(R.string.expv2_one_year),
            past.songTitle ?: stringResource(R.string.expv2_no_past), Color(0xFFFFB38F),
            "time_machine?year=${today.year - 1}&month=${today.monthValue}"),
        Experience(ExperienceId.SONG_DNA, stringResource(R.string.exp_title_dna),
            dnaName ?: stringResource(R.string.exp_sub_dna_empty), Color(0xFF3987E5), dnaId?.let { "song_dna/${Uri.encode(it)}" }),
        Experience(ExperienceId.AUDIOBOOKS, stringResource(R.string.exp_title_audiobooks),
            book?.title ?: stringResource(R.string.expv2_no_book), Color(0xFFFFB38F),
            book?.let { "audiobook/${Uri.encode(it.id)}" } ?: "audiobooks?tab=1",
            if (book != null) stringResource(R.string.expv2_resume) else null),
        Experience(ExperienceId.PODCASTS, stringResource(R.string.exp_title_podcasts), stringResource(R.string.exp_sub_podcasts),
            Color(0xFF3987E5), null, stringResource(R.string.exp_soon_badge)),
        Experience(ExperienceId.YOUR_WEEK, stringResource(R.string.exp_title_your_week),
            if (minutes > 0) weekTime else stringResource(R.string.expv2_no_week), MapGreen, "stats"),
        Experience(ExperienceId.ROULETTE, stringResource(R.string.exp_title_roulette), stringResource(R.string.exp_sub_roulette),
            Color(0xFFD95926), "roulette"),
        Experience(ExperienceId.DJ, stringResource(R.string.exp_title_dj),
            dnaName ?: stringResource(R.string.exp_sub_dj), Color(0xFFD55181), "dj"),
        Experience(ExperienceId.RADIO, stringResource(R.string.radio_title), stringResource(R.string.radio_experience_detail),
            Color(0xFFFF4F7B), "radio"),
    )
    val rows = listOf(
        listOf(ExperienceId.TIME_MACHINE, ExperienceId.YOUR_WEEK),
        listOf(ExperienceId.SONG_DNA),
        listOf(ExperienceId.DJ, ExperienceId.ROULETTE),
        listOf(ExperienceId.AUDIOBOOKS, ExperienceId.PODCASTS),
        listOf(ExperienceId.RADIO),
        listOf(ExperienceId.MAP),
    )
    val daily = experiences[pickDailyFeaturedIndex(today, experiences.size)].takeIf { it.route != null } ?: experiences.first()
    val byId = experiences.associateBy { it.id }
    val collapsed by remember {
        derivedStateOf { list.firstVisibleItemIndex > 0 || list.firstVisibleItemScrollOffset > 100 }
    }

    @Composable
    fun Art(item: Experience, hero: Boolean, pressed: Boolean = false) {
        ExperienceArt(item, hero, pins, past, week, book, dnaCover, pressed, reduceMotion)
    }

    Box(Modifier.fillMaxSize().background(experiencePageColor())) {
        LazyColumn(
            state = list, modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = bottom + 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item(key = "featured") {
                val interaction = remember { MutableInteractionSource() }
                val pressed by interaction.collectIsPressedAsState()
                val route = daily.route
                Box(
                    Modifier.fillMaxWidth().height(500.dp).clipToBounds()
                        .containerTransformSource(if (reduceMotion) null else route?.let(::experienceTransformKey), cornerRadius = 0.dp)
                        .clickable(interactionSource = interaction, indication = null, enabled = route != null) {
                            route?.let { navController.navigate(it) }
                        },
                ) {
                    Box(
                        Modifier.matchParentSize().graphicsLayer {
                            val shift = list.firstVisibleItemScrollOffset.toFloat()
                            if (!reduceMotion) translationY = shift * 0.43f
                            alpha = (1f - shift / size.height.coerceAtLeast(1f)).coerceIn(0f, 1f)
                        },
                        contentAlignment = Alignment.Center,
                    ) { Art(daily, hero = true, pressed = pressed || collapsed) }
                    Box(Modifier.matchParentSize().background(Brush.verticalGradient(
                        0f to palette.page.copy(alpha = 0.96f), 0.20f to palette.page.copy(alpha = 0.94f),
                        0.39f to Color.Transparent, 0.57f to Color.Transparent,
                        0.75f to palette.page.copy(alpha = 0.97f),
                        1f to palette.page.copy(alpha = if (hasWallpaper) 0.94f else 1f),
                    )))
                    Column(
                        Modifier.align(Alignment.BottomStart).padding(start = 20.dp, end = 20.dp, bottom = 28.dp),
                        verticalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        ExperienceText(stringResource(R.string.expv2_today_experience, daily.title), 12, palette.accent, bold = true)
                        val headline = if (daily.id == ExperienceId.MAP && pins.isNotEmpty()) {
                            stringResource(R.string.expv2_world_headline, charts.charts.size)
                        } else daily.title
                        ExperienceText(headline, 34, bold = true, maxLines = 3)
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (daily.id == ExperienceId.MAP) first?.entry?.artworkUrl?.takeIf { it.isNotBlank() }?.let {
                                ExperienceCover(it, Modifier.size(32.dp))
                            }
                            ExperienceText(daily.detail, 13, palette.secondary, maxLines = 2)
                        }
                    }
                }
            }
            rows.forEachIndexed { row, ids ->
                item(key = ids.first().name) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        ids.forEachIndexed { column, id ->
                            val item = byId.getValue(id)
                            ExperienceTile(
                                item = item,
                                modifier = Modifier.weight(1f).then(
                                    if (reduceMotion) Modifier else Modifier.launchRise(1 + row * 2 + column, distance = 24.dp, whenOpened = true),
                                ),
                                reduceMotion = reduceMotion,
                                wide = ids.size == 1,
                                showWeekTotal = item.id == ExperienceId.YOUR_WEEK && minutes > 0,
                                onOpen = { item.route?.let { navController.navigate(it) } },
                            ) { Art(item, hero = false) }
                        }
                    }
                }
            }
        }
        Row(
            Modifier.align(Alignment.TopStart).fillMaxWidth()
                .background(if (collapsed || hasWallpaper) palette.page.copy(alpha = 0.96f) else Color.Transparent)
                .statusBarsPadding().padding(horizontal = 20.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            ExperienceText(stringResource(R.string.exp_tab_experiences), if (collapsed) 22 else 30, bold = true)
            MapGlassButton(R.drawable.search_outline, stringResource(R.string.map_search_hint)) {
                navController.navigate("music_map?search=true")
            }
        }
    }
}

@Composable
private fun ExperienceTile(
    item: Experience,
    modifier: Modifier,
    reduceMotion: Boolean,
    wide: Boolean,
    showWeekTotal: Boolean,
    onOpen: () -> Unit,
    art: @Composable () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val shape = ExperienceShape
    val palette = LocalAppPalette.current
    val clickable = if (item.route != null) Modifier.clickable(interactionSource = interaction, indication = null, onClick = onOpen) else Modifier
    ExperienceSurface(
        modifier = modifier.height(if (wide) 102.dp else 172.dp)
            .containerTransformSource(if (reduceMotion) null else item.route?.let(::experienceTransformKey), cornerRadius = 24.dp)
            .then(clickable)
            .then(if (reduceMotion) Modifier else Modifier.pressBounce(interaction)),
        shape = shape,
    ) {
        Box(Modifier.matchParentSize().background(Brush.linearGradient(listOf(
            item.accent.copy(alpha = 0.05f), Color.Transparent,
        ))))
        Box(Modifier.matchParentSize().padding(14.dp)) {
            if (wide) {
                Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        ExperienceText(item.title, 16, bold = true)
                        ExperienceText(item.detail, 13, palette.secondary, maxLines = 2)
                    }
                    Box(Modifier.width(108.dp), contentAlignment = Alignment.Center) { art() }
                }
            } else {
                Box(
                    Modifier.align(if (showWeekTotal) Alignment.BottomCenter else Alignment.Center)
                        .fillMaxWidth().height(if (showWeekTotal) 70.dp else 92.dp),
                    contentAlignment = Alignment.Center,
                ) { art() }
                ExperienceText(item.eyebrow ?: item.title, 12, palette.secondary, bold = true, modifier = Modifier.align(Alignment.TopStart))
                if (showWeekTotal) {
                    ExperienceText(item.detail, 24, bold = true, modifier = Modifier.align(Alignment.TopStart).padding(top = 22.dp))
                } else {
                    ExperienceText(item.detail, 13, bold = true, modifier = Modifier.align(Alignment.BottomStart), maxLines = 2)
                }
            }
        }
    }
}

@Composable
private fun ExperienceArt(
    item: Experience,
    hero: Boolean,
    pins: List<GlobeChart>,
    past: PastListening,
    week: List<Long>,
    book: Audiobook?,
    songCover: String?,
    pressed: Boolean,
    reduceMotion: Boolean,
) {
    val palette = LocalAppPalette.current
    val artSize = if (hero) 236.dp else 76.dp
    val large = if (hero) Modifier.fillMaxWidth().height(440.dp) else Modifier.size(110.dp)
    when (item.id) {
        ExperienceId.MAP -> WorldGlobe(pins, large, rotate = hero && !pressed && !reduceMotion, interactive = false,
            diameterScale = if (hero) 1.12f else 0.93f)
        ExperienceId.TIME_MACHINE -> if (past.covers.isEmpty()) {
            Box(Modifier.size(artSize)) {
                DiscCover(PlayerCoverStyle.TURNTABLE, songCover, item.title, realistic = true, editMode = false,
                    rotationProvider = { 0f }, modifier = Modifier.fillMaxSize())
                DiscTonearm(liftProvider = { 0f }, modifier = Modifier.fillMaxSize())
            }
        } else {
            Box(Modifier.size(if (hero) 270.dp else 112.dp, artSize), contentAlignment = Alignment.Center) {
                past.covers.forEachIndexed { index, url ->
                    ExperienceCover(url, Modifier.size(artSize * 0.85f).graphicsLayer {
                        translationX = ((if (index == 0) -0.20f else 0.20f) * size.width).takeIf { past.covers.size > 1 } ?: 0f
                        rotationZ = if (index == 0) -9f else 7f
                    })
                }
            }
        }
        ExperienceId.SONG_DNA -> HelixVisual(Modifier.width(artSize * 1.45f).height(artSize * 0.55f))
        ExperienceId.AUDIOBOOKS -> if (book != null) {
            BookCover(book.title, book.author, book.coverUrl, width = if (hero) 116.dp else 46.dp)
        } else {
            BookCover(item.title, "", null, width = if (hero) 116.dp else 46.dp)
        }
        ExperienceId.PODCASTS -> WaveformVisual(Modifier.width(artSize).height(artSize * 0.65f))
        ExperienceId.RADIO -> androidx.compose.material3.Icon(
            androidx.compose.ui.res.painterResource(R.drawable.radio), contentDescription = null,
            tint = item.accent, modifier = Modifier.size(if (hero) 132.dp else 58.dp),
        )
        ExperienceId.YOUR_WEEK -> if (week.any { it > 0 }) {
            Canvas(Modifier.width(if (hero) 240.dp else 112.dp).height(if (hero) 120.dp else 50.dp)) {
                val max = week.maxOrNull()?.coerceAtLeast(1) ?: 1L
                val step = size.width / week.size
                week.forEachIndexed { i, ms ->
                    val height = (size.height * (ms.toFloat() / max)).coerceAtLeast(3.dp.toPx())
                    drawRoundRect(
                        if (ms == max) MapGreen else palette.primary.copy(alpha = 0.24f),
                        Offset(i * step + step * 0.24f, size.height - height), Size(step * 0.52f, height),
                        CornerRadius(step * 0.26f),
                    )
                }
            }
        } else WaveformVisual(Modifier.width(artSize * 1.3f).height(artSize * 0.5f), accent = MapGreen)
        ExperienceId.ROULETTE -> DiceVisual(Modifier.size(artSize))
        ExperienceId.DJ -> AuraVisual(Modifier.size(artSize))
    }
}

@Composable
private fun ExperienceCover(url: String, modifier: Modifier) {
    AsyncImage(url, null, modifier.clip(RoundedCornerShape(13.dp)).background(LocalAppPalette.current.row), contentScale = ContentScale.Crop)
}

@Composable
private fun ExperienceText(
    text: String,
    size: Int,
    color: Color = Color.Unspecified,
    bold: Boolean = false,
    modifier: Modifier = Modifier,
    maxLines: Int = 1,
) {
    Text(text, modifier, if (color == Color.Unspecified) LocalAppPalette.current.primary else color, fontSize = size.sp, fontFamily = InterFontFamily,
        fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
        maxLines = maxLines, overflow = TextOverflow.Ellipsis)
}
