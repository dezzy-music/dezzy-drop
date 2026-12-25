// SearchExtras.kt
// More of the Search page with nothing typed, in both faces: Listen again, Your artists and Because you listen to X
// (from this phone's own history; it also feeds the For you cards), then the podcast chart and the most downloaded audiobooks.

package com.mochyy.mochymusic.ui.screens.search

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.audiobook.ArchiveLanguage
import com.mochyy.mochymusic.audiobook.Audiobook
import com.mochyy.mochymusic.audiobook.AudiobookRepository
import com.mochyy.mochymusic.audiobook.isAudiobookMediaId
import com.mochyy.mochymusic.backend.CatalogBackend
import com.mochyy.mochymusic.constants.HideExplicitKey
import com.mochyy.mochymusic.constants.HideVideoSongsKey
import com.mochyy.mochymusic.db.MusicDatabase
import com.mochyy.mochymusic.db.entities.Artist
import com.mochyy.mochymusic.db.entities.Song
import com.mochyy.mochymusic.extensions.toMediaItem
import com.mochyy.mochymusic.models.toMediaMetadata
import com.mochyy.mochymusic.module.catalog.SongItem
import com.mochyy.mochymusic.module.catalog.WatchEndpoint
import com.mochyy.mochymusic.module.catalog.filterExplicit
import com.mochyy.mochymusic.module.catalog.filterVideoSongs
import com.mochyy.mochymusic.modules.graph.Slot
import com.mochyy.mochymusic.modules.web.SectionSource
import com.mochyy.mochymusic.modules.web.rememberSectionSources
import com.mochyy.mochymusic.playback.queues.ListQueue
import com.mochyy.mochymusic.playback.queues.YouTubeQueue
import com.mochyy.mochymusic.podcast.PodcastDirectory
import com.mochyy.mochymusic.podcast.PodcastResult
import com.mochyy.mochymusic.podcast.isPodcastMediaId
import com.mochyy.mochymusic.podcast.openPodcast
import com.mochyy.mochymusic.radio.isRadioMediaId
import com.mochyy.mochymusic.ui.screens.audiobook.openBook
import com.mochyy.mochymusic.ui.theme.CircleShape
import com.mochyy.mochymusic.ui.theme.RoundedCornerShape
import com.mochyy.mochymusic.ui.utils.resize
import com.mochyy.mochymusic.utils.NotRecommended
import com.mochyy.mochymusic.utils.OfflineMode
import com.mochyy.mochymusic.utils.dataStore
import com.mochyy.mochymusic.utils.get
import com.mochyy.mochymusic.utils.withoutAi
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private const val PodcastRows = 3

