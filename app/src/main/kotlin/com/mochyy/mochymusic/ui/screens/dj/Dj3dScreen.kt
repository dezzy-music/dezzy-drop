// Dj3dScreen.kt: the 3D DJ. A WebView runs the page in assets/dj3d; this file is its small bridge.
// Any failure of the page sends the person to the old DjScreen.
@file:OptIn(androidx.media3.common.util.UnstableApi::class, kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package com.mochyy.mochymusic.ui.screens.dj

import android.annotation.SuppressLint
import android.content.pm.ActivityInfo
import android.graphics.Color as AndroidColor
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.view.ViewGroup
import android.webkit.RenderProcessGoneDetail
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.widget.Toast
import android.webkit.WebViewClient
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.viewinterop.AndroidView
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.navigation.NavController
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.mochyy.mochymusic.LocalHideMusicMiniPlayer
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.dj.DjModels
import com.mochyy.mochymusic.dj.DjPhase
import com.mochyy.mochymusic.dj.DjState
import com.mochyy.mochymusic.ui.component.LocalZoomOutOverlayState
import com.mochyy.mochymusic.ui.component.viaje.retire
import com.mochyy.mochymusic.ui.player.findActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream

private const val Origin = "https://appassets.androidplatform.net"
private const val PageUrl = "$Origin/dj3d/index.html"
private const val ReadyTimeoutMs = 25_000L

@Composable
fun Dj3dScreen(navController: NavController, viewModel: Dj3dViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val canBridge = remember { WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER) }
    var fallback by remember { mutableStateOf(!canBridge) }
    val hideMini = LocalHideMusicMiniPlayer.current
    // null while the keys are being read; coming back from the settings page reads them again
    var keysOk by remember { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(Unit) { keysOk = viewModel.keys().let { (guion, voz) -> guion && voz } }

    // the 3D page hides the mini player and the bottom bar; the old screen and the keys page bring them back
    val fullPage = !fallback && keysOk != false
    DisposableEffect(fullPage) {
        hideMini.value = fullPage
        onDispose { hideMini.value = false }
    }

    // no keys, no DJ: neither the 3D one nor the old one opens without them
    when (keysOk) {
        null -> {
            Box(Modifier.fillMaxSize().background(Color.Black))
            return
        }
        false -> {
            DjKeyGate(onBack = { navController.navigateUp() }, onEnter = { keysOk = true })
            return
        }
        true -> Unit
    }

    if (fallback) {
        DjScreen(navController = navController)
        return
    }

    // the page works out its height once, so the phone stays upright while it is here
    DisposableEffect(Unit) {
        val activity = context.findActivity()
        val before = activity?.requestedOrientation
        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        onDispose { if (before != null) activity.requestedOrientation = before }
    }

    // songs come through the player service: wait for it instead of opening a DJ without music
    if (LocalPlayerConnection.current == null) return
    Dj3dPage(navController, viewModel, onFail = { fallback = true })
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun Dj3dPage(navController: NavController, vm: Dj3dViewModel, onFail: () -> Unit) {
    val context = LocalContext.current
    val pc = LocalPlayerConnection.current
    val sheets = LocalZoomOutOverlayState.current
    val scope = rememberCoroutineScope()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val density = LocalDensity.current
    val failNow by rememberUpdatedState(onFail)
    val web = remember { arrayOfNulls<WebView>(1) }
    var size by remember { mutableStateOf(IntSize.Zero) }
    var ready by remember { mutableStateOf(false) }
    // the host: the phone's own player and DjSession do the work, so it goes on outside this screen; the page only shows it
    var host by remember { mutableStateOf(vm.session.state.value.let { it.active || it.askingTaste || it.phase == DjPhase.GENERATING }) }
    var resumes by remember { mutableStateOf(0) }

    fun post(o: JSONObject) {
        web[0]?.evaluateJavascript("window.dezzy($o)", null)
    }

    fun sendKeys() {
        scope.launch {
            val (guion, voz) = vm.keys()
            post(JSONObject().put("t", "claves").put("guion", guion).put("voz", voz))
        }
    }

    fun sendList(items: org.json.JSONArray, fresh: Boolean) {
        post(JSONObject().put("t", "lista").put("canciones", items).put("nueva", fresh))
    }

    // ---- who is sounding: the app's player keeps going until a deck has the same song ready at the same second ----
    val hand = remember { DeckHandOver() }

    /** leaving the decks: the app's player goes on with the song they were playing, from where it was */
    fun giveBack() {
        val connection = pc ?: return
        val deck = hand.leave(System.currentTimeMillis()) ?: return
        val player = connection.player
        val index = (0 until player.mediaItemCount).firstOrNull { player.getMediaItemAt(it).mediaId == deck.id }
        if (index != null) {
            player.seekTo(index, deck.positionMs)
        } else {
            val item = vm.songOf(deck.id) ?: return
            val at = if (player.mediaItemCount == 0) 0 else player.currentMediaItemIndex + 1
            player.addMediaItem(at, item)
            player.seekTo(at, deck.positionMs)
        }
        if (player.playbackState == Player.STATE_IDLE) player.prepare()
        connection.playHere()
    }

    // ---- audio focus: held only while the page is making sound ----
    val audio = remember { context.getSystemService(AudioManager::class.java) }
    var focus by remember { mutableStateOf<AudioFocusRequest?>(null) }
    var focusHeld by remember { mutableStateOf(false) }
    val onFocusChange = remember {
        AudioManager.OnAudioFocusChangeListener { change ->
            if (change == AudioManager.AUDIOFOCUS_LOSS || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
                focusHeld = false
                post(JSONObject().put("t", "callaMusica"))
            }
        }
    }
    fun takeFocus() {
        if (focusHeld || audio == null) return
        focusHeld = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build(),
                )
                .setOnAudioFocusChangeListener(onFocusChange)
                .build()
            focus = request
            audio.requestAudioFocus(request) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        } else {
            @Suppress("DEPRECATION")
            audio.requestAudioFocus(onFocusChange, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN) ==
                AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        }
    }
    fun dropFocus() {
        if (audio == null) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            focus?.let { audio.abandonAudioFocusRequest(it) }
        } else {
            @Suppress("DEPRECATION")
            audio.abandonAudioFocus(onFocusChange)
        }
        focus = null
        focusHeld = false
    }

    // ---- file chooser: the page asks for songs, a .vrm character or a picture ----
    var chooser by remember { mutableStateOf<ValueCallback<Array<Uri>>?>(null) }
    var chooserIsVrm by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        val callback = chooser
        chooser = null
        if (callback == null) return@rememberLauncherForActivityResult
        if (uris.isEmpty()) {
            callback.onReceiveValue(null)
            return@rememberLauncherForActivityResult
        }
        if (!chooserIsVrm) {
            callback.onReceiveValue(uris.toTypedArray())
            return@rememberLauncherForActivityResult
        }
        scope.launch {
            val ok = withContext(Dispatchers.IO) { DjModels.importMine(context, uris.first()) }
            callback.onReceiveValue(if (ok) arrayOf(uris.first()) else null)
            if (!ok) Toast.makeText(context, R.string.dj_models_bad, Toast.LENGTH_LONG).show()
        }
    }

    // pictures come from the gallery, not from the files app
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        chooser?.onReceiveValue(uri?.let { arrayOf(it) })
        chooser = null
    }

    fun startConsole() {
        val player = pc?.player ?: return
        scope.launch {
            val items = runCatching { vm.firstList(player) }.getOrNull() ?: return@launch
            if (host) return@launch
            val casting = pc.service.castConnectionHandler?.isCasting?.value == true
            post(
                JSONObject().put("t", "lista").put("canciones", items).put("nueva", true)
                    .put("actual", if (casting) "" else player.currentMediaItem?.mediaId.orEmpty())
                    .put("viva", pc.isPlaying.value),
            )
        }
    }

    // ---- messages from the page ----
    fun onPageMessage(raw: String) {
        val msg = runCatching { JSONObject(raw) }.getOrNull() ?: return
        when (msg.optString("t")) {
            "listo" -> {
                ready = true
                sendKeys()
                if (!host) startConsole()
                scope.launch {
                    val hay = withContext(Dispatchers.IO) { DjModels.portraitFolder(context) != null }
                    post(JSONObject().put("t", "retrato").put("id", DjModels.state.value.active).put("hay", hay))
                }
            }
            "retrato" -> scope.launch(Dispatchers.IO) { DjModels.savePortrait(context, msg) }
            "locutor" -> {
                val connection = pc ?: return
                if (msg.optBoolean("v")) {
                    dropFocus()
                    // the decks give your song back at the same second, and the host talks over it
                    if (hand.held) giveBack() else hand.forget()
                    host = true
                    if (!vm.session.state.value.active) vm.session.start(connection)
                } else if (host) {
                    host = false
                    vm.session.cancelTaste()
                    vm.session.stop()
                    startConsole()
                }
            }
            // a deck has the song you are hearing ready and asks where it goes
            "entrega" -> {
                val player = pc?.player ?: return
                val id = msg.optString("id")
                if (host || player.currentMediaItem?.mediaId != id) {
                    if (!host) startConsole()
                    return
                }
                val sounding = player.isPlaying
                post(
                    JSONObject().put("t", "toma").put("id", id).put("pos", player.currentPosition)
                        .put("at", System.currentTimeMillis()).put("suena", sounding)
                        // it was sounding when you came in and you paused it: it stays paused
                        .put("quieta", !sounding && hand.wasSounding),
                )
            }
            "tomada" -> {
                hand.take()
                pc?.player?.pause()
            }
            "va" -> hand.at(msg.optString("id").take(200), msg.optLong("pos"), msg.optLong("at"))
            "salta" -> if (host) vm.session.skipSong()
            "pregunta" -> if (host) when (val k = msg.optString("k").take(30)) {
                "otra" -> vm.session.skipSong()
                "menos" -> vm.session.talkMore(false)
                "mas" -> vm.session.talkMore(true)
                else -> vm.session.ask(k)
            }
            "falla" -> failNow()
            "volver" -> navController.navigateUp()
            "pedir" -> sheets.showDjRequestSheet(null) { text ->
                when {
                    !host -> post(JSONObject().put("t", "texto").put("x", text))
                    pc == null -> Unit
                    vm.session.state.value.askingTaste -> vm.session.answerTaste(text, pc)
                    else -> vm.session.request(text, pc)
                }
            }
            "musica" -> {
                val text = msg.optString("x").take(300)
                scope.launch {
                    // an empty list tells the page to say that nothing was found
                    val items = runCatching { vm.forText(text) }.getOrNull() ?: org.json.JSONArray()
                    sendList(items, true)
                }
            }
            "mas" -> scope.launch {
                val items = runCatching { vm.more() }.getOrNull() ?: org.json.JSONArray()
                sendList(items, false)
            }
            "parecidas" -> {
                val id = msg.optString("id").take(200)
                scope.launch {
                    val items = runCatching { vm.similarTo(id) }.getOrNull() ?: return@launch
                    post(JSONObject().put("t", "lista").put("canciones", items).put("nueva", false).put("para", id))
                }
            }
            "claves" -> navController.navigate("dj_settings")
            "suena" -> if (msg.optBoolean("v")) {
                // started by hand on the decks: only one of the two sounds
                if (!hand.held) {
                    hand.take()
                    if (pc?.isPlaying?.value == true) pc.pauseHere()
                }
                takeFocus()
            } else {
                hand.quiet()
                dropFocus()
            }
            "personajeMalo" -> if (DjModels.dropBroken(context)) {
                Toast.makeText(context, R.string.dj_models_bad, Toast.LENGTH_LONG).show()
            }
            "di" -> {
                val ask = Dj3dVoiceAsk(
                    n = msg.optInt("n"),
                    k = msg.optString("k").take(30),
                    ia = msg.optBoolean("ia"),
                    frase = msg.optString("frase").take(400),
                    titulo = msg.optString("titulo").take(150),
                    artista = msg.optString("artista").take(150),
                    bpm = msg.optInt("bpm"),
                    genero = msg.optString("genero").take(60),
                    animo = msg.optString("animo").take(80),
                    idioma = msg.optString("idioma").take(5),
                )
                scope.launch {
                    val answer = runCatching { vm.voice(ask) }.getOrNull()
                        ?: JSONObject().put("t", "voz").put("n", ask.n)
                    post(answer)
                }
            }
        }
    }
    val messageHandler by rememberUpdatedState(::onPageMessage)

    // ---- the host's words and song, told to the page while it is ready ----
    LaunchedEffect(pc, host, ready, resumes) {
        val connection = pc ?: return@LaunchedEffect
        if (!host || !ready) return@LaunchedEffect
        var began = false
        combine(vm.session.state, connection.service.playerFlow.flatMapLatest { it?.let(::onAir) ?: emptyFlow() }) { state, air -> state to air }
            .collect { (state, air) ->
                val busy = state.phase == DjPhase.GENERATING || state.askingTaste
                began = began || state.active || busy
                val item = air.item?.takeIf { state.active }
                item?.let(vm::showing)
                post(hostMessage(state, item, air.playing && state.active, vm.session.voicePositionMs()))
                // it ended by itself or never started: the decks come back
                if (!state.active && !busy && began) post(JSONObject().put("t", "locFin"))
            }
    }

    // ---- coming in never pauses: only one of the two sounds, and the last one you started wins ----
    LaunchedEffect(pc, host) {
        val connection = pc ?: return@LaunchedEffect
        if (host) return@LaunchedEffect
        connection.isPlaying.collect { playing ->
            if (!playing) return@collect
            if (hand.held && hand.settled()) {
                hand.forget()
                post(JSONObject().put("t", "callaMusica"))
            } else if (!hand.held) {
                hand.wasSounding = true
            }
        }
    }

    // ---- the player went on to another song before a deck took it: the decks get that one ready ----
    LaunchedEffect(pc, host, ready) {
        val connection = pc ?: return@LaunchedEffect
        if (host || !ready) return@LaunchedEffect
        connection.service.playerFlow.flatMapLatest { it?.let(::onAir) ?: emptyFlow() }
            .map { it.item?.mediaId }
            .distinctUntilChanged()
            .drop(1)
            .collectLatest {
                delay(600)
                if (!hand.held) startConsole()
            }
    }

    // ---- pause with the screen, and read the keys again when coming back from settings ----
    var back by remember { mutableStateOf(false) }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> {
                    // out of the screen or locked: the music goes on in the app's player
                    if (hand.sounding) {
                        dropFocus()
                        post(JSONObject().put("t", "cede"))
                        giveBack()
                        back = true
                    }
                    post(JSONObject().put("t", "pausa"))
                    web[0]?.onPause()
                }
                Lifecycle.Event.ON_RESUME -> {
                    web[0]?.onResume()
                    post(JSONObject().put("t", "sigue"))
                    if (ready) sendKeys()
                    if (back && ready && !host) startConsole()
                    back = false
                    // the words have moved on while the page was away
                    resumes++
                }
                else -> {}
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            dropFocus()
            giveBack()
            chooser?.onReceiveValue(null)
            chooser = null
        }
    }

    // ---- if the page never says it is ready ----
    LaunchedEffect(Unit) {
        delay(ReadyTimeoutMs)
        if (!ready) failNow()
    }

    // the page is laid out in 380 css pixels across, so the bars are given in that scale
    val widthDp = size.width / density.density
    val scale = if (widthDp > 0f) 380f / widthDp else 1f
    val sup = with(density) { WindowInsets.statusBars.getTop(density).toDp().value } * scale
    val inf = with(density) { WindowInsets.navigationBars.getBottom(density).toDp().value } * scale
    LaunchedEffect(sup, inf, size) {
        web[0]?.evaluateJavascript(
            "document.documentElement.style.setProperty('--sup','${sup}px');" +
                "document.documentElement.style.setProperty('--inf','${inf}px')",
            null,
        )
    }

    val description = stringResource(R.string.dj3d_description)
    Box(Modifier.fillMaxSize().background(Color.Black).onSizeChanged { size = it }) {
        if (size.width > 0 && size.height > 0) {
            // same care as the other 3D pages: the bars don't blur a copy of it while it is alive
            val backdrops = com.mochyy.mochymusic.ui.component.LocalSceneGlass.current
            androidx.compose.runtime.DisposableEffect(backdrops) {
                backdrops.forEach { it.liveScenes.intValue++ }
                onDispose { backdrops.forEach { it.liveScenes.intValue-- } }
            }
            AndroidView(
                modifier = Modifier.fillMaxSize().semantics { contentDescription = description },
                factory = { ctx ->
                    WebView(ctx).apply {
                        web[0] = this
                        layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                        setBackgroundColor(AndroidColor.BLACK)
                        keepScreenOn = true
                        this.contentDescription = description
                        with(settings) {
                            javaScriptEnabled = true
                            domStorageEnabled = true
                            allowFileAccess = false
                            allowContentAccess = false
                            mediaPlaybackRequiresUserGesture = false
                            setSupportZoom(false)
                        }
                        webViewClient = object : WebViewClient() {
                            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
                                serve(context, vm, pc?.service?.shareDataSourceFactory(), request)

                            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean = true

                            override fun onPageFinished(view: WebView, url: String?) {
                                view.evaluateJavascript(
                                    "document.documentElement.style.setProperty('--sup','${sup}px');" +
                                        "document.documentElement.style.setProperty('--inf','${inf}px')",
                                    null,
                                )
                            }

                            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: android.webkit.WebResourceError) {
                                if (request.isForMainFrame) failNow()
                            }

                            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                                web[0] = null
                                (view.parent as? ViewGroup)?.removeView(view)
                                view.destroy()
                                failNow()
                                return true
                            }
                        }
                        webChromeClient = object : WebChromeClient() {
                            override fun onShowFileChooser(
                                view: WebView,
                                callback: ValueCallback<Array<Uri>>,
                                params: FileChooserParams,
                            ): Boolean {
                                chooser?.onReceiveValue(null)
                                val accept = params.acceptTypes.joinToString(",")
                                val vrm = accept.contains(".vrm")
                                chooserIsVrm = vrm
                                chooser = callback
                                return try {
                                    if (!vrm && accept.contains("image")) {
                                        gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                    } else {
                                        picker.launch(arrayOf(if (vrm) "*/*" else "audio/*"))
                                    }
                                    true
                                } catch (e: Exception) {
                                    chooser = null
                                    callback.onReceiveValue(null)
                                    true
                                }
                            }
                        }
                        // only the page's own address may talk to the app
                        WebViewCompat.addWebMessageListener(this, "Dezzy", setOf(Origin)) { _, message, _, _, _ ->
                            message.data?.let { messageHandler(it) }
                        }
                        // the page shows its texts in the language chosen in the app (es, en, ru, de, az; English otherwise)
                        loadUrl("$PageUrl?l=${ctx.resources.configuration.locales[0].language}")
                    }
                },
                onRelease = { view ->
                    web[0] = null
                    view.retire()
                },
            )
        }
    }
}

