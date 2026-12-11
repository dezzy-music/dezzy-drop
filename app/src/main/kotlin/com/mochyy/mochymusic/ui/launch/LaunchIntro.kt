// LaunchIntro.kt

package com.mochyy.mochymusic.ui.launch

import android.content.Context
import android.graphics.Bitmap
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Shader
import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.ColorUtils
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.graphics.PathParser
import com.mochyy.mochymusic.ui.component.BlurEffectCache
import com.mochyy.mochymusic.utils.AppIcon
import com.mochyy.mochymusic.utils.AppIcons
import com.mochyy.mochymusic.utils.AppMarkKind
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/*
 * A cold start, in order:
 *
 *  1. The system splash shows the filled mark (an anime launcher icon on android 13+: the icon
 *     itself). On the app's first frame [LaunchIntroOverlay] draws the very same thing in the very
 *     same spot and the splash goes (see SplashScreenExit). The anime icon then zooms out with a
 *     bounce into the filled mark, a ripple running out from it, before step 3.
 *  2. The mark holds still while the essentials come up underneath it: the player service, the
 *     theme, and Home (its logo and bones). Anything slow here is invisible, nothing moves.
 *  3. The mark flies into Home's logo, crossfading from the filled splash mark into the outline
 *     one with a blur through the middle, while the skeleton rises in ([launchRise]).
 *  4. Only then does the heavy work get the main thread: Home swaps its bones for content, the
 *     PoToken WebView boots, auto-sync runs ([LaunchGate.awaitIntro]).
 */

/** process-wide: heavy startup work waits here until the launch intro has landed */
object LaunchGate {
    private val introDone = MutableStateFlow(false)
    private val splashGone = MutableStateFlow(false)

    /** a launch that plays the intro shows Home's skeleton first, even when its data is in already */
    @Volatile
    internal var holdHome = false

    /** a fresh launch from the launcher: the intro will play */
    fun begin() {
        holdHome = true
        splashGone.value = false
        introDone.value = false
    }

    /** no intro this time (a deep link, a recreated activity): nothing waits */
    fun skip() {
        holdHome = false
        introDone.value = true
    }

    /** the system splash has stepped aside; the app's own mark is the one on screen now */
    fun onSplashGone() {
        splashGone.value = true
    }

    internal fun finish() {
        introDone.value = true
    }

    internal suspend fun awaitSplashGone(timeoutMillis: Long) {
        withTimeoutOrNull(timeoutMillis) { splashGone.first { it } }
    }

    /**
     * Suspends until the intro has landed. Never longer than [timeoutMillis]: a process started
     * for the player service alone has no intro, and its work shouldn't sit waiting for one.
     */
    suspend fun awaitIntro(timeoutMillis: Long = 8_000L) {
        withTimeoutOrNull(timeoutMillis) { introDone.first { it } }
    }
}

// the flight: still -> a gentle start -> a long settle into the logo. scale leads the move a
// little, so the big mark has shrunk before it crosses the screen
private const val FlightMillis = 660
private val MoveEasing = CubicBezierEasing(0.55f, 0f, 0.1f, 1f)
private val ScaleEasing = CubicBezierEasing(0.45f, 0f, 0.1f, 1f)

// the skeleton: each piece rises a little after the one above it
private const val RiseDelayMillis = 80
private const val RiseMillis = 520
private const val RiseStaggerMillis = 50
private const val RiseOrders = 4
private const val RiseTotalMillis = RiseMillis + (RiseOrders - 1) * RiseStaggerMillis
private val RiseEasing = CubicBezierEasing(0.2f, 0f, 0f, 1f)
private val RiseDistance = 56.dp

// the essentials get this long, then the intro plays regardless. generous on purpose: Home's
// first real composition is the heaviest frame of the launch, and it has to land while the mark
// stands still, not halfway through its flight (on a debug build it can take a couple of seconds)
private const val EssentialsTimeoutMillis = 2_500L

