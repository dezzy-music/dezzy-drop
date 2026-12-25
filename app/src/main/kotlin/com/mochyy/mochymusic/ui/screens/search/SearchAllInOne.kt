// SearchAllInOne.kt
// Encargo 72: one bar that searches songs, videos, podcasts, audiobooks and radio. The filters sit under the bar;
// each source runs only when its filter is on (or, in "All", a few results of each), debounced 300 ms and cancelling the last one.

package com.mochyy.mochymusic.ui.screens.search

import android.widget.Toast
import androidx.annotation.StringRes
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.audiobook.Audiobook
import com.mochyy.mochymusic.audiobook.AudiobookRepository
import com.mochyy.mochymusic.audiobook.ArchiveLanguage
import com.mochyy.mochymusic.constants.AppFace
import com.mochyy.mochymusic.constants.AppFaceKey
import com.mochyy.mochymusic.constants.PreferredRadioCountriesKey
import com.mochyy.mochymusic.constants.PreferredRadioCountryKey
import com.mochyy.mochymusic.module.catalog.AlbumItem
import com.mochyy.mochymusic.module.catalog.ArtistItem
import com.mochyy.mochymusic.module.catalog.CatalogItem
import com.mochyy.mochymusic.module.catalog.PlaylistItem
import com.mochyy.mochymusic.module.catalog.SongItem
import com.mochyy.mochymusic.modules.graph.Slot
import com.mochyy.mochymusic.modules.web.SectionSource
import com.mochyy.mochymusic.modules.web.rememberSectionSources
import com.mochyy.mochymusic.podcast.PodcastDirectory
import com.mochyy.mochymusic.podcast.PodcastResult
import com.mochyy.mochymusic.podcast.PodcastSearchCursor
import com.mochyy.mochymusic.podcast.openPodcast
import com.mochyy.mochymusic.radio.RadioBrowser
import com.mochyy.mochymusic.radio.RadioCatalogCursor
import com.mochyy.mochymusic.radio.RadioStation
import com.mochyy.mochymusic.radio.playRadioStation
import com.mochyy.mochymusic.ui.screens.Screens
import com.mochyy.mochymusic.ui.screens.audiobook.BookLauncher
import com.mochyy.mochymusic.ui.screens.audiobook.openBook
import com.mochyy.mochymusic.ui.screens.video.VideoLaunchBridge
import com.mochyy.mochymusic.ui.theme.AppThemeState
import com.mochyy.mochymusic.ui.theme.CircleShape
import com.mochyy.mochymusic.ui.theme.RoundedCornerShape
import com.mochyy.mochymusic.utils.makeTimeString
import com.mochyy.mochymusic.utils.rememberEnumPreference
import com.mochyy.mochymusic.utils.rememberPreference
import com.mochyy.mochymusic.video.data.model.Video
import com.mochyy.mochymusic.video.data.repository.YouTubeRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject

/** What the filters under the bar choose. Movies has no search the app can call (the movies section is a separate CloudStream screen), so it has no chip. */
internal enum class SearchKind(@StringRes val label: Int) {
    All(R.string.usearch_kind_all),
    Songs(R.string.usearch_kind_songs),
    Videos(R.string.usearch_kind_videos),
    Podcasts(R.string.usearch_kind_podcasts),
    Books(R.string.usearch_kind_books),
    Radio(R.string.usearch_kind_radio),
}

internal data class UState(
    val videos: List<Video> = emptyList(),
    val podcasts: List<PodcastResult> = emptyList(),
    val books: List<Audiobook> = emptyList(),
    val stations: List<RadioStation> = emptyList(),
    val loading: Boolean = false,
    val failed: Boolean = false,
) {
    val hasResults: Boolean get() = videos.isNotEmpty() || podcasts.isNotEmpty() || books.isNotEmpty() || stations.isNotEmpty()
}

