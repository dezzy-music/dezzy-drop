package com.mochyy.mochymusic.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.ui.theme.LocalAppPalette
import com.mochyy.mochymusic.utils.NetworkConnectivityObserver
import kotlinx.coroutines.delay
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapLibreMapOptions
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression.get
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.PropertyFactory.circleColor
import org.maplibre.android.style.layers.PropertyFactory.circleRadius
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeColor
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeWidth
import org.maplibre.android.style.layers.PropertyFactory.textAllowOverlap
import org.maplibre.android.style.layers.PropertyFactory.textColor
import org.maplibre.android.style.layers.PropertyFactory.textField
import org.maplibre.android.style.layers.PropertyFactory.textFont
import org.maplibre.android.style.layers.PropertyFactory.textSize
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.Point

internal data class VectorMapPin(val id: String, val latitude: Double, val longitude: Double, val label: String)
internal data class VectorMapFocus(val latitude: Double, val longitude: Double, val zoom: Double)

private const val PinSource = "dezzy-points"
private const val PinCircles = "dezzy-point-circles"

@Composable
internal fun OpenVectorMap(
    pins: List<VectorMapPin>,
    focus: VectorMapFocus,
    modifier: Modifier = Modifier,
    interactive: Boolean = true,
    maximumZoom: Double = 17.0,
    onPin: (String) -> Unit = {},
) {
    val context = LocalContext.current
    val network = remember(context) { NetworkConnectivityObserver(context) }
    DisposableEffect(network) { onDispose { runCatching { network.unregister() } } }
    val connected by network.networkStatus.collectAsState(initial = network.isCurrentlyConnected())
    val palette = LocalAppPalette.current
    val uriHandler = LocalUriHandler.current
    Box(modifier) {
        if (connected) {
            val style = if (palette.isDark) "dark" else "positron"
            VectorMapView(pins, focus, style, interactive, maximumZoom, onPin)
        } else {
            Text(stringResource(R.string.open_map_unavailable), modifier = Modifier.align(Alignment.Center))
        }
        Text(
            "© OpenStreetMap contributors · OpenFreeMap",
            style = MaterialTheme.typography.labelSmall,
            color = palette.primary,
            modifier = Modifier.align(Alignment.BottomEnd).background(palette.page)
                .clickable { uriHandler.openUri("https://www.openstreetmap.org/copyright") }
                .padding(horizontal = 6.dp, vertical = 3.dp),
        )
    }
}

