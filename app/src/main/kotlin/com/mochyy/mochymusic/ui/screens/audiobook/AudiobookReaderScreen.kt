package com.mochyy.mochymusic.ui.screens.audiobook

import android.app.Activity
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateOffsetAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.navigation.NavController
import com.mochyy.mochymusic.LocalHideAppChrome
import com.mochyy.mochymusic.LocalHideMusicMiniPlayer
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.audiobook.Audiobook
import com.mochyy.mochymusic.audiobook.AudiobookChapter
import com.mochyy.mochymusic.audiobook.AudiobookPlaybackHelper
import com.mochyy.mochymusic.audiobook.AudiobookRepository
import com.mochyy.mochymusic.audiobook.AudiobookSentence
import com.mochyy.mochymusic.audiobook.AudiobookSyncEngine
import com.mochyy.mochymusic.audiobook.ReadingLightMode
import com.mochyy.mochymusic.audiobook.SleepTimerMode
import com.mochyy.mochymusic.audiobook.SyncType
import com.mochyy.mochymusic.audiobook.parseAudiobookBookId
import com.mochyy.mochymusic.audiobook.parseAudiobookChapterIndex
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import javax.inject.Inject

private val PaperTop = Color(0xFFF6EFE1)
private val PaperMid = Color(0xFFEDE2CC)
private val PaperBottom = Color(0xFFE4D6BC)
private val PaperNightBase = Color(0xFFF4EEE2)
private val TrayPaper = Color(0xFFF3EADA)
private val TrayPill = Color(0xFFE6D9C1)
private val InkRead = Color(0xFF2B2118)
private val InkUpcoming = Color(0xFFA8977D)
private val InkHeaderSub = Color(0xFF8A7356)
private val InkTraySub = Color(0xFF7A6548)
private val HighlightAmber = Color(0xFFF0BE50).copy(alpha = 0.42f)
private val BookmarkRed = Color(0xFF9B2B23)
private val NightFooterColor = Color(0xFFCFC4AE)

