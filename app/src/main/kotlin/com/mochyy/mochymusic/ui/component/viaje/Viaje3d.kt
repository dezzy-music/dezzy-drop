/*
 * Dezzy Project Original (2026)
 * Dezzy (github.com/dezzy-music)
 * Licensed Under GPL-3.0 | see git history for contributors
 */

// Viaje3d.kt: the 3D picture behind the Roulette and Song DNA (assets/viaje3d). The page only draws: every text and button on top
// belongs to Compose. Covers are handed to the page from here, so it never touches the internet by itself.

package com.mochyy.mochymusic.ui.component.viaje

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.constants.DisableBlurKey
import com.mochyy.mochymusic.ui.component.LocalSceneGlass
import com.mochyy.mochymusic.ui.component.barsBottomPadding
import com.mochyy.mochymusic.ui.theme.LookTheme
import com.mochyy.mochymusic.utils.rememberPreference
import com.mochyy.mochymusic.ui.utils.resize
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.resume

private const val Host = "appassets.androidplatform.net"

/** The three looks of the 3D: over black, over white, or over the person's wallpaper. */
internal enum class ViajeLook(val key: String) { Dark("o"), Light("c"), Clear("t") }

internal enum class ViajePhase { Loading, Ready, Failed }

@Stable
internal class Viaje3dState {
    /** cover address of each id the page may ask for */
    val covers = ConcurrentHashMap<String, String>()
    var phase by mutableStateOf(ViajePhase.Loading)
        internal set
    internal var web: WebView? = null

    /** Tells the page something, e.g. `caja(2)`; ignored until it is ready. */
    fun call(js: String) {
        if (phase == ViajePhase.Ready) web?.evaluateJavascript("V.$js", null)
    }

    /** Asks the page for a value (as JSON text); null when it can't answer. */
    suspend fun ask(js: String): String? {
        val view = web ?: return null
        if (phase != ViajePhase.Ready) return null
        return withTimeoutOrNull(6000) {
            suspendCancellableCoroutine { next -> view.evaluateJavascript("V.$js") { if (next.isActive) next.resume(it?.takeIf { v -> v != "null" }) } }
        }
    }
}

@Composable
internal fun rememberViaje3d(): Viaje3dState = remember { Viaje3dState() }

/** Whether the page can show its blurred glass behind the bars: not before it is drawn, nor when the person turned blurs off. */
@Composable
internal fun viajeGlass(state: Viaje3dState): Boolean {
    val (blurOff) = rememberPreference(DisableBlurKey, defaultValue = false)
    return state.phase == ViajePhase.Ready && !blurOff && !LookTheme.noBlur
}

/**
 * [mode] is the name of one of the scene files in assets/viaje3d. With [reduced] the page shows still pictures instead of movement.
 * [foot] = how much of the bottom the scene leaves free: it is framed above it and only goes on behind the bars.
 * [glass] = the page reaches the bottom of the screen and blurs itself behind the mini player and the tabs.
 */
@Composable
internal fun Viaje3d(mode: String, state: Viaje3dState, look: ViajeLook, reduced: Boolean, modifier: Modifier = Modifier, foot: Dp = 0.dp, glass: Boolean = false) {
    if (state.phase == ViajePhase.Failed) return
    val blurred = glass && viajeGlass(state)
    val bars = if (glass) barsBottomPadding() else 0.dp
    LaunchedEffect(state.phase, foot) { state.call("pie(${foot.value})") }
    LaunchedEffect(state.phase, blurred, bars) { state.call("vidrio(${if (blurred) bars.value else 0f})") }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle, state) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                state.call("pausa(true)")
                state.web?.onPause()
            } else if (event == Lifecycle.Event.ON_START) {
                state.web?.onResume()
                state.call("pausa(false)")
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    // while this picture is alive the bars above don't blur a copy of it: drawing it twice in a frame closed the app
    val backdrops = LocalSceneGlass.current
    DisposableEffect(backdrops) {
        backdrops.forEach { it.liveScenes.intValue++ }
        onDispose { backdrops.forEach { it.liveScenes.intValue-- } }
    }
    DisposableEffect(backdrops, blurred) {
        if (blurred) backdrops.forEach { it.clearScenes.intValue++ }
        onDispose { if (blurred) backdrops.forEach { it.clearScenes.intValue-- } }
    }
    val opened = remember { look }
    LaunchedEffect(look, state.phase) {
        if (state.phase == ViajePhase.Ready && look != opened) state.call("tema('${look.key}')")
    }
    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            val app = ctx.applicationContext
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
            fun fail(view: WebView) {
                state.web = null
                state.phase = ViajePhase.Failed
                scope.cancel()
                (view.parent as? ViewGroup)?.removeView(view)
                view.destroy()
            }
            WebView(ctx).apply {
                state.web = this
                tag = scope
                layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                setBackgroundColor(0)
                isFocusable = false
                isVerticalScrollBarEnabled = false
                isHorizontalScrollBarEnabled = false
                overScrollMode = View.OVER_SCROLL_NEVER
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                with(settings) {
                    javaScriptEnabled = true
                    allowFileAccess = false
                    allowContentAccess = false
                    setSupportZoom(false)
                    textZoom = 100
                }
                webViewClient = object : WebViewClient() {
                    override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse =
                        serve(app, scope, state, request)

                    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean = true

                    override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                        if (request.isForMainFrame) state.phase = ViajePhase.Failed
                    }

                    override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                        fail(view)
                        return true
                    }
                }
                webChromeClient = object : WebChromeClient() {
                    // the page reports how it went in its title: "listo" (ready) or "mal" (this phone can't draw it)
                    override fun onReceivedTitle(view: WebView, title: String?) {
                        when (title) {
                            "listo" -> state.phase = ViajePhase.Ready
                            "mal" -> state.phase = ViajePhase.Failed
                        }
                    }
                }
                loadUrl("https://$Host/viaje3d/index.html?m=$mode&t=${opened.key}&r=${if (reduced) 1 else 0}&p=${foot.value}")
            }
        },
        onRelease = { view ->
            (view.tag as? CoroutineScope)?.cancel()
            if (state.web === view) {
                state.web = null
                if (state.phase == ViajePhase.Ready) state.phase = ViajePhase.Loading
                view.retire()
            }
        },
    )
}

