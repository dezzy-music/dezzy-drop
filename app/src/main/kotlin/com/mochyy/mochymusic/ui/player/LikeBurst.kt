// LikeBurst.kt

package com.mochyy.mochymusic.ui.player

import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.utils.LikeSignal
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sign
import kotlin.math.sin
import kotlin.random.Random

/** Which like button a player heart flies home to: the one on the page that's showing. */
enum class LikeSlot { PLAYER, LYRICS, QUEUE }

/** Shape drawn by the burst animation: red heart for music, blue thumb-up for videos (Flow). */
enum class LikeBurstShape { HEART, THUMB }

/** Global like-burst state for the current window (activity, dialog, or lock screen). */
val LocalLikeBurst = staticCompositionLocalOf<LikeBurstState?> { null }

private object AlwaysOnMotionScale : MotionDurationScale {
    override val scaleFactor: Float = 1f
}

private val LikeRed = Color(0xFFFF2D55)
private val LikePink = Color(0xFFFF8FAB)
private val LikeBlue = Color(0xFF3EA6FF)
private val LikeBlueSoft = Color(0xFF9CC8FF)

/** The glyph at the centre, at rest. Drawn larger and scaled down, so the thump stays crisp. */
private val HeartWidth = 104.dp
private const val HeartAspect = 76f / 88f // the ic_untitled_heart viewport
private const val ThumbAspect = 1f
private const val HeartDrawOversize = 1.4f

/** The glyph inside a like button, which the burst leaves from and shrinks back into. */
private val ButtonGlyphWidth = 18.dp

private val ParticleWidth = 14.dp
private const val ParticleCount = 8

private const val TravelMs = 460
private const val FloatMs = 640
private const val HomeMs = 540

/** Shoots a touch past the centre and settles back: the flight in. */
private val TravelEasing = CubicBezierEasing(0.3f, 1.22f, 0.5f, 1f)
private val PopEasing = CubicBezierEasing(0.34f, 1.56f, 0.64f, 1f)
/** Hangs back for a beat, then dives into the button. */
private val HomeEasing = CubicBezierEasing(0.5f, -0.18f, 0.7f, 1f)

/** Double taps in quick succession each get a burst, up to this many in the air at once. */
private const val MaxFlights = 4

private const val LabelHoldMs = 2_600L

// Drives the like animation: a heart (or thumb) leaves the tapped button or double-tapped spot,
// arcs up to the middle of the screen, thumps with a ring and particles, floats back to white,
// and dives home into the originating button (or fades out upward if the button left the screen).
@Stable
class LikeBurstState {
    internal class Flight(
        val id: Long,
        val origin: Offset,
        val fromButton: Boolean,
        val seed: Int,
        val shape: LikeBurstShape,
        val targetKey: Any?,
    )

    internal val flights = mutableStateListOf<Flight>()
    private var nextId = 0L

    /** Each like button's bounds in window coordinates. Written on layout, read while drawing. */
    internal val buttonBounds = HashMap<Any, Rect>()

    /** Currently active (attached) non-slot target keys so disposed buttons fade upward. */
    internal val activeKeys = HashSet<Any>()

    /** The player page showing, so a player heart heads for the button the user can see. */
    var slotProvider: () -> LikeSlot = { LikeSlot.PLAYER }

    /** Which button receives the current landing bounce. */
    internal var landingKey by mutableStateOf<Any?>(null)

    /** The like button's scale: 1 at rest, kicked when a heart/thumb lands. */
    internal val landing = Animatable(1f)

    /** The play or pause icon that pulses where a double tap paused or resumed the song; every new one restarts it. */
    internal var pulseId by mutableIntStateOf(0)
    internal var pulseCenter: Offset = Offset.Zero
    internal var pulsePlaying: Boolean = false