// the splash steps aside once the first frame is up; a launch with no splash at all moves on after this
private const val SplashTimeoutMillis = 1_500L

// blur through the middle of the morph, in the mark's own units (it scales with the mark)
private const val BlurPeak = 8f

// the opening prelude: wind-up/pop, concentric ripples, settling tilt, and universal sheen sweep
private const val PreludeMillis = 1_100
private const val MarkPreludeMillis = 820

// an adaptive icon on the splash: its 108dp layers drawn at 240dp, shown through a 160dp circle
private const val IconLayerSize = 240f / 288f * 235f
private const val IconCircleRadius = 80f / 288f * 235f

// the system splash draws an icon with no background at 288dp, masked to a 192dp circle
private val SplashIconSize = 288.dp
private const val SplashViewport = 235f
private const val SplashMaskRadius = 96f / 288f * SplashViewport

// centered 140x140 mark box around Pivot in SplashViewport (235x235)
private val MarkOffset = Offset(47.5f, 47.5f)
private const val MarkViewportWidth = 140f
private const val MarkViewportHeight = 140f

// the splash viewport's centre: the point the flight scales around
private val Pivot = Offset(SplashViewport / 2f, SplashViewport / 2f)

// everything the marks draw, plus room for the blur, in splash units
private val ArtBounds = RectF(44f, 36f, 204f, 200f)

// the layer the blur runs on: the marks, and the anime icon's circle as it winds up
private val LayerBounds = RectF(28f, 28f, 207f, 207f)

@Stable
class LaunchIntroState internal constructor(
    val plays: Boolean,
    // the anime icon the splash showed (android 13+); null starts from the filled mark as always
    internal val icon: AppIcon? = null,
) {
    internal val prelude = Animatable(if (plays) 0f else 1f)
    internal val flight = Animatable(if (plays) 0f else 1f)
    internal val rise = Animatable(if (plays) 0f else 1f)

    /** Home's logo in root coordinates: where the mark lands */
    internal var markBounds by mutableStateOf<Rect?>(null)

    /** the real Home (not its shell) has composed once */
    internal var homeComposed by mutableStateOf(false)

    /** the mark has reached the logo; the real logo shows from this frame on */
    internal var landed by mutableStateOf(!plays)

    /** everything has settled; the overlay and every launch modifier step out of the way */
    var done by mutableStateOf(!plays)
        internal set

    internal fun riseAt(order: Int): Float {
        val millis = rise.value * RiseTotalMillis - order * RiseStaggerMillis
        return RiseEasing.transform((millis / RiseMillis).coerceIn(0f, 1f))
    }
}

val LocalLaunchIntro = staticCompositionLocalOf<LaunchIntroState?> { null }

@Composable
fun rememberLaunchIntroState(plays: Boolean): LaunchIntroState = remember { LaunchIntroState(plays) }

/**
 * Home's logo: the spot the launch mark lands on. It reports where it is and stays hidden until
 * the flying mark gets there, then takes over in the same frame.
 */
@Composable
fun Modifier.launchMarkTarget(): Modifier {
    val state = LocalLaunchIntro.current ?: return this
    if (state.done) return this
    return this
        .onGloballyPositioned { state.markBounds = it.boundsInRoot() }
        .graphicsLayer { alpha = if (state.landed) 1f else 0f }
}

/**
 * A piece of the skeleton that rises into place during the intro; [order] staggers it after the
 * pieces above it. Read in the draw phase only, so the rise never recomposes anything.
 */
@Composable
fun Modifier.launchRise(order: Int, distance: Dp = RiseDistance, whenOpened: Boolean = false): Modifier {
    val state = LocalLaunchIntro.current
    if (state == null || state.done) {
        if (!whenOpened) return this
        val rise = remember { Animatable(0f) }
        LaunchedEffect(order) {
            rise.animateTo(1f, tween(RiseMillis, (order - 1).coerceAtLeast(0) * RiseStaggerMillis, RiseEasing))
        }
        return graphicsLayer {
            alpha = rise.value
            translationY = (1f - rise.value) * distance.toPx()
            compositingStrategy = CompositingStrategy.ModulateAlpha
        }
    }
    return graphicsLayer {
        val e = state.riseAt(order)
        alpha = e
        translationY = (1f - e) * distance.toPx()
        // faded per draw rather than through a buffer: some of these pieces are screen-sized
        compositingStrategy = CompositingStrategy.ModulateAlpha
    }
}

