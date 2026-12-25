package com.mochyy.mochymusic.ui.screens.audiobook

import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.exoplayer.offline.Download
import androidx.navigation.NavController
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.mochyy.mochymusic.LocalDownloadUtil
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.audiobook.*
import com.mochyy.mochymusic.modules.web.SectionSource
import com.mochyy.mochymusic.podcast.PodcastBar
import com.mochyy.mochymusic.podcast.PodcastDirectory
import com.mochyy.mochymusic.podcast.PodcastHeader
import com.mochyy.mochymusic.podcast.PodcastState
import com.mochyy.mochymusic.podcast.podcastLength
import com.mochyy.mochymusic.radio.LocalRadioColors
import com.mochyy.mochymusic.radio.RadioIconButton
import com.mochyy.mochymusic.radio.RadioPill
import com.mochyy.mochymusic.radio.radioOffline
import com.mochyy.mochymusic.ui.component.LocalPlayerBottomSheetState
import com.mochyy.mochymusic.ui.component.PagedCatalogController
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.Locale
import javax.inject.Inject

@HiltViewModel
class AudiobooksViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    val repository: AudiobookRepository,
) : ViewModel() {
    private val prefs = context.getSharedPreferences("audiobooks_ui", Context.MODE_PRIVATE)

    internal val hubCatalog = PagedCatalogController<Audiobook, Int>(
        scope = viewModelScope,
        itemId = { it.id },
    )
    internal val searchCatalog = PagedCatalogController<Audiobook, Int>(
        scope = viewModelScope,
        itemId = { it.id },
    )

    private val _localeHighlights = MutableStateFlow<List<Audiobook>>(emptyList())
    internal val localeHighlights = _localeHighlights.asStateFlow()
    private var highlightsKey: Pair<ArchiveLanguage, List<String>>? = null
    private var highlightsJob: Job? = null

    internal fun savedLanguage(): ArchiveLanguage {
        val raw = prefs.getString("last_language", null)
        return ArchiveLanguage.entries.firstOrNull { it.name == raw } ?: ArchiveLanguage.All
    }

    internal fun saveLanguage(language: ArchiveLanguage) {
        prefs.edit().putString("last_language", language.name).apply()
    }

    internal fun ensureLocaleHighlights(language: ArchiveLanguage, sources: List<SectionSource>) {
        val key = language to sources.map { it.id }
        if (highlightsKey == key && _localeHighlights.value.isNotEmpty()) return
        highlightsKey = key
        highlightsJob?.cancel()
        highlightsJob = viewModelScope.launch {
            val reply = PodcastDirectory.available {
                repository.search("", language, null, alphabetical = false, page = 1, sources = sources)
            }.getOrNull()
            if (reply != null) {
                _localeHighlights.value = reply.books.distinctBy { it.id }
            }
        }
    }
}

@Composable
internal fun audiobookViewModel(): AudiobooksViewModel = hiltViewModel()

@Composable
internal fun audiobookRepository(): AudiobookRepository = audiobookViewModel().repository

internal fun NavController.openBook(book: Audiobook) =
    navigate("audiobook/${Uri.encode(book.id)}") { launchSingleTop = true }

internal fun NavController.searchBooks(language: ArchiveLanguage, genre: ArchiveGenre? = null) =
    navigate("audiobooks/search?language=${language.name}&genre=${genre?.name.orEmpty()}") { launchSingleTop = true }

internal fun Context.bookToast(resource: Int) = Toast.makeText(this, resource, Toast.LENGTH_SHORT).show()

