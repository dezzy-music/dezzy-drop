// CallVideoLayout.kt: the video call screen (sketch 6). The other person's video fills the screen, mine is a small
// rounded picture that can be dragged to the four corners (tap to swap), and the controls sit in a glass island that
// hides after 4 seconds without touching. In the floating window (picture-in-picture) only the big picture shows.

package com.mochyy.mochymusic.ui.screens.calls

import android.content.Context
import android.graphics.Outline
import android.view.View
import android.view.ViewOutlineProvider
import android.view.accessibility.AccessibilityManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.calls.CallPip
import com.mochyy.mochymusic.calls.CallUi
import com.mochyy.mochymusic.calls.JuntosChannel
import com.mochyy.mochymusic.calls.JuntosPhase
import com.mochyy.mochymusic.ui.screens.social.SocialAvatar
import com.mochyy.mochymusic.ui.screens.social.SocialColors
import com.mochyy.mochymusic.ui.screens.social.socialTextStyle
import kotlinx.coroutines.delay
import org.webrtc.EglBase
import org.webrtc.RendererCommon
import org.webrtc.SurfaceViewRenderer
import org.webrtc.VideoTrack
import kotlin.math.roundToInt

/** Draws one [VideoTrack] (filling its box, cropping what does not fit). [overlay] puts it above another video surface. */
@Composable
private fun VideoSurface(track: VideoTrack, egl: EglBase.Context, mirror: Boolean, overlay: Boolean, corner: Dp, modifier: Modifier) {
    val context = LocalContext.current
    val radius = with(LocalDensity.current) { corner.toPx() }
    val renderer = remember {
        SurfaceViewRenderer(context).apply {
            init(egl, null)
            setScalingType(RendererCommon.ScalingType.SCALE_ASPECT_FILL)
            setEnableHardwareScaler(true)
            setZOrderMediaOverlay(overlay)
            if (radius > 0f) {
                outlineProvider = object : ViewOutlineProvider() {
                    override fun getOutline(view: View, outline: Outline) {
                        outline.setRoundRect(0, 0, view.width, view.height, radius)
                    }
                }
                clipToOutline = true
            }
        }
    }
    // declared in this order so that, on the way out, the picture is detached before the surface is released
    DisposableEffect(renderer) { onDispose { renderer.release() } }
    DisposableEffect(track, renderer) {
        track.addSink(renderer)
        onDispose { runCatching { track.removeSink(renderer) } }
    }
    AndroidView(factory = { renderer }, modifier = modifier, update = { it.setMirror(mirror) })
}

