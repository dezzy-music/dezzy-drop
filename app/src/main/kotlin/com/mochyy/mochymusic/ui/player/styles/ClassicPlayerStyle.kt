// Classic: big cover, wave bar and Dezzy's buttons, with the background picker of OpenTune's player (the only style that has one); shape from OpenTune ClassicPlayer.kt (GPL-3.0)

package com.mochyy.mochymusic.ui.player.styles

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.constants.ClassicBackgroundStyle
import com.mochyy.mochymusic.constants.ClassicBackgroundStyleKey
import com.mochyy.mochymusic.constants.ClassicCustomBlurKey
import com.mochyy.mochymusic.constants.ClassicCustomBrightnessKey
import com.mochyy.mochymusic.constants.ClassicCustomContrastKey
import com.mochyy.mochymusic.constants.ClassicCustomImageUriKey
import com.mochyy.mochymusic.ui.theme.AppThemeState
import com.mochyy.mochymusic.utils.rememberEnumPreference
import com.mochyy.mochymusic.utils.rememberPreference
import kotlinx.coroutines.launch

// the selector's cards each draw the Classic with their own background, whatever is saved
val LocalClassicBackground = androidx.compose.runtime.compositionLocalOf<ClassicBackgroundStyle?> { null }

fun classicBackgroundName(style: ClassicBackgroundStyle): Int = when (style) {
    ClassicBackgroundStyle.DEFAULT -> R.string.op_bg_default
    ClassicBackgroundStyle.GRADIENT -> R.string.op_bg_gradient
    ClassicBackgroundStyle.CUSTOM -> R.string.op_bg_custom
    ClassicBackgroundStyle.BLUR -> R.string.op_bg_blur
    ClassicBackgroundStyle.COLORING -> R.string.op_bg_coloring
    ClassicBackgroundStyle.BLUR_GRADIENT -> R.string.op_bg_blur_gradient
    ClassicBackgroundStyle.GLOW -> R.string.op_bg_glow
    ClassicBackgroundStyle.GLOW_ANIMATED -> R.string.op_bg_glow_animated
}

@Composable
internal fun ClassicPlayerStyle(actions: StyleActions, modifier: Modifier, preview: Boolean) {
    var storedBackground by rememberEnumPreference(ClassicBackgroundStyleKey, ClassicBackgroundStyle.DEFAULT)
    val background = LocalClassicBackground.current ?: storedBackground
    val (customUri, setCustomUri) = rememberPreference(ClassicCustomImageUriKey, "")
    val (customBlur, setCustomBlur) = rememberPreference(ClassicCustomBlurKey, 8f)
    val (customContrast, setCustomContrast) = rememberPreference(ClassicCustomContrastKey, 1f)
    val (customBrightness, setCustomBrightness) = rememberPreference(ClassicCustomBrightnessKey, 1f)
    val track = rememberStyleTrack()
    val carousel = rememberStyleCarousel(preview)
    val palette = rememberCoverPalette(track.artwork)
    val clock = rememberOpenClock(running = !preview && background == ClassicBackgroundStyle.GLOW_ANIMATED)
    // the white seek bar needs a dark ground, so a light theme's "follow theme" is a soft dark grey
    val defaultColor = if (AppThemeState.palette.isDark) Color(0xFF121214) else Color(0xFF1B1B1F)
    val tones = rememberStyleTones(isDarkSurface = true)
    val position = rememberLivePosition(animated = !preview)
    var picking by remember { mutableStateOf(false) }
    StyleFrame(
        preview, modifier, tones,
        background = {
            ClassicBackdrop(background, track.artwork, palette, defaultColor, customUri, customBlur, customContrast, customBrightness, clock)
        },
    ) { landscape, menuOpen, setMenuOpen ->
        val insets = styleInsets(landscape)
        OpenLayout(
            landscape, insets,
            cover = {
                OpenSquare(Modifier.fillMaxSize()) { _ ->
                    OpenCover(
                        carousel, track.artwork,
                        Modifier.fillMaxSize().squareOnly { shadow(18.dp, RoundedCornerShape(22.dp)).clip(RoundedCornerShape(22.dp)) },
                    )
                }
            },
            controls = {
                OpenTitleRow(carousel, track, Color.White, Color.White.copy(alpha = 0.7f), palette[0].lighter(), preview)
                Spacer(Modifier.height(6.dp))
                OpenSeekBar(preview)
                Spacer(Modifier.height(10.dp))
                OpenTransport(Color.White, Color.White, Color.Black, RoundedCornerShape(22.dp), palette[0].lighter())
                Spacer(Modifier.height(8.dp))
                OpenExtrasRow(Color.White, actions, lyrics = false)
            },
        )
        OpenMenu(
            menuOpen, setMenuOpen, tones, actions, insets,
            extras = if (preview) emptyList() else listOf(
                StyleMenuExtra(
                    label = stringResource(R.string.op_bg_title),
                    icon = R.drawable.palette,
                    onClick = { picking = true },
                )
            ),
        )
        if (picking) {
            ClassicBackgroundPicker(
                selected = background, onSelect = { storedBackground = it },
                customUri = customUri, onUri = setCustomUri,
                blur = customBlur, onBlur = setCustomBlur,
                contrast = customContrast, onContrast = setCustomContrast,
                brightness = customBrightness, onBrightness = setCustomBrightness,
                onDismiss = { picking = false },
            )
        }
    }
}