    /** Shows the pulse at the last touch, [nowPlaying] says whether the song has just started or has just stopped. */
    internal fun pulsePlayPause(nowPlaying: Boolean) {
        pulseCenter = lastTouch ?: Offset(windowSize.width / 2f, windowSize.height / 2f)
        pulsePlaying = nowPlaying
        pulseId++
    }

    /** Where the last finger went down, in window coordinates: a heart with no button to leave from starts there. */
    internal var lastTouch: Offset? = null

    /** The window's size, kept by the overlay. */
    internal var windowSize: Size = Size.Zero
    internal var rootOffset: Offset = Offset.Zero

    /** A like whose animation has already started and whose [LikeSignal] is still to come, and when it started. */
    private var awaiting = false
    private var lastLaunchMs = -10_000L

    private fun originFor(targetKey: Any?): Offset =
        buttonBounds[targetKey]?.takeIf { !it.isEmpty }?.center
            ?: lastTouch
            ?: Offset(windowSize.width / 2f, windowSize.height * 0.8f)

    internal fun originOf(targetKey: Any): Offset = originFor(targetKey)

    /** Something was liked: shows the animation unless the button already did. */
    internal fun onLikeSignal() {
        val since = SystemClock.uptimeMillis() - lastLaunchMs
        val shown = since < 900L || (awaiting && since < 8_000L)
        awaiting = false
        if (shown) return
        launch(originFor(null), fromButton = true, shape = LikeBurstShape.HEART, targetKey = Any())
        likeCount++
    }

    /** Counts likes (not unlikes), for the "added" label above the title. */
    var likeCount by mutableIntStateOf(0)
        private set

    internal fun resolveTargetKey(targetKey: Any?): Any? = when {
        targetKey == null || targetKey is LikeSlot -> slotProvider()
        targetKey in activeKeys -> targetKey
        else -> null
    }

    internal fun homeTarget(targetKey: Any?): Offset? {
        val resolved = resolveTargetKey(targetKey) ?: return null
        return buttonBounds[resolved]?.takeIf { !it.isEmpty }?.center
    }

    /** Marks a non-slot button key as attached; returns bounds map cleanup on dispose. */
    internal fun registerTarget(targetKey: Any) {
        activeKeys.add(targetKey)
    }

    internal fun unregisterTarget(targetKey: Any) {
        activeKeys.remove(targetKey)
        buttonBounds.remove(targetKey)
    }

    /** A player slot like button tapped. Liking sends a heart up out of the button; unliking is quiet. */
    fun likeFromButton(slot: LikeSlot, liked: Boolean, toggleLike: () -> Unit) {
        likeFromButton(targetKey = slot, liked = liked, shape = LikeBurstShape.HEART, toggleLike = toggleLike)
    }

    /** Any like button tapped. Liking launches a heart/thumb from the button; unliking is quiet. */
    fun likeFromButton(
        targetKey: Any,
        liked: Boolean,
        shape: LikeBurstShape = LikeBurstShape.HEART,
        toggleLike: () -> Unit,
    ) {
        if (!liked) {
            // a button that hasn't been measured (or is hidden) still gets its heart, from the finger
            launch(originFor(targetKey), fromButton = true, shape = shape, targetKey = targetKey)
            awaiting = true
            likeCount++
        }
        toggleLike()
    }

    /** Fires a single burst from [targetKey] without calling a toggle (useful for multi-select). */
    fun likeOnly(targetKey: Any, shape: LikeBurstShape = LikeBurstShape.HEART) {
        launch(originFor(targetKey), fromButton = true, shape = shape, targetKey = targetKey)
        awaiting = true
        likeCount++
    }

    /** Fires a burst from an explicit window position (e.g. when a button is about to unmount). */
    fun likeFromPosition(
        windowPosition: Offset,
        shape: LikeBurstShape = LikeBurstShape.HEART,
        targetKey: Any? = null,
    ) {
        launch(windowPosition, fromButton = true, shape = shape, targetKey = targetKey)
        awaiting = true
        likeCount++
    }