internal class BookLauncher(
    private val context: Context,
    private val repository: AudiobookRepository,
    private val connection: com.mochyy.mochymusic.playback.PlayerConnection?,
    private val scope: CoroutineScope,
    private val sheet: com.mochyy.mochymusic.ui.component.BottomSheetState?,
) {
    fun play(
        book: Audiobook,
        chapter: Int? = null,
        position: Long? = null,
        speed: Float? = null,
        expand: Boolean = true,
        onPlaying: () -> Unit = {},
    ) {
        scope.launch {
            val player = connection
            if (player == null) {
                context.bookToast(R.string.book_play_error)
                return@launch
            }
            val started = PodcastDirectory.available {
                val activeId = player.player.currentMediaItem?.mediaId
                if (chapter == null && parseAudiobookBookId(activeId) == book.id &&
                    player.player.playbackState != androidx.media3.common.Player.STATE_ENDED && player.player.playerError == null
                ) {
                    speed?.let { player.player.setPlaybackSpeed(it) }
                    player.playHere()
                    true
                } else {
                    val ready = if (book.chapters.isEmpty()) repository.openBook(book.id) else book
                    val progress = repository.progressMap.value[ready.id]?.takeUnless { it.finished }
                    val target = chapter ?: progress?.chapterIn(ready) ?: 0
                    val start = position ?: if (chapter == null) progress?.positionMs ?: 0L else 0L
                    AudiobookPlaybackHelper.playBook(player, repository, ready, target, start,
                        speed ?: repository.progressMap.value[ready.id]?.speed ?: 1f)
                }
            }.getOrDefault(false)
            if (started) {
                if (expand) sheet?.expandSoft()
                onPlaying()
            } else {
                context.bookToast(if (radioOffline(context)) R.string.book_offline else R.string.book_play_error)
            }
        }
    }
}

@Composable
internal fun bookLauncher(repository: AudiobookRepository): BookLauncher = BookLauncher(
    LocalContext.current, repository, LocalPlayerConnection.current,
    rememberCoroutineScope(), LocalPlayerBottomSheetState.current,
)

@Composable
internal fun rememberBookDownloads(): BookDownloadsState {
    val context = LocalContext.current
    val legacy by LocalDownloadUtil.current.downloads.collectAsState()
    val revision by AudiobookDownloads.revision.collectAsState()
    val work by remember(context) { WorkManager.getInstance(context).getWorkInfosByTagFlow(AudiobookDownloads.Tag) }
        .collectAsState(initial = emptyList())
    return remember(context, revision, work, legacy) { BookDownloadsState(context, work, legacy) }
}

internal class BookDownloadsState(
    private val context: Context,
    work: List<WorkInfo>,
    private val legacy: Map<String, Download>,
) {
    private val statuses = work.flatMap { item ->
        item.tags.filter { it.startsWith(AudiobookDownloads.BookTag) }
            .map { it.removePrefix(AudiobookDownloads.BookTag) to item.state }
    }.groupBy({ it.first }, { it.second })
    private val totals = mutableMapOf<Audiobook, Int>()

    fun count(book: Audiobook): Int = totals.getOrPut(book) {
        AudiobookDownloads.count(context, book) { legacy[it]?.state == Download.STATE_COMPLETED }
    }

    fun chapter(book: Audiobook, chapter: AudiobookChapter): Boolean =
        AudiobookDownloads.localFile(context, book, chapter) != null ||
            AudiobookDownloads.legacyCacheId(book, chapter)?.let { legacy[it]?.state == Download.STATE_COMPLETED } == true

    fun downloaded(book: Audiobook) = book.chapters.isNotEmpty() && count(book) == book.chapters.size

    fun pending(id: String): Boolean = statuses[id].orEmpty().any {
        it == WorkInfo.State.RUNNING || it == WorkInfo.State.ENQUEUED || it == WorkInfo.State.BLOCKED
    }

    fun failed(id: String): Boolean = !pending(id) &&
        statuses[id].orEmpty().let { WorkInfo.State.FAILED in it && WorkInfo.State.SUCCEEDED !in it }
}

@Composable
internal fun BookHeader(title: String, navController: NavController, action: @Composable RowScope.() -> Unit = {}) =
    PodcastHeader(title, { navController.popBackStack() }, action)

@Composable
internal fun bookLanguageLabel(language: ArchiveLanguage): String = stringResource(when (language) {
    ArchiveLanguage.Spanish -> R.string.book_spanish
    ArchiveLanguage.English -> R.string.book_english
    ArchiveLanguage.All -> R.string.book_all_languages
})

