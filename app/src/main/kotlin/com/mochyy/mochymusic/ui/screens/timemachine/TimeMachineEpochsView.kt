// TimeMachineEpochsView.kt: the picker of eras of music, from the clay tablet (about 1400 BC) to today. Swipe sideways: every era has its device
// in 3D (assets/viaje3d/epocas.js, shared with the month tunnel), a huge date, its name and one short true phrase. Eras with catalogue music
// (1950 onward) open that year's hits; the older ones search a public-domain work of their time. All text is drawn here, the 3D only draws.

package com.mochyy.mochymusic.ui.screens.timemachine

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.backend.CatalogBackend
import com.mochyy.mochymusic.module.catalog.SearchFilter
import com.mochyy.mochymusic.module.catalog.SongItem
import com.mochyy.mochymusic.timemachine.TimeMachineEpochs
import com.mochyy.mochymusic.timemachine.TimeMachineRules
import com.mochyy.mochymusic.ui.component.viaje.Viaje3dState
import com.mochyy.mochymusic.ui.component.viaje.ViajePhase
import com.mochyy.mochymusic.ui.component.viaje.ViajePill
import com.mochyy.mochymusic.ui.component.viaje.ViajeRail
import com.mochyy.mochymusic.ui.component.viaje.ViajeRound
import com.mochyy.mochymusic.ui.component.viaje.ViajeShade
import com.mochyy.mochymusic.ui.component.viaje.ViajeText
import com.mochyy.mochymusic.ui.component.viaje.ViajeTitle
import com.mochyy.mochymusic.ui.theme.LocalAppPalette
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** The `R,G,B` text the page wants for a colour written 0xRRGGBB. */
private fun rgb(c: Int) = "${(c shr 16) and 255},${(c shr 8) and 255},${c and 255}"

/** Paints the 3D with the colours of [songs]' first cover, or with the fixed [tint] colours while there is no cover. */
internal fun Viaje3dState.colorWith(songs: List<SongItem>?, tint: Int, tint2: Int) {
    val first = songs?.firstOrNull()
    if (first != null) {
        songs.forEach { covers[it.id] = it.thumbnail }
        call("cancion(${JSONObject.quote(first.id)})")
    } else {
        call("tinta('${rgb(tint)}','${rgb(tint2)}')")
    }
}

/** Shows the month tunnel: [months] are the twelve month names, [y0] the first year, [max] the last position, [p0]..[p1] the walk (null: still). */
internal fun Viaje3dState.showTunnel(scene: String, months: List<String>, y0: Int, yearMode: Boolean, max: Int, ids: List<String>, p0: Int? = null, p1: Int? = null) {
    val data = JSONObject()
        .put("meses", JSONArray(months))
        .put("y0", y0)
        .put("modo", if (yearMode) "a" else "m")
        .put("max", max)
        .put("ids", JSONArray(ids))
    ids.firstOrNull()?.let { data.put("n", it) }
    if (p0 != null && p1 != null) data.put("p0", p0).put("p1", p1)
    call("va('$scene',$data)")
}

/** Shows the device of [epoch]; [date] is the text the 1980 cassette writes on itself. */
private fun Viaje3dState.showEpoch(epoch: TimeMachineEpochs.Epoch, songs: List<SongItem>?, date: String) {
    val data = JSONObject().put("ids", JSONArray((songs ?: emptyList()).map { it.id })).put("t", date)
    songs?.firstOrNull()?.let { data.put("n", it.id).put("nombre", it.title) }
    call("va('${epoch.scene}',$data)")
}

/**
 * The era picker over the shared 3D page [viaje].
 * @param startIndex the era shown first (an index of [TimeMachineEpochs.all])
 * @param exactYear a year picked on the ruler with no music of yours: its era shows that year instead of its first one (0 = none)
 * @param onSettled the era the person stopped on, to remember it
 * @param onList the person wants to hear music of that era
 */
