package com.mochyy.mochymusic.podcast

import com.mochyy.mochymusic.modules.graph.Slot
import com.mochyy.mochymusic.modules.web.SectionSourcesButton
import com.mochyy.mochymusic.modules.web.readSectionPodcasts
import com.mochyy.mochymusic.modules.web.rememberSectionSources
import com.mochyy.mochymusic.modules.web.sectionResults

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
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
import androidx.navigation.NavController
import com.mochyy.mochymusic.LocalAppBarHeight
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.radio.LocalRadioColors
import com.mochyy.mochymusic.radio.RadioBackdrop
import com.mochyy.mochymusic.radio.RadioCard
import com.mochyy.mochymusic.radio.RadioIconButton
import com.mochyy.mochymusic.radio.RadioPill
import com.mochyy.mochymusic.radio.radioOffline
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.Locale

private enum class PodcastGenre(val genre: Int?, val label: Int?) {
    Top(null, null), Comedy(1303, R.string.podcast_comedy), News(1489, R.string.podcast_news),
    Stories(1483, R.string.podcast_stories), Science(1533, R.string.podcast_science), Sports(1545, R.string.podcast_sports),
}

@Composable
internal fun PodcastDiscoverScreen(navController: NavController) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val locale = LocalConfiguration.current.locales[0]
    val country = locale.country.takeIf { it.length == 2 } ?: "US"
    val countryName = Locale("", country).getDisplayCountry(locale)
    val library by PodcastLibrary.library.collectAsState()
    val bottom = LocalAppBarHeight.current
    var query by rememberSaveable { mutableStateOf("") }
    var menu by remember { mutableStateOf(false) }
    var genre by rememberSaveable { mutableStateOf(PodcastGenre.Top) }
    var retry by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    var importing by remember { mutableStateOf(false) }
    var pendingFollow by remember { mutableStateOf(emptySet<String>()) }
    var error by remember { mutableIntStateOf(0) }
    var ranked by remember { mutableStateOf(false) }
    var results by remember { mutableStateOf(emptyList<PodcastResult>()) }
    val rss = podcastLink(query)
    val genreLabel = genre.label?.let { stringResource(it) }.orEmpty()
    val hasQuery = query.isNotBlank()

    val sources = rememberSectionSources(Slot.Podcasts)
    LaunchedEffect(context) { PodcastLibrary.load(context) }
    LaunchedEffect(country, query, genre, retry, sources) {
        error = 0
        ranked = false
        results = emptyList()
        loading = rss == null
        if (rss != null) return@LaunchedEffect
        if (hasQuery) delay(320)
        val found = PodcastDirectory.available {
            sectionResults(sources, {
                when {
                    hasQuery -> PodcastDirectory.search(query.trim(), country)
                    genre.genre == null -> PodcastDirectory.top(country).also { ranked = sources.size == 1 }
                    else -> {
                        val chart = PodcastDirectory.available { PodcastDirectory.top(country, genre.genre) }.getOrNull().orEmpty()
                        if (chart.isNotEmpty()) chart.also { ranked = sources.size == 1 } else PodcastDirectory.search(genreLabel, country)
                    }
                }
            }) { provider ->
                val args = mapOf("q" to query.trim().ifBlank { genreLabel }, "country" to country)
                readSectionPodcasts(provider.section("podcasts", "search", args) ?: return@sectionResults emptyList())
                    .map { PodcastResult(it.title, it.author.ifBlank { provider.info.name },
                        com.mochyy.mochymusic.modules.web.sectionArtwork(it.image), it.feed) }
            }.distinctBy { it.feed }
        }
        results = found.getOrElse {
            error = if (radioOffline(context)) R.string.podcast_offline else R.string.podcast_directory_error
            emptyList()
        }
        loading = false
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
                            else PodcastLibrary.saveFeed(context, PodcastNetwork.feed(link), follow = true)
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

    val feature = results.firstOrNull()?.takeIf { !hasQuery && genre == PodcastGenre.Top && ranked }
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
            LazyColumn(Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 16.dp, bottom = bottom + 18.dp),
            ) {
                item {
                    PodcastSearchField(query, { query = it }, stringResource(R.string.podcast_search_hint)) {
                        rss?.let(navController::openPodcast)
                    }
                    Spacer(Modifier.height(14.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(PodcastGenre.entries) { selected ->
                            val label = selected.label?.let { stringResource(it) }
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
                    loading -> item { PodcastState(R.string.podcast_loading) }
                    error != 0 -> item { PodcastState(error) { retry++ } }
                    results.isEmpty() -> item { PodcastState(R.string.podcast_no_results) }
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
                        items(results.size, key = { results[it].feed }) { index ->
                            val result = results[index]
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
                                if (result.feed in pendingFollow) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                                else RadioPill(stringResource(if (followed) R.string.podcast_following else R.string.podcast_follow), followed) {
                                    scope.launch {
                                        pendingFollow = pendingFollow + result.feed
                                        try {
                                            val saved = PodcastDirectory.available {
                                                val id = podcastId(result.feed)
                                                if (library.index.shows[id] != null) PodcastLibrary.follow(context, id, !followed)
                                                else {
                                                    PodcastLibrary.saveFeed(context, PodcastNetwork.feed(result.feed), follow = true)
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
                    }
                }
                item {
                    Column(Modifier.fillMaxWidth().padding(top = 14.dp), horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        Text(stringResource(R.string.podcast_sources), fontSize = 12.sp, color = colors.secondary)
                        if (importing) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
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
