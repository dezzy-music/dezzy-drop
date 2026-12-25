// RecognizeScreen.kt: listening, and what takes its place when it can't: no match, no connection, no microphone permission

package com.mochyy.mochymusic.ui.screens.recognize

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.recognition.MusicRecognitionService
import com.mochyy.mochymusic.recognition.RecognitionController
import com.mochyy.mochymusic.recognition.RecognizeIntents
import com.mochyy.mochymusic.recognition.RecognizeUi
import com.mochyy.mochymusic.ui.component.navigateToTab
import com.mochyy.mochymusic.ui.component.viaje.ViajePhase
import com.mochyy.mochymusic.ui.component.viaje.ViajePill
import com.mochyy.mochymusic.ui.component.viaje.ViajeRound
import com.mochyy.mochymusic.ui.component.viaje.ViajeText
import com.mochyy.mochymusic.ui.component.viaje.ViajeTitle
import com.mochyy.mochymusic.ui.component.viaje.rememberViaje3d
import com.mochyy.mochymusic.ui.component.viaje.viajeStyle
import com.mochyy.mochymusic.ui.screens.Screens
import com.mochyy.mochymusic.ui.screens.songdna.dnaTopPadding
import com.mochyy.mochymusic.ui.theme.LocalAppPalette
import kotlinx.coroutines.delay