private fun Color.lighter(): Color = androidx.compose.ui.graphics.lerp(this, Color.White, 0.45f)

// the eight backgrounds, in OpenTune's order and with its names; the custom one adds its picture and its blur, contrast and brightness
@Composable
private fun ClassicBackgroundPicker(
    selected: ClassicBackgroundStyle,
    onSelect: (ClassicBackgroundStyle) -> Unit,
    customUri: String,
    onUri: (String) -> Unit,
    blur: Float,
    onBlur: (Float) -> Unit,
    contrast: Float,
    onContrast: (Float) -> Unit,
    brightness: Float,
    onBrightness: (Float) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showEmptyPrompt by remember { mutableStateOf(false) }
    var showCustomize by remember { mutableStateOf(false) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            scope.launch {
                val saved = importClassicCustomImage(context, uri)
                if (saved != null) {
                    onUri(saved)
                    showCustomize = true
                }
            }
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.op_bg_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                ClassicBackgroundStyle.entries.forEach { style ->
                    Row(
                        Modifier.fillMaxWidth().clickable {
                            onSelect(style)
                            if (style == ClassicBackgroundStyle.CUSTOM && customUri.isBlank()) {
                                showEmptyPrompt = true
                            }
                        }.padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = selected == style,
                            onClick = {
                                onSelect(style)
                                if (style == ClassicBackgroundStyle.CUSTOM && customUri.isBlank()) {
                                    showEmptyPrompt = true
                                }
                            },
                        )
                        Text(
                            stringResource(
                                when (style) {
                                    ClassicBackgroundStyle.DEFAULT -> R.string.op_bg_default
                                    ClassicBackgroundStyle.GRADIENT -> R.string.op_bg_gradient
                                    ClassicBackgroundStyle.CUSTOM -> R.string.op_bg_custom
                                    ClassicBackgroundStyle.BLUR -> R.string.op_bg_blur
                                    ClassicBackgroundStyle.COLORING -> R.string.op_bg_coloring
                                    ClassicBackgroundStyle.BLUR_GRADIENT -> R.string.op_bg_blur_gradient
                                    ClassicBackgroundStyle.GLOW -> R.string.op_bg_glow
                                    ClassicBackgroundStyle.GLOW_ANIMATED -> R.string.op_bg_glow_animated
                                }
                            )
                        )
                    }
                }
                if (selected == ClassicBackgroundStyle.CUSTOM) {
                    TextButton(
                        onClick = {
                            if (customUri.isBlank()) {
                                showEmptyPrompt = true
                            } else {
                                showCustomize = true
                            }
                        },
                    ) {
                        Text(stringResource(if (customUri.isBlank()) R.string.op_bg_pick_image else R.string.classic_bg_customize_title))
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.op_bg_done)) } },
    )
    if (showEmptyPrompt) {
        ClassicEmptyCustomImageDialog(
            onPickFromGallery = {
                showEmptyPrompt = false
                pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            },
            onDismiss = { showEmptyPrompt = false },
        )
    }
    if (showCustomize) {
        ClassicCustomizeBackgroundDialog(
            customUri = customUri,
            onUriChange = onUri,
            blur = blur,
            onBlurChange = onBlur,
            contrast = contrast,
            onContrastChange = onContrast,
            brightness = brightness,
            onBrightnessChange = onBrightness,
            onRemove = {
                onUri("")
                onSelect(ClassicBackgroundStyle.DEFAULT)
            },
            onDismiss = { showCustomize = false },
        )
    }
}
