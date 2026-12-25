// SongDnaScreen.kt: the Song DNA of one song, a trip down a 3D helix made of its cover's colours: the cover, the first time you heard it,
// your year with it, its best week, its hour, its place among the artist's songs, the artist it looks like and its family.
// Every number is real; a stop with nothing to tell is simply not there. The 3D is assets/viaje3d, everything written is drawn here.

package com.mochyy.mochymusic.ui.screens.songdna

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.text.format.DateFormat
import android.util.Base64
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.LocalDatabase
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.extensions.toMediaItem
import com.mochyy.mochymusic.playback.queues.ListQueue
import com.mochyy.mochymusic.songdna.DnaMoment
import com.mochyy.mochymusic.songdna.DnaPlay
import com.mochyy.mochymusic.songdna.DnaWeek
import com.mochyy.mochymusic.songdna.MixReason
import com.mochyy.mochymusic.songdna.MonthWindow
import com.mochyy.mochymusic.songdna.SongHistory
import com.mochyy.mochymusic.songdna.bestDayHour
import com.mochyy.mochymusic.songdna.bestWeek
import com.mochyy.mochymusic.songdna.dayHourGrid
import com.mochyy.mochymusic.songdna.dnaMoment
import com.mochyy.mochymusic.songdna.monthWindow
import com.mochyy.mochymusic.songdna.songHistory
import com.mochyy.mochymusic.songdna.topOfArtist
import com.mochyy.mochymusic.songdna.weeklyWeights
import com.mochyy.mochymusic.ui.component.TopToaster
import com.mochyy.mochymusic.ui.component.viaje.Viaje3d
import com.mochyy.mochymusic.ui.component.viaje.Viaje3dState
import com.mochyy.mochymusic.ui.component.viaje.ViajeBone
import com.mochyy.mochymusic.ui.component.viaje.ViajePhase
import com.mochyy.mochymusic.ui.component.viaje.ViajePill
import com.mochyy.mochymusic.ui.component.viaje.ViajeRail
import com.mochyy.mochymusic.ui.component.viaje.ViajeRound
import com.mochyy.mochymusic.ui.component.viaje.ViajeShade
import com.mochyy.mochymusic.ui.component.viaje.ViajeText
import com.mochyy.mochymusic.ui.component.viaje.ViajeTitle
import com.mochyy.mochymusic.ui.component.viaje.rememberViaje3d
import com.mochyy.mochymusic.ui.component.viaje.viajeLook
import com.mochyy.mochymusic.ui.component.viaje.viajeGlass
import com.mochyy.mochymusic.ui.component.viaje.viajeShade
import com.mochyy.mochymusic.ui.component.viaje.viajeStyle
import com.mochyy.mochymusic.ui.screens.experiences.experiencePageColor
import com.mochyy.mochymusic.ui.screens.recap.newExportFile
import com.mochyy.mochymusic.ui.screens.recap.saveToGallery
import com.mochyy.mochymusic.ui.theme.LocalAppPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** The stops of the trip; [key] is the name of its scene in the 3D. */
private enum class DnaStop(val key: String) {
    Cover("portada"), Born("nace"), Year("ano"), Week("micro"), Hour("gel"), Artist("cromos"), Partner("cruce"), Family("tunel")
}

/** Another song of the artist, to compare with: its name and your plays. */
private data class DnaSibling(val title: String, val plays: Int)

/** What the plays say, worked out once. */
private class DnaFacts(plays: List<DnaPlay>) {
    val history: SongHistory = songHistory(plays)
    val first = plays.minByOrNull { it.at }?.at
    val window: MonthWindow = monthWindow(plays, YearMonth.now())
    val weeks: FloatArray = weeklyWeights(plays, window)
    val week: DnaWeek? = bestWeek(plays)
    val grid: Array<IntArray> = dayHourGrid(plays)
    val hour: Pair<Int, Int>? = bestDayHour(grid)

    /** Place of the best week among the 52 drawn, or null when it is older than them. */
    val weekIndex: Int? = week?.let { (ChronoUnit.DAYS.between(window.end.minusMonths(11).atDay(1), it.monday.plusDays(3)) / 7).toInt() }?.takeIf { it in 0..51 }
}

private fun dayName(day: Int, style: TextStyle = TextStyle.FULL): String = DayOfWeek.of(day + 1).getDisplayName(style, Locale.getDefault())

private fun String.capitalized(): String = replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.getDefault()) else it.toString() }

/** "4 de enero", with the year only when it isn't this one. */
private fun shortDate(date: LocalDate): String {
    val locale = Locale.getDefault()
    return date.format(DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, if (date.year == LocalDate.now().year) "dMMMM" else "dMMMMy"), locale))
}

