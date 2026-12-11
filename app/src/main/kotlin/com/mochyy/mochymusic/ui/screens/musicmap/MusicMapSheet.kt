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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.extensions.toMediaItem
import com.mochyy.mochymusic.models.MediaMetadata
import com.mochyy.mochymusic.musicmap.ChartSongMatcher
import com.mochyy.mochymusic.musicmap.ChartSource
import com.mochyy.mochymusic.musicmap.Country
import com.mochyy.mochymusic.musicmap.CountryChartBundle
import com.mochyy.mochymusic.musicmap.MapChartEntry
import com.mochyy.mochymusic.musicmap.MusicMapAnalytics
import com.mochyy.mochymusic.musicmap.MusicMapCharts
import com.mochyy.mochymusic.playback.queues.ListQueue
import com.mochyy.mochymusic.ui.screens.experiences.ExperienceSurface
import com.mochyy.mochymusic.ui.screens.experiences.LocalExperienceWallpaper
import com.mochyy.mochymusic.ui.theme.LocalAppPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CountryChartSheet(country: Country, bundle: CountryChartBundle, onDismiss: () -> Unit) {
    val palette = LocalAppPalette.current
    val negative = MaterialTheme.colorScheme.error
    val hasWallpaper = LocalExperienceWallpaper.current != null
    val context = LocalContext.current
    val player = LocalPlayerConnection.current
    val scope = rememberCoroutineScope()
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val entries = bundle.entries
    val movement by produceState(emptyMap(), country.code, entries) {
        value = withContext(Dispatchers.IO) {
            val previous = MusicMapCharts.previousIds(context, country.code)
            entries.associate { entry ->
                val key = ChartSongMatcher.matchKey(entry.artist, entry.title)
                entry.id to MusicMapAnalytics.computeMovement(key, entry.rank, previous)
            }
        }
    }
    var busy by remember(country.code) { mutableStateOf(false) }
    var playFailed by remember(country.code) { mutableStateOf(false) }

    fun play(songs: List<MapChartEntry>) {
        if (busy || player == null) return
        busy = true
        playFailed = false
        scope.launch {
            try {
                val playable = withContext(Dispatchers.IO) {
                    val limit = Semaphore(5)
                    songs.map { entry ->
                        async {
                            limit.withPermit {
                                val id = entry.youtubeVideoId ?: ChartSongMatcher.resolveVideoId(context, entry.artist, entry.title)
                                    ?: return@withPermit null
                                MediaMetadata(
                                    id = id, title = entry.title,
                                    artists = listOf(MediaMetadata.Artist(id = null, name = entry.artist)),
                                    duration = -1,
                                    thumbnailUrl = entry.artworkUrl.ifBlank { "https://i.ytimg.com/vi/$id/hqdefault.jpg" },
                                ).toMediaItem()
                            }
                        }
                    }.awaitAll().filterNotNull()
                }
                if (playable.isNotEmpty()) player.playQueue(ListQueue(title = country.name, items = playable, disableShuffle = true))
                playFailed = playable.size < songs.size
            } finally {
                busy = false
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheet,
        containerColor = if (hasWallpaper) Color.Transparent else palette.menuSurface,
        scrimColor = Color.Transparent,
    ) {
        ExperienceSurface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp), surface = palette.menuSurface) {
            Column {
                val source = when {
                    bundle.source == ChartSource.APPLE && bundle.hasKworb -> R.string.map_source_apple_kworb
                    bundle.source == ChartSource.APPLE -> R.string.map_source_apple
                    bundle.source == ChartSource.YOUTUBE -> R.string.map_source_yt
                    else -> R.string.map_source_kworb
                }
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(Modifier.weight(1f)) {
                        MapText(stringResource(R.string.mapv2_country_top, entries.size), bold = true, color = palette.accent)
                        MapText(stringResource(source), color = palette.secondary)
                    }
                    Box(
                        Modifier.heightIn(min = 48.dp).clip(CircleShape).background(palette.chip)
                            .clickable(enabled = !busy && player != null) { play(entries) }.padding(horizontal = 14.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        MapText(stringResource(if (busy) R.string.mapv2_preparing else R.string.mapv2_play_all), bold = true)
                    }
                }
                if (playFailed) Box(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
                    MapText(stringResource(R.string.mapv2_unplayable), color = palette.secondary)
                }
                LazyColumn(
                    Modifier.fillMaxWidth().heightIn(max = 380.dp),
                    contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 24.dp),
                ) {
                    itemsIndexed(entries, key = { index, entry -> "${entry.id}_$index" }) { _, entry ->
                        val move = movement[entry.id]
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 62.dp).clickable(enabled = !busy && player != null) { play(listOf(entry)) }
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Box(Modifier.width(26.dp), contentAlignment = Alignment.Center) {
                                MapText(entry.rank.toString(), size = 15, bold = true, color = palette.secondary)
                            }
                            AsyncImage(
                                model = entry.artworkUrl.ifBlank { null }, contentDescription = null, contentScale = ContentScale.Crop,
                                modifier = Modifier.size(48.dp).clip(RoundedCornerShape(10.dp)).background(palette.row),
                            )
                            Column(Modifier.weight(1f)) {
                                MapText(entry.title, size = 16, bold = true, maxLines = 1)
                                val detail = entry.streams?.let {
                                    stringResource(R.string.mapv2_artist_streams, entry.artist, ChartSongMatcher.formatStreams(it))
                                } ?: entry.artist
                                MapText(detail, color = palette.secondary, maxLines = 2)
                            }
                            val rankChange = when {
                                move == null || move == 0 -> "–"
                                move > 0 -> "▲$move"
                                else -> "▼${-move}"
                            }
                            MapText(rankChange, bold = true, color = when {
                                move == null || move == 0 -> palette.secondary
                                move > 0 -> palette.accent
                                else -> negative
                            })
                        }
                    }
                }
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
