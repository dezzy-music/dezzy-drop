/*
 * Dezzy Project Original (2026)
 * Dezzy (github.com/dezzy-music)
 * Licensed Under GPL-3.0 | see git history for contributors
 */

// PodcastViaje.kt: the immersive Podcasts home. A street of 20 doors (19 real genres plus "Terror at midnight", which searches),
// swipe to change door, tap to open it and see that genre's real shows, and a wall with every door. The 3D is assets/viaje3d/podcast.js;
// every text and button here is Compose. The old catalog stays in PodcastScreen behind the list button.

package com.mochyy.mochymusic.podcast

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.IntOffset
import com.mochyy.mochymusic.ui.screens.songdna.dnaBottomPadding
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.radio.LocalRadioColors
import com.mochyy.mochymusic.radio.radioOffline
import com.mochyy.mochymusic.ui.component.viaje.Viaje3d
import com.mochyy.mochymusic.ui.component.viaje.Viaje3dState
import com.mochyy.mochymusic.ui.component.viaje.ViajeBone
import com.mochyy.mochymusic.ui.component.viaje.ViajeLook
import com.mochyy.mochymusic.ui.component.viaje.ViajePhase
import com.mochyy.mochymusic.ui.component.viaje.ViajePill
import com.mochyy.mochymusic.ui.component.viaje.ViajeRail
import com.mochyy.mochymusic.ui.component.viaje.ViajeRound
import com.mochyy.mochymusic.ui.component.viaje.ViajeShade
import com.mochyy.mochymusic.ui.component.viaje.ViajeText
import com.mochyy.mochymusic.ui.component.viaje.ViajeTitle
import com.mochyy.mochymusic.ui.component.viaje.viajeLook
import com.mochyy.mochymusic.ui.component.viaje.viajeShade
import com.mochyy.mochymusic.ui.component.viaje.viajeStyle
import com.mochyy.mochymusic.ui.screens.experiences.rememberReduceMotion
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import org.json.JSONArray
import org.json.JSONObject

private const val StageStreet = 0
private const val StageGenre = 1
private const val StageWall = 2
private const val WallPerPage = 7

/** One door: [key] is the name podcast.js knows it by; a null [genre] is the search door. */
private class PodcastDoor(val key: String, val genre: PodcastGenre?, val label: Int)

// same order as the PU list in podcast.js
private val Doors = listOf(
    PodcastDoor("artes", PodcastGenre.Arts, R.string.podcast_genre_arts),
    PodcastDoor("negocios", PodcastGenre.Business, R.string.podcast_genre_business),
    PodcastDoor("comedia", PodcastGenre.Comedy, R.string.podcast_genre_comedy),
    PodcastDoor("educacion", PodcastGenre.Education, R.string.podcast_genre_education),
    PodcastDoor("ficcion", PodcastGenre.Fiction, R.string.podcast_genre_fiction),
    PodcastDoor("gobierno", PodcastGenre.Government, R.string.podcast_genre_government),
    PodcastDoor("salud", PodcastGenre.HealthFitness, R.string.podcast_genre_health),
    PodcastDoor("historia", PodcastGenre.History, R.string.podcast_genre_history),
    PodcastDoor("ninos", PodcastGenre.KidsFamily, R.string.podcast_genre_kids),
    PodcastDoor("ocio", PodcastGenre.Leisure, R.string.podcast_genre_leisure),
    PodcastDoor("musica", PodcastGenre.Music, R.string.podcast_genre_music),
    PodcastDoor("noticias", PodcastGenre.News, R.string.podcast_genre_news),
    PodcastDoor("religion", PodcastGenre.ReligionSpirituality, R.string.podcast_genre_religion),
    PodcastDoor("ciencia", PodcastGenre.Science, R.string.podcast_genre_science),
    PodcastDoor("sociedad", PodcastGenre.SocietyCulture, R.string.podcast_genre_society),
    PodcastDoor("deportes", PodcastGenre.Sports, R.string.podcast_genre_sports),
    PodcastDoor("cine", PodcastGenre.TvFilm, R.string.podcast_genre_tv_film),
    PodcastDoor("tecnologia", PodcastGenre.Technology, R.string.podcast_genre_technology),
    PodcastDoor("crimen", PodcastGenre.TrueCrime, R.string.podcast_genre_true_crime),
    PodcastDoor("terror", null, R.string.podcast_viaje_terror),
)

