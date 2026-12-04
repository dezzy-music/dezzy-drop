// RecognizeScreen.kt: listening (screen 2) and what takes its place when it can't: no match, no connection, no microphone permission

package com.mochyy.mochymusic.ui.screens.recognize

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.NearMe
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.ActivityCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.mochyy.mochymusic.LocalPlayerAwareWindowInsets
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.recognition.MusicRecognitionService
import com.mochyy.mochymusic.recognition.RecognizeUi
import com.mochyy.mochymusic.ui.screens.Screens
import com.mochyy.mochymusic.ui.component.navigateToTab

@Composable
fun RecognizeScreen(
    navController: NavController,
    viewModel: RecognizeViewModel = hiltViewModel(),
) {
    val ui by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    // the state kept from the last time may still say Found; only believe it once this visit has started
    var started by remember { mutableStateOf(false) }
    var permanentlyDenied by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        viewModel.start()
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
        if (viewModel.state.value is RecognizeUi.NeedsPermission && MusicRecognitionService.hasRecordPermission(context)) {
            viewModel.start()
        }
    }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            viewModel.start()
        } else {
            val activity = context.findActivity()
            permanentlyDenied = activity == null ||
                !ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.RECORD_AUDIO)
        }
    }

    val leave: () -> Unit = {
        viewModel.cancel()
        navController.popBackStack()
    }
    val tryAgain: () -> Unit = { viewModel.start() }
    val searchWords: () -> Unit = { navController.navigateToTab(Screens.Search.route) }

    RecognizePage {
        BackButton(onClick = leave, modifier = Modifier.align(Alignment.TopStart))
        val bottom = LocalPlayerAwareWindowInsets.current.asPaddingValues().calculateBottomPadding()
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(start = 24.dp, end = 24.dp, top = 56.dp, bottom = bottom + 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            when (val current = ui) {
                is RecognizeUi.Listening -> ListeningContent(current.secondsLeft, processing = false, onCancel = leave)
                RecognizeUi.Processing -> ListeningContent(0, processing = true, onCancel = leave)
                RecognizeUi.NotFound -> MessageContent(
                    icon = Icons.Rounded.Bedtime,
                    title = stringResource(R.string.recognize_not_found),
                    tips = true,
                    primaryText = stringResource(R.string.recognize_try_again),
                    onPrimary = tryAgain,
                    secondaryText = stringResource(R.string.recognize_search_words),
                    onSecondary = searchWords,
                )
                RecognizeUi.Offline -> MessageContent(
                    icon = Icons.Rounded.WifiOff,
                    title = stringResource(R.string.recognize_offline),
                    body = stringResource(R.string.recognize_offline_body),
                    primaryText = stringResource(R.string.recognize_try_again),
                    onPrimary = tryAgain,
                )
                is RecognizeUi.Error -> MessageContent(
                    icon = Icons.Rounded.ErrorOutline,
                    title = stringResource(R.string.recognize_error),
                    body = stringResource(R.string.recognize_error_body),
                    primaryText = stringResource(R.string.recognize_try_again),
                    onPrimary = tryAgain,
                    secondaryText = stringResource(R.string.recognize_search_words),
                    onSecondary = searchWords,
                )
                RecognizeUi.NeedsPermission -> MessageContent(
                    icon = Icons.Rounded.Mic,
                    title = stringResource(R.string.recognize_permission_title),
                    body = stringResource(R.string.recognize_permission_body),
                    note = if (permanentlyDenied) stringResource(R.string.recognize_permission_denied_hint) else null,
                    primaryText = stringResource(if (permanentlyDenied) R.string.recognize_permission_settings else R.string.recognize_permission_allow),
                    onPrimary = {
                        if (permanentlyDenied) {
                            context.startActivity(
                                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                            )
                        } else {
                            launcher.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    },
                )
                // Found is already on its way to the result; Idle is the moment before the first listen
                else -> Unit
            }
        }
    }
}