private data class USearchRequest(
    val query: String,
    val kind: SearchKind,
    val radioCountry: String,
    val sources: List<SectionSource>,
)

@OptIn(FlowPreview::class)
@HiltViewModel
class UniversalSearchViewModel @Inject constructor(
    private val youtube: YouTubeRepository,
    private val books: AudiobookRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(UState())
    internal val state: StateFlow<UState> = _state.asStateFlow()
    internal val bookRepository: AudiobookRepository get() = books
    private val request = MutableStateFlow<USearchRequest?>(null)

    init {
        viewModelScope.launch {
            request.filterNotNull().debounce(300).collectLatest { run(it) }
        }
    }

    internal fun search(query: String, kind: SearchKind, radioCountry: String, sources: List<SectionSource>) {
        request.value = USearchRequest(query, kind, radioCountry, sources)
    }

    private suspend fun <T> attempt(block: suspend () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    private suspend fun run(r: USearchRequest) {
        val q = r.query.trim()
        val kind = r.kind
        // songs have their own results in the page; blank text only means something for radio ("best on radio")
        if (kind == SearchKind.Songs || (q.isBlank() && kind != SearchKind.Radio)) {
            _state.value = UState()
            return
        }
        val few = if (kind == SearchKind.All) 2 else 30
        val region = Locale.getDefault().country.ifBlank { "US" }
        val asked = AtomicInteger(0)
        val failed = AtomicInteger(0)
        _state.value = UState(loading = true)
        coroutineScope {
            if (kind == SearchKind.All || kind == SearchKind.Videos) {
                asked.incrementAndGet()
                launch {
                    // the same search the Videos tab uses (YouTubeRepository.searchVideos, the Flow side)
                    val rows = attempt { youtube.searchVideos(q).first.filter { !it.isShort }.take(few) }
                    if (rows == null) failed.incrementAndGet() else _state.update { it.copy(videos = rows) }
                }
            }
            if (kind == SearchKind.All || kind == SearchKind.Podcasts) {
                asked.incrementAndGet()
                launch {
                    val rows = attempt { PodcastDirectory.searchPage(q, region, PodcastSearchCursor()).results.take(few) }
                    if (rows == null) failed.incrementAndGet() else _state.update { it.copy(podcasts = rows) }
                }
            }
            if (kind == SearchKind.All || kind == SearchKind.Books) {
                asked.incrementAndGet()
                launch {
                    val rows = attempt {
                        books.search(q, ArchiveLanguage.All, null, false, 1, r.sources).books.take(few)
                    }
                    if (rows == null) failed.incrementAndGet() else _state.update { it.copy(books = rows) }
                }
            }
            if (kind == SearchKind.All || kind == SearchKind.Radio) {
                asked.incrementAndGet()
                launch {
                    // RadioBrowser already orders by clickcount, so a blank text is "the most listened" of that country
                    val country = if (kind == SearchKind.Radio) r.radioCountry else null
                    val rows = attempt {
                        RadioBrowser.stationsPage(country, q, null, null, RadioCatalogCursor()).stations.take(if (q.isBlank()) 20 else few)
                    }
                    if (rows == null) failed.incrementAndGet() else _state.update { it.copy(stations = rows) }
                }
            }
        }
        _state.update { it.copy(loading = false, failed = asked.get() > 0 && failed.get() == asked.get()) }
    }
}

/** the countries the person prefers for radio, the first being the default (their phone's region, then the usual ones) */
internal class RadioCountryPref(val list: List<String>, val selected: String, val select: (String) -> Unit)

@Composable
internal fun rememberRadioCountryPref(): RadioCountryPref {
    val locale = LocalConfiguration.current.locales[0]
    val savedList by rememberPreference(PreferredRadioCountriesKey, "")
    var saved by rememberPreference(PreferredRadioCountryKey, "")
    val list = remember(savedList, locale) {
        savedList.split(',').map { it.trim().uppercase(Locale.ROOT) }.filter { it.length == 2 }.distinct().ifEmpty {
            val region = locale.country.uppercase(Locale.ROOT).ifBlank { if (locale.language == "es") "MX" else "US" }
            (listOf(region) + listOf("MX", "US", "IN", "ES", "AR")).distinct()
        }
    }
    val selected = saved.takeIf { it in list } ?: list.first()
    return RadioCountryPref(list, selected) { saved = it }
}

@Composable
internal fun rememberIsFirma(): Boolean {
    val face by rememberEnumPreference(AppFaceKey, AppFace.DEZZY)
    return face == AppFace.FIRMA
}

/** plays a station and then opens Radio on it; on the view model's scope so leaving this page doesn't cancel it */
internal fun tuneRadioStation(
    context: android.content.Context,
    scope: kotlinx.coroutines.CoroutineScope,
    connection: com.mochyy.mochymusic.playback.PlayerConnection?,
    station: RadioStation,
    navController: NavController,
) {
    val player = connection ?: return
    scope.launch {
        try {
            playRadioStation(player, station, RadioBrowser.stream(station))
            navController.navigate("radio") { launchSingleTop = true }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            Toast.makeText(context, R.string.usearch_station_failed, Toast.LENGTH_SHORT).show()
        }
    }
}

/** everything the page needs from the all-in-one search: the filter, the results and what a tap does */
internal class UniversalSearchUi(
    val kind: SearchKind,
    val onKind: (SearchKind) -> Unit,
    val state: UState,
    val radio: RadioCountryPref,
    val openVideo: (Video) -> Unit,
    val openPodcast: (PodcastResult) -> Unit,
    val openBook: (Audiobook) -> Unit,
    val tune: (RadioStation) -> Unit,
)

@Composable
internal fun rememberUniversalSearch(navController: NavController, query: String, active: Boolean): UniversalSearchUi {
    val vm: UniversalSearchViewModel = hiltViewModel()
    val state by vm.state.collectAsState()
    val context = LocalContext.current
    val player = LocalPlayerConnection.current
    val sheet = com.mochyy.mochymusic.ui.component.LocalPlayerBottomSheetState.current
    val sources = rememberSectionSources(Slot.Audiobooks)
    var kind by rememberSaveable { mutableStateOf(SearchKind.All) }
    val radio = rememberRadioCountryPref()

    LaunchedEffect(query, kind, radio.selected, sources, active) {
        if (active) vm.search(query, kind, radio.selected, sources)
    }

    val launcher = remember(context, vm, player, sheet) {
        BookLauncher(context, vm.bookRepository, player, vm.viewModelScope, sheet)
    }
    return UniversalSearchUi(
        kind = kind,
        onKind = { kind = it },
        state = state,
        radio = radio,
        openVideo = { video ->
            VideoLaunchBridge.requestPlay(video.id)
            navController.navigate(Screens.Videos.route)
        },
        openPodcast = { navController.openPodcast(it.feed) },
        // the book starts playing and its page in Books opens, without the player covering it
        openBook = { book ->
            launcher.play(book, expand = false)
            navController.openBook(book)
        },
        tune = { station -> tuneRadioStation(context, vm.viewModelScope, player, station, navController) },
    )
}

// ---------- the filters ----------

/** the filter chips under the bar; the radio filter adds its country chips below */
internal fun LazyListScope.universalFilterItems(ui: UniversalSearchUi) {
    item(key = "usearch_kinds") {
        val labels = SearchKind.entries.map { stringResource(it.label) }
        SearchCategoryRow(
            categories = labels,
            selectedIndex = ui.kind.ordinal,
            onSelect = { ui.onKind(SearchKind.entries[it]) },
            modifier = Modifier.padding(bottom = 10.dp),
        )
    }
    if (ui.kind == SearchKind.Radio) {
        item(key = "usearch_countries") {
            val locale = LocalConfiguration.current.locales[0]
            Column(Modifier.padding(bottom = 6.dp)) {
                Text(
                    text = stringResource(R.string.usearch_radio_countries),
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                    color = SearchColors.Secondary,
                    modifier = Modifier.padding(horizontal = SearchHorizontalPadding, vertical = 4.dp),
                )
                SearchCategoryRow(
                    categories = ui.radio.list.map { code -> "$code  ${Locale("", code).getDisplayCountry(locale)}" },
                    selectedIndex = ui.radio.list.indexOf(ui.radio.selected),
                    onSelect = { ui.radio.select(ui.radio.list[it]) },
                )
            }
        }
    }
}

// ---------- the results ----------

/** the results of the filters other than Songs; in "All" a few of each, with its own header */
internal fun LazyListScope.universalResultItems(ui: UniversalSearchUi, query: String, songsHaveResults: Boolean) {
    val s = ui.state
    val all = ui.kind == SearchKind.All
    val blankRadio = query.isBlank() && ui.kind == SearchKind.Radio
    if (all && query.isBlank()) return

    if (ui.kind == SearchKind.Videos || all) {
        if (s.videos.isNotEmpty()) {
            if (all) item(key = "u_videos_h") { SearchSectionHeader(title = stringResource(R.string.usearch_kind_videos), large = false, ruleAbove = false) }
            items(if (all) s.videos.take(1) else s.videos, key = { "u_video_${it.id}" }) { video ->
                VideoResultCard(video) { ui.openVideo(video) }
            }
        }
    }
    if (ui.kind == SearchKind.Podcasts || all) {
        if (s.podcasts.isNotEmpty()) {
            if (all) item(key = "u_pod_h") { SearchSectionHeader(title = stringResource(R.string.usearch_kind_podcasts), large = false, ruleAbove = false) }
            items(s.podcasts, key = { "u_pod_${it.feed}" }) { podcast -> PodcastResultRow(podcast) { ui.openPodcast(podcast) } }
        }
    }
    if (ui.kind == SearchKind.Books || all) {
        if (s.books.isNotEmpty()) {
            if (all) item(key = "u_books_h") { SearchSectionHeader(title = stringResource(R.string.usearch_kind_books), large = false, ruleAbove = false) }
            else item(key = "u_books_sub") {
                Text(
                    text = stringResource(R.string.usearch_books_sub),
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                    color = SearchColors.Secondary,
                    modifier = Modifier.padding(horizontal = SearchHorizontalPadding, vertical = 4.dp),
                )
            }
            val rows = s.books.chunked(3)
            items(rows.size, key = { "u_books_row_$it" }) { index ->
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = SearchHorizontalPadding, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    rows[index].forEach { book -> Box(Modifier.weight(1f)) { BookCover(book) { ui.openBook(book) } } }
                    repeat(3 - rows[index].size) { Box(Modifier.weight(1f)) }
                }
            }
        }
    }
    if (ui.kind == SearchKind.Radio || all) {
        if (s.stations.isNotEmpty()) {
            if (all) {
                item(key = "u_radio_h") { SearchSectionHeader(title = stringResource(R.string.usearch_kind_radio), large = false, ruleAbove = false) }
            } else if (blankRadio) {
                item(key = "u_radio_best") {
                    val locale = LocalConfiguration.current.locales[0]
                    val countryName = Locale("", ui.radio.selected).getDisplayCountry(locale)
                    Column(Modifier.padding(horizontal = SearchHorizontalPadding).padding(top = 6.dp, bottom = 8.dp)) {
                        Text(
                            text = stringResource(R.string.usearch_radio_best),
                            style = MaterialTheme.typography.titleLarge.copy(fontSize = 22.sp, fontWeight = FontWeight.Normal),
                            color = SearchColors.Primary,
                        )
                        Text(
                            text = stringResource(R.string.usearch_radio_best_in, countryName),
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                            color = SearchColors.Secondary,
                        )
                    }
                }
            }
            val shown = if (all) s.stations.take(2) else s.stations
            items(shown.size, key = { "u_station_${shown[it].id}" }) { index ->
                StationResultRow(shown[index], rank = if (blankRadio) index + 1 else null) { ui.tune(shown[index]) }
            }
        }
    }

    val anyResult = s.hasResults
    // "All" and "Songs" show their own waiting and empty state in the songs block
    if (!anyResult && ui.kind != SearchKind.All && ui.kind != SearchKind.Songs) {
        item(key = "u_state") {
            Box(Modifier.fillMaxWidth().height(160.dp), contentAlignment = Alignment.Center) {
                when {
                    s.loading -> SearchLoadingDots()
                    s.failed -> Text(stringResource(R.string.usearch_error), color = SearchColors.Secondary, fontSize = 13.sp)
                    else -> Text(stringResource(R.string.usearch_empty), color = SearchColors.Secondary, fontSize = 13.sp)
                }
            }
        }
    }
}