@HiltViewModel
class SearchExtrasViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val books: AudiobookRepository,
    database: MusicDatabase,
) : ViewModel() {
    /** the last songs played on this phone, without the podcasts, books and stations that share the history */
    internal val recentSongs: StateFlow<List<Song>> = database.recentlyPlayedSongs(40)
        .map { songs ->
            songs.filterNot { it.id.isPodcastMediaId() || it.id.isRadioMediaId() || isAudiobookMediaId(it.id) }.distinctBy { it.id }.take(15)
        }
        .flowOn(Dispatchers.IO)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** what the person used to play a lot and hasn't lately */
    internal val forgotten: StateFlow<List<Song>> = database.forgottenFavorites()
        .map { songs ->
            songs.filterNot { it.id.isPodcastMediaId() || it.id.isRadioMediaId() || isAudiobookMediaId(it.id) }.distinctBy { it.id }.take(50)
        }
        .flowOn(Dispatchers.IO)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** the songs of the playlists opened under Moods, by playlist id */
    private val _moodSongs = MutableStateFlow<Map<String, List<SongItem>>>(emptyMap())
    internal val moodSongs: StateFlow<Map<String, List<SongItem>>> = _moodSongs.asStateFlow()
    private var moodJob: Job? = null

    /** a top artist's name and songs like the one the person plays most of theirs */
    private val _because = MutableStateFlow<Pair<String, List<SongItem>>?>(null)
    internal val because: StateFlow<Pair<String, List<SongItem>>?> = _because.asStateFlow()

    private val _podcasts = MutableStateFlow<List<PodcastResult>>(emptyList())
    internal val podcasts: StateFlow<List<PodcastResult>> = _podcasts.asStateFlow()

    private val _books = MutableStateFlow<List<Audiobook>>(emptyList())
    internal val popularBooks: StateFlow<List<Audiobook>> = _books.asStateFlow()

    private var becauseJob: Job? = null
    private var podcastJob: Job? = null
    private var podcastCountry: String? = null
    private var booksJob: Job? = null
    private var booksKey: Pair<ArchiveLanguage, List<String>>? = null

    // each one loads once; a failed load leaves its section out and is tried again the next time the page opens

    internal fun loadBecause(tops: List<Pair<Artist, Song>>) {
        if (_because.value != null || becauseJob?.isActive == true || OfflineMode.isOn) return
        becauseJob = viewModelScope.launch(Dispatchers.IO) {
            for ((artist, song) in tops.filterNot { it.second.id.startsWith("LOCAL_") }.take(3)) {
                val endpoint = CatalogBackend.next(WatchEndpoint(videoId = song.id)).getOrNull()?.relatedEndpoint ?: continue
                val songs = CatalogBackend.related(endpoint).getOrNull()?.songs.orEmpty().allowed().take(12)
                if (songs.isNotEmpty()) {
                    _because.value = artist.artist.name to songs
                    return@launch
                }
            }
        }
    }

    /** without what the person chose not to see */
    private suspend fun List<SongItem>.allowed(): List<SongItem> {
        val hidden = NotRecommended.songs
        return distinctBy { it.id }
            .filterExplicit(context.dataStore.get(HideExplicitKey, false))
            .filterVideoSongs(context.dataStore.get(HideVideoSongsKey, false))
            .withoutAi()
            .filterNot { it.id in hidden }
    }

    internal fun loadMoodSongs(playlistId: String) {
        if (playlistId in _moodSongs.value || OfflineMode.isOn) return
        moodJob?.cancel()
        moodJob = viewModelScope.launch(Dispatchers.IO) {
            val songs = CatalogBackend.playlist(playlistId).getOrNull()?.songs.orEmpty().allowed()
            if (songs.isNotEmpty()) _moodSongs.update { it + (playlistId to songs) }
        }
    }

    internal fun loadPodcasts(country: String) {
        if (OfflineMode.isOn) return
        if (podcastCountry == country && (_podcasts.value.isNotEmpty() || podcastJob?.isActive == true)) return
        podcastCountry = country
        podcastJob?.cancel()
        podcastJob = viewModelScope.launch(Dispatchers.IO) {
            PodcastDirectory.available {
                PodcastDirectory.resolveChartBatch(PodcastDirectory.topIds(country), 0, country, PodcastRows * 5).first
            }.onSuccess { found -> _podcasts.value = found.distinctBy { it.feed } }
        }
    }

    internal fun loadBooks(language: ArchiveLanguage, sources: List<SectionSource>) {
        if (OfflineMode.isOn) return
        val key = language to sources.map { it.id }
        if (booksKey == key && (_books.value.isNotEmpty() || booksJob?.isActive == true)) return
        booksKey = key
        booksJob?.cancel()
        booksJob = viewModelScope.launch(Dispatchers.IO) {
            PodcastDirectory.available {
                books.search("", language, null, alphabetical = false, page = 1, sources = sources).books
            }.onSuccess { found -> _books.value = found.filter { !it.coverUrl.isNullOrBlank() }.distinctBy { it.id }.take(15) }
        }
    }
}

/** what the extra sections show and what their cards do */
internal class SearchExtras(
    val navController: NavController,
    val firma: Boolean,
    val recent: List<Song>,
    val artists: List<Artist>,
    /** the most played artists with their most played song */
    val tops: List<Pair<Artist, Song>>,
    val forgotten: List<Song>,
    /** songs like the ones the person plays, without the ones just played */
    val discover: List<SongItem>,
    val moodSongs: Map<String, List<SongItem>>,
    val loadMoodSongs: (String) -> Unit,
    val because: Pair<String, List<SongItem>>?,
    val podcasts: List<PodcastResult>,
    val books: List<Audiobook>,
    val playRecent: (Int) -> Unit,
    val playSimilar: (SongItem) -> Unit,
    val playRadio: (Song) -> Unit,
    val playForgotten: () -> Unit,
    val playDiscover: () -> Unit,
    val playSongs: (String, List<SongItem>, Int) -> Unit,
)

