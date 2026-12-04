// CallScreen.kt: the voice call screen (incoming and in-call) and the router that opens it when a call starts or rings.

package com.mochyy.mochymusic.ui.screens.calls

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.calls.CallEnd
import com.mochyy.mochymusic.calls.CallManager
import com.mochyy.mochymusic.calls.CallQuality
import com.mochyy.mochymusic.calls.CallRoute
import com.mochyy.mochymusic.calls.CallState
import com.mochyy.mochymusic.calls.CallUi
import com.mochyy.mochymusic.calls.JuntosPhase
import com.mochyy.mochymusic.calls.StartResult
import com.mochyy.mochymusic.p2p.nostr.NostrEvent
import com.mochyy.mochymusic.social.ListeningStatus
import com.mochyy.mochymusic.social.SocialFeed
import com.mochyy.mochymusic.social.SocialRepository
import com.mochyy.mochymusic.social.SocialUser
import com.mochyy.mochymusic.ui.screens.listentogether.ltBottomInset
import com.mochyy.mochymusic.ui.screens.listentogether.ltTopInset
import com.mochyy.mochymusic.ui.screens.social.SocialAvatar
import com.mochyy.mochymusic.ui.screens.social.SocialButton
import com.mochyy.mochymusic.ui.screens.social.SocialColors
import com.mochyy.mochymusic.ui.screens.social.socialTextStyle
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import org.webrtc.VideoTrack
import javax.inject.Inject

object CallRoutes {
    const val New = "new"
    const val Settings = "social/settings/calls"
    fun open(callId: String, answer: Boolean = false) = "call/$callId?answer=$answer"
    fun to(peer: String, video: Boolean = false) = "call/$New?peer=$peer&video=$video"
}

@HiltViewModel
class CallViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    val manager: CallManager,
    feed: SocialFeed,
    repository: SocialRepository,
) : ViewModel() {
    val id: String = savedStateHandle.get<String>("id").orEmpty()
    val answerOnOpen: Boolean = savedStateHandle.get<Boolean>("answer") ?: false
    val videoOnOpen: Boolean = savedStateHandle.get<Boolean>("video") ?: false
    val peerArg: String? = savedStateHandle.get<String>("peer")?.lowercase()?.takeIf { it.isNotBlank() }
    val ui: StateFlow<CallUi> = manager.ui
    val localVideo: StateFlow<VideoTrack?> = manager.localVideo
    val remoteVideo: StateFlow<VideoTrack?> = manager.remoteVideo
    val statuses: StateFlow<Map<String, ListeningStatus>> = feed.statuses
    val profiles: StateFlow<Map<String, SocialUser>> = repository.profiles
}

/** Opens the call screen by itself when a call rings or starts from somewhere else (once per call). */
@HiltViewModel
class CallRouterViewModel @Inject constructor(val manager: CallManager) : ViewModel()

@Composable
fun CallRouter(navController: NavController, viewModel: CallRouterViewModel = hiltViewModel()) {
    val ui by viewModel.manager.ui.collectAsStateWithLifecycle()
    var routed by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(ui.callId, ui.state) {
        val id = ui.callId
        if (id == null || ui.state == CallState.IDLE || ui.state == CallState.ENDED || id == routed) return@LaunchedEffect
        routed = id
        val onCall = navController.currentBackStackEntry?.destination?.route?.startsWith("call/") == true
        if (!onCall) navController.navigate(CallRoutes.open(id))
    }
}

private tailrec fun Context.activity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.activity()
    else -> null
}

internal fun reducedMotion(context: Context): Boolean =
    Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f

private fun clock(seconds: Long): String = "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}"