@HiltViewModel
class AudiobookReaderViewModel @Inject constructor(
    val repository: AudiobookRepository,
) : ViewModel() {
    val userShelf = repository.userShelf
    val librivoxCatalog = repository.librivoxCatalog
    val progressMap = repository.progressMap
    val prefs = repository.prefs
    val sleepTimer = repository.sleepTimer
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AudiobookReaderScreen(
    bookId: String,
    navController: NavController,
    viewModel: AudiobookReaderViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val playerConnection = LocalPlayerConnection.current
    val hideAppChrome = LocalHideAppChrome.current
    val hideMiniPlayer = LocalHideMusicMiniPlayer.current

    // Hide bottom navigation bar and mini player while the reading sheet is open
    DisposableEffect(Unit) {
        hideAppChrome.value = true
        hideMiniPlayer.value = true
        onDispose {
            hideAppChrome.value = false
            hideMiniPlayer.value = false
        }
    }

    val shelf by viewModel.userShelf.collectAsState()
    val catalog by viewModel.librivoxCatalog.collectAsState()
    val englishCatalog by viewModel.repository.englishCatalog.collectAsState()
    val progressMap by viewModel.progressMap.collectAsState()
    val prefs by viewModel.prefs.collectAsState()
    val sleepTimer by viewModel.sleepTimer.collectAsState()

    val book: Audiobook? = remember(bookId, shelf, catalog, englishCatalog) {
        shelf.firstOrNull { it.id == bookId }
            ?: catalog.firstOrNull { it.id == bookId }
            ?: englishCatalog.firstOrNull { it.id == bookId }
    }

    val isDarkApp = isSystemInDarkTheme()
    val isNightMode = when (prefs.readingLightMode) {
        ReadingLightMode.AUTO -> isDarkApp
        ReadingLightMode.ALWAYS -> true
        ReadingLightMode.NEVER -> false
    }

    // Status bar ink: dark icons in day mode, light icons in night mode
    DisposableEffect(isNightMode) {
        val window = (context as? Activity)?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        val prev = controller?.isAppearanceLightStatusBars
        controller?.isAppearanceLightStatusBars = !isNightMode
        onDispose {
            if (prev != null) controller.isAppearanceLightStatusBars = prev
        }
    }

    val reduceMotion = remember(context) {
        runCatching {
            Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
        }.getOrDefault(false)
    }

    if (book == null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(PaperTop),
            contentAlignment = Alignment.Center,
        ) {
            Text(text = "Audiobook not found", color = InkRead)
        }
        return
    }

    val savedProgress = progressMap[book.id]
    val isPlaying by playerConnection?.isPlaying?.collectAsState() ?: remember { mutableStateOf(false) }

    // Live playback position & chapter index polling
    var liveChapterIndex by remember(book.id) { mutableIntStateOf(savedProgress?.chapterIndex ?: 0) }
    var livePositionMs by remember(book.id) { mutableLongStateOf(savedProgress?.positionMs ?: 0L) }
    var liveDurationMs by remember(book.id) {
        mutableLongStateOf(book.chapters.getOrNull(savedProgress?.chapterIndex ?: 0)?.durationMs ?: 0L)
    }
    var playbackSpeed by remember(book.id) { mutableFloatStateOf(savedProgress?.speed ?: 1.0f) }

    LaunchedEffect(playerConnection, book.id) {
        val conn = playerConnection ?: return@LaunchedEffect
        var tick = 0
        while (true) {
            val item = conn.player.currentMediaItem
            if (parseAudiobookBookId(item?.mediaId) == book.id) {
                val chIdx = parseAudiobookChapterIndex(item?.mediaId) ?: conn.player.currentMediaItemIndex
                val pos = conn.player.currentPosition.coerceAtLeast(0L)
                val dur = conn.player.duration.takeIf { it > 0L }
                    ?: book.chapters.getOrNull(chIdx)?.durationMs ?: 0L
                liveChapterIndex = chIdx.coerceIn(0, book.chapters.lastIndex.coerceAtLeast(0))
                livePositionMs = pos
                liveDurationMs = dur
                playbackSpeed = conn.player.playbackParameters.speed

                // Save progress every ~2 seconds while playing
                if (tick % 8 == 0 && conn.player.isPlaying) {
                    viewModel.repository.saveProgress(book.id, liveChapterIndex, pos, playbackSpeed)
                }

                // Sleep timer countdown & smooth fade-out
                val timer = sleepTimer
                if (timer is SleepTimerMode.Minutes && System.currentTimeMillis() >= timer.endsAtMs) {
                    viewModel.repository.setSleepTimer(null)
                    val p = conn.player
                    val originalVol = p.volume
                    for (step in 1..10) {
                        p.volume = originalVol * (1f - step / 10f)
                        delay(180)
                    }
                    p.pause()
                    p.volume = originalVol
                }
            }
            tick++
            delay(250)
        }
    }

    // Handle EndOfChapter sleep timer on chapter transition
    var previousChapterForSleep by remember { mutableIntStateOf(liveChapterIndex) }
    LaunchedEffect(liveChapterIndex) {
        if (liveChapterIndex != previousChapterForSleep) {
            if (sleepTimer is SleepTimerMode.EndOfChapter) {
                viewModel.repository.setSleepTimer(null)
                playerConnection?.player?.let { p ->
                    val originalVol = p.volume
                    for (step in 1..10) {
                        p.volume = originalVol * (1f - step / 10f)
                        delay(150)
                    }
                    p.pause()
                    p.volume = originalVol
                }
            }
            previousChapterForSleep = liveChapterIndex
        }
    }

    val chapter: AudiobookChapter? = book.chapters.getOrNull(liveChapterIndex)
    val sentences = chapter?.sentences.orEmpty()
    val activeSentenceIdx = remember(sentences, livePositionMs) {
        AudiobookSyncEngine.findActiveSentenceIndex(sentences, livePositionMs)
    }
    val activeWordIdx = remember(sentences, activeSentenceIdx, livePositionMs, book.syncType) {
        if (book.syncType == SyncType.EXACT_SMIL && activeSentenceIdx in sentences.indices) {
            AudiobookSyncEngine.findActiveWordIndex(sentences[activeSentenceIdx], livePositionMs)
        } else {
            -1
        }
    }

    // UI overlays state
    var showTray by remember { mutableStateOf(false) }
    var lastInteractionMs by remember { mutableLongStateOf(0L) }
    var showChaptersSheet by remember { mutableStateOf(false) }
    var showSpeedSheet by remember { mutableStateOf(false) }
    var showSleepSheet by remember { mutableStateOf(false) }
    var reanchorMode by remember { mutableStateOf(false) }
    var showApproxNotice by remember(book.id, savedProgress?.approxBannerShown) {
        mutableStateOf(book.syncType == SyncType.APPROXIMATE_GUTENBERG && savedProgress?.approxBannerShown != true)
    }

    // Auto-hide controls tray after 3 seconds of inactivity
    LaunchedEffect(showTray, lastInteractionMs) {
        if (showTray) {
            delay(3000)
            showTray = false
        }
    }

    val listState = rememberLazyListState()
    val paragraphs = remember(sentences) {
        sentences.groupBy { it.paragraphIndex }.toSortedMap().entries.map { it.key to it.value }
    }

    // Track root coordinates of the active sentence for Night Mode spotlight & auto-page scroll
    val paragraphTops = remember { mutableStateMapOf<Int, Float>() }
    var activeSentenceCenterInRoot by remember { mutableStateOf(Offset(540f, 1100f)) }

    // Auto-scroll when active sentence paragraph moves out of comfortable view
    LaunchedEffect(activeSentenceIdx) {
        if (activeSentenceIdx < 0) return@LaunchedEffect
        val activeParaIdx = sentences.getOrNull(activeSentenceIdx)?.paragraphIndex ?: return@LaunchedEffect
        val itemIdx = paragraphs.indexOfFirst { it.first == activeParaIdx }
        if (itemIdx >= 0) {
            val visible = listState.layoutInfo.visibleItemsInfo
            val found = visible.firstOrNull { it.index == itemIdx + 1 }
            val viewportHeight = listState.layoutInfo.viewportEndOffset
            if (found == null || found.offset > viewportHeight * 0.72f || found.offset < 0) {
                if (reduceMotion) {
                    listState.scrollToItem((itemIdx + 1).coerceAtLeast(0))
                } else {
                    listState.animateScrollToItem((itemIdx + 1).coerceAtLeast(0))
                }
            }
        }
    }

    val animatedFocusCenter by animateOffsetAsState(
        targetValue = activeSentenceCenterInRoot,
        animationSpec = if (reduceMotion) snap() else tween(durationMillis = 600),
        label = "nightSpotlightCenter",
    )

    val chapterProgress = remember(livePositionMs, liveDurationMs) {
        if (liveDurationMs > 0L) (livePositionMs.toFloat() / liveDurationMs.toFloat()).coerceIn(0f, 1f) else 0f
    }

    val statusPad = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navPad = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val density = LocalDensity.current

    fun seekToMs(targetMs: Long) {
        val conn = playerConnection ?: return
        val item = conn.player.currentMediaItem
        if (parseAudiobookBookId(item?.mediaId) != book.id) {
            AudiobookPlaybackHelper.playBook(conn, book, liveChapterIndex, targetMs, playbackSpeed)
        } else {
            conn.player.seekTo(targetMs.coerceAtLeast(0L))
        }
        livePositionMs = targetMs.coerceAtLeast(0L)
        viewModel.repository.saveProgress(book.id, liveChapterIndex, livePositionMs, playbackSpeed)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                var totalDrag = 0f
                detectVerticalDragGestures(
                    onDragStart = { totalDrag = 0f },
                    onVerticalDrag = { _, dragAmount ->
                        totalDrag += dragAmount
                        if (totalDrag > 160f) {
                            viewModel.repository.saveProgress(book.id, liveChapterIndex, livePositionMs, playbackSpeed)
                            navController.popBackStack()
                        }
                    },
                )
            }
            .pointerInput(Unit) {
                detectTapGestures {
                    showTray = !showTray
                    lastInteractionMs = System.currentTimeMillis()
                }
            }
    ) {
        // Paper background
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    if (isNightMode) {
                        Brush.verticalGradient(listOf(PaperNightBase, PaperNightBase))
                    } else {
                        Brush.verticalGradient(listOf(PaperTop, PaperMid, PaperBottom))
                    }
                )
        )

        // Right-edge stacked page lines (7dp wide)
        Canvas(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .width(7.dp)
                .fillMaxHeight()
        ) {
            var x = 0f
            val stripe = 1.dp.toPx()
            var dark = true
            while (x < size.width) {
                drawRect(
                    color = if (dark) Color(0xFFD9CBB0) else Color(0xFFEFE5D2),
                    topLeft = Offset(x, 0f),
                    size = Size(stripe, size.height),
                )
                x += stripe
                dark = !dark
            }
        }

        // Main reading content + night spotlight (excludes controls tray & footer so they stay readable)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawWithContent {
                    drawContent()
                    if (isNightMode && book.hasSyncedText && sentences.isNotEmpty()) {
                        val center = animatedFocusCenter
                        val ovalRadius = size.width * 0.48f
                        val nightBrush = Brush.radialGradient(
                            0.00f to Color(0xFFFFD696).copy(alpha = 0.10f),
                            0.45f to Color(0xFF0E0B08).copy(alpha = 0.0f),
                            0.75f to Color(0xFF0E0B08).copy(alpha = 0.78f),
                            1.00f to Color(0xFF0A0806).copy(alpha = 0.95f),
                            center = center,
                            radius = ovalRadius,
                        )
                        withTransform({
                            scale(scaleX = 1.35f, scaleY = 0.36f, pivot = center)
                        }) {
                            drawRect(
                                brush = nightBrush,
                                topLeft = Offset(-size.width * 2f, -size.height * 4f),
                                size = Size(size.width * 5f, size.height * 9f),
                            )
                        }
                    }
                }
        ) {
            if (book.hasSyncedText && sentences.isNotEmpty()) {
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(
                    top = statusPad + 54.dp,
                    bottom = navPad + 72.dp,
                    start = 30.dp,
                    end = 34.dp,
                ),
                modifier = Modifier.fillMaxSize(),
            ) {
                item(key = "chapter_header") {
                    Column(modifier = Modifier.padding(bottom = 22.dp, end = 40.dp)) {
                        Text(
                            text = stringResource(R.string.ab_chapter_short, liveChapterIndex + 1),
                            fontFamily = FontFamily.Serif,
                            fontStyle = FontStyle.Italic,
                            fontSize = 14.sp,
                            color = InkHeaderSub,
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = chapter?.title.orEmpty(),
                            fontFamily = FontFamily.Serif,
                            fontWeight = FontWeight.Normal,
                            fontSize = 21.sp,
                            lineHeight = 26.sp,
                            color = InkRead,
                        )
                    }
                }

                itemsIndexed(paragraphs, key = { _, (pIdx, _) -> "p_$pIdx" }) { listIdx, (pIdx, paraSentences) ->
                    val isFirstParagraph = listIdx == 0
                    ParagraphBlock(
                        sentences = paraSentences,
                        allSentences = sentences,
                        activeSentenceIdx = activeSentenceIdx,
                        activeWordIdx = activeWordIdx,
                        isFirstParagraph = isFirstParagraph,
                        onTapSentence = { sentenceIdx, sentence ->
                            if (reanchorMode) {
                                viewModel.repository.reanchorSentence(
                                    bookId = book.id,
                                    chapterIndex = liveChapterIndex,
                                    sentenceIndex = sentenceIdx,
                                    positionMs = livePositionMs,
                                )
                                reanchorMode = false
                            } else {
                                seekToMs(sentence.startMs)
                            }
                        },
                        onActiveSentenceBounds = { boxCenterInPara ->
                            val paraTop = paragraphTops[pIdx] ?: 0f
                            val widthMid = with(density) { 195.dp.toPx() }
                            activeSentenceCenterInRoot = Offset(
                                x = boxCenterInPara.x.takeIf { it > 0f } ?: widthMid,
                                y = paraTop + boxCenterInPara.y,
                            )
                        },
                        onTapBackground = {
                            showTray = !showTray
                            lastInteractionMs = System.currentTimeMillis()
                        },
                        modifier = Modifier
                            .onGloballyPositioned { coords ->
                                paragraphTops[pIdx] = coords.positionInRoot().y
                            }
                            .padding(bottom = 10.dp),
                    )
                }
            }
        } else {
            // Audio-only mode: same paper sheet with large cover and chapter list
            LazyColumn(
                contentPadding = PaddingValues(
                    top = statusPad + 48.dp,
                    bottom = navPad + 72.dp,
                    start = 28.dp,
                    end = 28.dp,
                ),
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxSize(),
            ) {
                item(key = "audio_only_cover") {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 24.dp),
                    ) {
                        BookCover(
                            title = book.title,
                            author = book.author,
                            coverUrl = book.coverUrl,
                            width = 148.dp,
                        )
                        Spacer(Modifier.height(18.dp))
                        Text(
                            text = book.title,
                            fontFamily = FontFamily.Serif,
                            fontSize = 20.sp,
                            color = InkRead,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = book.author,
                            fontFamily = FontFamily.Serif,
                            fontStyle = FontStyle.Italic,
                            fontSize = 14.sp,
                            color = InkHeaderSub,
                        )
                    }
                }
                itemsIndexed(book.chapters, key = { _, ch -> ch.id }) { idx, ch ->
                    val current = idx == liveChapterIndex
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (current) HighlightAmber else Color.Transparent)
                            .clickable {
                                playerConnection?.let { conn ->
                                    AudiobookPlaybackHelper.playBook(conn, book, idx, 0L, playbackSpeed)
                                }
                                liveChapterIndex = idx
                                livePositionMs = 0L
                            }
                            .padding(horizontal = 12.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "${idx + 1}.",
                            fontFamily = FontFamily.Serif,
                            fontSize = 15.sp,
                            color = InkHeaderSub,
                            modifier = Modifier.width(30.dp),
                        )
                        Text(
                            text = ch.title,
                            fontFamily = FontFamily.Serif,
                            fontSize = 15.5.sp,
                            color = InkRead,
                            fontWeight = if (current) FontWeight.Bold else FontWeight.Normal,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        if (ch.durationMs > 0L) {
                            Text(
                                text = formatDurationMmSs(ch.durationMs),
                                fontFamily = FontFamily.Serif,
                                fontSize = 13.sp,
                                color = InkHeaderSub,
                            )
                        }
                    }
                }
            }
        }
        }

        // Red bookmark ribbon top-right (height scales with chapter progress)
        val ribbonHeightDp = 54.dp + (120.dp * chapterProgress)
        Canvas(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(end = 46.dp)
                .width(14.dp)
                .height(ribbonHeightDp)
        ) {
            val w = size.width
            val h = size.height
            val path = Path().apply {
                moveTo(0f, 0f)
                lineTo(w, 0f)
                lineTo(w, h)
                lineTo(w / 2f, h - 10.dp.toPx())
                lineTo(0f, h)
                close()
            }
            drawPath(path = path, color = BookmarkRed)
        }

        // One-time "Approximate sync" notice & "Voice is here" re-anchor pill
        if (book.syncType == SyncType.APPROXIMATE_GUTENBERG && (showApproxNotice || reanchorMode)) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = statusPad + 12.dp, start = 20.dp, end = 68.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(TrayPaper.copy(alpha = 0.96f))
                    .clickable {
                        if (showApproxNotice) {
                            showApproxNotice = false
                            viewModel.repository.markApproxBannerShown(book.id)
                        }
                        if (reanchorMode) reanchorMode = false
                    }
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (reanchorMode) {
                        stringResource(R.string.ab_voice_is_here_hint)
                    } else {
                        stringResource(R.string.ab_approx_sync_notice)
                    },
                    fontFamily = FontFamily.Serif,
                    fontSize = 12.5.sp,
                    color = InkRead,
                )
            }
        }

        // Bottom italic footer ("pág. N · cap. N · 1.25×" or sleep timer)
        val currentPageEst = remember(liveChapterIndex, chapterProgress, chapter) {
            val pagesBefore = book.chapters.take(liveChapterIndex).sumOf { it.pageCountEstimate }
            val inChapter = ((chapter?.pageCountEstimate ?: 1) * chapterProgress).toInt()
            (pagesBefore + inChapter + 1).coerceAtLeast(1)
        }
        val footerText = when (val t = sleepTimer) {
            is SleepTimerMode.Minutes -> {
                val mins = ((t.endsAtMs - System.currentTimeMillis()) / 60_000L).coerceAtLeast(1L).toInt()
                stringResource(R.string.ab_footer_sleep_in, mins)
            }
            is SleepTimerMode.EndOfChapter -> stringResource(R.string.ab_footer_sleep_chapter)
            null -> stringResource(
                R.string.ab_footer_page_cap_speed,
                currentPageEst,
                liveChapterIndex + 1,
                "${playbackSpeed}×",
            )
        }

        if (!showTray) {
            Text(
                text = footerText,
                fontFamily = FontFamily.Serif,
                fontStyle = FontStyle.Italic,
                fontSize = 13.sp,
                color = if (isNightMode) NightFooterColor else InkHeaderSub,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = navPad + 22.dp),
            )
        }

        // Screen 5: Tap-to-reveal paper controls tray (#F3EADA, 30dp corners)
        AnimatedVisibility(
            visible = showTray,
            enter = fadeIn(tween(180)) + slideInVertically(tween(220)) { it / 2 },
            exit = fadeOut(tween(180)) + slideOutVertically(tween(200)) { it / 2 },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(start = 10.dp, end = 10.dp, bottom = navPad + 14.dp),
        ) {
            ReaderControlsTray(
                chapterIndex = liveChapterIndex,
                positionMs = livePositionMs,
                durationMs = liveDurationMs,
                isPlaying = isPlaying,
                speed = playbackSpeed,
                isApproximate = book.syncType == SyncType.APPROXIMATE_GUTENBERG,
                onInteract = { lastInteractionMs = System.currentTimeMillis() },
                onSeek = { ms ->
                    lastInteractionMs = System.currentTimeMillis()
                    seekToMs(ms)
                },
                onSkipBack15 = {
                    lastInteractionMs = System.currentTimeMillis()
                    seekToMs(livePositionMs - 15_000L)
                },
                onTogglePlayPause = {
                    lastInteractionMs = System.currentTimeMillis()
                    val conn = playerConnection ?: return@ReaderControlsTray
                    if (parseAudiobookBookId(conn.player.currentMediaItem?.mediaId) != book.id) {
                        AudiobookPlaybackHelper.playBook(conn, book, liveChapterIndex, livePositionMs, playbackSpeed)
                    } else {
                        if (conn.player.isPlaying) {
                            conn.player.pause()
                            viewModel.repository.saveProgress(book.id, liveChapterIndex, livePositionMs, playbackSpeed)
                        } else {
                            conn.player.play()
                        }
                    }
                },
                onSkipForward30 = {
                    lastInteractionMs = System.currentTimeMillis()
                    seekToMs(livePositionMs + 30_000L)
                },
                onOpenSpeed = {
                    lastInteractionMs = System.currentTimeMillis()
                    showSpeedSheet = true
                },
                onOpenIndex = {
                    lastInteractionMs = System.currentTimeMillis()
                    showChaptersSheet = true
                },
                onOpenSleep = {
                    lastInteractionMs = System.currentTimeMillis()
                    showSleepSheet = true
                },
                onVoiceIsHere = {
                    showTray = false
                    reanchorMode = true
                },
            )
        }
    }

    if (showChaptersSheet) {
        ModalBottomSheet(
            onDismissRequest = { showChaptersSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = TrayPaper,
            contentColor = InkRead,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 24.dp),
            ) {
                Text(
                    text = stringResource(R.string.ab_chapters),
                    fontFamily = FontFamily.Serif,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold,
                    color = InkRead,
                    modifier = Modifier.padding(bottom = 12.dp),
                )
                LazyColumn(modifier = Modifier.fillMaxWidth()) {
                    itemsIndexed(book.chapters, key = { _, ch -> ch.id }) { idx, ch ->
                        val active = idx == liveChapterIndex
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (active) HighlightAmber else Color.Transparent)
                                .clickable {
                                    showChaptersSheet = false
                                    playerConnection?.let { conn ->
                                        AudiobookPlaybackHelper.playBook(conn, book, idx, 0L, playbackSpeed)
                                    }
                                    liveChapterIndex = idx
                                    livePositionMs = 0L
                                }
                                .padding(horizontal = 10.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "${idx + 1}.",
                                fontFamily = FontFamily.Serif,
                                fontSize = 14.sp,
                                color = InkHeaderSub,
                                modifier = Modifier.width(30.dp),
                            )
                            Text(
                                text = ch.title,
                                fontFamily = FontFamily.Serif,
                                fontSize = 15.sp,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                                color = InkRead,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        }
    }

    if (showSpeedSheet) {
        ModalBottomSheet(
            onDismissRequest = { showSpeedSheet = false },
            containerColor = TrayPaper,
            contentColor = InkRead,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
            ) {
                Text(
                    text = stringResource(R.string.ab_speed_title),
                    fontFamily = FontFamily.Serif,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = InkRead,
                )
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf(0.8f, 1.0f, 1.25f, 1.5f, 2.0f).forEach { spd ->
                        val selected = kotlin.math.abs(playbackSpeed - spd) < 0.05f
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(40.dp)
                                .clip(RoundedCornerShape(20.dp))
                                .background(if (selected) InkRead else TrayPill)
                                .clickable {
                                    playbackSpeed = spd
                                    playerConnection?.player?.setPlaybackSpeed(spd)
                                    viewModel.repository.saveProgress(book.id, liveChapterIndex, livePositionMs, spd)
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "${spd}×",
                                color = if (selected) TrayPaper else InkRead,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(20.dp))
                Text(
                    text = stringResource(R.string.ab_reading_light),
                    fontFamily = FontFamily.Serif,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = InkRead,
                )
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val modes = listOf(
                        ReadingLightMode.AUTO to R.string.ab_reading_light_auto,
                        ReadingLightMode.ALWAYS to R.string.ab_reading_light_always,
                        ReadingLightMode.NEVER to R.string.ab_reading_light_never,
                    )
                    modes.forEach { (mode, labelRes) ->
                        val selected = prefs.readingLightMode == mode
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(38.dp)
                                .clip(RoundedCornerShape(19.dp))
                                .background(if (selected) InkRead else TrayPill)
                                .clickable { viewModel.repository.setReadingLightMode(mode) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = stringResource(labelRes),
                                color = if (selected) TrayPaper else InkRead,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            }
        }
    }

    if (showSleepSheet) {
        ModalBottomSheet(
            onDismissRequest = { showSleepSheet = false },
            containerColor = TrayPaper,
            contentColor = InkRead,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(R.string.ab_sleep_title),
                    fontFamily = FontFamily.Serif,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = InkRead,
                    modifier = Modifier.padding(bottom = 6.dp),
                )
                SleepOptionRow(
                    label = stringResource(R.string.ab_sleep_off),
                    selected = sleepTimer == null,
                    onClick = {
                        viewModel.repository.setSleepTimer(null)
                        showSleepSheet = false
                    },
                )
                listOf(15, 30, 60).forEach { mins ->
                    val selected = (sleepTimer as? SleepTimerMode.Minutes)?.minutes == mins
                    SleepOptionRow(
                        label = stringResource(R.string.ab_sleep_minutes, mins),
                        selected = selected,
                        onClick = {
                            viewModel.repository.setSleepTimer(
                                SleepTimerMode.Minutes(mins, System.currentTimeMillis() + mins * 60_000L)
                            )
                            showSleepSheet = false
                        },
                    )
                }
                SleepOptionRow(
                    label = stringResource(R.string.ab_sleep_end_chapter),
                    selected = sleepTimer is SleepTimerMode.EndOfChapter,
                    onClick = {
                        viewModel.repository.setSleepTimer(SleepTimerMode.EndOfChapter)
                        showSleepSheet = false
                    },
                )
            }
        }
    }
}

@Composable
private fun SleepOptionRow(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) HighlightAmber else TrayPill.copy(alpha = 0.6f))
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            fontFamily = FontFamily.Serif,
            fontSize = 15.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = InkRead,
        )
    }
}

