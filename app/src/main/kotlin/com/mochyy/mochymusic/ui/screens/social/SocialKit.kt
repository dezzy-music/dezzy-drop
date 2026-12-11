// SocialKit.kt: the pieces every social screen shares (buttons, avatar, cover with looping video, secret-screen helpers)

package com.mochyy.mochymusic.ui.screens.social

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.ContextWrapper
import android.graphics.SurfaceTexture
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PersistableBundle
import android.view.Surface
import android.view.TextureView
import android.view.ViewGroup
import android.view.WindowManager
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.ui.component.pressBounce
import com.mochyy.mochymusic.ui.theme.AppThemeState
import com.mochyy.mochymusic.ui.theme.InterFontFamily

internal object SocialColors {
    val Ink: Color get() = AppThemeState.palette.page
    val Glass: Color get() = AppThemeState.palette.tile
    val Field: Color get() = AppThemeState.palette.field
    val Soft: Color get() = AppThemeState.palette.secondary
    val Primary: Color get() = AppThemeState.palette.primary
    val SheetSurface: Color get() = AppThemeState.palette.menuSurface
    val PillActiveBg: Color get() = AppThemeState.palette.pillActiveBg
    val PillActiveText: Color get() = AppThemeState.palette.pillActiveText
    val Peach = Color(0xFFFFB38F)
    val Danger = Color(0xFFFF6B7A)
}

internal fun socialTextStyle(size: Int, weight: FontWeight = FontWeight.Medium, color: Color = SocialColors.Primary) =
    TextStyle(fontFamily = InterFontFamily, fontWeight = weight, fontSize = size.coerceAtLeast(12).sp, color = color)

/** A big screen title; read as a heading by TalkBack. */
@Composable
internal fun SocialHeading(text: String, modifier: Modifier = Modifier, size: Int = 44) {
    Text(
        text = text,
        style = socialTextStyle(size, FontWeight.ExtraBold).copy(lineHeight = (size * 1.05f).sp, letterSpacing = (-1.5).sp),
        modifier = modifier.semantics { heading() },
    )
}

/** A round 48 dp glass button holding an icon, with a spoken name. */
@Composable
internal fun SocialIconButton(@DrawableRes icon: Int, description: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val interaction = androidx.compose.runtime.remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(48.dp)
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.38f))
            .pressBounce(interaction, pressedScale = 0.88f)
            .clickable(interactionSource = interaction, indication = androidx.compose.material3.ripple(), role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
    ) {
        Icon(painterResource(icon), contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp))
    }
}

/** A pill button, at least 48 dp tall (52 here). [primary] is the white one, the other is glass. */
@Composable
internal fun SocialButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = true,
    enabled: Boolean = true,
    @DrawableRes icon: Int? = null,
    danger: Boolean = false,
) {
    val container = when {
        primary -> SocialColors.PillActiveBg
        else -> SocialColors.Glass
    }
    val content = when {
        primary -> SocialColors.PillActiveText
        danger -> SocialColors.Danger
        else -> SocialColors.Primary
    }
    val interaction = androidx.compose.runtime.remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    Row(
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .heightIn(min = 52.dp)
            .clip(RoundedCornerShape(26.dp))
            .background(container.copy(alpha = if (enabled) container.alpha else container.alpha * 0.4f))
            .pressBounce(interaction, pressedScale = 0.95f)
            .clickable(interactionSource = interaction, indication = androidx.compose.material3.ripple(), enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 12.dp),
    ) {
        if (icon != null) {
            Icon(painterResource(icon), contentDescription = null, tint = content, modifier = Modifier.size(20.dp))
            androidx.compose.foundation.layout.Spacer(Modifier.size(8.dp))
        }
        Text(text, style = socialTextStyle(16, FontWeight.Bold, content.copy(alpha = if (enabled) 1f else 0.5f)), textAlign = TextAlign.Center)
    }
}

/** A plain text action (no background), 48 dp tall. */
@Composable
internal fun SocialTextButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, color: Color = SocialColors.Primary) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Text(text, style = socialTextStyle(16, FontWeight.SemiBold, color), textAlign = TextAlign.Center)
    }
}

/** Tells the person they are looking at the saved copy. Read out when it appears. */
@Composable
internal fun OfflineBanner(offline: Boolean, modifier: Modifier = Modifier) {
    if (!offline) return
    Text(
        text = stringResource(R.string.social_offline_notice),
        style = socialTextStyle(13, FontWeight.Medium, Color.White),
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xCC3A2A12))
            .padding(horizontal = 14.dp, vertical = 10.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
    )
}

private fun hueOf(pubkey: String): Float = (pubkey.take(4).toIntOrNull(16) ?: 0) % 360f

/** Two colours made from the key, for people without a cover or photo. */
internal fun fallbackBrush(pubkey: String): Brush =
    Brush.verticalGradient(listOf(Color.hsv(hueOf(pubkey), 0.55f, 0.62f), Color.hsv((hueOf(pubkey) + 40f) % 360f, 0.7f, 0.22f)))