@Composable
fun CallScreen(navController: NavController, viewModel: CallViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    val statuses by viewModel.statuses.collectAsStateWithLifecycle()
    val profiles by viewModel.profiles.collectAsStateWithLifecycle()
    val localVideo by viewModel.localVideo.collectAsStateWithLifecycle()
    val remoteVideo by viewModel.remoteVideo.collectAsStateWithLifecycle()
    val manager = viewModel.manager

    val peer = ui.peer ?: viewModel.peerArg
    val name = peer?.let { manager.nameOf(it) }.orEmpty()
    val user = peer?.let { profiles[it] }
    var seenActive by rememberSaveable { mutableStateOf(false) }
    var started by rememberSaveable { mutableStateOf(false) }
    var showReplies by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<Int?>(null) }
    var askMic by remember { mutableStateOf<(() -> Unit)?>(null) }
    var pendingAfterPermission by remember { mutableStateOf<(() -> Unit)?>(null) }
    // camera: the explanation before asking, what to do with the answer, and the "continue with voice only?" question
    var askCamera by remember { mutableStateOf<CameraAsk?>(null) }
    var pendingCamera by remember { mutableStateOf<((Boolean) -> Unit)?>(null) }
    var offerVoice by remember { mutableStateOf<(() -> Unit)?>(null) }

    // the call shows over the lock screen and keeps the screen on while it is on screen
    DisposableEffect(Unit) {
        val activity = context.activity()
        view.keepScreenOn = true
        activity?.setShowWhenLocked(true)
        activity?.setTurnScreenOn(true)
        onDispose {
            view.keepScreenOn = false
            activity?.setShowWhenLocked(false)
            activity?.setTurnScreenOn(false)
        }
    }

    val micLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val next = pendingAfterPermission
        pendingAfterPermission = null
        if (granted) next?.invoke() else message = R.string.call_mic_denied
    }

    /** Runs [action] with the microphone: asks first (with a plain explanation) when the permission is missing. */
    fun withMic(action: () -> Unit) {
        if (manager.hasMic()) action() else askMic = {
            pendingAfterPermission = action
            micLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    val camLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val next = pendingCamera
        pendingCamera = null
        next?.invoke(granted)
    }

    /** Runs [action] with the camera (true). If the person refuses it, [voiceOk] offers to go on with voice only (false). */
    fun withCamera(voiceOk: Boolean, action: (Boolean) -> Unit) {
        if (manager.hasCamera()) {
            action(true)
            return
        }
        val denied: () -> Unit = {
            if (voiceOk) {
                offerVoice = { action(false) }
            } else {
                message = R.string.call_camera_denied
            }
        }
        askCamera = CameraAsk(
            go = {
                pendingCamera = { granted -> if (granted) action(true) else denied() }
                camLauncher.launch(Manifest.permission.CAMERA)
            },
            denied = denied,
        )
    }

    fun place(target: String, video: Boolean = false) {
        scope.launch {
            when (manager.startCall(target, video)) {
                StartResult.OK -> Unit
                StartResult.BUSY -> message = R.string.call_start_busy
                StartResult.NOT_ALLOWED -> message = R.string.call_start_not_allowed
                StartResult.NO_MIC -> message = R.string.call_mic_denied
                StartResult.FAILED -> message = R.string.call_start_failed
            }
        }
    }

    LaunchedEffect(Unit) {
        if (started) return@LaunchedEffect
        started = true
        when {
            viewModel.id == CallRoutes.New -> {
                val target = viewModel.peerArg
                if (ui.state == CallState.IDLE && target != null) {
                    withMic { if (viewModel.videoOnOpen) withCamera(true) { v -> place(target, v) } else place(target) }
                }
            }
            ui.state == CallState.INCOMING && viewModel.answerOnOpen ->
                withMic { if (ui.video) withCamera(true) { v -> manager.answer(v) } else manager.answer() }
        }
    }

    LaunchedEffect(ui.state) {
        if (ui.state != CallState.IDLE) seenActive = true
        // a call that is over, or an old notice for one that no longer exists, closes the screen
        if (ui.state == CallState.IDLE && (seenActive || viewModel.id != CallRoutes.New) && message == null) navController.popBackStack()
    }
    LaunchedEffect(message) {
        if (message != null && ui.state == CallState.IDLE) {
            delay(3_000)
            navController.popBackStack()
        }
    }

    // a video call (or any call while a camera is on) has its own screen; a voice call keeps the one below
    val videoLayout = (ui.state == CallState.CALLING || ui.state == CallState.CONNECTING || ui.state == CallState.CONNECTED) &&
        (ui.cameraOn || ui.remoteVideoOn || ui.video)
    if (videoLayout) {
        CallVideoLayout(
            ui = ui,
            peer = peer,
            name = name,
            picture = user?.picture,
            listening = peer?.let { statuses[it] }?.takeIf { it.isLive(NostrEvent.now()) }?.text,
            localTrack = localVideo,
            remoteTrack = remoteVideo,
            egl = manager.eglContext,
            onMinimize = { navController.popBackStack() },
            onMute = { manager.setMuted(!ui.muted) },
            onCamera = { if (ui.cameraOn) manager.setCamera(false) else withCamera(false) { manager.setCamera(true) } },
            onFlip = { manager.switchCamera() },
            onSpeaker = { manager.setSpeaker(!ui.speaker) },
            onHangUp = { manager.hangUp() },
            onJuntosToggle = { manager.setJuntos(it) },
            onJuntosControl = { manager.juntosControl(it) },
            onJuntosAccept = { manager.acceptJuntos() },
            onJuntosNotNow = { manager.declineJuntos() },
            onJuntosHintShown = { manager.juntosHintShown() },
        )
    } else Box(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFF2A1F3D), SocialColors.Ink)))
            .padding(top = ltTopInset() + 24.dp, bottom = ltBottomInset() + 24.dp, start = 24.dp, end = 24.dp),
    ) {
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(Modifier.weight(0.6f))
            if (ui.state == CallState.INCOMING) {
                Text(stringResource(if (ui.video) R.string.call_title_incoming_video else R.string.call_title_incoming), style = socialTextStyle(14, FontWeight.SemiBold, SocialColors.Soft))
                Spacer(Modifier.size(24.dp))
            }
            Box(contentAlignment = Alignment.Center, modifier = Modifier.size(260.dp)) {
                Rings(animate = ui.state != CallState.ENDED && !reducedMotion(context))
                if (peer != null) SocialAvatar(peer, name, user?.picture, 120.dp)
            }
            Spacer(Modifier.size(16.dp))
            Text(name, style = socialTextStyle(30, FontWeight.ExtraBold), maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
            Spacer(Modifier.size(8.dp))
            Text(
                stateLine(ui),
                style = socialTextStyle(18, FontWeight.Medium, SocialColors.Soft),
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
            val line = qualityLine(ui)
            if (line != null) Text(line, style = socialTextStyle(14, color = SocialColors.Soft), modifier = Modifier.padding(top = 4.dp))
            val live = peer?.let { statuses[it] }?.takeIf { it.isLive(NostrEvent.now()) }
            if (live != null && ui.state == CallState.INCOMING) {
                Spacer(Modifier.size(12.dp))
                Text(
                    stringResource(R.string.social_listening_now, live.text),
                    style = socialTextStyle(13, FontWeight.Medium, SocialColors.Peach),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.clip(RoundedCornerShape(16.dp)).background(SocialColors.Glass).padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
            message?.let {
                Text(
                    stringResource(it),
                    style = socialTextStyle(14, FontWeight.Medium, SocialColors.Peach),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 16.dp).semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
            // listen together (sketch 5): the invitation if there is one, the switch, and the song once it is on
            if (ui.state == CallState.CONNECTED) {
                Spacer(Modifier.size(16.dp))
                if (ui.juntos.phase == JuntosPhase.INVITED) {
                    JuntosInvite(name, onAccept = { manager.acceptJuntos() }, onNotNow = { manager.declineJuntos() })
                    Spacer(Modifier.size(8.dp))
                }
                JuntosRow(ui.juntos, name, onToggle = { manager.setJuntos(it) })
                if (ui.juntos.active) {
                    Spacer(Modifier.size(8.dp))
                    JuntosMiniCard(ui.juntos, onControl = { manager.juntosControl(it) })
                }
                JuntosHint(ui.juntos, onShown = { manager.juntosHintShown() }, modifier = Modifier.padding(top = 8.dp))
            }
            Spacer(Modifier.weight(1f))

            when (ui.state) {
                CallState.INCOMING -> IncomingControls(
                    video = ui.video,
                    showReplies = showReplies,
                    onToggleReplies = { showReplies = !showReplies },
                    onDecline = { manager.decline() },
                    onAnswer = { withMic { if (ui.video) withCamera(true) { v -> manager.answer(v) } else manager.answer() } },
                    onAnswerVoiceOnly = { withMic { manager.answer(false) } },
                    onReply = { manager.declineWithMessage(it) },
                )
                CallState.IDLE -> if (message != null) SocialButton(stringResource(R.string.social_close), { navController.popBackStack() }, primary = false)
                else -> CallControls(
                    ui = ui,
                    onMute = { manager.setMuted(!ui.muted) },
                    onSpeaker = { manager.setSpeaker(!ui.speaker) },
                    onMusic = { navController.popBackStack() },
                    onVideo = { withCamera(false) { manager.setCamera(true) } },
                    onHangUp = { manager.hangUp() },
                )
            }
        }
    }

    askCamera?.let { ask ->
        AlertDialog(
            onDismissRequest = { askCamera = null; ask.denied() },
            title = { Text(stringResource(R.string.call_camera_title)) },
            text = { Text(stringResource(R.string.call_camera_body)) },
            confirmButton = { TextButton(onClick = { askCamera = null; ask.go() }) { Text(stringResource(R.string.call_mic_continue)) } },
            dismissButton = { TextButton(onClick = { askCamera = null; ask.denied() }) { Text(stringResource(R.string.social_cancel)) } },
        )
    }
    offerVoice?.let { go ->
        AlertDialog(
            onDismissRequest = { offerVoice = null; message = R.string.call_camera_denied },
            title = { Text(stringResource(R.string.call_camera_title)) },
            text = { Text(stringResource(R.string.call_camera_denied)) },
            confirmButton = { TextButton(onClick = { offerVoice = null; go() }) { Text(stringResource(R.string.call_camera_voice_only)) } },
            dismissButton = { TextButton(onClick = { offerVoice = null; message = R.string.call_camera_denied }) { Text(stringResource(R.string.social_cancel)) } },
        )
    }

    askMic?.let { go ->
        AlertDialog(
            onDismissRequest = { askMic = null; message = R.string.call_mic_denied },
            title = { Text(stringResource(R.string.call_mic_title)) },
            text = { Text(stringResource(R.string.call_mic_body)) },
            confirmButton = { TextButton(onClick = { askMic = null; go() }) { Text(stringResource(R.string.call_mic_continue)) } },
            dismissButton = { TextButton(onClick = { askMic = null; message = R.string.call_mic_denied }) { Text(stringResource(R.string.social_cancel)) } },
        )
    }
}

@Composable
internal fun stateLine(ui: CallUi): String = when (ui.state) {
    CallState.CALLING -> stringResource(R.string.call_state_calling)
    CallState.CONNECTING -> stringResource(R.string.call_state_connecting)
    CallState.CONNECTED -> {
        val since = ui.connectedAtElapsed
        val seconds by produceState(0L, since) {
            while (since != null) {
                value = ((SystemClock.elapsedRealtime() - since) / 1000).coerceAtLeast(0)
                delay(1_000)
            }
        }
        clock(seconds)
    }
    CallState.ENDED -> when (ui.end) {
        CallEnd.BUSY -> stringResource(R.string.call_end_busy)
        CallEnd.DECLINED_BY_PEER -> stringResource(R.string.call_end_declined)
        CallEnd.NO_ANSWER -> stringResource(R.string.call_end_no_answer)
        CallEnd.FAILED -> stringResource(R.string.call_end_failed)
        else -> stringResource(R.string.call_state_ended)
    }
    else -> ""
}

@Composable
internal fun qualityLine(ui: CallUi): String? {
    if (ui.state != CallState.CONNECTED) return null
    val quality = ui.quality ?: return null
    val q = stringResource(
        when (quality) {
            CallQuality.GOOD -> R.string.call_quality_good
            CallQuality.FAIR -> R.string.call_quality_fair
            CallQuality.POOR -> R.string.call_quality_poor
        },
    )
    val route = ui.route ?: return q
    return stringResource(R.string.call_quality_line, q, stringResource(if (route == CallRoute.RELAY) R.string.call_route_relay else R.string.call_route_direct))
}

/** Soft circles that grow and fade around the avatar; still when [animate] is false (calls ended, or animations off). */
@Composable
internal fun Rings(animate: Boolean) {
    val transition = rememberInfiniteTransition(label = "rings")
    val phase by transition.animateFloat(0f, 1f, infiniteRepeatable(tween(2400, easing = LinearEasing), RepeatMode.Restart), label = "phase")
    repeat(3) { i ->
        val p = if (animate) (phase + i / 3f) % 1f else (i + 1) / 4f
        Box(
            Modifier
                .size(260.dp)
                .scale(0.5f + 0.5f * p)
                .alpha(if (animate) (1f - p) * 0.5f else 0.12f)
                .border(2.dp, Color.White, CircleShape),
        )
    }
}

/** What to do when the explanation before the camera permission is answered: [go] asks the system, [denied] is the "no". */
private class CameraAsk(val go: () -> Unit, val denied: () -> Unit)

@Composable
private fun RoundAction(icon: Int, label: String, container: Color, onClick: () -> Unit, rotate: Float = 0f, tint: Color = Color.White, size: Dp = 68.dp) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(size)
                .clip(CircleShape)
                .background(container)
                .clickable(role = Role.Button, onClick = onClick)
                .semantics { contentDescription = label },
        ) {
            Icon(painterResource(icon), contentDescription = null, tint = tint, modifier = Modifier.size(28.dp).rotate(rotate))
        }
        Text(label, style = socialTextStyle(13, FontWeight.Medium, SocialColors.Soft), textAlign = TextAlign.Center, modifier = Modifier.widthIn(max = size + 24.dp).padding(top = 6.dp))
    }
}