/**
 * Who has the music, the app's player or the decks, and where the decks are.
 * The page reports its song and position twice a second; the rest is worked out from the clock.
 */
internal class DeckHandOver(private val now: () -> Long = System::currentTimeMillis) {
    class Deck(val id: String, val positionMs: Long)

    var held = false
        private set
    var wasSounding = false
    private var takenAt = 0L
    private var id = ""
    private var positionMs = 0L
    private var atMs = 0L

    val sounding: Boolean get() = held && id.isNotEmpty()

    fun take() {
        held = true
        takenAt = now()
    }

    /** the player takes a moment to fall silent after handing the song over */
    fun settled() = now() - takenAt > 900L

    fun at(song: String, position: Long, clock: Long) {
        if (!held) return
        id = song
        positionMs = position
        atMs = clock
    }

    /** the decks stopped: there is nothing to go on with */
    fun quiet() {
        id = ""
    }

    fun forget() {
        held = false
        wasSounding = false
        id = ""
    }

    /** where the player should go on, once; null when the decks were not sounding */
    fun leave(clock: Long): Deck? {
        val deck = if (sounding) Deck(id, positionMs + (clock - atMs).coerceIn(0L, 2_000L)) else null
        forget()
        return deck
    }
}

private data class OnAir(val item: MediaItem?, val playing: Boolean)

