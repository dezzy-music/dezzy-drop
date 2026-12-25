// DjParts.kt: the pieces every DJ page shares: backdrop, girl stage, buttons, dictation, the words lighting up and the request sheet

package com.mochyy.mochymusic.ui.screens.dj

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.LocalPlayerAwareWindowInsets
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.dj.DjError
import com.mochyy.mochymusic.dj.DjSession
import com.mochyy.mochymusic.playback.PlayerConnection
import com.mochyy.mochymusic.ui.component.PopupSheetHandle
import com.mochyy.mochymusic.ui.component.PopupSheetState
import com.mochyy.mochymusic.ui.component.SheetHeader
import com.mochyy.mochymusic.ui.component.SheetHeaderGap
import com.mochyy.mochymusic.ui.component.SheetTextField
import com.mochyy.mochymusic.ui.screens.audiolab.LabChip
import com.mochyy.mochymusic.ui.screens.audiolab.LabChips
import com.mochyy.mochymusic.ui.theme.InterFontFamily
import com.mochyy.mochymusic.ui.utils.resize
import com.mochyy.mochymusic.ui.utils.stableStatusBars
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

internal val SideMargin = 24.dp

/* ---------------- backdrops ---------------- */

/** a glow of [glow] fading to [deep] and then black; the colours are read while drawing so a mood change never recomposes */
internal fun Modifier.djGlow(glow: () -> Color, deep: () -> Color, toBlack: Boolean = true): Modifier = drawBehind {
    drawRect(
        Brush.radialGradient(
            0f to glow(),
            0.42f to deep(),
            0.74f to Color.Black,
            1f to Color.Black,
            center = Offset(size.width / 2f, size.height * 0.22f),
            radius = hypot(size.width / 2f, size.height * 0.78f),
        ),
    )
    if (toBlack) drawRect(Brush.verticalGradient(0.15f to Color.Transparent, 0.5f to Color.Black))
}

/** The bottom [part] of the content melts into whatever is behind. Its own layer, so a moving girl never redraws the page. */
internal fun Modifier.fadeBottom(part: Float): Modifier = graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        drawRect(Brush.verticalGradient(1f - part to Color.Black, 1f to Color.Transparent), blendMode = BlendMode.DstIn)
    }

/** the first [part] of the width melts away */
internal fun Modifier.fadeStart(part: Float): Modifier = graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        drawRect(Brush.horizontalGradient(0f to Color.Transparent, part to Color.Black), blendMode = BlendMode.DstIn)
    }

/** the big graffiti name, painted in [tint] */
@Composable
internal fun DjGraffiti(tint: () -> Color, alpha: Float, modifier: Modifier = Modifier) {
    val painter = painterResource(R.drawable.dezzy_graffiti)
    Spacer(
        modifier.drawBehind {
            val intrinsic = painter.intrinsicSize
            val ratio = if (intrinsic.isSpecified && intrinsic.width > 0f) intrinsic.height / intrinsic.width else 0.55f
            val w = size.width * 0.98f
            translate(left = (size.width - w) / 2f, top = 0f) {
                with(painter) { draw(Size(w, w * ratio), alpha, ColorFilter.tint(tint())) }
            }
        },
    )
}

/** the small cover scaled up behind a dark wash: one tiny image request, no blur pass on the phone */
@Composable
internal fun DjBackdrop(url: String?, colorFilter: ColorFilter? = null) {
    val context = LocalContext.current
    val request = remember(url, context) {
        coil3.request.ImageRequest.Builder(context).data(url?.resize(64, 64)).size(64, 64).build()
    }
    Box(Modifier.fillMaxSize()) {
        if (url != null) {
            AsyncImage(
                model = request,
                contentDescription = null,
                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                colorFilter = colorFilter,
                modifier = Modifier.fillMaxSize(),
            )
        }
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.45f), 0.5f to Color.Black.copy(alpha = 0.92f), 1f to Color.Black),
            ),
        )
    }
}

/**
 * Her, cropped by a box of the height you give it, with the bottom fading into the page.
 * [bodyShown] is how much of her height must show before the fade, [girlWidthOverride] makes her bigger than that and crops her;
 * [behind] draws under her (the voice ring).
 */
