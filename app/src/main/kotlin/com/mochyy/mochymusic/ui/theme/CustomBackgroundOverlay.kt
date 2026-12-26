package com.mochyy.mochymusic.ui.theme

import android.content.Context
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.LocalAppContentObscured
import java.io.File
import kotlin.math.abs
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

@Composable
fun CustomBackgroundOverlay(
    isMusicPlaying: () -> Boolean,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(Unit) { CustomBackgroundStore.init(context) }

    val cfg by CustomBackgroundStore.config.collectAsState()
    val path = cfg.localFilePath
    val there = remember(path, cfg.enabled, cfg.live, cfg.clip) {
        when {
            !cfg.shows -> false
            cfg.live == BgLive.SONG -> true
            cfg.live == BgLive.CLIP -> cfg.clip?.let { File(it.path).exists() } == true
            else -> path != null && File(path).exists()
        }
    }
    if (!there) return
    val obscured = LocalAppContentObscured.current

    var isForeground by remember { mutableStateOf(true) }
    DisposableEffect(lifecycleOwner) {
        val obs = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> isForeground = true
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> isForeground = false
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
    }

    val powerManager = remember(context) {
        context.getSystemService(Context.POWER_SERVICE) as? PowerManager
    }
    val reduceMotion = remember(context) {
        runCatching {
            Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
        }.getOrDefault(false)
    }

    val tint = rememberWallpaperTint(cfg)
    val accentColor = when {
        tint != null -> accentFrom(tint, dark = true)
        cfg.live == BgLive.NONE && cfg.useBgColors && cfg.extractedAccentArgb != null -> Color(cfg.extractedAccentArgb!!)
        else -> Color(0xFFFFB38F)
    }

    // the halo's strength, moved about 15 times a second and only read while drawing: each change repaints the app and the frosted bars over it,
    // and between two steps it moves less than one shade, so a faster clock only cost frames. it rests under the player
    val playingNow by rememberUpdatedState(if (cfg.live == BgLive.SONG) ({ SongBackdrop.playing }) else isMusicPlaying)
    val breathing = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(cfg.musicBreathing, reduceMotion, isForeground, obscured) {
        if (!cfg.musicBreathing || reduceMotion || !isForeground) {
            breathing.floatValue = 0f
            return@LaunchedEffect
        }
        snapshotFlow { playingNow() to obscured.value }.collectLatest { (playing, covered) ->
            if (!playing) breathing.floatValue = 0f
            if (!playing || covered) return@collectLatest
            while (true) {
                val phase = (SystemClock.uptimeMillis() % (BreathMs * 2)).toFloat() / BreathMs
                breathing.floatValue = 0.05f + 0.09f * (1f - abs(phase - 1f))
                delay(BreathStepMs)
            }
        }
    }

    // it used to dim as the player rose, which redrew the whole app behind it on every frame of the open; the player covers it anyway
    Box(modifier = modifier.fillMaxSize()) {
        val alignment = BiasAlignment(
            horizontalBias = (cfg.focalX * 2f - 1f).coerceIn(-1f, 1f),
            verticalBias = (cfg.focalY * 2f - 1f).coerceIn(-1f, 1f),
        )

        val isPowerSave = powerManager?.isPowerSaveMode == true
        val shouldPlay = isForeground && !isPowerSave
        val clip = cfg.clip
        // under the player nobody sees it, and each of its frames repainted the whole app
        val running = { shouldPlay && !obscured.value }
        if (cfg.live == BgLive.SONG) {
            val covered by obscured
            SongBackdropLayer(cfg, moving = shouldPlay && !covered && !reduceMotion)
        } else if (cfg.live == BgLive.CLIP && clip != null) {
            LoopingVideo(clip.path, clip.startMs, clip.endMs, clip.focalX, clip.focalY, running, meltLoop = true)
        } else if (path != null && cfg.mediaType == CustomBgMediaType.VIDEO && path.endsWith(".mp4")) {
            LoopingVideo(path, cfg.trimStartMs, cfg.trimEndMs, cfg.focalX, cfg.focalY, running)
        } else if (path != null) {
            AsyncImage(
                model = File(path),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                alignment = alignment,
                modifier = Modifier.fillMaxSize(),
            )
        }

        // Local scrim behind top titles & bottom bars so text maintains 4.5:1 contrast
        val scrim = cfg.scrimStrength.coerceIn(0f, 0.85f)
        val palette = LocalAppPalette.current
        val veil = if (cfg.live != BgLive.NONE && !palette.isDark) {
            // dark letters on a light page: the picture is washed with the page's own colour instead of darkened
            Brush.verticalGradient(
                0.00f to palette.page.copy(alpha = (0.62f + scrim * 0.35f).coerceAtMost(0.94f)),
                0.32f to palette.page.copy(alpha = 0.48f + scrim * 0.35f),
                0.68f to palette.page.copy(alpha = 0.52f + scrim * 0.35f),
                1.00f to palette.page.copy(alpha = (0.64f + scrim * 0.35f).coerceAtMost(0.94f)),
            )
        } else {
            Brush.verticalGradient(
                0.00f to Color.Black.copy(alpha = (scrim + 0.18f).coerceAtMost(0.9f)),
                0.32f to Color.Black.copy(alpha = scrim * 0.28f),
                0.68f to Color.Black.copy(alpha = scrim * 0.18f),
                1.00f to Color.Black.copy(alpha = (scrim + 0.16f).coerceAtMost(0.88f)),
            )
        }
        Box(Modifier.fillMaxSize().background(veil))

        // Subtle music-breathing halo when enabled
        if (cfg.musicBreathing) {
            Spacer(
                modifier = Modifier
                    .fillMaxSize()
                    // only the layer's alpha moves, so nothing is drawn again
                    .graphicsLayer { alpha = breathing.floatValue }
                    .background(Brush.radialGradient(0.0f to accentColor, 0.75f to Color.Transparent)),
            )
        }
    }
}

private const val BreathMs = 1600L
private const val BreathStepMs = 66L
