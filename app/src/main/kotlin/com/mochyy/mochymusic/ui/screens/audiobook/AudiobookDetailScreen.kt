package com.mochyy.mochymusic.ui.screens.audiobook

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import com.mochyy.mochymusic.ui.screens.songdna.dnaBottomPadding
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.ui.player.share.item.ItemShare
import com.mochyy.mochymusic.ui.player.share.item.audiobookShareItem
import com.mochyy.mochymusic.audiobook.*
import com.mochyy.mochymusic.podcast.PodcastDirectory
import com.mochyy.mochymusic.podcast.PodcastState
import com.mochyy.mochymusic.podcast.podcastLength
import com.mochyy.mochymusic.radio.LocalRadioColors
import com.mochyy.mochymusic.radio.RadioBackdrop
import com.mochyy.mochymusic.radio.RadioCard
import com.mochyy.mochymusic.radio.RadioIconButton
import com.mochyy.mochymusic.radio.RadioPill
import com.mochyy.mochymusic.radio.radioOffline
import com.mochyy.mochymusic.ui.component.viaje.Viaje3d
import com.mochyy.mochymusic.ui.component.viaje.ViajeBone
import com.mochyy.mochymusic.ui.component.viaje.ViajePhase
import com.mochyy.mochymusic.ui.component.viaje.ViajePill
import com.mochyy.mochymusic.ui.component.viaje.ViajeShade
import com.mochyy.mochymusic.ui.component.viaje.ViajeText
import com.mochyy.mochymusic.ui.component.viaje.ViajeTitle
import com.mochyy.mochymusic.ui.component.viaje.rememberViaje3d
import com.mochyy.mochymusic.ui.component.viaje.viajeLook
import com.mochyy.mochymusic.ui.screens.experiences.rememberReduceMotion
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.text.NumberFormat