/** the real Home calls this once it has composed; the mark doesn't take off before then */
@Composable
fun ReportLaunchHomeComposed() {
    val state = LocalLaunchIntro.current ?: return
    if (state.done || state.homeComposed) return
    LaunchedEffect(state) { state.homeComposed = true }
}

/**
 * Home holds its skeleton while this is true: the first Home after a launch starts from bones,
 * so its content always arrives with its reveal instead of popping in under the intro.
 */
@Composable
fun rememberLaunchHold(): Boolean {
    var held by remember { mutableStateOf(LaunchGate.holdHome) }
    if (held) {
        LaunchedEffect(Unit) {
            // the intro always ends (its waits all time out), so this is only a backstop
            LaunchGate.awaitIntro(timeoutMillis = 15_000L)
            LaunchGate.holdHome = false
            held = false
        }
    }
    return held
}

/** where the mark is and how big, at one point of its flight */
private class MarkPlacement(val origin: Offset, val unit: Float)

/** this frame's placement, worked out in the layout pass and read by the layer and draw passes */
private class MarkFrame {
    var origin = Offset.Zero
    var unit = 1f
    var layerTopLeft = Offset.Zero
}

/**
 * Sits on top of the whole app for the intro: the black of the splash, and the mark flying from
 * the splash's spot into Home's logo. [essentialsReady] is what the mark waits for before it moves.
 */