    /** Double tap on the cover is always a like and never an unlike; still animates if already liked. */
    fun likeFromDoubleTap(rootPosition: Offset, liked: Boolean, toggleLike: () -> Unit) {
        likeFromDoubleTap(
            windowPosition = rootPosition,
            liked = liked,
            shape = LikeBurstShape.HEART,
            targetKey = LikeSlot.PLAYER,
            toggleLike = toggleLike,
        )
    }

    /** Double tap on a cover or video reel using window coordinates. */
    fun likeFromDoubleTap(
        windowPosition: Offset,
        liked: Boolean,
        shape: LikeBurstShape,
        targetKey: Any?,
        toggleLike: () -> Unit,
    ) {
        launch(windowPosition, fromButton = false, shape = shape, targetKey = targetKey)
        if (!liked) {
            awaiting = true
            likeCount++
            toggleLike()
        }
    }

    fun clear() = flights.clear()

    private fun launch(
        origin: Offset,
        fromButton: Boolean,
        shape: LikeBurstShape,
        targetKey: Any?,
    ) {
        lastLaunchMs = SystemClock.uptimeMillis()
        if (flights.size >= MaxFlights) flights.removeAt(0)
        flights += Flight(nextId++, origin, fromButton, Random.nextInt(), shape, targetKey)
    }
}

/** Per-button handle that tracks its own window coordinates and cleans up when off-screen. */
@Stable
class LikeTargetHandle internal constructor(
    val key: Any,
    internal val state: LikeBurstState?,
) {
    val modifier: Modifier
        get() = Modifier.likeButtonTarget(state, key)

    fun like(
        liked: Boolean,
        toggleLike: () -> Unit,
    ) {
        like(liked = liked, shape = LikeBurstShape.HEART, toggleLike = toggleLike)
    }

    fun like(
        liked: Boolean,
        shape: LikeBurstShape,
        toggleLike: () -> Unit,
    ) {
        if (state != null) {
            state.likeFromButton(targetKey = key, liked = liked, shape = shape, toggleLike = toggleLike)
        } else {
            toggleLike()
        }
    }

    fun burstOnly(shape: LikeBurstShape = LikeBurstShape.HEART) {
        state?.likeOnly(targetKey = key, shape = shape)
    }

    fun burstFromHere(shape: LikeBurstShape = LikeBurstShape.HEART, fadeUp: Boolean = true) {
        val burst = state ?: return
        burst.likeFromPosition(burst.originOf(key), shape = shape, targetKey = if (fadeUp) null else key)
    }
}

@Composable
fun rememberLikeTarget(state: LikeBurstState? = LocalLikeBurst.current): LikeTargetHandle {
    val token = remember { Any() }
    DisposableEffect(state, token) {
        state?.registerTarget(token)
        onDispose { state?.unregisterTarget(token) }
    }
    return remember(state, token) { LikeTargetHandle(token, state) }
}

/** Marks a player slot like button as the home of its slot. */
fun Modifier.likeButtonTarget(state: LikeBurstState?, slot: LikeSlot): Modifier =
    if (state == null) {
        this
    } else {
        this
            .onGloballyPositioned { state.buttonBounds[slot] = it.boundsInWindow() }
            .graphicsLayer {
                val activeTarget = state.landingKey
                val matches = activeTarget == slot || (activeTarget == null && state.slotProvider() == slot)
                if (matches) {
                    val s = state.landing.value
                    scaleX = s
                    scaleY = s
                }
            }
    }

/** Marks any like button as the home of its unique target key. */
fun Modifier.likeButtonTarget(state: LikeBurstState?, targetKey: Any): Modifier =
    if (state == null) {
        this
    } else {
        this
            .onGloballyPositioned {
                state.activeKeys.add(targetKey)
                state.buttonBounds[targetKey] = it.boundsInWindow()
            }
            .graphicsLayer {
                if (state.landingKey == targetKey) {
                    val s = state.landing.value
                    scaleX = s
                    scaleY = s
                }
            }
    }