@Composable
internal fun rememberSearchExtras(
    navController: NavController,
    firma: Boolean,
    tops: List<Pair<Artist, Song>>,
    vm: SearchExtrasViewModel = hiltViewModel(),
): SearchExtras {
    val recent by vm.recentSongs.collectAsState()
    val because by vm.because.collectAsState()
    val forgotten by vm.forgotten.collectAsState()
    val moodSongs by vm.moodSongs.collectAsState()
    val podcasts by vm.podcasts.collectAsState()
    val books by vm.popularBooks.collectAsState()
    val catalogAvailable by CatalogBackend.isAvailable.collectAsState()
    val player = LocalPlayerConnection.current
    val listenAgain = stringResource(R.string.usearch_listen_again)
    val forgottenTitle = stringResource(R.string.usearch_card_forgotten)
    val discoverTitle = stringResource(R.string.usearch_card_discover)
    val discover = remember(because, recent) {
        val heard = recent.mapTo(HashSet()) { it.id }
        because?.second.orEmpty().filterNot { it.id in heard }
    }
    val playSongs: (String, List<SongItem>, Int) -> Unit = { title, songs, index ->
        player?.playQueue(ListQueue(title = title, items = songs.map { it.toMediaItem() }, startIndex = index))
    }

    val locale = LocalConfiguration.current.locales[0]
    val country = locale.country.takeIf { it.length == 2 } ?: "US"
    // the same choice the audiobook page makes
    val language = if (locale.language.lowercase(Locale.ROOT) == "en") ArchiveLanguage.English else ArchiveLanguage.Spanish
    // the chart is the built-in source's: paused by the person in the source list, it doesn't show
    val podcastsOn = rememberSectionSources(Slot.Podcasts).any { it.module == null }
    val bookSources = rememberSectionSources(Slot.Audiobooks)

    LaunchedEffect(tops, catalogAvailable) { if (catalogAvailable && tops.isNotEmpty()) vm.loadBecause(tops) }
    LaunchedEffect(country, podcastsOn) { if (podcastsOn) vm.loadPodcasts(country) }
    LaunchedEffect(language, bookSources) { if (bookSources.isNotEmpty()) vm.loadBooks(language, bookSources) }

    return SearchExtras(
        navController = navController,
        firma = firma,
        recent = recent,
        artists = tops.map { it.first },
        tops = tops,
        forgotten = forgotten,
        discover = discover,
        moodSongs = moodSongs,
        loadMoodSongs = vm::loadMoodSongs,
        because = because,
        podcasts = if (podcastsOn) podcasts else emptyList(),
        books = if (bookSources.isNotEmpty()) books else emptyList(),
        playRecent = { index ->
            player?.playQueue(ListQueue(title = listenAgain, items = recent.map { it.toMediaItem() }, startIndex = index))
        },
        playSimilar = { song -> player?.playQueue(YouTubeQueue.radio(song.toMediaMetadata())) },
        playRadio = { song -> player?.playQueue(YouTubeQueue.radio(song.toMediaMetadata())) },
        playForgotten = { player?.playQueue(ListQueue(title = forgottenTitle, items = forgotten.map { it.toMediaItem() })) },
        playDiscover = { playSongs(discoverTitle, discover, 0) },
        playSongs = playSongs,
    )
}

/** Listen again, Your artists and Because you listen to X; each one only when there is something real to show */
internal fun LazyListScope.searchForYouExtras(extras: SearchExtras) {
    if (extras.recent.isNotEmpty()) {
        item(key = "extra_listen_again") {
            ExtraSection(stringResource(R.string.usearch_listen_again), extras.firma, { extras.navController.navigate("history") }) {
                ExtraRow(extras.firma) {
                    itemsIndexed(extras.recent, key = { _, song -> song.id }) { index, song ->
                        SongSquare(song.title, song.artists.joinToString { it.name }, song.thumbnailUrl, extras.firma) { extras.playRecent(index) }
                    }
                }
            }
        }
    }
    if (extras.artists.isNotEmpty()) {
        item(key = "extra_artists") {
            ExtraSection(stringResource(R.string.usearch_your_artists), extras.firma) {
                ExtraRow(extras.firma, gap = 14.dp) {
                    items(extras.artists, key = { it.id }) { artist ->
                        Column(
                            modifier = Modifier.width(78.dp).clickable { extras.navController.navigate("artist/${artist.id}") },
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            ExtraPicture(artist.thumbnailUrl, 78.dp, 78.dp, CircleShape, extras.firma)
                            Spacer(Modifier.height(7.dp))
                            ExtraText(artist.title, 12, extras.firma, align = TextAlign.Center)
                        }
                    }
                }
            }
        }
    }
    extras.because?.let { (name, songs) ->
        item(key = "extra_because") {
            ExtraSection(stringResource(R.string.usearch_because, name), extras.firma) {
                ExtraRow(extras.firma) {
                    items(songs, key = { it.id }) { song ->
                        SongSquare(song.title, song.artists.joinToString { it.name }, song.thumbnail, extras.firma) { extras.playSimilar(song) }
                    }
                }
            }
        }
    }
}

