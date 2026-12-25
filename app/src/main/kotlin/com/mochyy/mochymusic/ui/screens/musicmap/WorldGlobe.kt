/*
 * Dezzy Project Original (2026)
 * Licensed Under GPL-3.0
 */

// WorldGlobe.kt: the globe of the music map. Each country is painted with the cover of its number 1 song.

package com.mochyy.mochymusic.ui.screens.musicmap

import android.graphics.Paint
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.mochyy.mochymusic.musicmap.Country
import com.mochyy.mochymusic.musicmap.MapChartEntry
import com.mochyy.mochymusic.musicmap.MapShapes
import com.mochyy.mochymusic.ui.screens.experiences.LocalExperienceWallpaper
import com.mochyy.mochymusic.ui.screens.experiences.rememberReduceMotion
import com.mochyy.mochymusic.ui.theme.LocalAppPalette
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

private const val Radians = (Math.PI / 180.0).toFloat()
private const val CoverSide = 48

internal data class GlobeChart(val country: Country, val entry: MapChartEntry)

/** Where the globe looks. [moving] is true while a finger turns it or it still spins from a push. */
internal class GlobeState {
    var lon by mutableFloatStateOf(-96f)
    var lat by mutableFloatStateOf(16f)
    var moving by mutableStateOf(false)

    /** The country closest to the middle of the globe. */
    fun nearest(countries: List<Country>): Country? {
        val here = vectorAt(lon, lat)
        return countries.maxByOrNull { dot(here, vectorAt(it.longitude.toFloat(), it.latitude.toFloat())) }
    }
}

internal fun vectorAt(lon: Float, lat: Float): FloatArray {
    val a = lon * Radians
    val b = lat * Radians
    return floatArrayOf(cos(b) * cos(a), cos(b) * sin(a), sin(b))
}

internal fun dot(a: FloatArray, b: FloatArray): Float = a[0] * b[0] + a[1] * b[1] + a[2] * b[2]

private class GlobeRotation(longitude: Float, latitude: Float) {
    private val sinLon = sin(longitude * Radians)
    private val cosLon = cos(longitude * Radians)
    private val sinLat = sin(latitude * Radians)
    private val cosLat = cos(latitude * Radians)

    fun x(x: Float, y: Float) = y * cosLon - x * sinLon
    fun depth(x: Float, y: Float, z: Float) = (x * cosLon + y * sinLon) * cosLat + z * sinLat
    fun y(x: Float, y: Float, z: Float) = z * cosLat - (x * cosLon + y * sinLon) * sinLat

    /** The point of the sphere under a spot of the disc, or null outside it. */
    fun unproject(x: Float, y: Float): FloatArray? {
        val rest = 1f - x * x - y * y
        if (rest < 0f) return null
        val depth = sqrt(rest)
        val a = depth * cosLat - y * sinLat
        return floatArrayOf(a * cosLon - x * sinLon, a * sinLon + x * cosLon, depth * sinLat + y * cosLat)
    }
}

/** Small copies of the covers, by country code, to take the colours of the dots from. Fills up little by little. */
@Composable
internal fun rememberCoverPixels(charts: List<GlobeChart>): State<Map<String, IntArray>> {
    val context = LocalContext.current
    val wanted = remember(charts) { charts.associate { it.country.code to it.entry.artworkUrl }.filterValues { it.isNotBlank() } }
    val known = remember { HashMap<String, IntArray>() }
    return produceState(emptyMap(), wanted) {
        fun publish() { value = wanted.mapNotNull { (code, url) -> known[url]?.let { code to it } }.toMap() }
        publish()
        wanted.values.distinct().filterNot { it in known }.chunked(8).forEach { group ->
            coroutineScope {
                group.map { url -> async(Dispatchers.IO) { url to coverPixels(context, url) } }.awaitAll()
            }.forEach { (url, pixels) -> if (pixels != null) known[url] = pixels }
            publish()
        }
    }
}