internal val Hang = Color(0xFFE5484D)
private val Pick = Color(0xFF2FB36B)

@Composable
private fun IncomingControls(
    video: Boolean,
    showReplies: Boolean,
    onToggleReplies: () -> Unit,
    onDecline: () -> Unit,
    onAnswer: () -> Unit,
    onAnswerVoiceOnly: () -> Unit,
    onReply: (String) -> Unit,
) {
    if (video) SocialButton(stringResource(R.string.call_answer_voice_only), onAnswerVoiceOnly, primary = false, modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp))
    if (showReplies) {
        listOf(R.string.call_reply_1, R.string.call_reply_2, R.string.call_reply_3).forEach { id ->
            val text = stringResource(id)
            SocialButton(text, { onReply(text) }, primary = false, modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp))
        }
    }
    Text(
        stringResource(R.string.call_reply_message),
        style = socialTextStyle(15, FontWeight.SemiBold, SocialColors.Soft),
        modifier = Modifier
            .heightIn(min = 48.dp)
            .clickable(role = Role.Button, onClick = onToggleReplies)
            .padding(horizontal = 16.dp, vertical = 12.dp),
    )
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
        RoundAction(R.drawable.call, stringResource(R.string.call_decline), Hang, onDecline, rotate = 135f)
        if (video) {
            RoundAction(R.drawable.videocam, stringResource(R.string.call_answer_video), Pick, onAnswer)
        } else {
            RoundAction(R.drawable.call, stringResource(R.string.call_answer), Pick, onAnswer)
        }
    }
}