@Composable
internal fun TimeMachineEpochsStage(
    viaje: Viaje3dState,
    startIndex: Int,
    exactYear: Int,
    today: LocalDate,
    reduced: Boolean,
    onSettled: (Int) -> Unit,
    onList: (Int) -> Unit,
    onBack: () -> Unit,
) {
    val all = TimeMachineEpochs.all
    val pager = rememberPagerState(initialPage = startIndex.coerceIn(0, all.lastIndex)) { all.size }
    val page = pager.currentPage
    val ready = viaje.phase == ViajePhase.Ready
    val palette = LocalAppPalette.current
    val covers = remember { mutableStateMapOf<Int, List<SongItem>>() }
    val exactIndex = if (exactYear == 0) -1 else TimeMachineEpochs.indexOf(exactYear)
    val dateText = if (page == exactIndex) exactYear.toString() else epochDate(all[page])

    // only the era in view is looked up, and only once the swipe has rested a moment
    LaunchedEffect(page) {
        onSettled(page)
        if (covers.containsKey(page)) return@LaunchedEffect
        delay(300)
        val query = (if (page == exactIndex) TimeMachineRules.hitsQuery(exactYear) else TimeMachineEpochs.searchFor(all[page], today.year)) ?: return@LaunchedEffect
        val found = withContext(Dispatchers.IO) {
            CatalogBackend.search(query, SearchFilter.FILTER_SONG).getOrNull()?.items?.filterIsInstance<SongItem>()?.distinctBy { it.id }?.take(6)
        }
        covers[page] = found.orEmpty()
    }
    LaunchedEffect(ready, page, covers[page], dateText) {
        if (!ready) return@LaunchedEffect
        val e = all[page]
        val songs = covers[page]?.takeIf { it.isNotEmpty() }
        viaje.colorWith(songs, e.tint, e.tint2)
        viaje.showEpoch(e, songs, dateText)
    }

    Box(Modifier.fillMaxSize()) {
        ViajeShade(380.dp, Modifier.align(Alignment.BottomCenter))
        ViajeShade(150.dp, Modifier.align(Alignment.TopCenter), up = true)
        HorizontalPager(pager, Modifier.fillMaxSize()) { i ->
            val e = all[i]
            Column(
                Modifier.fillMaxSize().padding(start = 24.dp, end = 40.dp, bottom = tmBottomInset() + 96.dp),
                verticalArrangement = Arrangement.Bottom,
            ) {
                ViajeText(stringResource(e.deviceRes), color = palette.secondary, size = 15, maxLines = 1)
                ViajeTitle(if (i == exactIndex) exactYear.toString() else epochDate(e), Modifier.padding(top = 2.dp), size = 72)
                ViajeText(stringResource(e.titleRes), Modifier.padding(top = 6.dp), size = 20, color = palette.primary, maxLines = 2)
                ViajeText(stringResource(e.lineRes), Modifier.padding(top = 4.dp), size = 15)
            }
        }
        ViajeRound(R.drawable.arrow_back, stringResource(R.string.timemachine_back), onBack, Modifier.align(Alignment.TopStart).padding(start = 12.dp, top = tmTopInset() + 8.dp))
        val railLabel = stringResource(R.string.epocas_pager_cd, stringResource(all[page].deviceRes), page + 1, all.size)
        ViajeRail(all.size, page, Modifier.align(Alignment.CenterEnd).semantics { contentDescription = railLabel })
        val e = all[page]
        val year = if (page == exactIndex) exactYear else TimeMachineEpochs.hitsYear(e, today.year)
        Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(start = 24.dp, end = 24.dp, bottom = tmBottomInset() + 16.dp)) {
            if (TimeMachineEpochs.searchFor(e, today.year) != null) {
                ViajePill(
                    text = if (year != null) stringResource(R.string.timemachine_hits_button, year) else stringResource(R.string.epocas_listen_then),
                    onClick = { onList(page) },
                    modifier = Modifier.fillMaxWidth(),
                    icon = R.drawable.history,
                    main = true,
                )
            } else {
                Box(Modifier.fillMaxWidth().height(56.dp))
            }
        }
    }
}

/** The date written big: "1400 BC", "2nd century", "1980", "Today". */
@Composable
internal fun epochDate(e: TimeMachineEpochs.Epoch): String = e.dateRes?.let { stringResource(it) } ?: e.startYear.toString()
