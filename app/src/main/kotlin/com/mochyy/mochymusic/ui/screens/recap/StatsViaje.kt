// the immersive top of Stats: a 3D scene (days, artists, hours or genres of the chosen period) behind the numbers, all text is Compose, the 3D only draws; if it fails the page stays as it was

package com.mochyy.mochymusic.ui.screens.recap

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.ui.component.viaje.Viaje3d
import com.mochyy.mochymusic.ui.component.viaje.Viaje3dState
import com.mochyy.mochymusic.ui.component.viaje.ViajeBone
import com.mochyy.mochymusic.ui.component.viaje.ViajePhase
import com.mochyy.mochymusic.ui.component.viaje.ViajeShade
import com.mochyy.mochymusic.ui.component.viaje.ViajeText
import com.mochyy.mochymusic.ui.component.viaje.ViajeTitle
import com.mochyy.mochymusic.ui.component.viaje.viajeLook
import com.mochyy.mochymusic.ui.component.viaje.viajeShade
import com.mochyy.mochymusic.ui.component.viaje.viajeStyle
import com.mochyy.mochymusic.ui.screens.songdna.dnaReduced
import com.mochyy.mochymusic.ui.theme.LocalAppPalette
import org.json.JSONArray
import org.json.JSONObject
import java.text.NumberFormat
import java.time.LocalTime
import java.time.Month
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle as JavaTextStyle
import java.util.Locale
import kotlin.math.abs

internal enum class StatsScene { Days, Artists, Hours, Genres }

private fun num(n: Number): String = NumberFormat.getIntegerInstance().format(n)

private fun percent(fraction: Double): String = NumberFormat.getPercentInstance().format(fraction)

private fun hourText(h: Int): String = LocalTime.of(h, 0).format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT))

private fun monthText(month: Int, style: JavaTextStyle) = Month.of(month).getDisplayName(style, Locale.getDefault())

/** The scene that can really be drawn for this period: the chosen one, or the days when its data isn't there. */
internal fun statsSceneFor(scene: StatsScene, stats: ListeningStats?, genres: GenreState): StatsScene {
    if (stats == null || stats.isEmpty) return StatsScene.Days
    return when {
        scene == StatsScene.Artists && stats.topArtists.isNotEmpty() -> scene
        scene == StatsScene.Hours && stats.hourMs.any { it > 0 } -> scene
        scene == StatsScene.Genres && genres is GenreState.Ready && genres.shares.isNotEmpty() -> scene
        else -> StatsScene.Days
    }
}

/** The 3D picture, kept behind the list and slid up and down so it always sits exactly behind the hero item. */
@Composable
internal fun StatsViajeLayer(viaje: Viaje3dState, listState: LazyListState, height: Dp) {
    if (viaje.phase == ViajePhase.Failed) return
    val heightPx = with(LocalDensity.current) { height.roundToPx() }
    val top by remember { derivedStateOf { listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == "hero" }?.offset } }
    val shown = top?.let { it + heightPx > 0 } == true
    LaunchedEffect(shown, viaje.phase) { if (viaje.phase == ViajePhase.Ready) viaje.call("pausa(${!shown})") }
    Box(
        Modifier
            .fillMaxWidth()
            .height(height)
            .offset { IntOffset(0, top ?: -heightPx) }
            .clip(RoundedCornerShape(bottomStart = 28.dp, bottomEnd = 28.dp))
            .background(viajeShade()),
    ) {
        Viaje3d("stats", viaje, viajeLook(), dnaReduced(), Modifier.height(height).fillMaxWidth())
        ViajeShade(320.dp, Modifier.align(Alignment.BottomCenter))
        // melts into the black page, so the picture has no hard edge under the ruler
        if (LocalAppPalette.current.isDark) {
            Box(Modifier.fillMaxWidth().height(110.dp).background(Brush.verticalGradient(listOf(Color.Black, Color.Transparent))))
            Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(60.dp).background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black))))
        }
    }
}

