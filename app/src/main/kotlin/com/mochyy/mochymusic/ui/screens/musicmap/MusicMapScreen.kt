/*
 * Dezzy Project Original (2026)
 * Dezzy (github.com/dezzy-music)
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.mochyy.mochymusic.ui.screens.musicmap

import android.net.ConnectivityManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PageSize
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.ui.screens.songdna.dnaBottomPadding
import com.mochyy.mochymusic.LocalDatabase
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.backend.CatalogBackend
import com.mochyy.mochymusic.module.catalog.SearchFilter
import com.mochyy.mochymusic.module.catalog.SongItem
import com.mochyy.mochymusic.musicmap.Country
import com.mochyy.mochymusic.musicmap.CountryChartBundle
import com.mochyy.mochymusic.musicmap.MusicMapAnalytics
import com.mochyy.mochymusic.musicmap.MusicMapCountries
import com.mochyy.mochymusic.musicmap.MusicMapRepository
import com.mochyy.mochymusic.musicmap.UnifiedChartMatch
import com.mochyy.mochymusic.ui.component.SkeletonMark
import com.mochyy.mochymusic.ui.screens.experiences.ExperienceSurface
import com.mochyy.mochymusic.ui.screens.experiences.experiencePageColor
import com.mochyy.mochymusic.ui.screens.experiences.rememberReduceMotion
import com.mochyy.mochymusic.ui.theme.InterFontFamily
import com.mochyy.mochymusic.ui.theme.LocalAppPalette
import com.mochyy.mochymusic.utils.NetworkConnectivityObserver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class SongSearchHit(val id: String, val title: String, val artist: String, val thumb: String, val detail: String)

private enum class MapMode { World, Mine, Travel }

@Composable
fun MusicMapScreen(navController: NavController, startSearch: Boolean = false) {
    val palette = LocalAppPalette.current
    val context = LocalContext.current
    val database = LocalDatabase.current
    val reduceMotion = rememberReduceMotion()
    val bottomInset = dnaBottomPadding()
    val state by MusicMapRepository.worldCharts.collectAsState()
    val charts = state.charts
    val since = remember { System.currentTimeMillis() - 7L * 86_400_000L }
    val topSongs by remember(database, since) { database.mostPlayedSongs(since, limit = 100) }.collectAsState(emptyList())
    val matches by produceState(emptyMap<String, List<UnifiedChartMatch>>(), topSongs, charts) {
        value = withContext(Dispatchers.Default) { MusicMapAnalytics.crossUserDbSongsWithUnified(topSongs, charts) }
    }
    val countryCode by produceState("", context) { value = MusicMapRepository.resolveUserCountryCode(context) }
    val network = remember(context) { NetworkConnectivityObserver(context) }
    DisposableEffect(network) { onDispose { runCatching { network.unregister() } } }
    val connected by network.networkStatus.collectAsState(initial = network.isCurrentlyConnected())
    LaunchedEffect(context, connected) { MusicMapRepository.refreshWorldCharts(context) }

    // the cards go from one country to its closest neighbour, starting at home
    val pins = remember(charts, countryCode) {
        nearestOrder(
            charts.mapNotNull { (code, bundle) ->
                val country = MusicMapCountries.find(code)?.takeIf { code != MusicMapCountries.WORLD.code } ?: return@mapNotNull null
                bundle.entries.firstOrNull()?.let { GlobeChart(country, it) }
            },
            countryCode,
        )
    }
    val covers by rememberCoverPixels(pins)
    val globe = remember { GlobeState() }
    val sound = rememberMapSound()
    var mode by remember { mutableStateOf(MapMode.World) }
    var current by remember { mutableStateOf<String?>(null) }
    var opened by remember { mutableStateOf<Country?>(null) }
    var searchOpen by remember { mutableStateOf(startSearch) }
    var route by remember { mutableStateOf(emptyList<GlobeChart>()) }
    var stop by remember { mutableIntStateOf(0) }
    val best = matches.entries.maxByOrNull { it.value.size }
    val mineCountry = best?.let { MusicMapCountries.find(it.key) }

    LaunchedEffect(pins.isEmpty(), countryCode) {
        if (current == null && pins.isNotEmpty() && countryCode.isNotEmpty()) current = pins.first().country.code
    }
    val target = when (mode) {
        MapMode.World -> current?.let(MusicMapCountries::find)
        MapMode.Mine -> mineCountry
        MapMode.Travel -> route.getOrNull(stop)?.country
    }
    fun newRoute() {
        route = nearestOrder(pins.shuffled().take(12), "")
        stop = 0
    }
    // once a number 1 is playing from here, turning the globe changes the song
    LaunchedEffect(current) {
        if (mode != MapMode.World || !sound.following) return@LaunchedEffect
        delay(700)
        pins.firstOrNull { it.country.code == current }?.let(sound::play)
    }
    LaunchedEffect(mode, route, stop) {
        if (mode == MapMode.Travel) route.getOrNull(stop)?.let(sound::play)
    }
    fun back() {
        when {
            opened != null -> opened = null
            mode != MapMode.World -> { mode = MapMode.World; route = emptyList() }
            else -> navController.popBackStack()
        }
    }
    BackHandler(opened != null || mode != MapMode.World) { back() }
    BackHandler(searchOpen) { searchOpen = false }

    val tween500 = if (reduceMotion) snap<Float>() else tween(550)
    val centerY by animateFloatAsState(when (mode) { MapMode.World -> 0.42f; MapMode.Mine -> 0.70f; MapMode.Travel -> 0.41f }, tween500, label = "globeY")
    val radius by animateFloatAsState(when (mode) { MapMode.World -> 0.54f; MapMode.Mine -> 0.69f; MapMode.Travel -> 0.55f }, tween500, label = "globeR")

    AnimatedContent(
        targetState = opened,
        transitionSpec = {
            if (reduceMotion) EnterTransition.None togetherWith ExitTransition.None
            else (fadeIn(tween(260)) + scaleIn(tween(320), 0.94f)) togetherWith fadeOut(tween(180))
        },
        modifier = Modifier.fillMaxSize().background(experiencePageColor()),
        label = "mapCountry",
    ) { country ->
        if (country != null) {
            val bundle = charts[country.code]
            if (bundle != null) {
                CountryPage(country, bundle, covers[country.code], matches[country.code]?.size ?: 0, bottomInset, ::back)
            } else {
                Box(Modifier.fillMaxSize().statusBarsPadding().padding(20.dp)) {
                    MapGlassButton(R.drawable.arrow_back, stringResource(R.string.mapv2_back), ::back)
                    Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                        CountrySilhouette(country.code, null, Modifier.fillMaxWidth().height(200.dp))
                        MapHeadline(country.name, 40)
                        Spacer(Modifier.height(10.dp))
                        MapText(
                            stringResource(if (state.loading) R.string.map_loading else R.string.mapv2_country_empty),
                            size = 15, color = palette.secondary,
                        )
                    }
                }
            }
            return@AnimatedContent
        }
        Box(Modifier.fillMaxSize()) {
            WorldGlobe(
                state = globe, covers = covers, target = target, centerY = centerY, radius = radius,
                route = if (mode == MapMode.Travel) route else emptyList(), stop = stop,
                onSettled = { if (mode == MapMode.World) globe.nearest(pins.map { it.country })?.let { current = it.code } },
                onTap = { code -> opened = MusicMapCountries.find(code) },
                modifier = Modifier.fillMaxSize(),
            )
            Row(
                Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 20.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                MapGlassButton(
                    if (mode == MapMode.Travel) R.drawable.close else R.drawable.arrow_back,
                    stringResource(if (mode == MapMode.Travel) R.string.mapv2_close else R.string.mapv2_back), ::back,
                )
                when (mode) {
                    MapMode.World -> MapGlassButton(R.drawable.search_outline, stringResource(R.string.map_search_hint)) { searchOpen = true }
                    MapMode.Travel -> MapGlassButton(R.drawable.shuffle, stringResource(R.string.map3_new_route)) { newRoute() }
                    MapMode.Mine -> Unit
                }
            }
            when (mode) {
                MapMode.World -> WorldLayer(
                    pins = pins, covers = covers, globe = globe, current = current, sound = sound, loading = state.loading,
                    bottomInset = bottomInset,
                    onCurrent = { current = it }, onOpen = { opened = it },
                    onMine = { mode = MapMode.Mine },
                    onTravel = { if (pins.isNotEmpty()) { newRoute(); mode = MapMode.Travel } },
                    message = {
                        if (state.unavailable) {
                            val online = context.getSystemService(ConnectivityManager::class.java)?.activeNetwork != null
                            MapMessage(
                                title = stringResource(if (online) R.string.mapv2_unavailable else R.string.mapv2_offline),
                                detail = stringResource(if (charts.isEmpty()) R.string.mapv2_try_later else R.string.mapv2_saved),
                                action = stringResource(R.string.mapv2_retry),
                                onAction = { MusicMapRepository.refreshWorldCharts(context, retry = true) },
                            )
                        }
                    },
                )
                MapMode.Mine -> MapSoundsLike(mineCountry, best?.value.orEmpty(), matches[countryCode]?.size ?: 0, state.loading, bottomInset)
                MapMode.Travel -> MapTravel(route, stop, sound, bottomInset) { stop = (stop + 1) % route.size.coerceAtLeast(1) }
            }
        }
    }

    AnimatedVisibility(searchOpen, enter = fadeIn(), exit = fadeOut()) {
        MapSearch(charts, onClose = { searchOpen = false }, onCountry = {
            searchOpen = false
            mode = MapMode.World
            if (charts.containsKey(it.code)) current = it.code
            opened = it
        }, onSong = { hit ->
            searchOpen = false
            navController.navigate(wherePlaysRoute(hit.id, hit.title, hit.artist, hit.thumb))
        })
    }
}

/** Orders the countries so each one is followed by the closest that is left. */
private fun nearestOrder(charts: List<GlobeChart>, first: String): List<GlobeChart> {
    val left = charts.sortedBy { it.country.code }.toMutableList()
    if (left.isEmpty()) return left
    val out = ArrayList<GlobeChart>(left.size)
    out += left.removeAt(left.indexOfFirst { it.country.code == first }.coerceAtLeast(0))
    while (left.isNotEmpty()) {
        val here = out.last().country
        val v = vectorAt(here.longitude.toFloat(), here.latitude.toFloat())
        out += left.removeAt(left.indices.maxBy { dot(v, vectorAt(left[it].country.longitude.toFloat(), left[it].country.latitude.toFloat())) })
    }
    return out
}

