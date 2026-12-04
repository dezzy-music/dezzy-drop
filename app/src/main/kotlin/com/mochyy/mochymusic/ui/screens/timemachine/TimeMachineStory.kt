// TimeMachineStory.kt: the story of a month (or year) in up to five full-screen cards: Intro, Hours, Song, Artists and Final. Every card
// takes the colour of a cover from that period, with black or white text chosen so it reads at 4.5:1 (storyPalette). Tap on the right to go
// on, on the left to go back, hold to pause, swipe down to close; the last card leads to the list. A card only exists when its data does.

package com.mochyy.mochymusic.ui.screens.timemachine

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.songdna.storyPalette
import com.mochyy.mochymusic.timemachine.TimeMachineRules
import com.mochyy.mochymusic.timemachine.TimeMachineRules.StoryCard
import com.mochyy.mochymusic.ui.screens.recap.ListeningStats
import com.mochyy.mochymusic.ui.screens.recap.StatsRange
import com.mochyy.mochymusic.ui.screens.social.SocialColors
import com.mochyy.mochymusic.ui.screens.social.SocialIconButton
import com.mochyy.mochymusic.ui.screens.social.socialTextStyle
import com.mochyy.mochymusic.ui.screens.songdna.DnaBackdrop
import com.mochyy.mochymusic.ui.screens.songdna.DnaPill
import com.mochyy.mochymusic.ui.screens.songdna.Emphasized
import com.mochyy.mochymusic.ui.screens.songdna.dnaColor
import com.mochyy.mochymusic.ui.screens.songdna.dnaReduced
import com.mochyy.mochymusic.ui.screens.songdna.dnaRise
import com.mochyy.mochymusic.ui.screens.songdna.rememberDnaTone

private const val CardMs = 6000

// the colours of the sketch, used until the cover of the card has been read
private const val HoursFallback = 0x6FCCF7
private const val SongFallback = 0xF7866F
private const val ArtistsFallback = 0x6FF7C9
private const val FinalFallback = 0xF76F86

@Composable
internal fun TimeMachineStory(
    stats: ListeningStats,
    timeline: TimeMachineRules.Timeline,
    onClose: () -> Unit,
    onShare: () -> Unit,
    onList: () -> Unit,
) {
    val cards = remember(stats) { TimeMachineRules.storyCards(stats.topSongs.size, stats.topArtists.size) }
    val last = cards.size - 1
    val songs = stats.topSongs
    val toneSong by rememberDnaTone(songs.getOrNull(0)?.thumbnailUrl)
    val toneHours by rememberDnaTone((songs.getOrNull(1) ?: songs.getOrNull(0))?.thumbnailUrl)
    val toneFinal by rememberDnaTone((songs.getOrNull(2) ?: songs.getOrNull(0))?.thumbnailUrl)
    val toneArtist by rememberDnaTone(stats.topArtists.firstOrNull()?.thumbnailUrl)

    var index by rememberSaveable { mutableIntStateOf(0) }
    var paused by remember { mutableStateOf(false) }
    val progress = remember(index) { Animatable(0f) }
    LaunchedEffect(index, paused) {
        if (paused) return@LaunchedEffect
        progress.animateTo(1f, tween(((1f - progress.value) * CardMs).toInt().coerceAtLeast(1), easing = LinearEasing))
        if (index < last) index++
    }

    fun toneOf(card: StoryCard): Int = when (card) {
        StoryCard.Intro -> toneSong ?: HoursFallback
        StoryCard.Hours -> toneHours ?: HoursFallback
        StoryCard.Song -> toneSong ?: SongFallback
        StoryCard.Artists -> toneArtist ?: ArtistsFallback
        StoryCard.Final -> toneFinal ?: FinalFallback
    }

    val reduced = dnaReduced()
    val fade: FiniteAnimationSpec<Float> = if (reduced) snap() else tween(240)
    val current = cards[index.coerceIn(0, last)]
    val currentInk = if (current == StoryCard.Intro) Color.White else dnaColor(storyPalette(toneOf(current)).ink)
    val title = periodTitle(stats.range)

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(last) {
                detectTapGestures(
                    onPress = {
                        paused = true
                        tryAwaitRelease()
                        paused = false
                    },
                    onTap = { at ->
                        if (at.x < size.width / 3f) {
                            if (index > 0) index--
                        } else if (index < last) {
                            index++
                        }
                    },
                )
            }
            .pointerInput(Unit) {
                var total = 0f
                detectVerticalDragGestures(
                    onDragStart = { total = 0f },
                    onDragEnd = { if (total > 220f) onClose() },
                    onDragCancel = { total = 0f },
                ) { _, dy -> total += dy }
            },
    ) {
        Crossfade(current, animationSpec = fade, label = "tmStoryCard") { card ->
            StoryCardBody(card, stats, timeline, toneOf(card), onList, onShare)
        }
        Column(Modifier.fillMaxWidth()) {
            val barsDescription = stringResource(R.string.timemachine_story_card_cd, index + 1, cards.size)
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, top = tmTopInset() + 10.dp)
                    .clearAndSetSemantics { contentDescription = barsDescription },
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                for (i in cards.indices) {
                    Box(
                        Modifier
                            .weight(1f)
                            .height(4.dp)
                            .clip(CircleShape)
                            .background(currentInk.copy(alpha = 0.3f))
                            .drawBehind {
                                val fill = when {
                                    i < index -> 1f
                                    i == index -> progress.value
                                    else -> 0f
                                }
                                if (fill > 0f) drawRect(currentInk, size = Size(size.width * fill, size.height))
                            },
                    )
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            ) {
                SocialIconButton(R.drawable.close, stringResource(R.string.timemachine_story_close), onClose)
                Text(
                    title,
                    style = socialTextStyle(15, FontWeight.SemiBold, currentInk),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(horizontal = 12.dp).semantics { heading() },
                )
                SocialIconButton(R.drawable.share, stringResource(R.string.timemachine_share), onShare)
            }
        }
    }
}

