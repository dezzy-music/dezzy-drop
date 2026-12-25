// LinternasScreen.kt: flashlight on the beat. Epilepsy warning before the first time, 3 flashes per second at most,
// and the torch goes off when the screen closes or the music pauses.

package com.mochyy.mochymusic.ui.screens.extras

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.navigation.NavController
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.extras.linterna.TorchBeat
import com.mochyy.mochymusic.ui.theme.LocalAppPalette

@Composable
fun LinternasScreen(navController: NavController) {
    val context = LocalContext.current
    val palette = LocalAppPalette.current
    val connection = LocalPlayerConnection.current
    val playing = connection?.isPlaying?.collectAsState()?.value == true
    val running by TorchBeat.running.collectAsState()
    val lit by TorchBeat.lit.collectAsState()
    var warning by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<Int?>(null) }

    fun begin() {
        val session = connection?.player?.audioSessionId ?: 0
        problem = if (TorchBeat.start(context, session)) null else R.string.extras_torch_failed
    }

    val micAsk = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) begin() else problem = R.string.extras_torch_need_mic
    }

    fun turnOn() {
        when {
            !TorchBeat.hasFlash(context) -> problem = R.string.extras_torch_no_flash
            !playing -> problem = R.string.extras_torch_play_first
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED ->
                micAsk.launch(Manifest.permission.RECORD_AUDIO)
            else -> begin()
        }
    }

    // always off when the music pauses or the screen closes
    LaunchedEffect(playing) { if (!playing) TorchBeat.stop() }
    DisposableEffect(Unit) { onDispose { TorchBeat.stop() } }

    ExPage(stringResource(R.string.extras_torch_title), navController) {
        ExText(stringResource(R.string.extras_torch_intro), secondary = true)
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Box(Modifier.size(160.dp).background(if (lit) Color(0xFFFFF3B0) else palette.chip, CircleShape))
        }
        ExCard {
            ExText(stringResource(R.string.extras_torch_safe), size = 13, secondary = true)
            ExText(stringResource(R.string.extras_torch_hint), size = 13, secondary = true)
        }
        problem?.let { ExText(stringResource(it), accent = true) }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (running) {
                ExButton(stringResource(R.string.extras_torch_off)) { TorchBeat.stop() }
            } else {
                ExButton(stringResource(R.string.extras_torch_on)) {
                    if (TorchBeat.warned(context)) turnOn() else warning = true
                }
            }
        }
    }

    if (warning) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { warning = false },
            title = { ExText(stringResource(R.string.extras_torch_warn_title), size = 18, bold = true) },
            text = { ExText(stringResource(R.string.extras_torch_warn_body)) },
            confirmButton = {
                androidx.compose.material3.TextButton({
                    warning = false
                    TorchBeat.setWarned(context)
                    turnOn()
                }) { ExText(stringResource(R.string.extras_torch_warn_ok), bold = true) }
            },
            dismissButton = {
                androidx.compose.material3.TextButton({ warning = false }) { ExText(stringResource(R.string.extras_cancel)) }
            },
        )
    }
}