@Composable
fun RecognizeScreen(
    navController: NavController,
    viewModel: RecognizeViewModel = hiltViewModel(),
) {
    val ui by viewModel.state.collectAsStateWithLifecycle()
    val waiting by viewModel.waiting.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val viaje = rememberViaje3d()
    // the state kept from the last time may still say Found; only believe it once this visit has started
    var started by remember { mutableStateOf(false) }
    var permanentlyDenied by remember { mutableStateOf(false) }
    // listening to the other apps of this phone instead of the microphone
    var phone by rememberSaveable { mutableStateOf(false) }
    var kept by remember { mutableStateOf(false) }

    val listen: () -> Unit = {
        phone = false
        kept = false
        viewModel.start()
    }

    LaunchedEffect(Unit) {
        listen()
        started = true
    }
    LaunchedEffect(ui, started) {
        val found = ui as? RecognizeUi.Found
        if (started && found != null) {
            navController.navigate("recognize/result/${found.historyId}") {
                popUpTo("recognize") { inclusive = true }
            }
        }
    }
    DisposableEffect(Unit) { onDispose { viewModel.leave() } }

    // coming back from the system settings with the microphone allowed
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        if (viewModel.state.value is RecognizeUi.NeedsPermission && MusicRecognitionService.hasRecordPermission(context)) listen()
    }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            listen()
        } else {
            val activity = context.findActivity()
            permanentlyDenied = activity == null ||
                !ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.RECORD_AUDIO)
        }
    }

    // android asks every time before one app may hear the others
    val consent = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val data = result.data
        val sent = result.resultCode == Activity.RESULT_OK && data != null &&
            runCatching { ContextCompat.startForegroundService(context, RecognizeIntents.phoneService(context, data)) }.isSuccess
        if (!sent) listen()
    }
    val listenPhone: () -> Unit = {
        val manager = context.getSystemService(MediaProjectionManager::class.java)
        if (manager != null) {
            viewModel.cancel()
            phone = true
            kept = false
            runCatching { consent.launch(manager.createScreenCaptureIntent()) }.onFailure { listen() }
        }
    }

    val leave: () -> Unit = {
        viewModel.cancel()
        navController.popBackStack()
    }
    val byWords: () -> Unit = { navController.navigate("recognize/words") }
    val searchWords: () -> Unit = { navController.navigateToTab(Screens.Search.route) }

    val state = ui
    val busy = state is RecognizeUi.Listening || state == RecognizeUi.Processing || state == RecognizeUi.Idle
    val noisy = (state as? RecognizeUi.Listening)?.noisy == true
    val scene = when {
        state == RecognizeUi.Offline -> "va('guarda',{n:${waiting.coerceAtLeast(1)}})"
        !busy && state !is RecognizeUi.Found -> "va('nada',{})"
        phone -> "va('celular',{})"
        noisy || state == RecognizeUi.Processing -> "va('limpia',{})"
        else -> "va('oye',{})"
    }

    RecognizeStage(viaje, scene) {
        val ready = viaje.phase == ViajePhase.Ready
        val attempt = when (state) {
            is RecognizeUi.Listening -> state.attempt
            RecognizeUi.Idle -> 0
            else -> RecognitionController.Attempts
        }
        LaunchedEffect(ready, attempt, scene) { if (ready && attempt > 0) viaje.call("paso($attempt)") }
        LaunchedEffect(ready, busy) {
            // the drawing follows the sound twelve times a second
            while (ready && busy) {
                viaje.call("nivel(${viewModel.level.value})")
                delay(80)
            }
        }

        StageBottom(soft = com.mochyy.mochymusic.ui.component.viaje.viajeGlass(viaje)) {
            when (state) {
                RecognizeUi.NotFound -> {
                    LiveTitle(stringResource(if (kept) R.string.recon_waiting_title else R.string.recon_none_title))
                    ViajeText(
                        if (kept) waitingText(waiting) else stringResource(R.string.recon_none_body, RecognitionController.TotalSeconds, RecognitionController.Attempts),
                        maxLines = 6,
                    )
                    ViajePill(stringResource(if (kept) R.string.recon_listen_other else R.string.recognize_try_again), { if (phone) listenPhone() else listen() }, Modifier.fillMaxWidth(), R.drawable.mic, main = true)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ViajePill(stringResource(R.string.recon_by_words), byWords, Modifier.weight(1f), R.drawable.lyrics)
                        if (!kept) ViajePill(stringResource(R.string.recon_keep), { viewModel.keepWaiting { kept = true } }, Modifier.weight(1f), R.drawable.history)
                    }
                }
                RecognizeUi.Offline -> {
                    LiveTitle(stringResource(R.string.recon_waiting_title))
                    ViajeText(stringResource(R.string.recon_offline_body) + " " + waitingText(waiting), maxLines = 7)
                    ViajePill(stringResource(R.string.recon_listen_other), { if (phone) listenPhone() else listen() }, Modifier.fillMaxWidth(), R.drawable.mic, main = true)
                }
                RecognizeUi.Blocked -> {
                    LiveTitle(stringResource(R.string.recon_blocked))
                    ViajeText(stringResource(R.string.recon_blocked_body), maxLines = 6)
                    ViajePill(stringResource(R.string.recon_use_mic), listen, Modifier.fillMaxWidth(), R.drawable.mic, main = true)
                }
                is RecognizeUi.Error -> {
                    LiveTitle(stringResource(R.string.recognize_error))
                    ViajeText(stringResource(R.string.recognize_error_body), maxLines = 6)
                    ViajePill(stringResource(R.string.recognize_try_again), { if (phone) listenPhone() else listen() }, Modifier.fillMaxWidth(), R.drawable.mic, main = true)
                    ViajePill(stringResource(R.string.recon_by_words), byWords, Modifier.fillMaxWidth(), R.drawable.lyrics)
                }
                RecognizeUi.NeedsPermission -> {
                    LiveTitle(stringResource(R.string.recognize_permission_title))
                    ViajeText(stringResource(R.string.recognize_permission_body), maxLines = 10)
                    if (permanentlyDenied) ViajeText(stringResource(R.string.recognize_permission_denied_hint), maxLines = 6)
                    ViajePill(
                        stringResource(if (permanentlyDenied) R.string.recognize_permission_settings else R.string.recognize_permission_allow),
                        {
                            if (permanentlyDenied) {
                                runCatching {
                                    context.startActivity(
                                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                                    )
                                }
                            } else {
                                permission.launch(Manifest.permission.RECORD_AUDIO)
                            }
                        },
                        Modifier.fillMaxWidth(),
                        R.drawable.mic,
                        main = true,
                    )
                }
                // Found is already on its way to the result; Idle is the moment before the first listen
                else -> {
                    AttemptMeter(attempt)
                    LiveTitle(
                        when {
                            phone -> stringResource(R.string.recon_phone_title)
                            noisy -> stringResource(R.string.recon_noisy_title)
                            state == RecognizeUi.Processing -> stringResource(R.string.recognize_searching)
                            else -> stringResource(R.string.recognize_listening)
                        },
                    )
                    ViajeText(
                        when {
                            phone -> stringResource(R.string.recon_phone_body)
                            attempt > 1 -> stringResource(R.string.recon_attempt_body, attempt, RecognitionController.Attempts)
                            else -> stringResource(R.string.recon_listening_body)
                        },
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ViajePill(stringResource(R.string.recognize_action_cancel), leave, Modifier.weight(1f))
                        ViajeRound(R.drawable.lyrics, stringResource(R.string.recon_by_words), byWords)
                    }
                }
            }
        }

        StageTop(leave) {
            if (!busy) ViajeRound(R.drawable.search_filled, stringResource(R.string.recognize_search_words), searchWords, size = 48.dp)
            ViajeRound(R.drawable.history, stringResource(R.string.recognize_history_title), { navController.navigate("recognize/history") }, size = 48.dp)
        }
        if (state != RecognizeUi.NeedsPermission) {
            Row(
                Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = dnaTopPadding() + 68.dp, start = 16.dp, end = 16.dp)
                    .clip(CircleShape)
                    .background(LocalAppPalette.current.primary.copy(alpha = 0.13f))
                    .horizontalScroll(rememberScrollState())
                    .padding(4.dp),
            ) {
                SourceTab(R.drawable.mic, stringResource(R.string.recon_source_around), !phone) { if (phone) listen() }
                // older androids can't hear what other apps play
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    SourceTab(R.drawable.smartphone, stringResource(R.string.recon_source_phone), phone) { if (!phone) listenPhone() }
                }
                SourceTab(R.drawable.timer, stringResource(R.string.recon_source_party), false) { navController.navigate("recognize/party") }
            }
        }
    }
}

@Composable
private fun waitingText(count: Int): String = pluralStringResource(R.plurals.recon_waiting_count, count.coerceAtLeast(1), count.coerceAtLeast(1))

/** The headline of the moment, read aloud by screen readers when it changes. */
@Composable
internal fun LiveTitle(text: String, modifier: Modifier = Modifier) {
    ViajeTitle(text, modifier.semantics { liveRegion = LiveRegionMode.Polite }, size = 44)
}

@Composable
private fun SourceTab(icon: Int, text: String, on: Boolean, onClick: () -> Unit) {
    val palette = LocalAppPalette.current
    val ink = if (on) palette.pillActiveText else palette.primary
    Row(
        Modifier
            .heightIn(min = 48.dp)
            .clip(CircleShape)
            .background(if (on) palette.pillActiveBg else androidx.compose.ui.graphics.Color.Transparent)
            .clickable(role = Role.Tab, onClick = onClick)
            .semantics { selected = on }
            .padding(horizontal = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(icon), contentDescription = null, tint = ink, modifier = Modifier.size(20.dp))
        Text(text, style = viajeStyle(14, FontWeight.Bold, ink), maxLines = 1)
    }
}
