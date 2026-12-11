/*
 * Dezzy Project Original (2026)
 * Licensed Under GPL-3.0
 */

package com.mochyy.mochymusic.ui.screens.musicmap

import android.graphics.Paint
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.musicmap.Country
import com.mochyy.mochymusic.musicmap.MapChartEntry
import com.mochyy.mochymusic.musicmap.WorldDots
import com.mochyy.mochymusic.ui.screens.experiences.rememberReduceMotion
import com.mochyy.mochymusic.ui.theme.InterFontFamily
import com.mochyy.mochymusic.ui.theme.LocalAppPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

internal val MapGreen = Color(0xFF88FF76)
private val MapPeach = Color(0xFFFFB38F)
private const val Radians = (Math.PI / 180.0).toFloat()

internal data class GlobeChart(val country: Country, val entry: MapChartEntry)

private data class GlobeVector(val x: Float, val y: Float, val z: Float) {
    companion object {
        fun at(country: Country): GlobeVector {
            val lon = country.longitude.toFloat() * Radians
            val lat = country.latitude.toFloat() * Radians
            return GlobeVector(cos(lat) * cos(lon), cos(lat) * sin(lon), sin(lat))
        }
    }
}

private class GlobeRotation(longitude: Float, latitude: Float) {
    private val sinLon = sin(longitude * Radians)
    private val cosLon = cos(longitude * Radians)
    private val sinLat = sin(latitude * Radians)
    private val cosLat = cos(latitude * Radians)

    fun x(x: Float, y: Float) = y * cosLon - x * sinLon
    fun depth(x: Float, y: Float, z: Float) = (x * cosLon + y * sinLon) * cosLat + z * sinLat
    fun y(x: Float, y: Float, z: Float) = z * cosLat - (x * cosLon + y * sinLon) * sinLat
}

