package com.mochyy.mochymusic.ui.theme

import android.content.Context
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.view.TextureView
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import coil3.compose.AsyncImage
import kotlinx.coroutines.delay
import java.io.File

@Composable
fun CustomBackgroundOverlay(
    isMusicPlaying: Boolean,
    playerExpandProgress: () -> Float,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(Unit) { CustomBackgroundStore.init(context) }

    val cfg by CustomBackgroundStore.config.collectAsState()
    val path = cfg.localFilePath
    if (!cfg.enabled || path.isNullOrBlank() || !File(path).exists()) return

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

    val accentColor = remember(cfg.extractedAccentArgb, cfg.useBgColors) {
        if (cfg.useBgColors && cfg.extractedAccentArgb != null) {
            Color(cfg.extractedAccentArgb!!)
        } else {
            Color(0xFFFFB38F)
        }
    }

    val breathingAlpha = if (cfg.musicBreathing && isMusicPlaying && !reduceMotion && isForeground) {
        val infinite = rememberInfiniteTransition(label = "bgBreathing")
        val pulse by infinite.animateFloat(
            initialValue = 0.05f,
            targetValue = 0.14f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1600, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "bgBreathingPulse",
        )
        pulse
    } else 0f

    Box(
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer {
                // Anti-clash rule: dim global background when expanded player opens
                val open = playerExpandProgress().coerceIn(0f, 1f)
                alpha = (1f - open * 0.85f).coerceIn(0.15f, 1f)
            }
    ) {
        val alignment = BiasAlignment(
            horizontalBias = (cfg.focalX * 2f - 1f).coerceIn(-1f, 1f),
            verticalBias = (cfg.focalY * 2f - 1f).coerceIn(-1f, 1f),
        )

        if (cfg.mediaType == CustomBgMediaType.VIDEO && path.endsWith(".mp4")) {
            val isPowerSave = powerManager?.isPowerSaveMode == true
            val shouldPlay = isForeground && !isPowerSave
            val exo = remember(path, cfg.trimStartMs, cfg.trimEndMs) {
                ExoPlayer.Builder(context).build().apply {
                    volume = 0f
                    repeatMode = Player.REPEAT_MODE_ONE
                    val mediaItem = MediaItem.Builder()
                        .setUri(File(path).toUri())
                        .setClippingConfiguration(
                            MediaItem.ClippingConfiguration.Builder()
                                .setStartPositionMs(cfg.trimStartMs.coerceAtLeast(0L))
                                .setEndPositionMs(cfg.trimEndMs.coerceAtLeast(cfg.trimStartMs + 1000L))
                                .build()
                        )
                        .build()
                    setMediaItem(mediaItem)
                    prepare()
                }
            }
            LaunchedEffect(shouldPlay) {
                if (shouldPlay) exo.play() else exo.pause()
            }
            DisposableEffect(exo) {
                onDispose { exo.release() }
            }
            AndroidView(
                factory = { ctx ->
                    TextureView(ctx).also { tv -> exo.setVideoTextureView(tv) }
                },
                modifier = Modifier.fillMaxSize(),
            )
        } else {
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
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.00f to Color.Black.copy(alpha = (scrim + 0.18f).coerceAtMost(0.9f)),
                        0.32f to Color.Black.copy(alpha = scrim * 0.28f),
                        0.68f to Color.Black.copy(alpha = scrim * 0.18f),
                        1.00f to Color.Black.copy(alpha = (scrim + 0.16f).coerceAtMost(0.88f)),
                    )
                )
        )

        // Subtle music-breathing halo when enabled
        if (breathingAlpha > 0f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.radialGradient(
                            0.0f to accentColor.copy(alpha = breathingAlpha),
                            0.75f to Color.Transparent,
                        )
                    )
            )
        }
    }
}
