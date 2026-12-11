package com.mochyy.mochymusic.ui.screens.audiobook

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavController
import com.mochyy.mochymusic.LocalAppBarHeight
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.audiobook.Audiobook
import com.mochyy.mochymusic.audiobook.AudiobookProgress
import com.mochyy.mochymusic.audiobook.AudiobookRepository
import com.mochyy.mochymusic.ui.component.GlassState
import com.mochyy.mochymusic.ui.component.RemoteFocus
import com.mochyy.mochymusic.ui.screens.library.LibraryScaffold
import com.mochyy.mochymusic.ui.screens.search.SearchColors
import com.mochyy.mochymusic.ui.screens.search.SearchHorizontalPadding
import com.mochyy.mochymusic.ui.screens.search.rememberCollapseProgress
import com.mochyy.mochymusic.ui.theme.AppThemeState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class AudiobooksHubViewModel @Inject constructor(
    val repository: AudiobookRepository,
) : ViewModel() {
    val userShelf: StateFlow<List<Audiobook>> = repository.userShelf
    val librivoxCatalog: StateFlow<List<Audiobook>> = repository.librivoxCatalog
    val englishCatalog: StateFlow<List<Audiobook>> = repository.englishCatalog
    val isLoadingCatalog: StateFlow<Boolean> = repository.isLoadingCatalog
    val catalogError: StateFlow<String?> = repository.catalogError
    val progressMap: StateFlow<Map<String, AudiobookProgress>> = repository.progressMap
    val prefs = repository.prefs

    private var searchJob: Job? = null

    fun selectTab(index: Int) = repository.setSelectedTab(index)

    fun onQueryChanged(query: String) {
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            delay(380)
            repository.refreshCatalog(query = query.trim().takeIf { it.isNotEmpty() })
        }
    }

    fun retryCatalog() {
        viewModelScope.launch { repository.refreshCatalog(force = true) }
    }

    suspend fun importFiles(uris: List<Uri>): Result<Audiobook> = repository.importLocalUris(uris)
}

