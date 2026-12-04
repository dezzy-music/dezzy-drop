// SongDnaHistory.kt: "Your story with it": four full-screen cards like a poster, in the colour of the cover. 1) how many times and how long,
// the place among the artist's songs, first and last time; 2) your strong month and the last 12 months as bars, with a jump to the
// Time Machine; 3) the song it looks like (the helix); 4) share. Tap right = next, tap left = back, hold = pause, swipe down = close.
// It all comes from the plays on this phone.

package com.mochyy.mochymusic.ui.screens.songdna

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.activity.compose.BackHandler
import androidx.navigation.NavController
import com.mochyy.mochymusic.LocalDatabase
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.songdna.MonthWindow
import com.mochyy.mochymusic.songdna.SongHistory
import com.mochyy.mochymusic.songdna.monthWindow
import com.mochyy.mochymusic.songdna.songHistory
import com.mochyy.mochymusic.songdna.storyPalette
import com.mochyy.mochymusic.ui.screens.recap.OdometerText
import com.mochyy.mochymusic.ui.screens.social.socialTextStyle
import kotlinx.coroutines.delay
import java.time.YearMonth

private enum class StoryCard { Times, Month, Mix, Share }

/** Seconds each card stays before the next one comes. */
private const val CARD_MS = 6_000_000_000f

@Composable
fun SongDnaHistoryScreen(navController: NavController, songId: String) {
    val database = LocalDatabase.current
    val playing = LocalPlayerConnection.current?.mediaMetadata?.value
    val loaded by produceState<DnaLoaded?>(null, songId) { value = loadDnaSong(database, songId, playing) }
    val info = loaded?.info
    val plays = loaded?.plays.orEmpty()
    val history = remember(plays) { songHistory(plays) }
    val window = remember(plays) { monthWindow(plays, YearMonth.now()) }
    val mix by rememberMixState(info, 0, 0)
    val ready = (mix as? MixState.Ready)?.result
    val tone by rememberDnaTone(info?.thumbnail)
    val (colorA, colorB) = rememberStrandColors(ready)
    val cards = remember(ready != null) { listOfNotNull(StoryCard.Times, StoryCard.Month, if (ready != null) StoryCard.Mix else null, StoryCard.Share) }

    var index by rememberSaveable { mutableIntStateOf(0) }
    val progress = remember { mutableFloatStateOf(0f) }
    var paused by remember { mutableStateOf(false) }
    var sharing by rememberSaveable { mutableStateOf(false) }
    val shown = index.coerceIn(0, cards.lastIndex)
    BackHandler(sharing) { sharing = false }

    fun go(to: Int) {
        if (to !in cards.indices || to == shown) return
        index = to
        progress.floatValue = 0f
    }

    // the clock of the card: 6 s, paused while a finger holds the screen or the share sheet is open
    LaunchedEffect(shown, paused, sharing, info != null, cards.size) {
        if (paused || sharing || info == null) return@LaunchedEffect
        var last = 0L
        while (progress.floatValue < 1f) {
            withFrameNanos { now ->
                if (last != 0L) progress.floatValue = (progress.floatValue + (now - last) / CARD_MS).coerceAtMost(1f)
                last = now
            }
        }
        go(shown + 1)
    }

    val reduced = dnaReduced()
    val palette = remember(tone) { storyPalette(tone ?: 0x9AA0B0) }
    val ink = if (shown == 0 && cards[shown] == StoryCard.Times) dnaColor(palette.ink) else Color.White
    val accent = tone?.let(::dnaColor) ?: Color.White

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(cards.size, shown) {
                detectTapGestures(
                    onPress = {
                        paused = true
                        tryAwaitRelease()
                        paused = false
                    },
                    onLongPress = { },
                    onTap = { at -> if (at.x > size.width * 0.35f) go(shown + 1) else go(shown - 1) },
                )
            }
            .pointerInput(Unit) {
                var drag = 0f
                detectVerticalDragGestures(
                    onDragStart = { drag = 0f },
                    onVerticalDrag = { _, amount -> drag += amount },
                    onDragEnd = { if (drag > 120.dp.toPx()) navController.navigateUp() },
                    onDragCancel = { drag = 0f },
                )
            },
    ) {
        val compact = maxHeight < 700.dp
        if (info == null || history.plays == 0) {
            if (loaded != null) {
                Column(Modifier.fillMaxSize()) {
                    DnaTopBar(stringResource(R.string.songdna_history_title), onBack = navController::navigateUp)
                    Text(stringResource(R.string.songdna_never_title), style = socialTextStyle(20, FontWeight.Bold), modifier = Modifier.padding(24.dp))
                }
            }
        } else {
            val shareData = dnaShareData(info, history, ready?.partner?.title?.takeIf { it.isNotBlank() }, colorA, colorB, accent)
            Crossfade(shown, animationSpec = if (reduced) snap() else tween(180), label = "dnaStory") { i ->
                val card = cards[i.coerceIn(0, cards.lastIndex)]
                when (card) {
                    StoryCard.Times -> TimesCard(history, loaded?.rank, info.artistName, palette.top, palette.bottom, dnaColor(palette.ink), compact)
                    StoryCard.Month -> MonthCard(window, history, accent, tone, compact) {
                        window.best?.let { navController.navigate("time_machine?year=${it.year}&month=${it.monthValue}") }
                    }
                    StoryCard.Mix -> MixCard(ready, colorA, colorB) { navController.navigate("song_dna_mix/${info.id}") }
                    StoryCard.Share -> ShareCard(shareData) { sharing = true }
                }
            }
            // progress bars and the header, over the card
            Column(Modifier.fillMaxWidth().padding(top = dnaTopPadding() + 8.dp, start = 16.dp, end = 16.dp)) {
                Row(Modifier.fillMaxWidth().height(4.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    cards.forEachIndexed { n, _ ->
                        Box(
                            Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(2.dp))
                                .drawBehind {
                                    drawRect(ink.copy(alpha = 0.28f))
                                    val fraction = when {
                                        n < shown -> 1f
                                        n == shown -> progress.floatValue
                                        else -> 0f
                                    }
                                    drawRect(ink, size = Size(size.width * fraction, size.height))
                                },
                        )
                    }
                }
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    StoryButton(R.drawable.close, stringResource(R.string.songdna_close), ink) { navController.navigateUp() }
                    Text(
                        info.title,
                        style = socialTextStyle(15, FontWeight.SemiBold, ink),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
                    )
                    StoryButton(R.drawable.share, stringResource(R.string.songdna_share), ink) { sharing = true }
                }
            }
            if (sharing) {
                DnaShareView(shareData, onClose = { sharing = false })
            }
        }
    }
}