/** what the phone's player has on air, only when it changes */
private fun onAir(player: Player): Flow<OnAir> = callbackFlow {
    val listener = object : Player.Listener {
        override fun onEvents(p: Player, events: Player.Events) {
            trySend(OnAir(p.currentMediaItem, p.isPlaying))
        }
    }
    player.addListener(listener)
    trySend(OnAir(player.currentMediaItem, player.isPlaying))
    awaitClose { player.removeListener(listener) }
}.distinctUntilChanged()

private fun hostMessage(state: DjState, item: MediaItem?, playing: Boolean, voiceAt: Long): JSONObject {
    // without internet nothing is spoken: the words are only shown
    val words = state.phase == DjPhase.SPEAKING || state.askingTaste || (state.offline && state.active)
    return JSONObject()
        .put("t", "loc")
        .put("suena", playing)
        .put("habla", words)
        .put("texto", state.script.orEmpty())
        .put("dur", state.voiceDurationMs)
        .put("va", voiceAt)
        .put("id", item?.mediaId.orEmpty())
        .put("n", item?.mediaMetadata?.title?.toString().orEmpty())
        .put("ar", item?.mediaMetadata?.artist?.toString().orEmpty())
        .put("estado", state.status.name)
        .put("error", state.error?.name.orEmpty())
}