@Composable
private fun clock(time: LocalTime): String {
    val context = LocalContext.current
    val locale = Locale.getDefault()
    return time.format(DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, if (DateFormat.is24HourFormat(context)) "Hm" else "hma"), locale))
}

@Composable
fun SongDnaScreen(navController: NavController, songId: String) {
    val context = LocalContext.current
    val database = LocalDatabase.current
    val playerConnection = LocalPlayerConnection.current
    val playing = playerConnection?.mediaMetadata?.value
    val scope = rememberCoroutineScope()
    val loaded by produceState<DnaLoaded?>(null, songId) { value = loadDnaSong(database, songId, playing) }
    var flaskOpen by rememberSaveable { mutableStateOf(false) }
    var sharing by remember { mutableStateOf(false) }
    var flask by remember { mutableStateOf<Bitmap?>(null) }
    var busy by remember { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    var partnerIndex by rememberSaveable { mutableIntStateOf(0) }

    val data = loaded
    val info = data?.info
    val mix by rememberMixState(info, partnerIndex, attempt)
    val result = (mix as? MixState.Ready)?.result
    val tone by rememberDnaTone(info?.thumbnail)
    val (colorA, colorB) = rememberStrandColors(result)
    val facts = remember(data?.plays) { DnaFacts(data?.plays.orEmpty()) }
    val siblings by produceState<Pair<Int, List<DnaSibling>>?>(null, info) {
        val artist = info?.artistId ?: return@produceState
        value = withContext(Dispatchers.IO) {
            val top = topOfArtist(info.id, database.playCountsOfArtist(artist))
            if (top.size < 2) return@withContext null
            val names = database.getSongsByIds(top.map { it.songId }).associate { it.id to it.song.title }
            val place = data?.rank ?: return@withContext null
            place to top.filter { it.songId != info.id }.mapNotNull { s -> names[s.songId]?.let { DnaSibling(it, s.plays) } }
        }?.takeIf { it.second.isNotEmpty() }
    }
    val mine by produceState(0, result?.partner?.id) {
        value = 0
        result?.partner?.id?.let { id -> value = withContext(Dispatchers.IO) { database.artistSongsByCreateDateAsc(id).first().size } }
    }

    val stops = buildList {
        add(DnaStop.Cover)
        if (facts.history.plays > 0) {
            add(DnaStop.Born)
            add(DnaStop.Year)
            add(DnaStop.Week)
            add(DnaStop.Hour)
        }
        if (facts.history.plays > 0 && siblings != null) add(DnaStop.Artist)
        if (info != null && mix != MixState.None && (result == null || result.partner != null)) add(DnaStop.Partner)
        if (!result?.songs.isNullOrEmpty()) add(DnaStop.Family)
    }

    val viaje = rememberViaje3d()
    val ready = viaje.phase == ViajePhase.Ready
    val pager = rememberPagerState { stops.size }
    var month by remember(facts) { mutableIntStateOf(facts.window.bestIndex ?: 11) }
    val tones by produceState<List<Color>>(emptyList(), ready, info, tone) {
        val list = if (ready && info != null) viaje.ask("paleta()") else null
        value = runCatching {
            val array = JSONArray(list)
            List(array.length()) { i -> array.getString(i).split(',').map { it.trim().toFloat().toInt().coerceIn(0, 255) }.let { (r, g, b) -> Color(r, g, b) } }
        }.getOrDefault(emptyList())
    }

    // everything the 3D needs to know, sent again whenever it changes
    LaunchedEffect(ready, info, facts, siblings) {
        if (!ready || info == null) return@LaunchedEffect
        info.thumbnail?.let { viaje.covers[info.id] = it }
        val week = facts.week
        val best = (week?.days?.maxOrNull() ?: 0).coerceAtLeast(1)
        val days = List(7) { 0.1 + 0.9 * (week?.days?.get(it) ?: 0) / best }
        viaje.call("datos(${JSONArray(facts.weeks.map { it.toDouble() })},${JSONArray(days)},${siblings?.second?.size ?: 0})")
        viaje.call("cancion(${JSONObject.quote(info.id)},${JSONObject.quote(info.title)},${JSONObject.quote(info.artistNames)})")
    }
    LaunchedEffect(ready, stops) { if (ready) viaje.call("paradas(${JSONArray(stops.map { it.key })})") }
    LaunchedEffect(ready, month) { if (ready) viaje.call("mes($month)") }
    LaunchedEffect(ready, flaskOpen) { if (ready) viaje.call("frasco($flaskOpen)") }
    LaunchedEffect(ready, result?.partner?.id) {
        val partner = result?.partner ?: return@LaunchedEffect
        if (!ready) return@LaunchedEffect
        partner.thumbnail?.let { viaje.covers["artist-${partner.id}"] = it }
        viaje.call("otro(${JSONObject.quote("artist-${partner.id}")})")
    }
    LaunchedEffect(ready, pager) { if (ready) snapshotFlow { pager.currentPage + pager.currentPageOffsetFraction }.collect { viaje.call("p($it)") } }

    BackHandler(flaskOpen || sharing) { if (sharing) sharing = false else flaskOpen = false }

    fun play(songs: List<MixSong>, start: Int = 0) {
        if (songs.isEmpty() || info == null) return
        playerConnection?.playQueue(ListQueue(title = info.title, items = songs.map { it.media.toMediaItem() }, startIndex = start))
    }

    val failed = stringResource(R.string.songdna_share_failed)
    val saved = stringResource(R.string.songdna_image_saved)
    val withYou = if (facts.history.plays > 0) pluralStringResource(R.plurals.songdna_with_you, facts.history.plays, facts.history.plays) else null

    Box(Modifier.fillMaxSize().background(experiencePageColor())) {
        Viaje3d("adn", viaje, viajeLook(), dnaReduced(), Modifier.fillMaxSize(), foot = dnaBottomPadding(), glass = true)
        Box(Modifier.fillMaxSize().padding(bottom = dnaBottomPadding())) {
            if (viaje.phase == ViajePhase.Failed) FlatCover(info?.thumbnail)
            if (data != null && info == null) {
                ViajeText(stringResource(R.string.songdna_unavailable), Modifier.align(Alignment.Center).padding(32.dp), align = TextAlign.Center)
            } else {
                ViajeShade(if (flaskOpen) 230.dp else 360.dp, Modifier.align(Alignment.BottomCenter), below = dnaBottomPadding(), soft = viajeGlass(viaje))
            }
            if (data == null) CoverBones()
            if (info != null && !flaskOpen) {
                VerticalPager(pager, Modifier.fillMaxSize(), beyondViewportPageCount = 1, key = { stops.getOrNull(it)?.key ?: it }) { page ->
                    BoxWithConstraints(
                        Modifier.fillMaxSize().graphicsLayer {
                            alpha = (1f - abs(pager.currentPage + pager.currentPageOffsetFraction - page) * 1.6f).coerceIn(0f, 1f)
                        },
                    ) {
                        when (stops.getOrNull(page)) {
                            DnaStop.Cover -> CoverStop(
                                info,
                                facts.history,
                                onPlay = info.media?.let { media -> { playerConnection?.playQueue(ListQueue(title = info.title, items = listOf(media.toMediaItem()))) } },
                                onShare = { flaskOpen = true },
                                onHistory = { navController.navigate("song_dna_history/${info.id}") },
                            )
                            DnaStop.Born -> facts.first?.let { first ->
                                Foot {
                                    ViajeTitle(shortDate(first.toLocalDate()))
                                    ViajeText(stringResource(R.string.songdna_first_body, clock(first.toLocalTime()).removeSuffix(".")), Modifier.padding(top = 8.dp))
                                }
                            }
                            DnaStop.Year -> YearStop(facts, month, maxHeight) { month = it }
                            DnaStop.Week -> facts.week?.let { WeekStop(it, facts, maxWidth, maxHeight) }
                            DnaStop.Hour -> facts.hour?.let { (day, hour) -> HourStop(facts.grid, day, hour, tones.ifEmpty { listOf(tone?.let(::dnaColor) ?: Color.White) }, maxWidth, maxHeight) }
                            DnaStop.Artist -> siblings?.let { (place, others) -> ArtistStop(info, place, others, maxWidth, maxHeight) }
                            DnaStop.Partner -> PartnerStop(
                                info,
                                mix,
                                mine,
                                onMix = { play(result?.songs.orEmpty().filter { it.reason != MixReason.SameGenre }) },
                                onOpen = { navController.navigate("song_dna_mix/${info.id}") },
                                onOther = { partnerIndex = (partnerIndex + 1) % (result?.related?.size ?: 1).coerceAtLeast(1) },
                                onRetry = { forgetMix(info.id); attempt++ },
                            )
                            DnaStop.Family -> FamilyStop(
                                info,
                                result?.songs.orEmpty(),
                                maxWidth,
                                maxHeight,
                                onPlay = { play(result?.songs.orEmpty(), it) },
                                onShuffle = { play(result?.songs.orEmpty().shuffled()) },
                            )
                            null -> Unit
                        }
                    }
                }
                ViajeRail(stops.size, pager.currentPage, Modifier.align(Alignment.CenterEnd))
            }
            if (info != null && flaskOpen) {
                Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    ViajeTitle(withYou ?: info.title, size = 34, align = TextAlign.Center)
                    Row(Modifier.fillMaxWidth().padding(top = 24.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        ViajePill(
                            stringResource(R.string.songdna_share),
                            onClick = {
                                scope.launch {
                                    flask = viaje.flaskPhoto()
                                    sharing = true
                                }
                            },
                            modifier = Modifier.weight(1f),
                            icon = R.drawable.share,
                            main = true,
                        )
                        ViajePill(
                            stringResource(R.string.songdna_save_photo),
                            onClick = {
                                busy = true
                                scope.launch {
                                    try {
                                        val photo = viaje.flaskPhoto()
                                        val ok = photo != null && saveToGallery(
                                            context,
                                            withContext(Dispatchers.IO) {
                                                val picture = flaskPoster(photo, colorOf(tones, 0, colorA), colorOf(tones, tones.lastIndex, colorB), withYou ?: info.title)
                                                newExportFile(context, "png", info.title).also { f -> f.outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) } }
                                            },
                                            "image/png",
                                        )
                                        if (ok) TopToaster.show(saved) else TopToaster.error(failed)
                                    } finally {
                                        busy = false
                                    }
                                }
                            },
                            modifier = Modifier.weight(1f),
                            enabled = ready && !busy,
                        )
                    }
                }
            }
            ViajeRound(
                if (flaskOpen) R.drawable.close else R.drawable.arrow_back,
                stringResource(if (flaskOpen) R.string.songdna_close else R.string.songdna_back),
                onClick = { if (flaskOpen) flaskOpen = false else navController.navigateUp() },
                modifier = Modifier.padding(start = 16.dp, top = dnaTopPadding() + 8.dp),
                size = 48.dp,
            )
        }
        if (sharing && info != null) {
            DnaShareView(
                dnaShareData(info, facts.history, result?.partner?.title?.takeIf { it.isNotBlank() }, colorA, colorB, tone?.let(::dnaColor) ?: Color.White).copy(flask = flask),
                onClose = { sharing = false },
            )
        }
    }
}