@Composable
internal fun AudiobookDetailScreen(bookId: String, navController: NavController) {
    val repository = audiobookRepository()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val launcher = bookLauncher(repository)
    val downloads = rememberBookDownloads()
    val bottom = dnaBottomPadding()
    val favorites by repository.favorites.collectAsState()
    val locale = LocalConfiguration.current.locales[0]
    var book by remember(bookId) { mutableStateOf(repository.knownBook(bookId)) }
    var loading by remember(bookId) { mutableStateOf(true) }
    var error by remember(bookId) { mutableIntStateOf(0) }
    var retry by remember { mutableIntStateOf(0) }
    var descriptionExpanded by rememberSaveable { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var remove by remember { mutableStateOf(false) }

    LaunchedEffect(repository, bookId, retry) {
        repository.load()
        book = repository.knownBook(bookId)
        loading = true
        error = 0
        val result = PodcastDirectory.available { repository.openBook(bookId) }
        val loaded = result.getOrNull()
        if (loaded != null) book = loaded
        else error = if (radioOffline(context)) R.string.book_offline else R.string.book_archive_error
        loading = false
    }

    val selected = book
    // the 3D open book: the story rises from the pages; the cover, the title and the chapters are the book's real ones
    val viaje = rememberViaje3d()
    val ready = viaje.phase == ViajePhase.Ready
    val book3d = viaje.phase != ViajePhase.Failed
    val reduceMotion = rememberReduceMotion()
    val listState = rememberLazyListState()
    val progress by repository.progressMap.collectAsState()
    val heroVisible by remember { derivedStateOf { listState.firstVisibleItemIndex == 0 } }
    LaunchedEffect(ready, selected?.id) {
        if (!ready) return@LaunchedEffect
        val open = selected ?: return@LaunchedEffect
        open.coverUrl?.let { viaje.covers[open.id] = it }
        viaje.call("va('abierto',${JSONObject().put("id", open.id)})")
        viaje.call("cancion(${JSONObject.quote(open.id)})")
    }
    LaunchedEffect(ready, heroVisible) { if (ready) viaje.call("pausa(${!heroVisible})") }
    RadioBackdrop(station = null, modifier = Modifier.fillMaxSize(), artwork = selected?.coverUrl, title = selected?.title) {
        val colors = LocalRadioColors.current
        if (book3d) Viaje3d(
            "audiolibro", viaje, viajeLook(), reduceMotion,
            Modifier.fillMaxSize().graphicsLayer {
                if (listState.firstVisibleItemIndex > 0) alpha = 0f
                else translationY = -listState.firstVisibleItemScrollOffset.toFloat()
            },
        )
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            BookHeader(if (selected == null) stringResource(R.string.ab_tab_audiobooks) else "", navController) {
                Box {
                    RadioIconButton(R.drawable.more_vert, R.string.book_more) { menu = true }
                    DropdownMenu(menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text(stringResource(R.string.ab_retry)) }, onClick = { menu = false; retry++ })
                        if (selected != null) DropdownMenuItem(text = { Text(stringResource(R.string.share)) }, onClick = {
                            menu = false
                            ItemShare.open(audiobookShareItem(selected))
                        })
                        if (selected != null && selected.chapters.any {
                                AudiobookDownloads.target(context, selected.id, it.id).isFile
                            }) {
                            DropdownMenuItem(text = { Text(stringResource(R.string.book_remove_download)) }, onClick = {
                                menu = false
                                remove = true
                            })
                        }
                        DropdownMenuItem(text = { Text(stringResource(R.string.book_library)) }, onClick = {
                            menu = false
                            navController.navigate("audiobooks/library")
                        })
                    }
                }
            }
            LazyColumn(
                Modifier.fillMaxSize(),
                state = listState,
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = bottom + 16.dp),
            ) {
                if (book3d) item(key = "hero") {
                    BookHero(
                        height = (LocalConfiguration.current.screenHeightDp.dp - 80.dp - bottom - 120.dp).coerceAtLeast(400.dp),
                        book = selected,
                        progress = selected?.let { progress[it.id] },
                        onPlay = { selected?.let { launcher.play(it) } },
                    )
                }
                if (selected != null) {
                    item {
                        if (!book3d) Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                            BookCover(selected.title, selected.author, selected.coverUrl, width = 140.dp)
                            Text(selected.title, Modifier.padding(top = 14.dp), fontSize = 23.sp, fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center, maxLines = 3, overflow = TextOverflow.Ellipsis)
                            val byline = when {
                                selected.narrator.isBlank() -> selected.author
                                selected.author.isBlank() -> selected.narrator
                                else -> stringResource(R.string.ab_narrated_by, selected.author, selected.narrator)
                            }
                            if (byline.isNotBlank()) Text(byline, color = colors.secondary, fontSize = 14.sp, textAlign = TextAlign.Center)
                        }
                        RadioCard(Modifier.fillMaxWidth().padding(top = 14.dp), RoundedCornerShape(20.dp), artwork = selected.coverUrl,
                            title = selected.title) {
                            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 12.dp)) {
                                BookFact(stringResource(R.string.book_duration),
                                    selected.totalDurationMs.takeIf { it > 0L }?.let { podcastLength(it) } ?: "—")
                                BookFact(stringResource(R.string.ab_stat_chapters), selected.chapters.size.toString())
                                BookFact(stringResource(R.string.book_language), bookLanguageLabel(selected))
                                selected.rating?.let { rating ->
                                    val formatted = NumberFormat.getNumberInstance(locale).apply { maximumFractionDigits = 1 }.format(rating)
                                    BookFact(stringResource(R.string.book_rating), "$formatted ★")
                                }
                            }
                        }
                        Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (!book3d) Button(
                                onClick = { launcher.play(selected) }, enabled = selected.chapters.isNotEmpty(),
                                modifier = Modifier.weight(1f).height(46.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = colors.text,
                                    contentColor = if (colors.text == androidx.compose.ui.graphics.Color.White)
                                        androidx.compose.ui.graphics.Color.Black else androidx.compose.ui.graphics.Color.White),
                                contentPadding = PaddingValues(horizontal = 6.dp),
                            ) { Text(stringResource(R.string.ab_listen_only), fontWeight = FontWeight.Bold, maxLines = 1) }
                            if (selected.chapters.isNotEmpty()) BookDownloadButton(selected, repository, downloads)
                            val favorite = selected.id in favorites
                            val likeTarget = com.mochyy.mochymusic.ui.player.rememberLikeTarget()
                            RadioIconButton(
                                icon = if (favorite) R.drawable.favorite else R.drawable.favorite_border,
                                description = if (favorite) R.string.book_favorite_remove else R.string.book_favorite_add,
                                modifier = likeTarget.modifier,
                            ) {
                                likeTarget.like(favorite) {
                                    scope.launch {
                                        if (PodcastDirectory.available { repository.toggleFavorite(selected) }.isFailure) {
                                            context.bookToast(R.string.book_play_error)
                                        }
                                    }
                                }
                            }
                        }
                        if (!selected.description.isNullOrBlank()) {
                            Text(selected.description, Modifier.padding(top = 12.dp).clickable {
                                descriptionExpanded = !descriptionExpanded
                            }, color = colors.secondary, fontSize = 13.sp, lineHeight = 18.sp,
                                maxLines = if (descriptionExpanded) Int.MAX_VALUE else 2, overflow = TextOverflow.Ellipsis)
                            if (!descriptionExpanded && selected.description.length > 95) {
                                Text(stringResource(R.string.book_more), Modifier.clickable { descriptionExpanded = true },
                                    fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                        if (selected.chapters.isNotEmpty()) Text(stringResource(R.string.ab_chapters),
                            Modifier.padding(top = 14.dp), fontSize = 17.sp, fontWeight = FontWeight.Bold)
                        else if (!loading && error == 0) PodcastState(R.string.book_no_audio)
                    }
                    items(selected.chapters, key = { it.id }) { chapter ->
                        Row(Modifier.fillMaxWidth().heightIn(min = 50.dp).clip(RoundedCornerShape(12.dp))
                            .clickable { launcher.play(selected, chapter.index, 0L) }.padding(vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text((chapter.index + 1).toString(), Modifier.width(24.dp), fontSize = 13.sp, color = colors.secondary)
                            Column(Modifier.weight(1f)) {
                                Text(chapter.title, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                                if (chapter.durationMs > 0) Text(podcastLength(chapter.durationMs),
                                    fontSize = 12.sp, color = colors.secondary)
                            }
                            RadioIconButton(R.drawable.play, R.string.book_play, tint = colors.secondary) {
                                launcher.play(selected, chapter.index, 0L)
                            }
                        }
                    }
                }
                if (loading || error != 0) item { BookMessage(loading, error) { retry++ } }
            }
        }
        if (remove && selected != null) RemoveBookDownload(selected) { remove = false }
    }
}