/** Tells the 3D what to draw whenever the period, the genres or the chosen scene change. */
@Composable
internal fun StatsViajeFeed(viaje: Viaje3dState, stats: ListeningStats?, genres: GenreState, scene: StatsScene) {
    val ready = viaje.phase == ViajePhase.Ready
    LaunchedEffect(ready, stats, genres, scene) {
        if (!ready) return@LaunchedEffect
        val s = stats ?: return@LaunchedEffect
        val top = s.topSongs.firstOrNull()
        if (top != null) {
            top.thumbnailUrl?.let { viaje.covers[top.id] = it }
            viaje.call("cancion(${JSONObject.quote(top.id)})")
        } else {
            viaje.call("tinta('120,125,150')")
        }
        when (scene) {
            StatsScene.Days -> {
                val most = (s.bucketMs.maxOrNull() ?: 0L).coerceAtLeast(1L)
                val days = JSONArray(s.bucketMs.map { it.toDouble() / most })
                val offset = if (s.range.kind == StatsRange.Kind.Month) s.range.start.dayOfWeek.value - 1 else 0
                val n = top?.id?.let { JSONObject.quote(it) } ?: "null"
                viaje.call("va('mes',{dias:$days,o:$offset,n:$n})")
            }
            StatsScene.Artists -> {
                val list = s.topArtists.take(3)
                val most = list.maxOf { it.playTimeMs }.coerceAtLeast(1L)
                val array = JSONArray()
                list.forEachIndexed { i, a ->
                    val key = "stats-artist-$i-${a.id}"
                    a.thumbnailUrl?.let { viaje.covers[key] = it }
                    array.put(JSONObject().put("id", key).put("v", a.playTimeMs.toDouble() / most))
                }
                viaje.call("va('torres',{a:$array})")
            }
            StatsScene.Hours -> {
                val most = (s.hourMs.maxOrNull() ?: 0L).coerceAtLeast(1L)
                val best = s.hourMs.indices.maxByOrNull { s.hourMs[it] } ?: 0
                viaje.call("va('reloj',{best:$best,h:${JSONArray(s.hourMs.map { it.toDouble() / most })}})")
            }
            StatsScene.Genres -> {
                val shares = (genres as? GenreState.Ready)?.shares.orEmpty()
                val array = JSONArray()
                shares.take(GenreColors.size).forEachIndexed { i, g -> array.put(marble(g.fraction, GenreColors[i])) }
                val rest = shares.drop(GenreColors.size).sumOf { it.fraction.toDouble() }
                if (rest > 0.0) array.put(marble(rest.toFloat(), GenreOther))
                viaje.call("va('canicas',{g:$array})")
            }
        }
    }
}

private fun marble(fraction: Float, color: Color): JSONObject =
    JSONObject().put("f", fraction.toDouble()).put("c", "${(color.red * 255).toInt()},${(color.green * 255).toInt()},${(color.blue * 255).toInt()}")

@Composable
private fun SceneTab(text: String, on: Boolean, onClick: () -> Unit) {
    val palette = LocalAppPalette.current
    Box(
        Modifier
            .heightIn(min = 40.dp)
            .clip(CircleShape)
            .background(if (on) palette.pillActiveBg else palette.primary.copy(alpha = 0.13f))
            .semantics { selected = on }
            .clickable(role = Role.Tab, onClick = onClick)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = viajeStyle(14, FontWeight.Bold, if (on) palette.pillActiveText else palette.primary), maxLines = 1)
    }
}

@Composable
private fun Facts(items: List<Pair<String, String>>) {
    val palette = LocalAppPalette.current
    Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
        items.forEach { (value, label) ->
            Column(Modifier.widthIn(max = 150.dp)) {
                Text(value, style = viajeStyle(22, FontWeight.ExtraBold, palette.primary), maxLines = 1, overflow = TextOverflow.Ellipsis)
                ViajeText(label, size = 13, maxLines = 2)
            }
        }
    }
}

@Composable
private fun HeroBones() {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ViajeBone(Modifier.height(16.dp).fillMaxWidth(0.55f))
        ViajeBone(Modifier.height(48.dp).fillMaxWidth(0.8f))
        Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            repeat(3) { ViajeBone(Modifier.height(36.dp).widthIn(min = 84.dp)) }
        }
    }
}

