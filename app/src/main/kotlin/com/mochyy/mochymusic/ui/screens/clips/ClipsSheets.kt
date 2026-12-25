// ClipsSheets.kt: the two sheets over a clip. "Completa" (the song Dezzy recognised) and "Tú decides" (see less,
// hide a person, report, open on Loops, and the three switches).

package com.mochyy.mochymusic.ui.screens.clips

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.clips.ClipRecognition
import com.mochyy.mochymusic.clips.ClipSong
import com.mochyy.mochymusic.clips.loops.LoopsVideo
import com.mochyy.mochymusic.constants.ClipsHideSensitiveKey
import com.mochyy.mochymusic.constants.ClipsMusicOnlyKey
import com.mochyy.mochymusic.constants.ClipsWifiOnlyKey
import com.mochyy.mochymusic.ui.component.SkeletonLines
import com.mochyy.mochymusic.ui.component.SkeletonMark
import com.mochyy.mochymusic.ui.screens.recognize.PillButton
import com.mochyy.mochymusic.utils.rememberPreference

private val SheetColor = Color(0xFF1C1C1E)
private val Peach = Color(0xFFFFC2A3)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CompleteSheet(
    state: CompleteUi,
    onDismiss: () -> Unit,
    onRetry: (LoopsVideo) -> Unit,
    onListen: (ClipSong) -> Unit,
    onAddToList: (ClipSong) -> Unit,
) {
    if (state is CompleteUi.Idle) return
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = SheetColor, contentColor = Color.White) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp, vertical = 8.dp)) {
            when (state) {
                is CompleteUi.Working -> Row(Modifier.fillMaxWidth().padding(vertical = 24.dp), verticalAlignment = Alignment.CenterVertically) {
                    SkeletonMark(modifier = Modifier.size(28.dp), color = Peach)
                    Spacer(Modifier.width(16.dp))
                    Text(stringResource(R.string.clips_complete_listening), color = Color.White, fontSize = 17.sp)
                }
                is CompleteUi.Found -> FoundBody(state.song, onListen, onAddToList)
                is CompleteUi.Missing -> {
                    val message = when (state.kind) {
                        is ClipRecognition.Offline -> R.string.clips_complete_offline
                        is ClipRecognition.Failed -> R.string.clips_complete_failed
                        else -> R.string.clips_complete_notfound
                    }
                    Text(stringResource(message), color = Color.White, fontSize = 16.sp, modifier = Modifier.padding(vertical = 16.dp))
                    PillButton(
                        stringResource(R.string.clips_retry), { onRetry(state.clip) },
                        modifier = Modifier.fillMaxWidth(), container = Color.White, content = Color.Black,
                    )
                    Spacer(Modifier.height(16.dp))
                }
                CompleteUi.Idle -> Unit
            }
        }
    }
}

