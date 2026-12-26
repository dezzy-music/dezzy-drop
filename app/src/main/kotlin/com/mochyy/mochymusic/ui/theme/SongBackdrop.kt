package com.mochyy.mochymusic.ui.theme

import android.content.Context
import android.graphics.Matrix
import android.view.TextureView
import androidx.compose.animation.Crossfade
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.getSystemService
import androidx.core.graphics.ColorUtils
import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.ExoPlayer
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.backend.CanvasBackend
import com.mochyy.mochymusic.constants.AppFace
import com.mochyy.mochymusic.constants.AppFaceKey
import com.mochyy.mochymusic.constants.CanvasWifiOnlyKey
import com.mochyy.mochymusic.constants.FirmaWallpaperUriKey
import com.mochyy.mochymusic.playback.PlayerConnection
import com.mochyy.mochymusic.ui.player.CanvasArtworkPlayer
import com.mochyy.mochymusic.ui.player.findCanvasCached
import com.mochyy.mochymusic.ui.player.findKeptCanvas
import com.mochyy.mochymusic.ui.player.rememberFallbackBlurredImage
import com.mochyy.mochymusic.utils.DataSaver
import com.mochyy.mochymusic.utils.rememberEnumPreference
import com.mochyy.mochymusic.utils.rememberPreference
import java.io.File
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

/** the song behind the app: what plays, and the canvas found for it. One for the whole app, so the screens in their own window (movies) show the same one */
object SongBackdrop {
    data class Song(val id: String, val title: String, val artist: String, val cover: String?, val durationSec: Int?)

    enum class CanvasStatus { SEARCHING, FOUND, NONE, WAITING_WIFI, NO_MODULE }

    data class Canvas(val songId: String, val status: CanvasStatus, val url: String? = null)

    var song by mutableStateOf<Song?>(null)
        internal set
    var playing by mutableStateOf(false)
        internal set
    var canvas by mutableStateOf<Canvas?>(null)
        internal set

    /** width over height of the canvas on screen, known once its video opens */
    var aspect by mutableStateOf<Float?>(null)
        internal set
}

private const val SquareFrom = 0.8f

internal fun isSquareCanvas(aspect: Float): Boolean = aspect >= SquareFrom

