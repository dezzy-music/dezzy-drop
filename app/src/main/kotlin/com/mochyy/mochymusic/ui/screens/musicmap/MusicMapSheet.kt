/*
 * Dezzy Project Original (2026)
 * Dezzy (github.com/dezzy-music)
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.mochyy.mochymusic.ui.screens.musicmap

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.ui.player.share.item.ItemShare
import com.mochyy.mochymusic.ui.player.share.item.ShareItem
import com.mochyy.mochymusic.ui.player.share.item.ShareKind
import com.mochyy.mochymusic.ui.player.share.item.ShareRow
import com.mochyy.mochymusic.musicmap.ChartSongMatcher
import com.mochyy.mochymusic.musicmap.ChartSource
import com.mochyy.mochymusic.musicmap.Country
import com.mochyy.mochymusic.musicmap.CountryChartBundle
import com.mochyy.mochymusic.musicmap.MapChartEntry
import com.mochyy.mochymusic.musicmap.MusicMapAnalytics
import com.mochyy.mochymusic.musicmap.MusicMapCharts
import com.mochyy.mochymusic.playback.queues.ListQueue
import com.mochyy.mochymusic.ui.screens.experiences.LocalExperienceWallpaper
import com.mochyy.mochymusic.ui.theme.LocalAppPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** One country: its outline made of the number 1 cover, its name and its whole top. */
@Composable
internal fun CountryPage(country: Country, bundle: CountryChartBundle, pixels: IntArray?, inLibrary: Int, bottomInset: Dp, onBack: () -> Unit) {
    val palette = LocalAppPalette.current
    val hasWallpaper = LocalExperienceWallpaper.current != null
    val context = LocalContext.current
    val player = LocalPlayerConnection.current
    val scope = rememberCoroutineScope()
    val entries = bundle.entries
    val movement by produceState(emptyMap<String, Int?>(), country.code, entries) {
        value = withContext(Dispatchers.IO) {
            val previous = MusicMapCharts.previousIds(context, country.code)
            entries.associate { entry ->
                val key = ChartSongMatcher.matchKey(entry.artist, entry.title)
                entry.id to MusicMapAnalytics.computeMovement(key, entry.rank, previous)
            }
        }
    }
    val shareTitle = stringResource(R.string.mapx_share_top, country.name)
    var busy by remember(country.code) { mutableStateOf(false) }
    var playFailed by remember(country.code) { mutableStateOf(false) }
    val glow = remember(pixels, palette) { pixels?.let { averageColor(it).copy(alpha = if (palette.isDark) 0.46f else 0.34f) } ?: Color.Transparent }

    fun play(songs: List<MapChartEntry>) {
        if (busy || player == null) return
        busy = true
        playFailed = false
        scope.launch {
            try {
                val playable = resolveChartItems(context, songs)
                if (playable.isNotEmpty()) player.playQueue(ListQueue(title = country.name, items = playable, disableShuffle = true))
                playFailed = playable.size < songs.size
            } finally {
                busy = false
            }
        }
    }

    Box(
        Modifier.fillMaxSize().then(
            if (hasWallpaper) Modifier else Modifier.background(Brush.verticalGradient(0f to glow, 0.62f to Color.Transparent)),
        ),
    ) {
        Column(Modifier.fillMaxSize()) {
            LazyColumn(
                Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 12.dp),
            ) {
                item(key = "country") {
                    Column(Modifier.statusBarsPadding().padding(top = 58.dp, bottom = 22.dp)) {
                        CountrySilhouette(country.code, pixels, Modifier.fillMaxWidth().height(250.dp))
                        Row(Modifier.padding(top = 14.dp), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            Column(Modifier.weight(1f)) {
                                MapHeadline(country.name, 52)
                                Spacer(Modifier.height(8.dp))
                                MapText(stringResource(R.string.map3_top_today, entries.size), size = 15, color = palette.secondary)
                                val source = when {
                                    bundle.source == ChartSource.APPLE && bundle.hasKworb -> R.string.map_source_apple_kworb
                                    bundle.source == ChartSource.APPLE -> R.string.map_source_apple
                                    bundle.source == ChartSource.YOUTUBE -> R.string.map_source_yt
                                    else -> R.string.map_source_kworb
                                }
                                MapText(stringResource(source), color = palette.secondary)
                            }
                            MapPlayButton(playing = false, busy = busy, size = 68) { play(entries) }
                        }
                        if (playFailed) {
                            Spacer(Modifier.height(8.dp))
                            MapText(stringResource(R.string.mapv2_unplayable), color = palette.secondary)
                        }
                    }
                }
                itemsIndexed(entries, key = { index, entry -> "${entry.id}_$index" }) { _, entry ->
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 66.dp).clickable(enabled = !busy && player != null) { play(listOf(entry)) }
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(Modifier.width(32.dp)) { MapText(entry.rank.toString(), size = 21, bold = true, maxLines = 1) }
                        MapCover(entry.artworkUrl, 50, 13)
                        Column(Modifier.weight(1f)) {
                            MapText(entry.title, size = 16, bold = true, maxLines = 1)
                            val detail = entry.streams?.let {
                                stringResource(R.string.mapv2_artist_streams, entry.artist, ChartSongMatcher.formatStreams(it))
                            } ?: entry.artist
                            MapText(detail, size = 13, color = palette.secondary, maxLines = 1)
                        }
                        val move = movement[entry.id]
                        if (move != null) MapText(
                            when {
                                move > 0 -> stringResource(R.string.map3_up, move)
                                move < 0 -> stringResource(R.string.map3_down, -move)
                                else -> stringResource(R.string.map3_same)
                            },
                            size = 14, bold = true, maxLines = 1,
                            color = when {
                                move > 0 -> if (palette.isDark) Color(0xFF7BE495) else Color(0xFF1B7F3B)
                                move < 0 -> if (palette.isDark) Color(0xFFFF9A8F) else Color(0xFFC0341F)
                                else -> palette.secondary
                            },
                        )
                    }
                }
            }
            // real count: the songs of this chart that are in the person's own library
            if (inLibrary > 0) Box(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp), contentAlignment = Alignment.Center) {
                MapText(pluralStringResource(R.plurals.mapx_in_library, inLibrary, inLibrary), size = 14, color = palette.secondary)
            }
            Spacer(Modifier.height(bottomInset))
        }
        Row(
            Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 20.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            MapGlassButton(R.drawable.arrow_back, stringResource(R.string.mapv2_back), onBack)
            MapGlassButton(R.drawable.share, stringResource(R.string.mapx_share)) {
                ItemShare.open(
                    ShareItem(
                        kind = ShareKind.MUSIC_MAP,
                        title = country.name,
                        subtitle = shareTitle,
                        imageUrl = entries.firstOrNull()?.artworkUrl?.ifBlank { null },
                        rows = entries.take(5).map { ShareRow(it.title, it.artist) },
                        open = mapOf("c" to country.code),
                        countryCode = country.code.takeIf { it.length == 2 && it != "ZZ" },
                        text = entries.take(10).joinToString("\n", prefix = shareTitle + "\n") { "${it.rank}. ${it.title} - ${it.artist}" },
                    ),
                )
            }
        }
    }
}

@Composable
internal fun SevenDaySparkline(
    ranks: List<Int?>,
    color: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val valid = ranks.mapIndexedNotNull { idx, r -> r?.let { idx to it } }
        if (valid.size < 2) return@Canvas
        val minR = valid.minOf { it.second }.toFloat()
        val maxR = valid.maxOf { it.second }.toFloat()
        val span = (maxR - minR).coerceAtLeast(1f)
        val stepX = size.width / (ranks.size - 1).coerceAtLeast(1)

        val path = Path()
        valid.forEachIndexed { i, (dayIdx, rank) ->
            val x = dayIdx * stepX
            val y = 2f + ((rank - minR) / span) * (size.height - 4f)
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(
            path = path,
            color = color,
            style = Stroke(width = 2.2f, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
    }
}