@Composable
fun LaunchIntroOverlay(state: LaunchIntroState, essentialsReady: Boolean, hold: Boolean = false) {
    if (state.done) return
    val ready by rememberUpdatedState(essentialsReady)
    val currentHold by rememberUpdatedState(hold)
    val context = LocalContext.current
    val art = remember { LaunchMarkArt(context) }
    val frame = remember { MarkFrame() }
    // read once for the first frame: it has to match what the splash showed
    val iconArt = remember { state.icon?.let { LaunchIconArt(context, it) } }

    LaunchedEffect(state) {
        // while Who's Listening is on screen, hold the mark still instead of letting the essentials timeout fly underneath it
        if (currentHold) snapshotFlow { !currentHold }.first { it }
        val shownAt = SystemClock.uptimeMillis()
        val inTime = withTimeoutOrNull(EssentialsTimeoutMillis) {
            snapshotFlow { ready && state.homeComposed && state.markBounds != null }.first { it }
        } != null
        // the system splash still covers us until the first frame is up; flying under it would
        // spend the start of the flight where nobody can see it
        LaunchGate.awaitSplashGone(SplashTimeoutMillis)
        Timber.tag("LaunchIntro").d(
            "take-off after %dms, essentials %s (player+theme=%b home=%b logo=%b)",
            SystemClock.uptimeMillis() - shownAt, if (inTime) "ready" else "timed out",
            ready, state.homeComposed, state.markBounds != null,
        )
        // whatever just came up draws its first (heavy) frame while the mark is still standing
        withFrameNanos { }
        withFrameNanos { }
        if (state.prelude.value < 1f) {
            val duration = if (iconArt != null) PreludeMillis else MarkPreludeMillis
            state.prelude.animateTo(1f, tween(duration, easing = LinearEasing))
        }
        val flightAt = SystemClock.uptimeMillis()
        var worstFrame = 0L
        coroutineScope {
            val watch = launch {
                var last = withFrameNanos { it }
                while (true) {
                    val now = withFrameNanos { it }
                    worstFrame = maxOf(worstFrame, (now - last) / 1_000_000L)
                    last = now
                }
            }
            launch { state.rise.animateTo(1f, tween(RiseTotalMillis, RiseDelayMillis, LinearEasing)) }
            state.flight.animateTo(1f, tween(FlightMillis, easing = LinearEasing))
            state.landed = true
            watch.cancel()
        }
        Timber.tag("LaunchIntro").d(
            "landed %dms after take-off, worst frame %dms", SystemClock.uptimeMillis() - flightAt, worstFrame,
        )
        LaunchGate.finish()
        state.done = true
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // the splash's black, fading off the skeleton; it also keeps taps off the skeleton
        Spacer(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
                        }
                    }
                }
                .drawBehind {
                    val backdrop = 1f - smoothstep(0.18f, 0.7f, state.flight.value)
                    if (backdrop > 0f) drawRect(Color.Black.copy(alpha = backdrop))
                }
        )

        // dual concentric ripples running out from under the mark as it settles; drawn flat, never blurred
        Spacer(
            modifier = Modifier
                .fillMaxSize()
                .drawBehind {
                    val p = state.prelude.value
                    if (p >= 1f) return@drawBehind
                    val hasIcon = iconArt != null
                    val ripple = rippleAt(p, hasIcon) ?: return@drawBehind
                    val rippleInk = Color.White
                    drawCircle(
                        color = rippleInk.copy(alpha = 0.34f * (1f - ripple)),
                        radius = IconCircleRadius * (0.85f + 1.35f * ripple) * frame.unit,
                        center = frame.origin + Pivot * frame.unit,
                        style = Stroke(width = (7f * (1f - ripple) + 1.5f) * frame.unit),
                    )
                    val echo = ((ripple - 0.18f) / 0.82f).takeIf { it in 0f..1f }
                    if (echo != null) {
                        drawCircle(
                            color = rippleInk.copy(alpha = 0.20f * (1f - echo)),
                            radius = IconCircleRadius * (0.75f + 1.55f * echo) * frame.unit,
                            center = frame.origin + Pivot * frame.unit,
                            style = Stroke(width = (3.5f * (1f - echo) + 1f) * frame.unit),
                        )
                    }
                }
        )

        // fixed-size layer scaled by graphicsLayer so skia reuses one fbo instead of allocating ~50 scratch render targets across the flight
        Spacer(
            modifier = Modifier
                .layout { measurable, constraints ->
                    val placement = placementAt(state, IntSize(constraints.maxWidth, constraints.maxHeight))
                    val baseUnit = SplashIconSize.toPx() / SplashViewport
                    val baseW = ceil(LayerBounds.width() * baseUnit).toInt().coerceAtLeast(1)
                    val baseH = ceil(LayerBounds.height() * baseUnit).toInt().coerceAtLeast(1)
                    frame.origin = placement.origin
                    frame.unit = placement.unit
                    frame.layerTopLeft = Offset(
                        placement.origin.x + LayerBounds.left * placement.unit,
                        placement.origin.y + LayerBounds.top * placement.unit,
                    )
                    val placeable = measurable.measure(Constraints.fixed(baseW, baseH))
                    layout(constraints.maxWidth, constraints.maxHeight) {
                        placeable.place(0, 0)
                    }
                }
                .graphicsLayer {
                    val baseUnit = SplashIconSize.toPx() / SplashViewport
                    val ratio = frame.unit / baseUnit
                    transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0f)
                    translationX = frame.layerTopLeft.x
                    translationY = frame.layerTopLeft.y
                    scaleX = ratio
                    scaleY = ratio
                    val p = state.prelude.value
                    val blur = if (p < 1f) preludeLook(p, hasIcon = iconArt != null).blur else BlurPeak * bell((state.flight.value - 0.04f) / 0.76f)
                    renderEffect = BlurEffectCache.element(blur * baseUnit)
                }
                .drawBehind {
                    val t = state.flight.value
                    if (state.landed) return@drawBehind
                    val baseUnit = SplashIconSize.toPx() / SplashViewport
                    val p = state.prelude.value
                    if (p < 1f) {
                        val look = preludeLook(p, hasIcon = iconArt != null)
                        drawIntoCanvas { canvas ->
                            val native = canvas.nativeCanvas
                            native.save()
                            native.translate(-LayerBounds.left * baseUnit, -LayerBounds.top * baseUnit)
                            native.scale(baseUnit, baseUnit)
                            iconArt?.draw(native, look.iconAlpha, look.iconScale)
                            art.draw(
                                canvas = native,
                                alpha = look.markAlpha,
                                scale = look.markScale,
                                rotationDeg = look.markRotation,
                                sheenProgress = look.sheenProgress,
                            )
                            native.restore()
                        }
                        return@drawBehind
                    }
                    val fade = if (state.markBounds == null) 1f - smoothstep(0.55f, 1f, t) else 1f
                    val palette = com.mochyy.mochymusic.ui.theme.AppThemeState.palette
                    val markColor = if (palette.isDark) {
                        android.graphics.Color.WHITE
                    } else {
                        val tintBlend = smoothstep(0.18f, 0.7f, t)
                        ColorUtils.blendARGB(android.graphics.Color.WHITE, palette.primary.toArgb(), tintBlend)
                    }
                    drawIntoCanvas { canvas ->
                        val native = canvas.nativeCanvas
                        native.save()
                        native.translate(-LayerBounds.left * baseUnit, -LayerBounds.top * baseUnit)
                        native.scale(baseUnit, baseUnit)
                        art.draw(native, fade, colorInt = markColor)
                        native.restore()
                    }
                }
        )
    }
}

