package com.mochyy.mochymusic.ui.screens.extras

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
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
import com.mochyy.mochymusic.extras.DayDiary
import com.mochyy.mochymusic.extras.DayMoment
import com.mochyy.mochymusic.extras.ExtrasStore
import com.mochyy.mochymusic.extras.ListeningDays
import com.mochyy.mochymusic.extras.PlayRecord
import com.mochyy.mochymusic.extras.WeatherSnap
import com.mochyy.mochymusic.extras.clima.ClimaNow
import com.mochyy.mochymusic.extras.storedStartMs
import com.mochyy.mochymusic.playback.queues.ListQueue
import com.mochyy.mochymusic.ui.screens.experiences.formatExperienceListenTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

/** everything the diary shows for one day */
internal class DayData(
    val diary: DayDiary,
    val songs: Map<String, Song>,
    val notes: Map<String, String>,
    val weather: Map<String, WeatherSnap>,
)

private const val StampWindowMs = 90L * 60_000L

/** reads one day from the history (read only) and the diary's own JSON; today's fresh moments also get the weather stamped on them when the weather is on */
internal suspend fun loadDay(
    context: android.content.Context,
    database: com.mochyy.mochymusic.db.MusicDatabase,
    day: LocalDate,
): DayData = withContext(Dispatchers.IO) {
    val from = day.storedStartMs()
    val records = database.recapEvents(from, day.plusDays(1).storedStartMs()).map { PlayRecord(it.songId, it.timestamp, it.playTime) }
    val diary = ListeningDays.diary(records)
    val songs = if (diary.moments.isEmpty()) emptyMap() else database.getSongsByIds(diary.moments.map { it.songId }).associateBy { it.id }
    val store = ExtrasStore(context)
    val epochDay = day.toEpochDay()
    if (day == LocalDate.now()) {
        val nowStored = LocalDateTime.now().toInstant(ZoneOffset.UTC).toEpochMilli()
        val fresh = diary.moments.filter { nowStored - it.firstAtMs in 0..StampWindowMs && store.weather(it.songId, epochDay) == null }
        if (fresh.isNotEmpty()) {
            ClimaNow.current(context)?.let { dato ->
                fresh.forEach { store.stampWeather(it.songId, epochDay, WeatherSnap(dato.tempC, dato.condicion.name, dato.lugar)) }
            }
        }
    }
    DayData(
        diary,
        songs,
        diary.moments.mapNotNull { m -> store.note(m.songId, epochDay)?.let { m.songId to it } }.toMap(),
        diary.moments.mapNotNull { m -> store.weather(m.songId, epochDay)?.let { m.songId to it } }.toMap(),
    )
}

@Composable
internal fun conditionText(name: String?): String? = when (name) {
    "SOL" -> stringResource(R.string.cond_sol)
    "NUBES" -> stringResource(R.string.cond_nubes)
    "NIEBLA" -> stringResource(R.string.cond_niebla)
    "LLUVIA" -> stringResource(R.string.cond_lluvia)
    "TORMENTA" -> stringResource(R.string.cond_tormenta)
    "NIEVE" -> stringResource(R.string.cond_nieve)
    "VIENTO" -> stringResource(R.string.cond_viento)
    else -> null
}

@Composable
private fun weatherLine(w: WeatherSnap?): String? {
    val cond = conditionText(w?.condition)
    val temp = w?.tempC
    return when {
        cond != null && temp != null -> stringResource(R.string.diary_note_both, cond, temp)
        cond != null -> stringResource(R.string.diary_note_cond, cond)
        temp != null -> stringResource(R.string.diary_note_temp, temp)
        else -> null
    }
}