@Composable
internal fun SocialAvatar(pubkey: String, name: String, picture: String?, size: Dp, modifier: Modifier = Modifier) {
    val label = stringResource(R.string.social_avatar_cd, name)
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(Color.hsv(hueOf(pubkey), 0.5f, 0.7f))
            .semantics { contentDescription = label },
    ) {
        if (picture != null) {
            AsyncImage(model = picture, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else {
            Text(
                name.trim().firstOrNull()?.uppercase() ?: "?",
                style = socialTextStyle((size.value * 0.42f).toInt(), FontWeight.ExtraBold),
            )
        }
    }
}

/**
 * The cover: a still picture, or a muted looping video (the picture shows until the first frame).
 * Pauses with the screen. Nothing here makes sound.
 */
@Composable
internal fun CoverMedia(pubkey: String, imageUrl: String?, videoUrl: String?, modifier: Modifier = Modifier) {
    Box(modifier.clipToBounds().background(fallbackBrush(pubkey))) {
        if (imageUrl != null) {
            AsyncImage(model = imageUrl, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
        if (videoUrl != null) LoopingVideo(videoUrl, Modifier.fillMaxSize())
    }
}

/**
 * Cover banner that softens and fades to full transparency at the bottom so the page background
 * (including dot patterns) shows through with no hard edge.
 */
@Composable
internal fun FadedCoverMedia(pubkey: String, imageUrl: String?, videoUrl: String?, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .clipToBounds()
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                drawRect(
                    brush = Brush.verticalGradient(
                        0f to Color.Black,
                        0.42f to Color.Black,
                        0.76f to Color.Black.copy(alpha = 0.42f),
                        1f to Color.Transparent,
                    ),
                    blendMode = BlendMode.DstIn,
                )
            },
    ) {
        CoverMedia(
            pubkey = pubkey,
            imageUrl = imageUrl,
            videoUrl = videoUrl,
            modifier = Modifier.fillMaxSize(),
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && imageUrl != null && videoUrl == null) {
            AsyncImage(
                model = imageUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .blur(16.dp)
                    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                    .drawWithContent {
                        drawContent()
                        drawRect(
                            brush = Brush.verticalGradient(
                                0f to Color.Transparent,
                                0.38f to Color.Transparent,
                                0.72f to Color.Black.copy(alpha = 0.85f),
                                1f to Color.Transparent,
                            ),
                            blendMode = BlendMode.DstIn,
                        )
                    },
            )
        }
    }
}

@Composable
private fun LoopingVideo(url: String, modifier: Modifier) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var ready by remember(url) { mutableStateOf(false) }
    val frame = remember(url) {
        AspectRatioFrameLayout(context).apply {
            resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM
            layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }
    }
    val player = remember(url) {
        ExoPlayer.Builder(context).build().apply {
            volume = 0f
            repeatMode = Player.REPEAT_MODE_ALL
            setMediaItem(MediaItem.fromUri(url))
            prepare()
            playWhenReady = true
        }
    }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onVideoSizeChanged(videoSize: VideoSize) {
                if (videoSize.width > 0 && videoSize.height > 0) {
                    frame.setAspectRatio(videoSize.width * videoSize.pixelWidthHeightRatio / videoSize.height)
                }
            }

            override fun onRenderedFirstFrame() {
                ready = true
            }
        }
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> player.pause()
                Lifecycle.Event.ON_START -> player.play()
                else -> Unit
            }
        }
        player.addListener(listener)
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            player.removeListener(listener)
            player.release()
        }
    }
    AndroidView(
        factory = {
            if (frame.childCount == 0) {
                frame.addView(
                    TextureView(it).apply {
                        layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                        surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                            override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
                                player.setVideoSurface(Surface(surface))
                            }

                            override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) = Unit

                            override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
                                player.clearVideoSurface()
                                return true
                            }

                            override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit
                        }
                    },
                )
            }
            frame
        },
        modifier = modifier.alpha(if (ready) 1f else 0f),
    )
}

/** Dark gradient so text over a cover stays readable (and the video looks blurred towards the bottom). */
internal fun coverFade(from: Float = 0.35f): Brush =
    Brush.verticalGradient(
        0f to Color.Transparent,
        from to Color.Transparent,
        1f to SocialColors.Ink,
    )

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/**
 * Blocks screenshots and the recent-apps preview while this screen is shown (the 12 words and the nsec).
 * If the person already turned screenshots off in settings, that stays as it was when the screen closes.
 */
@Composable
internal fun SecureScreenEffect() {
    val context = LocalContext.current
    DisposableEffect(context) {
        val window = context.findActivity()?.window
        val wasSecure = window != null && (window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE) != 0
        window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose { if (!wasSecure) window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
    }
}

/** Copies a secret marked as sensitive (hidden in previews, Android 13+) and clears it after a minute when it can. */
internal object SensitiveClipboard {
    private const val CLEAR_AFTER_MS = 60_000L
    private val handler = Handler(Looper.getMainLooper())

    fun copy(context: Context, text: String) {
        val appContext = context.applicationContext
        val manager = appContext.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val clip = ClipData.newPlainText("", text)
        if (Build.VERSION.SDK_INT >= 33) {
            clip.description.extras = PersistableBundle().apply { putBoolean("android.content.extra.IS_SENSITIVE", true) }
        }
        manager.setPrimaryClip(clip)
        handler.removeCallbacksAndMessages(null)
        handler.postDelayed({ clearIfStillOurs(manager, text) }, CLEAR_AFTER_MS)
    }

    private fun clearIfStillOurs(manager: ClipboardManager, text: String) {
        runCatching {
            // If something else was copied since, leave it alone. If the clipboard cannot be read from the
            // background (Android 10+), clear it anyway: it was ours a minute ago.
            val current = manager.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text?.toString()
            if (current != null && current != text) return
            if (Build.VERSION.SDK_INT >= 28) {
                manager.clearPrimaryClip()
            } else {
                manager.setPrimaryClip(ClipData.newPlainText("", ""))
            }
        }
    }
}
