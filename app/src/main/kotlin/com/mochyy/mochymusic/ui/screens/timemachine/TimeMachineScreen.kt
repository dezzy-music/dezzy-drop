// TimeMachineScreen.kt: "Time machine", what you listened to in another month or year. One route, four stages: picking the moment on the
// ruler (the device of its decade, a giant month or year, three numbers), the month's story, the list of what was playing, and the screen
// for moments with no music of yours (with the hits of that year). The nav bar and mini player stay out of sight while picking, travelling
// and in the story.

package com.mochyy.mochymusic.ui.screens.timemachine

import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.mochyy.mochymusic.LocalDatabase
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.songdna.storyPalette
import com.mochyy.mochymusic.timemachine.TimeMachineRules
import com.mochyy.mochymusic.ui.screens.recap.ListeningStats
import com.mochyy.mochymusic.ui.screens.recap.RecapRepository
import com.mochyy.mochymusic.ui.screens.recap.StatsRange
import com.mochyy.mochymusic.ui.screens.social.SocialIconButton
import com.mochyy.mochymusic.ui.screens.social.socialTextStyle
import com.mochyy.mochymusic.ui.screens.songdna.DnaBackdrop
import com.mochyy.mochymusic.ui.screens.songdna.DnaPill
import com.mochyy.mochymusic.ui.screens.songdna.DnaSkeleton
import com.mochyy.mochymusic.ui.screens.songdna.dnaColor
import com.mochyy.mochymusic.ui.screens.songdna.dnaReduced
import com.mochyy.mochymusic.ui.screens.songdna.dnaRise
import com.mochyy.mochymusic.ui.screens.songdna.rememberDnaTone
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.NumberFormat
import java.time.LocalDate
import java.time.Month
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.util.Locale

private const val StagePick = 0
private const val StageStory = 1
private const val StageResult = 2
private const val StageEmpty = 3

/** The tone used before a cover has been read (the blue of the sketch). */
private const val DefaultTone = 0x6FCCF7