/** the mark's place at the flight's current point, for an overlay of [size] */
private fun Density.placementAt(state: LaunchIntroState, size: IntSize): MarkPlacement {
    val t = state.flight.value
    val splashSize = SplashIconSize.toPx()
    val startUnit = splashSize / SplashViewport
    val startOrigin = Offset(size.width / 2f - splashSize / 2f, size.height / 2f - splashSize / 2f)

    val target = state.markBounds
    val endUnit: Float
    val endOrigin: Offset
    if (target != null) {
        // the logo is an Icon: its art is fitted and centred in the logo's box
        endUnit = min(target.width / MarkViewportWidth, target.height / MarkViewportHeight)
        val artLeft = target.left + (target.width - MarkViewportWidth * endUnit) / 2f
        val artTop = target.top + (target.height - MarkViewportHeight * endUnit) / 2f
        endOrigin = Offset(artLeft, artTop) - MarkOffset * endUnit
    } else {
        // nowhere to land (Home never laid out): settle smaller where it is and fade
        endUnit = startUnit * 0.6f
        endOrigin = startOrigin + Pivot * (startUnit - endUnit)
    }

    val unit = startUnit * (endUnit / startUnit).pow(ScaleEasing.transform(t))
    val pivot = lerp(startOrigin + Pivot * startUnit, endOrigin + Pivot * endUnit, MoveEasing.transform(t))
    return MarkPlacement(origin = pivot - Pivot * unit, unit = unit)
}

/** the active brand mark (D, Star, or imported SVG), in the splash drawable's units, ready to draw at any scale */
private class LaunchMarkArt(context: Context) {
    private val kind = AppIcons.activeMarkKind(context)
    private val svgBitmap: Bitmap? = if (kind == AppMarkKind.CustomSvg) AppIcons.customSvgMonoBitmap(context, sizePx = 256) else null
    private val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val svgRect = RectF(MarkOffset.x, MarkOffset.y, MarkOffset.x + MarkViewportWidth, MarkOffset.y + MarkViewportHeight)