/** The globe page: country name, cards with the number 1 of each country, and the three ways to use the map. */
@Composable
private fun BoxScope.WorldLayer(
    pins: List<GlobeChart>, covers: Map<String, IntArray>, globe: GlobeState, current: String?, sound: MapSound, loading: Boolean,
    bottomInset: Dp,
    onCurrent: (String) -> Unit, onOpen: (Country) -> Unit, onMine: () -> Unit, onTravel: () -> Unit,
    message: @Composable () -> Unit,
) {
    val palette = LocalAppPalette.current
    val countries = remember(pins) { pins.map { it.country } }
    val under by remember(countries, current) {
        derivedStateOf { if (globe.moving) globe.nearest(countries) else current?.let(MusicMapCountries::find) }
    }
    Column(
        Modifier.align(Alignment.TopCenter).fillMaxWidth().statusBarsPadding().padding(top = 62.dp, start = 24.dp, end = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        under?.let { MapHeadline(it.name, 46, center = true) }
        if (loading) {
            MapText("${pins.size} ${stringResource(R.string.mapv2_progress, MusicMapCountries.ALL.size)}", size = 13, color = palette.secondary)
            LinearProgressIndicator(
                progress = { pins.size.toFloat() / MusicMapCountries.ALL.size },
                modifier = Modifier.width(120.dp).height(3.dp).clip(CircleShape), color = palette.primary, trackColor = palette.pillTrack,
            )
        }
    }

    val pager = rememberPagerState { pins.size }
    val latestPins by rememberUpdatedState(pins)
    val latestCurrent by rememberUpdatedState(current)
    LaunchedEffect(current, pins) {
        val page = pins.indexOfFirst { it.country.code == current }
        if (page >= 0 && page != pager.currentPage) {
            if (kotlin.math.abs(page - pager.currentPage) > 6) pager.scrollToPage(page) else pager.animateScrollToPage(page)
        }
    }
    // only a swipe of the person picks a country here; the moves above already come from one
    LaunchedEffect(pager) {
        var swiped = false
        launch { pager.interactionSource.interactions.collect { if (it is DragInteraction.Start) swiped = true } }
        snapshotFlow { pager.isScrollInProgress to pager.settledPage }.collect { (scrolling, page) ->
            if (scrolling || !swiped) return@collect
            swiped = false
            latestPins.getOrNull(page)?.country?.code?.takeIf { it != latestCurrent }?.let(onCurrent)
        }
    }

    Column(
        Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(bottom = bottomInset + 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        message()
        if (pins.isNotEmpty()) HorizontalPager(
            state = pager, key = { pins.getOrNull(it)?.country?.code ?: it },
            pageSize = PageSize.Fixed(306.dp), contentPadding = PaddingValues(horizontal = 20.dp), pageSpacing = 10.dp,
        ) { index ->
            pins.getOrNull(index)?.let { pin ->
                val selected = pin.country.code == current
                val pixels = covers[pin.country.code]
                val tint = remember(pixels, selected, palette) {
                    if (!selected || pixels == null) palette.card else lerp(palette.card, averageColor(pixels), if (palette.isDark) 0.38f else 0.26f)
                }
                ExperienceSurface(
                    Modifier.fillMaxWidth().clickable { onOpen(pin.country) }, shape = RoundedCornerShape(26.dp), surface = tint,
                ) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        MapCover(pin.entry.artworkUrl, 58, 16)
                        Column(Modifier.weight(1f)) {
                            MapText(stringResource(R.string.map3_number_one_in, pin.country.name), color = palette.secondary, maxLines = 1)
                            MapText(pin.entry.title, size = 18, bold = true, maxLines = 1)
                            MapText(pin.entry.artist, color = palette.secondary, maxLines = 1)
                        }
                        if (selected) MapPlayButton(sound.isPlaying(pin), sound.busy, 48) { sound.toggle(pin) }
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MapPill(stringResource(R.string.map3_world), true, Modifier.weight(1f)) {}
            MapPill(stringResource(R.string.map3_your_music), false, Modifier.weight(1f), onMine)
            MapPill(stringResource(R.string.mapx_travel), false, Modifier.weight(1f), onTravel)
        }
    }
}

@Composable
internal fun MapPill(label: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val palette = LocalAppPalette.current
    ExperienceSurface(modifier.height(48.dp).clip(CircleShape).clickable(onClick = onClick), shape = CircleShape, surface = if (selected) palette.pillActiveBg else palette.chip) {
        Box(Modifier.fillMaxSize().padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
            MapText(label, size = 14, bold = true, color = if (selected) palette.pillActiveText else palette.primary, maxLines = 1)
        }
    }
}

@Composable
internal fun MapPlayButton(playing: Boolean, busy: Boolean, size: Int, onClick: () -> Unit) {
    val palette = LocalAppPalette.current
    Box(
        Modifier.size(size.dp).clip(CircleShape).background(palette.pillActiveBg).clickable(enabled = !busy, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (busy) SkeletonMark(modifier = Modifier.size((size * 0.42f).dp), color = palette.pillActiveText)
        else Icon(
            painterResource(if (playing) R.drawable.pause else R.drawable.play),
            stringResource(if (playing) R.string.pause else R.string.play),
            Modifier.size((size * 0.5f).dp), tint = palette.pillActiveText,
        )
    }
}

/** A big title; long country names use a smaller size so they never get cut. */
@Composable
internal fun MapHeadline(text: String, size: Int, modifier: Modifier = Modifier, center: Boolean = false) {
    val fit = when {
        text.length <= 10 -> 1f
        text.length <= 15 -> 0.8f
        text.length <= 22 -> 0.62f
        else -> 0.52f
    }
    Text(
        text, modifier, color = LocalAppPalette.current.primary, fontFamily = InterFontFamily, fontWeight = FontWeight.ExtraBold,
        fontSize = (size * fit).sp, lineHeight = (size * fit * 1.08f).sp, letterSpacing = (-0.04).em,
        textAlign = if (center) TextAlign.Center else TextAlign.Start, maxLines = 2, overflow = TextOverflow.Ellipsis,
    )
}

@Composable
internal fun MapGlassButton(icon: Int, label: String, onClick: () -> Unit) {
    val palette = LocalAppPalette.current
    ExperienceSurface(Modifier.size(48.dp), shape = CircleShape, surface = palette.chip) {
        IconButton(onClick, Modifier.matchParentSize()) {
            // the search drawing fills its whole box, the others leave air around them
            Icon(painterResource(icon), label, Modifier.size(if (icon == R.drawable.search_outline) 19.dp else 24.dp), tint = palette.primary)
        }
    }
}

@Composable
internal fun MapChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val palette = LocalAppPalette.current
    val modifier = Modifier.heightIn(min = 48.dp).clip(CircleShape).clickable(onClick = onClick)
    val labelContent: @Composable () -> Unit = {
        Box(Modifier.heightIn(min = 48.dp).padding(horizontal = 16.dp), contentAlignment = Alignment.Center) {
            MapText(label, bold = true, color = if (selected) palette.pillActiveText else palette.primary)
        }
    }
    if (selected) {
        Box(modifier.background(palette.pillActiveBg)) { labelContent() }
    } else {
        ExperienceSurface(modifier, shape = CircleShape, surface = palette.chip) { labelContent() }
    }
}

@Composable
private fun MapMessage(title: String, detail: String, action: String, onAction: () -> Unit) {
    val palette = LocalAppPalette.current
    ExperienceSurface(Modifier.fillMaxWidth().padding(horizontal = 20.dp), shape = RoundedCornerShape(24.dp)) {
        Column(
            Modifier.fillMaxWidth().padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            MapText(title, size = 17, bold = true)
            MapText(detail, color = palette.secondary)
            MapChip(action, selected = true, onClick = onAction)
        }
    }
}

@Composable
internal fun MapText(text: String, size: Int = 12, bold: Boolean = false, color: Color = Color.Unspecified, maxLines: Int = Int.MAX_VALUE) {
    Text(text, color = if (color == Color.Unspecified) LocalAppPalette.current.primary else color, fontFamily = InterFontFamily, fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
        fontSize = size.sp, maxLines = maxLines, overflow = TextOverflow.Ellipsis)
}

@Composable
internal fun MapCover(url: String, size: Int, corner: Int = 10) {
    AsyncImage(url.ifBlank { null }, null, Modifier.size(size.dp).clip(RoundedCornerShape(corner.dp)).background(LocalAppPalette.current.row),
        contentScale = ContentScale.Crop)
}

@Composable
private fun MapSearch(
    charts: Map<String, CountryChartBundle>,
    onClose: () -> Unit,
    onCountry: (Country) -> Unit,
    onSong: (SongSearchHit) -> Unit,
) {
    val palette = LocalAppPalette.current
    var query by remember { mutableStateOf("") }
    val q = query.trim().lowercase()
    val platform = stringResource(R.string.mapv2_youtube_music)
    val chartHits by produceState(emptyList<SongSearchHit>(), q, charts) {
        value = withContext(Dispatchers.Default) {
            if (q.length < 2) emptyList() else charts.asSequence().flatMap { (code, bundle) ->
                bundle.entries.asSequence().filter { q in it.title.lowercase() || q in it.artist.lowercase() }.map { entry ->
                    SongSearchHit(entry.youtubeVideoId ?: entry.id, entry.title, entry.artist, entry.artworkUrl, "$code · #${entry.rank}")
                }
            }.distinctBy { it.artist.lowercase() to it.title.lowercase() }.take(12).toList()
        }
    }
    val onlineHits by produceState(emptyList<SongSearchHit>(), q) {
        value = emptyList()
        if (q.length < 2) return@produceState
        delay(320)
        value = withContext(Dispatchers.IO) {
            CatalogBackend.search(q, SearchFilter.FILTER_SONG).getOrNull()?.items.orEmpty()
                .filterIsInstance<SongItem>().filterNot { it.isVideoSong }.take(8).map {
                    SongSearchHit(it.id, it.title, it.artists.joinToString { artist -> artist.name }, it.thumbnail, platform)
                }
        }
    }
    val countries = remember(q) { MusicMapCountries.ALL.filter { q in it.name.lowercase() || q in it.code.lowercase() } }
    ExperienceSurface(Modifier.fillMaxSize(), surface = palette.page) {
        Column(Modifier.fillMaxSize().statusBarsPadding().padding(20.dp)) {
            Row(
                Modifier.fillMaxWidth().clip(CircleShape).background(palette.field).padding(start = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BasicTextField(query, { query = it }, Modifier.weight(1f), singleLine = true,
                    textStyle = TextStyle(color = palette.primary, fontFamily = InterFontFamily, fontSize = 16.sp),
                    cursorBrush = SolidColor(palette.accent), decorationBox = { inner ->
                        if (query.isEmpty()) MapText(stringResource(R.string.map_search_hint), size = 15, color = palette.secondary)
                        inner()
                    })
                MapGlassButton(R.drawable.close, stringResource(R.string.mapv2_close), onClose)
            }
            LazyColumn(contentPadding = PaddingValues(vertical = 12.dp)) {
                items(chartHits + onlineHits) { hit ->
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable { onSong(hit) }.padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        MapCover(hit.thumb, 42)
                        Column {
                            MapText(hit.title, size = 15, bold = true)
                            MapText("${hit.artist} · ${hit.detail}", color = palette.secondary)
                        }
                    }
                }
                items(countries, key = { it.code }) { country ->
                    Box(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { onCountry(country) }.padding(horizontal = 10.dp),
                        contentAlignment = Alignment.CenterStart) {
                        MapText(country.name, size = 15)
                    }
                }
            }
        }
    }
}