private suspend fun coverPixels(context: android.content.Context, url: String): IntArray? = try {
    val request = ImageRequest.Builder(context).data(url).size(CoverSide * 2).allowHardware(false).build()
    (context.imageLoader.execute(request) as? SuccessResult)?.image?.toBitmap()?.let { full ->
        val small = android.graphics.Bitmap.createScaledBitmap(full, CoverSide, CoverSide, true)
        IntArray(CoverSide * CoverSide).also { small.getPixels(it, 0, CoverSide, 0, 0, CoverSide, CoverSide) }
    }
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (_: Exception) {
    null
}

/** The colour of the cover at [u], [v], made brighter on dark pages and deeper on light ones so it can be seen. */
private fun coverColor(pixels: IntArray, u: Float, v: Float, dark: Boolean): Int {
    val c = pixels[(v * (CoverSide - 1)).toInt() * CoverSide + (u * (CoverSide - 1)).toInt()]
    fun channel(value: Int) = if (dark) (value * 1.3f + 30f).toInt().coerceAtMost(255) else (value * 0.78f).toInt()
    return android.graphics.Color.rgb(channel((c shr 16) and 255), channel((c shr 8) and 255), channel(c and 255))
}

/** The average colour of a cover, for the tint of cards and pages. */
internal fun averageColor(pixels: IntArray): Color {
    var r = 0L
    var g = 0L
    var b = 0L
    pixels.forEach { r += (it shr 16) and 255; g += (it shr 8) and 255; b += it and 255 }
    return Color((r / pixels.size).toInt(), (g / pixels.size).toInt(), (b / pixels.size).toInt())
}

/** Dots sorted so the ones that share a colour are drawn together. */
private class PaintedDots(val order: IntArray, val colors: IntArray)

private fun paintDots(shapes: MapShapes, covers: Map<String, IntArray>, dark: Boolean): PaintedDots {
    val land = if (dark) 0xFF6C7891.toInt() else 0xFFA9B4C8.toInt()
    val byOwner = shapes.codes.map { covers[it] }
    val colors = IntArray(shapes.size) { i ->
        val owner = shapes.owner[i]
        val pixels = byOwner.getOrNull(owner) ?: return@IntArray land
        val box = shapes.shapes[owner]
        // 8 steps per channel: the eye does not see it in a dot and it saves a lot of drawing
        (coverColor(pixels, box.u(shapes.lon[i]), box.v(shapes.lat[i]), dark) and 0xE0E0E0) or 0xFF101010.toInt()
    }
    return PaintedDots(colors.indices.sortedBy { colors[it] }.toIntArray(), colors)
}

/**
 * [centerY] is a fraction of the height and [radius] of the width. [target] turns the globe to a country.
 * With [route] a line joins the stops and each one shows its cover; [stop] is the current one.
 */
@Composable
internal fun WorldGlobe(
    state: GlobeState,
    covers: Map<String, IntArray>,
    modifier: Modifier = Modifier,
    target: Country? = null,
    centerY: Float = 0.465f,
    radius: Float = 0.605f,
    interactive: Boolean = true,
    route: List<GlobeChart> = emptyList(),
    stop: Int = 0,
    onSettled: () -> Unit = {},
    onTap: (code: String) -> Unit = {},
) {
    val palette = LocalAppPalette.current
    val dark = palette.isDark
    val wallpaper = LocalExperienceWallpaper.current != null
    val context = LocalContext.current
    val reduceMotion = rememberReduceMotion()
    val scope = rememberCoroutineScope()
    val shapes by produceState<MapShapes?>(null, context) { value = MapShapes.load(context) }
    val painted by produceState<PaintedDots?>(null, shapes, covers, dark) {
        val loaded = shapes ?: return@produceState
        value = withContext(Dispatchers.Default) { paintDots(loaded, covers, dark) }
    }
    val settled by rememberUpdatedState(onSettled)
    val tapped by rememberUpdatedState(onTap)
    val spin = remember { arrayOfNulls<Job>(1) }

    LaunchedEffect(target, reduceMotion) {
        if (target == null) return@LaunchedEffect
        spin[0]?.cancel()
        state.moving = false
        val delta = ((target.longitude.toFloat() - state.lon + 540f).mod(360f)) - 180f
        val toLat = target.latitude.toFloat().coerceIn(-60f, 60f)
        if (reduceMotion) {
            state.lon += delta
            state.lat = toLat
        } else {
            spin[0] = scope.launch {
                launch { Animatable(state.lon).animateTo(state.lon + delta, spring(0.88f, 120f)) { state.lon = value } }
                Animatable(state.lat).animateTo(toLat, spring(0.88f, 120f)) { state.lat = value }
            }
        }
    }

    BoxWithConstraints(modifier) {
        val density = LocalDensity.current
        val widthPx = with(density) { maxWidth.toPx() }
        val heightPx = with(density) { maxHeight.toPx() }
        val r = minOf(widthPx * radius, heightPx * radius * 0.52f)
        val cx = widthPx / 2f
        val cy = heightPx * centerY
        val place by rememberUpdatedState(Triple(r, cx, cy))

        val touch = if (!interactive) Modifier else Modifier
            .pointerInput(Unit) {
                detectTapGestures { at ->
                    val (rr, x0, y0) = place
                    val loaded = shapes ?: return@detectTapGestures
                    val p = GlobeRotation(state.lon, state.lat).unproject((at.x - x0) / rr, (y0 - at.y) / rr) ?: return@detectTapGestures
                    var best = -1
                    var bestDot = 0.9962f // about five degrees, so small countries can be hit with a finger
                    for (i in 0 until loaded.size) {
                        if (loaded.owner[i] < 0) continue
                        val d = loaded.vectors[i * 3] * p[0] + loaded.vectors[i * 3 + 1] * p[1] + loaded.vectors[i * 3 + 2] * p[2]
                        if (d > bestDot) { bestDot = d; best = loaded.owner[i] }
                    }
                    loaded.codes.getOrNull(best)?.let { tapped(it) }
                }
            }
            .pointerInput(reduceMotion) {
                val tracker = VelocityTracker()
                detectDragGestures(
                    onDragStart = {
                        spin[0]?.cancel()
                        state.moving = true
                        tracker.resetTracking()
                    },
                    onDragCancel = { state.moving = false; settled() },
                    onDragEnd = {
                        val degrees = 57.3f / place.first
                        val speed = tracker.calculateVelocity()
                        if (reduceMotion) {
                            state.moving = false
                            settled()
                        } else {
                            spin[0] = scope.launch {
                                coroutineScope {
                                    launch {
                                        Animatable(state.lon).animateDecay((-speed.x * degrees).coerceIn(-260f, 260f), exponentialDecay(1.6f)) { state.lon = value }
                                    }
                                    Animatable(state.lat).apply { updateBounds(-60f, 60f) }
                                        .animateDecay((speed.y * degrees).coerceIn(-160f, 160f), exponentialDecay(1.6f)) { state.lat = value }
                                }
                                state.moving = false
                                settled()
                            }
                        }
                    },
                ) { change, amount ->
                    change.consume()
                    tracker.addPosition(change.uptimeMillis, change.position)
                    val degrees = 57.3f / place.first
                    state.lon = (state.lon - amount.x * degrees).mod(360f)
                    state.lat = (state.lat + amount.y * degrees).coerceIn(-60f, 60f)
                }
            }

        // the colours of the sea and the glow are made once, not in every frame of a turn
        Box(Modifier.fillMaxSize().then(touch).drawWithCache {
            val center = Offset(cx, cy)
            val glow = if (dark) 0.14f else 0.18f
            val halo = Brush.radialGradient(
                    0.70f to Color.Transparent, 0.73f to Color(0xFF8FB4FF).copy(alpha = glow),
                    0.86f to Color(0xFFD98FB8).copy(alpha = 0.10f), 1f to Color.Transparent,
                    center = center, radius = r * 1.36f,
                )
            val sea = if (dark) listOf(Color(0xFF1B2740), Color(0xFF0A0F1C), Color(0xFF030408))
            else listOf(Color(0xFFFFFFFF), Color(0xFFECF0F8), Color(0xFFCBD5E8))
            val water = Brush.radialGradient(0f to sea[0], 0.6f to sea[1], 1f to sea[2], center = Offset(cx - r * 0.28f, cy - r * 0.48f), radius = r * 1.8f)
            onDrawBehind {
                drawCircle(halo, r * 1.36f, center)
                drawCircle(water, r, center, alpha = if (wallpaper) 0.8f else 1f)
            }
        })

        Box(
            Modifier.fillMaxSize().drawWithCache {
                val dots = shapes
                val paints = painted
                val center = Offset(cx, cy)
                val step = 1.75f * Radians * r
                val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }
                val near = FloatArray((dots?.size ?: 0) * 2)
                val middle = FloatArray(near.size)
                val edge = FloatArray(near.size)
                val focusOwner = target?.let { dots?.codes?.indexOf(it.code) } ?: -1
                val shade = if (dark) Color.Black.copy(alpha = 0.5f) else Color(0xFF8A9AB8).copy(alpha = 0.34f)
                val night = Brush.radialGradient(0.55f to Color.Transparent, 1f to shade, center = Offset(cx - r * 0.56f, cy - r * 0.4f), radius = r * 1.9f)
                onDrawBehind {
                    if (dots == null || paints == null || paints.order.size != dots.size) return@onDrawBehind
                    val turn = GlobeRotation(state.lon, state.lat)
                    val v = dots.vectors
                    drawIntoCanvas { canvas ->
                        val native = canvas.nativeCanvas
                        var nearCount = 0
                        var middleCount = 0
                        var edgeCount = 0
                        fun flush(color: Int) {
                            paint.color = color
                            if (nearCount > 0) { paint.alpha = 215; paint.strokeWidth = step * 0.84f; native.drawPoints(near, 0, nearCount, paint) }
                            if (middleCount > 0) { paint.alpha = 170; paint.strokeWidth = step * 0.68f; native.drawPoints(middle, 0, middleCount, paint) }
                            if (edgeCount > 0) { paint.alpha = 115; paint.strokeWidth = step * 0.5f; native.drawPoints(edge, 0, edgeCount, paint) }
                            nearCount = 0; middleCount = 0; edgeCount = 0
                        }
                        var color = 0
                        for (i in paints.order) {
                            if (paints.colors[i] != color) { flush(color); color = paints.colors[i] }
                            val x = v[i * 3]
                            val y = v[i * 3 + 1]
                            val z = v[i * 3 + 2]
                            val depth = turn.depth(x, y, z)
                            if (depth <= 0.03f) continue
                            val px = cx + turn.x(x, y) * r
                            val py = cy - turn.y(x, y, z) * r
                            when {
                                depth > 0.72f -> { near[nearCount++] = px; near[nearCount++] = py }
                                depth > 0.36f -> { middle[middleCount++] = px; middle[middleCount++] = py }
                                else -> { edge[edgeCount++] = px; edge[edgeCount++] = py }
                            }
                        }
                        flush(color)
                    }
                    drawCircle(night, r, center)
                    // the chosen country shines over the shadow
                    if (focusOwner >= 0) drawIntoCanvas { canvas ->
                        paint.strokeWidth = step * 0.96f
                        // dots of one colour go in a single drawing
                        var count = 0
                        var color = 0
                        for (i in paints.order) {
                            if (dots.owner[i] != focusOwner) continue
                            val x = v[i * 3]
                            val y = v[i * 3 + 1]
                            val z = v[i * 3 + 2]
                            if (turn.depth(x, y, z) <= 0.03f) continue
                            if (paints.colors[i] != color) {
                                paint.color = color
                                if (count > 0) canvas.nativeCanvas.drawPoints(near, 0, count, paint)
                                count = 0
                                color = paints.colors[i]
                            }
                            near[count++] = cx + turn.x(x, y) * r
                            near[count++] = cy - turn.y(x, y, z) * r
                        }
                        paint.color = color
                        if (count > 0) canvas.nativeCanvas.drawPoints(near, 0, count, paint)
                    }
                }
            },
        )

        if (route.isNotEmpty()) RouteLayer(state, route, stop, r, cx, cy)
    }
}