@Composable
private fun StoryCardBody(
    card: StoryCard,
    stats: ListeningStats,
    timeline: TimeMachineRules.Timeline,
    tone: Int,
    onList: () -> Unit,
    onShare: () -> Unit,
) {
    val dark = card == StoryCard.Intro
    val palette = storyPalette(tone)
    val ink = if (dark) Color.White else dnaColor(palette.ink)
    val background = if (dark) {
        Modifier.background(Color.Black)
    } else {
        Modifier.background(Brush.verticalGradient(listOf(dnaColor(palette.top), dnaColor(palette.bottom))))
    }
    Box(Modifier.fillMaxSize().then(background)) {
        if (dark) DnaBackdrop(tone, height = 700.dp)
        Column(
            Modifier
                .fillMaxSize()
                .padding(start = 24.dp, end = 24.dp, top = tmTopInset() + 84.dp, bottom = tmBottomInset() + 24.dp),
        ) {
            when (card) {
                StoryCard.Intro -> IntroCard(stats, tone)
                StoryCard.Hours -> HoursCard(stats, timeline, ink)
                StoryCard.Song -> SongCard(stats, ink)
                StoryCard.Artists -> ArtistsCard(stats, ink)
                StoryCard.Final -> FinalCard(onList, onShare, ink)
            }
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.ColumnScope.IntroCard(stats: ListeningStats, tone: Int) {
    val era = TimeMachineRules.eraFor(stats.range.year)
    val tint = dnaColor(tone)
    Box(Modifier.fillMaxWidth().weight(1f).dnaRise(0), contentAlignment = Alignment.Center) {
        TimeMachineRings(tint, Modifier.fillMaxSize(), count = 5, first = 80.dp, gap = 28.dp, alpha = 0.45f)
        TimeMachineDevice(era, tint, Modifier.size(180.dp), glow = 0.5f)
    }
    Text(stringResource(R.string.timemachine_title), style = socialTextStyle(13, FontWeight.Bold, tint), modifier = Modifier.dnaRise(1))
    Text(stringResource(R.string.timemachine_story_intro), style = tmGiantLines(72), modifier = Modifier.dnaRise(2))
    Text(periodTitle(stats.range), style = tmGiantLines(72, tint), modifier = Modifier.dnaRise(3))
}

@Composable
private fun androidx.compose.foundation.layout.ColumnScope.HoursCard(stats: ListeningStats, timeline: TimeMachineRules.Timeline, ink: Color) {
    val (hours, minutes) = TimeMachineRules.hoursAndMinutes(stats.totalMs)
    val big = if (hours > 0) hours else minutes
    val size = when (big.toString().length) {
        1, 2 -> 200
        3 -> 150
        else -> 110
    }
    Text(stringResource(R.string.timemachine_story_listened), style = socialTextStyle(30, FontWeight.ExtraBold, ink), modifier = Modifier.dnaRise(0))
    RollingNumber(big.toString(), tmGiantStyle(size, ink), Modifier.padding(top = 4.dp))
    Text(
        when {
            hours > 0 && minutes > 0 -> pluralStringResource(R.plurals.timemachine_story_hours_min, hours, minutes)
            hours > 0 -> pluralStringResource(R.plurals.timemachine_story_hours_only, hours)
            else -> pluralStringResource(R.plurals.timemachine_story_minutes_only, minutes)
        },
        style = tmGiantLines(30, ink),
        modifier = Modifier.dnaRise(1),
    )
    val isMonth = stats.range.kind == StatsRange.Kind.Month
    if (isMonth) {
        val all = remember(timeline) { timeline.allMonthTotals() }
        if (TimeMachineRules.rankIsMeaningful(all.size)) {
            val rank = TimeMachineRules.rankOf(timeline.monthMs(stats.range.year, stats.range.month), all)
            Text(
                if (rank == 1) {
                    stringResource(R.string.timemachine_story_rank_first)
                } else {
                    stringResource(R.string.timemachine_story_rank, rank)
                },
                style = socialTextStyle(18, FontWeight.SemiBold, ink),
                modifier = Modifier.padding(top = 12.dp).dnaRise(2),
            )
        }
    }
    Spacer(Modifier.weight(1f))
    val buckets = stats.bucketMs
    val best = if (isMonth) TimeMachineRules.busiestDay(buckets) else TimeMachineRules.busiestMonth(buckets)
    if (best != null) {
        Text(
            if (isMonth) {
                stringResource(R.string.timemachine_story_busiest_day, best, durationText(buckets[best - 1]))
            } else {
                stringResource(R.string.timemachine_busiest, monthName(best), durationText(buckets[best - 1]))
            },
            style = socialTextStyle(15, FontWeight.Bold, ink),
            modifier = Modifier.padding(bottom = 8.dp),
        )
    }
    Bars(buckets, ink, best?.minus(1), Modifier.fillMaxWidth().height(120.dp))
}

@Composable
private fun Bars(values: List<Long>, ink: Color, highlight: Int?, modifier: Modifier = Modifier) {
    val reduced = dnaReduced()
    val grow = remember { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(Unit) { if (!reduced) grow.animateTo(1f, tween(600, easing = Emphasized)) }
    Canvas(modifier.clearAndSetSemantics { }) {
        val top = values.maxOrNull()?.coerceAtLeast(1L) ?: 1L
        val step = size.width / values.size.coerceAtLeast(1)
        val width = step * 0.62f
        val stub = 4.dp.toPx()
        values.forEachIndexed { i, v ->
            val h = (stub + (size.height - stub) * (v.toFloat() / top) * grow.value)
            drawRoundRect(
                if (i == highlight) ink else ink.copy(alpha = 0.55f),
                Offset(i * step + (step - width) / 2f, size.height - h),
                Size(width, h),
                CornerRadius(width / 2f),
            )
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.ColumnScope.SongCard(stats: ListeningStats, ink: Color) {
    val song = stats.topSongs.first()
    val year = stats.range.kind == StatsRange.Kind.Year
    Text(
        stringResource(if (year) R.string.timemachine_song_top_year else R.string.timemachine_song_top_month),
        style = socialTextStyle(20, FontWeight.ExtraBold, ink),
        modifier = Modifier.dnaRise(0),
    )
    Spacer(Modifier.height(20.dp))
    AsyncImage(
        model = song.thumbnailUrl,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = Modifier.size(250.dp).dnaRise(1).clip(RoundedCornerShape(36.dp)).background(SocialColors.Field),
    )
    Spacer(Modifier.weight(1f))
    Text(song.title, style = tmGiantLines(44, ink), maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.dnaRise(2))
    Text(song.artistName, style = socialTextStyle(22, FontWeight.Bold, ink), maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
    Text(
        pluralStringResource(R.plurals.timemachine_times, song.plays, song.plays),
        style = socialTextStyle(18, FontWeight.SemiBold, ink),
        modifier = Modifier.padding(top = 8.dp),
    )
}

@Composable
private fun androidx.compose.foundation.layout.ColumnScope.ArtistsCard(stats: ListeningStats, ink: Color) {
    val artist = stats.topArtists.first()
    val year = stats.range.kind == StatsRange.Kind.Year
    Text(
        stringResource(if (year) R.string.timemachine_artist_top_year else R.string.timemachine_artist_top_month),
        style = socialTextStyle(20, FontWeight.ExtraBold, ink),
        modifier = Modifier.dnaRise(0),
    )
    Spacer(Modifier.height(20.dp))
    AsyncImage(
        model = artist.thumbnailUrl,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = Modifier.size(230.dp).dnaRise(1).clip(CircleShape).background(SocialColors.Field),
    )
    Spacer(Modifier.weight(1f))
    Text(artist.name, style = tmGiantLines(52, ink), maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.dnaRise(2))
    Text(
        stringResource(
            R.string.timemachine_totals,
            durationText(artist.playTimeMs),
            pluralStringResource(R.plurals.timemachine_plays, artist.plays, artist.plays),
        ),
        style = socialTextStyle(18, FontWeight.SemiBold, ink),
        modifier = Modifier.padding(top = 8.dp),
    )
    val others = stats.topArtists.drop(1).take(2).joinToString { it.name }
    if (others.isNotEmpty()) {
        Text(
            stringResource(R.string.timemachine_story_also, others),
            style = socialTextStyle(16, FontWeight.Medium, ink),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
}

@Composable
private fun androidx.compose.foundation.layout.ColumnScope.FinalCard(onList: () -> Unit, onShare: () -> Unit, ink: Color) {
    Spacer(Modifier.weight(1f))
    Text(stringResource(R.string.timemachine_story_final), style = tmGiantLines(56, ink), modifier = Modifier.dnaRise(0))
    Spacer(Modifier.height(28.dp))
    DnaPill(
        text = stringResource(R.string.timemachine_story_see_list),
        onClick = onList,
        icon = R.drawable.play,
        modifier = Modifier.fillMaxWidth().dnaRise(1),
    )
    Spacer(Modifier.height(12.dp))
    DnaPill(
        text = stringResource(R.string.timemachine_share),
        onClick = onShare,
        icon = R.drawable.share,
        modifier = Modifier.fillMaxWidth().dnaRise(2),
    )
}
