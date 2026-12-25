// RecognizePartyScreen.kt: party mode, which writes down every song that sounds and leaves them as a playlist

package com.mochyy.mochymusic.ui.screens.recognize

import android.Manifest
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.recognition.MusicRecognitionService
import com.mochyy.mochymusic.recognition.PartyMode
import com.mochyy.mochymusic.recognition.PartySong
import com.mochyy.mochymusic.ui.component.LookDropdownMenu
import com.mochyy.mochymusic.ui.component.viaje.ViajePill
import com.mochyy.mochymusic.ui.component.viaje.ViajeRound
import com.mochyy.mochymusic.ui.component.viaje.ViajeText
import com.mochyy.mochymusic.ui.component.viaje.rememberViaje3d
import com.mochyy.mochymusic.ui.theme.LocalAppPalette
import java.text.DateFormat
import java.util.Date

private val Hours = listOf(1, 2, 3, 5)

@Composable
fun RecognizePartyScreen(
    navController: NavController,
    viewModel: RecognizeViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val palette = LocalAppPalette.current
    val party by viewModel.party.collectAsStateWithLifecycle()
    val viaje = rememberViaje3d()
    val clock = remember { android.text.format.DateFormat.getTimeFormat(context) }
    var hours by rememberSaveable { mutableIntStateOf(PartyMode.DefaultHours) }
    var menu by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }

    fun say(text: String) = Toast.makeText(context, text, Toast.LENGTH_LONG).show()
    val begin: () -> Unit = { if (!viewModel.startParty(hours)) say(context.getString(R.string.recognize_error)) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) begin() else say(context.getString(R.string.recognize_needs_permission))
    }
    val start: () -> Unit = { if (MusicRecognitionService.hasRecordPermission(context)) begin() else permission.launch(Manifest.permission.RECORD_AUDIO) }

    val now = party
    val songs = now?.songs.orEmpty()
    val shown = remember(songs) { songs.takeLast(8).asReversed() }
    shown.forEach { song -> song.cover?.let { viaje.covers[song.key] = it } }
    val scene = "va('fiesta',{ids:[${shown.joinToString(",") { "'${it.key}'" }}],on:${now?.running == true}})"

    RecognizeStage(viaje, scene) {
        StageBottom(shade = 560.dp, soft = com.mochyy.mochymusic.ui.component.viaje.viajeGlass(viaje)) {
            if (now == null) {
                LiveTitle(stringResource(R.string.recon_party_title))
                ViajeText(stringResource(R.string.recon_party_intro), maxLines = 8)
                HourPicker(hours) { hours = it }
                ViajePill(stringResource(R.string.recon_party_start), start, Modifier.fillMaxWidth(), R.drawable.mic, main = true)
            } else {
                LiveTitle(pluralStringResource(R.plurals.recon_party_songs, songs.size, songs.size))
                ViajeText(
                    if (now.running) stringResource(R.string.recon_party_since, clock.format(Date(now.since)), clock.format(Date(now.until)))
                    else stringResource(R.string.recon_party_over),
                )
                if (songs.isNotEmpty()) {
                    val tall = with(androidx.compose.ui.platform.LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() }
                    LazyColumn(Modifier.fillMaxWidth().heightIn(max = tall * 0.3f)) {
                        items(songs.asReversed(), key = { it.at }) { song ->
                            PartyRow(song, clock, viewModel) { if (song.historyId >= 0) navController.navigate("recognize/result/${song.historyId}") }
                        }
                    }
                }
                if (songs.isEmpty()) {
                    if (now.running) ViajeText(stringResource(R.string.recon_party_empty))
                    ViajePill(stringResource(if (now.running) R.string.recon_party_stop else R.string.recon_party_discard), { viewModel.forgetParty() }, Modifier.fillMaxWidth(), R.drawable.close, main = true)
                } else {
                    val name = stringResource(R.string.recon_party_list, DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(now.since)))
                    ViajePill(
                        stringResource(if (saving) R.string.recon_party_saving else if (now.running) R.string.recon_party_finish else R.string.recon_party_save),
                        {
                            saving = true
                            viewModel.saveParty(name) { saved ->
                                saving = false
                                say(
                                    if (saved > 0) context.resources.getQuantityString(R.plurals.recon_party_saved, saved, saved, name)
                                    else context.getString(R.string.recon_party_not_saved),
                                )
                            }
                        },
                        Modifier.fillMaxWidth(),
                        R.drawable.playlist_add,
                        main = true,
                        enabled = !saving,
                    )
                }
            }
        }
        StageTop({ navController.popBackStack() }, R.drawable.close) {
            if (now != null) {
                Box {
                    ViajeRound(R.drawable.more_vert, stringResource(R.string.recognize_more_options), { menu = true }, size = 48.dp)
                    LookDropdownMenu(menu, { menu = false }, defaultContainerColor = palette.menuSurface) {
                        if (now.running) {
                            Hours.forEach { h ->
                                StageMenuItem(pluralStringResource(R.plurals.recon_party_more_hours, h, h)) { viewModel.partyHours(h); menu = false }
                            }
                        } else {
                            StageMenuItem(stringResource(R.string.recon_party_go_on)) { start(); menu = false }
                        }
                        StageMenuItem(stringResource(R.string.recon_party_discard)) { viewModel.forgetParty(); menu = false }
                    }
                }
            }
        }
    }
}

private val PartySong.key get() = "p$at"

@Composable
private fun HourPicker(hours: Int, onPick: (Int) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ViajeText(stringResource(R.string.recon_party_turns_off))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Hours.forEach { h -> ViajePill(stringResource(R.string.recon_party_hours_short, h), { onPick(h) }, Modifier.weight(1f), main = h == hours) }
        }
    }
}

@Composable
private fun PartyRow(song: PartySong, clock: DateFormat, viewModel: RecognizeViewModel, onOpen: () -> Unit) {
    val saved by remember(song.historyId) { viewModel.item(song.historyId) }.collectAsStateWithLifecycle(initialValue = null)
    val liked = saved?.liked == true
    Row(
        Modifier.fillMaxWidth().clickable(enabled = song.historyId >= 0, onClick = onOpen).padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SongCover(song.cover)
        Column(Modifier.weight(1f)) {
            ViajeText(song.title, color = LocalAppPalette.current.primary, maxLines = 1)
            ViajeText("${song.artist} · ${clock.format(Date(song.at))}", size = 14, maxLines = 1)
        }
        if (saved != null) {
            ViajeRound(
                if (liked) R.drawable.favorite else R.drawable.favorite_border,
                stringResource(if (liked) R.string.recognize_saved else R.string.recognize_save),
                { viewModel.setLiked(song.historyId, !liked) },
                size = 48.dp,
            )
        }
    }
}
