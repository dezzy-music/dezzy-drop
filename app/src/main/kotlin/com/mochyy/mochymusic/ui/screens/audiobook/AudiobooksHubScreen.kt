package com.mochyy.mochymusic.ui.screens.audiobook

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import com.mochyy.mochymusic.ui.screens.songdna.dnaBottomPadding
import com.mochyy.mochymusic.ui.screens.songdna.dnaTopPadding
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.audiobook.*
import com.mochyy.mochymusic.modules.graph.Slot
import com.mochyy.mochymusic.modules.web.SectionSource
import com.mochyy.mochymusic.modules.web.SectionSourcesButton
import com.mochyy.mochymusic.modules.web.rememberSectionSources
import com.mochyy.mochymusic.podcast.PodcastBar
import com.mochyy.mochymusic.podcast.PodcastDirectory
import com.mochyy.mochymusic.podcast.PodcastSearchField
import com.mochyy.mochymusic.podcast.PodcastSpeedPicker
import com.mochyy.mochymusic.podcast.PodcastState
import com.mochyy.mochymusic.podcast.podcastLength
import com.mochyy.mochymusic.podcast.podcastRate
import com.mochyy.mochymusic.radio.LocalRadioColors
import com.mochyy.mochymusic.radio.RadioBackdrop
import com.mochyy.mochymusic.radio.RadioCard
import com.mochyy.mochymusic.radio.RadioIconButton
import com.mochyy.mochymusic.radio.RadioPill
import com.mochyy.mochymusic.radio.radioOffline
import com.mochyy.mochymusic.ui.component.CatalogGridAutoLoad
import com.mochyy.mochymusic.ui.component.CatalogListAutoLoad
import com.mochyy.mochymusic.ui.component.CatalogPageResult
import com.mochyy.mochymusic.ui.component.PagedCatalogController
import com.mochyy.mochymusic.ui.component.SectionDrawerEntry
import com.mochyy.mochymusic.ui.component.SectionDrawerScaffold
import com.mochyy.mochymusic.ui.component.SectionTopBar
import com.mochyy.mochymusic.ui.component.SkeletonRows
import com.mochyy.mochymusic.ui.component.catalogFooter
import com.mochyy.mochymusic.ui.component.catalogSkeletonGrid
import com.mochyy.mochymusic.ui.component.viaje.Viaje3d
import com.mochyy.mochymusic.ui.component.viaje.ViajeBone
import com.mochyy.mochymusic.ui.component.viaje.ViajePhase
import com.mochyy.mochymusic.ui.component.viaje.ViajePill
import com.mochyy.mochymusic.ui.component.viaje.ViajeRound
import com.mochyy.mochymusic.ui.component.viaje.ViajeShade
import com.mochyy.mochymusic.ui.component.viaje.ViajeTitle
import com.mochyy.mochymusic.ui.component.viaje.rememberViaje3d
import com.mochyy.mochymusic.ui.component.viaje.viajeLook
import com.mochyy.mochymusic.ui.player.menu.SleepTimerSheet
import com.mochyy.mochymusic.ui.screens.Screens
import com.mochyy.mochymusic.ui.screens.experiences.rememberReduceMotion
import com.mochyy.mochymusic.ui.theme.LocalAppPalette
import java.text.NumberFormat
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

private data class ArchiveCatalogFilterKey(
    val query: String,
    val language: ArchiveLanguage,
    val genre: ArchiveGenre?,
    val duration: ArchiveDuration,
    val alphabetical: Boolean,
    val sourceIds: List<String>,
)

private fun bindArchiveCatalog(
    controller: PagedCatalogController<Audiobook, Int>,
    repository: AudiobookRepository,
    query: String,
    language: ArchiveLanguage,
    genre: ArchiveGenre?,
    duration: ArchiveDuration,
    alphabetical: Boolean,
    sources: List<SectionSource>,
    debounceMs: Long = 0L,
) {
    val key = ArchiveCatalogFilterKey(
        query = query,
        language = language,
        genre = genre,
        duration = duration,
        alphabetical = alphabetical,
        sourceIds = sources.map { it.id },
    )
    controller.ensureLoaded(filterKey = key, initialCursor = 1) { page ->
        if (debounceMs > 0L && query.isNotBlank() && page == 1) delay(debounceMs)
        val result = repository.search(query, language, genre, alphabetical, page, sources)
        val filtered = result.books.filter { duration.includes(it.totalDurationMs) }
        val hasMoreArchive = result.builtinError != null || (
            page.toLong() * ArchiveRows < result.count &&
                result.rawSize > 0 &&
                !result.reachedDepthLimit
            )
        CatalogPageResult(
            items = filtered,
            nextCursor = if (hasMoreArchive) {
                if (result.builtinError != null) page else page + 1
            } else null,
            totalCount = result.count.takeIf { it > 0 },
            reachedDepthLimit = result.reachedDepthLimit,
            partialError = result.builtinError,
        )
    }
}