/** [startYear] and [startMonth] come from the "A year ago" card or a link (0 = open on the picker). */
@Composable
fun TimeMachineScreen(navController: NavController, startYear: Int = 0, startMonth: Int = 0) {
    val database = LocalDatabase.current
    val today = remember { LocalDate.now() }
    val fromCard = startYear != 0
    val reduced = dnaReduced()

    var stage by rememberSaveable { mutableIntStateOf(if (fromCard) StageStory else StagePick) }
    var yearMode by rememberSaveable { mutableStateOf(false) }
    var year by rememberSaveable { mutableIntStateOf(if (fromCard) startYear else today.year) }
    var month by rememberSaveable { mutableIntStateOf(if (fromCard) startMonth.coerceIn(1, 12) else today.monthValue) }
    var sharing by rememberSaveable { mutableStateOf(false) }
    var traveling by remember { mutableStateOf(false) }

    var firstMillis by remember { mutableStateOf<Long?>(null) }
    var timeline by remember { mutableStateOf<TimeMachineRules.Timeline?>(null) }
    LaunchedEffect(Unit) {
        val (first, built) = withContext(Dispatchers.IO) {
            val firstPlay = database.firstEventTimestamp()
            val days = database.dailyListening().map { TimeMachineRules.DayTotal(it.epochDay, it.ms) }
            firstPlay to TimeMachineRules.Timeline(days)
        }
        firstMillis = first
        timeline = built
    }
    val loaded = timeline != null

    val range = StatsRange(if (yearMode) StatsRange.Kind.Year else StatsRange.Kind.Month, year, if (yearMode) 1 else month)
    val hasMusic = timeline?.let { if (yearMode) it.yearMs(year) > 0L else it.monthMs(year, month) > 0L } ?: false
    var stats by remember { mutableStateOf<ListeningStats?>(null) }
    LaunchedEffect(range, hasMusic) {
        if (!hasMusic) {
            stats = null
            return@LaunchedEffect
        }
        // dragging the ruler asks for a new month every moment; only the one it rests on is read
        if (stage == StagePick) kotlinx.coroutines.delay(220)
        stats = RecapRepository.load(database, range)
    }
    val shown = stats?.takeIf { it.range == range }

    // the colour of the month: the cover of its most played song; the last one read stays until the next arrives
    val read by rememberDnaTone(shown?.topSongs?.firstOrNull()?.thumbnailUrl)
    var tone by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(read) { if (read != null) tone = read }
    val toneRgb = tone ?: DefaultTone

    // a card or link that points at a month with nothing in it falls back to the picker
    LaunchedEffect(loaded, hasMusic) {
        if (loaded && !hasMusic && (stage == StageStory || stage == StageResult)) stage = StagePick
    }

    BackHandler(enabled = sharing || stage != StagePick) {
        if (sharing) sharing = false else stage = StagePick
    }

    fun go(to: Int) {
        stage = to
    }

    fun travel() {
        if (reduced) go(StageStory) else traveling = true
    }

    val era = TimeMachineRules.eraFor(year)
    val tint = if (hasMusic) dnaColor(toneRgb) else TmGrey

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (stage == StagePick || stage == StageStory) HideAppChrome()
        when (stage) {
            StageStory ->
                if (shown == null || timeline == null) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Color.White) }
                } else {
                    TimeMachineStory(
                        stats = shown,
                        timeline = timeline!!,
                        onClose = { go(StagePick) },
                        onShare = { sharing = true },
                        onList = { go(StageResult) },
                    )
                }
            StageResult ->
                if (shown == null) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Color.White) }
                } else {
                    TimeMachineResultView(stats = shown, tone = toneRgb, onBack = { go(StagePick) }, onShare = { sharing = true })
                }
            StageEmpty -> {
                val first = remember(firstMillis) { TimeMachineRules.firstMonth(firstMillis) }
                val before = if (yearMode) {
                    !TimeMachineRules.yearHasHistory(year, firstMillis, today)
                } else {
                    !TimeMachineRules.monthHasHistory(year, month, firstMillis, today)
                }
                val message = when {
                    firstMillis == null -> stringResource(R.string.timemachine_empty_none)
                    before ->
                        stringResource(
                            R.string.timemachine_empty_since,
                            DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).format(TimeMachineRules.dateOf(firstMillis!!)),
                        )
                    else -> stringResource(R.string.timemachine_empty_gap)
                }
                val goTo = first?.let {
                    if (yearMode) {
                        stringResource(R.string.timemachine_go_to_year, it.year)
                    } else {
                        stringResource(R.string.timemachine_go_to_month, monthName(it.monthValue), it.year)
                    }
                }
                TimeMachineEmptyView(
                    year = year,
                    message = message,
                    goToLabel = goTo,
                    onGoTo = {
                        first?.let {
                            year = it.year
                            month = it.monthValue
                        }
                        go(StagePick)
                    },
                    onBack = { go(StagePick) },
                )
            }
            else ->
                PickStage(
                    yearMode = yearMode,
                    onYearMode = { yearMode = it },
                    year = year,
                    month = month,
                    onPicked = { y, m ->
                        year = y
                        month = m
                    },
                    firstMillis = firstMillis,
                    timeline = timeline,
                    today = today,
                    hasMusic = hasMusic,
                    stats = shown,
                    toneRgb = toneRgb,
                    tint = tint,
                    onTravel = { travel() },
                    onEmpty = { go(StageEmpty) },
                    onBack = { navController.popBackStack() },
                )
        }
        if (sharing && shown != null) TimeMachineShareView(stats = shown, tone = toneRgb, onClose = { sharing = false })
        if (traveling) {
            TimeMachineTravel(
                era = era,
                tint = tint,
                flood = dnaColor(storyPalette(toneRgb).top),
                year = year,
                monthLabel = if (yearMode) null else monthName(month).cap(),
                onSkip = {
                    go(StageStory)
                    traveling = false
                },
                onArrive = { go(StageStory) },
                onDone = { traveling = false },
            )
        }
    }
}