/** Puts a web view away: hidden at once, and only destroyed when the frames that were still drawing it are over. */
internal fun WebView.retire() {
    visibility = View.INVISIBLE
    stopLoading()
    onPause()
    Handler(Looper.getMainLooper()).postDelayed({ destroy() }, 500)
}

/** Everything the page asks for is answered here; anything not on the list gets an empty 403. */
private fun serve(context: Context, scope: CoroutineScope, state: Viaje3dState, request: WebResourceRequest): WebResourceResponse {
    val url = request.url
    val path = url.path.orEmpty()
    if (request.method != "GET" || url.scheme != "https" || url.host != Host || path.contains("..")) return empty(403, "Forbidden")
    return try {
        when {
            path.startsWith("/viaje3d/") || path.startsWith("/dj3d/lib/") -> {
                val mime = when (path.substringAfterLast('.')) {
                    "js", "mjs" -> "text/javascript"
                    "html" -> "text/html"
                    "png" -> "image/png"
                    "webp" -> "image/webp"
                    "json" -> "application/json"
                    else -> "application/octet-stream"
                }
                answer(mime, if (mime.startsWith("text/")) "utf-8" else null, context.assets.open(path.removePrefix("/")))
            }
            path == "/letra.ttf" -> answer("font/ttf", null, context.resources.openRawResource(R.font.inter_extrabold))
            path.startsWith("/portada/") -> {
                val id = url.lastPathSegment ?: return empty(404, "Not Found")
                val size = url.getQueryParameter("s")?.toIntOrNull()?.coerceIn(64, 720) ?: 320
                // fetched in the background so twelve covers arrive together instead of one after the other
                answer("image/jpeg", null, LaterStream(scope.async { cover(context, state.covers[id], id, size) }))
            }
            else -> empty(403, "Forbidden")
        }
    } catch (e: Exception) {
        empty(404, "Not Found")
    }
}

private suspend fun cover(context: Context, address: String?, id: String, size: Int): ByteArray {
    val bitmap = address?.let {
        withTimeoutOrNull(12_000) {
            runCatching {
                context.imageLoader.execute(ImageRequest.Builder(context).data(it.resize(size, size)).size(size, size).allowHardware(false).build())
                    .image?.toBitmap()
            }.getOrNull()
        }
    }?.let { squared(it, size, bars = "i.ytimg.com" in address) } ?: madeUpCover(id, size)
    return ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.JPEG, 88, it) }.toByteArray()
}

/** The middle square of a cover; [bars] = a video thumbnail, which comes with black bands above and below. */
private fun squared(source: Bitmap, size: Int, bars: Boolean): Bitmap {
    val side = minOf(source.width, if (bars && source.width * 3 == source.height * 4) source.height * 3 / 4 else source.height)
    if (side <= 0) return source
    val cut = Bitmap.createBitmap(source, (source.width - side) / 2, (source.height - side) / 2, side, side)
    return if (side > size) Bitmap.createScaledBitmap(cut, size, size, true) else cut
}

/** A song without a cover (or without internet) gets two colours of its own, always the same ones. */
private fun madeUpCover(id: String, size: Int): Bitmap {
    val hue = (id.hashCode().mod(360)).toFloat()
    val a = android.graphics.Color.HSVToColor(floatArrayOf(hue, 0.6f, 0.8f))
    val b = android.graphics.Color.HSVToColor(floatArrayOf((hue + 70f) % 360f, 0.65f, 0.4f))
    return Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).also {
        val paint = Paint().apply { shader = LinearGradient(0f, 0f, size.toFloat(), size.toFloat(), a, b, Shader.TileMode.CLAMP) }
        Canvas(it).drawRect(0f, 0f, size.toFloat(), size.toFloat(), paint)
    }
}

/** Bytes that are still on their way: whoever reads waits for them. */
private class LaterStream(private val bytes: Deferred<ByteArray>) : InputStream() {
    private val ready by lazy { ByteArrayInputStream(runCatching { runBlocking { bytes.await() } }.getOrDefault(ByteArray(0))) }

    override fun read(): Int = ready.read()

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int = ready.read(buffer, offset, length)

    override fun available(): Int = ready.available()
}

private fun answer(mime: String, charset: String?, input: InputStream) =
    WebResourceResponse(mime, charset, 200, "OK", mapOf("Cache-Control" to "no-store"), input)

private fun empty(code: Int, reason: String) = WebResourceResponse("text/plain", "utf-8", code, reason, emptyMap(), ByteArrayInputStream(ByteArray(0)))
