package com.mochyy.mochymusic.ui.screens.audiobook

import com.mochyy.mochymusic.modules.graph.Slot
import com.mochyy.mochymusic.modules.web.SectionSourcesButton
import com.mochyy.mochymusic.modules.web.rememberSectionSources

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import com.mochyy.mochymusic.LocalAppBarHeight
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.audiobook.*
import com.mochyy.mochymusic.podcast.PodcastBar
import com.mochyy.mochymusic.podcast.PodcastDirectory
import com.mochyy.mochymusic.podcast.PodcastSearchField
import com.mochyy.mochymusic.podcast.PodcastSpeedPicker
import com.mochyy.mochymusic.podcast.podcastLength
import com.mochyy.mochymusic.podcast.podcastRate
import com.mochyy.mochymusic.radio.LocalRadioColors
import com.mochyy.mochymusic.radio.RadioBackdrop
import com.mochyy.mochymusic.radio.RadioCard
import com.mochyy.mochymusic.radio.RadioIconButton
import com.mochyy.mochymusic.radio.RadioPill
import com.mochyy.mochymusic.radio.radioOffline
import com.mochyy.mochymusic.ui.player.menu.SleepTimerSheet
import kotlinx.coroutines.delay
import java.text.NumberFormat

@Composable
internal fun AudiobooksHubScreen(navController: NavController) {
    val repository = audiobookRepository()
    val launcher = bookLauncher(repository)
    val shelf by repository.userShelf.collectAsState()
    val progress by repository.progressMap.collectAsState()
    var language by rememberSaveable { mutableStateOf(ArchiveLanguage.Spanish) }
    var genre by rememberSaveable { mutableStateOf<ArchiveGenre?>(null) }
    var speedOpen by remember { mutableStateOf(false) }
    var sleepOpen by remember { mutableStateOf(false) }

    val resume = shelf.filter {
        progress[it.id]?.let { p -> !p.finished && (p.chapterIndex > 0 || p.positionMs > 0L) } == true
    }.maxByOrNull { progress[it.id]?.updatedAtMs ?: 0L }
    val resumeProgress = resume?.let { progress[it.id] }
    var speed by remember(resume?.id, resumeProgress?.speed) { mutableFloatStateOf(resumeProgress?.speed ?: 1f) }
    val catalog = rememberArchiveCatalog(repository, "", language, genre)
    val feature = resume ?: catalog.books.firstOrNull()
    val bottom = LocalAppBarHeight.current

    RadioBackdrop(station = null, modifier = Modifier.fillMaxSize(), artwork = feature?.coverUrl, title = feature?.title) {
        val colors = LocalRadioColors.current
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            BookHeader(stringResource(R.string.ab_tab_audiobooks), navController) {
                SectionSourcesButton(Slot.Audiobooks)
                RadioIconButton(R.drawable.search_outline, R.string.book_search) { navController.searchBooks(language, genre) }
            }
            LazyColumn(Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 16.dp, bottom = bottom + 18.dp)) {
                item {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(ArchiveLanguage.entries) { option ->
                            RadioPill(bookLanguageLabel(option), selected = option == language) { language = option }
                        }
                    }
                }
                if (resume != null && resumeProgress != null) item {
                    Spacer(Modifier.height(14.dp))
                    ContinueBook(resume, resumeProgress, speed,
                        open = { navController.openBook(resume) },
                        continueBook = { launcher.play(resume, speed = speed) },
                        changeSpeed = { speedOpen = true },
                        sleep = { launcher.play(resume, speed = speed, expand = false, onPlaying = { sleepOpen = true }) })
                }
                item {
                    Spacer(Modifier.height(14.dp))
                    BookGenres(genre) { genre = it.takeUnless { it == genre } }
                    Row(Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(when (language) {
                            ArchiveLanguage.Spanish -> R.string.book_most_es
                            ArchiveLanguage.English -> R.string.book_most_en
                            ArchiveLanguage.All -> R.string.book_most_all
                        }), Modifier.weight(1f), fontSize = 17.sp, fontWeight = FontWeight.Bold)
                        Text(stringResource(R.string.book_all), Modifier.clickable { navController.searchBooks(language, genre) }
                            .padding(4.dp), fontSize = 13.sp, color = colors.secondary)
                    }
                    if (catalog.books.isEmpty()) BookMessage(catalog.loading, catalog.error, catalog.retry)
                    else LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(catalog.books, key = { it.id }) { book ->
                            Column(Modifier.width(104.dp).clip(RoundedCornerShape(10.dp)).clickable { navController.openBook(book) }) {
                                BookCover(book.title, book.author, book.coverUrl, width = 104.dp)
                                Text(book.title, Modifier.padding(top = 8.dp), fontSize = 13.sp, fontWeight = FontWeight.Bold,
                                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                                val byline = listOfNotNull(book.author.substringAfterLast(' ').takeIf(String::isNotBlank),
                                    book.totalDurationMs.takeIf { it > 0 }?.let { podcastLength(it) }).joinToString(" · ")
                                if (byline.isNotBlank()) Text(byline, color = colors.secondary, fontSize = 12.sp,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
                item {
                    Spacer(Modifier.height(16.dp))
                    RadioPill(stringResource(R.string.book_library)) { navController.navigate("audiobooks/library") }
                }
            }
        }
        if (speedOpen) PodcastSpeedPicker(speed, { speedOpen = false }) { speed = it }
        if (sleepOpen) SleepTimerSheet(endLabel = R.string.book_sleep_end, endStatus = R.string.book_sleep_status,
            endAtChapter = true, onDismiss = { sleepOpen = false })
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

private data class BookCatalogState(
    val books: List<Audiobook>, val count: Int?, val loading: Boolean, val error: Int,
    val hasMore: Boolean, val retry: () -> Unit, val next: () -> Unit,
)

@Composable
private fun rememberArchiveCatalog(
    repository: AudiobookRepository, query: String, language: ArchiveLanguage, genre: ArchiveGenre?,
    duration: ArchiveDuration = ArchiveDuration.Any, alphabetical: Boolean = false,
): BookCatalogState {
    val context = LocalContext.current
    val sources = rememberSectionSources(Slot.Audiobooks)
    var books by remember(query, language, genre, duration, alphabetical, sources) { mutableStateOf<List<Audiobook>>(emptyList()) }
    var page by remember(query, language, genre, duration, alphabetical, sources) { mutableIntStateOf(1) }
    var requested by remember(query, language, genre, duration, alphabetical) { mutableIntStateOf(0) }
    var count by remember(query, language, genre, duration, alphabetical) { mutableStateOf<Int?>(null) }
    var loading by remember(query, language, genre, duration, alphabetical) { mutableStateOf(true) }
    var error by remember(query, language, genre, duration, alphabetical) { mutableIntStateOf(0) }
    var hasMore by remember(query, language, genre, duration, alphabetical) { mutableStateOf(false) }

    LaunchedEffect(repository, query, language, genre, duration, alphabetical, sources, requested) {
        loading = true
        error = 0
        if (query.isNotBlank() && page == 1) delay(300L)
        // Runtime is optional in the search index. Look ahead a little so a filter can find matches on the next page.
        val scans = if (duration == ArchiveDuration.Any) 1 else 3
        for (attempt in 0 until scans) {
            val reply = PodcastDirectory.available { repository.search(query, language, genre, alphabetical, page, sources) }
            val result = reply.getOrNull()
            if (result == null) {
                error = if (radioOffline(context)) R.string.book_offline else R.string.book_archive_error
                break
            }
            count = result.count
            val matches = result.books.filter { duration.includes(it.totalDurationMs) }
            books = (books + matches).distinctBy { it.id }
            hasMore = page.toLong() * ArchiveRows < result.count && result.books.isNotEmpty()
            page++
            if (matches.isNotEmpty() || !hasMore) break
        }
        loading = false
    }
    return BookCatalogState(books, count, loading, error, hasMore, { requested++ }, { requested++ })
}

@Composable
internal fun AudiobookSearchScreen(navController: NavController, initialLanguage: String?, initialGenre: String?) {
    val repository = audiobookRepository()
    val launcher = bookLauncher(repository)
    val bottom = LocalAppBarHeight.current
    val locale = LocalConfiguration.current.locales[0]
    var query by rememberSaveable { mutableStateOf("") }
    var language by rememberSaveable {
        mutableStateOf(ArchiveLanguage.entries.firstOrNull { it.name == initialLanguage } ?: ArchiveLanguage.Spanish)
    }
    var genre by rememberSaveable { mutableStateOf(ArchiveGenre.entries.firstOrNull { it.name == initialGenre }) }
    var duration by rememberSaveable { mutableStateOf(ArchiveDuration.Any) }
    var alphabetical by rememberSaveable { mutableStateOf(false) }
    val catalog = rememberArchiveCatalog(repository, query.trim(), language, genre, duration, alphabetical)

    RadioBackdrop(station = null, modifier = Modifier.fillMaxSize()) {
        val colors = LocalRadioColors.current
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            BookHeader(stringResource(R.string.book_search), navController) {
                SectionSourcesButton(Slot.Audiobooks)
                RadioIconButton(R.drawable.library_add_check, R.string.book_library) { navController.navigate("audiobooks/library") }
            }
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 16.dp, bottom = bottom + 16.dp)) {
                item {
                    PodcastSearchField(query, { query = it }, stringResource(R.string.book_query))
                    Spacer(Modifier.height(14.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item {
                            BookChoice(bookLanguageLabel(language), ArchiveLanguage.entries.map { bookLanguageLabel(it) }, language.ordinal) {
                                language = ArchiveLanguage.entries[it]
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
                            BookChoice(names[if (alphabetical) 1 else 0], names, if (alphabetical) 1 else -1) {
                                alphabetical = it == 1
                            }
                        }
                    }
                    if (genre != null) {
                        Spacer(Modifier.height(6.dp))
                        BookGenres(genre) { genre = it.takeUnless { it == genre } }
                    }
                    Spacer(Modifier.height(8.dp))
                }
                items(catalog.books, key = { it.id }) { book ->
                    AudiobookRow(book, null, open = { navController.openBook(book) }, play = { launcher.play(book) })
                }
                if (catalog.books.isEmpty() || catalog.loading || catalog.error != 0) item {
                    BookMessage(catalog.loading, catalog.error, catalog.retry)
                }
                if (!catalog.loading && catalog.error == 0 && catalog.hasMore) item {
                    RadioPill(stringResource(R.string.book_more_results), onClick = catalog.next)
                }
                if (!catalog.loading) item {
                    val label = if (query.isBlank() && language == ArchiveLanguage.All && genre == null &&
                        duration == ArchiveDuration.Any && catalog.count != null && catalog.count > 0
                    ) stringResource(R.string.book_archive_count, NumberFormat.getIntegerInstance(locale).format(catalog.count))
                    else stringResource(R.string.book_archive_catalog)
                    Text(label, modifier = Modifier.fillMaxWidth().padding(top = 12.dp), color = colors.secondary,
                        fontSize = 12.sp, textAlign = TextAlign.Center)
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
    val bottom = LocalAppBarHeight.current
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
                RadioIconButton(R.drawable.search_outline, R.string.book_search) { navController.searchBooks(ArchiveLanguage.Spanish) }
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
                    com.mochyy.mochymusic.podcast.PodcastState(if (loading) R.string.book_loading else R.string.book_empty_library)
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