/** The first screen of the detail over the 3D open book: title, who wrote it, how long it is, and one button to listen. */
@Composable
private fun BookHero(height: Dp, book: Audiobook?, progress: AudiobookProgress?, onPlay: () -> Unit) {
    val colors = LocalRadioColors.current
    Box(Modifier.fillMaxWidth().height(height)) {
        ViajeShade(300.dp, Modifier.align(Alignment.BottomCenter))
        Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(bottom = 8.dp)) {
            if (book == null) {
                ViajeBone(Modifier.fillMaxWidth(0.6f).height(40.dp))
                ViajeBone(Modifier.padding(top = 12.dp).fillMaxWidth(0.8f).height(14.dp))
                ViajeBone(Modifier.padding(top = 18.dp).fillMaxWidth().height(56.dp))
            } else {
                ViajeTitle(book.title, size = 44)
                val byline = when {
                    book.narrator.isBlank() -> book.author
                    book.author.isBlank() -> book.narrator
                    else -> stringResource(R.string.ab_narrated_by, book.author, book.narrator)
                }
                val count = book.chapters.size.takeIf { it > 0 } ?: book.catalogChapterCount ?: 0
                val line = listOfNotNull(
                    byline.takeIf { it.isNotBlank() },
                    count.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.audiolibro_viaje_chapters, it, it) },
                    book.totalDurationMs.takeIf { it > 0L }?.let { podcastLength(it) },
                ).joinToString(" · ")
                if (line.isNotBlank()) ViajeText(line, Modifier.padding(top = 6.dp), size = 15, color = colors.secondary, maxLines = 3)
                val chapter = progress?.takeIf { !it.finished }?.chapterIn(book)?.takeIf { it > 0 }
                ViajePill(
                    if (chapter != null) stringResource(R.string.audiolibro_viaje_resume, chapter + 1) else stringResource(R.string.ab_listen_only),
                    onPlay, Modifier.padding(top = 16.dp).fillMaxWidth(), icon = R.drawable.play, main = true, enabled = book.chapters.isNotEmpty(),
                )
            }
        }
    }
}

@Composable
private fun RowScope.BookFact(label: String, value: String) {
    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(label, color = LocalRadioColors.current.secondary, fontSize = 12.sp, maxLines = 1)
    }
}

@Composable
internal fun BookDownloadButton(book: Audiobook, repository: AudiobookRepository, downloads: BookDownloadsState) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val colors = LocalRadioColors.current
    val pending = downloads.pending(book.id)
    val complete = downloads.downloaded(book)
    val finished = downloads.count(book)
    var remove by remember(book.id) { mutableStateOf(false) }
    val label = when {
        complete -> stringResource(R.string.ab_downloaded)
        pending && finished > 0 -> stringResource(R.string.book_download_count, finished, book.chapters.size)
        pending -> stringResource(R.string.ab_downloading)
        else -> stringResource(R.string.ab_download)
    }
    val exists = book.chapters.any { AudiobookDownloads.target(context, book.id, it.id).isFile }
    when {
        complete && !exists -> Text(label, color = colors.secondary, fontSize = 12.sp)
        else -> RadioPill(label, icon = when {
            pending -> R.drawable.close
            complete -> R.drawable.check
            else -> R.drawable.download
        }) {
            if (pending) AudiobookDownloads.cancel(context, book.id)
            else if (complete) remove = true
            else scope.launch {
                if (PodcastDirectory.available { AudiobookDownloads.enqueue(context, book, repository) }.isFailure) {
                    context.bookToast(R.string.book_download_failed)
                }
            }
        }
    }
    if (remove) RemoveBookDownload(book) { remove = false }
}

@Composable
private fun RemoveBookDownload(book: Audiobook, close: () -> Unit) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = close,
        title = { Text(stringResource(R.string.book_remove_download)) },
        text = { Text(book.title) },
        confirmButton = {
            TextButton(onClick = {
                AudiobookDownloads.cancel(context, book.id)
                scope.launch { AudiobookDownloads.remove(context, book); close() }
            }) { Text(stringResource(R.string.book_remove_download)) }
        },
        dismissButton = { TextButton(onClick = close) { Text(stringResource(R.string.book_cancel)) } },
    )
}