@Composable
private fun FoundBody(song: ClipSong, onListen: (ClipSong) -> Unit, onAddToList: (ClipSong) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(64.dp).clip(RoundedCornerShape(12.dp)).background(Color.White.copy(alpha = 0.1f))) {
            AsyncImage(model = song.coverUrl, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.size(64.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column {
            Text(song.title, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Text(song.artist, color = Color.White.copy(alpha = 0.7f), fontSize = 16.sp)
        }
    }
    PillButton(
        stringResource(R.string.clips_complete_play_full), { onListen(song) },
        modifier = Modifier.fillMaxWidth(), container = Color.White, content = Color.Black, icon = Icons.Rounded.PlayArrow,
    )
    // adding to a playlist needs the song's id in Dezzy's catalogue
    if (song.youtubeVideoId != null) {
        Spacer(Modifier.height(8.dp))
        PillButton(
            stringResource(R.string.clips_complete_add), { onAddToList(song) },
            modifier = Modifier.fillMaxWidth(), container = Color.White.copy(alpha = 0.12f), content = Color.White, icon = Icons.Rounded.PlaylistAdd,
        )
    }
    Text(
        stringResource(R.string.clips_complete_credit),
        color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp, textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DecideSheet(
    clip: LoopsVideo,
    signedIn: Boolean,
    viewModel: ClipsViewModel,
    onDismiss: () -> Unit,
    onFiltersChanged: () -> Unit,
    onOpenLoops: () -> Unit,
    onToast: (Int) -> Unit,
) {
    val (hideSensitive, setHideSensitive) = rememberPreference(ClipsHideSensitiveKey, true)
    val (musicOnly, setMusicOnly) = rememberPreference(ClipsMusicOnlyKey, true)
    val (wifiOnly, setWifiOnly) = rememberPreference(ClipsWifiOnlyKey, true)
    val startSensitive = remember { hideSensitive }
    val startMusic = remember { musicOnly }
    var reasons by remember { mutableStateOf(false) }
    var guestReport by remember { mutableStateOf(false) }

    // the switches that change what is fetched apply when the sheet closes
    fun close() {
        if (startSensitive != hideSensitive || startMusic != musicOnly) onFiltersChanged()
        onDismiss()
    }

    ModalBottomSheet(onDismissRequest = { close() }, containerColor = SheetColor, contentColor = Color.White) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
            Text(stringResource(R.string.clips_decide_title), color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 8.dp))
            ActionRow(Icons.Rounded.Remove, R.string.clips_less, R.string.clips_less_sub) {
                viewModel.lessLikeThis(clip)
                onToast(R.string.clips_less_done)
                close()
            }
            ActionRow(Icons.Rounded.Visibility, R.string.clips_hide_person, R.string.clips_hide_person_sub) {
                viewModel.hideCreator(clip)
                onToast(R.string.clips_hide_done)
                close()
            }
            ActionRow(
                Icons.Rounded.Flag, R.string.clips_report,
                if (signedIn) R.string.clips_report_sub_signed else R.string.clips_report_sub_guest,
            ) {
                if (signedIn) {
                    reasons = true
                } else {
                    viewModel.hideCreator(clip)
                    guestReport = true
                }
            }
            ActionRow(Icons.Rounded.Videocam, R.string.clips_view_on_loops, R.string.clips_view_on_loops_sub) {
                onOpenLoops()
                close()
            }
            Spacer(Modifier.height(8.dp))
            SwitchRow(R.string.clips_hide_sensitive, hideSensitive, setHideSensitive)
            SwitchRow(R.string.clips_music_only, musicOnly, setMusicOnly)
            SwitchRow(R.string.clips_wifi_only, wifiOnly, setWifiOnly)
            Spacer(Modifier.height(24.dp))
        }
    }

    if (reasons) {
        val list by produceState<List<Pair<String, String>>?>(null) { value = viewModel.reportReasons() }
        AlertDialog(
            onDismissRequest = { reasons = false },
            containerColor = SheetColor,
            title = { Text(stringResource(R.string.clips_report_pick), color = Color.White) },
            text = {
                val items = list
                when {
                    items == null -> SkeletonLines(color = Peach)
                    items.isEmpty() -> Text(stringResource(R.string.clips_report_failed), color = Color.White)
                    else -> Column(Modifier.verticalScroll(rememberScrollState())) {
                        items.forEach { (key, title) ->
                            Text(
                                title, color = Color.White, fontSize = 16.sp,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .clickable(role = Role.Button) {
                                        reasons = false
                                        viewModel.report(clip, key) { ok ->
                                            onToast(if (ok) R.string.clips_report_sent else R.string.clips_report_failed)
                                            if (ok) close()
                                        }
                                    }
                                    .padding(vertical = 12.dp),
                            )
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { reasons = false }) { Text(stringResource(R.string.clips_cancel), color = Peach) } },
        )
    }

    if (guestReport) {
        AlertDialog(
            onDismissRequest = { guestReport = false; close() },
            containerColor = SheetColor,
            title = { Text(stringResource(R.string.clips_report_guest_title), color = Color.White) },
            text = { Text(stringResource(R.string.clips_report_guest_body), color = Color.White) },
            confirmButton = {
                TextButton(onClick = { onOpenLoops(); guestReport = false; close() }) { Text(stringResource(R.string.clips_open), color = Peach) }
            },
            dismissButton = {
                TextButton(onClick = { guestReport = false; close() }) { Text(stringResource(R.string.clips_close), color = Color.White) }
            },
        )
    }
}

@Composable
private fun ActionRow(icon: ImageVector, title: Int, subtitle: Int, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Icon(icon, null, tint = Color.White, modifier = Modifier.size(24.dp))
        Column {
            Text(stringResource(title), color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            Text(stringResource(subtitle), color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp)
        }
    }
}

@Composable
private fun SwitchRow(title: Int, value: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .toggleable(value = value, role = Role.Switch, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(stringResource(title), color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
        Switch(
            checked = value,
            onCheckedChange = null,
            colors = SwitchDefaults.colors(checkedTrackColor = Peach, checkedThumbColor = Color(0xFF3A2418)),
        )
    }
}