@Composable
internal fun DjGirlStage(
    pose: DjPose,
    mouthLevel: () -> Float,
    modifier: Modifier = Modifier,
    bodyShown: Float = 0.8f,
    topPad: Dp = 0.dp,
    fade: Float = 0.45f,
    girlWidthOverride: Dp? = null,
    behind: @Composable BoxScope.(girlWidth: Dp) -> Unit = {},
) {
    BoxWithConstraints(modifier.fillMaxWidth().clipToBounds().fadeBottom(fade)) {
        val fitted = minOf(maxWidth * 1.1f, (maxHeight - topPad) * GirlRatio / bodyShown)
        val girlWidth = girlWidthOverride?.let { minOf(it, maxWidth * 1.1f) } ?: fitted
        Box(Modifier.align(Alignment.TopCenter).padding(top = topPad).wrapContentHeight(Alignment.Top, unbounded = true).width(girlWidth)) {
            behind(girlWidth)
            DjGirl(pose, mouthLevel, Modifier.fillMaxWidth())
        }
    }
}

/** rays around her head that jump with the voice; still when motion is off */
@Composable
internal fun BoxScope.DjVoiceRing(level: () -> Float) {
    val art = LocalDjArt.current
    val smoothed = remember { floatArrayOf(0f) }
    Spacer(
        Modifier.fillMaxWidth().aspectRatio(GirlRatio).drawBehind {
            val a = art ?: return@drawBehind
            val t = a.clock.floatValue
            val live = a.animate.value
            smoothed[0] += ((if (live) level() else 0f) - smoothed[0]) * 0.4f
            val centre = Offset(size.width / 2f, size.height * 0.33f)
            val inner = size.width * 0.40f
            val stroke = 3.dp.toPx()
            for (i in 0 until 60) {
                val angle = i * 6f * (PI / 180f).toFloat()
                val wobble = 0.5f + 0.5f * sin(i * 1.7f + t * 9f)
                val length = 8.dp.toPx() + 34.dp.toPx() * smoothed[0] * wobble
                val dx = sin(angle)
                val dy = -cos(angle)
                drawLine(
                    DjTints.RingAccent.copy(alpha = 0.9f),
                    centre + Offset(dx * inner, dy * inner),
                    centre + Offset(dx * (inner + length), dy * (inner + length)),
                    strokeWidth = stroke,
                    cap = StrokeCap.Round,
                )
            }
        },
    )
}

/* ---------------- layout ---------------- */

/** the page's scrolling column: status bar on top, the player-aware bottom inset and the keyboard underneath */
@Composable
internal fun DjColumn(
    modifier: Modifier = Modifier,
    horizontal: Dp = SideMargin,
    content: @Composable ColumnScope.() -> Unit,
) {
    val top = WindowInsets.stableStatusBars.asPaddingValues().calculateTopPadding()
    val bottom = com.mochyy.mochymusic.ui.component.barsBottomPadding()
    Column(
        modifier = modifier
            .fillMaxSize()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(start = horizontal, end = horizontal, top = top, bottom = bottom + 24.dp),
        content = content,
    )
}

@Composable
internal fun DjTopBar(
    onBack: () -> Unit,
    onSettings: (() -> Unit)?,
    modifier: Modifier = Modifier,
    @DrawableRes backIcon: Int = R.drawable.arrow_back,
    backDescription: String = stringResource(R.string.lab_back),
) {
    Row(modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        DjIconButton(backIcon, backDescription, onBack, container = DjTints.Glass)
        Spacer(Modifier.weight(1f))
        if (onSettings != null) DjIconButton(R.drawable.settings, stringResource(R.string.dj_settings_cd), onSettings, container = DjTints.Glass)
    }
}

/* ---------------- buttons ---------------- */

@Composable
internal fun DjIconButton(
    @DrawableRes icon: Int,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = Color.White,
    size: Dp = 48.dp,
    container: Color = Color.Transparent,
) {
    Box(
        modifier = modifier.size(size).clip(CircleShape).background(container).clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(icon), contentDescription = description, tint = tint, modifier = Modifier.size(24.dp))
    }
}

