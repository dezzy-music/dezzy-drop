// LoopsLoginScreen.kt: "Conecta tu cuenta de Loops" (route clips/loops-login). The sign-in happens on the Loops page
// in the browser, never in a WebView or a password box of Dezzy's. The answer comes back as dezzy://loops-callback.

package com.mochyy.mochymusic.ui.screens.clips

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AllInclusive
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavController
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.clips.loops.LoopsApi
import com.mochyy.mochymusic.clips.loops.LoopsAuth
import com.mochyy.mochymusic.clips.loops.LoopsCallback
import com.mochyy.mochymusic.clips.loops.LoopsLoginResult
import com.mochyy.mochymusic.ui.component.SkeletonMark
import com.mochyy.mochymusic.ui.screens.recognize.PillButton
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

@HiltViewModel
class LoopsLoginViewModel @Inject constructor(
    private val auth: LoopsAuth,
    private val api: LoopsApi,
) : ViewModel() {
    val server = auth.server
    val session = auth.session

    private val _message = MutableStateFlow<Int?>(null)
    val message: StateFlow<Int?> = _message.asStateFlow()
    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    init {
        viewModelScope.launch { auth.load() }
    }

    fun begin(open: (String) -> Unit) {
        viewModelScope.launch {
            _busy.value = true
            _message.value = null
            auth.beginLogin()
                .onSuccess(open)
                .onFailure { _message.value = if (it is java.io.IOException) R.string.clips_login_offline else R.string.clips_login_failed }
            _busy.value = false
        }
    }

    fun finish(redirect: Uri) {
        viewModelScope.launch {
            _busy.value = true
            _message.value = when (auth.finish(redirect)) {
                LoopsLoginResult.Ok -> R.string.clips_login_ok
                LoopsLoginResult.Denied -> R.string.clips_login_denied
                LoopsLoginResult.Expired -> R.string.clips_login_expired
                LoopsLoginResult.Offline -> R.string.clips_login_offline
                LoopsLoginResult.Failed -> R.string.clips_login_failed
            }
            _busy.value = false
        }
    }

    fun changeServer(text: String, onDone: (Boolean) -> Unit) {
        viewModelScope.launch {
            _busy.value = true
            val ok = auth.setServer(text, api).isSuccess
            _busy.value = false
            onDone(ok)
        }
    }

    fun logout() {
        viewModelScope.launch {
            _busy.value = true
            auth.logout()
            _message.value = R.string.clips_login_signedout
            _busy.value = false
        }
    }
}

@Composable
fun LoopsLoginScreen(navController: NavController, viewModel: LoopsLoginViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val server by viewModel.server.collectAsState()
    val session by viewModel.session.collectAsState()
    val message by viewModel.message.collectAsState()
    val busy by viewModel.busy.collectAsState()
    val callback by LoopsCallback.pending.collectAsState()
    var serverDialog by remember { mutableStateOf(false) }

    LaunchedEffect(callback) {
        callback?.let {
            LoopsCallback.consume()
            viewModel.finish(it)
        }
    }

    val host = server.removePrefix("https://")
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    Box(Modifier.fillMaxSize().background(com.mochyy.mochymusic.ui.theme.AppThemeState.palette.page)) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = top + 72.dp, bottom = bottom + 24.dp, start = 24.dp, end = 24.dp),
        ) {
            Box(Modifier.size(80.dp).clip(CircleShape).background(Color(0xFFFFC2A3)), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.AllInclusive, null, tint = Color(0xFF3A2418), modifier = Modifier.size(44.dp))
            }
            Spacer(Modifier.height(16.dp))
            Text(
                stringResource(if (session != null) R.string.clips_login_signed_title else R.string.clips_login_title),
                color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(16.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(
                    Modifier.weight(1f).heightIn(min = 48.dp).clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.1f)).padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.Language, null, tint = Color.White.copy(alpha = 0.7f), modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(host, color = Color.White.copy(alpha = 0.85f), fontSize = 15.sp, maxLines = 1)
                }
                Spacer(Modifier.width(8.dp))
                Box(
                    Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.1f))
                        .clickable(role = Role.Button) { serverDialog = true }.padding(horizontal = 16.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(stringResource(R.string.clips_login_change_server), color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                }
            }
            Spacer(Modifier.height(20.dp))
            if (session != null) {
                Text(stringResource(R.string.clips_login_signed_body, host), color = Color.White, fontSize = 16.sp)
            } else {
                listOf(R.string.clips_login_benefit_1, R.string.clips_login_benefit_2, R.string.clips_login_benefit_3).forEach {
                    Row(Modifier.heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        Icon(Icons.Rounded.Check, null, tint = Color.White, modifier = Modifier.size(20.dp))
                        Text(stringResource(it), color = Color.White, fontSize = 16.sp)
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(stringResource(R.string.clips_login_optional), color = Color.White.copy(alpha = 0.7f), fontSize = 14.sp)
                Spacer(Modifier.height(8.dp))
                Text(stringResource(R.string.clips_login_note), color = Color.White.copy(alpha = 0.7f), fontSize = 14.sp)
            }
            message?.let {
                Spacer(Modifier.height(12.dp))
                Text(stringResource(it), color = Color(0xFFFFC2A3), fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.height(24.dp))
            if (busy) {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { SkeletonMark(modifier = Modifier.size(width = 72.dp, height = 24.dp), color = Color(0xFFFFC2A3)) }
            } else if (session != null) {
                PillButton(stringResource(R.string.clips_login_logout), { viewModel.logout() }, Modifier.fillMaxWidth(), container = Color.White, content = Color.Black)
            } else {
                PillButton(
                    stringResource(R.string.clips_login_continue),
                    {
                        viewModel.begin { url ->
                            val opened = runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, url.toUri())) }.isSuccess
                            if (!opened) android.widget.Toast.makeText(context, R.string.clips_login_no_browser, android.widget.Toast.LENGTH_SHORT).show()
                        }
                    },
                    Modifier.fillMaxWidth(), container = Color.White, content = Color.Black,
                )
                Spacer(Modifier.height(10.dp))
                PillButton(stringResource(R.string.clips_login_later), { navController.navigateUp() }, Modifier.fillMaxWidth(), container = Color.White.copy(alpha = 0.12f), content = Color.White)
            }
        }
        Box(Modifier.padding(top = top + 8.dp, start = 12.dp)) {
            RoundButton(Icons.Rounded.Close, stringResource(R.string.clips_close)) { navController.navigateUp() }
        }
    }

    if (serverDialog) {
        var text by remember { mutableStateOf(host) }
        var bad by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { serverDialog = false },
            containerColor = com.mochyy.mochymusic.ui.theme.AppThemeState.palette.menuSurface,
            title = { Text(stringResource(R.string.clips_login_change_server), color = com.mochyy.mochymusic.ui.theme.AppThemeState.palette.primary) },
            text = {
                Column {
                    OutlinedTextField(
                        value = text,
                        onValueChange = { text = it; bad = false },
                        singleLine = true,
                        label = { Text(stringResource(R.string.clips_login_server_hint)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    )
                    if (bad) Text(stringResource(R.string.clips_login_server_bad), color = Color(0xFFFFC2A3), fontSize = 14.sp, modifier = Modifier.padding(top = 8.dp))
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.changeServer(text) { ok -> if (ok) serverDialog = false else bad = true }
                }) { Text(stringResource(R.string.clips_login_server_save), color = Color(0xFFFFC2A3)) }
            },
            dismissButton = { TextButton(onClick = { serverDialog = false }) { Text(stringResource(R.string.clips_cancel), color = Color.White) } },
        )
    }
}