/** Everything the page asks for is answered here; anything not on the list gets an empty 403. */
private fun serve(
    context: android.content.Context,
    vm: Dj3dViewModel,
    songSource: DataSource.Factory?,
    request: WebResourceRequest,
): WebResourceResponse {
    val url = request.url
    if (request.method != "GET" || url.scheme != "https" || url.host != "appassets.androidplatform.net") return empty(403, "Forbidden")
    val path = url.path ?: return empty(403, "Forbidden")
    return try {
        when {
            path.startsWith("/dj3d/") -> asset(context, path.removePrefix("/").also { if (it.contains("..")) return empty(403, "Forbidden") })
            path == "/personaje.vrm" -> {
                val mine = DjModels.activeFile(context)
                if (mine != null) stream("application/octet-stream", null, mine.inputStream()) else asset(context, DjModels.builtIn(context, url.getQueryParameter("p")))
            }
            path == "/personaje-incluido.vrm" -> {
                val page = url.getQueryParameter("p")
                DjModels.pagePicked(context, page)
                asset(context, DjModels.builtIn(context, page))
            }
            path.startsWith("/song/") -> song(vm, songSource, url.lastPathSegment)
            path.startsWith("/cover/") -> {
                val cover = url.lastPathSegment?.let { vm.coverStream(it) } ?: return empty(404, "Not Found")
                stream(cover.first, null, cover.second)
            }
            path.startsWith("/voz/") -> {
                val file = url.lastPathSegment?.toIntOrNull()?.let { vm.voices[it] }
                if (file != null && file.isFile) stream("audio/mpeg", null, file.inputStream()) else empty(404, "Not Found")
            }
            else -> empty(403, "Forbidden")
        }
    } catch (e: Exception) {
        empty(404, "Not Found")
    }
}

