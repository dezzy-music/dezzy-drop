/*
 * Dezzy Project Original (2026)
 * Dezzy (github.com/dezzy-music)
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.mochyy.mochymusic.ui.screens.musicmap

import android.content.Context
import android.net.ConnectivityManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.LocalAppBarHeight
import com.mochyy.mochymusic.LocalDatabase
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.musicmap.Country
import com.mochyy.mochymusic.musicmap.CountryChartBundle
import com.mochyy.mochymusic.musicmap.MusicMapAnalytics
import com.mochyy.mochymusic.musicmap.UnifiedChartMatch
import com.mochyy.mochymusic.musicmap.MusicMapCountries
import com.mochyy.mochymusic.musicmap.MusicMapRepository
import com.mochyy.mochymusic.ui.component.OpenVectorMap
import com.mochyy.mochymusic.ui.component.VectorMapFocus
import com.mochyy.mochymusic.ui.component.VectorMapPin
import com.mochyy.mochymusic.ui.screens.experiences.ExperienceSurface
import com.mochyy.mochymusic.ui.screens.experiences.experiencePageColor
import com.mochyy.mochymusic.ui.screens.experiences.LocalExperienceWallpaper
import com.mochyy.mochymusic.ui.screens.experiences.rememberReduceMotion
import com.mochyy.mochymusic.ui.screens.recap.OdometerText
import com.mochyy.mochymusic.ui.theme.InterFontFamily
import com.mochyy.mochymusic.ui.theme.LocalAppPalette
import com.mochyy.mochymusic.utils.NetworkConnectivityObserver
import com.mochyy.mochymusic.backend.CatalogBackend
import com.mochyy.mochymusic.module.catalog.SearchFilter
import com.mochyy.mochymusic.module.catalog.SongItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.withContext

private data class SongSearchHit(val id: String, val title: String, val artist: String, val thumb: String, val detail: String)

@Composable
fun MusicMapScreen(navController: NavController, startSearch: Boolean = false) {
    val palette = LocalAppPalette.current
    val hasWallpaper = LocalExperienceWallpaper.current != null
    val context = LocalContext.current
    val database = LocalDatabase.current
    val reduceMotion = rememberReduceMotion()
    val bottomInset = LocalAppBarHeight.current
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

    var yourMusic by remember { mutableStateOf(false) }
    var showNoMatches by remember { mutableStateOf(false) }
    var carouselFocus by remember { mutableStateOf<Country?>(null) }
    var selectedCountry by remember { mutableStateOf<Country?>(null) }
    var searchOpen by remember { mutableStateOf(startSearch) }
    val selectedBundle = selectedCountry?.let { charts[it.code] }
    val compact = selectedBundle != null
    val globeHeight by animateFloatAsState(
        if (compact) 0.48f else 0.84f,
        animationSpec = if (reduceMotion) androidx.compose.animation.core.snap() else tween(400),
        label = "countryGlobe",
    )
    val pins = remember(charts, matches, yourMusic, countryCode) {
        val countries = if (yourMusic && matches.isNotEmpty()) matches.keys else charts.keys
        countries.mapNotNull { code ->
            val country = MusicMapCountries.find(code) ?: return@mapNotNull null
            val entry = if (yourMusic && matches.isNotEmpty()) matches[code]?.firstOrNull()?.entry
            else charts[code]?.entries?.firstOrNull()
            entry?.let { GlobeChart(country, it) }
        }.sortedBy { if (it.country.code == countryCode) 0 else 1 }
    }
    val pager = rememberPagerState { pins.size }
    val latestPins by rememberUpdatedState(pins)
    LaunchedEffect(pager) {
        snapshotFlow { pager.settledPage }.drop(1).collect { page ->
            latestPins.getOrNull(page)?.let { carouselFocus = it.country }
        }
    }
    LaunchedEffect(matches.isEmpty(), yourMusic) {
        if (yourMusic && matches.isEmpty()) {
            yourMusic = false
            showNoMatches = true
        }
    }
    BackHandler(searchOpen) { searchOpen = false }

    Box(Modifier.fillMaxSize().background(experiencePageColor())) {
        val focus = selectedCountry ?: carouselFocus
        OpenVectorMap(
            pins = pins.map { VectorMapPin(it.country.code, it.country.latitude, it.country.longitude, it.country.code) },
            focus = focus?.let { VectorMapFocus(it.latitude, it.longitude, 3.7) }
                ?: VectorMapFocus(15.0, 0.0, 1.1),
            interactive = !compact && !searchOpen,
            modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth().fillMaxHeight(globeHeight)
                .statusBarsPadding().padding(top = if (compact) 56.dp else 96.dp, bottom = 56.dp),
            onPin = { code -> selectedCountry = MusicMapCountries.find(code) },
        )

        Column(Modifier.statusBarsPadding().padding(horizontal = 20.dp, vertical = 8.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                MapGlassButton(R.drawable.arrow_back, stringResource(R.string.mapv2_back)) {
                    if (selectedCountry != null) selectedCountry = null else navController.popBackStack()
                }
                Box(Modifier.weight(1f).padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
                    selectedCountry?.let { country ->
                        if (hasWallpaper) {
                            ExperienceSurface(shape = CircleShape, surface = palette.page) {
                                Box(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                                    MapText(country.name, size = 17, bold = true)
                                }
                            }
                        } else {
                            MapText(country.name, size = 17, bold = true)
                        }
                    }
                }
                MapGlassButton(R.drawable.search_outline, stringResource(R.string.map_search_hint)) { searchOpen = true }
            }
            if (selectedCountry == null) {
                val headerSurface = if (hasWallpaper) palette.page.copy(alpha = 0.94f) else palette.page
                Column(
                    Modifier.padding(top = 10.dp).clip(RoundedCornerShape(16.dp)).background(headerSurface).padding(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    MapText(stringResource(R.string.mapv2_today), size = 12, bold = true, color = palette.accent)
                    if (state.loading || charts.isNotEmpty()) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            val progress = remember(charts.size) { Animatable(if (reduceMotion) 1f else 0f) }
                            LaunchedEffect(progress, reduceMotion) {
                                if (reduceMotion) progress.snapTo(1f) else progress.animateTo(1f, tween(380))
                            }
                            OdometerText(
                                text = charts.size.toString(),
                                style = TextStyle(color = palette.primary, fontFamily = InterFontFamily, fontWeight = FontWeight.ExtraBold, fontSize = 34.sp),
                                progress = { progress.value },
                            )
                            MapText(
                                if (state.loading) stringResource(R.string.mapv2_progress, MusicMapCountries.ALL.size)
                                else stringResource(if (charts.size == 1) R.string.map_country_singular else R.string.map_countries_plural),
                                color = palette.secondary,
                            )
                        }
                        if (state.loading) {
                            LinearProgressIndicator(
                                progress = { charts.size.toFloat() / MusicMapCountries.ALL.size },
                                modifier = Modifier.fillMaxWidth().height(4.dp).clip(CircleShape),
                                color = palette.accent, trackColor = palette.pillTrack,
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MapChip(stringResource(R.string.mapv2_number_ones), !yourMusic) {
                            yourMusic = false
                            showNoMatches = false
                        }
                        MapChip(stringResource(R.string.mapv2_your_music, matches.size), yourMusic) {
                            showNoMatches = matches.isEmpty()
                            yourMusic = matches.isNotEmpty()
                        }
                    }
                    if (showNoMatches) MapText(
                        stringResource(if (state.loading) R.string.mapv2_checking_music else R.string.mapv2_no_matches),
                        color = palette.secondary,
                    )
                }
            }
        }

        if (selectedCountry == null) {
            Column(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(bottom = bottomInset + 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (state.unavailable) {
                    val online = context.getSystemService(ConnectivityManager::class.java)?.activeNetwork != null
                    MapMessage(
                        title = stringResource(if (online) R.string.mapv2_unavailable else R.string.mapv2_offline),
                        detail = stringResource(if (charts.isEmpty()) R.string.mapv2_try_later else R.string.mapv2_saved),
                        action = stringResource(R.string.mapv2_retry),
                        onAction = { MusicMapRepository.refreshWorldCharts(context, retry = true) },
                    )
                }
                if (pins.isNotEmpty()) {
                    HorizontalPager(
                        state = pager,
                        pageSize = PageSize.Fixed(216.dp),
                        contentPadding = PaddingValues(horizontal = 20.dp),
                        pageSpacing = 10.dp,
                    ) { index ->
                        pins.getOrNull(index)?.let { pin ->
                            ExperienceSurface(
                                Modifier.fillMaxWidth().heightIn(min = 72.dp).clickable { selectedCountry = pin.country },
                                shape = RoundedCornerShape(20.dp),
                            ) {
                                Row(
                                    Modifier.padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    MapCover(pin.entry.artworkUrl, 50)
                                    Column {
                                        MapText(stringResource(R.string.mapv2_country_rank, pin.country.name, pin.entry.rank), bold = true, color = palette.accent)
                                        MapText(pin.entry.title, size = 15, bold = true, maxLines = 1)
                                        MapText(pin.entry.artist, color = palette.secondary, maxLines = 1)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        selectedCountry?.let { country ->
            if (selectedBundle != null) {
                CountryChartSheet(country, selectedBundle, onDismiss = { selectedCountry = null; carouselFocus = country })
            } else {
                Box(Modifier.align(Alignment.BottomCenter).padding(bottom = bottomInset + 16.dp)) {
                    MapMessage(
                        country.name, stringResource(if (state.loading) R.string.map_loading else R.string.mapv2_country_empty),
                        stringResource(R.string.mapv2_back), onAction = { selectedCountry = null },
                    )
                }
            }
        }

        AnimatedVisibility(searchOpen, enter = fadeIn(), exit = fadeOut()) {
            MapSearch(charts, onClose = { searchOpen = false }, onCountry = {
                searchOpen = false
                selectedCountry = it
            }, onSong = { hit ->
                searchOpen = false
                navController.navigate(wherePlaysRoute(hit.id, hit.title, hit.artist, hit.thumb))
            })
        }
    }
}

@Composable
internal fun MapGlassButton(icon: Int, label: String, onClick: () -> Unit) {
    val palette = LocalAppPalette.current
    ExperienceSurface(Modifier.size(48.dp), shape = CircleShape, surface = palette.chip) {
        IconButton(onClick, Modifier.matchParentSize()) {
            Icon(painterResource(icon), label, tint = palette.primary)
        }
    }
}

@Composable
private fun MapChip(label: String, selected: Boolean, onClick: () -> Unit) {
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
private fun MapCover(url: String, size: Int) {
    AsyncImage(url.ifBlank { null }, null, Modifier.size(size.dp).clip(RoundedCornerShape(10.dp)).background(LocalAppPalette.current.row),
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

