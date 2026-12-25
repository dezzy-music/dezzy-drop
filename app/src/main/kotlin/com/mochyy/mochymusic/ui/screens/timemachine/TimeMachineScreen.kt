// TimeMachineScreen.kt: "Time machine", what you listened to in another month or year. One route, four stages: picking the moment on the
// ruler (the device of its decade, a giant month or year, three numbers), the month's story, the list of what was playing, and the screen
// for moments with no music of yours (with the hits of that year). The nav bar and mini player stay out of sight while picking, travelling
// and in the story.

package com.mochyy.mochymusic.ui.screens.timemachine

import androidx.activity.compose.BackHandler
import androidx.compose.ui.graphics.Brush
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
import com.mochyy.mochymusic.timemachine.TimeMachineEpochs
import com.mochyy.mochymusic.timemachine.TimeMachineRules
import com.mochyy.mochymusic.ui.component.SkeletonPage
import com.mochyy.mochymusic.ui.component.viaje.Viaje3d
import com.mochyy.mochymusic.ui.component.viaje.Viaje3dState
import com.mochyy.mochymusic.ui.component.viaje.ViajePhase
import com.mochyy.mochymusic.ui.component.viaje.ViajePill
import com.mochyy.mochymusic.ui.component.viaje.ViajeRound
import com.mochyy.mochymusic.ui.component.viaje.rememberViaje3d
import com.mochyy.mochymusic.ui.component.viaje.viajeLook
import com.mochyy.mochymusic.ui.component.viaje.viajeShade
import com.mochyy.mochymusic.ui.screens.experiences.experiencePageColor
import com.mochyy.mochymusic.ui.theme.LocalAppPalette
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
import java.text.NumberFormat
import java.time.LocalDate
import java.time.Month
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val StagePick = 0
private const val StageStory = 1
private const val StageResult = 2
private const val StageEmpty = 3
private const val StageEpochs = 4
private const val StageEpochList = 5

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
    var epoch by rememberSaveable { mutableIntStateOf(TimeMachineEpochs.indexOf(today.year)) }
    // the year picked on the ruler that has no music of yours: you land on the device of its era (0 = the eras were opened from their button)
    var exactYear by rememberSaveable { mutableIntStateOf(0) }
    // one 3D page (assets/viaje3d/epocas.js) serves the month tunnel, the journey and the eras; it is only alive on those screens
    val viaje = rememberViaje3d()
    val show3d = stage == StagePick || stage == StageEpochs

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
        if (sharing) sharing = false else if (stage == StageEpochList || (stage == StageEmpty && exactYear != 0)) stage = StageEpochs else stage = StagePick
    }

    fun go(to: Int) {
        stage = to
    }

    fun travel() {
        if (reduced) go(StageStory) else traveling = true
    }
    val flat3d = viaje.phase != ViajePhase.Failed

    // a year without music of yours: the same journey, but it ends on the 3D device of that era; without 3D, its list of hits
    fun travelToEra() {
        if (viaje.phase == ViajePhase.Failed) {
            exactYear = 0
            go(StageEmpty)
        } else {
            exactYear = year
            epoch = TimeMachineEpochs.indexOf(year)
            if (reduced) go(StageEpochs) else traveling = true
        }
    }

    val era = TimeMachineRules.eraFor(year)
    val tint = if (hasMusic) dnaColor(toneRgb) else TmGrey

    Box(Modifier.fillMaxSize().background(if (show3d || stage == StageEmpty || stage == StageEpochList) experiencePageColor() else Color.Black)) {
        if (stage == StagePick || stage == StageStory || stage == StageEpochs || stage == StageEpochList) HideAppChrome()
        if (show3d) Viaje3d("epocas", viaje, viajeLook(), reduced, Modifier.fillMaxSize())
        when (stage) {
            StageEpochs ->
                TimeMachineEpochsStage(
                    viaje = viaje,
                    startIndex = epoch,
                    exactYear = exactYear,
                    today = today,
                    reduced = reduced,
                    onSettled = { epoch = it },
                    onList = { i -> go(if (exactYear != 0 && i == TimeMachineEpochs.indexOf(exactYear)) StageEmpty else StageEpochList) },
                    onBack = { go(StagePick) },
                )
            StageEpochList -> {
                val e = TimeMachineEpochs.all[epoch.coerceIn(0, TimeMachineEpochs.all.lastIndex)]
                val hitsYear = TimeMachineEpochs.hitsYear(e, today.year)
                TimeMachineEmptyView(
                    year = hitsYear ?: e.startYear,
                    message = stringResource(e.lineRes),
                    goToLabel = null,
                    onGoTo = {},
                    onBack = { go(StageEpochs) },
                    query = TimeMachineEpochs.searchFor(e, today.year),
                    listTitle = if (hitsYear == null) stringResource(e.titleRes) else null,
                    headline = epochDate(e),
                    subtitle = stringResource(e.deviceRes),
                )
            }
            StageStory ->
                if (shown == null || timeline == null) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { SkeletonPage(color = Color.White) }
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
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { SkeletonPage(color = Color.White) }
                } else {
                    TimeMachineResultView(stats = shown, tone = toneRgb, onBack = { go(StagePick) }, onShare = { sharing = true }, timeline = timeline, viaje = viaje, reduced = reduced)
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
                    onBack = { go(if (exactYear != 0) StageEpochs else StagePick) },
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
                    viaje = viaje,
                    flat3d = flat3d,
                    onTravel = { travel() },
                    onEmpty = { travelToEra() },
                    onEpochs = {
                        exactYear = 0
                        go(StageEpochs)
                    },
                    onBack = { navController.popBackStack() },
                )
        }
        if (sharing && shown != null) TimeMachineShareView(stats = shown, tone = toneRgb, onClose = { sharing = false })
        if (traveling) {
            // where this journey ends: your story, or the era of a year with no music of yours
            val landing = remember { if (hasMusic) StageStory else StageEpochs }
            TimeMachineTravel(
                era = era,
                tint = tint,
                flood = if (landing == StageStory) dnaColor(storyPalette(toneRgb).top) else dnaColor(TimeMachineEpochs.all[epoch].tint),
                year = year,
                flat = flat3d,
                monthLabel = if (yearMode) null else monthName(month).cap(),
                onSkip = {
                    go(landing)
                    traveling = false
                },
                onArrive = { go(landing) },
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
    viaje: Viaje3dState,
    flat3d: Boolean,
    onTravel: () -> Unit,
    onEmpty: () -> Unit,
    onEpochs: () -> Unit,
    onBack: () -> Unit,
) {
    val reduced = dnaReduced()
    // over the 3D the texts follow the theme; the old dark screen (3D that did not start) keeps white
    val ink = if (flat3d) LocalAppPalette.current.primary else Color.White
    val era = TimeMachineRules.eraFor(year)
    val tintNow by animateColorAsState(tint, if (reduced) snap() else tween(500), label = "tmTint")
    val fade: FiniteAnimationSpec<Float> = if (reduced) snap() else tween(300)
    val startYear = remember(firstMillis, today) { TimeMachineRules.rulerStartYear(firstMillis, today) }
    val canTravel = hasMusic && stats != null && !stats.isEmpty
    val months = remember { (1..12).map { monthName(it).cap() } }
    val count = if (yearMode) today.year - startYear + 1 else (today.year - startYear + 1) * 12
    val last = if (yearMode) count - 1 else TimeMachineRules.monthIndex(startYear, today.year, today.monthValue)
    val selected = if (yearMode) year - startYear else TimeMachineRules.monthIndex(startYear, year, month)
    val cover = stats?.topSongs?.firstOrNull()
    val coverIds = stats?.topSongs.orEmpty().filter { it.thumbnailUrl != null }.take(8).map { it.id }
    val ready = viaje.phase == ViajePhase.Ready

    // the 3D: the tunnel of real months, coloured by the cover of the month's most played song; the finger drives its position
    LaunchedEffect(ready, yearMode, startYear, last, cover?.id) {
        if (!ready || !flat3d) return@LaunchedEffect
        if (cover?.thumbnailUrl != null) {
            viaje.covers[cover.id] = cover.thumbnailUrl
            viaje.call("cancion(${org.json.JSONObject.quote(cover.id)})")
        } else {
            viaje.call("tinta('${(toneRgb shr 16) and 255},${(toneRgb shr 8) and 255},${toneRgb and 255}')")
        }
        stats?.topSongs.orEmpty().forEach { song -> song.thumbnailUrl?.let { viaje.covers[song.id] = it } }
        viaje.showTunnelFor(months, startYear, yearMode, last, coverIds)
        viaje.call("p($selected)")
    }
    LaunchedEffect(ready, selected) { if (ready) viaje.call("p($selected)") }
    val leaveForEra = {
        if (ready && !reduced) viaje.showTunnelFor(months, startYear, yearMode, last, coverIds, selected + 14, selected)
        onEmpty()
    }

    Box(Modifier.fillMaxSize()) {
        // the texts start under the header and 250 dp of tunnel: the shade is already dense there, so the names of the tunnel do not mix with them
        if (flat3d) {
            val clear = tmTopInset() + 215.dp
            val shade = viajeShade()
            Box(
                Modifier.fillMaxSize().padding(top = clear).background(
                    Brush.verticalGradient(0f to shade.copy(alpha = 0f), 0.17f to shade.copy(alpha = 0.74f), 0.5f to shade.copy(alpha = 0.88f), 1f to shade.copy(alpha = 0.96f)),
                ),
            )
        } else DnaBackdrop(if (hasMusic) toneRgb else null)
        Column(Modifier.fillMaxSize()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 20.dp, top = tmTopInset() + 8.dp, bottom = 8.dp),
            ) {
                if (flat3d) {
                    ViajeRound(R.drawable.arrow_back, stringResource(R.string.timemachine_back), onBack)
                } else {
                    SocialIconButton(R.drawable.arrow_back, stringResource(R.string.timemachine_back), onBack)
                }
                Spacer(Modifier.width(12.dp))
                ModeToggle(yearMode, onYearMode, Modifier.weight(1f), ink)
                Spacer(Modifier.width(12.dp))
                ViajeRound(R.drawable.history, stringResource(R.string.epocas_open_cd), onEpochs, tint = if (flat3d) Color.Unspecified else Color.White)
            }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 24.dp)) {
                if (flat3d) {
                    Spacer(Modifier.height(250.dp))
                } else {
                    Box(Modifier.fillMaxWidth().height(220.dp).dnaRise(0), contentAlignment = Alignment.Center) {
                        TimeMachineRings(tintNow, Modifier.fillMaxSize(), count = 5, first = 70.dp, gap = 26.dp, alpha = 0.5f)
                        Crossfade(era, animationSpec = fade, label = "tmDevice") {
                            TimeMachineDevice(it, tintNow, Modifier.size(160.dp), glow = 0.5f)
                        }
                    }
                }
                Text(
                    eraLine(year, agoText(year, month, yearMode, today)),
                    style = socialTextStyle(13, FontWeight.Bold, tintNow),
                    modifier = Modifier.padding(top = 8.dp).semantics { heading() },
                )
                if (yearMode) {
                    RollingNumber(year.toString(), tmGiantStyle(120, ink), Modifier.padding(top = 2.dp))
                    val months = timeline?.yearMonthMs(year)
                    val best = months?.let { TimeMachineRules.busiestMonth(it) }
                    if (months != null && best != null) {
                        Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(painterResource(R.drawable.history), null, tint = ink, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                stringResource(R.string.timemachine_busiest, monthName(best), durationText(months[best - 1])),
                                style = socialTextStyle(15, FontWeight.Bold, ink),
                            )
                        }
                    }
                } else {
                    val name = monthName(month).cap()
                    val size = (300f / (name.length.coerceAtLeast(1) * 0.48f)).coerceIn(56f, 120f).toInt()
                    Crossfade(name, animationSpec = fade, label = "tmMonth") {
                        Text(it, style = tmGiantStyle(size, ink), maxLines = 1, softWrap = false, modifier = Modifier.padding(top = 2.dp))
                    }
                    RollingNumber(year.toString(), tmGiantStyle(32, ink.copy(alpha = 0.75f)), Modifier.padding(top = 2.dp))
                }
                Spacer(Modifier.size(16.dp))
                when {
                    timeline == null -> Unit
                    !hasMusic ->
                        Text(
                            stringResource(R.string.timemachine_empty_title),
                            style = socialTextStyle(16, FontWeight.Bold, ink.copy(alpha = 0.85f)),
                            modifier = Modifier.heightIn(min = 52.dp),
                        )
                    stats == null ->
                        Row(horizontalArrangement = Arrangement.spacedBy(24.dp), modifier = Modifier.heightIn(min = 52.dp)) {
                            repeat(3) { DnaSkeleton(Modifier.size(width = 84.dp, height = 44.dp)) }
                        }
                    else -> StatsRow(stats, ink)
                }
                Spacer(Modifier.size(12.dp))
                key(yearMode) {
                    PickRuler(yearMode, year, month, startYear, today, timeline, onPicked, leaveForEra, ink)
                }
                Spacer(Modifier.size(12.dp))
            }
            Column(Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 8.dp, bottom = tmBottomInset() + 16.dp)) {
                if (hasMusic && flat3d) {
                    ViajePill(
                        text = if (yearMode) {
                            stringResource(R.string.timemachine_travel_year, year)
                        } else {
                            stringResource(R.string.timemachine_travel_month, monthName(month), year)
                        },
                        onClick = {
                            viaje.showTunnelFor(months, startYear, yearMode, last, coverIds, selected + 14, selected)
                            onTravel()
                        },
                        modifier = Modifier.fillMaxWidth(),
                        icon = R.drawable.history,
                        main = true,
                        enabled = canTravel,
                    )
                } else if (flat3d && timeline != null) {
                    ViajePill(
                        text = stringResource(R.string.timemachine_hits_button, year),
                        onClick = leaveForEra,
                        modifier = Modifier.fillMaxWidth(),
                        icon = R.drawable.history,
                    )
                } else if (hasMusic) {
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
                        onClick = leaveForEra,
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
    ink: Color,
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
        accent = ink,
        ink = ink,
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
private fun StatsRow(stats: ListeningStats, ink: Color) {
    val (h, m) = TimeMachineRules.hoursAndMinutes(stats.totalMs)
    val time = if (h > 0) "$h${stringResource(R.string.timemachine_unit_h)}" else stringResource(R.string.timemachine_dur_m, m)
    val format = remember { NumberFormat.getIntegerInstance() }
    Row(
        horizontalArrangement = Arrangement.spacedBy(28.dp),
        modifier = Modifier.heightIn(min = 52.dp).semantics(mergeDescendants = true) {},
    ) {
        Stat(format.format(stats.plays), stringResource(R.string.timemachine_stat_plays), ink)
        Stat(time, stringResource(R.string.timemachine_stat_time), ink)
        Stat(format.format(stats.artistCount), stringResource(R.string.timemachine_stat_artists), ink)
    }
}

@Composable
private fun Stat(value: String, caption: String, ink: Color) {
    Column {
        RollingNumber(value, tmGiantStyle(30, ink))
        Text(caption, style = socialTextStyle(12, FontWeight.Medium, ink.copy(alpha = 0.8f)))
    }
}

@Composable
private fun ModeToggle(yearMode: Boolean, onMode: (Boolean) -> Unit, modifier: Modifier = Modifier, ink: Color = Color.White) {
    Row(modifier.clip(RoundedCornerShape(50)).background(ink.copy(alpha = 0.14f)).padding(4.dp)) {
        Segment(stringResource(R.string.timemachine_mode_month), !yearMode, { onMode(false) }, Modifier.weight(1f), ink)
        Segment(stringResource(R.string.timemachine_mode_year), yearMode, { onMode(true) }, Modifier.weight(1f), ink)
    }
}

@Composable
private fun Segment(label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, ink: Color = Color.White) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(50))
            .background(if (selected) ink else Color.Transparent)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick),
    ) {
        Text(
            label,
            style = socialTextStyle(15, FontWeight.SemiBold, if (selected) viajeShade() else ink),
            maxLines = 1,
            textAlign = TextAlign.Center,
        )
    }
}

/** The month tunnel (or year tunnel) of the real calendar, from [startYear] to now; [p0]..[p1] make it a walk of 1.5 s (the journey). */
private fun Viaje3dState.showTunnelFor(months: List<String>, startYear: Int, yearMode: Boolean, last: Int, ids: List<String>, p0: Int? = null, p1: Int? = null) {
    showTunnel(if (p0 == null) "tunel" else "viaje", months, startYear, yearMode, last, ids, p0, p1)
}