/** the country's podcast chart and the most downloaded free audiobooks */
internal fun LazyListScope.searchListenExtras(extras: SearchExtras) {
    if (extras.podcasts.isNotEmpty()) {
        item(key = "extra_podcasts") {
            ExtraSection(stringResource(R.string.usearch_top_podcasts), extras.firma, { extras.navController.navigate("podcasts/discover") }) {
                PodcastChart(extras)
            }
        }
    }
    if (extras.books.isNotEmpty()) {
        item(key = "extra_books") {
            ExtraSection(stringResource(R.string.usearch_top_books), extras.firma, { extras.navController.navigate("audiobooks") }) {
                ExtraRow(extras.firma) {
                    items(extras.books, key = { it.id }) { book ->
                        Column(Modifier.width(108.dp).clickable { extras.navController.openBook(book) }) {
                            ExtraPicture(book.coverUrl, 108.dp, 160.dp, RoundedCornerShape(14.dp), extras.firma)
                            Spacer(Modifier.height(7.dp))
                            ExtraText(book.title, 13, extras.firma)
                            if (book.author.isNotBlank()) ExtraText(book.author, 11.5f, extras.firma, quiet = true)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PodcastChart(extras: SearchExtras) {
    val state = rememberLazyListState()
    LazyRow(
        state = state,
        flingBehavior = rememberSnapFlingBehavior(state),
        contentPadding = PaddingValues(horizontal = extraMargin(extras.firma)),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        itemsIndexed(extras.podcasts.chunked(PodcastRows), key = { _, page -> page.first().feed }) { pageIndex, page ->
            Column(Modifier.width(288.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                page.forEachIndexed { index, podcast ->
                    Row(
                        modifier = Modifier
                            .width(288.dp)
                            .clip(RoundedCornerShape(15.dp))
                            .clickable { extras.navController.openPodcast(podcast.feed) }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            text = "${pageIndex * PodcastRows + index + 1}",
                            fontSize = 22.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = if (extras.firma) MaterialTheme.colorScheme.primary else SearchColors.Primary,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            modifier = Modifier.widthIn(min = 28.dp),
                        )
                        ExtraPicture(podcast.image, 60.dp, 60.dp, RoundedCornerShape(15.dp), extras.firma)
                        Column(Modifier.weight(1f)) {
                            ExtraText(podcast.title, 15, extras.firma)
                            if (podcast.author.isNotBlank()) ExtraText(podcast.author, 11.5f, extras.firma, quiet = true)
                        }
                    }
                }
            }
        }
    }
}

// ---------- shared pieces ----------

internal fun extraMargin(firma: Boolean): Dp = if (firma) FirmaMargin else SearchHorizontalPadding

@Composable
internal fun ExtraSection(title: String, firma: Boolean, onSeeAll: (() -> Unit)? = null, content: @Composable () -> Unit) {
    Column(Modifier.padding(bottom = if (firma) 24.dp else 22.dp)) {
        if (firma) FirmaSectionTitle(title, null, onSeeAll) else MochyBrowseSectionTitle(title, onSeeAll)
        content()
    }
}

@Composable
internal fun ExtraRow(firma: Boolean, gap: Dp = 12.dp, content: LazyListScope.() -> Unit) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = extraMargin(firma)),
        horizontalArrangement = Arrangement.spacedBy(gap),
        content = content,
    )
}

@Composable
private fun SongSquare(title: String, artist: String, image: String?, firma: Boolean, onClick: () -> Unit) {
    Column(Modifier.width(112.dp).clickable(onClick = onClick)) {
        ExtraPicture(image?.resize(360, 360), 112.dp, 112.dp, RoundedCornerShape(18.dp), firma)
        Spacer(Modifier.height(7.dp))
        ExtraText(title, 13, firma)
        if (artist.isNotBlank()) ExtraText(artist, 11.5f, firma, quiet = true)
    }
}

@Composable
internal fun ExtraPicture(url: String?, width: Dp, height: Dp, shape: Shape, firma: Boolean) {
    val empty: Color = if (firma) MaterialTheme.colorScheme.surfaceVariant else SearchColors.TileHigh
    Box(Modifier.size(width, height).clip(shape).background(empty)) {
        if (!url.isNullOrBlank()) {
            AsyncImage(model = url, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize())
        }
    }
}

@Composable
internal fun ExtraText(text: String, size: Number, firma: Boolean, quiet: Boolean = false, align: TextAlign = TextAlign.Start) {
    Text(
        text = text,
        fontSize = size.toFloat().sp,
        fontWeight = if (quiet) FontWeight.Normal else FontWeight.Medium,
        color = when {
            firma && quiet -> MaterialTheme.colorScheme.onSurfaceVariant
            firma -> MaterialTheme.colorScheme.onBackground
            quiet -> SearchColors.Secondary
            else -> SearchColors.Primary
        },
        textAlign = align,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}