private fun asset(context: android.content.Context, path: String): WebResourceResponse {
    val input = try {
        context.assets.open(path)
    } catch (e: IOException) {
        return empty(404, "Not Found")
    }
    val ext = path.substringAfterLast('.', "").lowercase()
    val (mime, charset) = when (ext) {
        "js", "mjs" -> "text/javascript" to "utf-8"
        "wasm" -> "application/wasm" to null
        "html" -> "text/html" to "utf-8"
        "json" -> "application/json" to "utf-8"
        "css" -> "text/css" to "utf-8"
        "png" -> "image/png" to null
        else -> "application/octet-stream" to null
    }
    return stream(mime, charset, input)
}

/** the song's bytes the way the player and the beat analysis open it: same address and same cache key */
private fun song(vm: Dj3dViewModel, factory: DataSource.Factory?, id: String?): WebResourceResponse {
    val item = id?.let { vm.sent[it] } ?: return empty(404, "Not Found")
    val uri = item.localConfiguration?.uri ?: return empty(404, "Not Found")
    val key = item.localConfiguration?.customCacheKey?.takeIf { it.isNotBlank() } ?: item.mediaId
    val source = factory?.createDataSource() ?: return empty(404, "Not Found")
    val spec = DataSpec.Builder().setUri(uri).setKey(key).build()
    source.open(spec)
    val input = object : InputStream() {
        override fun read(): Int {
            val one = ByteArray(1)
            return if (read(one, 0, 1) == -1) -1 else one[0].toInt() and 0xff
        }

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
            if (length == 0) 0 else source.read(buffer, offset, length)

        override fun close() {
            runCatching { source.close() }
        }
    }
    return stream("application/octet-stream", null, input)
}

private fun stream(mime: String, charset: String?, input: InputStream) =
    WebResourceResponse(mime, charset, 200, "OK", mapOf("Cache-Control" to "no-store"), input)

private fun empty(code: Int, reason: String) =
    WebResourceResponse("text/plain", "utf-8", code, reason, emptyMap(), ByteArrayInputStream(ByteArray(0)))
