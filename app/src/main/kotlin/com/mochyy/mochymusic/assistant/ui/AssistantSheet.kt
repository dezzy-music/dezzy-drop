/*
 * Dezzy Project Original (2026)
 * Dezzy (github.com/dezzy-music)
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.mochyy.mochymusic.assistant.ui

import android.Manifest
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.assistant.AssistantHost
import com.mochyy.mochymusic.assistant.AssistantSession
import com.mochyy.mochymusic.assistant.AssistantStore
import com.mochyy.mochymusic.assistant.Stage
import com.mochyy.mochymusic.assistant.actions.Reply
import com.mochyy.mochymusic.assistant.ear.HandsFreeService
import com.mochyy.mochymusic.assistant.ear.VoicePacks
import com.mochyy.mochymusic.playback.PlayerConnection
import com.mochyy.mochymusic.ui.screens.Screens
import com.mochyy.mochymusic.ui.theme.CircleShape
import com.mochyy.mochymusic.ui.theme.RoundedCornerShape
import kotlin.math.PI
import kotlin.math.sin

const val AssistantRoute = "assistant"

fun teachRoute(phrase: String) = "assistant/teach?phrase=" + android.net.Uri.encode(phrase)

/** The microphone beside the profile picture. Holding it opens the assistant's settings. */
@Composable
fun AssistantMicButton(tint: Color, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    IconButton(onClick = { AssistantSession.listen(context) }, modifier = modifier) {
        Icon(painterResource(R.drawable.mic), stringResource(R.string.asst_title), tint = tint, modifier = Modifier.size(24.dp))
    }
}

private class SheetInk(val back: Color, val ink: Color, val soft: Color, val card: Color, val pill: Color)

private val LightSheet = SheetInk(Color(0xFFF3F3F5), Color(0xFF17191F), Color(0x8A17191F), Color.White, Color(0x1417191F))
private val DarkSheet = SheetInk(Color(0xFF17191F), Color(0xFFF3F3F5), Color(0x8AF3F3F5), Color(0xFF24272F), Color(0x1FFFFFFF))

/** Lives above everything: shows the conversation, and keeps the assistant joined to the app while it's open. */
@Composable
fun AssistantHostSheet(
    connection: PlayerConnection?,
    navController: NavController,
    isFirma: Boolean,
    dark: Boolean,
    blocked: Boolean,
    expandPlayer: (Boolean) -> Unit,
) {
    val context = LocalContext.current
    val expand by rememberUpdatedState(expandPlayer)
    SideEffect {
        AssistantHost.expandPlayer = { expand(it) }
        AssistantHost.navigate = { route, tab ->
            navController.navigate(route) {
                launchSingleTop = true
                if (tab) {
                    popUpTo(Screens.Home.route) { saveState = true }
                    restoreState = true
                }
            }
        }
    }
    LaunchedEffect(Unit) {
        AssistantStore.load(context)
        VoicePacks.look(context)
    }
    val pending by AssistantHost.pendingRoute.collectAsState()
    LaunchedEffect(pending, blocked) {
        val route = pending ?: return@LaunchedEffect
        if (blocked) return@LaunchedEffect
        AssistantHost.pendingRoute.value = null
        expand(false)
        navController.navigate(route) { launchSingleTop = true }
    }
    HandsFreeKeeper(connection)

    val stage by AssistantSession.stage.collectAsState()
    val open = stage !is Stage.Idle && !blocked
    BackHandler(enabled = open) { AssistantSession.close() }
    // the last thing shown stays while the sheet leaves
    val shown = remember { arrayOf<Stage>(Stage.Idle) }
    if (stage !is Stage.Idle) shown[0] = stage
    val ink = if (isFirma != dark) DarkSheet else LightSheet

    Box(Modifier.fillMaxSize()) {
        AnimatedVisibility(open, enter = fadeIn(tween(180)), exit = fadeOut(tween(160))) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.5f)).pointerInput(Unit) { detectTapGestures { AssistantSession.close() } })
        }
        AnimatedVisibility(
            open,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = slideInVertically(spring(0.82f, Spring.StiffnessMediumLow)) { it / 2 } + fadeIn(tween(160)) + scaleIn(spring(0.85f, Spring.StiffnessMediumLow), 0.94f),
            exit = slideOutVertically(tween(180)) { it / 3 } + fadeOut(tween(150)),
        ) {
            Column(
                Modifier
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(start = if (isFirma) 12.dp else 16.dp, end = if (isFirma) 12.dp else 16.dp, bottom = if (isFirma) 88.dp else 16.dp)
                    .widthIn(max = 520.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(32.dp))
                    .background(ink.back)
                    .pointerInput(Unit) { detectTapGestures { } }
                    .animateContentSize(spring(0.9f, Spring.StiffnessMediumLow))
                    .padding(start = 20.dp, end = 20.dp, top = 22.dp, bottom = 14.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite },
            ) {
                SheetBody(if (stage is Stage.Idle) shown[0] else stage, ink, isFirma, navController)
            }
        }
    }
}

