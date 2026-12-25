/*
 * Dezzy Project Original (2026)
 * Dezzy (github.com/dezzy-music)
 * Licensed Under GPL-3.0 | see git history for contributors
 */

// RadioViaje.kt: the immersive Radio. A planet you spin with a finger (countries with stations glow), your country in relief with one
// antenna per station, and the radio that plays. The 3D is assets/viaje3d/radio.js; every text and button here is Compose.
// The old catalog (search, genres, favorites, recent, country picker) stays in RadioScreen: swipe up or tap the list button to reach it.

package com.mochyy.mochymusic.radio

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mochyy.mochymusic.ui.screens.songdna.dnaBottomPadding
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.ui.component.viaje.Viaje3d
import com.mochyy.mochymusic.ui.component.viaje.Viaje3dState
import com.mochyy.mochymusic.ui.component.viaje.ViajeBone
import com.mochyy.mochymusic.ui.component.viaje.ViajeLook
import com.mochyy.mochymusic.ui.component.viaje.ViajePhase
import com.mochyy.mochymusic.ui.component.viaje.ViajePill
import com.mochyy.mochymusic.ui.component.viaje.ViajeRound
import com.mochyy.mochymusic.ui.component.viaje.ViajeShade
import com.mochyy.mochymusic.ui.component.viaje.ViajeText
import com.mochyy.mochymusic.ui.component.viaje.ViajeTitle
import com.mochyy.mochymusic.ui.component.viaje.viajeLook
import com.mochyy.mochymusic.ui.component.viaje.viajeShade
import com.mochyy.mochymusic.ui.component.viaje.viajeStyle
import com.mochyy.mochymusic.ui.player.menu.SleepTimerSheet
import com.mochyy.mochymusic.ui.screens.experiences.rememberReduceMotion
import java.text.NumberFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

private const val StageWorld = 0
private const val StageCountry = 1
private const val StageRadio = 2

private fun rgb(c: Color) = "${(c.red * 255).roundToInt()},${(c.green * 255).roundToInt()},${(c.blue * 255).roundToInt()}"