@Composable
private fun StoryButton(icon: Int, description: String, ink: Color, onClick: () -> Unit) {
    Box(
        Modifier
            .dnaTap(onClick)
            .size(48.dp)
            .clip(CircleShape)
            .background(ink.copy(alpha = 0.14f))
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(icon), contentDescription = null, tint = ink, modifier = Modifier.size(24.dp))
    }
}

/** The room under the progress bars and the header. */
@Composable
private fun cardTop(): Dp = dnaTopPadding() + 84.dp

// ---- card 1: how many times ----

@Composable
private fun TimesCard(history: SongHistory, rank: Int?, artist: String?, top: Int, bottom: Int, inkColor: Color, compact: Boolean) {
    val context = LocalContext.current
    val reduced = dnaReduced()
    val haptic = LocalHapticFeedback.current
    val roll = remember { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (!reduced) {
            roll.animateTo(1f, tween(850, easing = FastOutSlowInEasing))
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }
    val soft = inkColor.copy(alpha = if (inkColor == Color.Black) 0.74f else 0.92f)
    val digits = history.plays.toString().length
    val size = when {
        digits >= 5 -> if (compact) 72 else 100
        digits == 4 -> if (compact) 96 else 130
        else -> if (compact) 120 else 172
    }
    Column(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(dnaColor(top), dnaColor(bottom))))
            .padding(start = 20.dp, end = 20.dp, top = cardTop(), bottom = dnaBottomPadding() + 20.dp),
    ) {
        Text(stringResource(R.string.songdna_story_seen), style = socialTextStyle(22, FontWeight.Bold, inkColor).copy(letterSpacing = (-0.5).sp), modifier = Modifier.dnaRise(0))
        OdometerText(
            text = history.plays.toString(),
            style = socialTextStyle(size, FontWeight.ExtraBold, inkColor).copy(letterSpacing = (-0.07).em),
            progress = { roll.value },
            modifier = Modifier.padding(top = if (compact) 4.dp else 12.dp),
        )
        Text(
            pluralStringResource(R.plurals.songdna_story_times_dot, history.plays),
            style = socialTextStyle(if (compact) 40 else 50, FontWeight.ExtraBold, inkColor).copy(letterSpacing = (-2).sp),
            modifier = Modifier.dnaRise(1),
        )
        if (rank != null && !artist.isNullOrBlank()) {
            Text(
                if (rank == 1) stringResource(R.string.songdna_story_rank_first, artist) else stringResource(R.string.songdna_story_rank, rank, artist),
                style = socialTextStyle(16, FontWeight.SemiBold, soft),
                modifier = Modifier.padding(top = 10.dp).dnaRise(2),
            )
        }
        Column(Modifier.padding(top = if (compact) 16.dp else 28.dp).dnaRise(3)) {
            Text(dnaDuration(history.totalMs), style = socialTextStyle(if (compact) 30 else 38, FontWeight.ExtraBold, inkColor).copy(letterSpacing = (-1.5).sp))
            Text(stringResource(R.string.songdna_story_only_this), style = socialTextStyle(15, FontWeight.SemiBold, soft), modifier = Modifier.padding(top = 4.dp))
        }
        Spacer(Modifier.weight(1f))
        Box(Modifier.fillMaxWidth().height(2.dp).background(inkColor.copy(alpha = 0.85f)))
        Row(Modifier.fillMaxWidth().padding(top = 14.dp).dnaRise(4), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            history.first?.let { first ->
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.songdna_first_label), style = socialTextStyle(13, FontWeight.Bold, soft))
                    Text(dnaDayName(context, first), style = socialTextStyle(20, FontWeight.Bold, inkColor).copy(letterSpacing = (-0.6).sp), modifier = Modifier.padding(top = 2.dp))
                }
            }
            history.last?.let { last ->
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.songdna_last_time), style = socialTextStyle(13, FontWeight.Bold, soft))
                    Text(dnaDayName(context, last), style = socialTextStyle(20, FontWeight.Bold, inkColor).copy(letterSpacing = (-0.6).sp), modifier = Modifier.padding(top = 2.dp))
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 18.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(R.drawable.biotech), contentDescription = null, tint = inkColor, modifier = Modifier.size(24.dp))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.songdna_title), style = socialTextStyle(13, FontWeight.Bold, inkColor), modifier = Modifier.weight(1f))
            Text(stringResource(R.string.songdna_story_tap), style = socialTextStyle(13, FontWeight.Bold, inkColor))
            Icon(painterResource(R.drawable.chevron_right_px), contentDescription = null, tint = inkColor, modifier = Modifier.size(22.dp))
        }
    }
}