/** Convenience wrapper for separate windows (Dialogs, LockScreenActivity) that need their own burst layer. */
@Composable
fun LikeBurstHost(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val state = remember { LikeBurstState() }
    CompositionLocalProvider(LocalLikeBurst provides state) {
        Box(modifier = modifier.trackLikeTouch(state)) {
            content()
            LikeBurstOverlay(state = state)
        }
    }
}

/** Remembers where the finger went down, without taking the touch from anyone. Goes on the root of the window. */
fun Modifier.trackLikeTouch(state: LikeBurstState): Modifier = pointerInput(state) {
    awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            if (event.type == PointerEventType.Press) {
                event.changes.firstOrNull()?.let { state.lastTouch = it.position + state.rootOffset }
            }
        }
    }
}

/** The windows that can show the animation; the last one opened is on top and is the one that answers. */
private val likeWindows = ArrayList<LikeBurstState>()

/** Draws the hearts and thumbs in flight. Full window, above everything, and never takes a touch. */
@Composable
fun LikeBurstOverlay(state: LikeBurstState, modifier: Modifier = Modifier) {
    // The bounce outlives the flight that started it so it runs here and not in the flight.
    val scope = rememberCoroutineScope()
    var windowOffset by remember { mutableStateOf(Offset.Zero) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(state) {
        likeWindows += state
        onDispose { likeWindows -= state }
    }
    LaunchedEffect(state, lifecycle) {
        LikeSignal.likes.collect {
            // the button's own animation, if it has one, gets to start first
            delay(140)
            if (likeWindows.lastOrNull() === state && lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
                state.onLikeSignal()
            }
        }
    }
    val hasFlights = state.flights.isNotEmpty()
    val heart = if (hasFlights) painterResource(R.drawable.ic_untitled_heart) else null
    // A second painter for the burst: a vector painter caches one size and particles draw smaller.
    val heartParticle = if (hasFlights) painterResource(R.drawable.ic_untitled_heart) else null
    val thumb = if (hasFlights) rememberVectorPainter(Icons.Filled.ThumbUp) else null
    val thumbParticle = if (hasFlights) rememberVectorPainter(Icons.Filled.ThumbUp) else null

    Box(
        modifier = modifier
            .fillMaxSize()
            .onGloballyPositioned {
                windowOffset = it.positionInWindow()
                state.rootOffset = windowOffset
                state.windowSize = Size(it.size.width.toFloat(), it.size.height.toFloat())
            },
    ) {
        PausePulseLayer(state, windowOffset)
        if (!hasFlights || heart == null || heartParticle == null || thumb == null || thumbParticle == null) return@Box
        for (flight in state.flights) {
            key(flight.id) {
                val isThumb = flight.shape == LikeBurstShape.THUMB
                HeartFlight(
                    state = state,
                    flight = flight,
                    glyph = if (isThumb) thumb else heart,
                    particle = if (isThumb) thumbParticle else heartParticle,
                    windowOffset = { windowOffset },
                    bounceScope = scope,
                    onDone = { state.flights.remove(flight) },
                )
            }
        }
    }
}

private class Particle(
    val dx: Float,
    val dy: Float,
    val reach: Dp,
    val scale: Float,
    val spin: Float,
    val color: Color,
)

@Composable
private fun HeartFlight(
    state: LikeBurstState,
    flight: LikeBurstState.Flight,
    glyph: Painter,
    particle: Painter,
    windowOffset: () -> Offset,
    bounceScope: CoroutineScope,
    onDone: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val glyphScale = ButtonGlyphWidth / HeartWidth
    val isThumb = flight.shape == LikeBurstShape.THUMB
    val accentColor = if (isThumb) LikeBlue else LikeRed
    val softColor = if (isThumb) LikeBlueSoft else LikePink
    val aspect = if (isThumb) ThumbAspect else HeartAspect

    val travel = remember { Animatable(0f) }
    val scale = remember { Animatable(if (flight.fromButton) glyphScale else 0f) }
    val redness = remember { Animatable(0f) }
    val burst = remember { Animatable(0f) }
    val float = remember { Animatable(0f) }
    val home = remember { Animatable(0f) }

    val random = remember { Random(flight.seed) }
    // Curves one way or the other, so repeated likes don't trace the same path.
    val side = remember { if (random.nextBoolean()) 1f else -1f }
    val particles = remember(accentColor, softColor) {
        val palette = listOf(accentColor, softColor, Color.White)
        List(ParticleCount) { i ->
            val angle = i * 2f * PI.toFloat() / ParticleCount + (random.nextFloat() - 0.5f) * 0.5f
            Particle(
                dx = cos(angle),
                dy = sin(angle),
                reach = (44 + random.nextInt(36)).dp,
                scale = 0.6f + random.nextFloat() * 0.5f,
                spin = (random.nextFloat() - 0.5f) * 70f,
                color = palette[i % palette.size],
            )
        }
    }

    LaunchedEffect(Unit) {
        withContext(AlwaysOnMotionScale) {
            coroutineScope {
                if (!flight.fromButton) haptic.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)

                // In: pops to full size as it arcs up to the middle.
                val pop = launch { scale.animateTo(1f, tween(TravelMs, easing = PopEasing)) }
                travel.animateTo(1f, tween(TravelMs, easing = TravelEasing))
                pop.join()

                // The thump: accent colour, a beat bigger, a ring and a spray of little glyphs.
                haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                launch { redness.animateTo(1f, tween(110)) }
                launch { burst.animateTo(1f, tween(620, easing = LinearOutSlowInEasing)) }
                scale.animateTo(1.32f, tween(110, easing = LinearOutSlowInEasing))
                launch { scale.animateTo(1f, spring(dampingRatio = 0.3f, stiffness = 360f)) }

                // Float: bobs and wobbles while the accent drains back to white.
                launch {
                    delay(160)
                    redness.animateTo(0f, tween(520))
                }
                float.animateTo(1f, tween(FloatMs, easing = LinearEasing))

                // Home, into the button if it is still on screen; otherwise fade out upward.
                home.animateTo(1f, tween(HomeMs, easing = HomeEasing))
                val resolvedKey = state.resolveTargetKey(flight.targetKey)
                if (resolvedKey != null && state.buttonBounds.containsKey(resolvedKey)) {
                    haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
                    bounceScope.launch(AlwaysOnMotionScale) {
                        state.landingKey = resolvedKey
                        state.landing.snapTo(1f)
                        state.landing.animateTo(1.3f, tween(90, easing = LinearOutSlowInEasing))
                        state.landing.animateTo(1f, spring(dampingRatio = 0.35f, stiffness = 520f))
                    }
                }
            }
        }
        onDone()
    }

    Canvas(modifier = Modifier.fillMaxSize()) {
        val offset = windowOffset()
        val origin = flight.origin - offset
        val center = Offset(size.width / 2f, size.height * 0.44f)
        val glyphW = HeartWidth.toPx()

        // In: an arc up and over from the origin.
        val travelControl = Offset(
            (origin.x + center.x) / 2f + side * 48.dp.toPx(),
            min(origin.y, center.y) - 110.dp.toPx(),
        )
        val t = travel.value
        val inPos = quad(origin, travelControl, center, t)

        // Float: a slow rise with a bob and a sway.
        val f = float.value
        fun bobAt(f: Float) = Offset(
            sin(f * 2f * PI.toFloat() * 1.25f) * 7.dp.toPx() * side,
            -sin(f * 2f * PI.toFloat()) * 9.dp.toPx() - f * 16.dp.toPx(),
        )
        val floatPos = center + bobAt(f)
        val floatEnd = center + bobAt(1f)

        // Home: if the button is still on screen, dive down into it; else drift upward and fade out.
        val target = state.homeTarget(flight.targetKey)?.minus(offset)
        val h = home.value
        val pos = when {
            h != 0f && target != null -> {
                val homeControl = Offset(lerp(floatEnd.x, target.x, 0.25f), floatEnd.y - 90.dp.toPx())
                quad(floatEnd, homeControl, target, h)
            }
            h != 0f -> floatEnd + Offset(0f, -64.dp.toPx() * h)
            f > 0f -> floatPos
            else -> inPos
        }

        val wobble = sin(f * 2f * PI.toFloat() * 1.5f) * 8f
        val rotation = when {
            h != 0f && target != null -> lerp(wobble, 0f, h) + sin(h * PI.toFloat()) * 16f * sign(target.x - floatEnd.x)
            h != 0f -> lerp(wobble, 0f, h)
            f > 0f -> wobble
            else -> lerp(-22f * side, 0f, t.coerceIn(0f, 1f))
        }

        val homeShrink = if (target != null) lerp(1f, glyphScale, h * h) else lerp(1f, 0.72f, h)
        val s = scale.value * homeShrink
        // Jelly on the thump: wider than tall while it's over full size.
        val squash = (scale.value - 1f).coerceAtLeast(0f)
        val sx = s * (1f + squash * 0.28f)
        val sy = s * (1f - squash * 0.14f)
        val alpha = if (target != null) {
            1f - ((h - 0.84f) / 0.16f).coerceIn(0f, 1f)
        } else {
            1f - h.coerceIn(0f, 1f)
        }
        val accent = redness.value
        val color = lerp(Color.White, accentColor, accent)

        drawBurst(center, glyphW, accentColor, aspect, particles, particle, burst.value)

        if (alpha > 0f && s > 0f) {
            // A soft shadow so a white glyph reads over bright art, and an accent glow at the thump.
            drawCircle(
                brush = Brush.radialGradient(
                    listOf(Color.Black.copy(alpha = 0.22f * alpha), Color.Transparent),
                    center = pos + Offset(0f, 8.dp.toPx() * s),
                    radius = glyphW * 0.75f * s,
                ),
                radius = glyphW * 0.75f * s,
                center = pos + Offset(0f, 8.dp.toPx() * s),
            )
            if (accent > 0.01f) {
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(accentColor.copy(alpha = 0.45f * accent * alpha), Color.Transparent),
                        center = pos,
                        radius = glyphW * 0.95f * s,
                    ),
                    radius = glyphW * 0.95f * s,
                    center = pos,
                )
            }

            val drawW = glyphW * HeartDrawOversize
            val drawH = drawW * aspect
            withTransform({
                translate(pos.x, pos.y)
                rotate(rotation, pivot = Offset.Zero)
                scale(sx / HeartDrawOversize, sy / HeartDrawOversize, pivot = Offset.Zero)
            }) {
                translate(-drawW / 2f, -drawH / 2f) {
                    with(glyph) { draw(Size(drawW, drawH), alpha = alpha, colorFilter = ColorFilter.tint(color)) }
                }
            }
        }
    }
}