    private val dRing = transformedPath(
        "M110,300a110,110 0 1,0 220,0a110,110 0 1,0 -220,0",
        scale = 0.44155845f,
        dx = 20.357143f,
        dy = -7.9025974f,
    )
    private val dStem = transformedPath(
        "M328,130a30,30 0 0,1 30,30v220a30,30 0 0,1 -60,0v-220a30,30 0 0,1 30,-30z",
        scale = 0.44155845f,
        dx = 20.357143f,
        dy = -7.9025974f,
    )
    private val dPlay = transformedPath(
        "M188,250L292,300L188,350Z",
        scale = 0.44155845f,
        dx = 20.357143f,
        dy = -7.9025974f,
    )
    private val starPath = transformedPath(
        "M354,673L480,597L606,674L573,530L684,434L538,421L480,285L422,420L276,433L387,530L354,673ZM233,840L298,559L80,370L368,345L480,80L592,345L880,370L662,559L727,840L480,691L233,840Z",
        scale = 0.175f,
        dx = 33.5f,
        dy = 37.0f,
    ).apply { fillType = Path.FillType.EVEN_ODD }

    private val whiteFill = paint(android.graphics.Color.WHITE) { style = Paint.Style.FILL }
    private val whiteRingStroke = paint(android.graphics.Color.WHITE) {
        style = Paint.Style.STROKE
        strokeWidth = 56f * 0.44155845f
    }
    private val sheenPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
    }

    fun draw(
        canvas: android.graphics.Canvas,
        alpha: Float,
        scale: Float = 1f,
        colorInt: Int = android.graphics.Color.WHITE,
        rotationDeg: Float = 0f,
        sheenProgress: Float = -1f,
    ) {
        if (alpha <= 0.002f) return
        canvas.saveLayerAlpha(LayerBounds, (alpha * 255f).toInt())
        if (scale != 1f) canvas.scale(scale, scale, Pivot.x, Pivot.y)
        if (rotationDeg != 0f) canvas.rotate(rotationDeg, Pivot.x, Pivot.y)
        whiteFill.color = colorInt
        whiteRingStroke.color = colorInt
        bitmapPaint.colorFilter = if (colorInt == android.graphics.Color.WHITE) {
            null
        } else {
            android.graphics.PorterDuffColorFilter(colorInt, android.graphics.PorterDuff.Mode.SRC_IN)
        }
        when {
            kind == AppMarkKind.CustomSvg && svgBitmap != null -> {
                canvas.drawBitmap(svgBitmap, null, svgRect, bitmapPaint)
            }
            kind == AppMarkKind.Star -> {
                canvas.drawPath(starPath, whiteFill)
            }
            else -> {
                canvas.drawPath(dRing, whiteRingStroke)
                canvas.drawPath(dStem, whiteFill)
                canvas.drawPath(dPlay, whiteFill)
            }
        }
        if (sheenProgress in 0f..1f) {
            val sweep = -0.35f + 1.7f * sheenProgress
            val span = MarkViewportWidth
            val startX = MarkOffset.x + sweep * span - span * 0.35f
            val endX = startX + span * 0.7f
            val startY = MarkOffset.y + sweep * span * 0.6f - span * 0.25f
            val endY = startY + span * 0.65f
            sheenPaint.shader = LinearGradient(
                startX,
                startY,
                endX,
                endY,
                intArrayOf(
                    0x00FFFFFF,
                    0x48FFFFFF,
                    0xD8FFFFFF.toInt(),
                    0x48FFFFFF,
                    0x00FFFFFF,
                ),
                floatArrayOf(0f, 0.3f, 0.5f, 0.7f, 1f),
                Shader.TileMode.CLAMP,
            )
            canvas.drawRect(LayerBounds, sheenPaint)
        }
        canvas.restore()
    }

    private fun transformedPath(data: String, scale: Float, dx: Float, dy: Float): Path =
        PathParser.createPathFromPathData(data).apply {
            val matrix = Matrix().apply {
                setScale(scale, scale)
                postTranslate(dx, dy)
            }
            transform(matrix)
        }

    private inline fun paint(color: Int, setup: Paint.() -> Unit) =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            setup()
        }
}