// ---------- the pieces ----------

private fun compactNumber(n: Long): String =
    android.icu.text.CompactDecimalFormat.getInstance(
        Locale.getDefault(), android.icu.text.CompactDecimalFormat.CompactStyle.SHORT,
    ).format(n)

/** a video as YouTube / Flow show it: big 16:9 thumbnail with its length, then the channel's avatar, title and numbers */
@Composable
private fun VideoResultCard(video: Video, onClick: () -> Unit) {
    val views = video.viewCount.takeIf { it > 0 }?.let { stringResource(R.string.usearch_views, compactNumber(it)) }
    val meta = listOfNotNull(video.channelName.takeIf { it.isNotBlank() }, views, video.uploadDate.takeIf { it.isNotBlank() })
        .joinToString(" \u00b7 ")
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = SearchHorizontalPadding, vertical = 8.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(16.dp))
                .background(SearchColors.TileHigh),
        ) {
            AsyncImage(
                model = video.thumbnailUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f),
            )
            if (video.duration > 0) {
                Text(
                    text = makeTimeString(video.duration * 1000L),
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(8.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color.Black.copy(alpha = 0.75f))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.Top) {
            Box(Modifier.size(36.dp).clip(CircleShape).background(SearchColors.TileHigh)) {
                if (video.channelThumbnailUrl.isNotBlank()) {
                    AsyncImage(
                        model = video.channelThumbnailUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(36.dp),
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = video.title,
                    style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp, fontWeight = FontWeight.Medium),
                    color = SearchColors.Primary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (meta.isNotBlank()) {
                    Text(
                        text = meta,
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                        color = SearchColors.Secondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun PodcastResultRow(podcast: PodcastResult, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = SearchHorizontalPadding, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(72.dp).clip(RoundedCornerShape(16.dp)).background(SearchColors.TileHigh)) {
            if (!podcast.image.isNullOrBlank()) {
                AsyncImage(
                    model = podcast.image,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(72.dp),
                )
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = podcast.title,
                style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp, fontWeight = FontWeight.Medium),
                color = SearchColors.Primary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (podcast.author.isNotBlank()) {
                Text(
                    text = podcast.author,
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                    color = SearchColors.Secondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun BookCover(book: Audiobook, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick)) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(RoundedCornerShape(12.dp))
                .background(SearchColors.TileHigh),
        ) {
            if (!book.coverUrl.isNullOrBlank()) {
                AsyncImage(
                    model = book.coverUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxWidth().aspectRatio(2f / 3f),
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = book.title,
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp, fontWeight = FontWeight.Medium),
            color = SearchColors.Primary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        val sub = listOfNotNull(
            book.author.takeIf { it.isNotBlank() },
            book.totalDurationMs.takeIf { it > 0 }?.let { makeTimeString(it) },
        ).joinToString(" \u00b7 ")
        if (sub.isNotBlank()) {
            Text(
                text = sub,
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                color = SearchColors.Secondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** a live station: its logo, name, where it is, and how many plays it got today when RadioBrowser says so */
@Composable
private fun StationResultRow(station: RadioStation, rank: Int?, onClick: () -> Unit) {
    val dot = rememberInfiniteTransition(label = "liveDot").animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Reverse),
        label = "liveDotAlpha",
    )
    val accent = AppThemeState.palette.pillActiveBg
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = SearchHorizontalPadding, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (rank != null) {
            Text(
                text = rank.toString(),
                fontSize = 22.sp,
                color = SearchColors.Secondary,
                modifier = Modifier.width(30.dp),
            )
        }
        Box(
            Modifier.size(56.dp).clip(RoundedCornerShape(14.dp)).background(SearchColors.TileHigh),
            contentAlignment = Alignment.Center,
        ) {
            val logo = station.logo
            if (logo != null) {
                AsyncImage(model = logo, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.size(56.dp))
            } else {
                Icon(painterResource(R.drawable.radio), null, tint = SearchColors.Secondary, modifier = Modifier.size(24.dp))
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = station.name,
                style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp, fontWeight = FontWeight.Medium),
                color = SearchColors.Primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val sub = listOf(station.genres.firstOrNull().orEmpty(), station.location).filter { it.isNotBlank() }.joinToString(" \u00b7 ")
            if (sub.isNotBlank()) {
                Text(
                    text = sub,
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                    color = SearchColors.Secondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(6.dp).graphicsLayer { alpha = dot.value }.clip(CircleShape).background(accent))
                Spacer(Modifier.width(6.dp))
                val plays = station.clicks.takeIf { it > 0 }?.let { " \u00b7 " + stringResource(R.string.usearch_plays_today, compactNumber(it.toLong())) }.orEmpty()
                Text(
                    text = stringResource(R.string.usearch_live) + plays,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = accent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.width(10.dp))
        Box(
            Modifier.size(44.dp).clip(CircleShape).background(accent),
            contentAlignment = Alignment.Center,
        ) {
            Icon(painterResource(R.drawable.play), null, tint = AppThemeState.palette.pillActiveText, modifier = Modifier.size(20.dp))
        }
    }
}

/** the best match of "All": a big tinted card with the cover, who it is, and a play button */
@Composable
internal fun BestResultCard(item: CatalogItem, isFirma: Boolean, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val container = if (isFirma) scheme.primaryContainer else SearchColors.Tile
    val onContainer = if (isFirma) scheme.onPrimaryContainer else SearchColors.Primary
    val button = if (isFirma) scheme.primary else AppThemeState.palette.pillActiveBg
    val onButton = if (isFirma) scheme.onPrimary else AppThemeState.palette.pillActiveText
    val subtitle = when (item) {
        is SongItem -> item.artists.joinToString { it.name }
        is AlbumItem -> item.artists?.joinToString { it.name }.orEmpty()
        is ArtistItem -> ""
        is PlaylistItem -> item.author?.name.orEmpty()
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = SearchHorizontalPadding, vertical = 6.dp)
            .clip(RoundedCornerShape(28.dp))
            .background(container)
            .clickable(onClick = onClick)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SearchArtwork(url = item.thumbnail, size = 84.dp, circle = item is ArtistItem, corner = 18.dp)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.usearch_best_result),
                fontSize = 12.sp,
                color = onContainer.copy(alpha = 0.7f),
            )
            Text(
                text = item.title,
                style = MaterialTheme.typography.titleLarge.copy(fontSize = 22.sp, fontWeight = FontWeight.Normal),
                color = onContainer,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle.isNotBlank()) {
                Text(
                    text = subtitle,
                    fontSize = 12.sp,
                    color = onContainer.copy(alpha = 0.7f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Box(Modifier.size(52.dp).clip(CircleShape).background(button), contentAlignment = Alignment.Center) {
            Icon(painterResource(R.drawable.play), null, tint = onButton, modifier = Modifier.size(24.dp))
        }
    }
}