@Composable
internal fun bookLanguageLabel(book: Audiobook): String {
    val value = book.language ?: return "—"
    val first = value.substringBefore(',').substringBefore(';').trim().lowercase(Locale.ROOT)
    return when (first) {
        in ArchiveLanguage.Spanish.tokens -> bookLanguageLabel(ArchiveLanguage.Spanish)
        in ArchiveLanguage.English.tokens -> bookLanguageLabel(ArchiveLanguage.English)
        else -> value
    }
}

@Composable
internal fun bookGenreLabel(genre: ArchiveGenre): String = stringResource(when (genre) {
    ArchiveGenre.Fiction -> R.string.book_fiction
    ArchiveGenre.Stories -> R.string.book_stories
    ArchiveGenre.Poetry -> R.string.book_poetry
    ArchiveGenre.Children -> R.string.book_children
    ArchiveGenre.History -> R.string.book_history
    ArchiveGenre.Mystery -> R.string.book_mystery
})

@Composable
internal fun BookChoice(label: String, options: List<String>, selected: Int, choose: (Int) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        RadioPill("$label ▾", selected = selected >= 0) { expanded = true }
        DropdownMenu(expanded, onDismissRequest = { expanded = false }) {
            options.forEachIndexed { index, name ->
                DropdownMenuItem(text = { Text(if (index == selected) "✓ $name" else name) }, onClick = {
                    expanded = false
                    choose(index)
                })
            }
        }
    }
}

@Composable
internal fun BookGenres(selected: ArchiveGenre?, select: (ArchiveGenre) -> Unit) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(ArchiveGenre.entries) { genre ->
            RadioPill(bookGenreLabel(genre), selected == genre) { select(genre) }
        }
    }
}

@Composable
internal fun BookMessage(loading: Boolean, error: Int, retry: () -> Unit) {
    when {
        loading -> PodcastState(R.string.book_loading)
        error != 0 -> PodcastState(error, retry)
        else -> PodcastState(R.string.book_empty)
    }
}

@Composable
internal fun AudiobookRow(book: Audiobook, progress: AudiobookProgress?, open: () -> Unit, play: (() -> Unit)? = null) {
    val colors = LocalRadioColors.current
    Row(Modifier.fillMaxWidth().heightIn(min = 96.dp).clip(RoundedCornerShape(12.dp))
        .clickable(onClick = open).padding(vertical = 7.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        BookCover(book.title, book.author, book.coverUrl, width = 54.dp)
        Column(Modifier.weight(1f)) {
            Text(book.title, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (book.author.isNotBlank()) Text(book.author, fontSize = 13.sp, color = colors.secondary,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            val count = book.chapters.size.takeIf { it > 0 } ?: book.catalogChapterCount
            if (progress != null && book.totalDurationMs > 0L) {
                val index = progress.chapterIn(book)
                val listened = if (progress.finished) book.totalDurationMs else book.listenedMs(index, progress.positionMs)
                PodcastBar(listened.toFloat() / book.totalDurationMs, Modifier.fillMaxWidth().padding(top = 8.dp))
                if (count != null && !progress.finished) Text(stringResource(R.string.ab_chapter_of,
                    index + 1, count, podcastLength(book.totalDurationMs - listened)),
                    fontSize = 12.sp, color = colors.secondary, modifier = Modifier.padding(top = 4.dp))
            } else {
                val duration = book.totalDurationMs.takeIf { it > 0L }?.let { podcastLength(it) }
                val chapters = count?.let { stringResource(R.string.book_chapter_count, it) }
                val details = listOfNotNull(duration, chapters).joinToString(" · ")
                if (details.isNotBlank()) Text(details, fontSize = 12.sp, color = colors.secondary, modifier = Modifier.padding(top = 3.dp))
            }
        }
        if (play != null) RadioIconButton(R.drawable.play, R.string.book_play, onClick = play)
    }
}