private fun colorOf(tones: List<Color>, index: Int, other: Color): Color = tones.getOrNull(index) ?: other

/** The flask as a picture with a clear background; null when the 3D isn't there. */
private suspend fun Viaje3dState.flaskPhoto(): Bitmap? {
    val answer = ask("foto()") ?: return null
    return withContext(Dispatchers.Default) {
        runCatching {
            val url = JSONTokener(answer).nextValue() as String
            val bytes = Base64.decode(url.substringAfter("base64,"), Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        }.getOrNull()
    }
}

/** The texts at the foot of a stop. */
@Composable
private fun BoxScope.Foot(bottom: Dp = 56.dp, content: @Composable () -> Unit) {
    Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(start = 20.dp, end = 28.dp, bottom = bottom)) { content() }
}

@Composable
private fun BoxScope.FlatCover(url: String?) {
    AsyncImage(
        model = url,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = Modifier.align(Alignment.Center).padding(bottom = 160.dp).size(250.dp).clip(RoundedCornerShape(28.dp)).background(LocalAppPalette.current.tile),
    )
}

@Composable
private fun BoxScope.CoverBones() {
    val loading = stringResource(R.string.songdna_loading_cd)
    Foot(28.dp) {
        Column(Modifier.semantics { contentDescription = loading }) {
            ViajeBone(Modifier.width(250.dp).height(50.dp))
            ViajeBone(Modifier.padding(top = 10.dp).width(120.dp).height(15.dp))
            Row(Modifier.padding(top = 17.dp), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                ViajeBone(Modifier.width(96.dp).height(26.dp))
                ViajeBone(Modifier.width(116.dp).height(26.dp))
            }
            Row(Modifier.fillMaxWidth().padding(top = 28.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ViajeBone(Modifier.weight(1f).height(56.dp))
                ViajeBone(Modifier.size(56.dp))
            }
        }
    }
}

@Composable
private fun BoxScope.CoverStop(info: DnaSongInfo, history: SongHistory, onPlay: (() -> Unit)?, onShare: () -> Unit, onHistory: () -> Unit) {
    val palette = LocalAppPalette.current
    Foot(28.dp) {
        ViajeTitle(info.title, size = 62)
        ViajeText(info.artistNames, Modifier.padding(top = 3.dp), size = 18, maxLines = 2)
        if (info.isLocal) ViajeText(stringResource(R.string.songdna_local_note), Modifier.padding(top = 8.dp), size = 14)
        if (history.plays > 0) {
            Row(
                Modifier.padding(top = 18.dp).clip(RoundedCornerShape(16.dp)).clickable(onClickLabel = stringResource(R.string.songdna_see_story), role = Role.Button, onClick = onHistory),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val (amount, unit) = dnaDurationParts(history.totalMs)
                Figure(history.plays.toString(), "", pluralStringResource(R.plurals.songdna_times_word, history.plays))
                Spacer(Modifier.width(28.dp))
                Figure(amount, unit, stringResource(R.string.songdna_listened_with_you))
                Icon(painterResource(R.drawable.chevron_right_px), contentDescription = null, tint = palette.secondary, modifier = Modifier.padding(start = 16.dp).size(24.dp))
            }
        } else {
            ViajeText(stringResource(R.string.songdna_never_title), Modifier.padding(top = 18.dp), size = 18, color = palette.primary)
            ViajeText(stringResource(R.string.songdna_never_body), Modifier.padding(top = 3.dp), size = 14)
        }
        Row(Modifier.fillMaxWidth().padding(top = 26.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (onPlay != null) ViajePill(stringResource(R.string.songdna_play), onPlay, Modifier.weight(1f), icon = R.drawable.play, main = true) else Spacer(Modifier.weight(1f))
            ViajeRound(R.drawable.share, stringResource(R.string.songdna_share), onShare)
        }
    }
}

@Composable
private fun Figure(amount: String, unit: String, label: String) {
    val palette = LocalAppPalette.current
    Column {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(amount, style = viajeStyle(32, FontWeight.ExtraBold, palette.primary).copy(letterSpacing = (-0.05).em), maxLines = 1)
            if (unit.isNotEmpty()) Text(unit, style = viajeStyle(18, FontWeight.Bold, palette.primary), maxLines = 1, modifier = Modifier.padding(start = 3.dp, bottom = 5.dp))
        }
        ViajeText(label, size = 14, maxLines = 1)
    }
}

/** The twelve months beside the helix; touching one brings its rungs to the middle. */
@Composable
private fun BoxScope.YearStop(facts: DnaFacts, month: Int, high: Dp, onMonth: (Int) -> Unit) {
    val palette = LocalAppPalette.current
    val counts = facts.window.counts
    val max = (counts.maxOrNull() ?: 0).coerceAtLeast(1)
    Column(Modifier.padding(start = 20.dp, top = high * 0.15f).height(high * 0.5f)) {
        repeat(12) { i ->
            val on = i == month
            val name = dnaMonthShort(facts.window.end.minusMonths((11 - i).toLong()).monthValue)
            Row(
                Modifier.weight(1f).width(130.dp).clickable(remember { MutableInteractionSource() }, indication = null, role = Role.Button) { onMonth(i) },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    name.capitalized(),
                    style = viajeStyle(if (on) 16 else 14, if (on) FontWeight.ExtraBold else FontWeight.Medium, if (on) palette.primary else palette.secondary),
                    maxLines = 1,
                    modifier = Modifier.width(46.dp),
                )
                Box(Modifier.height(4.dp).width((6 + 58 * counts[i] / max).dp).clip(CircleShape).background(palette.primary.copy(alpha = if (on) 1f else 0.32f)))
            }
        }
    }
    Foot {
        val name = dnaMonthName(facts.window.end.minusMonths((11 - month).toLong()).monthValue).capitalized()
        ViajeTitle(if (month == facts.window.bestIndex) stringResource(R.string.songdna_month_yours, name) else name, size = 47)
        ViajeText(pluralStringResource(R.plurals.songdna_month_body, counts[month], counts[month]), Modifier.padding(top = 8.dp))
    }
}

