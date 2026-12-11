package com.mochyy.mochymusic.ui.screens.audiobook

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadRequest
import androidx.media3.exoplayer.offline.DownloadService
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.LocalDownloadUtil
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.audiobook.Audiobook
import com.mochyy.mochymusic.audiobook.AudiobookPlaybackHelper
import com.mochyy.mochymusic.audiobook.AudiobookRepository
import com.mochyy.mochymusic.audiobook.audiobookChapterMediaId
import com.mochyy.mochymusic.playback.ExoDownloadService
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class AudiobookDetailViewModel @Inject constructor(
    val repository: AudiobookRepository,
) : ViewModel() {
    val userShelf = repository.userShelf
    val librivoxCatalog = repository.librivoxCatalog
    val progressMap = repository.progressMap

    suspend fun ensureTextSynced(bookId: String) = repository.ensureBookDetailsAndText(bookId)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AudiobookDetailScreen(
    bookId: String,
    navController: NavController,
    pureBlack: Boolean,
    viewModel: AudiobookDetailViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val playerConnection = LocalPlayerConnection.current
    val downloadUtil = LocalDownloadUtil.current
    val downloads by downloadUtil.downloads.collectAsState()

    val shelf by viewModel.userShelf.collectAsState()
    val catalog by viewModel.librivoxCatalog.collectAsState()
    val englishCatalog by viewModel.repository.englishCatalog.collectAsState()
    val progressMap by viewModel.progressMap.collectAsState()

    val book: Audiobook? = remember(bookId, shelf, catalog, englishCatalog) {
        shelf.firstOrNull { it.id == bookId }
            ?: catalog.firstOrNull { it.id == bookId }
            ?: englishCatalog.firstOrNull { it.id == bookId }
    }

    LaunchedEffect(bookId) {
        viewModel.repository.ensureBookDetailsAndText(bookId)
    }

    var showChaptersSheet by remember { mutableStateOf(false) }

    val statusPadding = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navPadding = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val bgColor = if (pureBlack) Color.Black else Color(0xFF0A0A0C)

    if (book == null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(bgColor),
            contentAlignment = Alignment.Center,
        ) {
            Text(text = "Audiobook not found", color = Color(0xFF9A9AA0))
        }
        return
    }

    val progress = progressMap[book.id]
    val chapterIds = remember(book) {
        book.chapters.map { audiobookChapterMediaId(book.id, it.index) }
    }
    val downloadedCount = chapterIds.count { downloads[it]?.state == Download.STATE_COMPLETED }
    val downloadingCount = chapterIds.count {
        val st = downloads[it]?.state
        st == Download.STATE_DOWNLOADING || st == Download.STATE_QUEUED || st == Download.STATE_RESTARTING
    }
    val allDownloaded = chapterIds.isNotEmpty() && downloadedCount == chapterIds.size
    val isDownloading = downloadingCount > 0

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(bgColor),
    ) {
        // Fixed, non-animated blurred cover wash (matches Screen 3)
        if (!book.coverUrl.isNullOrBlank()) {
            AsyncImage(
                model = book.coverUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(420.dp)
                    .then(if (Build.VERSION.SDK_INT >= 31) Modifier.blur(60.dp) else Modifier)
                    .alpha(0.35f),
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(420.dp)
                    .background(
                        Brush.verticalGradient(
                            0.0f to Color.Transparent,
                            0.7f to bgColor.copy(alpha = 0.7f),
                            1.0f to bgColor,
                        )
                    )
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(top = statusPadding + 12.dp, bottom = navPadding + 100.dp, start = 20.dp, end = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Top back button
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .clickable { navController.popBackStack() },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.arrow_back),
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(24.dp),
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            BookCover(
                title = book.title,
                author = book.author,
                coverUrl = book.coverUrl,
                width = 170.dp,
            )

            Spacer(Modifier.height(24.dp))

            Text(
                text = book.title,
                color = Color.White,
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                lineHeight = 28.sp,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = stringResource(R.string.ab_narrated_by, book.author, book.narrator),
                color = Color(0xFF9A9AA0),
                fontSize = 13.5.sp,
                textAlign = TextAlign.Center,
            )

            Spacer(Modifier.height(18.dp))

            // 3 stats: chapters, hours, pages (pages only if book has synced text)
            val totalHours = ((book.totalDurationMs / 3_600_000L).toInt()).coerceAtLeast(1)
            Row(
                horizontalArrangement = Arrangement.spacedBy(28.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StatColumn(value = "${book.chapters.size}", label = stringResource(R.string.ab_stat_chapters))
                StatColumn(value = stringResource(R.string.ab_hours_fmt, totalHours), label = stringResource(R.string.ab_stat_hours))
                if (book.hasSyncedText && book.totalPages > 0) {
                    StatColumn(value = "${book.totalPages}", label = stringResource(R.string.ab_stat_pages))
                }
            }

            Spacer(Modifier.height(22.dp))

            // Primary white pill CTA: "Escuchar y leer" or "Escuchar"
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .clip(RoundedCornerShape(26.dp))
                    .background(Color.White)
                    .clickable {
                        scope.launch {
                            val readyBook = if (book.chapters.isEmpty()) {
                                viewModel.repository.ensureBookDetailsAndText(book.id) ?: book
                            } else {
                                book
                            }
                            if (readyBook.chapters.isNotEmpty()) {
                                viewModel.repository.addToShelf(readyBook)
                                playerConnection?.let { conn ->
                                    AudiobookPlaybackHelper.playBook(
                                        playerConnection = conn,
                                        book = readyBook,
                                        startChapterIndex = progress?.chapterIndex ?: 0,
                                        startPositionMs = progress?.positionMs ?: 0L,
                                        speed = progress?.speed ?: 1.0f,
                                    )
                                }
                                navController.navigate("audiobook_reader/${readyBook.id}")
                            }
                        }
                    },
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    painter = painterResource(R.drawable.play),
                    contentDescription = null,
                    tint = Color.Black,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (book.hasSyncedText) {
                        stringResource(R.string.ab_listen_and_read)
                    } else {
                        stringResource(R.string.ab_listen_only)
                    },
                    color = Color.Black,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                )
            }

            Spacer(Modifier.height(10.dp))

            // Secondary row: Descargar & Capítulos
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(Color(0xFF1C1C1E))
                        .clickable(enabled = !allDownloaded && !isDownloading) {
                            viewModel.repository.addToShelf(book)
                            book.chapters.forEach { chapter ->
                                if (chapter.audioUrl.startsWith("http")) {
                                    val mediaId = audiobookChapterMediaId(book.id, chapter.index)
                                    val req = DownloadRequest.Builder(mediaId, chapter.audioUrl.toUri())
                                        .setCustomCacheKey(mediaId)
                                        .setData("${book.title} · ${chapter.title}".toByteArray())
                                        .build()
                                    runCatching {
                                        DownloadService.sendAddDownload(
                                            context,
                                            ExoDownloadService::class.java,
                                            req,
                                            false,
                                        )
                                    }
                                }
                            }
                        },
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        painter = painterResource(
                            if (allDownloaded) R.drawable.offline else R.drawable.download
                        ),
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = when {
                            allDownloaded -> stringResource(R.string.ab_downloaded)
                            isDownloading -> stringResource(R.string.ab_downloading)
                            else -> stringResource(R.string.ab_download)
                        },
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }

                Row(
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(Color(0xFF1C1C1E))
                        .clickable { showChaptersSheet = true },
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.queue_music),
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.ab_chapters),
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }

    if (showChaptersSheet) {
        ModalBottomSheet(
            onDismissRequest = { showChaptersSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = Color(0xFF141416),
            contentColor = Color.White,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 24.dp),
            ) {
                Text(
                    text = stringResource(R.string.ab_chapters),
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    modifier = Modifier.padding(bottom = 12.dp),
                )
                LazyColumn(modifier = Modifier.fillMaxWidth()) {
                    items(book.chapters, key = { it.id }) { chapter ->
                        val isCurrent = progress?.chapterIndex == chapter.index
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    showChaptersSheet = false
                                    viewModel.repository.addToShelf(book)
                                    playerConnection?.let { conn ->
                                        AudiobookPlaybackHelper.playBook(
                                            playerConnection = conn,
                                            book = book,
                                            startChapterIndex = chapter.index,
                                            startPositionMs = 0L,
                                            speed = progress?.speed ?: 1.0f,
                                        )
                                    }
                                    navController.navigate("audiobook_reader/${book.id}")
                                }
                                .padding(vertical = 12.dp, horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "${chapter.index + 1}.",
                                color = if (isCurrent) Color(0xFFE9C98B) else Color(0xFF9A9AA0),
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.width(32.dp),
                            )
                            Text(
                                text = chapter.title,
                                color = if (isCurrent) Color(0xFFE9C98B) else Color.White,
                                fontSize = 14.5.sp,
                                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            if (chapter.durationMs > 0L) {
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = formatDurationMmSs(chapter.durationMs),
                                    color = Color(0xFF9A9AA0),
                                    fontSize = 12.5.sp,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatColumn(value: String, label: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            color = Color.White,
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold,
        )
        Text(
            text = label,
            color = Color(0xFF9A9AA0),
            fontSize = 12.sp,
        )
    }
}

fun formatDurationMmSs(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val h = totalSec / 3600L
    val m = (totalSec % 3600L) / 60L
    val s = totalSec % 60L
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}