@Composable
internal fun WorldGlobe(
    charts: List<GlobeChart>,
    modifier: Modifier = Modifier,
    focus: Country? = null,
    user: Country? = null,
    rotate: Boolean = true,
    interactive: Boolean = true,
    diameterScale: Float = 0.93f,
    onCountry: ((Country) -> Unit)? = null,
) {
    val palette = LocalAppPalette.current
    val context = LocalContext.current
    val reduceMotion = rememberReduceMotion()
    val scope = rememberCoroutineScope()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val vectors by produceState(FloatArray(0), context) { value = WorldDots.vectors(context) }
    val candidates = remember(charts) { charts.sortedBy { it.entry.rank }.associateWith { GlobeVector.at(it.country) } }
    val chartCountries = remember(charts) { charts.map { it.country }.toSet() }
    val green by produceState(BooleanArray(0), vectors, chartCountries) {
        value = withContext(Dispatchers.Default) {
            val centers = chartCountries.map(GlobeVector::at)
            BooleanArray(vectors.size / 3) { i ->
                val j = i * 3
                centers.any { it.x * vectors[j] + it.y * vectors[j + 1] + it.z * vectors[j + 2] > 0.991f }
            }
        }
    }

    var lon by remember { mutableFloatStateOf(-80f) }
    var lat by remember { mutableFloatStateOf(15f) }
    var dragged by remember { mutableStateOf(false) }
    var motion by remember { mutableStateOf<Job?>(null) }
    val rotation = remember { derivedStateOf { GlobeRotation(lon, lat) } }

    LaunchedEffect(rotate, reduceMotion, focus, dragged, lifecycle) {
        if (!rotate || reduceMotion || focus != null || dragged) return@LaunchedEffect
        lifecycle.currentStateFlow.collectLatest { state ->
            if (!state.isAtLeast(Lifecycle.State.RESUMED)) return@collectLatest
            var last = 0L
            while (true) withFrameNanos { now ->
                if (last != 0L) lon = (lon + ((now - last) / 1_000_000_000f).coerceAtMost(0.05f) * 6f) % 360f
                last = now
            }
        }
    }

    LaunchedEffect(focus, reduceMotion) {
        if (focus == null) return@LaunchedEffect
        motion?.cancel()
        val delta = ((focus.longitude.toFloat() - lon + 540f) % 360f) - 180f
        if (reduceMotion) {
            lon += delta
            lat = focus.latitude.toFloat()
        } else {
            motion = scope.launch {
                launch {
                    Animatable(lon).animateTo(lon + delta, spring(dampingRatio = 0.88f, stiffness = 150f)) { lon = value }
                    lon %= 360f
                }
                Animatable(lat).animateTo(focus.latitude.toFloat(), spring(dampingRatio = 0.88f, stiffness = 150f)) { lat = value }
            }
        }
    }

    BoxWithConstraints(modifier) {
        val density = LocalDensity.current
        val diameter = minOf(maxWidth, maxHeight) * diameterScale
        val radius = with(density) { diameter.toPx() / 2f }
        val pinGapX = with(density) { 76.dp.toPx() }
        val pinGapY = with(density) { 68.dp.toPx() }
        val centerX = with(density) { maxWidth.toPx() / 2f }
        val centerY = with(density) { maxHeight.toPx() / 2f }

        val drag = if (!interactive) Modifier else Modifier.pointerInput(reduceMotion) {
            val tracker = VelocityTracker()
            detectDragGestures(
                onDragStart = {
                    motion?.cancel()
                    dragged = true
                    tracker.resetTracking()
                },
                onDragEnd = {
                    val velocity = tracker.calculateVelocity()
                    if (!reduceMotion) {
                        motion = scope.launch {
                            launch {
                                Animatable(lon).animateDecay((-velocity.x * 0.24f).coerceIn(-360f, 360f), exponentialDecay()) { lon = value }
                            }
                            Animatable(lat).apply { updateBounds(-70f, 70f) }
                                .animateDecay((velocity.y * 0.24f).coerceIn(-240f, 240f), exponentialDecay()) { lat = value }
                        }
                    }
                },
            ) { change, amount ->
                change.consume()
                tracker.addPosition(change.uptimeMillis, change.position)
                lon = (lon - amount.x * 0.24f) % 360f
                lat = (lat + amount.y * 0.24f).coerceIn(-70f, 70f)
            }
        }

        Box(
            Modifier.fillMaxSize().drawWithCache {
                val center = Offset(size.width / 2f, size.height / 2f)
                val halo = Brush.radialGradient(
                    0f to Color.Transparent, 0.65f to MapGreen.copy(alpha = 0.14f), 1f to Color.Transparent,
                    center = center, radius = (radius * 1.45f).coerceAtLeast(1f),
                )
                val sphere = Brush.radialGradient(
                    listOf(Color(0xFF1C1C20), Color(0xFF060607)), center = center, radius = radius.coerceAtLeast(1f),
                )
                onDrawBehind {
                    drawCircle(halo, radius * 1.45f, center)
                    drawCircle(sphere, radius, center)
                }
            },
        )
        Box(
            Modifier.fillMaxSize().then(drag).drawWithCache {
                val points = vectors
                val regular = FloatArray(points.size / 3 * 2)
                val lit = FloatArray(regular.size)
                val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    strokeCap = Paint.Cap.ROUND
                    strokeWidth = 2.dp.toPx()
                }
                onDrawBehind {
                    val r = rotation.value
                    val highlighted = green
                    var regularCount = 0
                    var litCount = 0
                    for (i in points.indices step 3) {
                        val x = points[i]
                        val y = points[i + 1]
                        val z = points[i + 2]
                        if (r.depth(x, y, z) <= 0.04f) continue
                        val px = centerX + r.x(x, y) * radius
                        val py = centerY - r.y(x, y, z) * radius
                        if (highlighted.getOrElse(i / 3) { false }) {
                            lit[litCount++] = px
                            lit[litCount++] = py
                        } else {
                            regular[regularCount++] = px
                            regular[regularCount++] = py
                        }
                    }
                    drawIntoCanvas { canvas ->
                        paint.color = 0xFF656568.toInt()
                        canvas.nativeCanvas.drawPoints(regular, 0, regularCount, paint)
                        paint.color = 0xFF6CC854.toInt()
                        canvas.nativeCanvas.drawPoints(lit, 0, litCount, paint)
                    }
                }
            },
        )

        val visible by remember(candidates, radius, pinGapX, pinGapY) {
            derivedStateOf {
                val r = rotation.value
                val anchors = ArrayList<Pair<Float, Float>>(8)
                buildList {
                    for ((chart, v) in candidates) {
                        if (r.depth(v.x, v.y, v.z) < 0.12f) continue
                        val x = r.x(v.x, v.y) * radius
                        val y = r.y(v.x, v.y, v.z) * radius
                        if (anchors.any { (a, b) -> abs(a - x) < pinGapX && abs(b - y) < pinGapY }) continue
                        anchors += x to y
                        add(chart)
                        if (size == 8) break
                    }
                }
            }
        }
        user?.let { country ->
            val v = remember(country) { GlobeVector.at(country) }
            Box(
                Modifier.offset {
                    val r = rotation.value
                    if (r.depth(v.x, v.y, v.z) <= 0.04f) return@offset IntOffset(-100, -100)
                    IntOffset((centerX + r.x(v.x, v.y) * radius - 5.dp.toPx()).roundToInt(),
                        (centerY - r.y(v.x, v.y, v.z) * radius - 5.dp.toPx()).roundToInt())
                }.size(10.dp).clip(CircleShape).background(MapPeach),
            )
        }
        visible.forEach { chart ->
            val point = candidates.getValue(chart)
            val name = chart.country.name
            val tap = if (onCountry == null) Modifier else Modifier.clickable { onCountry(chart.country) }
            Column(
                Modifier.offset {
                    val r = rotation.value
                    IntOffset((centerX + r.x(point.x, point.y) * radius - 36.dp.toPx()).roundToInt(),
                        (centerY - r.y(point.x, point.y, point.z) * radius - 24.dp.toPx()).roundToInt())
                }.size(width = 72.dp, height = 66.dp).then(tap).semantics { contentDescription = name },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                    AsyncImage(
                        model = chart.entry.artworkUrl.ifBlank { null },
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(42.dp).clip(CircleShape).background(Color(0xFF26321F))
                            .border(1.5.dp, Color.White, CircleShape),
                    )
                    Text(
                        chart.entry.rank.toString(), fontFamily = InterFontFamily, fontSize = 12.sp,
                        fontWeight = FontWeight.Bold, color = palette.pillActiveText,
                        modifier = Modifier.align(Alignment.TopEnd).clip(CircleShape).background(palette.pillActiveBg)
                            .size(17.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    )
                }
                if (onCountry != null) {
                    Text(name, color = palette.primary, fontFamily = InterFontFamily, fontSize = 12.sp,
                        modifier = Modifier.clip(CircleShape).background(palette.card)
                            .padding(horizontal = 4.dp),
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}
