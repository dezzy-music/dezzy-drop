package com.mochyy.mochymusic.ui.player.styles

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.constants.ClassicBackgroundStyle
import kotlinx.coroutines.launch

/** Screen 4 of the approved sketch: short prompt shown when selecting Custom without a saved photo. */
@Composable
internal fun ClassicEmptyCustomImageDialog(
    onPickFromGallery: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Rounded.AddPhotoAlternate,
                contentDescription = null,
            )
        },
        title = { Text(stringResource(R.string.classic_bg_pick_title)) },
        text = { Text(stringResource(R.string.classic_bg_pick_body)) },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(android.R.string.cancel))
            }
        },
        confirmButton = {
            Button(onClick = onPickFromGallery) {
                Text(stringResource(R.string.op_bg_pick_image))
            }
        },
    )
}

/**
 * Screen 5 of the approved sketch ("Personalizar fondo"):
 * side-by-side live previews (Player & Lyrics), Change photo / Remove background,
 * Blur / Contrast / Brightness sliders, and Save button.
 */
@Composable
internal fun ClassicCustomizeBackgroundDialog(
    customUri: String,
    onUriChange: (String) -> Unit,
    blur: Float,
    onBlurChange: (Float) -> Unit,
    contrast: Float,
    onContrastChange: (Float) -> Unit,
    brightness: Float,
    onBrightnessChange: (Float) -> Unit,
    onRemove: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val pickPhoto = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                importClassicCustomImage(context, uri)?.let(onUriChange)
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF0E0E10))
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 10.dp),
            ) {
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Rounded.ArrowBack,
                        contentDescription = null,
                        tint = Color.White,
                    )
                }
                Text(
                    text = stringResource(R.string.classic_bg_customize_title),
                    color = Color.White,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp),
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    // Player preview using the real ClassicBackdrop + ClassicPlayerStyle (preview = true)
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.weight(1f),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(0.56f)
                                .clip(RoundedCornerShape(18.dp))
                                .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(18.dp)),
                        ) {
                            CompositionLocalProvider(LocalClassicBackground provides ClassicBackgroundStyle.CUSTOM) {
                                ClassicPlayerStyle(
                                    actions = StyleActions(
                                        onOtherMenu = {},
                                        onEditPlayer = {},
                                    ),
                                    modifier = Modifier.fillMaxSize(),
                                    preview = true,
                                )
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = stringResource(R.string.classic_bg_preview_player),
                            color = Color.White.copy(alpha = 0.72f),
                            fontSize = 12.sp,
                        )
                    }

                    // Lyrics preview over the exact same ClassicBackdrop
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.weight(1f),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(0.56f)
                                .clip(RoundedCornerShape(18.dp))
                                .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(18.dp)),
                        ) {
                            ClassicBackdrop(
                                style = ClassicBackgroundStyle.CUSTOM,
                                url = null,
                                colors = listOf(Color(0xFF2B2B33), Color(0xFF1A1A20), Color(0xFF0E0E10)),
                                defaultColor = Color(0xFF121214),
                                customUri = customUri,
                                customBlur = blur,
                                customContrast = contrast,
                                customBrightness = brightness,
                                clock = { 0f },
                            )
                            Column(
                                verticalArrangement = Arrangement.Center,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 14.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.txt_classic_preview_line_1),
                                    color = Color.White.copy(alpha = 0.42f),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                )
                                Spacer(Modifier.height(10.dp))
                                Text(
                                    text = stringResource(R.string.txt_classic_preview_line_2),
                                    color = Color.White,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold,
                                    lineHeight = 20.sp,
                                )
                                Spacer(Modifier.height(10.dp))
                                Text(
                                    text = stringResource(R.string.txt_classic_preview_line_3),
                                    color = Color.White.copy(alpha = 0.48f),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                )
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    text = stringResource(R.string.txt_classic_preview_line_4),
                                    color = Color.White.copy(alpha = 0.30f),
                                    fontSize = 12.sp,
                                )
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = stringResource(R.string.classic_bg_preview_lyrics),
                            color = Color.White.copy(alpha = 0.72f),
                            fontSize = 12.sp,
                        )
                    }
                }

                Spacer(Modifier.height(18.dp))

                FilledTonalButton(
                    onClick = {
                        pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Rounded.Image, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.classic_bg_change_photo))
                }

                Spacer(Modifier.height(8.dp))

                TextButton(
                    onClick = {
                        clearClassicCustomImage(context)
                        onRemove()
                        onDismiss()
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(
                        Icons.Rounded.DeleteOutline,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.78f),
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.classic_bg_remove),
                        color = Color.White.copy(alpha = 0.78f),
                    )
                }

                Spacer(Modifier.height(14.dp))

                Text(stringResource(R.string.op_bg_blur_amount), color = Color.White, fontSize = 14.sp)
                Slider(value = blur, onValueChange = onBlurChange, valueRange = 0f..40f)
                Spacer(Modifier.height(8.dp))

                Text(stringResource(R.string.op_bg_contrast), color = Color.White, fontSize = 14.sp)
                Slider(value = contrast, onValueChange = onContrastChange, valueRange = 0.5f..1.5f)
                Spacer(Modifier.height(8.dp))

                Text(stringResource(R.string.op_bg_brightness), color = Color.White, fontSize = 14.sp)
                Slider(value = brightness, onValueChange = onBrightnessChange, valueRange = 0.5f..1.5f)
                Spacer(Modifier.height(20.dp))
            }

            Button(
                onClick = onDismiss,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 14.dp),
            ) {
                Text(stringResource(R.string.classic_bg_save))
            }
        }
    }
}