/** the launcher icon as the splash drew it: its background and art through a circle, in splash units */
private class LaunchIconArt(context: Context, icon: AppIcon) {
    private val fill = icon.background?.let { color -> Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = context.getColor(color) } }
    // drawn into a fixed box and scaled, so a vector renders sharp at whatever size the canvas asks
    private val art = ContextCompat.getDrawable(context, icon.foreground)?.mutate()?.apply { setBounds(0, 0, ArtBox, ArtBox) }
    private val circle = Path().apply { addCircle(Pivot.x, Pivot.y, IconCircleRadius, Path.Direction.CW) }

    fun draw(canvas: android.graphics.Canvas, alpha: Float, scale: Float) {
        if (alpha <= 0.002f) return
        canvas.saveLayerAlpha(LayerBounds, (alpha * 255f).toInt())
        canvas.scale(scale, scale, Pivot.x, Pivot.y)
        canvas.clipPath(circle)
        fill?.let { canvas.drawPath(circle, it) }
        art?.let {
            canvas.translate(Pivot.x - IconLayerSize / 2f, Pivot.y - IconLayerSize / 2f)
            canvas.scale(IconLayerSize / ArtBox, IconLayerSize / ArtBox)
            it.draw(canvas)
        }
        canvas.restore()
    }

    private companion object {
        const val ArtBox = 1024
    }
}

/** the icon and the mark at one point of the prelude, and the blur over both */
private class PreludeLook(
    val iconAlpha: Float,
    val iconScale: Float,
    val markAlpha: Float,
    val markScale: Float,
    val markRotation: Float,
    val sheenProgress: Float,
    val blur: Float,
)

// option 1 universal opening: elastic spring pop + gentle settling tilt + diagonal sheen + dual ripples across any SVG/vector mark
private fun preludeLook(t: Float, hasIcon: Boolean): PreludeLook {
    if (!hasIcon) {
        val spring = springOut(t.coerceIn(0f, 1f))
        return PreludeLook(
            iconAlpha = 0f,
            iconScale = 0f,
            markAlpha = 1f,
            markScale = 0.82f + 0.18f * spring,
            markRotation = -14f * (1f - spring),
            sheenProgress = ((t - 0.18f) / 0.72f).takeIf { it in 0f..1f } ?: -1f,
            blur = BlurPeak * 0.65f * bell(t.coerceIn(0f, 1f)),
        )
    }
    val out = (t / 0.5f).coerceIn(0f, 1f)
    val pop = ((t - 0.38f) / 0.62f).coerceIn(0f, 1f)
    val spring = springOut(pop)
    return PreludeLook(
        iconAlpha = 1f - smoothstep(0.55f, 1f, out),
        iconScale = 1f - 0.7f * backIn(out),
        markAlpha = smoothstep(0f, 0.25f, pop),
        markScale = 0.35f + 0.65f * spring,
        markRotation = -16f * (1f - spring),
        sheenProgress = ((t - 0.52f) / 0.45f).takeIf { it in 0f..1f } ?: -1f,
        blur = BlurPeak * 1.4f * bell((t - 0.12f) / 0.5f),
    )
}

/** how far the ripple has run, 0 to 1, or null while there's none */
private fun rippleAt(t: Float, hasIcon: Boolean): Float? =
    if (hasIcon) ((t - 0.5f) / 0.5f).takeIf { it in 0f..1f }
    else (t / 0.92f).takeIf { it in 0f..1f }

// starts by pulling back a little before it goes, the wind-up of a zoom out
private fun backIn(x: Float): Float = x * x * (2.70158f * x - 1.70158f)

// a spring let go: past 1 by about a sixth, back under, then still, landing on exactly 1
private fun springOut(x: Float): Float = (1f - exp(-6f * x) * cos(10f * x)) / (1f - exp(-6f) * cos(10f))

private fun smoothstep(from: Float, to: Float, x: Float): Float {
    val t = ((x - from) / (to - from)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

/** 0 at both ends, 1 in the middle, soft all the way */
private fun bell(x: Float): Float {
    if (x <= 0f || x >= 1f) return 0f
    val s = sin(PI.toFloat() * x)
    return s * s
}