/** Follows the player and looks for each song's canvas, only while the background asks for it. */
@Composable
internal fun SongBackdropFeed(connection: PlayerConnection?) {
    val cfg by CustomBackgroundStore.config.collectAsState()
    if (connection == null || !cfg.followsSong) return
    val context = LocalContext.current
    val metadata by connection.mediaMetadata.collectAsState()
    val playing by connection.isPlaying.collectAsState()
    val wifiOnly by rememberPreference(CanvasWifiOnlyKey, defaultValue = true)
    val hasModule = CanvasBackend.providers.isNotEmpty()

    LaunchedEffect(playing) { SongBackdrop.playing = playing }
    LaunchedEffect(metadata?.id, metadata?.thumbnailUrl, wifiOnly, hasModule) {
        val now = metadata ?: return@LaunchedEffect
        val song = SongBackdrop.Song(
            id = now.id,
            title = now.title,
            artist = now.artists.joinToString { it.name },
            cover = now.thumbnailUrl,
            durationSec = now.duration.takeIf { it > 0 },
        )
        if (SongBackdrop.song?.id != song.id) SongBackdrop.aspect = null
        SongBackdrop.song = song
        fun tell(status: SongBackdrop.CanvasStatus, url: String? = null) {
            SongBackdrop.canvas = SongBackdrop.Canvas(song.id, status, url)
        }
        if (!hasModule) {
            tell(SongBackdrop.CanvasStatus.NO_MODULE)
            return@LaunchedEffect
        }
        tell(SongBackdrop.CanvasStatus.SEARCHING)
        // songs skipped past are never looked up
        delay(LookupSettleMs)
        try {
            val metered = wifiOnly && context.getSystemService<android.net.ConnectivityManager>()?.isActiveNetworkMetered == true
            val saving = metered || DataSaver.isActive(context)
            val found = if (saving) {
                findKeptCanvas(context, song.title, song.artist, song.durationSec)
            } else {
                findCanvasCached(context, song.id, song.title, song.artist, song.durationSec)
            }
            val url = found?.preferredAnimationUrl
            when {
                url != null -> tell(SongBackdrop.CanvasStatus.FOUND, url)
                saving -> tell(SongBackdrop.CanvasStatus.WAITING_WIFI)
                else -> tell(SongBackdrop.CanvasStatus.NONE)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            tell(SongBackdrop.CanvasStatus.NONE)
        }
    }
}

/**
 * The colour the background gives the app, null when it gives none. While the next song's cover is
 * read it keeps the last one, so the app never blinks back to its own accent between two songs.
 */
@Composable
internal fun rememberWallpaperTint(cfg: CustomBackgroundConfig): Color? {
    val on = cfg.shows && cfg.useBgColors && cfg.live != BgLive.NONE
    val url = if (on && cfg.followsSong) SongBackdrop.song?.cover else null
    val fromCover by rememberCoverThemeColor(url)
    val last = remember { arrayOfNulls<Color>(1) }
    if (!on) {
        last[0] = null
        return null
    }
    val now = if (cfg.followsSong) fromCover else cfg.clip?.accentArgb?.let { Color(CoverThemeColor.darken(it)) }
    if (now != null) last[0] = now
    return last[0]
}

/** [tint] as an accent that reads on a dark or a light page */
internal fun accentFrom(tint: Color, dark: Boolean): Color {
    val hsl = FloatArray(3)
    ColorUtils.colorToHSL(tint.toArgb(), hsl)
    // a grey cover stays grey, a real colour gets some life back
    if (hsl[1] > 0.1f) hsl[1] = hsl[1].coerceAtLeast(0.45f)
    hsl[2] = if (dark) 0.76f else 0.38f
    return Color(ColorUtils.HSLToColor(hsl))
}

/** the user's own picture, for the songs without a canvas: each face looks at its own first */
@Composable
internal fun rememberOwnImage(cfg: CustomBackgroundConfig): Any? {
    val (face) = rememberEnumPreference(AppFaceKey, defaultValue = AppFace.DEZZY)
    val firmaUri by rememberPreference(FirmaWallpaperUriKey, defaultValue = "")
    val file = remember(cfg.localFilePath) { cfg.localFilePath?.let(::File)?.takeIf { it.exists() } }
    val uri = firmaUri.takeIf { it.isNotBlank() }
    return if (face == AppFace.FIRMA) uri ?: file else file ?: uri
}

/** The playing song's canvas, or its cover, melting into the next song's. [moving] stops everything when nobody looks. */
@OptIn(ExperimentalAnimationApi::class)
@Composable
internal fun SongBackdropLayer(cfg: CustomBackgroundConfig, moving: Boolean, modifier: Modifier = Modifier) {
    val transition = updateTransition(SongBackdrop.song, label = "songBackdrop")
    transition.Crossfade(
        modifier = modifier.fillMaxSize(),
        animationSpec = tween(MeltMs),
        contentKey = { it?.id },
    ) { song ->
        if (song != null) {
            SongScene(song, cfg, current = SongBackdrop.song?.id == song.id, moving = moving && SongBackdrop.playing)
        }
    }
}

@Composable
private fun SongScene(song: SongBackdrop.Song, cfg: CustomBackgroundConfig, current: Boolean, moving: Boolean) {
    var url by remember { mutableStateOf<String?>(null) }
    var ready by remember { mutableStateOf(false) }
    var aspect by remember { mutableStateOf<Float?>(null) }
    var tones by remember { mutableStateOf<List<Color>>(emptyList()) }
    LaunchedEffect(current) {
        if (!current) return@LaunchedEffect
        // by the time this song's video starts the last one's has gone, so there is only ever one decoder at work
        delay(MeltMs / 3L)
        snapshotFlow { SongBackdrop.canvas }.collect { if (it?.songId == song.id) url = it.url }
    }

    Box(Modifier.fillMaxSize()) {
        val own = if (cfg.coverFallback) null else rememberOwnImage(cfg)
        // while its canvas is being looked for the cover is already there, so there is never an empty moment
        if (own != null) {
            AsyncImage(
                model = own,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            DriftingCover(song.cover, moving = moving && current && !ready)
        }

        val video = url
        if (video != null) {
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val upright = maxHeight > maxWidth * 1.2f
                val square = upright && aspect?.let(::isSquareCanvas) == true
                val shown by animateFloatAsState(if (ready) 1f else 0f, tween(500), label = "canvasMelt")
                val seam = tones.getOrNull(2) ?: Color(0xFF101014)
                val low = tones.getOrNull(0) ?: seam
                if (square) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .graphicsLayer { alpha = shown }
                            .background(Brush.verticalGradient(0f to low, 0.5f to low, 1f to seam)),
                    )
                }
                Box(
                    if (square) Modifier.align(Alignment.TopCenter).fillMaxWidth().aspectRatio(1f) else Modifier.fillMaxSize(),
                ) {
                    CanvasArtworkPlayer(
                        primaryUrl = video,
                        fallbackUrl = null,
                        isPlaying = moving && current,
                        modifier = Modifier.fillMaxSize(),
                        onReadyChange = { ready = it },
                        // its colours are read once; reading them all the time costs more than it shows
                        onFrameColors = if (tones.isEmpty()) { read -> tones = read } else null,
                        onAspect = {
                            aspect = it
                            if (current) SongBackdrop.aspect = it
                        },
                        light = true,
                    )
                    if (square) {
                        // the lower half melts into the canvas's own colour, so it has no edge
                        Box(
                            Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .fillMaxHeight(0.55f)
                                .graphicsLayer { alpha = shown }
                                .background(Brush.verticalGradient(0f to low.copy(alpha = 0f), 0.55f to low.copy(alpha = 0.6f), 1f to low)),
                        )
                    }
                }
                if (!square) Box(Modifier.fillMaxSize().graphicsLayer { alpha = shown }.background(Color.Black.copy(alpha = 0.16f)))
            }
        }
    }
}