/** hands-free starts by itself when music plays, the only moment android lets it: with the app in sight */
@Composable
private fun HandsFreeKeeper(connection: PlayerConnection?) {
    val context = LocalContext.current
    val state by AssistantStore.state.collectAsState()
    if (!state.handsFree || connection == null) return
    val playing by connection.isEffectivelyPlaying.collectAsState()
    val visible by AssistantHost.visible.collectAsState()
    val packs by VoicePacks.states.collectAsState()
    LaunchedEffect(playing, visible, packs) {
        if (playing && visible && VoicePacks.current(context) != null) HandsFreeService.start(context)
    }
}

@Composable
private fun SheetBody(stage: Stage, ink: SheetInk, isFirma: Boolean, navController: NavController) {
    val context = LocalContext.current
    val state by AssistantStore.state.collectAsState()
    val said = when (stage) {
        is Stage.Listening -> stage.heard
        is Stage.Working -> stage.heard
        is Stage.Answer -> stage.heard
        else -> ""
    }
    val weight = if (isFirma) FontWeight.Medium else FontWeight.SemiBold
    when (stage) {
        Stage.ChooseEar -> {
            Heading(stringResource(R.string.asst_ear_title), ink, weight)
            EarChoices(ink) { AssistantSession.listen(context) }
            return
        }
        Stage.NeedsMicrophone -> {
            val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { given ->
                if (given) AssistantSession.listen(context) else AssistantSession.close()
            }
            Heading(stringResource(R.string.asst_mic_permission), ink, weight)
            Text(stringResource(R.string.asst_mic_permission_desc), color = ink.soft, fontSize = 15.sp, modifier = Modifier.padding(top = 6.dp, bottom = 18.dp))
            Pill(stringResource(R.string.asst_allow), ink, strong = true, modifier = Modifier.fillMaxWidth()) { ask.launch(Manifest.permission.RECORD_AUDIO) }
            return
        }
        else -> Unit
    }
    Text(
        text = buildAnnotatedString {
            withStyle(SpanStyle(color = ink.soft)) { append(state.name); append(", ") }
            append(said.ifBlank { if (stage is Stage.Listening) stringResource(R.string.asst_listening) else "…" })
        },
        color = ink.ink,
        fontSize = 27.sp,
        lineHeight = 33.sp,
        fontWeight = weight,
        maxLines = 3,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(bottom = 16.dp),
    )
    if (stage is Stage.Answer) {
        ReplyBody(stage, ink, navController)
        Spacer(Modifier.height(10.dp))
    }
    val moving = stage is Stage.Listening || stage is Stage.Working
    Box(
        Modifier.fillMaxWidth().height(if (moving) 56.dp else 40.dp).clip(RoundedCornerShape(20.dp))
            .clickable(enabled = !moving, onClickLabel = stringResource(R.string.asst_repeat)) { AssistantSession.listen(context) },
        contentAlignment = Alignment.Center,
    ) {
        Waves(moving, stage is Stage.Listening, MaterialTheme.colorScheme.primary)
        if (!moving) {
            Box(Modifier.size(40.dp).clip(CircleShape).background(ink.back), contentAlignment = Alignment.Center) {
                Icon(painterResource(R.drawable.mic), stringResource(R.string.asst_repeat), tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
            }
        }
    }
}

@Composable
private fun Heading(text: String, ink: SheetInk, weight: FontWeight) =
    Text(text, color = ink.ink, fontSize = 27.sp, lineHeight = 33.sp, fontWeight = weight, modifier = Modifier.padding(bottom = 6.dp))

@Composable
private fun EarChoices(ink: SheetInk, onChosen: () -> Unit) {
    val context = LocalContext.current
    fun choose(inside: Boolean) {
        AssistantStore.change(context) { it.copy(earChosen = true, onlyPhone = inside) }
        onChosen()
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 10.dp, bottom = 8.dp)) {
        Card(ink, null, R.drawable.mic, stringResource(R.string.asst_ear_phone), stringResource(R.string.asst_ear_phone_desc), lines = 4, onClick = { choose(false) })
        Card(ink, null, R.drawable.security, stringResource(R.string.asst_ear_inside), stringResource(R.string.asst_ear_inside_desc), lines = 4, onClick = { choose(true) })
    }
}