/** The ring and the spray of little hearts/thumbs thrown off at the thump. */
private fun DrawScope.drawBurst(
    center: Offset,
    glyphW: Float,
    accentColor: Color,
    aspect: Float,
    particles: List<Particle>,
    particle: Painter,
    progress: Float,
) {
    if (progress <= 0f || progress >= 1f) return
    val out = 1f - (1f - progress) * (1f - progress) * (1f - progress) // ease-out cubic
    val fade = 1f - progress

    drawCircle(
        color = lerp(accentColor, Color.White, progress * 0.6f).copy(alpha = 0.7f * fade),
        radius = glyphW * 0.5f * lerp(0.7f, 1.9f, out),
        center = center,
        style = Stroke(width = lerp(5.dp.toPx(), 0.5.dp.toPx(), progress)),
    )

    val w = ParticleWidth.toPx()
    val h = w * aspect
    val start = glyphW * 0.32f
    for (p in particles) {
        val distance = start + p.reach.toPx() * out
        val at = center + Offset(p.dx * distance, p.dy * distance)
        val s = p.scale * (1f - progress * 0.5f)
        withTransform({
            translate(at.x, at.y)
            rotate(p.spin * progress, pivot = Offset.Zero)
            scale(s, s, pivot = Offset.Zero)
        }) {
            translate(-w / 2f, -h / 2f) {
                with(particle) { draw(Size(w, h), alpha = fade, colorFilter = ColorFilter.tint(p.color)) }
            }
        }
    }
}