@Composable
private fun ParagraphBlock(
    sentences: List<AudiobookSentence>,
    allSentences: List<AudiobookSentence>,
    activeSentenceIdx: Int,
    activeWordIdx: Int,
    isFirstParagraph: Boolean,
    onTapSentence: (Int, AudiobookSentence) -> Unit,
    onActiveSentenceBounds: (Offset) -> Unit,
    onTapBackground: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val sentenceRanges = remember(sentences, isFirstParagraph) {
        val list = mutableListOf<Triple<IntRange, Int, AudiobookSentence>>()
        val sb = StringBuilder()
        if (!isFirstParagraph) sb.append("\u00A0\u00A0\u00A0\u00A0\u00A0")
        sentences.forEachIndexed { idx, s ->
            val globalIdx = allSentences.indexOf(s).takeIf { it >= 0 } ?: idx
            val start = sb.length
            sb.append(s.text)
            val end = sb.length
            list.add(Triple(start until end, globalIdx, s))
            if (idx < sentences.lastIndex) sb.append(' ')
        }
        sb.toString() to list
    }

    val fullText = sentenceRanges.first
    val ranges = sentenceRanges.second

    val annotated = remember(fullText, ranges, activeSentenceIdx, activeWordIdx, isFirstParagraph) {
        buildAnnotatedString {
            append(fullText)
            ranges.forEach { (range, globalIdx, s) ->
                val style = when {
                    activeSentenceIdx < 0 -> SpanStyle(color = InkUpcoming)
                    globalIdx < activeSentenceIdx -> SpanStyle(color = InkRead)
                    globalIdx == activeSentenceIdx -> SpanStyle(
                        color = Color(0xFF1D150E),
                        background = HighlightAmber,
                    )
                    else -> SpanStyle(color = InkUpcoming)
                }
                addStyle(style, range.first, range.last + 1)

                // Exact word red underline ONLY when SMIL word timings exist
                if (globalIdx == activeSentenceIdx && activeWordIdx in s.words.indices) {
                    var wordOffset = range.first
                    s.words.forEachIndexed { wIdx, w ->
                        val wEnd = (wordOffset + w.text.length).coerceAtMost(range.last + 1)
                        if (wIdx == activeWordIdx && wordOffset < wEnd) {
                            addStyle(
                                SpanStyle(
                                    color = Color(0xFF1D150E),
                                    textDecoration = TextDecoration.Underline,
                                ),
                                wordOffset,
                                wEnd,
                            )
                        }
                        wordOffset = (wEnd + 1).coerceAtMost(range.last + 1)
                    }
                }
            }
            if (isFirstParagraph && fullText.isNotEmpty()) {
                addStyle(
                    SpanStyle(
                        color = BookmarkRed,
                        fontSize = 32.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    0,
                    1,
                )
            }
        }
    }

    var textLayout by remember { mutableStateOf<TextLayoutResult?>(null) }

    // Report active sentence bounding center for Night Mode spotlight
    LaunchedEffect(activeSentenceIdx, textLayout) {
        val layout = textLayout ?: return@LaunchedEffect
        val match = ranges.firstOrNull { it.second == activeSentenceIdx } ?: return@LaunchedEffect
        val midChar = ((match.first.first + match.first.last) / 2).coerceIn(0, fullText.lastIndex.coerceAtLeast(0))
        val box = runCatching { layout.getBoundingBox(midChar) }.getOrNull() ?: return@LaunchedEffect
        onActiveSentenceBounds(box.center)
    }

    Text(
        text = annotated,
        fontFamily = FontFamily.Serif,
        fontSize = 17.5.sp,
        lineHeight = 28.35.sp,
        textAlign = TextAlign.Justify,
        onTextLayout = { textLayout = it },
        modifier = modifier
            .fillMaxWidth()
            .semantics { contentDescription = fullText }
            .pointerInput(ranges) {
                detectTapGestures { offset ->
                    val layout = textLayout
                    if (layout != null) {
                        val charOffset = layout.getOffsetForPosition(offset)
                        val tapped = ranges.firstOrNull { charOffset in it.first }
                        if (tapped != null) {
                            onTapSentence(tapped.second, tapped.third)
                            return@detectTapGestures
                        }
                    }
                    onTapBackground()
                }
            },
    )
}

@Composable
private fun ReaderControlsTray(
    chapterIndex: Int,
    positionMs: Long,
    durationMs: Long,
    isPlaying: Boolean,
    speed: Float,
    isApproximate: Boolean,
    onInteract: () -> Unit,
    onSeek: (Long) -> Unit,
    onSkipBack15: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSkipForward30: () -> Unit,
    onOpenSpeed: () -> Unit,
    onOpenIndex: () -> Unit,
    onOpenSleep: () -> Unit,
    onVoiceIsHere: () -> Unit,
) {
    val safeDuration = durationMs.coerceAtLeast(1000L)
    val fraction = (positionMs.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)
    val remainingMin = ((safeDuration - positionMs).coerceAtLeast(0L) / 60_000L).toInt().coerceAtLeast(1)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(16.dp, RoundedCornerShape(30.dp))
            .clip(RoundedCornerShape(30.dp))
            .background(TrayPaper)
            .clickable(enabled = true, onClick = onInteract)
            .padding(horizontal = 22.dp, vertical = 20.dp),
    ) {
        Slider(
            value = fraction,
            onValueChange = { f -> onSeek((f * safeDuration).toLong()) },
            colors = SliderDefaults.colors(
                thumbColor = InkRead,
                activeTrackColor = InkRead,
                inactiveTrackColor = Color(0xFFD8C9AD),
            ),
            modifier = Modifier.fillMaxWidth(),
        )
        Row(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = "${stringResource(R.string.ab_chapter_short, chapterIndex + 1)} · ${formatDurationMmSs(positionMs)}",
                color = InkTraySub,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.weight(1f))
            Text(
                text = stringResource(R.string.ab_chapter_remaining, stringResource(R.string.ab_minutes_fmt, remainingMin)),
                color = InkTraySub,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }

        Spacer(Modifier.height(14.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceAround,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SkipSecondsButton(seconds = 15, forward = false, tint = InkRead, onClick = onSkipBack15)

            Box(
                modifier = Modifier
                    .size(58.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onTogglePlayPause),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(
                        if (isPlaying) R.drawable.ic_untitled_pause else R.drawable.play
                    ),
                    contentDescription = null,
                    tint = InkRead,
                    modifier = Modifier.size(46.dp),
                )
            }

            SkipSecondsButton(seconds = 30, forward = true, tint = InkRead, onClick = onSkipForward30)
        }

        Spacer(Modifier.height(16.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TrayPill(
                iconRes = R.drawable.speed,
                label = "${speed}×",
                onClick = onOpenSpeed,
                modifier = Modifier.weight(1f),
            )
            TrayPill(
                iconRes = R.drawable.queue_music,
                label = stringResource(R.string.ab_index),
                onClick = onOpenIndex,
                modifier = Modifier.weight(1f),
            )
            TrayPill(
                iconRes = R.drawable.bedtime,
                label = stringResource(R.string.ab_sleep),
                onClick = onOpenSleep,
                modifier = Modifier.weight(1f),
            )
        }

        if (isApproximate) {
            Spacer(Modifier.height(10.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(36.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(TrayPill)
                    .clickable(onClick = onVoiceIsHere),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(R.string.ab_voice_is_here),
                    color = InkRead,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

@Composable
private fun SkipSecondsButton(
    seconds: Int,
    forward: Boolean,
    tint: Color,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(52.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(R.drawable.replay),
            contentDescription = null,
            tint = tint,
            modifier = Modifier
                .size(38.dp)
                .graphicsLayer { if (forward) scaleX = -1f },
        )
        Text(
            text = "$seconds",
            color = tint,
            fontSize = 11.sp,
            fontWeight = FontWeight.ExtraBold,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

@Composable
private fun TrayPill(
    iconRes: Int,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .height(42.dp)
            .clip(RoundedCornerShape(21.dp))
            .background(TrayPill)
            .clickable(onClick = onClick),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = null,
            tint = InkRead,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = label,
            color = InkRead,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
    }
}