@Composable
internal fun RadioViaje(
    viaje: Viaje3dState,
    stations: List<RadioStation>,
    loading: Boolean,
    error: Boolean,
    country: String,
    worldwide: Boolean,
    station: RadioStation?,
    playing: Boolean,
    connecting: String?,
    favorites: List<RadioStation>,
    message: Int,
    filters: @Composable () -> Unit,
    onPickCountry: (String) -> Unit,
    onTune: (RadioStation) -> Unit,
    onFavorite: (RadioStation) -> Unit,
    onRetry: () -> Unit,
    onSearch: () -> Unit,
    onMenu: () -> Unit,
    onBack: () -> Unit,
    onList: () -> Unit,
    onOpenPlayer: () -> Unit,
) {
    val colors = LocalRadioColors.current
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    val scope = rememberCoroutineScope()
    val bottom = dnaBottomPadding()
    val ready = viaje.phase == ViajePhase.Ready
    val library by RadioStore.library.collectAsState()
    val track by RadioStore.track.collectAsState()

    var stage by rememberSaveable { mutableStateOf(StageWorld) }
    var selected by rememberSaveable { mutableStateOf(country.uppercase()) }
    var marked by rememberSaveable { mutableStateOf(false) }
    var idx by remember { mutableIntStateOf(0) }
    var focus by remember { mutableStateOf<RadioStation?>(null) }
    var history by remember { mutableStateOf(false) }
    var sleep by remember { mutableStateOf(false) }
    // stations per country, from the directory; null while it loads, empty if it could not be reached
    var counts by remember { mutableStateOf<List<Pair<String, Int>>?>(null) }

    LaunchedEffect(Unit) {
        counts = try {
            RadioBrowser.countries().filter { it.stationCount > 0 }.map { it.code.uppercase() to it.stationCount }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
    }
    LaunchedEffect(country) {
        selected = country.uppercase()
        if (ready) viaje.call("ir(${JSONObject.quote(selected)})")
    }
    LaunchedEffect(station?.id) { if (station != null) focus = station }
    val current = focus ?: station
    LaunchedEffect(stage, current) { if (stage == StageRadio && current == null) stage = StageCountry }

    fun countryName(code: String) = Locale("", code).getDisplayCountry(locale)
    val inCountry = remember(stations, country, worldwide) {
        stations.filter { worldwide || it.countryCode.isBlank() || it.countryCode.equals(country, true) }.sortedByDescending { it.clicks }
    }
    // the city view groups stations by the real state/region the directory gives them; no name, no city view
    var city by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(country) { city = null }
    val cityOffer = remember(inCountry) {
        inCountry.filter { it.state.isNotBlank() }.groupBy { it.state.trim() }.filterValues { it.size >= 2 }
            .maxByOrNull { e -> e.value.sumOf { it.clicks.toLong() } }?.key
    }
    val shown = remember(inCountry, city) {
        city?.let { c -> inCountry.filter { it.state.trim() == c }.take(12) } ?: inCountry.take(24)
    }
    val waiting = shown.isEmpty() && (loading || stations.isNotEmpty())
    val numbers = remember(locale) { NumberFormat.getInstance(locale) }

    // what the 3D draws now, and when it should still look grey
    val sceneLoading = when (stage) {
        StageWorld -> counts == null
        StageCountry -> waiting
        else -> false
    }
    val accent = colors.accent
    LaunchedEffect(ready, sceneLoading, accent) {
        if (!ready) return@LaunchedEffect
        if (sceneLoading) viaje.call("gris()") else viaje.call("tinta('${rgb(accent)}','${rgb(lerp(accent, Color(0xFF6C7BE0), 0.45f))}')")
    }
    LaunchedEffect(ready, stage, counts) {
        if (!ready || stage != StageWorld) return@LaunchedEffect
        val rows = JSONArray()
        counts?.forEach { rows.put(JSONArray().put(it.first).put(it.second)) }
        // the planet writes each country's name on it, in the person's language
        val names = JSONObject()
        counts?.forEach { names.put(it.first, countryName(it.first)) }
        viaje.call("va('mundo',${JSONObject().put("cc", rows).put("sel", selected).put("nom", names)})")
    }
    LaunchedEffect(ready, stage, shown, country, city) {
        if (!ready || stage != StageCountry) return@LaunchedEffect
        val top = shown.maxOfOrNull { it.clicks }?.coerceAtLeast(1) ?: 1
        val ants = JSONArray()
        shown.forEach { s ->
            s.logo?.let { viaje.covers[s.id] = it }
            val row = JSONObject().put("id", s.id).put("w", sqrt(s.clicks.toDouble() / top))
            s.lat?.let { row.put("la", it) }
            s.lon?.let { row.put("lo", it) }
            ants.put(row)
        }
        if (city != null) viaje.call("va('ciudad',${JSONObject().put("k", city).put("ants", ants)})")
        else viaje.call("va('pais',${JSONObject().put("cc", country.uppercase()).put("ants", ants)})")
        viaje.call("ant($idx)")
    }
    LaunchedEffect(ready, stage, idx) { if (ready && stage == StageCountry) viaje.call("ant($idx)") }
    LaunchedEffect(ready, stage, current?.id) {
        if (!ready || stage != StageRadio || current == null) return@LaunchedEffect
        current.logo?.let { viaje.covers[current.id] = it }
        val logo = if (current.logo != null) JSONObject.quote(current.id) else "null"
        viaje.call("va('aparato',{logo:$logo,on:$playing})")
    }
    LaunchedEffect(ready, playing, stage) { if (ready && stage == StageRadio) viaje.call("suena($playing)") }
    LaunchedEffect(shown) { idx = 0 }

    BackHandler(enabled = stage > StageWorld) { if (stage == StageCountry && city != null) city = null else stage -= 1 }

    fun listen(s: RadioStation) {
        focus = s
        onTune(s)
        stage = StageRadio
    }

    fun release() {
        scope.launch {
            val code = viaje.ask("suelta()")?.let { runCatching { JSONObject(it).getString("c") }.getOrNull() }
            if (code != null) {
                selected = code
                marked = true
            }
        }
    }

    fun enter() {
        if (selected != country.uppercase()) onPickCountry(selected)
        idx = 0
        stage = StageCountry
    }

    val look = viajeLook()
    val shade = when (look) {
        ViajeLook.Dark -> Color.Black
        ViajeLook.Light -> Color(0xFFF4F2F3)
        ViajeLook.Clear -> viajeShade()
    }
    val tapCountry = stringResource(R.string.radio_viaje_tap_country)
    val hint = if (stage == StageWorld) "$tapCountry. ${stringResource(R.string.radio_viaje_spin_hint)}" else stringResource(R.string.radio_viaje_antenna_hint)

    Box(Modifier.fillMaxSize()) {
        // the globe sits a little higher, so the buttons over the mini player do not land on it
        Viaje3d("radio", viaje, look, rememberReduceMotion(), Modifier.fillMaxSize(), foot = if (stage == StageWorld) 56.dp else 0.dp, glass = true)
        ViajeShade((if (stage == StageRadio) 280.dp else 260.dp) + bottom, Modifier.align(Alignment.BottomCenter), color = shade, soft = com.mochyy.mochymusic.ui.component.viaje.viajeGlass(viaje))
        // the whole screen is the touch area of the 3D; buttons and rows above it take their own touches
        if (stage != StageRadio) {
            Box(
                Modifier
                    .fillMaxSize()
                    .semantics { contentDescription = hint }
                    .pointerInput(stage, ready, shown) {
                        if (ready && stage == StageCountry) {
                            detectTapGestures { at ->
                                scope.launch {
                                    val hit = viaje.ask("toca(${at.x / size.width},${at.y / size.height})")?.toIntOrNull() ?: -1
                                    if (hit in shown.indices) {
                                        idx = hit
                                        listen(shown[hit])
                                    }
                                }
                            }
                        } else if (ready && stage == StageWorld) {
                            detectTapGestures { at ->
                                scope.launch {
                                    val code = viaje.ask("elige(${at.x / size.width},${at.y / size.height})")
                                        ?.let { runCatching { JSONObject(it).getString("c") }.getOrNull() } ?: return@launch
                                    // a second touch on the marked country goes in
                                    if (marked && code == selected) enter()
                                    selected = code
                                    marked = true
                                }
                            }
                        }
                    }
                    .pointerInput(stage, ready, shown) {
                        if (ready && stage == StageWorld) {
                            detectDragGestures(onDragEnd = { release() }, onDragCancel = { release() }) { change, drag ->
                                change.consume()
                                viaje.call("gira(${drag.x},${drag.y})")
                            }
                        } else if (ready && stage == StageCountry) {
                            var sum = 0f
                            detectHorizontalDragGestures(onDragStart = { sum = 0f }) { change, dx ->
                                change.consume()
                                sum += dx
                                if (sum <= -64f && idx < shown.size - 1) {
                                    idx += 1
                                    sum = 0f
                                } else if (sum >= 64f && idx > 0) {
                                    idx -= 1
                                    sum = 0f
                                }
                            }
                        }
                    },
            )
        }

        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            if (stage == StageRadio) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    ViajeRound(R.drawable.expand_more, stringResource(R.string.radio_back), { stage = StageCountry }, size = 48.dp)
                    Spacer(Modifier.weight(1f))
                    Row(
                        Modifier.clip(CircleShape).background(Color(0xFFFF3B30)).padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(Modifier.size(7.dp).background(Color.White, CircleShape))
                        Text(stringResource(R.string.radio_live), style = viajeStyle(12, FontWeight.ExtraBold, Color.White))
                    }
                    Spacer(Modifier.weight(1f))
                    ViajeRound(R.drawable.expand_less, stringResource(R.string.radio_viaje_player), onOpenPlayer, size = 48.dp)
                }
            } else {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    ViajeRound(R.drawable.arrow_back, stringResource(R.string.radio_back), { if (stage == StageCountry && city != null) city = null else if (stage == StageCountry) stage = StageWorld else onBack() }, size = 48.dp)
                    Spacer(Modifier.weight(1f))
                    ViajeRound(R.drawable.search_outline, stringResource(R.string.radio_search), onSearch, size = 48.dp)
                    Spacer(Modifier.width(8.dp))
                    ViajeRound(R.drawable.more_horiz, stringResource(R.string.radio_viaje_menu), onMenu, size = 48.dp)
                }
                Column(Modifier.padding(horizontal = 24.dp, vertical = 4.dp)) {
                    if (stage == StageWorld) {
                        ViajeTitle(if (marked) countryName(selected) else stringResource(R.string.radio_title))
                        val total = counts?.firstOrNull { it.first == selected }?.second
                        when {
                            counts == null -> ViajeBone(Modifier.padding(top = 10.dp).width(190.dp).height(16.dp))
                            marked && total != null -> ViajeText(pluralStringResource(R.plurals.radio_viaje_stations, total, numbers.format(total)), Modifier.padding(top = 6.dp))
                            else -> ViajeText(tapCountry, Modifier.padding(top = 6.dp))
                        }
                    } else {
                        ViajeTitle(city ?: countryName(country))
                        ViajeText(stringResource(R.string.radio_popular, city ?: countryName(country)), Modifier.padding(top = 6.dp))
                    }
                }
            }
            Spacer(Modifier.weight(1f))

            when (stage) {
                StageWorld -> Column(
                    Modifier
                        .fillMaxWidth()
                        .pointerInput(Unit) {
                            // swiping up on this panel opens the full list
                            var sum = 0f
                            detectVerticalDragGestures(onDragStart = { sum = 0f }, onDragEnd = { if (sum < -60f) onList() }) { change, dy ->
                                change.consume()
                                sum += dy
                            }
                        }
                        .padding(start = 20.dp, end = 20.dp, bottom = bottom + 8.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        ViajePill(stringResource(R.string.radio_viaje_enter, countryName(selected)), { enter() }, Modifier.weight(1f), main = true)
                        ViajeRound(R.drawable.queue_music, stringResource(R.string.radio_viaje_all), onList)
                    }
                    filters()
                    if (favorites.isNotEmpty()) {
                        Text(
                            stringResource(R.string.radio_favorites),
                            style = viajeStyle(17, FontWeight.Bold, colors.text),
                            modifier = Modifier.padding(start = 4.dp).semantics { heading() },
                        )
                        favorites.take(2).forEach { s ->
                            RadioViajeRow(
                                s, summary(s, numbers), false, playing && s.id == station?.id, connecting == s.id, true,
                                { onFavorite(s) }, { listen(s) },
                            )
                        }
                    }
                }
                StageCountry -> Column(
                    Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = bottom + 8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    filters()
                    if (message != 0) Text(stringResource(message), style = viajeStyle(13, FontWeight.Medium, colors.text))
                    val list = rememberLazyListState()
                    LaunchedEffect(idx) { if (idx in shown.indices) list.animateScrollToItem(idx) }
                    when {
                        waiting -> Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            repeat(3) {
                                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                    ViajeBone(Modifier.size(48.dp))
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        ViajeBone(Modifier.width(170.dp).height(15.dp))
                                        ViajeBone(Modifier.width(100.dp).height(11.dp))
                                    }
                                }
                            }
                        }
                        shown.isEmpty() -> Column {
                            Text(
                                stringResource(if (error) (if (radioOffline(context)) R.string.radio_offline else R.string.radio_catalog_error) else R.string.radio_empty),
                                style = viajeStyle(14, FontWeight.Medium, colors.secondary),
                            )
                            if (error) TextButton(onClick = onRetry) { Text(stringResource(R.string.radio_retry), color = colors.text) }
                        }
                        else -> LazyColumn(state = list, modifier = Modifier.fillMaxWidth().heightIn(max = minOf(196.dp, (LocalConfiguration.current.screenHeightDp * 0.24f).dp)), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            itemsIndexed(shown, key = { _, s -> "viaje_${s.id}" }) { i, s ->
                                RadioViajeRow(
                                    s, summary(s, numbers), i == idx, playing && s.id == station?.id, connecting == s.id,
                                    favorites.any { it.id == s.id }, { onFavorite(s) },
                                    { idx = i; listen(s) },
                                )
                            }
                        }
                    }
                    if (city == null && cityOffer != null) {
                        ViajePill(stringResource(R.string.radio_viaje_city, cityOffer), { city = cityOffer; idx = 0 }, Modifier.fillMaxWidth(), icon = R.drawable.language)
                    }
                    ViajePill(stringResource(R.string.radio_viaje_all), onList, Modifier.fillMaxWidth(), icon = R.drawable.queue_music)
                }
                else -> current?.let { s ->
                    val isNow = station?.id == s.id
                    val on = playing && isNow
                    val now = track.takeIf { isNow }
                    val kbps = if (s.bitrate > 0) stringResource(R.string.radio_bitrate, s.bitrate) else null
                    Column(Modifier.fillMaxWidth().padding(start = 24.dp, end = 16.dp, bottom = bottom + 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.Bottom) {
                            Column(Modifier.weight(1f)) {
                                ViajeTitle(s.name, size = 42)
                                ViajeText(listOfNotNull(s.location.takeIf { it.isNotBlank() }, kbps).joinToString(" · "), Modifier.padding(top = 6.dp), maxLines = 1)
                            }
                            RadioFavorite(favorites.any { it.id == s.id }) { onFavorite(s) }
                        }
                        if (message != 0) ViajeText(stringResource(message), size = 13, color = colors.text)
                        now?.let { t ->
                            ViajeText(
                                listOf(t.title, t.artist).filter(String::isNotBlank).joinToString(" · "),
                                Modifier.clip(RoundedCornerShape(10.dp)).clickable { history = true }.padding(vertical = 4.dp),
                                maxLines = 1,
                            )
                        }
                        Row(Modifier.fillMaxWidth().padding(end = 8.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            ViajePill(stringResource(R.string.radio_sleep), { sleep = true }, icon = R.drawable.sleep_timer)
                            if (connecting == s.id) {
                                ViajeBone(Modifier.size(72.dp).clip(CircleShape))
                            } else {
                                ViajeRound(
                                    if (on) R.drawable.pause else R.drawable.play,
                                    stringResource(if (on) R.string.radio_pause else R.string.radio_play),
                                    { onTune(s) },
                                    size = 72.dp,
                                    main = true,
                                )
                            }
                            ViajePill(stringResource(R.string.radio_track_history), { history = true }, icon = R.drawable.history)
                        }
                    }
                }
            }
        }
    }

    if (sleep) SleepTimerSheet(allowEndOfSong = false, onDismiss = { sleep = false })
    if (history) {
        val clock = remember(context) { android.text.format.DateFormat.getTimeFormat(context) }
        val songs = current?.let { library.tracks[it.id] }.orEmpty()
        AlertDialog(
            onDismissRequest = { history = false },
            title = { Text(stringResource(R.string.radio_track_history)) },
            text = {
                if (songs.isEmpty()) {
                    Text(stringResource(R.string.radio_history_empty))
                } else {
                    LazyColumn(Modifier.heightIn(max = 360.dp)) {
                        itemsIndexed(songs) { _, song ->
                            Row(Modifier.fillMaxWidth().heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                Text(clock.format(Date(song.playedAt)), fontSize = 12.sp)
                                Column(Modifier.weight(1f)) {
                                    Text(song.title, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    if (song.artist.isNotBlank()) Text(song.artist, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { history = false }) { Text(stringResource(R.string.radio_close)) } },
        )
    }
}

/** "4,120 ♥ · 38,000 plays" when the directory has the numbers, else the genre and place. */
@Composable
private fun summary(s: RadioStation, numbers: NumberFormat): String =
    if (s.votes > 0 || s.clicks > 0) {
        stringResource(R.string.radio_vote_counts, numbers.format(s.votes), numbers.format(s.clicks))
    } else {
        listOfNotNull(s.genres.firstOrNull(), s.location.takeIf(String::isNotBlank)).joinToString(" · ")
    }

@Composable
private fun RadioViajeRow(
    station: RadioStation,
    summary: String,
    selected: Boolean,
    playing: Boolean,
    connecting: Boolean,
    favorite: Boolean,
    onFavorite: () -> Unit,
    onClick: () -> Unit,
) {
    val colors = LocalRadioColors.current
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(if (selected) colors.pill else Color.Transparent)
            .clickable(onClickLabel = stringResource(if (playing) R.string.radio_pause else R.string.radio_play), onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        StationLogo(station, Modifier.size(48.dp), RoundedCornerShape(12.dp), lettering = 20)
        Column(Modifier.weight(1f)) {
            Text(station.name, style = viajeStyle(15, FontWeight.Bold, colors.text), maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (summary.isNotBlank()) Text(summary, style = viajeStyle(12, FontWeight.Medium, colors.secondary), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        RadioFavorite(favorite, onFavorite)
        if (connecting) {
            ViajeBone(Modifier.size(28.dp).clip(CircleShape))
        } else {
            Icon(painterResource(if (playing) R.drawable.pause else R.drawable.play), contentDescription = null, tint = colors.text, modifier = Modifier.size(28.dp))
        }
    }
}
