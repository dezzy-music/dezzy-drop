package com.mochyy.mochymusic.podcast

import android.os.StatFs
import android.text.format.Formatter
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import androidx.work.WorkInfo
import com.mochyy.mochymusic.ui.screens.songdna.dnaBottomPadding
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.modules.graph.Slot
import com.mochyy.mochymusic.modules.web.SectionSource
import com.mochyy.mochymusic.modules.web.readSectionPodcasts
import com.mochyy.mochymusic.modules.web.rememberSectionSources
import com.mochyy.mochymusic.modules.web.sectionArtwork
import com.mochyy.mochymusic.radio.LocalRadioColors
import com.mochyy.mochymusic.radio.RadioBackdrop
import com.mochyy.mochymusic.radio.RadioCard
import com.mochyy.mochymusic.radio.RadioIconButton
import com.mochyy.mochymusic.radio.RadioPill
import com.mochyy.mochymusic.radio.radioOffline
import com.mochyy.mochymusic.ui.component.CatalogGridAutoLoad
import com.mochyy.mochymusic.ui.component.CatalogPageResult
import com.mochyy.mochymusic.ui.component.PagedCatalogController
import com.mochyy.mochymusic.ui.component.SectionDrawerEntry
import com.mochyy.mochymusic.ui.component.SectionDrawerScaffold
import com.mochyy.mochymusic.ui.component.SectionTopBar
import com.mochyy.mochymusic.ui.component.SkeletonMark
import com.mochyy.mochymusic.ui.component.catalogFooter
import com.mochyy.mochymusic.ui.component.catalogSkeletonGrid
import com.mochyy.mochymusic.ui.component.pageSources
import com.mochyy.mochymusic.ui.component.viaje.ViajePhase
import com.mochyy.mochymusic.ui.component.viaje.ViajeRound
import com.mochyy.mochymusic.ui.component.viaje.rememberViaje3d
import com.mochyy.mochymusic.ui.component.sectionPagedResults
import com.mochyy.mochymusic.ui.screens.Screens
import com.mochyy.mochymusic.ui.screens.experiences.rememberReduceMotion
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

private enum class PodcastMode(val titleRes: Int) {
    Catalog(R.string.podcast_title),
    Shows(R.string.podcast_shows),
    NewFromFollowed(R.string.podcast_new_for_you),
    Queue(R.string.podcast_queue),
    Downloads(R.string.podcast_downloads),
}

private data class PodcastChartFilterKey(
    val country: String,
    val genre: PodcastGenre,
    val genreLabel: String,
    val sourceIds: List<String>,
)

internal fun bindPodcastChartCatalog(
    controller: PagedCatalogController<PodcastResult, Int>,
    cachedIds: MutableMap<Pair<String, Int?>, List<String>>,
    country: String,
    genre: PodcastGenre,
    genreLabel: String,
    sources: List<SectionSource>,
) {
    val key = PodcastChartFilterKey(
        country = country,
        genre = genre,
        genreLabel = genreLabel,
        sourceIds = sources.map { it.id },
    )
    controller.ensureLoaded(filterKey = key, initialCursor = 0) { offset ->
        val eligible = pageSources(sources, isFirstPage = offset == 0) { it.module != null }
        var nextOffset: Int? = null
        val outcome = sectionPagedResults(
            sources = eligible,
            builtin = {
                val ids = cachedIds[country to genre.genreId] ?: PodcastDirectory.topIds(country, genre.genreId).also {
                    cachedIds[country to genre.genreId] = it
                }
                val (batch, next) = PodcastDirectory.resolveChartBatch(ids, offset, country)
                nextOffset = next
                if (batch.isEmpty() && offset == 0 && genre.genreId != null) {
                    nextOffset = null
                    PodcastDirectory.searchPage(genreLabel, country, PodcastSearchCursor()).results
                } else {
                    batch
                }
            },
            module = { provider ->
                val args = mapOf("q" to genreLabel, "country" to country)
                readSectionPodcasts(provider.section("podcasts", "search", args) ?: return@sectionPagedResults emptyList())
                    .map {
                        PodcastResult(
                            title = it.title,
                            author = it.author.ifBlank { provider.info.name },
                            image = sectionArtwork(it.image),
                            feed = it.feed,
                        )
                    }
            },
        )
        val merged = outcome.items.distinctBy { it.feed }
        CatalogPageResult(
            items = merged,
            nextCursor = if (outcome.builtinError != null) offset else nextOffset,
            partialError = outcome.builtinError,
        )
    }
}