@Composable
private fun ReplyBody(stage: Stage.Answer, ink: SheetInk, navController: NavController) {
    val context = LocalContext.current
    when (val reply = stage.reply) {
        is Reply.Done -> Card(ink, reply.cover, reply.icon, reply.title, reply.subtitle) {
            if (reply.undo != null) {
                Pill(stringResource(R.string.undo), ink, small = true) { AssistantSession.undoNow(context) }
            } else if (reply.cover != null) {
                Icon(painterResource(R.drawable.check), null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
            }
        }
        is Reply.Choices -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            reply.items.forEach { choice ->
                Card(ink, choice.cover, choice.icon, choice.title, choice.subtitle, onClick = { AssistantSession.tap(context, choice.run) }) {
                    if (choice.cover != null) Icon(painterResource(R.drawable.play), null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
                }
            }
        }
        is Reply.Confirm -> {
            Card(ink, null, reply.icon, reply.title, reply.subtitle)
            Buttons {
                Pill(stringResource(R.string.asst_cancel), ink, modifier = Modifier.weight(1f)) { AssistantSession.close() }
                Pill(reply.yes, ink, danger = true, modifier = Modifier.weight(1f)) { AssistantSession.tap(context, reply.run) }
            }
        }
        is Reply.Failed -> {
            Card(ink, null, R.drawable.info, reply.title, reply.subtitle, lines = 3)
            val run = reply.run
            if (reply.action != null && run != null) Buttons { Pill(reply.action, ink, strong = true, modifier = Modifier.weight(1f)) { run() } }
        }
        Reply.NotUnderstood -> {
            Card(ink, null, R.drawable.mic, stringResource(R.string.asst_dont_know), stringResource(R.string.asst_dont_know_hint), lines = 3)
            Buttons {
                Pill(stringResource(R.string.asst_repeat), ink, modifier = Modifier.weight(1f)) { AssistantSession.listen(context) }
                Pill(stringResource(R.string.asst_teach), ink, strong = true, modifier = Modifier.weight(1f)) {
                    AssistantSession.close()
                    AssistantHost.expandPlayer?.invoke(false)
                    navController.navigate(teachRoute(stage.heard))
                }
            }
        }
        Reply.Quiet -> Unit
    }
}

@Composable
private fun Buttons(content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) =
    Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), content = content)