@Composable
internal fun CallVideoLayout(
    ui: CallUi,
    peer: String?,
    name: String,
    picture: String?,
    /** What the other person listens to now (their NIP-38 status), or null. */
    listening: String?,
    localTrack: VideoTrack?,
    remoteTrack: VideoTrack?,
    egl: EglBase.Context,
    onMinimize: () -> Unit,
    onMute: () -> Unit,
    onCamera: () -> Unit,
    onFlip: () -> Unit,
    onSpeaker: () -> Unit,
    onHangUp: () -> Unit,
    onJuntosToggle: (Boolean) -> Unit,
    onJuntosControl: (String) -> Unit,
    onJuntosAccept: () -> Unit,
    onJuntosNotNow: () -> Unit,
    onJuntosHintShown: () -> Unit,
) {
    val context = LocalContext.current
    val reduced = reducedMotion(context)
    val juntos = ui.juntos
    // the song sheet: opens by itself when the other person invites, or when the chip is tapped
    var sheet by remember { mutableStateOf(false) }
    LaunchedEffect(juntos.phase) { if (juntos.phase == JuntosPhase.INVITED) sheet = true }
    val inPip by CallPip.inPip.collectAsStateWithLifecycle()

    // leaving Dezzy while this screen is up shrinks the call into the floating window
    DisposableEffect(Unit) {
        CallPip.ready = true
        onDispose { CallPip.ready = false }
    }

    // the small picture and the big one swap places; only when both exist
    var swapRaw by rememberSaveable { mutableStateOf(false) }
    val swapped = swapRaw && localTrack != null && remoteTrack != null
    val bigTrack = if (swapped) localTrack else remoteTrack
    val smallTrack = if (swapped) remoteTrack else localTrack
    val bigMirror = swapped && ui.frontCamera
    val smallMirror = !swapped && ui.frontCamera

    // the island goes away after 4 seconds without a touch and comes back with any touch (always there with TalkBack)
    var controls by remember { mutableStateOf(true) }
    var touches by remember { mutableIntStateOf(0) }
    val touchExploration = remember { (context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager)?.isTouchExplorationEnabled == true }
    LaunchedEffect(controls, touches) {
        if (controls) {
            delay(4_000)
            controls = false
        }
    }
    fun poke() {
        controls = true
        touches++
    }

    val bigDescription = stringResource(R.string.call_remote_video_cd, name)
    val status = listOfNotNull(stateLine(ui).takeIf { it.isNotBlank() }, qualityLine(ui)).joinToString(" · ")

    var box by remember { mutableStateOf(IntSize.Zero) }
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .onSizeChanged { box = it },
    ) {
        // the big picture, or the other person's avatar with rings when they have no video
        if (bigTrack != null) {
            VideoSurface(bigTrack, egl, bigMirror, overlay = false, corner = 0.dp, modifier = Modifier.fillMaxSize().semantics { contentDescription = bigDescription })
        } else {
            Box(
                Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF2A1F3D), SocialColors.Ink))),
                contentAlignment = Alignment.Center,
            ) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.size(260.dp)) {
                    Rings(animate = !reduced && !inPip)
                    if (peer != null) SocialAvatar(peer, name, picture, if (inPip) 60.dp else 120.dp)
                }
            }
        }
        if (inPip) return@Box

        // darker top and bottom so the text and the island stay readable over any picture
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.55f), 0.24f to Color.Transparent, 0.66f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.75f)),
            ),
        )
        // a touch anywhere brings the island back
        Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { poke() } })

        val safe = WindowInsets.safeDrawing.asPaddingValues()
        val direction = LocalLayoutDirection.current
        val top = safe.calculateTopPadding()
        val bottom = safe.calculateBottomPadding()
        val start = safe.calculateStartPadding(direction)
        val end = safe.calculateEndPadding(direction)

        // top: back to the app, name, timer and quality
        Row(
            Modifier.align(Alignment.TopStart).fillMaxWidth().padding(top = top + 8.dp, start = start + 16.dp, end = end + 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.38f))
                    .clickable(role = Role.Button, onClick = onMinimize)
                    .semantics { contentDescription = context.getString(R.string.call_minimize) },
            ) {
                Icon(painterResource(R.drawable.expand_more), contentDescription = null, tint = Color.White, modifier = Modifier.size(26.dp))
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .weight(1f, fill = false)
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(28.dp))
                    .background(Color.Black.copy(alpha = 0.38f))
                    .padding(start = 6.dp, end = 16.dp, top = 6.dp, bottom = 6.dp),
            ) {
                if (peer != null) SocialAvatar(peer, name, picture, 36.dp)
                Column {
                    Text(name, style = socialTextStyle(15, FontWeight.Bold), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (status.isNotEmpty()) Text(status, style = socialTextStyle(12, color = SocialColors.Soft), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }

        // my picture: drag it to a corner, tap it to swap with the big one
        if (smallTrack != null) {
            var corner by rememberSaveable { mutableStateOf(1) } // 0 top left, 1 top right, 2 bottom left, 3 bottom right
            var drag by remember { mutableStateOf(Offset.Zero) }
            var center by remember { mutableStateOf(Offset.Zero) }
            val shape = RoundedCornerShape(26.dp)
            val swapLabel = stringResource(R.string.call_self_swap_cd)
            val moveLabel = stringResource(R.string.call_self_move)
            Box(
                Modifier
                    .align(
                        when (corner) {
                            0 -> Alignment.TopStart
                            1 -> Alignment.TopEnd
                            2 -> Alignment.BottomStart
                            else -> Alignment.BottomEnd
                        },
                    )
                    .padding(top = top + 72.dp, bottom = bottom + 150.dp, start = start + 16.dp, end = end + 16.dp)
                    .offset { IntOffset(drag.x.roundToInt(), drag.y.roundToInt()) }
                    .size(width = 112.dp, height = 164.dp)
                    .onGloballyPositioned { center = it.positionInRoot() + Offset(it.size.width / 2f, it.size.height / 2f) }
                    .clip(shape)
                    .border(2.dp, Color.White.copy(alpha = 0.55f), shape)
                    .background(Color.Black.copy(alpha = 0.4f))
                    .pointerInput(Unit) { detectTapGestures(onTap = { swapRaw = !swapRaw; poke() }) }
                    .pointerInput(Unit) {
                        detectDragGestures(
                            onDragEnd = {
                                val right = center.x > box.width / 2f
                                val low = center.y > box.height / 2f
                                corner = (if (low) 2 else 0) + (if (right) 1 else 0)
                                drag = Offset.Zero
                            },
                            onDragCancel = { drag = Offset.Zero },
                        ) { change, amount ->
                            change.consume()
                            drag += amount
                        }
                    }
                    .semantics(mergeDescendants = true) {
                        role = Role.Button
                        contentDescription = swapLabel
                        onClick(label = swapLabel) { swapRaw = !swapRaw; poke(); true }
                        customActions = listOf(CustomAccessibilityAction(moveLabel) { corner = (corner + 1) % 4; true })
                    },
            ) {
                VideoSurface(smallTrack, egl, smallMirror, overlay = true, corner = 26.dp, modifier = Modifier.fillMaxSize())
                Text(
                    if (swapped) name else stringResource(R.string.call_self_label),
                    style = socialTextStyle(12, FontWeight.Bold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(8.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color.Black.copy(alpha = 0.5f))
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                )
            }
        }

        // bottom: the song they listen to, then the island of controls
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(bottom = bottom + 16.dp, start = start + 16.dp, end = end + 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            JuntosHint(juntos, onShown = onJuntosHintShown, modifier = Modifier.padding(bottom = 8.dp))
            val shared = juntos.track?.takeIf { juntos.active }
            if (shared != null) {
                // the song both listen to (sketch 6): tap it to open the card
                val sharedText = stringResource(R.string.call_juntos_chip, shared.title)
                val sharedCd = stringResource(R.string.call_juntos_chip_cd, shared.title)
                Text(
                    sharedText,
                    style = socialTextStyle(13, FontWeight.Medium, SocialColors.Peach),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .background(Color.Black.copy(alpha = 0.45f))
                        .clickable(role = Role.Button) { poke(); sheet = true }
                        .padding(horizontal = 16.dp, vertical = 14.dp)
                        .semantics { contentDescription = sharedCd },
                )
                Spacer(Modifier.size(12.dp))
            } else if (listening != null) {
                Text(
                    stringResource(R.string.social_listening_now, listening),
                    style = socialTextStyle(13, FontWeight.Medium, SocialColors.Peach),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .heightIn(min = 44.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(Color.Black.copy(alpha = 0.45f))
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                )
                Spacer(Modifier.size(12.dp))
            }
            AnimatedVisibility(
                visible = controls || touchExploration,
                enter = if (reduced) EnterTransition.None else fadeIn(),
                exit = if (reduced) ExitTransition.None else fadeOut(),
            ) {
                Island(
                    ui = ui,
                    onMute = { poke(); onMute() },
                    onCamera = { poke(); onCamera() },
                    onFlip = { poke(); onFlip() },
                    onSpeaker = { poke(); onSpeaker() },
                    onJuntos = { poke(); onJuntosToggle(!(juntos.phase == JuntosPhase.WAITING || juntos.active)) },
                    onHangUp = onHangUp,
                )
            }
        }
        if (sheet) {
            JuntosSheet(
                juntos = juntos,
                name = name,
                onToggle = onJuntosToggle,
                onControl = onJuntosControl,
                onAccept = onJuntosAccept,
                onNotNow = { onJuntosNotNow(); sheet = false },
                onDismiss = { sheet = false },
            )
        }
    }
}

/** The glass island: Mute, Camera, Flip camera, Speaker, Hang up. Translucent dark glass (the blurred glass of the app bars needs the app's own backdrop, which a call screen does not have). */
@Composable
private fun Island(ui: CallUi, onMute: () -> Unit, onCamera: () -> Unit, onFlip: () -> Unit, onSpeaker: () -> Unit, onJuntos: () -> Unit, onHangUp: () -> Unit) {
    val shape = RoundedCornerShape(40.dp)
    Row(
        Modifier
            .widthIn(max = 420.dp)
            .fillMaxWidth()
            .clip(shape)
            .background(Color(0xFF14141A).copy(alpha = 0.55f))
            .border(1.dp, Color.White.copy(alpha = 0.14f), shape)
            .padding(8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IslandButton(
            if (ui.muted) R.drawable.mic_off else R.drawable.mic,
            stringResource(if (ui.muted) R.string.call_unmute else R.string.call_mute),
            lit = ui.muted, onClick = onMute,
        )
        IslandButton(
            if (ui.cameraOn) R.drawable.videocam else R.drawable.videocam_off,
            stringResource(if (ui.cameraOn) R.string.call_camera_off else R.string.call_camera_on),
            lit = !ui.cameraOn, onClick = onCamera,
        )
        IslandButton(R.drawable.flip_camera, stringResource(R.string.call_flip_camera), lit = false, enabled = ui.cameraOn, onClick = onFlip)
        IslandButton(
            if (ui.speaker) R.drawable.volume_up else R.drawable.volume_down,
            stringResource(R.string.call_speaker),
            lit = ui.speaker, onClick = onSpeaker,
        )
        val juntosOn = ui.juntos.phase == JuntosPhase.WAITING || ui.juntos.active
        IslandButton(
            R.drawable.music_note,
            stringResource(if (juntosOn) R.string.call_juntos_button_on else R.string.call_juntos_button_off),
            lit = juntosOn, enabled = juntosOn || ui.juntos.channel == JuntosChannel.READY, onClick = onJuntos,
        )
        IslandButton(R.drawable.call, stringResource(R.string.call_hang_up), lit = false, onClick = onHangUp, size = 60.dp, container = Hang, rotate = 135f)
    }
}

@Composable
private fun IslandButton(
    icon: Int,
    label: String,
    lit: Boolean,
    onClick: () -> Unit,
    enabled: Boolean = true,
    size: Dp = 48.dp,
    container: Color? = null,
    rotate: Float = 0f,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(size)
            .alpha(if (enabled) 1f else 0.4f)
            .clip(CircleShape)
            .background(container ?: if (lit) Color.White.copy(alpha = 0.9f) else Color.White.copy(alpha = 0.12f))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
    ) {
        Icon(
            painterResource(icon),
            contentDescription = null,
            tint = if (lit && container == null) Color.Black else Color.White,
            modifier = Modifier.size(26.dp).rotate(rotate),
        )
    }
}