@Composable
private fun PickStage(
    yearMode: Boolean,
    onYearMode: (Boolean) -> Unit,
    year: Int,
    month: Int,
    onPicked: (Int, Int) -> Unit,
    firstMillis: Long?,
    timeline: TimeMachineRules.Timeline?,
    today: LocalDate,
    hasMusic: Boolean,
    stats: ListeningStats?,
    toneRgb: Int,
    tint: Color,
    onTravel: () -> Unit,
    onEmpty: () -> Unit,
    onBack: () -> Unit,
) {
    val reduced = dnaReduced()
    val era = TimeMachineRules.eraFor(year)
    val tintNow by animateColorAsState(tint, if (reduced) snap() else tween(500), label = "tmTint")
    val fade: FiniteAnimationSpec<Float> = if (reduced) snap() else tween(300)
    val startYear = remember(firstMillis, today) { TimeMachineRules.rulerStartYear(firstMillis, today) }
    val canTravel = hasMusic && stats != null && !stats.isEmpty

    Box(Modifier.fillMaxSize()) {
        DnaBackdrop(if (hasMusic) toneRgb else null)
        Column(Modifier.fillMaxSize()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 20.dp, top = tmTopInset() + 8.dp, bottom = 8.dp),
            ) {
                SocialIconButton(R.drawable.arrow_back, stringResource(R.string.timemachine_back), onBack)
                Spacer(Modifier.width(12.dp))
                ModeToggle(yearMode, onYearMode, Modifier.weight(1f))
            }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 24.dp)) {
                Box(Modifier.fillMaxWidth().height(220.dp).dnaRise(0), contentAlignment = Alignment.Center) {
                    TimeMachineRings(tintNow, Modifier.fillMaxSize(), count = 5, first = 70.dp, gap = 26.dp, alpha = 0.5f)
                    Crossfade(era, animationSpec = fade, label = "tmDevice") {
                        TimeMachineDevice(it, tintNow, Modifier.size(160.dp), glow = 0.5f)
                    }
                }
                Text(
                    eraLine(year, agoText(year, month, yearMode, today)),
                    style = socialTextStyle(13, FontWeight.Bold, tintNow),
                    modifier = Modifier.padding(top = 8.dp).semantics { heading() },
                )
                if (yearMode) {
                    RollingNumber(year.toString(), tmGiantStyle(120), Modifier.padding(top = 2.dp))
                    val months = timeline?.yearMonthMs(year)
                    val best = months?.let { TimeMachineRules.busiestMonth(it) }
                    if (months != null && best != null) {
                        Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(painterResource(R.drawable.history), null, tint = Color.White, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                stringResource(R.string.timemachine_busiest, monthName(best), durationText(months[best - 1])),
                                style = socialTextStyle(15, FontWeight.Bold),
                            )
                        }
                    }
                } else {
                    val name = monthName(month).cap()
                    val size = (300f / (name.length.coerceAtLeast(1) * 0.48f)).coerceIn(56f, 120f).toInt()
                    Crossfade(name, animationSpec = fade, label = "tmMonth") {
                        Text(it, style = tmGiantStyle(size), maxLines = 1, softWrap = false, modifier = Modifier.padding(top = 2.dp))
                    }
                    RollingNumber(year.toString(), tmGiantStyle(32, Color.White.copy(alpha = 0.75f)), Modifier.padding(top = 2.dp))
                }
                Spacer(Modifier.size(16.dp))
                when {
                    timeline == null -> Unit
                    !hasMusic ->
                        Text(
                            stringResource(R.string.timemachine_empty_title),
                            style = socialTextStyle(16, FontWeight.Bold, Color.White.copy(alpha = 0.85f)),
                            modifier = Modifier.heightIn(min = 52.dp),
                        )
                    stats == null ->
                        Row(horizontalArrangement = Arrangement.spacedBy(24.dp), modifier = Modifier.heightIn(min = 52.dp)) {
                            repeat(3) { DnaSkeleton(Modifier.size(width = 84.dp, height = 44.dp)) }
                        }
                    else -> StatsRow(stats)
                }
                Spacer(Modifier.size(12.dp))
                key(yearMode) {
                    PickRuler(yearMode, year, month, startYear, today, timeline, onPicked, onEmpty)
                }
                Spacer(Modifier.size(12.dp))
            }
            Column(Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 8.dp, bottom = tmBottomInset() + 16.dp)) {
                if (hasMusic) {
                    DnaPill(
                        text = if (yearMode) {
                            stringResource(R.string.timemachine_travel_year, year)
                        } else {
                            stringResource(R.string.timemachine_travel_month, monthName(month), year)
                        },
                        onClick = onTravel,
                        icon = R.drawable.history,
                        enabled = canTravel,
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else if (timeline != null) {
                    DnaPill(
                        text = stringResource(R.string.timemachine_hits_button, year),
                        onClick = onEmpty,
                        icon = R.drawable.history,
                        solid = false,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

@Composable
private fun PickRuler(
    yearMode: Boolean,
    year: Int,
    month: Int,
    startYear: Int,
    today: LocalDate,
    timeline: TimeMachineRules.Timeline?,
    onPicked: (Int, Int) -> Unit,
    onEmpty: () -> Unit,
) {
    val locale = Locale.getDefault()
    val blocks = remember(timeline, yearMode, startYear) { HashMap<Int, RulerItem>() }
    val count = if (yearMode) today.year - startYear + 1 else (today.year - startYear + 1) * 12
    val last = if (yearMode) count - 1 else TimeMachineRules.monthIndex(startYear, today.year, today.monthValue)
    val selected = if (yearMode) year - startYear else TimeMachineRules.monthIndex(startYear, year, month)
    val description = if (yearMode) {
        stringResource(R.string.timemachine_ruler_year_cd, year)
    } else {
        stringResource(R.string.timemachine_ruler_month_cd, "${monthName(month)} $year")
    }

    fun block(i: Int): RulerItem = blocks.getOrPut(i) {
        if (timeline == null) return@getOrPut RulerItem("", List(if (yearMode) 12 else 30) { 0.06f }, false)
        if (yearMode) {
            val y = startYear + i
            val months = timeline.yearMonthMs(y)
            RulerItem(y.toString(), months.map { TimeMachineRules.rulerHeight(it, timeline.maxMonthMs) }, months.any { it > 0L })
        } else {
            val ym = TimeMachineRules.monthAt(startYear, i)
            val days = timeline.dayMs(ym.year, ym.monthValue)
            val short = Month.of(ym.monthValue).getDisplayName(TextStyle.SHORT, locale).trimEnd('.').cap()
            RulerItem(
                if (ym.monthValue == 1) "$short ${ym.year}" else short,
                days.map { TimeMachineRules.rulerHeight(it, timeline.maxDayMs) },
                days.any { it > 0L },
            )
        }
    }

    TimeMachineRuler(
        count = count,
        selected = selected,
        onSelected = { i ->
            if (yearMode) {
                onPicked(startYear + i, month)
            } else {
                val ym = TimeMachineRules.monthAt(startYear, i)
                onPicked(ym.year, ym.monthValue)
            }
        },
        onTap = { i -> if (!block(i).enabled) onEmpty() },
        item = { block(it) },
        accent = Color.White,
        itemWidth = if (yearMode) 84.dp else 100.dp,
        description = description,
        previousLabel = stringResource(R.string.timemachine_ruler_earlier),
        nextLabel = stringResource(R.string.timemachine_ruler_later),
        cacheKey = yearMode to timeline,
        barWidth = if (yearMode) 3.2.dp else 2.4.dp,
        maxItem = last,
    )
}

@Composable
private fun StatsRow(stats: ListeningStats) {
    val (h, m) = TimeMachineRules.hoursAndMinutes(stats.totalMs)
    val time = if (h > 0) "$h${stringResource(R.string.timemachine_unit_h)}" else stringResource(R.string.timemachine_dur_m, m)
    val format = remember { NumberFormat.getIntegerInstance() }
    Row(
        horizontalArrangement = Arrangement.spacedBy(28.dp),
        modifier = Modifier.heightIn(min = 52.dp).semantics(mergeDescendants = true) {},
    ) {
        Stat(format.format(stats.plays), stringResource(R.string.timemachine_stat_plays))
        Stat(time, stringResource(R.string.timemachine_stat_time))
        Stat(format.format(stats.artistCount), stringResource(R.string.timemachine_stat_artists))
    }
}

@Composable
private fun Stat(value: String, caption: String) {
    Column {
        RollingNumber(value, tmGiantStyle(30))
        Text(caption, style = socialTextStyle(12, FontWeight.Medium, Color.White.copy(alpha = 0.8f)))
    }
}

@Composable
private fun ModeToggle(yearMode: Boolean, onMode: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.14f)).padding(4.dp)) {
        Segment(stringResource(R.string.timemachine_mode_month), !yearMode, { onMode(false) }, Modifier.weight(1f))
        Segment(stringResource(R.string.timemachine_mode_year), yearMode, { onMode(true) }, Modifier.weight(1f))
    }
}

@Composable
private fun Segment(label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(50))
            .background(if (selected) Color.White else Color.Transparent)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick),
    ) {
        Text(
            label,
            style = socialTextStyle(15, FontWeight.SemiBold, if (selected) Color.Black else Color.White),
            maxLines = 1,
            textAlign = TextAlign.Center,
        )
    }
}