@Composable
private fun Card(
    ink: SheetInk,
    cover: String?,
    @DrawableRes icon: Int,
    title: String,
    subtitle: String?,
    lines: Int = 2,
    onClick: (() -> Unit)? = null,
    trailing: @Composable () -> Unit = {},
) {
    val accent = MaterialTheme.colorScheme.primary
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(ink.card)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.size(50.dp).clip(RoundedCornerShape(12.dp)).background(accent), contentAlignment = Alignment.Center) {
            Icon(painterResource(icon), null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(24.dp))
            if (cover != null) AsyncImage(cover, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
        Column(Modifier.weight(1f)) {
            Text(title, color = ink.ink, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (!subtitle.isNullOrBlank()) Text(subtitle, color = ink.soft, fontSize = 14.sp, lineHeight = 19.sp, maxLines = lines, overflow = TextOverflow.Ellipsis)
        }
        trailing()
    }
}

@Composable
private fun Pill(text: String, ink: SheetInk, modifier: Modifier = Modifier, strong: Boolean = false, danger: Boolean = false, small: Boolean = false, onClick: () -> Unit) {
    val back = when { danger -> Color(0xFFD93A3A); strong -> MaterialTheme.colorScheme.primary; else -> ink.pill }
    val fore = when { danger -> Color.White; strong -> MaterialTheme.colorScheme.onPrimary; else -> ink.ink }
    Box(
        modifier.heightIn(min = if (small) 40.dp else 48.dp).clip(RoundedCornerShape(50)).background(back).clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = fore, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
}

/** Three lines that swell with the voice; still, they're one flat line and nothing is redrawn. */
@Composable
private fun Waves(moving: Boolean, listening: Boolean, color: Color) {
    val level by AssistantSession.level.collectAsState()
    val now by rememberUpdatedState(level)
    var phase by remember { mutableFloatStateOf(0f) }
    var swell by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(moving, listening) {
        if (!moving) { swell = 0f; return@LaunchedEffect }
        var last = withFrameNanos { it }
        while (true) {
            val time = withFrameNanos { it }
            val step = ((time - last) / 1e9f).coerceAtMost(0.05f)
            last = time
            phase += step * if (listening) 5.5f else 9f
            val target = if (listening) 0.12f + now * 0.88f else 0.22f
            swell += (target - swell) * (step * 10f).coerceAtMost(1f)
        }
    }
    val path = remember { Path() }
    Canvas(Modifier.fillMaxSize()) {
        val middle = size.height / 2
        val steps = 48
        for (line in 0 until if (moving) 3 else 1) {
            path.rewind()
            for (i in 0..steps) {
                val x = i / steps.toFloat()
                // quiet at the ends, full in the middle
                val shape = sin(x * PI.toFloat()).let { it * it }
                val y = middle + sin(x * (9f + line * 3f) + phase * (1f + line * 0.25f) + line * 2f) * shape * swell * middle * (0.95f - line * 0.22f)
                if (i == 0) path.moveTo(0f, y) else path.lineTo(x * size.width, y)
            }
            drawPath(path, color.copy(alpha = if (moving) 1f - line * 0.32f else 0.35f), style = Stroke(3.dp.toPx(), cap = StrokeCap.Round))
        }
    }
}

/** the drawing on the settings card: its voice, still */
@Composable
fun AssistantCardArtwork() {
    val accent = MaterialTheme.colorScheme.primary
    Canvas(Modifier.fillMaxSize()) {
        val bars = 7
        for (i in 0 until bars) {
            val x = size.width * (0.62f + i * 0.055f)
            val tall = size.height * (0.16f + 0.5f * sin((i + 1) / (bars + 1f) * PI.toFloat()))
            drawLine(
                accent.copy(alpha = 0.35f + 0.09f * i),
                androidx.compose.ui.geometry.Offset(x, size.height * 0.55f - tall / 2),
                androidx.compose.ui.geometry.Offset(x, size.height * 0.55f + tall / 2),
                7.dp.toPx(), StrokeCap.Round,
            )
        }
    }
}