@Composable
fun DiaryScreen(navController: NavController) {
    val context = LocalContext.current
    val database = LocalDatabase.current
    var day by remember { mutableStateOf(LocalDate.now()) }
    var data by remember { mutableStateOf<DayData?>(null) }
    var plate by remember { mutableStateOf<DayMoment?>(null) }
    var reload by remember { mutableStateOf(0) }
    LaunchedEffect(day, reload) { data = loadDay(context, database, day) }

    val shown = plate
    val d = data
    if (shown != null && d != null) {
        DiaryPlate(shown, d, day, onBack = { plate = null }, onSaved = { reload++ })
        return
    }
    ExtrasPage(title = stringResource(R.string.exp_diary_title), onBack = { navController.popBackStack() }, listToEdge = true) {
        val locale = Locale.getDefault()
        val title = day.format(DateTimeFormatter.ofPattern("EEEE d", locale)).replaceFirstChar { it.titlecase(locale) }
        Column(Modifier.padding(horizontal = 20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(title, fontSize = 34.sp, fontWeight = FontWeight.Bold)
                    if (d != null && d.diary.moments.isNotEmpty()) {
                        Text(
                            pluralStringResource(R.plurals.diary_summary, d.diary.moments.size, d.diary.moments.size, formatExperienceListenTime(d.diary.totalMs)),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                IconButton(onClick = { day = day.minusDays(1) }) {
                    Icon(painterResource(R.drawable.arrow_back), stringResource(R.string.diary_prev_day))
                }
                IconButton(onClick = { day = day.plusDays(1) }, enabled = day < LocalDate.now()) {
                    Icon(painterResource(R.drawable.arrow_back), stringResource(R.string.diary_next_day), modifier = Modifier.rotate(180f))
                }
            }
        }
        if (d != null && d.diary.moments.isEmpty()) ExtrasHint(stringResource(R.string.diary_empty))
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = com.mochyy.mochymusic.ui.component.barsBottomPadding() + 12.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            items(d?.diary?.moments.orEmpty(), key = { it.songId }) { m ->
                val song = d?.songs?.get(m.songId)
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable { plate = m },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(clockOf(m.firstAtMs), Modifier.size(width = 48.dp, height = 20.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                    ExtrasCover(song?.song?.thumbnailUrl, 56.dp)
                    Column {
                        Text(song?.song?.title.orEmpty(), fontWeight = FontWeight.SemiBold, maxLines = 1)
                        Text(
                            listOfNotNull(conditionText(d?.weather?.get(m.songId)?.condition), d?.weather?.get(m.songId)?.tempC?.let { "$it°" })
                                .joinToString(", ").ifEmpty { song?.artists?.joinToString { it.name }.orEmpty() },
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
        ExtrasRow(
            title = stringResource(R.string.diary_only_here),
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
        ) { Icon(painterResource(R.drawable.lock), null) }
    }
}


internal fun clockOf(storedMs: Long): String =
    Instant.ofEpochMilli(storedMs).atZone(ZoneOffset.UTC).format(DateTimeFormatter.ofPattern("HH:mm"))

@Composable
private fun DiaryPlate(moment: DayMoment, data: DayData, day: LocalDate, onBack: () -> Unit, onSaved: () -> Unit) {
    val context = LocalContext.current
    val pc = LocalPlayerConnection.current
    val scope = rememberCoroutineScope()
    val song = data.songs[moment.songId]
    val weather = data.weather[moment.songId]
    var editing by remember { mutableStateOf(false) }
    val locale = Locale.getDefault()
    val whenText = Instant.ofEpochMilli(moment.firstAtMs).atZone(ZoneOffset.UTC)
        .format(DateTimeFormatter.ofPattern("EEE d MMM, HH:mm", locale))
    val repeat = pluralStringResource(R.plurals.diary_note_repeat, moment.plays, moment.plays)
    val generated = listOfNotNull(weatherLine(weather), repeat).joinToString(" ")
    val note = data.notes[moment.songId] ?: generated
    val scheme = MaterialTheme.colorScheme

    ExtrasPage(title = stringResource(R.string.exp_diary_title), onBack = onBack) {
        Column(Modifier.padding(horizontal = 24.dp).fillMaxSize(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Box(Modifier.align(Alignment.CenterHorizontally).background(Color.Black).padding(10.dp)) {
                ExtrasCover(song?.song?.thumbnailUrl, 230.dp, corner = 0.dp)
            }
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(scheme.surfaceContainerHigh).padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(song?.song?.title.orEmpty(), fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Text(song?.artists?.joinToString { it.name }.orEmpty(), color = scheme.onSurfaceVariant, fontSize = 13.sp)
                Text(note, fontSize = 15.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(32.dp), modifier = Modifier.padding(top = 6.dp)) {
                    Column {
                        Text(stringResource(R.string.diary_when), fontSize = 11.sp, color = scheme.onSurfaceVariant)
                        Text(whenText, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    }
                    weather?.place?.let { place ->
                        Column {
                            Text(stringResource(R.string.diary_where), fontSize = 11.sp, color = scheme.onSurfaceVariant)
                            Text(place, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ExtrasButton(stringResource(R.string.diary_listen), {
                    if (song != null) pc?.playQueue(ListQueue(title = song.song.title, items = listOf(song.toMediaItem())))
                }, Modifier.weight(1f))
                ExtrasButton(stringResource(R.string.diary_edit), { editing = true }, Modifier.weight(1f), primary = false)
            }
        }
    }
    if (editing) {
        var text by remember { mutableStateOf(note) }
        AlertDialog(
            onDismissRequest = { editing = false },
            title = { Text(stringResource(R.string.diary_edit_title)) },
            text = { OutlinedTextField(value = text, onValueChange = { text = it.take(240) }, modifier = Modifier.fillMaxWidth()) },
            confirmButton = {
                TextButton(onClick = {
                    editing = false
                    scope.launch {
                        withContext(Dispatchers.IO) { ExtrasStore(context).saveNote(moment.songId, day.toEpochDay(), text) }
                        onSaved()
                    }
                }) { Text(stringResource(R.string.diary_save)) }
            },
            dismissButton = { TextButton(onClick = { editing = false }) { Text(stringResource(R.string.diary_cancel)) } },
        )
    }
}