/** The texts and tabs on top of the 3D. [height] is what the 3D layer was given. */
@Composable
internal fun StatsHero(
    stats: ListeningStats?,
    genres: GenreState,
    scene: StatsScene,
    height: Dp,
    onScene: (StatsScene) -> Unit,
    onArtist: (RecapArtist) -> Unit,
) {
    val palette = LocalAppPalette.current
    Column(
        Modifier.fillMaxWidth().height(height).padding(horizontal = 20.dp).padding(bottom = 18.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Column {
            if (stats != null && scene == StatsScene.Days) {
                // the ruler right above already names the month in big letters
                ViajeText(
                    if (stats.range.kind == StatsRange.Kind.Month) {
                        stringResource(R.string.rc_stats_every_day, monthText(stats.range.month, JavaTextStyle.FULL))
                    } else {
                        stringResource(R.string.rc_stats_every_month, stats.range.year)
                    },
                    Modifier.padding(top = 4.dp),
                    size = 15,
                    maxLines = 2,
                )
            }
        }
        Column {
            if (stats == null) {
                HeroBones()
                return@Column
            }
            if (stats.isEmpty) {
                ViajeText(
                    stringResource(
                        R.string.rc_stats_empty_title,
                        if (stats.range.kind == StatsRange.Kind.Month) "${monthText(stats.range.month, JavaTextStyle.FULL)} ${stats.range.year}" else "${stats.range.year}",
                    ),
                    color = palette.primary,
                    size = 20,
                )
                ViajeText(stringResource(R.string.rc_stats_empty_hint), Modifier.padding(top = 4.dp), size = 14)
                return@Column
            }
            val tabs = StatsScene.values().filter { statsSceneFor(it, stats, genres) == it }
            if (tabs.size > 1) {
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(bottom = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    tabs.forEach { t ->
                        val label = when (t) {
                            StatsScene.Days -> stringResource(if (stats.range.kind == StatsRange.Kind.Month) R.string.stats_viaje_tab_days else R.string.stats_viaje_tab_months)
                            StatsScene.Artists -> stringResource(R.string.stats_viaje_tab_artists)
                            StatsScene.Hours -> stringResource(R.string.stats_viaje_tab_hours)
                            StatsScene.Genres -> stringResource(R.string.stats_viaje_tab_genres)
                        }
                        SceneTab(label, t == scene) { onScene(t) }
                    }
                }
            }
            when (scene) {
                StatsScene.Days -> DaysText(stats)
                StatsScene.Artists -> ArtistsText(stats, onArtist)
                StatsScene.Hours -> HoursText(stats)
                StatsScene.Genres -> GenresText(genres)
            }
        }
    }
}

@Composable
private fun DaysText(s: ListeningStats) {
    val minutes = s.totalMs / 60_000L
    val hours = stringResource(R.string.profile_unit_hour_short)
    val mins = stringResource(R.string.profile_unit_minute_short)
    val twoDigits = NumberFormat.getIntegerInstance().apply { minimumIntegerDigits = 2 }
    ViajeText(stringResource(if (s.range.kind == StatsRange.Kind.Month) R.string.rc_stats_total_month else R.string.rc_stats_total_year), size = 15, maxLines = 2)
    ViajeTitle("${num(minutes / 60)} $hours ${twoDigits.format(minutes % 60)} $mins", Modifier.padding(top = 2.dp), size = 52)
    val facts = buildList {
        if (s.range.kind == StatsRange.Kind.Month) {
            s.habits?.biggestDay?.let { add(num(it.dayOfMonth) to stringResource(R.string.stats_viaje_best_day)) }
        } else {
            val best = s.bucketMs.indices.maxByOrNull { s.bucketMs[it] }
            if (best != null && s.bucketMs[best] > 0) add(monthText(best + 1, JavaTextStyle.SHORT) to stringResource(R.string.stats_viaje_best_month))
        }
        s.habits?.longestStreak?.takeIf { it > 0 }?.let { add(pluralStringResource(R.plurals.stats_viaje_days, it, num(it)) to stringResource(R.string.stats_viaje_streak)) }
        val previous = s.previousTotalMs?.takeIf { it >= 10 * 60_000L }
        if (previous != null) {
            val change = (s.totalMs - previous) * 100 / previous
            val name = s.range.previous().let { if (it.kind == StatsRange.Kind.Month) monthText(it.month, JavaTextStyle.FULL) else "${it.year}" }
            add(
                ((if (change >= 0) "+" else "-") + percent(abs(change) / 100.0)) to
                    stringResource(if (s.previousIsPartial) R.string.stats_viaje_vs_so_far else R.string.stats_viaje_vs, name),
            )
        }
    }
    if (facts.isNotEmpty()) Facts(facts)
}

@Composable
private fun ArtistsText(s: ListeningStats, onArtist: (RecapArtist) -> Unit) {
    val top = s.topArtists.first()
    ViajeText(stringResource(R.string.rc_stats_artist_love), size = 15, maxLines = 2)
    val open = stringResource(R.string.stats_viaje_open_artist, top.name)
    ViajeTitle(top.name, Modifier.padding(top = 2.dp).clickable(role = Role.Button) { onArtist(top) }.semantics { contentDescription = open }, size = 48)
    ViajeText(
        pluralStringResource(R.plurals.rc_stats_artist_summary, top.plays, shortDuration(top.playTimeMs), top.plays, top.name),
        Modifier.padding(top = 4.dp),
        size = 13,
        maxLines = 2,
    )
    val others = s.topArtists.drop(1).take(2)
    if (others.isNotEmpty()) {
        Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            others.forEachIndexed { i, a ->
                val desc = stringResource(R.string.stats_viaje_open_artist, a.name)
                Box(
                    Modifier
                        .widthIn(max = 170.dp)
                        .heightIn(min = 40.dp)
                        .clip(CircleShape)
                        .background(LocalAppPalette.current.primary.copy(alpha = 0.13f))
                        .semantics { contentDescription = desc }
                        .clickable(role = Role.Button) { onArtist(a) }
                        .padding(horizontal = 14.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("${num(i + 2)}  ${a.name}", style = viajeStyle(14, FontWeight.Bold, LocalAppPalette.current.primary), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun HoursText(s: ListeningStats) {
    val h = s.hourMs
    val best = h.indices.maxByOrNull { h[it] } ?: 0
    val caption = when (best) {
        in 5..11 -> R.string.rc_stats_hour_morning
        in 12..16 -> R.string.rc_stats_hour_afternoon
        in 17..21 -> R.string.rc_stats_hour_evening
        else -> R.string.rc_stats_hour_night
    }
    ViajeText(stringResource(caption), size = 15, maxLines = 2)
    ViajeTitle(hourText(best), Modifier.padding(top = 2.dp), size = 56)
    val total = h.sum().coerceAtLeast(1L)
    val facts = buildList {
        val night = h.indices.filter { it >= 19 || it <= 5 }.sumOf { h[it] }
        add(percent(night.toDouble() / total) to stringResource(R.string.stats_viaje_night))
        // the other hour people come back to: the highest one at least three hours from the first
        val other = h.indices.filter { val d = abs(it - best); minOf(d, 24 - d) >= 3 }.maxByOrNull { h[it] }
        if (other != null && h[other] * 5 >= h[best]) add(hourText(other) to stringResource(R.string.stats_viaje_other_hour))
        val rare = h.indices.minByOrNull { h[it] }
        if (rare != null && h[rare] * 10 <= h[best]) add(hourText(rare) to stringResource(R.string.stats_viaje_rare))
    }
    Facts(facts)
}

@Composable
private fun GenresText(state: GenreState) {
    val shares = (state as? GenreState.Ready)?.shares ?: return
    val top5 = shares.take(GenreColors.size)
    ViajeText(stringResource(R.string.stats_viaje_marbles), size = 15, maxLines = 2)
    ViajeTitle(shares.first().name, Modifier.padding(top = 2.dp), size = 46)
    Row(Modifier.padding(top = 16.dp).fillMaxWidth().height(16.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        top5.forEachIndexed { i, g -> Box(Modifier.weight(g.fraction.coerceAtLeast(0.02f)).height(16.dp).clip(RoundedCornerShape(5.dp)).background(GenreColors[i])) }
    }
    Row(Modifier.padding(top = 10.dp).fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        top5.forEach { g ->
            Column(Modifier.weight(1f)) {
                Text(percent(g.fraction.toDouble()), style = viajeStyle(15, FontWeight.ExtraBold, LocalAppPalette.current.primary), maxLines = 1)
                ViajeText(g.name, size = 12, maxLines = 1)
            }
        }
    }
}
