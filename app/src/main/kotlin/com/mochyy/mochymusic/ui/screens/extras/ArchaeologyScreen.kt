package com.mochyy.mochymusic.ui.screens.extras

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import com.mochyy.mochymusic.LocalDatabase
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.db.entities.Song
import com.mochyy.mochymusic.extensions.toMediaItem
import com.mochyy.mochymusic.extras.Archaeology
import com.mochyy.mochymusic.extras.DigLayer
import com.mochyy.mochymusic.extras.PlayRecord
import com.mochyy.mochymusic.extras.storedStartMs
import com.mochyy.mochymusic.playback.queues.ListQueue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

private class DigData(val layers: List<DigLayer>, val songs: Map<String, Song>)

// the earth tones of the sketch, one for each layer going down
private val Strata = listOf(Color(0xFFB5421A), Color(0xFF3F6B45), Color(0xFF9C7B4F), Color(0xFF1F4A5C), Color(0xFF5A3E6B), Color(0xFF6B4A2E))

@Composable
fun ArchaeologyScreen(navController: NavController) {
    val database = LocalDatabase.current
    val pc = LocalPlayerConnection.current
    val now = remember { LocalDateTime.now() }
    var data by remember { mutableStateOf<DigData?>(null) }
    var loaded by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        data = withContext(Dispatchers.IO) {
            val firstYear = database.firstEventTimestamp()?.let { java.time.Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).year } ?: now.year
            val records = (firstYear until now.year).flatMap { year ->
                val anchor = now.toLocalDate().withYear(year)
                database.recapEvents(anchor.minusDays(Archaeology.DayWindow).storedStartMs(), anchor.plusDays(Archaeology.DayWindow + 1).storedStartMs())
                    .map { PlayRecord(it.songId, it.timestamp, it.playTime) }
            }
            val draft = Archaeology.layers(records, now, emptyMap())
            val firsts = draft.map { it.songId }.distinct().mapNotNull { id ->
                database.eventsOfSong(id).minOfOrNull { it.timestamp.toInstant(ZoneOffset.UTC).toEpochMilli() }?.let { id to it }
            }.toMap()
            val layers = Archaeology.layers(records, now, firsts)
            DigData(layers, if (layers.isEmpty()) emptyMap() else database.getSongsByIds(layers.map { it.songId }.distinct()).associateBy { it.id })
        }
        loaded = true
    }

    ExtrasPage(title = stringResource(R.string.exp_dig_title), onBack = { navController.popBackStack() }, listToEdge = true) {
        val d = data
        val locale = Locale.getDefault()
        Column(Modifier.padding(horizontal = 20.dp)) {
            Text(now.format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale)), fontSize = 40.sp, fontWeight = FontWeight.Bold)
            Text(
                stringResource(R.string.dig_your_date, now.format(DateTimeFormatter.ofPattern("d MMMM", locale))),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (loaded && (d == null || d.layers.isEmpty())) {
            ExtrasHint(stringResource(R.string.dig_empty))
            return@ExtrasPage
        }
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 14.dp, bottom = com.mochyy.mochymusic.ui.component.barsBottomPadding() + 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(d?.layers.orEmpty(), key = { it.year }) { layer ->
                val song = d?.songs?.get(layer.songId)
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Strata[(now.year - layer.year - 1).coerceAtLeast(0) % Strata.size]).padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    ExtrasCover(song?.song?.thumbnailUrl, 56.dp)
                    Column(Modifier.weight(1f)) {
                        Text(song?.song?.title.orEmpty(), color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, maxLines = 1)
                        Text(
                            if (layer.discovered) stringResource(R.string.dig_discovered) else pluralStringResource(R.plurals.dig_times, layer.plays, layer.plays),
                            color = Color.White.copy(alpha = 0.8f),
                            fontSize = 13.sp,
                            maxLines = 1,
                        )
                    }
                    Text("${layer.year}", color = Color.White.copy(alpha = 0.85f), fontSize = 26.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        val count = d?.layers?.size ?: 0
        if (count > 0) {
            ExtrasButton(
                pluralStringResource(R.plurals.dig_play_all, count, count),
                {
                    val items = d?.layers?.mapNotNull { layer -> d?.songs?.get(layer.songId)?.toMediaItem() }.orEmpty()
                    if (items.isNotEmpty()) pc?.playQueue(ListQueue(title = null, items = items))
                },
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
            )
        }
    }
}