/** previous, play or pause, next through the player */
@Composable
internal fun DjTransport(
    pc: PlayerConnection,
    isPlaying: Boolean,
    playColor: Color,
    modifier: Modifier = Modifier,
    bigPlay: Boolean = true,
    showSkips: Boolean = true,
) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
        if (showSkips) DjIconButton(R.drawable.skip_previous, stringResource(R.string.previous), pc::seekToPrevious, size = 56.dp)
        DjIconButton(
            if (isPlaying) R.drawable.pause else R.drawable.play,
            stringResource(if (isPlaying) R.string.pause else R.string.play),
            pc::togglePlayPause,
            tint = Color(0xFF1B0A10),
            size = if (bigPlay) 76.dp else 56.dp,
            container = playColor,
        )
        if (showSkips) DjIconButton(R.drawable.skip_next, stringResource(R.string.next), pc::seekToNext, size = 56.dp)
    }
}

/** the white main button, or a glass one with [primary] off */
@Composable
internal fun DjPill(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, primary: Boolean = true) {
    Box(
        modifier = modifier
            .heightIn(min = 56.dp)
            .clip(RoundedCornerShape(percent = 50))
            .background(if (primary) Color.White else DjTints.Glass)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 22.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            fontFamily = InterFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 16.sp,
            color = if (primary) Color.Black else Color.White,
        )
    }
}

@Composable
internal fun DjSendButton(enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .size(56.dp)
            .clip(CircleShape)
            .background(if (enabled) Color.White else Color.White.copy(alpha = 0.35f))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(R.drawable.arrow_upward), stringResource(R.string.dj_send), tint = Color.Black, modifier = Modifier.size(24.dp))
    }
}

/**
 * Asks the phone's speech recogniser (no microphone permission is needed, the other app listens).
 * If nothing on the phone can do it the button goes away.
 */
@Composable
internal fun DjMicButton(white: Boolean, onText: (String) -> Unit) {
    val context = LocalContext.current
    var unavailable by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull()?.takeIf { it.isNotBlank() }?.let(onText)
        }
    }
    if (unavailable) return
    DjIconButton(
        R.drawable.mic,
        stringResource(R.string.dj_mic),
        onClick = {
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            try {
                launcher.launch(intent)
            } catch (e: ActivityNotFoundException) {
                unavailable = true
                Toast.makeText(context, R.string.dj_mic_unavailable, Toast.LENGTH_SHORT).show()
            }
        },
        tint = if (white) Color.Black else Color.White,
        size = 56.dp,
        container = if (white) Color.White else DjTints.Glass,
    )
}

/** the pill that opens the request sheet; its mic sends what it hears straight away */
@Composable
internal fun DjAskBar(onOpen: () -> Unit, onVoice: (String) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .weight(1f)
                .heightIn(min = 56.dp)
                .clip(RoundedCornerShape(28.dp))
                .background(DjTints.Glass)
                .clickable(role = Role.Button, onClick = onOpen)
                .padding(horizontal = 20.dp, vertical = 12.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            Text(stringResource(R.string.dj_ask_hint), fontFamily = InterFontFamily, fontSize = 15.sp, color = DjTints.Soft)
        }
        DjMicButton(white = true, onText = onVoice)
    }
}

@Composable
internal fun DjErrorLine(error: DjError, modifier: Modifier = Modifier) {
    Text(
        stringResource(
            when (error) {
                DjError.NO_RESULTS -> R.string.dj_err_no_results
                DjError.OFFLINE_NO_SONGS -> R.string.dj_err_offline
                DjError.FAILED -> R.string.dj_err_failed
            },
        ),
        fontFamily = InterFontFamily,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        color = DjTints.Soft,
        modifier = modifier.padding(top = 4.dp),
    )
}

@Composable
internal fun DjCover(url: String?, size: Dp, modifier: Modifier = Modifier) {
    val px = with(LocalDensity.current) { size.roundToPx() }
    AsyncImage(
        model = url?.resize(px, px),
        contentDescription = null,
        contentScale = androidx.compose.ui.layout.ContentScale.Crop,
        modifier = modifier.size(size).clip(RoundedCornerShape(12.dp)).background(DjTints.Card),
    )
}

/** big bold title type used for the headline of every page */
@Composable
internal fun DjTitle(text: String, modifier: Modifier = Modifier, size: Int = 34) {
    Text(
        text,
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.ExtraBold,
        fontSize = size.sp,
        lineHeight = (size * 1.08f).sp,
        letterSpacing = (-0.035).em,
        color = Color.White,
        modifier = modifier,
    )
}