@Composable
private fun RouteLayer(state: GlobeState, route: List<GlobeChart>, stop: Int, r: Float, cx: Float, cy: Float) {
    val palette = LocalAppPalette.current
    val places = remember(route) { route.map { vectorAt(it.country.longitude.toFloat(), it.country.latitude.toFloat()) } }
    // each leg is an arc that rises a little over the ground
    val arcs = remember(places) {
        places.zipWithNext { a, b ->
            val angle = acos(dot(a, b).coerceIn(-1f, 1f)).coerceAtLeast(0.001f)
            val parts = 28
            FloatArray((parts + 1) * 3).also { out ->
                for (k in 0..parts) {
                    val t = k / parts.toFloat()
                    val wa = sin((1 - t) * angle) / sin(angle).coerceAtLeast(0.001f)
                    val wb = sin(t * angle) / sin(angle).coerceAtLeast(0.001f)
                    val lift = 1f + 0.16f * angle.coerceAtMost(1.6f) * sin(t * Math.PI.toFloat())
                    for (c in 0..2) out[k * 3 + c] = (a[c] * wa + b[c] * wb) * lift
                }
            }
        }
    }
    val line = palette.primary
    val under = palette.page
    val path = remember { Path() }
    Canvas(Modifier.fillMaxSize()) {
        val turn = GlobeRotation(state.lon, state.lat)
        path.rewind()
        arcs.forEach { arc ->
            var open = false
            for (i in arc.indices step 3) {
                if (turn.depth(arc[i], arc[i + 1], arc[i + 2]) <= 0f) { open = false; continue }
                val px = cx + turn.x(arc[i], arc[i + 1]) * r
                val py = cy - turn.y(arc[i], arc[i + 1], arc[i + 2]) * r
                if (open) path.lineTo(px, py) else path.moveTo(px, py)
                open = true
            }
        }
        drawPath(path, under.copy(alpha = 0.5f), style = Stroke(7.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawPath(path, line, style = Stroke(3.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
    // the current stop goes last so it sits over the others
    (route.indices.filter { it != stop } + stop).forEach { index ->
        val chart = route.getOrNull(index) ?: return@forEach
        val v = places[index]
        val side = if (index == stop) 54.dp else 40.dp
        key(chart.country.code) {
            AsyncImage(
                model = chart.entry.artworkUrl.ifBlank { null },
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.offset {
                    val turn = GlobeRotation(state.lon, state.lat)
                    if (turn.depth(v[0], v[1], v[2]) <= 0.02f) return@offset IntOffset(-1000, -1000)
                    val half = side.toPx() / 2f
                    IntOffset((cx + turn.x(v[0], v[1]) * r - half).roundToInt(), (cy - turn.y(v[0], v[1], v[2]) * r - half).roundToInt())
                }.size(side).clip(CircleShape).background(palette.row).border(if (index == stop) 4.dp else 2.5.dp, line, CircleShape),
            )
        }
    }
}

/** The country alone, drawn with dots that carry the picture of its number 1 cover. */
@Composable
internal fun CountrySilhouette(code: String, pixels: IntArray?, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val palette = LocalAppPalette.current
    val dark = palette.isDark
    val shapes by produceState<MapShapes?>(null, context) { value = MapShapes.load(context) }
    Box(
        modifier.drawWithCache {
            val shape = shapes?.shape(code)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }
            val cell = shape?.let { minOf(size.width / (it.cols + 0.5f), size.height / (it.rows * 0.88f + 0.12f)) } ?: 0f
            val left = shape?.let { (size.width - cell * (it.cols + 0.5f)) / 2f + cell / 2f } ?: 0f
            val top = shape?.let { (size.height - cell * (it.rows * 0.88f + 0.12f)) / 2f + cell / 2f } ?: 0f
            paint.strokeWidth = cell * 0.92f
            onDrawBehind {
                if (shape == null) return@onDrawBehind
                drawIntoCanvas { canvas ->
                    for (row in 0 until shape.rows) for (col in 0 until shape.cols) {
                        if (!shape.has(col, row)) continue
                        paint.color = if (pixels == null) (if (dark) 0xFF4A5266.toInt() else 0xFFB4BECF.toInt())
                        else coverColor(pixels, col / (shape.cols - 1f).coerceAtLeast(1f), row / (shape.rows - 1f).coerceAtLeast(1f), dark)
                        canvas.nativeCanvas.drawPoint(left + (col + if (row % 2 == 1) 0.5f else 0f) * cell, top + row * cell * 0.88f, paint)
                    }
                }
            }
        },
    )
}