@Composable
internal fun AudiobooksHubScreen(navController: NavController) {
    val viewModel = audiobookViewModel()
    val repository = viewModel.repository
    val launcher = bookLauncher(repository)
    val shelf by repository.userShelf.collectAsState()
    val progress by repository.progressMap.collectAsState()
    val sources = rememberSectionSources(Slot.Audiobooks)
    val catalogState by viewModel.hubCatalog.state.collectAsState()
    val localeBooks by viewModel.localeHighlights.collectAsState()
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    val palette = LocalAppPalette.current
    val reduceMotion = rememberReduceMotion()
    val scope = rememberCoroutineScope()
    val gridState = rememberLazyGridState()

    var language by rememberSaveable { mutableStateOf(viewModel.savedLanguage()) }
    var genre by rememberSaveable { mutableStateOf<ArchiveGenre?>(null) }
    var duration by rememberSaveable { mutableStateOf(ArchiveDuration.Any) }
    var alphabetical by rememberSaveable { mutableStateOf(false) }
    var speedOpen by remember { mutableStateOf(false) }
    var sleepOpen by remember { mutableStateOf(false) }

    val localeLanguage = remember(locale) {
        when (locale.language.lowercase(Locale.ROOT)) {
            "en" -> ArchiveLanguage.English
            else -> ArchiveLanguage.Spanish
        }
    }
    val localeLanguageName = bookLanguageLabel(localeLanguage).lowercase(locale)

    LaunchedEffect(sources, localeLanguage) {
        viewModel.ensureLocaleHighlights(localeLanguage, sources)
    }

    LaunchedEffect(language, genre, duration, alphabetical, sources) {
        bindArchiveCatalog(
            controller = viewModel.hubCatalog,
            repository = repository,
            query = "",
            language = language,
            genre = genre,
            duration = duration,
            alphabetical = alphabetical,
            sources = sources,
        )
    }

    CatalogGridAutoLoad(
        gridState = gridState,
        hasMore = catalogState.hasMore,
        loadingInitial = catalogState.loadingInitial,
        loadingMore = catalogState.loadingMore,
        error = catalogState.error,
        onLoadMore = { viewModel.hubCatalog.loadNext() },
    )

    val resume = shelf.filter {
        progress[it.id]?.let { p -> !p.finished && (p.chapterIndex > 0 || p.positionMs > 0L) } == true
    }.maxByOrNull { progress[it.id]?.updatedAtMs ?: 0L }
    val resumeProgress = resume?.let { progress[it.id] }
    var speed by remember(resume?.id, resumeProgress?.speed) { mutableFloatStateOf(resumeProgress?.speed ?: 1f) }
    val feature = resume ?: catalogState.items.firstOrNull()
    val bottom = dnaBottomPadding()
    val scrollToTop: () -> Unit = {
        scope.launch {
            if (reduceMotion) gridState.scrollToItem(0) else gridState.animateScrollToItem(0)
        }
    }

    // the 3D shelf: the books on it are real (resume, your shelf, then the catalog); swipe picks one, tap opens it
    val viaje = rememberViaje3d()
    val ready = viaje.phase == ViajePhase.Ready
    val shelf3d = viaje.phase != ViajePhase.Failed
    val picks = remember(resume, shelf, catalogState.items) {
        (listOfNotNull(resume) + shelf + catalogState.items).distinctBy { it.id }.take(5)
    }
    var picked by rememberSaveable { mutableIntStateOf(0) }
    val sel = picked.coerceIn(0, (picks.size - 1).coerceAtLeast(0))
    val pickedBook = picks.getOrNull(sel)
    val pickPos by animateFloatAsState(sel.toFloat(), if (reduceMotion) snap() else tween(480), label = "shelfPick")
    val heroVisible by remember { derivedStateOf { gridState.firstVisibleItemIndex == 0 } }
    LaunchedEffect(ready, picks) {
        if (!ready) return@LaunchedEffect
        picks.forEach { b -> b.coverUrl?.let { viaje.covers[b.id] = it } }
        viaje.call("va('estante',${JSONObject().put("libros", JSONArray(picks.map { it.id })).put("sel", sel)})")
    }
    LaunchedEffect(ready, picks, pickedBook?.id) {
        if (ready) pickedBook?.let { viaje.call("cancion(${JSONObject.quote(it.id)})") }
    }
    LaunchedEffect(ready) { if (ready) snapshotFlow { pickPos }.collect { viaje.call("p($it)") } }
    LaunchedEffect(ready, heroVisible) { if (ready) viaje.call("pausa(${!heroVisible})") }
    val heroHeight = (LocalConfiguration.current.screenHeightDp.dp - 80.dp - dnaTopPadding() - bottom).coerceAtLeast(440.dp)

    val drawerEntries = listOf(
        SectionDrawerEntry.Nav(
            iconRes = R.drawable.ic_audiobooks_outline,
            label = stringResource(R.string.section_drawer_catalog),
            selected = true,
            onClick = scrollToTop,
        ),
        SectionDrawerEntry.Nav(
            iconRes = R.drawable.search_outline,
            label = stringResource(R.string.section_drawer_search),
            onClick = { navController.searchBooks(language, genre) },
        ),
        SectionDrawerEntry.Nav(
            iconRes = R.drawable.library_add_check,
            label = stringResource(R.string.section_drawer_my_library),
            onClick = { navController.navigate("audiobooks/library") { launchSingleTop = true } },
        ),
        SectionDrawerEntry.SpacerGap(),
        SectionDrawerEntry.Sources(Slot.Audiobooks),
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

    SectionDrawerScaffold(entries = drawerEntries, footerEntry = drawerFooter, modifier = Modifier.fillMaxSize()) { openDrawer, _ ->
        RadioBackdrop(station = null, modifier = Modifier.fillMaxSize(), artwork = feature?.coverUrl, title = feature?.title) {
            val colors = LocalRadioColors.current
            if (shelf3d) Box(
                Modifier.fillMaxSize().graphicsLayer {
                    if (gridState.firstVisibleItemIndex > 0) alpha = 0f
                    else translationY = -gridState.firstVisibleItemScrollOffset.toFloat()
                },
            ) {
                // the glass only while the shelf is in place: further down the list passes under the bars instead
                val resting by remember { derivedStateOf { gridState.firstVisibleItemIndex == 0 && gridState.firstVisibleItemScrollOffset < 8 } }
                Viaje3d("audiolibro", viaje, viajeLook(), reduceMotion, Modifier.fillMaxSize(), glass = resting)
                // edge to edge, so the title and the book read well and no border shows
                ViajeShade(230.dp + dnaTopPadding(), up = true)
                ViajeShade(250.dp + bottom, Modifier.align(Alignment.BottomCenter), soft = resting && com.mochyy.mochymusic.ui.component.viaje.viajeGlass(viaje))
            }
            Column(Modifier.fillMaxSize().statusBarsPadding()) {
                SectionTopBar(
                    anchorId = "audiobooks",
                    navController = navController,
                    onOpenMenu = openDrawer,
                    onLogoClick = scrollToTop,
                    onSearchClick = { navController.searchBooks(language, genre) },
                    searchDescription = stringResource(R.string.book_search),
                    tint = colors.text,
                )

                LazyVerticalGrid(
                    state = gridState,
                    columns = GridCells.Adaptive(minSize = 112.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = bottom + 18.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    item(key = "section_title", span = { GridItemSpan(maxLineSpan) }) {
                        if (shelf3d) {
                            ShelfHero(
                                height = heroHeight,
                                title = stringResource(if (shelf.isNotEmpty()) R.string.audiolibro_viaje_shelf else R.string.ab_tab_audiobooks),
                                book = pickedBook,
                                progress = pickedBook?.let { progress[it.id] },
                                loading = catalogState.loadingInitial && picks.isEmpty(),
                                onPrev = { if (sel > 0) picked = sel - 1 },
                                onNext = { if (sel < picks.size - 1) picked = sel + 1 },
                                onOpen = { pickedBook?.let { navController.openBook(it) } },
                                onPlay = { pickedBook?.let { launcher.play(it) } },
                                onLibrary = { navController.navigate("audiobooks/library") { launchSingleTop = true } },
                                onPopular = {
                                    alphabetical = false
                                    scope.launch { if (reduceMotion) gridState.scrollToItem(1) else gridState.animateScrollToItem(1) }
                                },
                            )
                        } else {
                            Text(
                                text = stringResource(R.string.ab_tab_audiobooks),
                                fontSize = 30.sp,
                                fontWeight = FontWeight.Bold,
                                color = colors.text,
                                modifier = Modifier.semantics { heading() },
                            )
                        }
                    }

                    if (resume != null && resumeProgress != null) {
                        item(key = "continue", span = { GridItemSpan(maxLineSpan) }) {
                            ContinueBook(
                                resume, resumeProgress, speed,
                                open = { navController.openBook(resume) },
                                continueBook = { launcher.play(resume, speed = speed) },
                                changeSpeed = { speedOpen = true },
                                sleep = { launcher.play(resume, speed = speed, expand = false, onPlaying = { sleepOpen = true }) },
                            )
                        }
                    }

                    if (language == ArchiveLanguage.All && genre == null && localeBooks.isNotEmpty()) {
                        item(key = "locale_row", span = { GridItemSpan(maxLineSpan) }) {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = stringResource(R.string.book_row_in_locale, localeLanguageName),
                                        fontSize = 17.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Text(
                                        text = stringResource(R.string.book_all),
                                        fontSize = 13.sp,
                                        color = colors.secondary,
                                        modifier = Modifier
                                            .clickable {
                                                language = localeLanguage
                                                viewModel.saveLanguage(localeLanguage)
                                            }
                                            .padding(4.dp),
                                    )
                                }
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    items(localeBooks, key = { "loc_${it.id}" }) { book ->
                                        Column(
                                            Modifier
                                                .width(104.dp)
                                                .clip(RoundedCornerShape(10.dp))
                                                .clickable { navController.openBook(book) },
                                        ) {
                                            BookCover(book.title, book.author, book.coverUrl, width = 104.dp)
                                            Text(
                                                book.title,
                                                Modifier.padding(top = 8.dp),
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            val byline = listOfNotNull(
                                                book.author.substringAfterLast(' ').takeIf(String::isNotBlank),
                                                book.totalDurationMs.takeIf { it > 0 }?.let { podcastLength(it) },
                                            ).joinToString(" · ")
                                            if (byline.isNotBlank()) {
                                                Text(
                                                    byline,
                                                    color = colors.secondary,
                                                    fontSize = 12.sp,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    item(key = "filters", span = { GridItemSpan(maxLineSpan) }) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                item {
                                    val labels = ArchiveLanguage.entries.map {
                                        if (it == ArchiveLanguage.All) stringResource(R.string.book_all_short)
                                        else bookLanguageLabel(it)
                                    }
                                    BookChoice(
                                        label = labels[language.ordinal],
                                        options = labels,
                                        selected = language.ordinal,
                                    ) { index ->
                                        val picked = ArchiveLanguage.entries[index]
                                        language = picked
                                        viewModel.saveLanguage(picked)
                                    }
                                }
                                item {
                                    val genreOptions = listOf<ArchiveGenre?>(null) + ArchiveGenre.entries
                                    val genreLabels = genreOptions.map {
                                        if (it == null) stringResource(R.string.book_all_genres)
                                        else bookGenreLabel(it)
                                    }
                                    val selectedIndex = genre?.let { ArchiveGenre.entries.indexOf(it) + 1 } ?: 0
                                    BookChoice(
                                        label = genreLabels[selectedIndex],
                                        options = genreLabels,
                                        selected = if (genre == null) -1 else selectedIndex,
                                    ) { index ->
                                        genre = genreOptions[index]
                                    }
                                }
                                item {
                                    val names = listOf(
                                        R.string.book_any_duration,
                                        R.string.book_short,
                                        R.string.book_medium,
                                        R.string.book_long,
                                    ).map { stringResource(it) }
                                    BookChoice(
                                        label = names[duration.ordinal],
                                        options = names,
                                        selected = if (duration == ArchiveDuration.Any) -1 else duration.ordinal,
                                    ) { index ->
                                        duration = ArchiveDuration.entries[index]
                                    }
                                }
                                item {
                                    val names = listOf(
                                        stringResource(R.string.book_popular),
                                        stringResource(R.string.book_alphabetical),
                                    )
                                    BookChoice(
                                        label = names[if (alphabetical) 1 else 0],
                                        options = names,
                                        selected = if (alphabetical) 1 else 0,
                                    ) { index ->
                                        alphabetical = index == 1
                                    }
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = stringResource(R.string.book_catalog_heading),
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.weight(1f),
                                )
                                val count = catalogState.totalCount
                                if (count != null && count > 0) {
                                    Text(
                                        text = stringResource(
                                            R.string.book_archive_count,
                                            NumberFormat.getIntegerInstance(locale).format(count),
                                        ),
                                        color = colors.secondary,
                                        fontSize = 12.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }

                    when {
                        catalogState.loadingInitial && catalogState.items.isEmpty() -> {
                            catalogSkeletonGrid(count = 6, aspectRatio = 2f / 3f)
                        }
                        catalogState.error && catalogState.items.isEmpty() -> {
                            item(key = "initial_error", span = { GridItemSpan(maxLineSpan) }) {
                                val errRes = if (radioOffline(context)) R.string.book_offline else R.string.book_archive_error
                                PodcastState(errRes) { viewModel.hubCatalog.retry() }
                            }
                        }
                        catalogState.items.isEmpty() && catalogState.hasMore -> {
                            item(key = "still_searching", span = { GridItemSpan(maxLineSpan) }) {
                                Column(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 18.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(
                                        text = stringResource(R.string.book_still_searching_empty),
                                        color = colors.secondary,
                                        fontSize = 14.sp,
                                    )
                                    RadioPill(stringResource(R.string.book_keep_searching)) {
                                        viewModel.hubCatalog.continueLoading()
                                    }
                                }
                            }
                        }
                        catalogState.items.isEmpty() -> {
                            item(key = "empty", span = { GridItemSpan(maxLineSpan) }) {
                                PodcastState(R.string.book_empty)
                            }
                        }
                        else -> {
                            items(catalogState.items, key = { it.id }) { book ->
                                AudiobookGridTile(book = book, onClick = { navController.openBook(book) })
                            }
                            if (catalogState.stoppedForEmptyLimit && catalogState.hasMore && !catalogState.loadingMore && !catalogState.error) {
                                item(key = "keep_searching_more", span = { GridItemSpan(maxLineSpan) }) {
                                    Column(
                                        modifier = Modifier.fillMaxWidth().padding(vertical = 14.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Text(
                                            text = stringResource(R.string.book_still_searching_empty),
                                            color = colors.secondary,
                                            fontSize = 13.sp,
                                            textAlign = TextAlign.Center,
                                        )
                                        RadioPill(stringResource(R.string.book_keep_searching)) {
                                            viewModel.hubCatalog.continueLoading()
                                        }
                                    }
                                }
                            }
                        }
                    }

                    val footerNotice = when {
                        catalogState.reachedDepthLimit -> context.getString(R.string.book_archive_depth_limit)
                        !catalogState.hasMore && catalogState.items.isNotEmpty() -> context.getString(R.string.book_archive_catalog)
                        else -> null
                    }
                    catalogFooter(
                        loadingMore = catalogState.loadingMore,
                        error = catalogState.error,
                        hasItems = catalogState.items.isNotEmpty(),
                        errorText = context.getString(
                            if (radioOffline(context)) R.string.book_offline else R.string.book_archive_error,
                        ),
                        onRetry = { viewModel.hubCatalog.retry() },
                        noticeText = footerNotice,
                    )
                }
            }
            if (speedOpen) PodcastSpeedPicker(speed, { speedOpen = false }) { speed = it }
            if (sleepOpen) SleepTimerSheet(
                endLabel = R.string.book_sleep_end,
                endStatus = R.string.book_sleep_status,
                endAtChapter = true,
                onDismiss = { sleepOpen = false },
            )
        }
    }
}

/** The first screen of the hub over the 3D shelf: the title, the book in front with its play button, and two shortcuts. */
@Composable
private fun ShelfHero(
    height: Dp, title: String, book: Audiobook?, progress: AudiobookProgress?, loading: Boolean,
    onPrev: () -> Unit, onNext: () -> Unit, onOpen: () -> Unit, onPlay: () -> Unit, onLibrary: () -> Unit, onPopular: () -> Unit,
) {
    val colors = LocalRadioColors.current
    val prev by rememberUpdatedState(onPrev)
    val next by rememberUpdatedState(onNext)
    val open by rememberUpdatedState(onOpen)
    val hint = stringResource(R.string.audiolibro_viaje_pick)
    Box(Modifier.fillMaxWidth().height(height)) {
        Box(
            Modifier.matchParentSize()
                .semantics {
                    contentDescription = hint
                    onClick { open(); true }
                }
                .pointerInput(Unit) {
                    var total = 0f
                    detectHorizontalDragGestures(
                        onDragStart = { total = 0f },
                        onDragCancel = { total = 0f },
                        onDragEnd = { if (total < -60f) next() else if (total > 60f) prev() },
                    ) { change, amount ->
                        change.consume()
                        total += amount
                    }
                }
                .pointerInput(Unit) { detectTapGestures { open() } },
        )
        ViajeTitle(title, Modifier.align(Alignment.TopStart).padding(top = 8.dp), size = 44)
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(bottom = 10.dp)) {
            if (book != null) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    BookCover(book.title, book.author, book.coverUrl, width = 56.dp)
                    Column(Modifier.weight(1f)) {
                        Text(book.title, color = colors.text, fontSize = 17.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (book.author.isNotBlank()) Text(book.author, color = colors.secondary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    ViajeRound(R.drawable.play, stringResource(R.string.book_play), onPlay, size = 52.dp, main = true)
                }
                val listened = progress?.let { book.listenedMs(it.chapterIn(book), it.positionMs) } ?: 0L
                if (book.totalDurationMs > 0L && listened > 0L) {
                    PodcastBar(listened.toFloat() / book.totalDurationMs, Modifier.fillMaxWidth().padding(top = 12.dp))
                    Text(
                        stringResource(R.string.book_book_progress, (100.0 * listened / book.totalDurationMs).toInt().coerceIn(0, 100), podcastLength(book.totalDurationMs - listened)),
                        Modifier.padding(top = 6.dp), color = colors.secondary, fontSize = 13.sp,
                    )
                }
            } else if (loading) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    ViajeBone(Modifier.size(56.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        ViajeBone(Modifier.fillMaxWidth(0.55f).height(16.dp))
                        ViajeBone(Modifier.fillMaxWidth(0.35f).height(12.dp))
                    }
                }
                ViajeBone(Modifier.fillMaxWidth().padding(top = 12.dp).height(4.dp))
            }
            Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ViajePill(stringResource(R.string.book_library), onLibrary, main = true)
                ViajePill(stringResource(R.string.book_popular), onPopular)
            }
        }
    }
}

@Composable
private fun AudiobookGridTile(book: Audiobook, onClick: () -> Unit) {
    val colors = LocalRadioColors.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick),
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            BookCover(book.title, book.author, book.coverUrl, width = maxWidth)
        }
        Text(
            text = book.title,
            modifier = Modifier.padding(top = 8.dp),
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        val byline = listOfNotNull(
            book.author.substringAfterLast(' ').takeIf(String::isNotBlank),
            book.totalDurationMs.takeIf { it > 0 }?.let { podcastLength(it) },
        ).joinToString(" · ")
        if (byline.isNotBlank()) {
            Text(
                text = byline,
                color = colors.secondary,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun ContinueBook(
    book: Audiobook, progress: AudiobookProgress, speed: Float,
    open: () -> Unit, continueBook: () -> Unit, changeSpeed: () -> Unit, sleep: () -> Unit,
) {
    val colors = LocalRadioColors.current
    val chapter = progress.chapterIn(book)
    val listened = book.listenedMs(chapter, progress.positionMs)
    RadioCard(Modifier.fillMaxWidth(), RoundedCornerShape(26.dp), artwork = book.coverUrl, title = book.title) {
        Column(Modifier.padding(14.dp)) {
            Text(stringResource(R.string.book_continue_heading), color = colors.secondary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            Row(Modifier.fillMaxWidth().padding(top = 10.dp).clickable(onClick = open),
                horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                BookCover(book.title, book.author, book.coverUrl, width = 78.dp)
                Column(Modifier.weight(1f)) {
                    Text(book.title, fontSize = 16.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold,
                        maxLines = 3, overflow = TextOverflow.Ellipsis)
                    if (book.author.isNotBlank()) Text(book.author, color = colors.secondary, fontSize = 13.sp, maxLines = 1)
                    book.chapters.getOrNull(chapter)?.let { part ->
                        Text(stringResource(R.string.book_chapter_title, chapter + 1, book.chapters.size, part.title),
                            Modifier.padding(top = 8.dp), color = colors.secondary, fontSize = 13.sp,
                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    if (book.totalDurationMs > 0L) {
                        PodcastBar(listened.toFloat() / book.totalDurationMs, Modifier.fillMaxWidth().padding(top = 8.dp))
                        Text(stringResource(R.string.book_remaining, podcastLength(book.totalDurationMs - listened)),
                            Modifier.padding(top = 4.dp), color = colors.secondary, fontSize = 12.sp)
                    }
                }
            }
            Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                RadioPill(stringResource(R.string.ab_continue_label), selected = true, icon = R.drawable.play, onClick = continueBook)
                RadioPill(podcastRate(speed), onClick = changeSpeed)
                RadioIconButton(R.drawable.sleep_timer, R.string.ab_sleep, onClick = sleep)
            }
        }
    }
}

@Composable
internal fun AudiobookSearchScreen(navController: NavController, initialLanguage: String?, initialGenre: String?) {
    val viewModel = audiobookViewModel()
    val repository = viewModel.repository
    val launcher = bookLauncher(repository)
    val sources = rememberSectionSources(Slot.Audiobooks)
    val catalog by viewModel.searchCatalog.state.collectAsState()
    val context = LocalContext.current
    val bottom = dnaBottomPadding()
    val locale = LocalConfiguration.current.locales[0]
    val listState = rememberLazyListState()

    var query by rememberSaveable { mutableStateOf("") }
    var language by rememberSaveable {
        mutableStateOf(ArchiveLanguage.entries.firstOrNull { it.name == initialLanguage } ?: ArchiveLanguage.All)
    }
    var genre by rememberSaveable { mutableStateOf(ArchiveGenre.entries.firstOrNull { it.name == initialGenre }) }
    var duration by rememberSaveable { mutableStateOf(ArchiveDuration.Any) }
    var alphabetical by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(query, language, genre, duration, alphabetical, sources) {
        bindArchiveCatalog(
            controller = viewModel.searchCatalog,
            repository = repository,
            query = query.trim(),
            language = language,
            genre = genre,
            duration = duration,
            alphabetical = alphabetical,
            sources = sources,
            debounceMs = 300L,
        )
    }

    CatalogListAutoLoad(
        listState = listState,
        hasMore = catalog.hasMore,
        loadingInitial = catalog.loadingInitial,
        loadingMore = catalog.loadingMore,
        error = catalog.error,
        onLoadMore = { viewModel.searchCatalog.loadNext() },
    )

    RadioBackdrop(station = null, modifier = Modifier.fillMaxSize()) {
        val colors = LocalRadioColors.current
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            BookHeader(stringResource(R.string.book_search), navController) {
                SectionSourcesButton(Slot.Audiobooks)
                RadioIconButton(R.drawable.library_add_check, R.string.book_library) { navController.navigate("audiobooks/library") }
            }
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 16.dp, bottom = bottom + 16.dp),
            ) {
                item(key = "controls") {
                    PodcastSearchField(query, { query = it }, stringResource(R.string.book_query))
                    Spacer(Modifier.height(14.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item {
                            val labels = ArchiveLanguage.entries.map {
                                if (it == ArchiveLanguage.All) stringResource(R.string.book_all_short)
                                else bookLanguageLabel(it)
                            }
                            BookChoice(labels[language.ordinal], labels, language.ordinal) {
                                language = ArchiveLanguage.entries[it]
                            }
                        }
                        item {
                            val genreOptions = listOf<ArchiveGenre?>(null) + ArchiveGenre.entries
                            val genreLabels = genreOptions.map {
                                if (it == null) stringResource(R.string.book_all_genres)
                                else bookGenreLabel(it)
                            }
                            val selectedIndex = genre?.let { ArchiveGenre.entries.indexOf(it) + 1 } ?: 0
                            BookChoice(genreLabels[selectedIndex], genreLabels, if (genre == null) -1 else selectedIndex) {
                                genre = genreOptions[it]
                            }
                        }
                        item {
                            val names = listOf(R.string.book_any_duration, R.string.book_short, R.string.book_medium, R.string.book_long)
                                .map { stringResource(it) }
                            BookChoice(names[duration.ordinal], names, if (duration == ArchiveDuration.Any) -1 else duration.ordinal) {
                                duration = ArchiveDuration.entries[it]
                            }
                        }
                        item {
                            val names = listOf(stringResource(R.string.book_popular), stringResource(R.string.book_alphabetical))
                            BookChoice(names[if (alphabetical) 1 else 0], names, if (alphabetical) 1 else 0) {
                                alphabetical = it == 1
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                }

                items(catalog.items, key = { it.id }) { book ->
                    AudiobookRow(book, null, open = { navController.openBook(book) }, play = { launcher.play(book) })
                }

                when {
                    catalog.loadingInitial && catalog.items.isEmpty() -> item(key = "loading") {
                        BookMessage(loading = true, error = 0, retry = {})
                    }
                    catalog.error && catalog.items.isEmpty() -> item(key = "err_empty") {
                        val errRes = if (radioOffline(context)) R.string.book_offline else R.string.book_archive_error
                        BookMessage(loading = false, error = errRes, retry = { viewModel.searchCatalog.retry() })
                    }
                    catalog.items.isEmpty() && catalog.hasMore -> item(key = "still_searching") {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 18.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.book_still_searching_empty),
                                color = colors.secondary,
                                fontSize = 14.sp,
                            )
                            RadioPill(stringResource(R.string.book_keep_searching)) {
                                viewModel.searchCatalog.continueLoading()
                            }
                        }
                    }
                    catalog.items.isEmpty() -> item(key = "empty") {
                        BookMessage(loading = false, error = 0, retry = {})
                    }
                    catalog.loadingMore -> item(key = "loading_more") {
                        Box(Modifier.fillMaxWidth().padding(vertical = 16.dp), contentAlignment = Alignment.Center) {
                            SkeletonRows(color = colors.text)
                        }
                    }
                    catalog.error -> item(key = "err_more") {
                        val errRes = if (radioOffline(context)) R.string.book_offline else R.string.book_archive_error
                        PodcastState(errRes) { viewModel.searchCatalog.retry() }
                    }
                    catalog.stoppedForEmptyLimit && catalog.hasMore -> item(key = "keep_searching_more") {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 14.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.book_still_searching_empty),
                                color = colors.secondary,
                                fontSize = 13.sp,
                                textAlign = TextAlign.Center,
                            )
                            RadioPill(stringResource(R.string.book_keep_searching)) {
                                viewModel.searchCatalog.continueLoading()
                            }
                        }
                    }
                }

                if (!catalog.loadingInitial && !catalog.loadingMore && !catalog.error && catalog.items.isNotEmpty()) {
                    item(key = "footer") {
                        val count = catalog.totalCount
                        val label = when {
                            catalog.reachedDepthLimit -> stringResource(R.string.book_archive_depth_limit)
                            count != null && count > 0 -> stringResource(
                                R.string.book_archive_count,
                                NumberFormat.getIntegerInstance(locale).format(count),
                            )
                            else -> stringResource(R.string.book_archive_catalog)
                        }
                        Text(
                            label,
                            modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                            color = colors.secondary,
                            fontSize = 12.sp,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        }
    }
}

private enum class ShelfFilter(val label: Int) {
    InProgress(R.string.book_in_progress), Finished(R.string.book_finished),
    Downloads(R.string.book_downloaded), Favorites(R.string.book_favorites),
}

@Composable
internal fun AudiobookLibraryScreen(navController: NavController) {
    val repository = audiobookRepository()
    val shelf by repository.userShelf.collectAsState()
    val progress by repository.progressMap.collectAsState()
    val favorites by repository.favorites.collectAsState()
    val downloads = rememberBookDownloads()
    val bottom = dnaBottomPadding()
    var filter by rememberSaveable { mutableStateOf(ShelfFilter.InProgress) }
    var loading by remember { mutableStateOf(true) }
    LaunchedEffect(repository) { repository.load(); loading = false }
    val stableShelf = shelf.sortedByDescending { progress[it.id]?.updatedAtMs ?: 0L }
    val sections = remember(stableShelf, progress, favorites, downloads) {
        mapOf(
            ShelfFilter.InProgress to stableShelf.filter { progress[it.id]?.finished == false },
            ShelfFilter.Finished to stableShelf.filter { progress[it.id]?.finished == true },
            ShelfFilter.Downloads to stableShelf.filter { downloads.count(it) > 0 || downloads.pending(it.id) },
            ShelfFilter.Favorites to stableShelf.filter { it.id in favorites },
        )
    }
    val books = sections.getValue(filter)
    RadioBackdrop(station = null, modifier = Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            BookHeader(stringResource(R.string.book_library), navController) {
                RadioIconButton(R.drawable.search_outline, R.string.book_search) { navController.searchBooks(ArchiveLanguage.All) }
            }
            LazyRow(Modifier.padding(top = 16.dp), contentPadding = PaddingValues(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(ShelfFilter.entries) { option ->
                    RadioPill(stringResource(option.label, sections.getValue(option).size), selected = filter == option) { filter = option }
                }
            }
            LazyColumn(Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 14.dp, bottom = bottom + 18.dp)) {
                if (books.isEmpty()) item {
                    PodcastState(if (loading) R.string.book_loading else R.string.book_empty_library)
                }
                items(books, key = { it.id }) { book ->
                    RadioCard(Modifier.fillMaxWidth(), RoundedCornerShape(12.dp)) {
                        Box(Modifier.padding(horizontal = 12.dp)) {
                            AudiobookRow(book, progress[book.id], open = { navController.openBook(book) })
                        }
                    }
                }
            }
        }
    }
}