@Composable
internal fun PodcastScreen(
    navController: NavController,
    viewModel: PodcastCatalogViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val locale = LocalConfiguration.current.locales[0]
    val country = locale.country.takeIf { it.length == 2 } ?: "US"
    val countryName = Locale("", country).getDisplayCountry(locale)
    val library by PodcastLibrary.library.collectAsState()
    val current by PodcastPlayback.current.collectAsState()
    val tasks = rememberPodcastWork()
    val play = rememberPodcastPlay()
    val bottom = dnaBottomPadding()
    val reduceMotion = rememberReduceMotion()

    var loaded by remember { mutableStateOf(false) }
    var mode by rememberSaveable { mutableStateOf(PodcastMode.Catalog) }
    var genre by rememberSaveable { mutableStateOf(PodcastGenre.Top) }
    // the immersive door street; the list button leaves to the classic catalog and the doors button in it comes back
    var viajeOn by rememberSaveable { mutableStateOf(true) }
    val viaje = rememberViaje3d()
    val viajeActive = viajeOn && mode == PodcastMode.Catalog && viaje.phase != ViajePhase.Failed
    var pickSpeed by remember { mutableStateOf(false) }
    var resumeSpeed by remember { mutableStateOf<Float?>(null) }
    var opmlOpen by remember { mutableStateOf(false) }
    var importing by remember { mutableStateOf(false) }

    val sources = rememberSectionSources(Slot.Podcasts)
    val chartState by viewModel.chartCatalog.state.collectAsState()
    val gridState = rememberLazyGridState()
    val genreLabel = genre.labelRes?.let { stringResource(it) }.orEmpty()

    LaunchedEffect(context) {
        PodcastLibrary.load(context)
        loaded = true
    }

    LaunchedEffect(country, genre, genreLabel, sources) {
        bindPodcastChartCatalog(
            controller = viewModel.chartCatalog,
            cachedIds = viewModel.cachedChartIds,
            country = country,
            genre = genre,
            genreLabel = genreLabel,
            sources = sources,
        )
    }

    if (mode == PodcastMode.Catalog && !viajeActive) {
        CatalogGridAutoLoad(
            gridState = gridState,
            hasMore = chartState.hasMore,
            loadingInitial = chartState.loadingInitial,
            loadingMore = chartState.loadingMore,
            error = chartState.error,
            onLoadMore = { viewModel.chartCatalog.loadNext() },
        )
    }

    val importFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null || importing) return@rememberLauncherForActivityResult
        scope.launch {
            importing = true
            try {
                val parsed = PodcastDirectory.available {
                    withContext(Dispatchers.IO) {
                        val input = context.contentResolver.openInputStream(uri) ?: throw IOException("OPML unavailable")
                        val bytes = input.use { source ->
                            val output = ByteArrayOutputStream()
                            val buffer = ByteArray(8192)
                            while (true) {
                                val copied = source.read(buffer)
                                if (copied < 0) break
                                if (output.size() + copied > 2 * 1024 * 1024) throw IOException("OPML too large")
                                output.write(buffer, 0, copied)
                            }
                            output.toByteArray()
                        }
                        PodcastOpml.read(bytes.decodeToString())
                    }
                }
                val links = parsed.getOrNull()
                if (links.isNullOrEmpty()) {
                    context.podcastToast(R.string.podcast_opml_error)
                } else {
                    var count = 0
                    for (link in links) {
                        val saved = PodcastDirectory.available {
                            val present = PodcastLibrary.load(context).index.shows[podcastId(link)]
                            if (present != null) PodcastLibrary.follow(context, present.id, true)
                            else PodcastLibrary.saveFeed(context, PodcastNetwork.feed(context, link), follow = true)
                        }
                        if (saved.isSuccess) count++
                    }
                    PodcastWork.scheduleRefresh(context)
                    Toast.makeText(
                        context,
                        context.getString(R.string.podcast_import_result, count, links.size - count),
                        Toast.LENGTH_LONG,
                    ).show()
                }
            } finally {
                importing = false
            }
        }
    }
    val exportFile = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/x-opml")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val result = PodcastDirectory.available {
                val contents = PodcastOpml.write(PodcastLibrary.load(context).followed)
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.bufferedWriter(Charsets.UTF_8)?.use { it.write(contents) }
                        ?: throw IOException("OPML unavailable")
                }
            }
            context.podcastToast(if (result.isSuccess) R.string.podcast_opml_saved else R.string.podcast_opml_error)
        }
    }

    val resume = library.index.progress.entries.asSequence().filter { !it.value.finished }
        .sortedByDescending { it.value.playedAt }.mapNotNull { library.episodes[it.key] }.firstOrNull()
    val resumeShow = resume?.let { library.index.shows[it.showId] }
    val speed = resumeSpeed ?: resumeShow?.speed ?: 1f
    val cover = current?.episode?.image ?: resume?.image ?: chartState.items.firstOrNull()?.image
        ?: library.followed.firstOrNull()?.image
    val title = current?.show?.title ?: resumeShow?.title ?: chartState.items.firstOrNull()?.title
        ?: library.followed.firstOrNull()?.title
    fun openDiscovery() { navController.navigate("podcasts/discover") { launchSingleTop = true } }
    val scrollToTop: () -> Unit = {
        scope.launch {
            if (reduceMotion) gridState.scrollToItem(0) else gridState.animateScrollToItem(0)
        }
    }

    BackHandler(enabled = mode != PodcastMode.Catalog) {
        mode = PodcastMode.Catalog
    }

    val drawerEntries = listOf(
        SectionDrawerEntry.Nav(
            iconRes = R.drawable.graphic_eq,
            label = stringResource(R.string.section_drawer_catalog),
            selected = mode == PodcastMode.Catalog,
            onClick = { mode = PodcastMode.Catalog },
        ),
        SectionDrawerEntry.Nav(
            iconRes = R.drawable.library_music,
            label = stringResource(R.string.section_drawer_my_shows),
            selected = mode == PodcastMode.Shows,
            onClick = { mode = PodcastMode.Shows },
        ),
        SectionDrawerEntry.Nav(
            iconRes = R.drawable.new_release,
            label = stringResource(R.string.section_drawer_new_from_followed),
            selected = mode == PodcastMode.NewFromFollowed,
            onClick = { mode = PodcastMode.NewFromFollowed },
        ),
        SectionDrawerEntry.Nav(
            iconRes = R.drawable.queue_music,
            label = stringResource(R.string.section_drawer_queue),
            selected = mode == PodcastMode.Queue,
            onClick = { mode = PodcastMode.Queue },
        ),
        SectionDrawerEntry.Nav(
            iconRes = R.drawable.download,
            label = stringResource(R.string.section_drawer_downloads),
            selected = mode == PodcastMode.Downloads,
            onClick = { mode = PodcastMode.Downloads },
        ),
        SectionDrawerEntry.SpacerGap(),
        SectionDrawerEntry.Nav(
            iconRes = R.drawable.playlist_import,
            label = stringResource(R.string.section_drawer_opml),
            onClick = { opmlOpen = true },
        ),
        SectionDrawerEntry.Sources(Slot.Podcasts),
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

    SectionDrawerScaffold(entries = drawerEntries, footerEntry = drawerFooter, gesturesEnabled = !viajeActive, modifier = Modifier.fillMaxSize()) { openDrawer, _ ->
        RadioBackdrop(station = null, modifier = Modifier.fillMaxSize(), artwork = cover, title = title) {
            val colors = LocalRadioColors.current
            if (viajeActive) {
                PodcastViaje(
                    viaje = viaje,
                    shows = chartState.items,
                    loading = chartState.loadingInitial,
                    loadingMore = chartState.loadingMore,
                    hasMore = chartState.hasMore,
                    error = chartState.error,
                    country = country,
                    countryName = countryName,
                    onGenre = { genre = it },
                    onLoadMore = { viewModel.chartCatalog.loadNext() },
                    onRetry = { viewModel.chartCatalog.retry() },
                    onOpen = { navController.openPodcast(it) },
                    onMenu = openDrawer,
                    onSearch = ::openDiscovery,
                    onList = { viajeOn = false },
                )
            } else Column(Modifier.fillMaxSize().statusBarsPadding()) {
                SectionTopBar(
                    anchorId = "podcasts",
                    navController = navController,
                    onOpenMenu = openDrawer,
                    onLogoClick = scrollToTop,
                    onSearchClick = ::openDiscovery,
                    searchDescription = stringResource(R.string.podcast_discover),
                    tint = colors.text,
                )

                when (mode) {
                    PodcastMode.Catalog -> {
                        LazyVerticalGrid(
                            state = gridState,
                            columns = GridCells.Adaptive(minSize = 112.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = bottom + 18.dp),
                            modifier = Modifier.fillMaxSize(),
                        ) {
                            item(key = "section_title", span = { GridItemSpan(maxLineSpan) }) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = stringResource(R.string.podcast_title),
                                        fontSize = 30.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = colors.text,
                                        modifier = Modifier.weight(1f).semantics { heading() },
                                    )
                                    if (viaje.phase != ViajePhase.Failed) {
                                        ViajeRound(R.drawable.grid_view, stringResource(R.string.podcast_viaje_doors), { viajeOn = true }, size = 44.dp)
                                    }
                                }
                            }

                            if (resume != null && resumeShow != null) {
                                item(key = "resume", span = { GridItemSpan(maxLineSpan) }) {
                                    PodcastResume(
                                        resume, resumeShow, library.index.progress.getValue(resume.id),
                                        speed, library.queued.size, { play(resume, speed) },
                                        { pickSpeed = true }, { mode = PodcastMode.Queue },
                                    )
                                }
                            }

                            item(key = "genres", span = { GridItemSpan(maxLineSpan) }) {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        items(PodcastGenre.entries) { option ->
                                            val label = option.labelRes?.let { stringResource(it) }
                                                ?: stringResource(R.string.podcast_top_chip, countryName)
                                            RadioPill(label, selected = option == genre) { genre = option }
                                        }
                                    }
                                    Text(
                                        text = if (genre == PodcastGenre.Top) {
                                            stringResource(R.string.podcast_top, countryName)
                                        } else {
                                            genreLabel
                                        },
                                        fontSize = 17.sp,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                            }

                            when {
                                chartState.loadingInitial && chartState.items.isEmpty() -> {
                                    catalogSkeletonGrid(count = 6, aspectRatio = 1f)
                                }
                                chartState.error && chartState.items.isEmpty() -> {
                                    item(key = "error_empty", span = { GridItemSpan(maxLineSpan) }) {
                                        val errRes = if (radioOffline(context)) R.string.podcast_offline else R.string.podcast_directory_error
                                        PodcastState(errRes) { viewModel.chartCatalog.retry() }
                                    }
                                }
                                chartState.items.isEmpty() -> {
                                    item(key = "empty", span = { GridItemSpan(maxLineSpan) }) {
                                        PodcastState(R.string.podcast_no_results)
                                    }
                                }
                                else -> {
                                    items(chartState.items.size, key = { chartState.items[it].feed }) { index ->
                                        val item = chartState.items[index]
                                        PodcastGridTile(
                                            result = item,
                                            rank = (index + 1).takeIf { sources.size == 1 },
                                            onClick = { navController.openPodcast(item.feed) },
                                        )
                                    }
                                    catalogFooter(
                                        loadingMore = chartState.loadingMore,
                                        error = chartState.error,
                                        hasItems = chartState.items.isNotEmpty(),
                                        errorText = context.getString(
                                            if (radioOffline(context)) R.string.podcast_offline else R.string.podcast_directory_error,
                                        ),
                                        onRetry = { viewModel.chartCatalog.retry() },
                                        noticeText = if (!chartState.hasMore) context.getString(R.string.podcast_sources) else null,
                                    )
                                }
                            }
                        }
                    }

                    PodcastMode.Queue -> {
                        if (!loaded) {
                            Box(Modifier.padding(horizontal = 20.dp)) { PodcastState(R.string.podcast_loading) }
                        } else {
                            PodcastQueue(library, current, tasks, bottom, play, title = stringResource(mode.titleRes))
                        }
                    }

                    PodcastMode.Shows, PodcastMode.NewFromFollowed, PodcastMode.Downloads -> {
                        if (!loaded) {
                            Box(Modifier.padding(horizontal = 20.dp)) { PodcastState(R.string.podcast_loading) }
                        } else {
                            val inbox = library.index.inbox.mapNotNull(library.episodes::get).sortedByDescending { it.published }
                            val downloaded = library.episodes.values.filter { episode ->
                                episode.id in library.downloads || tasks[episode.id] in
                                    listOf(WorkInfo.State.ENQUEUED, WorkInfo.State.RUNNING, WorkInfo.State.FAILED)
                            }.sortedByDescending { it.published }
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = bottom + 18.dp),
                            ) {
                                item(key = "section_title") {
                                    Text(
                                        text = stringResource(mode.titleRes),
                                        fontSize = 30.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = colors.text,
                                        modifier = Modifier.padding(bottom = 12.dp).semantics { heading() },
                                    )
                                }
                                when (mode) {
                                    PodcastMode.Shows -> {
                                        if (library.followed.isEmpty()) item {
                                            RadioPill(stringResource(R.string.podcast_first), selected = true, onClick = ::openDiscovery)
                                        }
                                        items(library.followed, key = { it.id }) { show ->
                                            Row(
                                                Modifier
                                                    .fillMaxWidth()
                                                    .clip(RoundedCornerShape(14.dp))
                                                    .clickable { navController.openPodcast(show.feed) }
                                                    .padding(vertical = 8.dp),
                                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                PodcastArtwork(show.image, show.title, Modifier.size(62.dp))
                                                Column(Modifier.weight(1f)) {
                                                    Text(show.title, fontWeight = FontWeight.Bold)
                                                    if (show.author.isNotBlank()) {
                                                        Text(show.author, color = colors.secondary, fontSize = 13.sp)
                                                    }
                                                }
                                                PodcastBadge(library.byShow[show.id].orEmpty().count { it.id in library.index.inbox })
                                            }
                                        }
                                    }
                                    PodcastMode.NewFromFollowed -> {
                                        if (library.followed.isEmpty()) {
                                            item {
                                                RadioPill(stringResource(R.string.podcast_first), selected = true, onClick = ::openDiscovery)
                                            }
                                        } else if (inbox.isEmpty()) {
                                            item { PodcastState(R.string.podcast_empty_inbox) }
                                        } else {
                                            items(inbox, key = { it.id }) { episode ->
                                                PodcastEpisodeRow(episode, library, tasks[episode.id], { play(episode, null) }, showName = true)
                                            }
                                        }
                                    }
                                    PodcastMode.Downloads -> {
                                        item { PodcastDownloadSettings(library) }
                                        if (downloaded.isEmpty()) item { PodcastState(R.string.podcast_empty_downloads) }
                                        items(downloaded, key = { it.id }) { episode ->
                                            PodcastEpisodeRow(episode, library, tasks[episode.id], { play(episode, null) }, showName = true)
                                        }
                                    }
                                    else -> Unit
                                }
                            }
                        }
                    }
                }
            }

            if (pickSpeed) PodcastSpeedPicker(speed, { pickSpeed = false }) { value ->
                resumeSpeed = value
                resumeShow?.let { show -> scope.launch { PodcastLibrary.setShow(context, show.id) { it.copy(speed = value) } } }
            }

            if (opmlOpen) {
                AlertDialog(
                    onDismissRequest = { if (!importing) opmlOpen = false },
                    title = { Text(stringResource(R.string.podcast_opml_title)) },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            if (importing) {
                                SkeletonMark(modifier = Modifier.size(24.dp))
                            } else {
                                RadioPill(stringResource(R.string.podcast_import_opml), selected = true) {
                                    opmlOpen = false
                                    importFile.launch(arrayOf("*/*"))
                                }
                                RadioPill(stringResource(R.string.podcast_export_opml)) {
                                    opmlOpen = false
                                    exportFile.launch("Dezzy-podcasts.opml")
                                }
                            }
                        }
                    },
                    confirmButton = {
                        TextButton(onClick = { opmlOpen = false }, enabled = !importing) {
                            Text(stringResource(R.string.podcast_close))
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun PodcastGridTile(
    result: PodcastResult,
    rank: Int?,
    onClick: () -> Unit,
) {
    val colors = LocalRadioColors.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
    ) {
        Box(modifier = Modifier.fillMaxWidth().aspectRatio(1f)) {
            PodcastArtwork(
                url = result.image,
                title = result.title,
                modifier = Modifier.fillMaxSize(),
                radius = 16.dp,
            )
            if (rank != null) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(6.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.65f))
                        .padding(horizontal = 7.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = rank.toString(),
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = result.title,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (result.author.isNotBlank()) {
            Text(
                text = result.author,
                color = colors.secondary,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun PodcastResume(
    episode: PodcastEpisode,
    show: PodcastShow,
    progress: PodcastProgress,
    speed: Float,
    queueCount: Int,
    play: () -> Unit,
    changeSpeed: () -> Unit,
    openQueue: () -> Unit,
) {
    val colors = LocalRadioColors.current
    RadioCard(Modifier.fillMaxWidth(), RoundedCornerShape(26.dp), artwork = episode.image, title = show.title) {
        Column(Modifier.padding(14.dp)) {
            Text(stringResource(R.string.podcast_continue_title), color = colors.secondary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                PodcastArtwork(episode.image, episode.title, Modifier.size(96.dp), 18.dp)
                Column(Modifier.weight(1f)) {
                    Text(show.title, color = colors.secondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(episode.title, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (progress.durationMs > 0L) {
                        Text(stringResource(R.string.podcast_remaining, podcastLength(progress.durationMs - progress.positionMs)),
                            Modifier.padding(top = 6.dp), color = colors.secondary, fontSize = 13.sp)
                        PodcastBar(progress.positionMs.toFloat() / progress.durationMs,
                            Modifier.fillMaxWidth().padding(top = 8.dp))
                    }
                }
            }
            Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                RadioPill(stringResource(R.string.podcast_continue), selected = true, icon = R.drawable.play, onClick = play)
                RadioPill(podcastRate(speed), onClick = changeSpeed)
                RadioPill(stringResource(R.string.podcast_queue_count, queueCount), onClick = openQueue)
            }
        }
    }
}

@Composable
private fun PodcastBadge(count: Int) {
    if (count == 0) return
    Box(Modifier.height(22.dp).widthIn(min = 22.dp).background(PodcastPink, CircleShape).padding(horizontal = 4.dp),
        contentAlignment = Alignment.Center) {
        Text(count.toString(), fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, color = Color.White)
    }
}

@Composable
internal fun PodcastSection(title: String, all: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), fontSize = 17.sp, fontWeight = FontWeight.Bold)
        if (all != null) Text(stringResource(R.string.podcast_see_all), Modifier
            .clickable(onClick = all).padding(4.dp), fontSize = 13.sp, color = LocalRadioColors.current.secondary)
    }
}

@Composable
private fun PodcastQueue(
    library: PodcastLibraryState,
    current: PlayingPodcast?,
    tasks: Map<String, WorkInfo.State>,
    bottom: androidx.compose.ui.unit.Dp,
    play: (PodcastEpisode, Float?) -> Unit,
    title: String,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val colors = LocalRadioColors.current
    val listState = rememberLazyListState()
    var draggingOrder by remember { mutableStateOf<List<String>?>(null) }
    val order = draggingOrder ?: library.index.queue
    val ordered = order.mapNotNull(library.episodes::get)
    val reorder = rememberReorderableLazyListState(listState) { from, to ->
        val fromId = from.key as? String ?: return@rememberReorderableLazyListState
        val toId = to.key as? String ?: return@rememberReorderableLazyListState
        val updated = (draggingOrder ?: library.index.queue).toMutableList()
        val target = updated.indexOf(toId)
        if (target >= 0 && updated.remove(fromId)) {
            updated.add(target, fromId)
            draggingOrder = updated
        }
    }
    LaunchedEffect(reorder.isAnyItemDragging) {
        if (!reorder.isAnyItemDragging) {
            val desired = draggingOrder ?: return@LaunchedEffect
            PodcastLibrary.applyOrder(context, desired)
            draggingOrder = null
        }
    }
    val total = ordered.sumOf { episode ->
        val progress = library.index.progress[episode.id]
        val duration = progress?.durationMs?.takeIf { it > 0L } ?: episode.durationMs
        (duration - (progress?.takeUnless { it.finished }?.positionMs ?: 0L)).coerceAtLeast(0L)
    }
    LazyColumn(state = listState,
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = bottom + 16.dp),
        modifier = Modifier.fillMaxSize()) {
        item(key = "section_title") {
            Text(
                text = title,
                fontSize = 30.sp,
                fontWeight = FontWeight.Bold,
                color = colors.text,
                modifier = Modifier.padding(bottom = 6.dp).semantics { heading() },
            )
        }
        item {
            Row(Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.podcast_your_queue, podcastLength(total)), Modifier.weight(1f),
                    fontSize = 17.sp, fontWeight = FontWeight.Bold)
                if (ordered.isNotEmpty()) Text(stringResource(R.string.podcast_clear_queue), Modifier
                    .clickable { scope.launch { PodcastLibrary.clearQueue(context) } }.padding(6.dp),
                    fontSize = 13.sp, color = colors.secondary)
            }
            if (ordered.isEmpty()) PodcastState(R.string.podcast_empty_queue)
        }
        items(ordered, key = { it.id }) { episode ->
            ReorderableItem(reorder, key = episode.id) { dragging ->
                val dragLabel = stringResource(R.string.podcast_queue_reorder)
                val upLabel = stringResource(R.string.podcast_move_up)
                val downLabel = stringResource(R.string.podcast_move_down)
                val index = order.indexOf(episode.id)
                val actions = listOfNotNull(
                    order.getOrNull(index - 1)?.let { id -> CustomAccessibilityAction(upLabel) {
                        scope.launch { PodcastLibrary.reorder(context, episode.id, id) }; true
                    } },
                    order.getOrNull(index + 1)?.let { id -> CustomAccessibilityAction(downLabel) {
                        scope.launch { PodcastLibrary.reorder(context, episode.id, id) }; true
                    } },
                )
                val shape = RoundedCornerShape(
                    topStart = if (index == 0) 22.dp else 0.dp,
                    topEnd = if (index == 0) 22.dp else 0.dp,
                    bottomStart = if (index == order.lastIndex) 22.dp else 0.dp,
                    bottomEnd = if (index == order.lastIndex) 22.dp else 0.dp,
                )
                RadioCard(Modifier.fillMaxWidth(), shape) {
                    Row(Modifier.fillMaxWidth().heightIn(min = 72.dp).then(
                        if (dragging) Modifier.background(colors.pill) else Modifier,
                    ).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(painterResource(R.drawable.queue_drag_handle), dragLabel, Modifier
                            .size(28.dp).draggableHandle().semantics { customActions = actions }, tint = colors.secondary)
                        PodcastArtwork(episode.image, episode.title, Modifier.size(52.dp), 12.dp)
                        Column(Modifier.weight(1f).clickable { play(episode, null) }.padding(horizontal = 10.dp)) {
                            Text(if (current?.episode?.id == episode.id) stringResource(R.string.podcast_now)
                                else library.index.shows[episode.showId]?.title.orEmpty(),
                                fontSize = 12.sp, color = colors.secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(episode.title, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            val duration = library.index.progress[episode.id]?.durationMs?.takeIf { it > 0L } ?: episode.durationMs
                            val remaining = duration - (library.index.progress[episode.id]?.takeUnless { it.finished }?.positionMs ?: 0L)
                            val time = if (remaining in 1L until duration) stringResource(R.string.podcast_remaining, podcastLength(remaining))
                            else if (duration > 0L) podcastLength(duration) else ""
                            val details = when {
                                episode.id in library.downloads -> stringResource(R.string.podcast_downloaded)
                                tasks[episode.id] == WorkInfo.State.ENQUEUED -> stringResource(R.string.podcast_download_wait)
                                else -> ""
                            }
                            val info = listOf(time, details).filter(String::isNotBlank).joinToString(" · ")
                            if (info.isNotBlank()) Text(info, fontSize = 12.sp, color = colors.secondary)
                        }
                        RadioIconButton(R.drawable.close, R.string.podcast_queue_remove, tint = colors.secondary) {
                            scope.launch { PodcastLibrary.removeFromQueue(context, episode.id) }
                        }
                    }
                }
            }
        }
        item { PodcastDownloadSettings(library) }
    }
}

@Composable
private fun PodcastDownloadSettings(library: PodcastLibraryState) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val colors = LocalRadioColors.current
    val settings = library.index.settings
    val used = library.downloads.values.sum()
    val available = remember(context, used) { StatFs(context.filesDir.path).availableBytes }
    PodcastSection(stringResource(R.string.podcast_auto_download))
    RadioCard(Modifier.fillMaxWidth(), RoundedCornerShape(22.dp)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            PodcastSwitch(stringResource(R.string.podcast_wifi), settings.wifiOnly) { enabled ->
                scope.launch { PodcastLibrary.setSettings(context) { it.copy(wifiOnly = enabled) } }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.podcast_retention, settings.autoLimit), color = colors.secondary,
                    fontSize = 13.sp, modifier = Modifier.weight(1f))
                RadioPill("−") {
                    scope.launch {
                        PodcastLibrary.setSettings(context) { it.copy(autoLimit = (it.autoLimit - 1).coerceAtLeast(1)) }
                        PodcastWork.fillAutomaticDownloads(context)
                    }
                }
                Spacer(Modifier.width(5.dp))
                RadioPill("+") {
                    scope.launch {
                        PodcastLibrary.setSettings(context) { it.copy(autoLimit = (it.autoLimit + 1).coerceAtMost(20)) }
                        PodcastWork.fillAutomaticDownloads(context)
                    }
                }
            }
            PodcastSwitch(stringResource(R.string.podcast_delete_played), settings.deletePlayed) { enabled ->
                scope.launch { PodcastLibrary.setSettings(context) { it.copy(deletePlayed = enabled) } }
            }
            PodcastBar(used.toFloat() / (used + available).coerceAtLeast(1L), Modifier.fillMaxWidth(), 6.dp)
            Text(stringResource(R.string.podcast_bytes, Formatter.formatShortFileSize(context, used),
                Formatter.formatShortFileSize(context, available)), fontSize = 12.sp, color = colors.secondary)
        }
    }
}

@Composable
internal fun PodcastSwitch(label: String, checked: Boolean, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(label, Modifier.weight(1f), fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        Switch(checked = checked, onCheckedChange = change, colors = androidx.compose.material3.SwitchDefaults.colors(
            checkedTrackColor = PodcastPink, checkedThumbColor = Color.White,
        ))
    }
}