/** The busiest week under the microscope: one rung per day. The lens has the same place and size as in the 3D. */
@Composable
private fun BoxScope.WeekStop(week: DnaWeek, facts: DnaFacts, wide: Dp, high: Dp) {
    val palette = LocalAppPalette.current
    val r = minOf(wide * 0.4615f, high * 0.225f)
    val cx = wide / 2
    val cy = high * 0.38f
    Canvas(Modifier.fillMaxSize()) {
        val c = Offset(cx.toPx(), cy.toPx())
        val rim = 8.dp.toPx()
        val metal = listOf(0xFFF4F5F8, 0xFF6C6E77, 0xFFD6D8DE, 0xFF3B3C42, 0xFFECEEF2, 0xFF7C7E87, 0xFFF4F5F8).map { Color(it) }
        drawCircle(Brush.sweepGradient(metal, c), r.toPx() + rim / 2, c, style = Stroke(rim))
        for (g in 0 until 360 step 6) {
            val a = g * PI.toFloat() / 180f
            val strong = g % 30 == 0
            val from = r.toPx() - 3.dp.toPx()
            val to = r.toPx() - (if (strong) 14 else 8).dp.toPx()
            drawLine(Color.White.copy(alpha = if (strong) 0.75f else 0.35f), c + Offset(sin(a), -cos(a)) * from, c + Offset(sin(a), -cos(a)) * to, 1.4.dp.toPx())
        }
    }
    repeat(7) { i ->
        val on = i == week.bestDay
        Text(
            dayName(i, TextStyle.NARROW),
            style = viajeStyle(if (on) 17 else 14, if (on) FontWeight.ExtraBold else FontWeight.SemiBold, Color.White.copy(alpha = if (on) 1f else 0.7f)),
            modifier = Modifier.offset(cx + r * 0.7f - (abs(i - 3) * 7).dp * (r / 180.dp), cy + r * (-0.64f + i * 0.214f) - 11.dp),
        )
    }
    Canvas(Modifier.padding(horizontal = 24.dp).offset(y = cy + r + 26.dp).fillMaxWidth().height(36.dp)) {
        val each = size.width / 52
        facts.weeks.forEachIndexed { i, v ->
            val h = size.height * v
            drawRoundRect(palette.primary.copy(alpha = if (i == facts.weekIndex) 1f else 0.3f), Offset(i * each, (size.height - h) / 2), Size(each * 0.58f, h), CornerRadius(each * 0.29f))
        }
    }
    Foot {
        ViajeText(stringResource(R.string.songdna_week_of, shortDate(week.monday)))
        ViajeTitle(pluralStringResource(R.plurals.songdna_plays, week.total, week.total), Modifier.padding(top = 2.dp), size = 54)
        val most = week.days[week.bestDay]
        ViajeText(
            if (most == week.total) stringResource(R.string.songdna_week_one_day, dayName(week.bestDay)) else pluralStringResource(R.plurals.songdna_week_best, most, most, dayName(week.bestDay)),
            Modifier.padding(top = 7.dp),
        )
    }
}