@Composable
private fun DriftingCover(cover: String?, moving: Boolean) {
    val model = rememberFallbackBlurredImage(cover, blurDp = 40f, targetPx = 128)
    var at by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(moving) {
        // a blur this soft moves less than a shade between two steps, so a faster clock would only cost battery
        while (moving) {
            delay(DriftStepMs)
            at = (at + DriftStepMs.toFloat() / DriftMs) % 1f
        }
    }
    AsyncImage(
        model = model,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                val turn = at * 2f * PI.toFloat()
                scaleX = 1.34f + 0.06f * sin(turn)
                scaleY = scaleX
                translationX = size.width * 0.08f * sin(turn)
                translationY = size.height * 0.05f * cos(turn)
            },
    )
}

/** a muted video from the phone in a loop, filling its box without stretching and keeping the chosen point in view */
@Composable
internal fun LoopingVideo(
    path: String,
    startMs: Long,
    endMs: Long,
    focalX: Float,
    focalY: Float,
    playing: () -> Boolean,
    modifier: Modifier = Modifier,
    // the last picture melts into the first one, so the piece never jumps when it starts again
    meltLoop: Boolean = false,
) {
    val context: Context = LocalContext.current
    val exo = remember(path, startMs, endMs) {
        ExoPlayer.Builder(context).build().apply {
            volume = 0f
            repeatMode = Player.REPEAT_MODE_ONE
            setMediaItem(
                MediaItem.Builder()
                    .setUri(File(path).toUri())
                    .setClippingConfiguration(
                        MediaItem.ClippingConfiguration.Builder()
                            .setStartPositionMs(startMs.coerceAtLeast(0L))
                            .setEndPositionMs(endMs.coerceAtLeast(startMs + 1_000L))
                            .build(),
                    )
                    .build(),
            )
            prepare()
        }
    }
    var video by remember(exo) { mutableStateOf(VideoSize.UNKNOWN) }
    val texture = remember { arrayOfNulls<TextureView>(1) }
    var last by remember(exo) { mutableStateOf<ImageBitmap?>(null) }
    val melt = remember(exo) { Animatable(0f) }
    LaunchedEffect(last) {
        if (last == null) return@LaunchedEffect
        melt.snapTo(1f)
        melt.animateTo(0f, tween(LoopMeltMs))
        last = null
    }
    LaunchedEffect(exo) { snapshotFlow(playing).collect { if (it) exo.play() else exo.pause() } }
    DisposableEffect(exo) {
        val listener = object : Player.Listener {
            override fun onVideoSizeChanged(videoSize: VideoSize) {
                video = videoSize
            }

            override fun onPositionDiscontinuity(old: Player.PositionInfo, new: Player.PositionInfo, reason: Int) {
                if (!meltLoop || reason != Player.DISCONTINUITY_REASON_AUTO_TRANSITION) return
                val view = texture[0]?.takeIf { it.isAvailable && it.width > 0 && it.height > 0 } ?: return
                // half size is plenty for a picture that is on its way out
                last = runCatching { view.getBitmap(view.width / 2, view.height / 2) }.getOrNull()?.asImageBitmap()
            }
        }
        exo.addListener(listener)
        onDispose {
            exo.removeListener(listener)
            exo.release()
        }
    }
    Box(modifier.fillMaxSize()) {
        AndroidView(
            factory = { TextureView(it).also { view -> texture[0] = view } },
            update = { view ->
                exo.setVideoTextureView(view)
                fun fit() {
                    val w = view.width.toFloat()
                    val h = view.height.toFloat()
                    val vw = video.width * video.pixelWidthHeightRatio
                    val vh = video.height.toFloat()
                    if (w <= 0f || h <= 0f || vw <= 0f || vh <= 0f) return
                    val scale = maxOf(w / vw, h / vh)
                    view.setTransform(Matrix().apply { setScale(vw * scale / w, vh * scale / h, w * focalX, h * focalY) })
                }
                fit()
                // the first size of the box comes after this
                view.post { fit() }
            },
            modifier = Modifier.fillMaxSize(),
        )
        last?.let {
            Image(
                bitmap = it,
                contentDescription = null,
                contentScale = ContentScale.FillBounds,
                modifier = Modifier.fillMaxSize().graphicsLayer { alpha = melt.value },
            )
        }
    }
}

private const val MeltMs = 900
private const val LoopMeltMs = 600
private const val LookupSettleMs = 400L
private const val DriftMs = 24_000L
private const val DriftStepMs = 66L