@Composable
fun AudiobooksHubScreen(
    navController: NavController,
    pureBlack: Boolean,
    initialTab: Int? = null,
    viewModel: AudiobooksHubViewModel = hiltViewModel(),
) {
    androidx.compose.runtime.LaunchedEffect(initialTab) {
        if (initialTab != null) {
            viewModel.selectTab(initialTab.coerceIn(0, 1))
        }
    }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs by viewModel.prefs.collectAsState()
    val userShelf by viewModel.userShelf.collectAsState()
    val catalog by viewModel.librivoxCatalog.collectAsState()
    val englishCatalog by viewModel.englishCatalog.collectAsState()
    val isLoading by viewModel.isLoadingCatalog.collectAsState()
    val catalogError by viewModel.catalogError.collectAsState()
    val progressMap by viewModel.progressMap.collectAsState()

    val selectedTab = prefs.selectedTabIndex.coerceIn(0, 1)
    var query by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue()) }

    val listState = rememberLazyListState()
    val glassState = remember { GlassState() }
    val collapse = rememberCollapseProgress(listState)
    val bottomInset: Dp = LocalAppBarHeight.current

    val importPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        if (uris.isNotEmpty()) {
            scope.launch {
                val res = viewModel.importFiles(uris)
                res.onSuccess { book ->
                    Toast.makeText(context, context.getString(R.string.ab_import_success), Toast.LENGTH_SHORT).show()
                    navController.navigate("audiobook/${book.id}")
                }.onFailure {
                    Toast.makeText(context, context.getString(R.string.ab_import_error), Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    val title = if (selectedTab == 0) stringResource(R.string.ab_tab_podcasts) else stringResource(R.string.ab_tab_audiobooks)
    val placeholder = if (selectedTab == 0) stringResource(R.string.ab_search_podcasts) else stringResource(R.string.ab_search_audiobooks)

    LibraryScaffold(
        title = title,
        subtitle = null,
        searchPlaceholder = placeholder,
        query = query,
        onQueryChange = { newVal ->
            query = newVal
            if (selectedTab == 1) viewModel.onQueryChanged(newVal.text)
        },
        listState = listState,
        glassState = glassState,
        collapseProvider = { collapse.value },
        pureBlack = pureBlack,
        bottomInset = bottomInset,
    ) {
        item(key = "tab_chips") {
            AudiobookTabChips(
                selectedIndex = selectedTab,
                onSelect = viewModel::selectTab,
                modifier = Modifier.padding(horizontal = SearchHorizontalPadding, vertical = 10.dp),
            )
        }

        if (selectedTab == 0) {
            item(key = "podcasts_soon") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = SearchHorizontalPadding, vertical = 56.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            painter = painterResource(R.drawable.ic_audiobooks_outline),
                            contentDescription = null,
                            tint = SearchColors.Secondary,
                            modifier = Modifier.size(40.dp),
                        )
                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = stringResource(R.string.ab_podcasts_coming_soon),
                            color = SearchColors.Secondary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
            }
            return@LibraryScaffold
        }

        // Audiobooks tab (Screen 2)
        val q = query.text.trim().lowercase()
        val filteredShelf = if (q.isEmpty()) userShelf else userShelf.filter {
            it.title.lowercase().contains(q) || it.author.lowercase().contains(q)
        }
        val continuePair = if (q.isEmpty()) {
            progressMap.values.maxByOrNull { it.updatedAtMs }?.let { prog ->
                val book = viewModel.repository.findBook(prog.bookId)
                if (book != null) book to prog else null
            }
        } else null

        if (continuePair != null) {
            item(key = "continue_card") {
                val (book, prog) = continuePair
                val progFrac = viewModel.repository.progressFraction(book) ?: 0.05f
                ContinueReadingCard(
                    book = book,
                    progress = prog,
                    progressFraction = progFrac,
                    onOpenDetail = { navController.navigate("audiobook/${book.id}") },
                    onContinue = { navController.navigate("audiobook_reader/${book.id}") },
                    modifier = Modifier.padding(horizontal = SearchHorizontalPadding, vertical = 6.dp),
                )
            }
        }

        item(key = "shelf_header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = SearchHorizontalPadding, end = SearchHorizontalPadding, top = 16.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.ab_your_shelf),
                    color = SearchColors.Primary,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(16.dp))
                        .background(AppThemeState.palette.row)
                        .clickable {
                            importPicker.launch(
                                arrayOf(
                                    "application/epub+zip",
                                    "audio/*",
                                    "application/octet-stream",
                                )
                            )
                        }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.add),
                        contentDescription = null,
                        tint = SearchColors.Primary,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = stringResource(R.string.ab_add_from_files),
                        color = SearchColors.Primary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }

        item(key = "shelf_row") {
            if (filteredShelf.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = SearchHorizontalPadding, vertical = 12.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xFF121214))
                        .clickable {
                            importPicker.launch(arrayOf("application/epub+zip", "audio/*", "application/octet-stream"))
                        }
                        .padding(16.dp),
                ) {
                    Text(
                        text = stringResource(R.string.ab_shelf_empty),
                        color = SearchColors.Secondary,
                        fontSize = 13.sp,
                    )
                }
            } else {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = SearchHorizontalPadding),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.Bottom,
                    modifier = Modifier
                        .fillMaxWidth()
                        .drawBehind {
                            // Subtle shelf line beneath covers (from oir-hacer.py)
                            val y = size.height - 6.dp.toPx()
                            drawLine(
                                color = Color(0xFF1A1A1D),
                                start = Offset(0f, y),
                                end = Offset(size.width, y),
                                strokeWidth = 2.dp.toPx(),
                            )
                        }
                        .padding(top = 4.dp, bottom = 12.dp),
                ) {
                    items(filteredShelf, key = { it.id }) { book ->
                        val frac = viewModel.repository.progressFraction(book)
                        BookCover(
                            title = book.title,
                            author = book.author,
                            coverUrl = book.coverUrl,
                            width = 74.dp,
                            progress = frac,
                            modifier = Modifier.clickable { navController.navigate("audiobook/${book.id}") },
                        )
                    }
                }
            }
        }

        item(key = "librivox_header") {
            Text(
                text = stringResource(R.string.ab_free_librivox),
                color = SearchColors.Primary,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(
                    start = SearchHorizontalPadding,
                    end = SearchHorizontalPadding,
                    top = 14.dp,
                    bottom = 8.dp,
                ),
            )
        }

        item(key = "librivox_row") {
            when {
                isLoading && catalog.isEmpty() -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(120.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(26.dp), strokeWidth = 2.5.dp)
                    }
                }
                catalogError != null && catalog.isEmpty() -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = SearchHorizontalPadding, vertical = 14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = stringResource(R.string.ab_offline_empty),
                            color = SearchColors.Secondary,
                            fontSize = 13.sp,
                        )
                        TextButton(onClick = viewModel::retryCatalog) {
                            Text(text = stringResource(R.string.ab_retry))
                        }
                    }
                }
                else -> {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = SearchHorizontalPadding),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        items(catalog, key = { it.id }) { book ->
                            BookCover(
                                title = book.title,
                                author = book.author,
                                coverUrl = book.coverUrl,
                                width = 74.dp,
                                modifier = Modifier.clickable { navController.navigate("audiobook/${book.id}") },
                            )
                        }
                    }
                }
            }
        }
        if (q.isEmpty() && englishCatalog.isNotEmpty() && java.util.Locale.getDefault().language != "en") {
            item(key = "english_header") {
                Text(
                    text = stringResource(R.string.ab_in_english),
                    color = SearchColors.Primary,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(
                        start = SearchHorizontalPadding,
                        end = SearchHorizontalPadding,
                        top = 18.dp,
                        bottom = 8.dp,
                    ),
                )
            }
            item(key = "english_row") {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = SearchHorizontalPadding),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    items(englishCatalog, key = { it.id }) { book ->
                        BookCover(
                            title = book.title,
                            author = book.author,
                            coverUrl = book.coverUrl,
                            width = 74.dp,
                            modifier = Modifier.clickable { navController.navigate("audiobook/${book.id}") },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AudiobookTabChips(
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val track = AppThemeState.palette.field
    val chip = AppThemeState.palette.row
    val chipSelected = AppThemeState.palette.rowSelected
    val labels = listOf(
        stringResource(R.string.ab_tab_podcasts),
        stringResource(R.string.ab_tab_audiobooks),
    )

    Row(
        modifier = modifier
            .clip(RoundedCornerShape(percent = 50))
            .background(track)
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        labels.forEachIndexed { idx, label ->
            val selected = idx == selectedIndex
            val bg by animateColorAsState(
                targetValue = if (selected) chipSelected else chip,
                animationSpec = tween(220),
                label = "abTabChip",
            )
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .clip(RoundedCornerShape(percent = 50))
                    .background(bg)
                    .clickable(
                        role = Role.Tab,
                        interactionSource = remember { MutableInteractionSource() },
                        indication = RemoteFocus,
                        onClick = { onSelect(idx) },
                    )
                    .heightIn(min = 28.dp)
                    .padding(horizontal = 14.dp, vertical = 5.dp),
            ) {
                Text(
                    text = label,
                    color = if (selected) SearchColors.Primary else SearchColors.Primary.copy(alpha = 0.72f),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

@Composable
private fun ContinueReadingCard(
    book: Audiobook,
    progress: AudiobookProgress,
    progressFraction: Float,
    onOpenDetail: () -> Unit,
    onContinue: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val remainingMs = remember(book, progress) {
        val totalMs = book.totalDurationMs.takeIf { it > 0L } ?: book.chapters.sumOf { it.durationMs }
        val elapsed = book.chapters.take(progress.chapterIndex).sumOf { it.durationMs } + progress.positionMs
        (totalMs - elapsed).coerceAtLeast(0L)
    }
    val remainingText = formatRemainingShort(remainingMs)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Color(0xFF121214))
            .clickable(onClick = onOpenDetail)
            .padding(14.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        BookCover(
            title = book.title,
            author = book.author,
            coverUrl = book.coverUrl,
            width = 104.dp,
            progress = progressFraction,
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.ab_continue_label),
                color = Color(0xFF9A9AA0),
                fontSize = 12.5.sp,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = book.title,
                color = Color.White,
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold,
                lineHeight = 22.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = stringResource(
                    R.string.ab_chapter_of,
                    progress.chapterIndex + 1,
                    book.chapters.size.coerceAtLeast(1),
                    remainingText,
                ),
                color = Color(0xFF9A9AA0),
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(40.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color.White)
                    .clickable(onClick = onContinue),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    painter = painterResource(R.drawable.play),
                    contentDescription = null,
                    tint = Color.Black,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.ab_continue_reading),
                    color = Color.Black,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

@Composable
fun formatRemainingShort(ms: Long): String {
    val totalMinutes = (ms / 60_000L).coerceAtLeast(1L)
    val hours = (totalMinutes / 60L).toInt()
    return if (hours >= 1) {
        stringResource(R.string.ab_hours_fmt, hours)
    } else {
        stringResource(R.string.ab_minutes_fmt, totalMinutes.toInt())
    }
}