/** The gel of a laboratory: a column per day, the hours going down, a brighter band where it sounds more. */
@Composable
private fun BoxScope.HourStop(grid: Array<IntArray>, day: Int, hour: Int, tones: List<Color>, wide: Dp, high: Dp) {
    val palette = LocalAppPalette.current
    val left = 56.dp
    val top = high * 0.14f
    val tall = high * 0.5f
    val col = (wide - left - 30.dp) / 7
    val row = tall / 24
    val max = grid.maxOf { it.max() }.coerceAtLeast(1)
    Canvas(Modifier.offset(left - 4.dp, top - 6.dp).size(col * 7 + 8.dp, tall + 12.dp)) {
        val corner = CornerRadius(14.dp.toPx())
        // the glass of the plate stays dark in every theme, or the bands of light would not show
        drawRoundRect(Color(0xFF120F16).copy(alpha = if (palette.isDark) 0.72f else 0.96f), cornerRadius = corner)
        drawRoundRect(Brush.linearGradient(listOf(Color.White.copy(alpha = 0.16f), Color.Transparent, Color.White.copy(alpha = 0.08f))), cornerRadius = corner)
        drawRoundRect(Color.White.copy(alpha = 0.24f), cornerRadius = corner, style = Stroke(1.dp.toPx()))
        val x0 = 4.dp.toPx()
        val y0 = 6.dp.toPx()
        val c = col.toPx()
        val h = row.toPx()
        for (d in 1..6) drawLine(Color.White.copy(alpha = 0.07f), Offset(x0 + d * c, y0), Offset(x0 + d * c, size.height - y0), 1.dp.toPx())
        for (d in 0..6) for (k in 0..23) {
            val v = grid[d][k] / max.toFloat()
            if (v <= 0f) continue
            val tint = lerp(tones[(k * tones.size / 24 + d % 2).mod(tones.size)], Color.White, 0.2f)
            val hh = h * (0.34f + 0.46f * v)
            val y = y0 + k * h + (h - hh) / 2
            // three wider and fainter bands make the glow; a real blur would be too heavy for a small phone
            for (g in 3 downTo 1) {
                val e = g * 2.2f.dp.toPx()
                drawRoundRect(tint.copy(alpha = 0.13f * (0.4f + v)), Offset(x0 + d * c + 5.dp.toPx() - e / 2, y - e), Size(c - 10.dp.toPx() + e, hh + 2 * e), CornerRadius(hh / 2 + e))
            }
            drawRoundRect(tint.copy(alpha = 0.45f + 0.55f * v), Offset(x0 + d * c + 5.dp.toPx(), y), Size(c - 10.dp.toPx(), hh), CornerRadius(hh / 2))
            if (v > 0.4f) drawRoundRect(Color.White.copy(alpha = v * 0.8f), Offset(x0 + d * c + 9.dp.toPx(), y + hh * 0.3f), Size(c - 18.dp.toPx(), hh * 0.28f), CornerRadius(2.dp.toPx()))
        }
        drawRoundRect(Color.White, Offset(x0 + day * c + 1.dp.toPx(), y0 + hour * h - 1.dp.toPx()), Size(c - 2.dp.toPx(), h + 2.dp.toPx()), CornerRadius(h / 2), style = Stroke(2.dp.toPx()))
    }
    val hours = remember { DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(Locale.getDefault(), "H"), Locale.getDefault()) }
    listOf(0, 6, 12, 18, 23).forEach { k ->
        Text(
            LocalTime.of(k, 0).format(hours),
            style = viajeStyle(12, FontWeight.Medium, palette.secondary),
            textAlign = TextAlign.End,
            maxLines = 1,
            modifier = Modifier.offset(4.dp, top + row * k + row / 2 - 8.dp).width(42.dp),
        )
    }
    repeat(7) { d ->
        Text(
            dayName(d, TextStyle.NARROW),
            style = viajeStyle(15, if (d == day) FontWeight.ExtraBold else FontWeight.Medium, if (d == day) palette.primary else palette.secondary),
            textAlign = TextAlign.Center,
            modifier = Modifier.offset(left + col * d, top + tall + 10.dp).width(col),
        )
    }
    Foot {
        ViajeTitle(
            stringResource(
                when (dnaMoment(hour)) {
                    DnaMoment.Dawn -> R.string.songdna_moment_dawn
                    DnaMoment.Morning -> R.string.songdna_moment_morning
                    DnaMoment.Afternoon -> R.string.songdna_moment_afternoon
                    DnaMoment.Night -> R.string.songdna_moment_night
                },
            ),
        )
        ViajeText(stringResource(R.string.songdna_moment_body, dayName(day).capitalized(), clock(LocalTime.of(hour, 0))), Modifier.padding(top = 8.dp))
    }
}

