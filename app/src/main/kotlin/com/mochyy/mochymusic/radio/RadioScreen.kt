package com.mochyy.mochymusic.radio

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavController
import com.mochyy.mochymusic.ui.screens.songdna.dnaBottomPadding
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.modules.graph.Slot
import com.mochyy.mochymusic.modules.web.SectionSource
import com.mochyy.mochymusic.modules.web.readSectionRadio
import com.mochyy.mochymusic.modules.web.rememberSectionSources
import com.mochyy.mochymusic.modules.web.sectionRegistry
import com.mochyy.mochymusic.ui.component.CatalogGridAutoLoad
import com.mochyy.mochymusic.ui.component.CatalogPageResult
import com.mochyy.mochymusic.ui.component.LocalPlayerBottomSheetState
import com.mochyy.mochymusic.ui.component.PagedCatalogController
import com.mochyy.mochymusic.ui.component.SectionDrawerEntry
import com.mochyy.mochymusic.ui.component.SectionDrawerScaffold
import com.mochyy.mochymusic.ui.component.SectionTopBar
import com.mochyy.mochymusic.ui.component.SkeletonMark
import com.mochyy.mochymusic.ui.component.catalogFooter
import com.mochyy.mochymusic.ui.component.catalogSkeletonGrid
import com.mochyy.mochymusic.ui.component.pageSources
import com.mochyy.mochymusic.ui.component.sectionPagedResults
import com.mochyy.mochymusic.ui.component.viaje.ViajePhase
import com.mochyy.mochymusic.ui.component.viaje.rememberViaje3d
import com.mochyy.mochymusic.ui.screens.Screens
import com.mochyy.mochymusic.ui.screens.audiobook.BookChoice
import com.mochyy.mochymusic.ui.screens.experiences.rememberReduceMotion
import com.mochyy.mochymusic.utils.OfflineMode
import dagger.hilt.android.lifecycle.HiltViewModel
import java.text.NumberFormat
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class RadioSectionMode { Catalog, Favorites, Recent }

private data class RadioFilterKey(
    val country: String?,
    val query: String,
    val tag: String?,
    val language: String?,
    val sourceIds: List<String>,
)

@HiltViewModel
class RadioCatalogViewModel @Inject constructor() : ViewModel() {
    internal val browseCatalog = PagedCatalogController<RadioStation, RadioCatalogCursor>(
        scope = viewModelScope,
        itemId = { it.id },
    )
    internal val searchCatalog = PagedCatalogController<RadioStation, RadioCatalogCursor>(
        scope = viewModelScope,
        itemId = { it.id },
    )
}

private val DefaultRadioGenres = listOf("pop", "rock", "news", "lo-fi", "jazz", "electronic", "classical", "hiphop", "latin")
private val DefaultRadioLanguages = listOf("english", "spanish", "portuguese", "french", "german", "italian")

private fun bindRadioCatalog(
    controller: PagedCatalogController<RadioStation, RadioCatalogCursor>,
    country: String?,
    query: String,
    tag: String?,
    language: String?,
    sources: List<SectionSource>,
    debounceMs: Long = 0L,
) {
    val key = RadioFilterKey(
        country = country,
        query = query,
        tag = tag,
        language = language,
        sourceIds = sources.map { it.id },
    )
    controller.ensureLoaded(filterKey = key, initialCursor = RadioCatalogCursor()) { cursor ->
        if (debounceMs > 0L && query.isNotBlank() && cursor.isInitial) delay(debounceMs)
        val eligible = pageSources(sources, isFirstPage = cursor.isInitial) { it.module != null }
        var builtinNextCursor: RadioCatalogCursor? = null
        val outcome = sectionPagedResults(
            sources = eligible,
            builtin = {
                val page = RadioBrowser.stationsPage(
                    country = country,
                    query = query,
                    tag = tag,
                    language = language,
                    cursor = cursor,
                )
                builtinNextCursor = page.nextCursor
                page.stations
            },
            module = { provider ->
                val args = mapOf(
                    "q" to query,
                    "country" to country.orEmpty(),
                    "genre" to tag.orEmpty(),
                )
                readSectionRadio(provider.section("radio", "search", args) ?: return@sectionPagedResults emptyList())
                    .map { row ->
                        RadioStation(
                            id = "module:${provider.info.id}:${row.id}",
                            name = row.name,
                            favicon = row.logo.orEmpty(),
                            tags = row.genre,
                            state = row.city,
                            country = row.country,
                            countryCode = country.orEmpty(),
                            lastCheckOk = 1,
                            resolvedUrl = row.url,
                            hls = if (row.hls) 1 else 0,
                            sourceName = provider.info.name,
                        )
                    }
            },
        )
        val merged = outcome.items.distinctBy { it.id }
        val nextCursor = if (outcome.builtinError != null) cursor else builtinNextCursor
        CatalogPageResult(
            items = merged,
            nextCursor = nextCursor,
            partialError = outcome.builtinError,
        )
    }
}

