package com.mochyy.mochymusic.podcast

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import com.mochyy.mochymusic.ui.screens.songdna.dnaBottomPadding
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.modules.graph.Slot
import com.mochyy.mochymusic.modules.web.SectionSourcesButton
import com.mochyy.mochymusic.modules.web.readSectionPodcasts
import com.mochyy.mochymusic.modules.web.rememberSectionSources
import com.mochyy.mochymusic.modules.web.sectionArtwork
import com.mochyy.mochymusic.radio.LocalRadioColors
import com.mochyy.mochymusic.radio.RadioBackdrop
import com.mochyy.mochymusic.radio.RadioCard
import com.mochyy.mochymusic.radio.RadioIconButton
import com.mochyy.mochymusic.radio.RadioPill
import com.mochyy.mochymusic.radio.radioOffline
import com.mochyy.mochymusic.ui.component.CatalogListAutoLoad
import com.mochyy.mochymusic.ui.component.CatalogPageResult
import com.mochyy.mochymusic.ui.component.SkeletonMark
import com.mochyy.mochymusic.ui.component.SkeletonRows
import com.mochyy.mochymusic.ui.component.pageSources
import com.mochyy.mochymusic.ui.component.sectionPagedResults
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class PodcastSearchFilterKey(
    val country: String,
    val query: String,
    val sourceIds: List<String>,
)