/** Your most played songs of the artist as chromosomes, this one in colour. */
@Composable
private fun BoxScope.ArtistStop(info: DnaSongInfo, place: Int, others: List<DnaSibling>, wide: Dp, high: Dp) {
    val palette = LocalAppPalette.current
    val spots = listOf(0.16f to 0.38f, 0.825f to 0.41f, 0.16f to 0.65f, 0.825f to 0.675f)
    others.take(4).forEachIndexed { i, song ->
        val (x, y) = spots[i]
        Column(Modifier.offset(wide * x - 60.dp, high * y).width(120.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(song.title, style = viajeStyle(14, FontWeight.Bold, palette.primary), maxLines = 1, overflow = TextOverflow.Ellipsis)
            ViajeText(pluralStringResource(R.plurals.songdna_plays, song.plays, song.plays), size = 13, maxLines = 1)
        }
    }
    Foot(48.dp) {
        val artist = info.artistName.orEmpty()
        ViajeTitle(stringResource(R.string.songdna_number, place))
        ViajeText(
            when {
                place == 1 -> stringResource(R.string.songdna_story_rank_first, artist)
                place == 2 -> stringResource(R.string.songdna_number_two_body, artist, others.first().title)
                else -> stringResource(R.string.songdna_number_body, artist, others.first().title)
            },
            Modifier.padding(top = 8.dp),
        )
    }
}

@Composable
private fun BoxScope.PartnerStop(info: DnaSongInfo, mix: MixState, mine: Int, onMix: () -> Unit, onOpen: () -> Unit, onOther: () -> Unit, onRetry: () -> Unit) {
    val palette = LocalAppPalette.current
    val result = (mix as? MixState.Ready)?.result
    val partner = result?.partner
    Foot(28.dp) {
        when {
            mix == MixState.Offline -> {
                ViajeTitle(stringResource(R.string.songdna_offline_title), size = 47)
                ViajeText(stringResource(R.string.songdna_offline_body), Modifier.padding(top = 7.dp))
                ViajePill(stringResource(R.string.songdna_retry), onRetry, Modifier.fillMaxWidth().padding(top = 26.dp), icon = R.drawable.refresh, main = true)
            }
            partner == null -> {
                val loading = stringResource(R.string.songdna_searching)
                Column(Modifier.semantics { contentDescription = loading }) {
                    ViajeBone(Modifier.size(58.dp))
                    ViajeBone(Modifier.padding(top = 14.dp).width(230.dp).height(44.dp))
                    ViajeBone(Modifier.padding(top = 10.dp).width(270.dp).height(15.dp))
                    ViajeBone(Modifier.padding(top = 26.dp).fillMaxWidth().height(56.dp))
                }
            }
            else -> {
                Row(
                    Modifier.clip(CircleShape).clickable(onClickLabel = stringResource(R.string.songdna_open_mix), role = Role.Button, onClick = onOpen).padding(end = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Medal(info.thumbnail, 58.dp)
                    Medal(partner.thumbnail, 58.dp, Modifier.offset(x = (-14).dp).border(3.dp, viajeShade(), CircleShape))
                    Icon(painterResource(R.drawable.chevron_right_px), contentDescription = null, tint = palette.secondary, modifier = Modifier.size(24.dp))
                }
                ViajeTitle(partner.title, Modifier.padding(top = 14.dp), size = 47)
                val like = stringResource(R.string.songdna_partner_body, info.artistName.orEmpty())
                ViajeText(if (mine > 0) like + " " + pluralStringResource(R.plurals.songdna_partner_yours, mine, mine) else like, Modifier.padding(top = 7.dp))
                Row(Modifier.fillMaxWidth().padding(top = 26.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ViajePill(stringResource(R.string.songdna_hear_mix), onMix, Modifier.weight(1f), icon = R.drawable.play, main = true, enabled = result.songs.isNotEmpty())
                    if (result.related.size > 1) ViajePill(stringResource(R.string.songdna_other_artist), onOther, Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun Medal(url: String?, size: Dp, modifier: Modifier = Modifier) {
    AsyncImage(
        model = url,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = modifier.size(size).shadow(10.dp, CircleShape).clip(CircleShape).background(LocalAppPalette.current.tile).border(2.dp, Color.White.copy(alpha = 0.42f), CircleShape),
    )
}

/** Looking down the helix: the covers of the related songs around this one. */
@Composable
private fun BoxScope.FamilyStop(info: DnaSongInfo, songs: List<MixSong>, wide: Dp, high: Dp, onPlay: (Int) -> Unit, onShuffle: () -> Unit) {
    val ink = LocalAppPalette.current.primary
    val shown = songs.take(11)
    val rx = wide * 0.374f
    val ry = high * 0.215f
    val cy = high * 0.4f
    fun spot(i: Int): Pair<Dp, Dp> {
        val a = -PI.toFloat() / 2 + i * 2 * PI.toFloat() / shown.size
        return wide / 2 + rx * cos(a) to cy + ry * sin(a)
    }
    Canvas(Modifier.fillMaxSize()) {
        repeat(shown.size) { i ->
            val (x, y) = spot(i)
            drawLine(ink.copy(alpha = 0.34f), Offset(size.width / 2, cy.toPx()), Offset(x.toPx(), y.toPx()), 1.6.dp.toPx())
        }
    }
    shown.forEachIndexed { i, song ->
        val (x, y) = spot(i)
        val s = listOf(62.dp, 50.dp, 56.dp)[i % 3]
        val name = song.media.title
        Medal(song.media.thumbnailUrl, s, Modifier.offset(x - s / 2, y - s / 2).clickable(remember { MutableInteractionSource() }, indication = null, role = Role.Button) { onPlay(i) }.semantics { contentDescription = name })
    }
    Medal(info.thumbnail, 100.dp, Modifier.offset(wide / 2 - 50.dp, cy - 50.dp).border(4.dp, Color.White.copy(alpha = 0.82f), CircleShape).clearAndSetSemantics {})
    Foot(28.dp) {
        ViajeTitle(pluralStringResource(R.plurals.songdna_family_count, songs.size, songs.size), size = 47)
        ViajeText(stringResource(R.string.songdna_family_body, info.artistName.orEmpty()), Modifier.padding(top = 7.dp))
        Row(Modifier.fillMaxWidth().padding(top = 26.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ViajePill(stringResource(R.string.songdna_hear_family), { onPlay(0) }, Modifier.weight(1f), icon = R.drawable.play, main = true)
            ViajeRound(R.drawable.shuffle, stringResource(R.string.songdna_shuffle), onShuffle)
        }
    }
}