@Composable
internal fun RadioScreen(
    navController: NavController,
    viewModel: RadioCatalogViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    val player = LocalPlayerConnection.current
    val playerSheet = LocalPlayerBottomSheetState.current
    val bottom = dnaBottomPadding()
    val scope = rememberCoroutineScope()
    val reduceMotion = rememberReduceMotion()
    val library by RadioStore.library.collectAsState()
    val station by RadioStore.station.collectAsState()
    val track by RadioStore.track.collectAsState()
    val playing = player?.isPlaying?.collectAsState()?.value == true
    val country = library.country ?: locale.country.ifBlank { "US" }
    val countryName = Locale("", country).getDisplayCountry(locale)

    var sectionMode by rememberSaveable { mutableStateOf(RadioSectionMode.Catalog) }
    var worldwide by rememberSaveable { mutableStateOf(false) }
    var pickingCountry by rememberSaveable { mutableStateOf(false) }
    var isSearch by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var selectedTag by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedLanguage by rememberSaveable { mutableStateOf<String?>(null) }
    var knownLanguages by remember { mutableStateOf(DefaultRadioLanguages) }
    // the immersive map (planet, country, radio) is the front door; the list below it is what Radio always had
    var viajeOn by rememberSaveable { mutableStateOf(true) }
    val viaje = rememberViaje3d()
    val viajeActive = viajeOn && sectionMode == RadioSectionMode.Catalog && viaje.phase != ViajePhase.Failed

    var stationError by remember { mutableIntStateOf(0) }
    var connecting by remember { mutableStateOf<String?>(null) }
    var tuneJob by remember { mutableStateOf<Job?>(null) }
    var tuneRequest by remember { mutableIntStateOf(0) }
    val queueError = player?.error?.collectAsState()?.value
    val hasEnded = player?.playbackState?.collectAsState()?.value == androidx.media3.common.Player.STATE_ENDED

    val sources = rememberSectionSources(Slot.Radio)
    val browseState by viewModel.browseCatalog.state.collectAsState()
    val searchState by viewModel.searchCatalog.state.collectAsState()
    val browseGridState = rememberLazyGridState()
    val searchGridState = rememberLazyGridState()

    val effectiveCountry = if (worldwide) null else country

    LaunchedEffect(context) { RadioStore.load(context) }
    LaunchedEffect(Unit) {
        try {
            val fetched = RadioBrowser.languages().map { it.name.lowercase(Locale.ROOT) }
            if (fetched.isNotEmpty()) {
                knownLanguages = (DefaultRadioLanguages + fetched).distinct()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Keep default language list when offline or unavailable.
        }
    }

    LaunchedEffect(effectiveCountry, selectedTag, selectedLanguage, sources) {
        bindRadioCatalog(
            controller = viewModel.browseCatalog,
            country = effectiveCountry,
            query = "",
            tag = selectedTag,
            language = selectedLanguage,
            sources = sources,
        )
    }

    LaunchedEffect(isSearch, effectiveCountry, query, selectedTag, selectedLanguage, sources) {
        if (!isSearch) return@LaunchedEffect
        bindRadioCatalog(
            controller = viewModel.searchCatalog,
            country = effectiveCountry,
            query = query.trim(),
            tag = selectedTag,
            language = selectedLanguage,
            sources = sources,
            debounceMs = 320L,
        )
    }

    if (!isSearch && sectionMode == RadioSectionMode.Catalog) {
        CatalogGridAutoLoad(
            gridState = browseGridState,
            hasMore = browseState.hasMore,
            loadingInitial = browseState.loadingInitial,
            loadingMore = browseState.loadingMore,
            error = browseState.error,
            onLoadMore = { viewModel.browseCatalog.loadNext() },
        )
    } else if (isSearch) {
        CatalogGridAutoLoad(
            gridState = searchGridState,
            hasMore = searchState.hasMore,
            loadingInitial = searchState.loadingInitial,
            loadingMore = searchState.loadingMore,
            error = searchState.error,
            onLoadMore = { viewModel.searchCatalog.loadNext() },
        )
    }

    val dynamicGenres = remember(browseState.items) {
        (DefaultRadioGenres + stationGenres(browseState.items)).distinct()
    }

    fun tune(picked: RadioStation) {
        val connection = player ?: return
        val request = ++tuneRequest
        tuneJob?.cancel()
        stationError = 0
        if (station?.id == picked.id && queueError == null && !hasEnded) {
            connecting = null
            connection.togglePlayPauseHere()
            return
        }
        tuneJob = scope.launch {
            connecting = picked.id
            try {
                val moduleId = picked.id.takeIf { it.startsWith("module:") }?.removePrefix("module:")?.substringBefore(':')
                if (moduleId != null && !sectionRegistry(context).permitsSectionMedia(moduleId, saving = false)) {
                    stationError = R.string.module_lossless_required
                    return@launch
                }
                playRadioStation(connection, picked, RadioBrowser.stream(picked))
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                stationError = if (radioOffline(context)) R.string.radio_offline else R.string.radio_station_down
            } finally {
                if (request == tuneRequest) connecting = null
            }
        }
    }

    fun goBackFromSearch() {
        isSearch = false
        query = ""
    }

    val scrollToTop: () -> Unit = {
        scope.launch {
            if (reduceMotion) browseGridState.scrollToItem(0) else browseGridState.animateScrollToItem(0)
        }
    }

    androidx.activity.compose.BackHandler(enabled = isSearch || sectionMode != RadioSectionMode.Catalog) {
        if (isSearch) goBackFromSearch() else sectionMode = RadioSectionMode.Catalog
    }

    val drawerEntries = listOf(
        SectionDrawerEntry.Nav(
            iconRes = R.drawable.radio,
            label = stringResource(R.string.section_drawer_catalog),
            selected = sectionMode == RadioSectionMode.Catalog && !isSearch,
            onClick = {
                isSearch = false
                sectionMode = RadioSectionMode.Catalog
                viajeOn = true
            },
        ),
        SectionDrawerEntry.Nav(
            iconRes = R.drawable.favorite,
            label = stringResource(R.string.section_drawer_favorites),
            selected = sectionMode == RadioSectionMode.Favorites && !isSearch,
            onClick = {
                isSearch = false
                sectionMode = RadioSectionMode.Favorites
            },
        ),
        SectionDrawerEntry.Nav(
            iconRes = R.drawable.history,
            label = stringResource(R.string.section_drawer_recent),
            selected = sectionMode == RadioSectionMode.Recent && !isSearch,
            onClick = {
                isSearch = false
                sectionMode = RadioSectionMode.Recent
            },
        ),
        SectionDrawerEntry.Nav(
            iconRes = R.drawable.language,
            label = stringResource(R.string.section_drawer_country),
            selected = false,
            onClick = { pickingCountry = true },
        ),
        SectionDrawerEntry.SpacerGap(),
        SectionDrawerEntry.Sources(Slot.Radio),
    )
    val drawerFooter = SectionDrawerEntry.Nav(
        iconRes = R.drawable.arrow_back,
        label = stringResource(R.string.section_drawer_back_experiences),
        onClick = {
            if (!navController.popBackStack(Screens.Experiences.route, inclusive = false)) {
                navController.navigate(Screens.Experiences.route) { launchSingleTop = true }
            }
        },
    )

    SectionDrawerScaffold(
        entries = drawerEntries,
        footerEntry = drawerFooter,
        gesturesEnabled = !isSearch && !viajeActive,
        modifier = Modifier.fillMaxSize(),
    ) { openDrawer, _ ->
        RadioBackdrop(station, Modifier.fillMaxSize()) {
            val colors = LocalRadioColors.current
            if (viajeActive && !isSearch) {
                RadioViaje(
                    viaje = viaje,
                    stations = browseState.items,
                    loading = browseState.loadingInitial,
                    error = browseState.error,
                    country = country,
                    worldwide = worldwide,
                    station = station,
                    playing = playing,
                    connecting = connecting,
                    favorites = library.favorites,
                    message = when {
                        stationError != 0 -> stationError
                        station != null && (queueError != null || hasEnded) ->
                            if (radioOffline(context)) R.string.radio_offline else R.string.radio_station_down
                        else -> 0
                    },
                    filters = {
                        RadioFilterRow(
                            country = country,
                            countryName = countryName,
                            worldwide = worldwide,
                            genres = dynamicGenres,
                            selectedTag = selectedTag,
                            languages = knownLanguages,
                            selectedLanguage = selectedLanguage,
                            locale = locale,
                            onPickCountryClick = {
                                if (worldwide) worldwide = false else pickingCountry = true
                            },
                            onWorldwideClick = { worldwide = true },
                            onSelectTag = { selectedTag = it },
                            onSelectLanguage = { selectedLanguage = it },
                        )
                    },
                    onPickCountry = {
                        RadioStore.setCountry(context, it)
                        worldwide = false
                    },
                    onTune = { tune(it) },
                    onFavorite = { RadioStore.toggleFavorite(context, it) },
                    onRetry = { viewModel.browseCatalog.retry() },
                    onSearch = { isSearch = true },
                    onMenu = openDrawer,
                    onBack = drawerFooter.onClick,
                    onList = { viajeOn = false },
                    onOpenPlayer = { playerSheet?.expandSoft() },
                )
            }
            if (!(viajeActive && !isSearch)) Column(Modifier.fillMaxSize().statusBarsPadding()) {
                if (isSearch) {
                    Row(
                        Modifier.fillMaxWidth().height(52.dp).padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioIconButton(R.drawable.arrow_back_ios, R.string.radio_back) { goBackFromSearch() }
                        Text(
                            text = stringResource(R.string.radio_search),
                            modifier = Modifier.weight(1f),
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 22.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                } else {
                    SectionTopBar(
                        anchorId = "radio",
                        navController = navController,
                        onOpenMenu = openDrawer,
                        onLogoClick = scrollToTop,
                        onSearchClick = { isSearch = true },
                        searchDescription = stringResource(R.string.radio_search),
                        tint = colors.text,
                    )
                }

                val playbackMessage = when {
                    stationError != 0 -> stationError
                    station != null && (queueError != null || hasEnded) ->
                        if (radioOffline(context)) R.string.radio_offline else R.string.radio_station_down
                    else -> 0
                }

                val activeState = if (isSearch) searchState else browseState
                val activeGridState = if (isSearch) searchGridState else browseGridState

                LazyVerticalGrid(
                    state = activeGridState,
                    columns = GridCells.Adaptive(minSize = 168.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = bottom + 18.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    if (isSearch) {
                        item(key = "search_box", span = { GridItemSpan(maxLineSpan) }) {
                            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                RadioSearchBox(query) { query = it }
                                RadioFilterRow(
                                    country = country,
                                    countryName = countryName,
                                    worldwide = worldwide,
                                    genres = dynamicGenres,
                                    selectedTag = selectedTag,
                                    languages = knownLanguages,
                                    selectedLanguage = selectedLanguage,
                                    locale = locale,
                                    onPickCountryClick = {
                                        if (worldwide) worldwide = false else pickingCountry = true
                                    },
                                    onWorldwideClick = { worldwide = true },
                                    onSelectTag = { selectedTag = it },
                                    onSelectLanguage = { selectedLanguage = it },
                                )
                            }
                        }
                    } else {
                        val headerTitle = when (sectionMode) {
                            RadioSectionMode.Catalog -> R.string.radio_title
                            RadioSectionMode.Favorites -> R.string.radio_favorites
                            RadioSectionMode.Recent -> R.string.radio_recent
                        }
                        item(key = "section_title", span = { GridItemSpan(maxLineSpan) }) {
                            Text(
                                text = stringResource(headerTitle),
                                fontSize = 30.sp,
                                fontWeight = FontWeight.Bold,
                                color = colors.text,
                                modifier = Modifier.semantics { heading() },
                            )
                        }

                        if (sectionMode == RadioSectionMode.Catalog) {
                            if (viaje.phase != ViajePhase.Failed) {
                                item(key = "viaje_map", span = { GridItemSpan(maxLineSpan) }) {
                                    Row { RadioPill(stringResource(R.string.radio_viaje_map), icon = R.drawable.language) { viajeOn = true } }
                                }
                            }
                            station?.let { active ->
                                item(key = "now_playing", span = { GridItemSpan(maxLineSpan) }) {
                                    NowPlayingCard(
                                        active, track, playing, library.favorites.any { it.id == active.id },
                                        onPlay = { tune(active) },
                                        onFavorite = { RadioStore.toggleFavorite(context, active) },
                                        onOpen = { playerSheet?.expandSoft() },
                                    )
                                }
                            }
                            if (library.favorites.isNotEmpty()) {
                                item(key = "favorites_row", span = { GridItemSpan(maxLineSpan) }) {
                                    Column {
                                        RadioSectionTitle(stringResource(R.string.radio_favorites))
                                        LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                            items(library.favorites, key = { "fav_${it.id}" }) { favorite ->
                                                Column(
                                                    Modifier
                                                        .width(70.dp)
                                                        .clip(RoundedCornerShape(12.dp))
                                                        .clickable { tune(favorite) },
                                                    horizontalAlignment = Alignment.CenterHorizontally,
                                                ) {
                                                    StationLogo(favorite, Modifier.size(62.dp), lettering = 26)
                                                    Spacer(Modifier.height(6.dp))
                                                    Text(favorite.name, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                            item(key = "filters", span = { GridItemSpan(maxLineSpan) }) {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    RadioFilterRow(
                                        country = country,
                                        countryName = countryName,
                                        worldwide = worldwide,
                                        genres = dynamicGenres,
                                        selectedTag = selectedTag,
                                        languages = knownLanguages,
                                        selectedLanguage = selectedLanguage,
                                        locale = locale,
                                        onPickCountryClick = {
                                            if (worldwide) worldwide = false else pickingCountry = true
                                        },
                                        onWorldwideClick = { worldwide = true },
                                        onSelectTag = { selectedTag = it },
                                        onSelectLanguage = { selectedLanguage = it },
                                    )
                                    Text(
                                        text = if (worldwide) {
                                            stringResource(R.string.radio_catalog_heading)
                                        } else {
                                            stringResource(R.string.radio_popular, countryName)
                                        },
                                        fontSize = 17.sp,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                            }
                        }
                    }

                    if (playbackMessage != 0) {
                        item(key = "playback_error", span = { GridItemSpan(maxLineSpan) }) {
                            Text(
                                text = stringResource(playbackMessage),
                                color = colors.text,
                                fontSize = 13.sp,
                            )
                        }
                    }

                    when {
                        !isSearch && sectionMode == RadioSectionMode.Favorites -> {
                            if (library.favorites.isEmpty()) {
                                item(key = "fav_empty", span = { GridItemSpan(maxLineSpan) }) {
                                    Text(
                                        text = stringResource(R.string.radio_favorites_empty),
                                        color = colors.secondary,
                                        fontSize = 14.sp,
                                    )
                                }
                            } else {
                                items(library.favorites, key = { "fav_grid_${it.id}" }) { row ->
                                    RadioStationGridTile(
                                        station = row,
                                        favorite = true,
                                        playing = playing && row.id == station?.id,
                                        connecting = connecting == row.id,
                                        onFavorite = { RadioStore.toggleFavorite(context, row) },
                                        onClick = { tune(row) },
                                    )
                                }
                            }
                        }
                        !isSearch && sectionMode == RadioSectionMode.Recent -> {
                            if (library.recent.isEmpty()) {
                                item(key = "recent_empty", span = { GridItemSpan(maxLineSpan) }) {
                                    Text(
                                        text = stringResource(R.string.radio_recent_empty),
                                        color = colors.secondary,
                                        fontSize = 14.sp,
                                    )
                                }
                            } else {
                                items(library.recent, key = { "rec_grid_${it.id}" }) { row ->
                                    RadioStationGridTile(
                                        station = row,
                                        favorite = library.favorites.any { it.id == row.id },
                                        playing = playing && row.id == station?.id,
                                        connecting = connecting == row.id,
                                        onFavorite = { RadioStore.toggleFavorite(context, row) },
                                        onClick = { tune(row) },
                                    )
                                }
                            }
                        }
                        activeState.loadingInitial && activeState.items.isEmpty() -> {
                            catalogSkeletonGrid(count = 6, aspectRatio = 1f)
                        }
                        activeState.error && activeState.items.isEmpty() -> {
                            item(key = "catalog_error", span = { GridItemSpan(maxLineSpan) }) {
                                val errRes = if (radioOffline(context)) R.string.radio_offline else R.string.radio_catalog_error
                                Column {
                                    Text(stringResource(errRes), color = colors.secondary)
                                    TextButton(onClick = {
                                        if (isSearch) viewModel.searchCatalog.retry() else viewModel.browseCatalog.retry()
                                    }) {
                                        Text(stringResource(R.string.radio_retry), color = colors.text)
                                    }
                                }
                            }
                        }
                        activeState.items.isEmpty() -> {
                            item(key = "catalog_empty", span = { GridItemSpan(maxLineSpan) }) {
                                Text(stringResource(R.string.radio_empty), color = colors.secondary, fontSize = 14.sp)
                            }
                        }
                        else -> {
                            items(activeState.items, key = { "grid_${it.id}" }) { row ->
                                RadioStationGridTile(
                                    station = row,
                                    favorite = library.favorites.any { it.id == row.id },
                                    playing = playing && row.id == station?.id,
                                    connecting = connecting == row.id,
                                    onFavorite = { RadioStore.toggleFavorite(context, row) },
                                    onClick = { tune(row) },
                                )
                            }
                            catalogFooter(
                                loadingMore = activeState.loadingMore,
                                error = activeState.error,
                                hasItems = activeState.items.isNotEmpty(),
                                errorText = context.getString(
                                    if (radioOffline(context)) R.string.radio_offline else R.string.radio_catalog_error,
                                ),
                                onRetry = {
                                    if (isSearch) viewModel.searchCatalog.retry() else viewModel.browseCatalog.retry()
                                },
                                noticeText = if (!activeState.hasMore) context.getString(R.string.radio_catalog_credit) else null,
                            )
                        }
                    }
                }
            }

            if (pickingCountry) {
                CountryPicker(country, locale, { pickingCountry = false }) { picked ->
                    RadioStore.setCountry(context, picked)
                    worldwide = false
                    pickingCountry = false
                }
            }
        }
    }
}

@Composable
internal fun RadioFilterRow(
    country: String,
    countryName: String,
    worldwide: Boolean,
    genres: List<String>,
    selectedTag: String?,
    languages: List<String>,
    selectedLanguage: String?,
    locale: Locale,
    onPickCountryClick: () -> Unit,
    onWorldwideClick: () -> Unit,
    onSelectTag: (String?) -> Unit,
    onSelectLanguage: (String?) -> Unit,
) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        item(key = "country") {
            RadioPill(
                label = stringResource(R.string.radio_country_label, country, "$countryName ▾"),
                selected = !worldwide,
                onClick = onPickCountryClick,
            )
        }
        item(key = "worldwide") {
            RadioPill(
                label = stringResource(R.string.radio_world),
                selected = worldwide,
                onClick = onWorldwideClick,
            )
        }
        item(key = "genre") {
            val allLabel = stringResource(R.string.radio_all_genres)
            val labels = listOf(allLabel) + genres.map { radioGenreLabel(it, locale) }
            val selectedIndex = selectedTag?.let { genres.indexOf(it) + 1 }?.takeIf { it > 0 } ?: 0
            BookChoice(
                label = labels[selectedIndex],
                options = labels,
                selected = if (selectedTag == null) -1 else selectedIndex,
            ) { idx ->
                onSelectTag(if (idx == 0) null else genres[idx - 1])
            }
        }
        item(key = "language") {
            val allLabel = stringResource(R.string.radio_all_languages)
            val labels = listOf(allLabel) + languages.map { lang ->
                lang.replaceFirstChar { it.titlecase(locale) }
            }
            val selectedIndex = selectedLanguage?.let { languages.indexOf(it) + 1 }?.takeIf { it > 0 } ?: 0
            BookChoice(
                label = labels[selectedIndex],
                options = labels,
                selected = if (selectedLanguage == null) -1 else selectedIndex,
            ) { idx ->
                onSelectLanguage(if (idx == 0) null else languages[idx - 1])
            }
        }
    }
}

@Composable
private fun radioGenreLabel(genre: String, locale: Locale): String = when (genre) {
    "pop" -> stringResource(R.string.radio_genre_pop)
    "rock" -> stringResource(R.string.radio_genre_rock)
    "news", "noticias" -> stringResource(R.string.radio_genre_news)
    "lo-fi", "lofi" -> stringResource(R.string.radio_genre_lofi)
    "jazz" -> stringResource(R.string.radio_genre_jazz)
    else -> genre.replaceFirstChar { it.titlecase(locale) }
}

@Composable
private fun RadioStationGridTile(
    station: RadioStation,
    favorite: Boolean,
    playing: Boolean,
    connecting: Boolean,
    onFavorite: () -> Unit,
    onClick: () -> Unit,
) = StationTile(
    station = station,
    favorite = favorite,
    playing = playing,
    connecting = connecting,
    summary = listOfNotNull(station.genres.firstOrNull(), station.location.takeIf(String::isNotBlank)).joinToString(" · "),
    onFavorite = onFavorite,
    onClick = onClick,
)

/** the radio card, also used by Search for its mixes (no heart there: [onFavorite] null) */
@Composable
internal fun StationTile(
    station: RadioStation,
    favorite: Boolean,
    playing: Boolean,
    connecting: Boolean,
    summary: String,
    onFavorite: (() -> Unit)?,
    onClick: () -> Unit,
) {
    val hue = remember(station.name) { radioHue(station.name) }
    val shape = RoundedCornerShape(22.dp)
    // the station's own colour; only the one playing turns its disc and shows the white edge
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 136.dp)
            .clip(shape)
            .background(Brush.linearGradient(listOf(Color.hsl(hue, 0.62f, 0.36f), Color.hsl((hue + 28f) % 360f, 0.60f, 0.22f))))
            .then(if (playing) Modifier.border(2.5.dp, Color.White, shape) else Modifier)
            .clickable(onClick = onClick),
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .offset(x = if (playing) 8.dp else 24.dp, y = if (playing) 6.dp else 16.dp),
        ) {
            StationDisc(station, 104.dp, playing, logoScale = ContentScale.Fit)
        }
        if (onFavorite != null) {
            val likeTarget = com.mochyy.mochymusic.ui.player.rememberLikeTarget()
            RadioIconButton(
                icon = if (favorite) R.drawable.favorite else R.drawable.favorite_border,
                description = R.string.radio_favorite,
                tint = if (favorite) Color(0xFFFF4F7B) else Color.White,
                onClick = { likeTarget.like(favorite, onFavorite) },
                modifier = likeTarget.modifier.align(Alignment.TopStart).size(48.dp),
            )
        }
        Column(
            modifier = Modifier
                .fillMaxWidth(0.66f)
                .padding(start = 14.dp, end = 6.dp, top = 52.dp, bottom = 12.dp),
        ) {
            if (playing || connecting) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (connecting) {
                        SkeletonMark(modifier = Modifier.size(14.dp), color = Color.White)
                    } else {
                        Icon(
                            painter = painterResource(R.drawable.equalizer),
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(14.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = stringResource(R.string.radio_now),
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Spacer(Modifier.height(2.dp))
            }
            Text(
                text = station.name,
                color = Color.White,
                fontSize = 16.sp,
                lineHeight = 19.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (summary.isNotBlank()) {
                Text(
                    text = summary,
                    color = Color.White.copy(alpha = 0.78f),
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun CountryPicker(country: String, locale: Locale, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    var countries by remember {
        mutableStateOf((listOf(country) + listOf("MX", "CO", "AR", "ES", "US")).distinct())
    }
    LaunchedEffect(Unit) {
        try {
            countries = (listOf(country) + RadioBrowser.countries().map { it.code }).distinct()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Keep the nearby presets available when the directory cannot be reached.
        }
    }
    val labels = remember(countries, locale) {
        countries.map { it to Locale("", it).getDisplayCountry(locale) }.sortedBy { it.second }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.radio_country)) },
        text = {
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 360.dp)) {
                items(labels) { (code, label) ->
                    Row(Modifier.fillMaxWidth().clickable { onPick(code) }.padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = code == country, onClick = null, modifier = Modifier.padding(end = 12.dp))
                        Text(stringResource(R.string.radio_country_label, code, label))
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.radio_close)) } },
    )
}

@Composable
private fun RadioSearchBox(query: String, setQuery: (String) -> Unit) {
    val colors = LocalRadioColors.current
    val hint = stringResource(R.string.radio_search_hint)
    BasicTextField(
        value = query,
        onValueChange = setQuery,
        textStyle = TextStyle(color = colors.text, fontSize = 15.sp),
        cursorBrush = SolidColor(colors.text),
        singleLine = true,
        modifier = Modifier.fillMaxWidth().semantics { contentDescription = hint },
        decorationBox = { field ->
            RadioCard(Modifier.fillMaxWidth().height(50.dp), CircleShape) {
                Row(Modifier.fillMaxSize().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(painterResource(R.drawable.search_outline), null, Modifier.size(22.dp), tint = colors.secondary)
                    Box(Modifier.weight(1f).padding(start = 10.dp)) {
                        if (query.isEmpty()) Text(hint, color = colors.secondary, fontSize = 15.sp)
                        field()
                    }
                    if (query.isNotEmpty()) RadioIconButton(R.drawable.close, R.string.radio_close) { setQuery("") }
                }
            }
        },
    )
}

@Composable
private fun NowPlayingCard(
    station: RadioStation,
    track: RadioTrack?,
    playing: Boolean,
    favorite: Boolean,
    onPlay: () -> Unit,
    onFavorite: () -> Unit,
    onOpen: () -> Unit,
) {
    val colors = LocalRadioColors.current
    RadioCard(Modifier.fillMaxWidth().clickable(onClickLabel = stringResource(R.string.radio_now), onClick = onOpen),
        RoundedCornerShape(26.dp), station) {
        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            StationDisc(station, 118.dp, playing)
            Column(Modifier.weight(1f)) {
                RadioLiveLabel()
                Spacer(Modifier.height(6.dp))
                Text(station.name, fontSize = 19.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (station.sourceName.isNotBlank()) {
                    Text(station.sourceName, fontSize = 12.sp, color = colors.secondary,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text(track?.let { listOf(it.title, it.artist).filter(String::isNotBlank).joinToString(" · ") }
                    ?: stringResource(R.string.radio_now), fontSize = 13.sp, color = colors.secondary,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    RadioPill(stringResource(if (playing) R.string.radio_pause else R.string.radio_play),
                        selected = true, icon = if (playing) R.drawable.pause else R.drawable.play, onClick = onPlay)
                    RadioFavorite(favorite, onFavorite)
                }
            }
        }
    }
}

@Composable
internal fun RadioPill(label: String, selected: Boolean = false, @DrawableRes icon: Int? = null, onClick: () -> Unit) {
    val colors = LocalRadioColors.current
    val text = if (selected) {
        if (colors.text.luminance() > 0.5f) Color.Black else Color.White
    } else colors.text
    Row(
        Modifier.clip(CircleShape).background(if (selected) colors.text else colors.pill)
            .clickable(onClick = onClick).heightIn(min = 36.dp).padding(horizontal = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        icon?.let { Icon(painterResource(it), null, Modifier.size(13.dp), tint = text) }
        Text(label, color = text, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1,
            overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 205.dp))
    }
}

@Composable
internal fun RadioLiveLabel() {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).background(Color(0xFFFF3B30), CircleShape))
        Text(stringResource(R.string.radio_live), fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.8.sp)
    }
}

@Composable
internal fun RadioIconButton(
    @DrawableRes icon: Int, description: Int, modifier: Modifier = Modifier,
    tint: Color = LocalContentColor.current, onClick: () -> Unit,
) {
    IconButton(onClick = onClick, modifier = modifier.size(40.dp)) {
        Icon(painterResource(icon), stringResource(description), Modifier.size(22.dp), tint = tint)
    }
}

@Composable
internal fun RadioFavorite(favorite: Boolean, onClick: () -> Unit) {
    val likeTarget = com.mochyy.mochymusic.ui.player.rememberLikeTarget()
    RadioIconButton(
        icon = if (favorite) R.drawable.favorite else R.drawable.favorite_border,
        description = R.string.radio_favorite,
        modifier = likeTarget.modifier,
        tint = if (favorite) Color(0xFFFF4F7B) else LocalRadioColors.current.secondary,
        onClick = { likeTarget.like(favorite, onClick) },
    )
}

@Composable
private fun RadioSectionTitle(title: String, seeAll: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), fontSize = 17.sp, fontWeight = FontWeight.Bold)
        if (seeAll != null) Text(stringResource(R.string.radio_see_all), fontSize = 13.sp,
            color = LocalRadioColors.current.secondary, modifier = Modifier.clickable(onClick = seeAll).padding(4.dp))
    }
}

private fun stationGenres(stations: List<RadioStation>): List<String> {
    val tags = stations.flatMap { it.genres }.map { it.lowercase(Locale.ROOT) }
    val count = tags.groupingBy { it }.eachCount()
    val preferred = listOf("pop", "rock", "news", "lo-fi", "jazz").map { tag ->
        when (tag) {
            "news" -> if ("noticias" in count) "noticias" else "news"
            "lo-fi" -> if ("lofi" in count && "lo-fi" !in count) "lofi" else "lo-fi"
            else -> tag
        }
    }
    return (preferred + count.entries.sortedByDescending { it.value }.map { it.key })
        .distinctBy { if (it == "noticias") "news" else if (it == "lofi") "lo-fi" else it }.take(12)
}

internal fun radioOffline(context: Context): Boolean {
    if (OfflineMode.isOn) return true
    val manager = context.getSystemService(ConnectivityManager::class.java) ?: return true
    return manager.getNetworkCapabilities(manager.activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) != true
}
