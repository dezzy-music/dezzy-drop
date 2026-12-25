// AlarmaScreen.kt: settings of the wake-up alarm (time, days, list, slow volume rise, DJ voice, weather).

package com.mochyy.mochymusic.ui.screens.extras

import android.Manifest
import android.app.NotificationManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.mochyy.mochymusic.LocalDatabase
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.dj.DjVoice
import com.mochyy.mochymusic.extras.alarma.AlarmConfig
import com.mochyy.mochymusic.extras.alarma.AlarmStore
import com.mochyy.mochymusic.extras.clima.ClimaNow

@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun AlarmaScreen(navController: NavController) {
    val context = LocalContext.current
    val database = LocalDatabase.current
    var config by remember { mutableStateOf(AlarmStore.load(context)) }
    var timeDialog by remember { mutableStateOf(false) }
    val playlists by remember(database) { database.playlistsByCreateDateAsc() }.collectAsState(emptyList())
    val hasKeys by produceState(false, context) { value = DjVoice.hasAllKeys(context) }

    fun change(next: AlarmConfig) {
        config = next
        AlarmStore.save(context, next)
        AlarmStore.schedule(context)
    }

    val notifAsk = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(config.enabled) {
        if (config.enabled && Build.VERSION.SDK_INT >= 33) notifAsk.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
    val needsFullScreen = Build.VERSION.SDK_INT >= 34 &&
        !(context.getSystemService(NotificationManager::class.java)?.canUseFullScreenIntent() ?: true)

    ExPage(stringResource(R.string.extras_alarm_title), navController) {
        ExText(stringResource(R.string.extras_alarm_intro), secondary = true)
        ExCard {
            ExSwitchRow(
                stringResource(R.string.extras_alarm_on), null, config.enabled,
            ) { change(config.copy(enabled = it)) }
            ExButton("%d:%02d".format(config.hour, config.minute), selected = false) { timeDialog = true }
            val names = stringArrayRes()
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                names.forEachIndexed { i, name ->
                    val on = config.days and (1 shl i) != 0
                    ExButton(name, selected = on) { change(config.copy(days = config.days xor (1 shl i))) }
                }
            }
            ExText(stringResource(if (config.days == 0) R.string.extras_alarm_once else R.string.extras_alarm_repeat), size = 12, secondary = true)
        }
        ExCard {
            ExText(stringResource(R.string.extras_alarm_list), size = 16, bold = true)
            ExText(stringResource(R.string.extras_alarm_list_hint), size = 12, secondary = true)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                ExButton(stringResource(R.string.extras_alarm_tone_only), selected = config.listId.isEmpty()) { change(config.copy(listId = "", listName = "")) }
                ExButton(stringResource(R.string.extras_alarm_liked), selected = config.listId == "liked") {
                    change(config.copy(listId = "liked", listName = context.getString(R.string.extras_alarm_liked)))
                }
                playlists.take(12).forEach { p ->
                    ExButton(p.playlist.name, selected = config.listId == p.playlist.id) { change(config.copy(listId = p.playlist.id, listName = p.playlist.name)) }
                }
            }
        }
        ExCard {
            ExText(stringResource(R.string.extras_alarm_ramp), size = 16, bold = true)
            ExText(stringResource(R.string.extras_alarm_ramp_hint, config.rampMinutes), size = 12, secondary = true)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(1, 5, 10, 20).forEach { m ->
                    ExButton(stringResource(R.string.extras_minutes_short, m), selected = config.rampMinutes == m) { change(config.copy(rampMinutes = m)) }
                }
            }
        }
        ExCard {
            ExSwitchRow(
                stringResource(R.string.extras_alarm_dj),
                stringResource(if (hasKeys) R.string.extras_alarm_dj_keys else R.string.extras_alarm_dj_nokeys),
                config.djVoice && hasKeys,
            ) { if (hasKeys) change(config.copy(djVoice = it)) }
            ExSwitchRow(stringResource(R.string.extras_alarm_weather), stringResource(R.string.extras_alarm_weather_hint), config.weather) {
                if (it) ClimaNow.setEnabled(context, true)
                change(config.copy(weather = it))
            }
        }
        ExText(stringResource(R.string.extras_alarm_fallback_note), size = 12, secondary = true)
        if (needsFullScreen) {
            ExText(stringResource(R.string.extras_alarm_fullscreen), size = 13, accent = true)
            ExButton(stringResource(R.string.extras_open_settings), selected = false, modifier = Modifier.fillMaxWidth()) {
                context.startActivity(
                    Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:${context.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }
        }
    }

    if (timeDialog) {
        val state = rememberTimePickerState(config.hour, config.minute, is24Hour = true)
        AlertDialog(
            onDismissRequest = { timeDialog = false },
            text = { TimePicker(state) },
            confirmButton = {
                TextButton({
                    timeDialog = false
                    change(config.copy(hour = state.hour, minute = state.minute))
                }) { ExText(stringResource(R.string.extras_ok), bold = true) }
            },
            dismissButton = { TextButton({ timeDialog = false }) { ExText(stringResource(R.string.extras_cancel)) } },
        )
    }
}

@Composable
private fun stringArrayRes(): List<String> = listOf(
    R.string.extras_day_mon, R.string.extras_day_tue, R.string.extras_day_wed, R.string.extras_day_thu,
    R.string.extras_day_fri, R.string.extras_day_sat, R.string.extras_day_sun,
).map { stringResource(it) }