@Composable
private fun ListeningContent(secondsLeft: Int, processing: Boolean, onCancel: () -> Unit) {
    val animate = rememberAnimationsOn()
    val progress by animateFloatAsState(
        targetValue = if (processing) 1f else ((10 - secondsLeft) / 10f).coerceIn(0f, 1f),
        animationSpec = tween(if (animate) 1000 else 0, easing = LinearEasing),
        label = "ring",
    )
    val title = stringResource(if (processing) R.string.recognize_searching else R.string.recognize_listening)

    Box(
        Modifier
            .size(240.dp)
            .semantics { contentDescription = title },
        contentAlignment = Alignment.Center,
    ) {
        val pulse = if (animate) {
            val transition = rememberInfiniteTransition(label = "pulse")
            val a by transition.animateFloat(0f, 1f, infiniteRepeatable(tween(2000, easing = LinearEasing), RepeatMode.Restart), label = "a")
            a
        } else {
            0f
        }
        Canvas(Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2, size.height / 2)
            val base = 75.dp.toPx()
            if (animate) {
                // two rings, half a cycle apart, growing and fading
                listOf(pulse, (pulse + 0.5f) % 1f).forEach { t ->
                    drawCircle(
                        color = Peach.copy(alpha = 0.35f * (1f - t)),
                        radius = base + (size.minDimension / 2 - base) * t,
                        center = center,
                    )
                }
            }
            val ringStroke = 6.dp.toPx()
            val ringRadius = base + 12.dp.toPx()
            drawCircle(Peach.copy(alpha = 0.2f), radius = ringRadius, center = center, style = Stroke(ringStroke))
            drawArc(
                color = Peach,
                startAngle = -90f,
                sweepAngle = 360f * progress,
                useCenter = false,
                topLeft = Offset(center.x - ringRadius, center.y - ringRadius),
                size = Size(ringRadius * 2, ringRadius * 2),
                style = Stroke(ringStroke, cap = StrokeCap.Round),
            )
        }
        Box(
            Modifier
                .size(150.dp)
                .background(Peach, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Rounded.Mic, contentDescription = null, tint = Ink, modifier = Modifier.size(64.dp))
        }
    }

    Spacer(Modifier.height(20.dp))
    Bars(animate)
    Spacer(Modifier.height(20.dp))
    Text(
        title,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        color = palette.primary,
        fontSize = 28.sp,
        fontWeight = FontWeight.Bold,
        textAlign = TextAlign.Center,
    )
    Spacer(Modifier.height(8.dp))
    Text(stringResource(R.string.recognize_listening_hint), color = palette.secondary, fontSize = 16.sp, textAlign = TextAlign.Center)
    if (!processing && secondsLeft > 0) {
        Spacer(Modifier.height(4.dp))
        Text(
            pluralStringResource(R.plurals.recognize_seconds_left, secondsLeft, secondsLeft),
            color = palette.secondary,
            fontSize = 14.sp,
            textAlign = TextAlign.Center,
        )
    }
    Spacer(Modifier.height(28.dp))
    PillButton(stringResource(R.string.recognize_action_cancel), onClick = onCancel, filled = false)
}

// decorative bars that rise and fall while listening
@Composable
private fun Bars(animate: Boolean) {
    val transition = if (animate) rememberInfiniteTransition(label = "bars") else null
    Row(
        Modifier.height(48.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val periods = listOf(700, 900, 600, 1000, 800, 650, 950)
        periods.forEach { period ->
            val height = transition?.animateFloat(
                initialValue = 8f,
                targetValue = 44f,
                animationSpec = infiniteRepeatable(tween(period, easing = LinearEasing), RepeatMode.Reverse),
                label = "bar",
            )?.value ?: 20f
            Box(
                Modifier
                    .width(6.dp)
                    .height(height.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Peach),
            )
        }
    }
}

@Composable
private fun MessageContent(
    icon: ImageVector,
    title: String,
    primaryText: String,
    onPrimary: () -> Unit,
    body: String? = null,
    note: String? = null,
    tips: Boolean = false,
    secondaryText: String? = null,
    onSecondary: (() -> Unit)? = null,
) {
    Box(
        Modifier
            .size(120.dp)
            .background(palette.tile, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = Peach, modifier = Modifier.size(56.dp))
    }
    Spacer(Modifier.height(20.dp))
    Heading(title, textAlign = TextAlign.Center)
    if (body != null) {
        Spacer(Modifier.height(8.dp))
        Text(body, color = palette.secondary, fontSize = 16.sp, textAlign = TextAlign.Center)
    }
    if (note != null) {
        Spacer(Modifier.height(8.dp))
        Text(note, color = palette.secondary, fontSize = 14.sp, textAlign = TextAlign.Center)
    }
    if (tips) {
        Spacer(Modifier.height(20.dp))
        Column(
            Modifier
                .fillMaxWidth()
                .background(palette.tile, RoundedCornerShape(20.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Heading(stringResource(R.string.recognize_tips_title), size = 16)
            Tip(Icons.Rounded.VolumeUp, stringResource(R.string.recognize_tip_volume))
            Tip(Icons.Rounded.NearMe, stringResource(R.string.recognize_tip_closer))
            Tip(Icons.Rounded.RecordVoiceOver, stringResource(R.string.recognize_tip_noise))
        }
    }
    Spacer(Modifier.height(24.dp))
    PillButton(primaryText, onClick = onPrimary, modifier = Modifier.fillMaxWidth())
    if (secondaryText != null && onSecondary != null) {
        Spacer(Modifier.height(12.dp))
        PillButton(secondaryText, onClick = onSecondary, filled = false, icon = Icons.Rounded.Search, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun Tip(icon: ImageVector, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, tint = Peach, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(12.dp))
        Text(text, color = palette.primary, fontSize = 15.sp)
    }
}