/** the DJ's words in big type; the word being said and the ones before it are lit, from the voice position read ten times a second */
@Composable
internal fun DjScript(
    script: String,
    durationMs: Long,
    session: DjSession,
    modifier: Modifier = Modifier,
    fontSize: TextUnit = 32.sp,
    lineHeight: TextUnit = 37.sp,
    /** shows this many words at a time, the batch holding the word being said; the whole script by default */
    pageWords: Int = Int.MAX_VALUE,
    ink: Color = Color.White,
    faint: Color = DjTints.Faint,
) {
    val words = remember(script) { script.trim().split(Regex("\\s+")) }
    val ends = remember(words) {
        var sum = 0
        IntArray(words.size) { sum += words[it].length + 1; sum }
    }
    var lit by remember(script) { mutableIntStateOf(-1) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(script, durationMs) {
        if (durationMs <= 0L) {
            // a voice with no known length (the phone's own) just shows it all
            lit = words.size - 1
            return@LaunchedEffect
        }
        // only while the page is on screen
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                val share = (session.voicePositionMs().toFloat() / durationMs).coerceIn(0f, 1f)
                val reach = share * ends.last()
                var spoken = 0
                while (spoken < ends.size && ends[spoken] <= reach) spoken++
                // only a change of word writes the state, so nothing recomposes in between
                lit = minOf(spoken, words.size - 1)
                delay(100)
            }
        }
    }
    val from = (lit.coerceAtLeast(0) / pageWords) * pageWords
    val text = remember(words, lit, from, ink, faint) {
        buildAnnotatedString {
            val to = if (pageWords == Int.MAX_VALUE) words.size else minOf(words.size, from + pageWords)
            for (i in from until to) {
                withStyle(SpanStyle(color = if (i <= lit) ink else faint)) { append(words[i]) }
                if (i < to - 1) append(" ")
            }
        }
    }
    Text(
        text,
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.ExtraBold,
        fontSize = fontSize,
        lineHeight = lineHeight,
        letterSpacing = (-0.035).em,
        modifier = modifier.semantics { contentDescription = script },
    )
}

/* ---------------- request sheet ---------------- */

internal fun PopupSheetState.showDjRequestSheet(art: DjArt?, onSend: (String) -> Unit) {
    var sheet: PopupSheetHandle? = null
    sheet = showWithHandle(surface = DjTints.Sheet) {
        // the sheet is drawn away from the page, so the girl's pictures are handed over to it
        CompositionLocalProvider(LocalDjArt provides art) {
            DjRequestSheet(onSend = { text ->
                onSend(text)
                sheet?.dismiss()
            })
        }
    }
}

@Composable
private fun DjRequestSheet(onSend: (String) -> Unit) {
    var text by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val suggestions = listOf(
        LabChip("slower", stringResource(R.string.dj_sug_slower)),
        LabChip("artist", stringResource(R.string.dj_sug_other_artist)),
        LabChip("surprise", stringResource(R.string.dj_sug_surprise)),
    )
    val keyboardOpen = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    val roomForHer = !keyboardOpen && LocalConfiguration.current.screenHeightDp >= 640
    LaunchedEffect(Unit) {
        runCatching { focus.requestFocus() }
        keyboard?.show()
    }
    Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 12.dp)) {
        if (roomForHer) {
            DjGirlStage(
                pose = DjPose.IDLE,
                mouthLevel = { 0f },
                modifier = Modifier.height(150.dp),
                fade = 0.3f,
                girlWidthOverride = 300.dp,
            )
        }
        SheetHeader(icon = R.drawable.sparks, title = stringResource(R.string.dj_request_title), subtitle = null)
        Spacer(Modifier.height(SheetHeaderGap))
        SheetTextField(
            value = text,
            onValueChange = { text = it },
            placeholder = stringResource(R.string.dj_request_hint),
            singleLine = false,
            maxLines = 5,
            modifier = Modifier.focusRequester(focus),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        )
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
            DjMicButton(white = false) { text = (text + " " + it).trim() }
            Spacer(Modifier.width(8.dp))
            DjSendButton(enabled = text.isNotBlank()) {
                keyboard?.hide()
                onSend(text.trim())
            }
        }
        Spacer(Modifier.height(6.dp))
        LabChips(
            chips = suggestions,
            selectedKey = null,
            onSelect = { key -> text = suggestions.first { it.key == key }.label },
        )
    }
}
