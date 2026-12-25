package com.mochyy.mochymusic.ui.screens.extras

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import com.mochyy.mochymusic.LocalDatabase
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.extras.Archaeology
import com.mochyy.mochymusic.extras.DigLayer
import com.mochyy.mochymusic.extras.PlayRecord
import com.mochyy.mochymusic.extras.storedStartMs
import com.mochyy.mochymusic.ui.component.HomeContentInset
import com.mochyy.mochymusic.ui.screens.songdna.dnaRise
import com.mochyy.mochymusic.ui.screens.songdna.dnaTap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset

private class DigHome(val layer: DigLayer, val title: String, val thumb: String?)

// worked out once a day, so scrolling the card away and back does not read the history again
private var cachedDay: LocalDate? = null
private var cachedCard: DigHome? = null

private val HomeStrata = listOf(Color(0xFFB5421A), Color(0xFF3F6B45), Color(0xFF9C7B4F), Color(0xFF1F4A5C), Color(0xFF5A3E6B), Color(0xFF6B4A2E))

/** A card on Inicio with the song of this day in the nearest past year. It shows nothing when there is no real history for it. */
@Composable
fun ArchaeologyHomeCard(navController: NavController, modifier: Modifier = Modifier) {
    val database = LocalDatabase.current
    val today = remember { LocalDate.now() }
    val card by produceState<DigHome?>(initialValue = if (cachedDay == today) cachedCard else null, today, database) {
        if (cachedDay == today) return@produceState
        value = withContext(Dispatchers.IO) {
            val now = LocalDateTime.now()
            val first = database.firstEventTimestamp() ?: return@withContext null
            val firstYear = java.time.Instant.ofEpochMilli(first).atZone(ZoneOffset.UTC).year
            if (firstYear >= now.year) return@withContext null
            val records = (firstYear until now.year).flatMap { year ->
                val anchor = now.toLocalDate().withYear(year)
                database.recapEvents(anchor.minusDays(Archaeology.DayWindow).storedStartMs(), anchor.plusDays(Archaeology.DayWindow + 1).storedStartMs())
                    .map { PlayRecord(it.songId, it.timestamp, it.playTime) }
            }
            val layer = Archaeology.layers(records, now, emptyMap()).maxByOrNull { it.year } ?: return@withContext null
            val song = database.getSongsByIds(listOf(layer.songId)).firstOrNull() ?: return@withContext null
            DigHome(layer, song.song.title, song.song.thumbnailUrl)
        }
        cachedDay = today
        cachedCard = value
    }
    val shown = card ?: return
    Column(
        modifier = modifier
            .dnaRise(0)
            .padding(horizontal = HomeContentInset, vertical = 14.dp)
            .dnaTap({ navController.navigate("extras_archaeology") })
            .fillMaxWidth()
            .clip(RoundedCornerShape(26.dp))
            .background(HomeStrata[(today.year - shown.layer.year - 1).coerceAtLeast(0) % HomeStrata.size])
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            ExtrasCover(shown.thumb, 64.dp)
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.exp_dig_title), color = Color.White.copy(alpha = 0.85f), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Text(shown.title, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    if (shown.layer.discovered) stringResource(R.string.dig_discovered)
                    else pluralStringResource(R.plurals.dig_times, shown.layer.plays, shown.layer.plays),
                    color = Color.White.copy(alpha = 0.85f),
                    fontSize = 13.sp,
                    maxLines = 1,
                )
            }
            Text("${shown.layer.year}", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold)
        }
    }
}