@Composable
internal fun PodcastDiscoverScreen(
    navController: NavController,
    viewModel: PodcastCatalogViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val locale = LocalConfiguration.current.locales[0]
    val country = locale.country.takeIf { it.length == 2 } ?: "US"
    val countryName = Locale("", country).getDisplayCountry(locale)
    val library by PodcastLibrary.library.collectAsState()
    val bottom = dnaBottomPadding()
    val listState = rememberLazyListState()

    var query by rememberSaveable { mutableStateOf("") }
    var menu by remember { mutableStateOf(false) }
    var genre by rememberSaveable { mutableStateOf(PodcastGenre.Top) }
    var importing by remember { mutableStateOf(false) }
    var pendingFollow by remember { mutableStateOf(emptySet<String>()) }

    val rss = podcastLink(query)
    val genreLabel = genre.labelRes?.let { stringResource(it) }.orEmpty()
    val hasQuery = query.isNotBlank()
    val sources = rememberSectionSources(Slot.Podcasts)

    val chartState by viewModel.chartCatalog.state.collectAsState()
    val searchState by viewModel.searchCatalog.state.collectAsState()

    LaunchedEffect(context) { PodcastLibrary.load(context) }

    LaunchedEffect(country, genre, genreLabel, sources) {
        if (hasQuery || rss != null) return@LaunchedEffect
        bindPodcastChartCatalog(
            controller = viewModel.chartCatalog,
            cachedIds = viewModel.cachedChartIds,
            country = country,
            genre = genre,
            genreLabel = genreLabel,
            sources = sources,
        )
    }

    LaunchedEffect(country, query, sources) {
        if (!hasQuery || rss != null) return@LaunchedEffect
        val trimmed = query.trim()
        val key = PodcastSearchFilterKey(country, trimmed, sources.map { it.id })
        viewModel.searchCatalog.ensureLoaded(filterKey = key, initialCursor = PodcastSearchCursor()) { cursor ->
            if (cursor.isInitial) delay(320)
            val eligible = pageSources(sources, isFirstPage = cursor.isInitial) { it.module != null }
            var nextCursor: PodcastSearchCursor? = null
            val outcome = sectionPagedResults(
                sources = eligible,
                builtin = {
                    val page = PodcastDirectory.searchPage(trimmed, country, cursor)
                    nextCursor = page.nextCursor
                    page.results
                },
                module = { provider ->
                    val args = mapOf("q" to trimmed, "country" to country)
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
            CatalogPageResult(
                items = outcome.items.distinctBy { it.feed },
                nextCursor = if (outcome.builtinError != null) cursor else nextCursor,
                partialError = outcome.builtinError,
            )
        }
    }

    val activeState = if (hasQuery) searchState else chartState
    if (rss == null) {
        CatalogListAutoLoad(
            listState = listState,
            hasMore = activeState.hasMore,
            loadingInitial = activeState.loadingInitial,
            loadingMore = activeState.loadingMore,
            error = activeState.error,
            onLoadMore = {
                if (hasQuery) viewModel.searchCatalog.loadNext() else viewModel.chartCatalog.loadNext()
            },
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
                    Toast.makeText(context, context.getString(R.string.podcast_import_result, count, links.size - count), Toast.LENGTH_LONG).show()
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

    val ranked = !hasQuery && sources.size == 1
    val feature = activeState.items.firstOrNull()?.takeIf { !hasQuery && genre == PodcastGenre.Top && ranked }
    RadioBackdrop(station = null, modifier = Modifier.fillMaxSize(), artwork = feature?.image, title = feature?.title) {
        val colors = LocalRadioColors.current
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            PodcastHeader(stringResource(R.string.podcast_discover), { navController.popBackStack() }) {
                SectionSourcesButton(Slot.Podcasts)
                Box {
                    RadioIconButton(R.drawable.more_vert, R.string.podcast_more) { menu = true }
                    DropdownMenu(menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text(stringResource(R.string.podcast_import_opml)) }, enabled = !importing, onClick = {
                            menu = false
                            importFile.launch(arrayOf("*/*"))
                        })
                        DropdownMenuItem(text = { Text(stringResource(R.string.podcast_export_opml)) }, onClick = {
                            menu = false
                            exportFile.launch("Dezzy-podcasts.opml")
                        })
                    }
                }
            }
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 16.dp, bottom = bottom + 18.dp),
            ) {
                item {
                    PodcastSearchField(query, { query = it }, stringResource(R.string.podcast_search_hint)) {
                        rss?.let(navController::openPodcast)
                    }
                    Spacer(Modifier.height(14.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(PodcastGenre.entries) { selected ->
                            val label = selected.labelRes?.let { stringResource(it) }
                                ?: stringResource(R.string.podcast_top_chip, countryName)
                            RadioPill(label, selected == genre && !hasQuery) {
                                genre = selected
                                query = ""
                            }
                        }
                    }
                }
                when {
                    rss != null -> item {
                        Spacer(Modifier.height(14.dp))
                        RadioPill(stringResource(R.string.podcast_open_feed), selected = true) { navController.openPodcast(rss) }
                    }
                    activeState.loadingInitial && activeState.items.isEmpty() -> item { PodcastState(R.string.podcast_loading) }
                    activeState.error && activeState.items.isEmpty() -> item {
                        val errRes = if (radioOffline(context)) R.string.podcast_offline else R.string.podcast_directory_error
                        PodcastState(errRes) {
                            if (hasQuery) viewModel.searchCatalog.retry() else viewModel.chartCatalog.retry()
                        }
                    }
                    activeState.items.isEmpty() -> item { PodcastState(R.string.podcast_no_results) }
                    else -> {
                        if (feature != null) item {
                            Box(Modifier.fillMaxWidth().padding(top = 16.dp).height(170.dp).clip(RoundedCornerShape(24.dp))
                                .clickable { navController.openPodcast(feature.feed) }) {
                                PodcastArtwork(feature.image, feature.title, Modifier.matchParentSize(), 24.dp)
                                Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.88f)))))
                                Column(Modifier.align(Alignment.BottomStart).padding(16.dp)) {
                                    Text(stringResource(R.string.podcast_top_week), color = Color.White.copy(alpha = 0.82f),
                                        fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    Text(feature.title, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 2)
                                }
                            }
                        }
                        if (!hasQuery) item {
                            PodcastSection(if (genre == PodcastGenre.Top) stringResource(R.string.podcast_top, countryName) else genreLabel)
                        }
                        items(activeState.items.size, key = { activeState.items[it].feed }) { index ->
                            val result = activeState.items[index]
                            val followed = podcastId(result.feed) in library.index.follows
                            Row(Modifier.fillMaxWidth().heightIn(min = 66.dp), verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                if (!hasQuery && ranked) Text((index + 1).toString(), Modifier.width(22.dp), color = colors.secondary,
                                    fontSize = 16.sp, fontWeight = FontWeight.Bold)
                                Row(Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).clickable { navController.openPodcast(result.feed) },
                                    horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                    PodcastArtwork(result.image, result.title, Modifier.size(50.dp), 12.dp)
                                    Column(Modifier.weight(1f)) {
                                        Text(result.title, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                        if (result.author.isNotBlank()) Text(result.author, color = colors.secondary, fontSize = 12.sp, maxLines = 1)
                                    }
                                }
                                if (result.feed in pendingFollow) SkeletonMark(modifier = Modifier.size(22.dp))
                                else RadioPill(stringResource(if (followed) R.string.podcast_following else R.string.podcast_follow), followed) {
                                    scope.launch {
                                        pendingFollow = pendingFollow + result.feed
                                        try {
                                            val saved = PodcastDirectory.available {
                                                val id = podcastId(result.feed)
                                                if (library.index.shows[id] != null) PodcastLibrary.follow(context, id, !followed)
                                                else {
                                                    PodcastLibrary.saveFeed(context, PodcastNetwork.feed(context, result.feed), follow = true)
                                                    PodcastWork.scheduleRefresh(context)
                                                }
                                            }
                                            if (saved.isFailure) context.podcastToast(
                                                if (radioOffline(context)) R.string.podcast_offline else R.string.podcast_feed_error,
                                            )
                                        } finally {
                                            pendingFollow = pendingFollow - result.feed
                                        }
                                    }
                                }
                            }
                        }
                        if (activeState.loadingMore) item(key = "discover_loading_more") {
                            Box(Modifier.fillMaxWidth().padding(vertical = 14.dp), contentAlignment = Alignment.Center) {
                                SkeletonRows(color = colors.text)
                            }
                        } else if (activeState.error) item(key = "discover_retry") {
                            val errRes = if (radioOffline(context)) R.string.podcast_offline else R.string.podcast_directory_error
                            PodcastState(errRes) {
                                if (hasQuery) viewModel.searchCatalog.retry() else viewModel.chartCatalog.retry()
                            }
                        }
                    }
                }
                item {
                    Column(Modifier.fillMaxWidth().padding(top = 14.dp), horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        Text(stringResource(R.string.podcast_sources), fontSize = 12.sp, color = colors.secondary)
                        if (importing) SkeletonMark(modifier = Modifier.size(22.dp))
                        else RadioPill(stringResource(R.string.podcast_import_opml)) { importFile.launch(arrayOf("*/*")) }
                    }
                }
            }
        }
    }
}

@Composable
internal fun PodcastSearchField(query: String, onChange: (String) -> Unit, hint: String, submit: () -> Unit = {}) {
    val colors = LocalRadioColors.current
    val focus = LocalFocusManager.current
    BasicTextField(
        value = query, onValueChange = onChange, singleLine = true,
        textStyle = TextStyle(color = colors.text, fontSize = 15.sp),
        cursorBrush = SolidColor(colors.text),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { focus.clearFocus(); submit() }),
        modifier = Modifier.fillMaxWidth(),
        decorationBox = { field ->
            RadioCard(Modifier.fillMaxWidth().height(50.dp), CircleShape) {
                Row(Modifier.fillMaxSize().padding(start = 16.dp, end = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(painterResource(R.drawable.search_outline), null, Modifier.size(22.dp), tint = colors.secondary)
                    Box(Modifier.weight(1f)) {
                        if (query.isEmpty()) Text(hint, color = colors.secondary, fontSize = 14.sp)
                        field()
                    }
                    if (query.isNotEmpty()) RadioIconButton(R.drawable.close, R.string.podcast_close) { onChange("") }
                }
            }
        },
    )
}