@Composable
private fun CallControls(ui: CallUi, onMute: () -> Unit, onSpeaker: () -> Unit, onMusic: () -> Unit, onVideo: () -> Unit, onHangUp: () -> Unit) {
    val off = SocialColors.Glass
    val on = Color.White.copy(alpha = 0.9f)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
        RoundAction(
            if (ui.muted) R.drawable.mic_off else R.drawable.mic,
            stringResource(if (ui.muted) R.string.call_unmute else R.string.call_mute),
            if (ui.muted) on else off, onMute, tint = if (ui.muted) Color.Black else Color.White, size = 58.dp,
        )
        RoundAction(
            if (ui.speaker) R.drawable.volume_up else R.drawable.volume_down,
            stringResource(R.string.call_speaker),
            if (ui.speaker) on else off, onSpeaker, tint = if (ui.speaker) Color.Black else Color.White, size = 58.dp,
        )
        RoundAction(R.drawable.videocam, stringResource(R.string.call_video), off, onVideo, size = 58.dp)
        RoundAction(R.drawable.music_note, stringResource(R.string.call_music), off, onMusic, size = 58.dp)
        RoundAction(R.drawable.call, stringResource(R.string.call_hang_up), Hang, onHangUp, rotate = 135f, size = 58.dp)
    }
}