@Composable
internal fun PodcastViaje(
    viaje: Viaje3dState,
    shows: List<PodcastResult>,
    loading: Boolean,
    loadingMore: Boolean,
    hasMore: Boolean,
    error: Boolean,
    country: String,
    countryName: String,
    onGenre: (PodcastGenre) -> Unit,
    onLoadMore: () -> Unit,
    onRetry: () -> Unit,
    onOpen: (String) -> Unit,
    onMenu: () -> Unit,
    onSearch: () -> Unit,
    onList: () -> Unit,
) {
    val colors = LocalRadioColors.current
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    val bottom = dnaBottomPadding()
    val ready = viaje.phase == ViajePhase.Ready

    var stage by rememberSaveable { mutableIntStateOf(StageStreet) }
    var door by rememberSaveable { mutableIntStateOf(0) }
    var wallPage by rememberSaveable { mutableIntStateOf(0) }
    var dir by remember { mutableIntStateOf(1) }
    val current = Doors[door]
    val isTerror = current.genre == null

    // the search door: real results for the word "horror" in the app's language
    val query = stringResource(R.string.podcast_viaje_terror_query)
    var terror by remember { mutableStateOf<List<PodcastResult>>(emptyList()) }
    var terrorLoading by remember { mutableStateOf(false) }
    var terrorError by remember { mutableStateOf(false) }
    var terrorTry by remember { mutableIntStateOf(0) }
    LaunchedEffect(stage, isTerror, query, country, terrorTry) {
        if (stage != StageGenre || !isTerror) return@LaunchedEffect
        terrorLoading = true
        terrorError = false
        PodcastDirectory.available { PodcastDirectory.searchPage(query, country, PodcastSearchCursor()) }
            .onSuccess { terror = it.results.distinctBy { r -> r.feed } }
            .onFailure { terrorError = true }
        terrorLoading = false
    }
    val list = if (isTerror) terror else shows
    val busy = if (isTerror) terrorLoading else loading
    val failed = if (isTerror) terrorError else error

    // the words printed on some doors, already translated
    val words = stringResource(R.string.podcast_viaje_word_detective).uppercase(locale).let { d ->
        JSONObject()
            .put("d", d)
            .put("h", stringResource(R.string.podcast_viaje_word_today).uppercase(locale))
            .put("a", stringResource(R.string.podcast_viaje_word_onair).uppercase(locale))
            .put("j", stringResource(R.string.podcast_viaje_word_play).uppercase(locale))
            .put("e", stringResource(R.string.podcast_viaje_word_scene).uppercase(locale))
            .put("t", stringResource(R.string.podcast_viaje_word_take).uppercase(locale))
            .put("r", stringResource(R.string.podcast_viaje_word_roll).uppercase(locale))
            .put("c", stringResource(R.string.podcast_viaje_word_tape).uppercase(locale))
    }

    val wordsKey = words.toString()
    LaunchedEffect(ready, stage, door, wordsKey) {
        if (ready && stage == StageStreet) {
            viaje.call("puerta('calle',${JSONObject().put("k", current.key).put("dir", dir).put("w", words)})")
        }
    }
    val covers = list.take(6)
    LaunchedEffect(ready, stage, door, wordsKey, busy, covers) {
        if (!ready || stage != StageGenre) return@LaunchedEffect
        val ids = JSONArray()
        // the page keeps each cover by its name, so the name has to be the show's own and not its place in the list
        covers.forEach { s ->
            s.image?.let {
                viaje.covers[s.feed] = it
                ids.put(s.feed)
            }
        }
        viaje.call("puerta('abre',${JSONObject().put("k", current.key).put("ids", ids).put("carga", busy && covers.isEmpty()).put("w", words)})")
    }
    val pageKeys = Doors.drop(wallPage * WallPerPage).take(WallPerPage)
    var spots by remember { mutableStateOf<List<FloatArray>>(emptyList()) }
    var area by remember { mutableStateOf(IntSize.Zero) }
    LaunchedEffect(ready, stage, wallPage, wordsKey) {
        if (!ready || stage != StageWall) return@LaunchedEffect
        spots = emptyList()
        val keys = JSONArray().also { a -> pageKeys.forEach { a.put(it.key) } }
        viaje.call("puerta('muro',${JSONObject().put("pag", keys).put("w", words)})")
        // the camera settles while the scene fades in, so ask for the door positions a few times
        repeat(8) {
            delay(400)
            val rows = viaje.ask("pos()")?.let { runCatching { JSONArray(it) }.getOrNull() }
            if (rows != null && rows.length() == pageKeys.size) {
                spots = List(rows.length()) { i -> rows.getJSONArray(i).let { r -> FloatArray(4) { r.getDouble(it).toFloat() } } }
            }
        }
    }

    BackHandler(enabled = stage != StageStreet) { stage = StageStreet }

    fun enter() {
        current.genre?.let(onGenre)
        stage = StageGenre
    }

    fun step(by: Int) {
        val next = door + by
        if (next in Doors.indices) {
            dir = by
            door = next
        }
    }

    val look = viajeLook()
    val shade = when (look) {
        ViajeLook.Dark -> androidx.compose.ui.graphics.Color.Black
        ViajeLook.Light -> androidx.compose.ui.graphics.Color(0xFFF4F2F3)
        ViajeLook.Clear -> viajeShade()
    }
    val hint = stringResource(if (stage == StageWall) R.string.podcast_viaje_wall_hint else R.string.podcast_viaje_hint)
    val doorName = stringResource(current.label)
    val doorDesc = stringResource(R.string.podcast_viaje_door_desc, doorName)

    Box(Modifier.fillMaxSize().onSizeChanged { area = it }) {
        Viaje3d("podcast", viaje, look, rememberReduceMotion(), Modifier.fillMaxSize(), glass = true)
        ViajeShade((if (stage == StageGenre) 330.dp else 220.dp) + bottom, Modifier.align(Alignment.BottomCenter), color = shade, soft = com.mochyy.mochymusic.ui.component.viaje.viajeGlass(viaje))

        // the whole screen is the touch area of the 3D; buttons and rows above it take their own touches
        if (stage != StageGenre) {
            Box(
                Modifier
                    .fillMaxSize()
                    .semantics { contentDescription = hint }
                    .pointerInput(stage, ready, wallPage, spots, door) {
                        detectTapGestures { at ->
                            if (stage == StageStreet) {
                                enter()
                            } else if (stage == StageWall) {
                                val nx = at.x / size.width
                                val ny = at.y / size.height
                                val hit = spots.indices.minByOrNull { i ->
                                    val s = spots[i]
                                    abs(nx - s[0]) + abs(ny - s[1])
                                }
                                if (hit != null) {
                                    val s = spots[hit]
                                    if (abs(nx - s[0]) < 0.17f && abs(ny - s[1]) < 0.13f) {
                                        door = wallPage * WallPerPage + hit
                                        stage = StageStreet
                                    }
                                }
                            }
                        }
                    }
                    .pointerInput(stage, door, wallPage) {
                        var sum = 0f
                        detectHorizontalDragGestures(onDragStart = { sum = 0f }) { change, dx ->
                            change.consume()
                            sum += dx
                            val by = if (sum <= -64f) 1 else if (sum >= 64f) -1 else 0
                            if (by != 0) {
                                sum = 0f
                                if (stage == StageStreet) {
                                    step(by)
                                } else if (stage == StageWall) {
                                    val next = wallPage + by
                                    if (next in 0..(Doors.size - 1) / WallPerPage) wallPage = next
                                }
                            }
                        }
                    },
            )
        }

        // door names under the wall's doors, placed where the 3D projects them
        if (stage == StageWall) {
            val density = LocalDensity.current
            val half = with(density) { 45.dp.roundToPx() }
            val gap = with(density) { 4.dp.roundToPx() }
            spots.forEachIndexed { i, s ->
                val d = pageKeys.getOrNull(i) ?: return@forEachIndexed
                Text(
                    stringResource(d.label),
                    style = viajeStyle(12, FontWeight.Bold, colors.text),
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .offset { IntOffset((s[2] * area.width).roundToInt() - half, (s[3] * area.height).roundToInt() + gap) }
                        .width(90.dp),
                )
            }
        }

        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (stage == StageStreet) {
                    ViajeRound(R.drawable.more_horiz, stringResource(R.string.podcast_viaje_menu), onMenu, size = 48.dp)
                } else {
                    ViajeRound(R.drawable.arrow_back, stringResource(R.string.podcast_back), { stage = StageStreet }, size = 48.dp)
                }
                Spacer(Modifier.weight(1f))
                ViajeRound(R.drawable.search_outline, stringResource(R.string.podcast_discover), onSearch, size = 48.dp)
            }
            if (stage == StageGenre) {
                Column(Modifier.padding(horizontal = 24.dp, vertical = 4.dp)) {
                    ViajeTitle(doorName, size = 40)
                }
            }
            Spacer(Modifier.weight(1f))

            when (stage) {
                StageStreet -> Column(
                    Modifier.fillMaxWidth().padding(start = 24.dp, end = 20.dp, bottom = bottom + 8.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(Modifier.semantics { contentDescription = doorDesc }) {
                        ViajeTitle(doorName, size = 42)
                        ViajeText(
                            if (isTerror) stringResource(R.string.podcast_viaje_terror_sub) else stringResource(R.string.podcast_top_chip, countryName),
                            Modifier.padding(top = 6.dp),
                            maxLines = 1,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        ViajePill(stringResource(R.string.podcast_viaje_enter), { enter() }, Modifier.weight(1f), main = true)
                        ViajeRound(R.drawable.grid_view, stringResource(R.string.podcast_viaje_wall), {
                            wallPage = door / WallPerPage
                            stage = StageWall
                        })
                        ViajeRound(R.drawable.queue_music, stringResource(R.string.podcast_viaje_classic), onList)
                    }
                }
                StageWall -> Row(
                    Modifier.fillMaxWidth().padding(start = 24.dp, end = 20.dp, bottom = bottom + 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    val pages = (Doors.size + WallPerPage - 1) / WallPerPage
                    ViajeText(
                        stringResource(R.string.podcast_viaje_page_desc, wallPage + 1, pages),
                        Modifier.weight(1f),
                    )
                    ViajeRound(R.drawable.queue_music, stringResource(R.string.podcast_viaje_classic), onList)
                }
                else -> Column(
                    Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = bottom + 8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    val rows = rememberLazyListState()
                    val atEnd by remember {
                        derivedStateOf {
                            val info = rows.layoutInfo
                            (info.visibleItemsInfo.lastOrNull()?.index ?: 0) >= info.totalItemsCount - 3
                        }
                    }
                    LaunchedEffect(atEnd, list.size, hasMore, loadingMore, busy) {
                        if (!isTerror && atEnd && hasMore && !loadingMore && !busy && list.isNotEmpty()) onLoadMore()
                    }
                    when {
                        busy && list.isEmpty() -> Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            repeat(3) {
                                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                    ViajeBone(Modifier.size(52.dp))
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        ViajeBone(Modifier.width(180.dp).height(15.dp))
                                        ViajeBone(Modifier.width(110.dp).height(11.dp))
                                    }
                                }
                            }
                        }
                        failed && list.isEmpty() -> Column {
                            Text(
                                stringResource(if (radioOffline(context)) R.string.podcast_offline else R.string.podcast_directory_error),
                                style = viajeStyle(14, FontWeight.Medium, colors.secondary),
                            )
                            TextButton(onClick = { if (isTerror) terrorTry += 1 else onRetry() }) {
                                Text(stringResource(R.string.podcast_retry), color = colors.text)
                            }
                        }
                        list.isEmpty() -> Text(stringResource(R.string.podcast_no_results), style = viajeStyle(14, FontWeight.Medium, colors.secondary))
                        else -> LazyColumn(state = rows, // a panel of its own under the names: over the lit door they could not be read
                            modifier = Modifier.fillMaxWidth().heightIn(max = minOf(300.dp, (LocalConfiguration.current.screenHeightDp * 0.3f).dp))
                                .clip(RoundedCornerShape(24.dp)).background(shade.copy(alpha = 0.72f)).padding(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            itemsIndexed(list, key = { _, s -> "viaje_${s.feed}" }) { _, s ->
                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 60.dp)
                                        .clip(RoundedCornerShape(16.dp))
                                        .clickable { onOpen(s.feed) }
                                        .padding(horizontal = 6.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    PodcastArtwork(s.image, s.title, Modifier.size(52.dp), 12.dp)
                                    Column(Modifier.weight(1f)) {
                                        Text(s.title, style = viajeStyle(15, FontWeight.Bold, colors.text), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        if (s.author.isNotBlank()) Text(s.author, style = viajeStyle(12, FontWeight.Medium, colors.secondary), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                        }
                    }
                    ViajePill(stringResource(R.string.podcast_viaje_doors), {
                        wallPage = door / WallPerPage
                        stage = StageWall
                    }, Modifier.fillMaxWidth(), icon = R.drawable.grid_view)
                }
            }
        }
        if (stage == StageWall) {
            ViajeRail(pagesOf(), wallPage, Modifier.align(Alignment.CenterEnd))
        }
    }
}

private fun pagesOf() = (Doors.size + WallPerPage - 1) / WallPerPage