@Composable
private fun VectorMapView(
    pins: List<VectorMapPin>,
    focus: VectorMapFocus,
    styleName: String,
    interactive: Boolean,
    maximumZoom: Double,
    onPin: (String) -> Unit,
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val currentOnPin by rememberUpdatedState(onPin)
    val view = remember(context, lifecycle) {
        runCatching {
            MapLibre.getInstance(context.applicationContext)
            MapView(context, MapLibreMapOptions.createFromAttributes(context).textureMode(true)).apply { onCreate(null) }
        }.getOrNull()
    }
    var map by remember(view) { mutableStateOf<MapLibreMap?>(null) }
    var loaded by remember(view, styleName) { mutableStateOf<Style?>(null) }
    var failed by remember(view, styleName) { mutableStateOf(view == null) }

    DisposableEffect(view, lifecycle) {
        if (view != null) {
            var started = false
            var resumed = false
            fun synchronize() {
                val state = lifecycle.currentState
                if (!resumed && state.isAtLeast(Lifecycle.State.RESUMED)) {
                    if (!started) {
                        view.onStart()
                        started = true
                    }
                    view.onResume()
                    resumed = true
                }
                if (resumed && !state.isAtLeast(Lifecycle.State.RESUMED)) {
                    view.onPause()
                    resumed = false
                }
                if (started && !state.isAtLeast(Lifecycle.State.STARTED)) {
                    view.onStop()
                    started = false
                }
                if (!started && state.isAtLeast(Lifecycle.State.STARTED)) {
                    view.onStart()
                    started = true
                }
            }
            val observer = LifecycleEventObserver { _, _ -> synchronize() }
            lifecycle.addObserver(observer)
            synchronize()
            view.getMapAsync { map = it }
            onDispose {
                lifecycle.removeObserver(observer)
                if (resumed) view.onPause()
                if (started) view.onStop()
                view.onDestroy()
            }
        } else onDispose {}
    }

    LaunchedEffect(map, interactive, maximumZoom) {
        map?.apply {
            setMaxZoomPreference(maximumZoom)
            uiSettings.apply {
                setAllGesturesEnabled(interactive)
                isRotateGesturesEnabled = false
                isTiltGesturesEnabled = false
                isLogoEnabled = false
                isAttributionEnabled = false
                isCompassEnabled = false
            }
        }
    }
    DisposableEffect(map, interactive) {
        val controller = map
        if (controller != null && interactive) {
            val click = MapLibreMap.OnMapClickListener { point ->
                val screen = controller.projection.toScreenLocation(point)
                val id = controller.queryRenderedFeatures(screen, PinCircles).firstOrNull()?.getStringProperty("id")
                if (id != null) currentOnPin(id)
                id != null
            }
            controller.addOnMapClickListener(click)
            onDispose { controller.removeOnMapClickListener(click) }
        } else onDispose {}
    }
    DisposableEffect(view, map, styleName) {
        val controller = map
        if (view != null && controller != null) {
            var active = true
            var triedLiberty = false
            val loadedCallback = Style.OnStyleLoaded { style ->
                if (active) {
                    style.addSource(GeoJsonSource(PinSource))
                    style.addLayer(CircleLayer(PinCircles, PinSource).withProperties(
                        circleColor(0xFF17694C.toInt()), circleRadius(15f),
                        circleStrokeColor(android.graphics.Color.WHITE), circleStrokeWidth(1.5f),
                    ))
                    style.addLayer(SymbolLayer("dezzy-point-labels", PinSource).withProperties(
                        textField(get("label")), textSize(11f), textColor(android.graphics.Color.WHITE),
                        textFont(arrayOf("Noto Sans Regular")), textAllowOverlap(true),
                    ))
                    loaded = style
                    failed = false
                }
            }
            fun load(name: String) {
                val builder = Style.Builder().fromUri("https://tiles.openfreemap.org/styles/$name")
                controller.setStyle(builder, loadedCallback)
            }
            val failure = MapView.OnDidFailLoadingMapListener {
                if (active && !triedLiberty && loaded == null) {
                    triedLiberty = true
                    load("liberty")
                } else if (active && loaded == null) {
                    failed = true
                }
            }
            view.addOnDidFailLoadingMapListener(failure)
            load(styleName)
            onDispose {
                active = false
                view.removeOnDidFailLoadingMapListener(failure)
            }
        } else onDispose {}
    }

    LaunchedEffect(map, styleName, loaded) {
        if (map != null && loaded == null) {
            delay(15_000)
            failed = true
        }
    }
    LaunchedEffect(loaded, pins) {
        val features = pins.map { pin ->
            Feature.fromGeometry(Point.fromLngLat(pin.longitude, pin.latitude)).apply {
                addStringProperty("id", pin.id)
                addStringProperty("label", pin.label)
            }
        }
        loaded?.getSourceAs<GeoJsonSource>(PinSource)?.setGeoJson(FeatureCollection.fromFeatures(features))
    }
    LaunchedEffect(map, focus) {
        map?.moveCamera(CameraUpdateFactory.newLatLngZoom(LatLng(focus.latitude, focus.longitude), focus.zoom))
    }
    Box(Modifier.fillMaxSize()) {
        if (view != null) AndroidView(factory = { view }, modifier = Modifier.fillMaxSize())
        if (failed) {
            Text(
                stringResource(R.string.open_map_unavailable),
                modifier = Modifier.align(Alignment.Center).background(LocalAppPalette.current.page).padding(8.dp),
            )
        }
    }
}