// ---- card 2: month by month ----

@Composable
private fun MonthCard(window: MonthWindow, history: SongHistory, accent: Color, tone: Int?, compact: Boolean, onTimeMachine: () -> Unit) {
    val reduced = dnaReduced()
    val best = window.best
    val max = (window.counts.maxOrNull() ?: 0).coerceAtLeast(1)
    val bestCount = window.bestIndex?.let { window.counts[it] } ?: 0
    var lit by remember { mutableStateOf(reduced) }
    val roll = remember { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (!reduced) {
            delay(780)
            lit = true
            roll.animateTo(1f, tween(600, easing = FastOutSlowInEasing))
        }
    }
    val barArea = if (compact) 130.dp else 190.dp
    Box(Modifier.fillMaxSize()) {
        DnaBackdrop(tone, height = 560.dp, strength = 0.8f)
        Column(
            Modifier
                .fillMaxSize()
                .padding(start = 20.dp, end = 20.dp, top = cardTop(), bottom = dnaBottomPadding() + 20.dp),
        ) {
            Text(stringResource(R.string.songdna_story_strong), style = socialTextStyle(13, FontWeight.SemiBold, accent), modifier = Modifier.dnaRise(0))
            if (best != null) {
                val name = dnaMonthName(best.monthValue)
                Text(
                    name,
                    style = socialTextStyle(
                        when {
                            name.length >= 9 -> 62
                            name.length >= 7 -> 78
                            else -> 96
                        },
                        FontWeight.ExtraBold,
                    ).copy(letterSpacing = (-0.07).em),
                    maxLines = 1,
                    modifier = Modifier.padding(top = 6.dp).dnaRise(1),
                )
                Text(
                    pluralStringResource(R.plurals.songdna_story_in_one_month, bestCount, bestCount),
                    style = socialTextStyle(20, FontWeight.Bold).copy(letterSpacing = (-0.4).sp),
                    modifier = Modifier.padding(top = 10.dp).dnaRise(2),
                )
            }
            Spacer(Modifier.weight(1f))
            Row(Modifier.fillMaxWidth().height(barArea + 30.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Bottom) {
                window.counts.forEachIndexed { n, count ->
                    val grow = remember { Animatable(if (reduced) 1f else 0f) }
                    LaunchedEffect(Unit) {
                        if (!reduced) {
                            delay(n * 30L)
                            grow.animateTo(1f, tween(420, easing = Emphasized))
                        }
                    }
                    val isBest = n == window.bestIndex
                    val month = window.end.minusMonths((11 - n).toLong())
                    val description = dnaMonthName(month.monthValue) + ", " + pluralStringResource(R.plurals.songdna_plays, count, count)
                    Column(
                        Modifier.width(22.dp).semantics { contentDescription = description },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Bottom,
                    ) {
                        if (isBest) {
                            OdometerText(
                                text = count.toString(),
                                style = socialTextStyle(20, FontWeight.ExtraBold, accent).copy(letterSpacing = (-0.5).sp),
                                progress = { roll.value },
                                modifier = Modifier.padding(bottom = 6.dp),
                            )
                        }
                        Box(
                            Modifier
                                .width(22.dp)
                                .height(8.dp + (barArea - 8.dp) * (count.toFloat() / max))
                                .graphicsLayer {
                                    scaleY = grow.value
                                    transformOrigin = TransformOrigin(0.5f, 1f)
                                }
                                .clip(RoundedCornerShape(11.dp))
                                .background(if (isBest && lit) accent else DnaBarRest),
                        )
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                for (n in 0 until 12) {
                    val month = window.end.minusMonths((11 - n).toLong())
                    Text(
                        dnaMonthShort(month.monthValue),
                        style = socialTextStyle(12, FontWeight.Bold, if (n == window.bestIndex) accent else Color.White.copy(alpha = 0.6f)),
                        maxLines = 1,
                        modifier = Modifier.width(22.dp),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    )
                }
            }
            history.first?.let { first ->
                Text(
                    stringResource(R.string.songdna_story_window, dnaMonthName(first.monthValue), first.year),
                    style = socialTextStyle(14, FontWeight.SemiBold, Color.White.copy(alpha = 0.8f)),
                    modifier = Modifier.padding(top = 16.dp),
                )
            }
            if (best != null) {
                DnaPill(
                    text = stringResource(R.string.songdna_see_in_tm, dnaMonthName(best.monthValue)),
                    onClick = onTimeMachine,
                    icon = R.drawable.history,
                    modifier = Modifier.fillMaxWidth().padding(top = 16.dp).dnaRise(3),
                )
            }
        }
    }
}

// ---- card 3: looks like ----

@Composable
private fun MixCard(result: MixResult?, colorA: Color, colorB: Color, onOpen: () -> Unit) {
    val names = listOfNotNull(result?.seed?.title, result?.partner?.title).joinToString(" + ")
    Column(
        Modifier
            .fillMaxSize()
            .drawBehind {
                drawRect(
                    Brush.radialGradient(listOf(colorA.copy(alpha = 0.55f), Color.Transparent), center = Offset(size.width * 0.08f, size.height * 0.14f), radius = size.width),
                )
                drawRect(
                    Brush.radialGradient(listOf(colorB.copy(alpha = 0.55f), Color.Transparent), center = Offset(size.width * 0.92f, size.height * 0.8f), radius = size.width),
                )
            }
            .padding(start = 20.dp, end = 20.dp, top = cardTop(), bottom = dnaBottomPadding() + 20.dp),
    ) {
        Text(stringResource(R.string.songdna_similar), style = socialTextStyle(13, FontWeight.SemiBold, Color.White))
        Text(
            names,
            style = socialTextStyle(34, FontWeight.ExtraBold).copy(letterSpacing = (-0.07).em, lineHeight = 36.sp),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 6.dp).dnaRise(0),
        )
        DnaHelix(colorA, colorB, Modifier.weight(1f).fillMaxWidth().padding(vertical = 12.dp))
        DnaPill(stringResource(R.string.songdna_open_mix), onOpen, Modifier.fillMaxWidth(), icon = R.drawable.play)
    }
}

// ---- card 4: share ----

@Composable
private fun ShareCard(data: DnaShareData, onShare: () -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .padding(start = 20.dp, end = 20.dp, top = cardTop(), bottom = dnaBottomPadding() + 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            stringResource(R.string.songdna_story_share_title),
            style = socialTextStyle(40, FontWeight.ExtraBold).copy(letterSpacing = (-0.07).em),
            modifier = Modifier.fillMaxWidth().dnaRise(0),
        )
        DnaShareCard(
            data,
            name = null,
            modifier = Modifier
                .weight(1f, fill = false)
                .padding(vertical = 16.dp)
                .fillMaxWidth(0.72f)
                .graphicsLayer { rotationZ = -1.5f }
                .dnaRise(1),
        )
        DnaPill(stringResource(R.string.songdna_share), onShare, Modifier.fillMaxWidth(), icon = R.drawable.share)
    }
}
