// CallSettingsScreen.kt: "Calls" in the social settings: receive calls, who can call, relay (TURN) servers, hide my IP, test connection.

package com.mochyy.mochymusic.ui.screens.calls

import android.Manifest
import android.content.Context
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.calls.CallService
import com.mochyy.mochymusic.calls.CallSettings
import com.mochyy.mochymusic.calls.CallRules
import com.mochyy.mochymusic.calls.ProbeResult
import com.mochyy.mochymusic.calls.WhoCanCall
import com.mochyy.mochymusic.calls.probeConnection
import com.mochyy.mochymusic.ui.screens.social.SettingRow
import com.mochyy.mochymusic.ui.screens.social.SettingToggle
import com.mochyy.mochymusic.ui.screens.social.SocialButton
import com.mochyy.mochymusic.ui.screens.social.SocialColors
import com.mochyy.mochymusic.ui.screens.social.SocialIconButton
import com.mochyy.mochymusic.ui.screens.social.SocialPage
import com.mochyy.mochymusic.ui.screens.social.SocialSectionLabel
import com.mochyy.mochymusic.ui.screens.social.socialTextStyle
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class CallSettingsViewModel @Inject constructor(
    @ApplicationContext val context: Context,
    val settings: CallSettings,
) : ViewModel()

@Composable
fun CallSettingsScreen(navController: NavController, viewModel: CallSettingsViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings = viewModel.settings
    val receive by settings.receive.collectAsStateWithLifecycle(false)
    val who by settings.who.collectAsStateWithLifecycle(WhoCanCall.FRIENDS)
    val hideIp by settings.hideIp.collectAsStateWithLifecycle(false)
    val turn by settings.turn.collectAsStateWithLifecycle()
    var askReceive by remember { mutableStateOf(false) }
    var addTurn by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf<Int?>(null) }
    var testing by remember { mutableStateOf(false) }

    fun enable() {
        scope.launch {
            settings.setReceive(true)
            CallService.start(context)
        }
    }
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        // the calls still work without the notice being visible, but it is the only way a closed app can ring: say so
        if (!granted) notice = R.string.call_notifications_denied
        enable()
    }

    SocialPage(title = stringResource(R.string.call_settings_title), onBack = { navController.popBackStack() }) {
        SettingToggle(
            stringResource(R.string.call_settings_receive),
            stringResource(R.string.call_settings_receive_desc),
            receive,
            onChange = { on -> if (on) askReceive = true else scope.launch { settings.setReceive(false) } },
        )

        SocialSectionLabel(stringResource(R.string.call_settings_who))
        listOf(
            Triple(WhoCanCall.FRIENDS, R.string.call_who_friends, R.string.call_who_friends_desc),
            Triple(WhoCanCall.NOBODY, R.string.call_who_nobody, R.string.call_who_nobody_desc),
        ).forEach { (value, title, desc) ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .selectable(selected = who == value, role = Role.RadioButton) { scope.launch { settings.setWho(value) } },
            ) {
                RadioButton(selected = who == value, onClick = null)
                Spacer(Modifier.size(12.dp))
                Column {
                    Text(stringResource(title), style = socialTextStyle(16, FontWeight.SemiBold))
                    Text(stringResource(desc), style = socialTextStyle(13, color = SocialColors.Soft))
                }
            }
        }

        SocialSectionLabel(stringResource(R.string.call_settings_turn))
        Text(stringResource(R.string.call_settings_turn_desc), style = socialTextStyle(13, color = SocialColors.Soft), modifier = Modifier.padding(bottom = 6.dp))
        if (turn.isEmpty()) {
            Text(stringResource(R.string.call_turn_none), style = socialTextStyle(14, color = SocialColors.Soft), modifier = Modifier.padding(vertical = 8.dp))
        }
        turn.forEachIndexed { index, server ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.weight(1f)) {
                    Text(server.url, style = socialTextStyle(15, FontWeight.SemiBold), maxLines = 1)
                    if (server.username.isNotBlank()) Text(server.username, style = socialTextStyle(13, color = SocialColors.Soft), maxLines = 1)
                }
                SocialIconButton(R.drawable.delete, stringResource(R.string.call_turn_remove_cd, server.url), { scope.launch { settings.removeTurn(index) } })
            }
        }
        SocialButton(
            stringResource(R.string.call_turn_add),
            { addTurn = true },
            primary = false,
            icon = R.drawable.add,
            enabled = turn.size < CallSettings.TURN_MAX,
            modifier = Modifier.padding(top = 8.dp),
        )

        SettingToggle(
            stringResource(R.string.call_settings_hide_ip),
            stringResource(if (CallRules.canHideIp(turn.size)) R.string.call_settings_hide_ip_desc else R.string.call_settings_hide_ip_need_turn),
            hideIp && CallRules.canHideIp(turn.size),
            { on -> scope.launch { settings.setHideIp(on) } },
            enabled = CallRules.canHideIp(turn.size),
        )

        SocialSectionLabel(stringResource(R.string.call_settings_test))
        SettingRow(
            title = stringResource(if (testing) R.string.call_test_running else R.string.call_settings_test),
            description = stringResource(R.string.call_settings_test_desc),
            onClick = if (testing) null else ({
                testing = true
                notice = null
                scope.launch {
                    val result = runCatching { probeConnection(context, settings.setup()) }.getOrDefault(ProbeResult.NONE)
                    notice = when (result) {
                        ProbeResult.TURN -> R.string.call_test_turn
                        ProbeResult.STUN -> R.string.call_test_stun
                        ProbeResult.DIRECT -> R.string.call_test_direct
                        ProbeResult.NONE -> R.string.call_test_none
                    }
                    testing = false
                }
            }),
        )
        notice?.let {
            Text(
                stringResource(it),
                style = socialTextStyle(14, FontWeight.Medium, SocialColors.Peach),
                modifier = Modifier.padding(vertical = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
    }

    if (askReceive) {
        AlertDialog(
            onDismissRequest = { askReceive = false },
            title = { Text(stringResource(R.string.call_receive_dialog_title)) },
            text = { Text(stringResource(R.string.call_receive_dialog_body)) },
            confirmButton = {
                TextButton(onClick = {
                    askReceive = false
                    val needs = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED
                    if (needs) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) else enable()
                }) { Text(stringResource(R.string.call_receive_dialog_on)) }
            },
            dismissButton = { TextButton(onClick = { askReceive = false }) { Text(stringResource(R.string.social_cancel)) } },
        )
    }

    if (addTurn) {
        var url by remember { mutableStateOf("") }
        var user by remember { mutableStateOf("") }
        var pass by remember { mutableStateOf("") }
        var invalid by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { addTurn = false },
            title = { Text(stringResource(R.string.call_turn_add)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    TurnField(url, { url = it.take(200) }, R.string.call_turn_url, KeyboardType.Uri)
                    TurnField(user, { user = it.take(200) }, R.string.call_turn_user, KeyboardType.Text)
                    TurnField(pass, { pass = it.take(200) }, R.string.call_turn_password, KeyboardType.Password, hidden = true)
                    if (invalid) Text(stringResource(R.string.call_turn_invalid), style = socialTextStyle(13, color = SocialColors.Danger))
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        if (settings.addTurn(url, user, pass)) addTurn = false else invalid = true
                    }
                }) { Text(stringResource(R.string.call_turn_save)) }
            },
            dismissButton = { TextButton(onClick = { addTurn = false }) { Text(stringResource(R.string.social_cancel)) } },
        )
    }
}

@Composable
private fun TurnField(value: String, onChange: (String) -> Unit, label: Int, type: KeyboardType, hidden: Boolean = false) {
    TextField(
        value = value,
        onValueChange = onChange,
        placeholder = { Text(stringResource(label), style = socialTextStyle(14, color = SocialColors.Soft)) },
        textStyle = socialTextStyle(15),
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = type),
        visualTransformation = if (hidden) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
        shape = RoundedCornerShape(20.dp),
        colors = TextFieldDefaults.colors(
            focusedContainerColor = SocialColors.Field,
            unfocusedContainerColor = SocialColors.Field,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
            cursorColor = Color.White,
        ),
        modifier = Modifier.fillMaxWidth(),
    )
}