private fun quad(a: Offset, control: Offset, b: Offset, t: Float): Offset {
    val u = 1f - t
    return Offset(
        u * u * a.x + 2f * u * t * control.x + t * t * b.x,
        u * u * a.y + 2f * u * t * control.y + t * t * b.y,
    )
}

// added to library and liked songs, tiny and grey above the song title for a moment after a like,
// and mixing in the same place while crossmix plays the next song over the end of this one,
// it follows the title into the lyrics or queue header so the player draws it rather than either page
@Composable
fun LikedLabel(
    likeCount: Int,
    /** The title's bounds on the player page, in root coordinates. */
    sourceRectProvider: () -> Rect?,
    /** Where the title sits in the lyrics/queue header, in root coordinates. */
    headerTitleX: Dp,
    headerTitleY: Dp,
    lyricsProgressProvider: () -> Float,
    sheetProgressProvider: () -> Float,
    modifier: Modifier = Modifier,
    /** Crossmix is mixing into the next song: "Mixing…" holds the spot meanwhile. */
    mixing: Boolean = false,
) {
    var likeVisible by remember { mutableStateOf(false) }
    LaunchedEffect(likeCount) {
        if (likeCount > 0) {
            likeVisible = true
            delay(LabelHoldMs)
            likeVisible = false
        }
    }
    val likeShown by animateFloatAsState(
        targetValue = if (likeVisible) 1f else 0f,
        animationSpec = tween(durationMillis = if (likeVisible) 320 else 460),
        label = "likedLabel",
    )
    // a like says its piece first: the mixing note steps aside for it, then comes back
    val mixVisible = mixing && !likeVisible
    val mixShown by animateFloatAsState(
        targetValue = if (mixVisible) 1f else 0f,
        animationSpec = tween(durationMillis = if (mixVisible) 320 else 460),
        label = "mixingLabel",
    )
    val shown = maxOf(likeShown, mixShown)
    if (shown <= 0.001f) return

    Box(
        modifier = modifier.graphicsLayer {
            val source = sourceRectProvider()
            if (source == null) {
                alpha = 0f
                return@graphicsLayer
            }
            val lp = lyricsProgressProvider()
            val x = lerp(source.left, headerTitleX.toPx(), lp)
            val top = lerp(source.top, headerTitleY.toPx(), lp)
            translationX = x
            // Sits just above the title, dropping in a few dp as it appears.
            translationY = top - size.height - 2.dp.toPx() - (1f - shown) * 4.dp.toPx()
            alpha = ((sheetProgressProvider() - 0.9f) / 0.1f).coerceIn(0f, 1f)
        },
    ) {
        if (likeShown > 0.001f) NoteText(stringResource(R.string.pc_like_added), likeShown)
        if (mixShown > 0.001f) MixingNote(stringResource(R.string.crossmix_mixing_note), mixShown, active = { sheetProgressProvider() > 0.9f })
    }
}

@Composable
private fun NoteText(text: String, shown: Float) {
    val density = LocalDensity.current
    // a faint dark halo, so it reads over a bright cover too
    val style = remember(density) { NoteTextStyle.copy(shadow = noteShadow(density)) }
    Text(
        text = text,
        style = style,
        color = NoteColor,
        maxLines = 1,
        softWrap = false,
        modifier = Modifier.graphicsLayer { alpha = shown },
    )
}
