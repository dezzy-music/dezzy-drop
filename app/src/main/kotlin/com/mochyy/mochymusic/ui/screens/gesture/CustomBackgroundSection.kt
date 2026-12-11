package com.mochyy.mochymusic.ui.screens.gesture

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.ui.component.AppSwitch
import com.mochyy.mochymusic.ui.screens.audiolab.LabColors
import com.mochyy.mochymusic.ui.theme.CustomBackgroundStore
import com.mochyy.mochymusic.ui.theme.CustomBgMediaType
import com.mochyy.mochymusic.ui.theme.CustomBgSource
import com.mochyy.mochymusic.ui.theme.HorizontalMediaException
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.roundToInt

@Composable
internal fun CustomBackgroundSection(
    modifier: Modifier = Modifier,
    embedded: Boolean = false,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { CustomBackgroundStore.init(context) }

    val cfg by CustomBackgroundStore.config.collectAsState()
    var selectedTab by remember(cfg.source) { mutableStateOf(cfg.source) }
    var pinInput by remember { mutableStateOf("") }
    var isFetchingPin by remember { mutableStateOf(false) }
    var showFrameDialog by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val mediaPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                errorMessage = null
                val res = CustomBackgroundStore.importGalleryUri(context, uri)
                res.onFailure { err ->
                    val msg = if (err is HorizontalMediaException) {
                        context.getString(R.string.cbg_horizontal_rejected)
                    } else {
                        err.message ?: context.getString(R.string.cbg_horizontal_rejected)
                    }
                    errorMessage = msg
                    Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    val cardShape = RoundedCornerShape(18.dp)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (embedded) {
                    Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                } else {
                    Modifier
                        .clip(cardShape)
                        .background(LabColors.Card)
                        .then(
                            if (LabColors.CardBorder.alpha > 0f) Modifier.border(1.dp, LabColors.CardBorder, cardShape)
                            else Modifier
                        )
                        .padding(16.dp)
                }
            ),
    ) {
        if (!embedded) {
            Text(
                text = stringResource(R.string.cbg_section_title),
                color = LabColors.Primary,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(12.dp))

            // Main toggle: Fondo detrás de la app
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.cbg_enable_title),
                        color = LabColors.Primary,
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = stringResource(R.string.cbg_enable_desc),
                        color = LabColors.Secondary,
                        fontSize = 12.sp,
                    )
                }
                AppSwitch(
                    checked = cfg.enabled,
                    onCheckedChange = { checked ->
                        CustomBackgroundStore.update(context) { it.copy(enabled = checked) }
                    },
                )
            }

            Spacer(Modifier.height(14.dp))
            HorizontalDivider(color = Color.White.copy(alpha = 0.06f))
            Spacer(Modifier.height(14.dp))
        }

        // 3-pill selector: Galería | Pinterest | Clip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0xFF1C1C1E))
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            val tabs = listOf(
                CustomBgSource.GALLERY to R.string.cbg_source_gallery,
                CustomBgSource.PINTEREST to R.string.cbg_source_pinterest,
                CustomBgSource.CLIP to R.string.cbg_source_clip,
            )
            tabs.forEach { (src, labelRes) ->
                val active = selectedTab == src
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(32.dp)
                        .clip(RoundedCornerShape(11.dp))
                        .background(if (active) Color(0xFF34343A) else Color.Transparent)
                        .clickable {
                            selectedTab = src
                            errorMessage = null
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(labelRes),
                        color = if (active) Color.White else Color(0xFF9A9AA0),
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        when (selectedTab) {
            CustomBgSource.GALLERY -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .width(62.dp)
                            .aspectRatio(9f / 16f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFF1C1C1E))
                            .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(12.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        val file = cfg.localFilePath?.let { File(it) }?.takeIf { it.exists() }
                        if (file != null) {
                            AsyncImage(
                                model = file,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else {
                            Text(text = "9:16", color = Color(0xFF9A9AA0), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.cbg_vertical_only_hint),
                            color = LabColors.Secondary,
                            fontSize = 12.sp,
                            lineHeight = 16.sp,
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(Color.White)
                                    .clickable {
                                        mediaPicker.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
                                        )
                                    }
                                    .padding(horizontal = 12.dp, vertical = 7.dp),
                            ) {
                                Text(
                                    text = if (cfg.localFilePath != null) {
                                        stringResource(R.string.cbg_change)
                                    } else {
                                        stringResource(R.string.cbg_pick_media)
                                    },
                                    color = Color.Black,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                            if (cfg.localFilePath != null) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(Color(0xFF26262A))
                                        .clickable { showFrameDialog = true }
                                        .padding(horizontal = 12.dp, vertical = 7.dp),
                                ) {
                                    Text(
                                        text = stringResource(R.string.cbg_frame),
                                        color = Color.White,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            CustomBgSource.PINTEREST -> {
                Text(
                    text = stringResource(R.string.cbg_pinterest_hint),
                    color = LabColors.Secondary,
                    fontSize = 12.sp,
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = pinInput,
                    onValueChange = { pinInput = it },
                    placeholder = { Text(stringResource(R.string.cbg_pinterest_placeholder)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (isFetchingPin) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(10.dp))
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color.White)
                            .clickable(enabled = !isFetchingPin && pinInput.isNotBlank()) {
                                scope.launch {
                                    isFetchingPin = true
                                    errorMessage = null
                                    val res = CustomBackgroundStore.importPinterestUrl(context, pinInput)
                                    isFetchingPin = false
                                    res.onFailure { err ->
                                        errorMessage = if (err is HorizontalMediaException) {
                                            context.getString(R.string.cbg_horizontal_rejected)
                                        } else {
                                            context.getString(R.string.cbg_pinterest_error)
                                        }
                                    }
                                }
                            }
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.cbg_pinterest_apply),
                            color = Color.Black,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }

            CustomBgSource.CLIP -> {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xFF1A1A1E))
                        .padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = stringResource(R.string.cbg_clip_coming_soon),
                        color = LabColors.Primary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.cbg_clip_coming_soon_desc),
                        color = LabColors.Secondary,
                        fontSize = 12.sp,
                    )
                }
            }
        }

        if (errorMessage != null) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = errorMessage!!,
                color = Color(0xFFFF6B7A),
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
            )
        }

        Spacer(Modifier.height(14.dp))
        HorizontalDivider(color = Color.White.copy(alpha = 0.06f))
        Spacer(Modifier.height(12.dp))

        // Sliders: Scrim & Glass
        BgSliderRow(
            title = stringResource(R.string.cbg_scrim_title),
            value = cfg.scrimStrength,
            valueLabel = "${(cfg.scrimStrength * 100).roundToInt()}%",
            onValueChange = { v -> CustomBackgroundStore.update(context) { it.copy(scrimStrength = v) } },
        )
        Spacer(Modifier.height(8.dp))
        BgSliderRow(
            title = stringResource(R.string.cbg_glass_title),
            value = cfg.glassStrength,
            valueLabel = "${(cfg.glassStrength * 100).roundToInt()}%",
            onValueChange = { v -> CustomBackgroundStore.update(context) { it.copy(glassStrength = v) } },
        )

        Spacer(Modifier.height(10.dp))
        HorizontalDivider(color = Color.White.copy(alpha = 0.06f))
        Spacer(Modifier.height(10.dp))

        // Colors from background
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.cbg_colors_title),
                    color = LabColors.Primary,
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = stringResource(R.string.cbg_colors_desc),
                    color = LabColors.Secondary,
                    fontSize = 12.sp,
                )
            }
            AppSwitch(
                checked = cfg.useBgColors,
                onCheckedChange = { checked ->
                    CustomBackgroundStore.update(context) { it.copy(useBgColors = checked) }
                },
            )
        }

        Spacer(Modifier.height(10.dp))

        // Music breathing
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.cbg_breathing_title),
                    color = LabColors.Primary,
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = stringResource(R.string.cbg_breathing_desc),
                    color = LabColors.Secondary,
                    fontSize = 12.sp,
                )
            }
            AppSwitch(
                checked = cfg.musicBreathing,
                onCheckedChange = { checked ->
                    CustomBackgroundStore.update(context) { it.copy(musicBreathing = checked) }
                },
            )
        }
    }

    if (showFrameDialog && cfg.localFilePath != null) {
        VerticalFrameDialog(
            filePath = cfg.localFilePath!!,
            isVideo = cfg.mediaType == CustomBgMediaType.VIDEO,
            initialFocalX = cfg.focalX,
            initialFocalY = cfg.focalY,
            durationMs = cfg.durationMs,
            initialStartMs = cfg.trimStartMs,
            initialEndMs = cfg.trimEndMs,
            onDismiss = { showFrameDialog = false },
            onApply = { fx, fy, startMs, endMs ->
                CustomBackgroundStore.update(context) {
                    it.copy(focalX = fx, focalY = fy, trimStartMs = startMs, trimEndMs = endMs)
                }
                showFrameDialog = false
            },
        )
    }
}

@Composable
private fun BgSliderRow(
    title: String,
    value: Float,
    valueLabel: String,
    onValueChange: (Float) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(text = title, color = LabColors.Primary, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
            Text(text = valueLabel, color = LabColors.Secondary, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            colors = SliderDefaults.colors(
                thumbColor = Color.White,
                activeTrackColor = Color.White,
                inactiveTrackColor = Color(0xFF2E2E32),
            ),
        )
    }
}

@Composable
private fun VerticalFrameDialog(
    filePath: String,
    isVideo: Boolean,
    initialFocalX: Float,
    initialFocalY: Float,
    durationMs: Long,
    initialStartMs: Long,
    initialEndMs: Long,
    onDismiss: () -> Unit,
    onApply: (Float, Float, Long, Long) -> Unit,
) {
    var fx by remember { mutableFloatStateOf(initialFocalX) }
    var fy by remember { mutableFloatStateOf(initialFocalY) }
    val maxDur = durationMs.coerceAtLeast(8_000L).toFloat()
    var trimRange by remember {
        mutableStateOf(
            initialStartMs.toFloat()..initialEndMs.coerceAtLeast(initialStartMs + 3_000L).coerceAtMost(maxDur.toLong()).toFloat()
        )
    }
    var boxSize by remember { mutableStateOf(IntSize.Zero) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(0.9f)
                .clip(RoundedCornerShape(24.dp))
                .background(Color(0xFF121214))
                .padding(18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.cbg_frame_title),
                    color = Color.White,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF26262A))
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                ) {
                    Text(
                        text = stringResource(R.string.cbg_vertical_badge),
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }

            Spacer(Modifier.height(6.dp))
            Text(
                text = stringResource(R.string.cbg_frame_tap_hint),
                color = Color(0xFF9A9AA0),
                fontSize = 12.sp,
            )
            Spacer(Modifier.height(12.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth(0.65f)
                    .aspectRatio(9f / 16f)
                    .clip(RoundedCornerShape(18.dp))
                    .onSizeChanged { boxSize = it }
                    .pointerInput(Unit) {
                        detectTapGestures { offset ->
                            if (boxSize.width > 0 && boxSize.height > 0) {
                                fx = (offset.x / boxSize.width.toFloat()).coerceIn(0f, 1f)
                                fy = (offset.y / boxSize.height.toFloat()).coerceIn(0f, 1f)
                            }
                        }
                    },
            ) {
                AsyncImage(
                    model = File(filePath),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
                if (boxSize.width > 0 && boxSize.height > 0) {
                    Box(
                        modifier = Modifier
                            .offset {
                                IntOffset(
                                    x = (fx * boxSize.width).roundToInt() - 22,
                                    y = (fy * boxSize.height).roundToInt() - 22,
                                )
                            }
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.16f))
                            .border(2.dp, Color.White, CircleShape),
                    )
                }
            }

            if (isVideo && durationMs > 3_000L) {
                Spacer(Modifier.height(14.dp))
                Text(
                    text = stringResource(R.string.cbg_trim_label),
                    color = Color.White,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                RangeSlider(
                    value = trimRange,
                    onValueChange = { next ->
                        val span = (next.endInclusive - next.start).coerceIn(3_000f, 8_000f)
                        val start = next.start.coerceIn(0f, (maxDur - span).coerceAtLeast(0f))
                        trimRange = start..(start + span).coerceAtMost(maxDur)
                    },
                    valueRange = 0f..maxDur,
                )
            }

            Spacer(Modifier.height(14.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(Color(0xFF26262A))
                        .clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(text = stringResource(R.string.cbg_cancel), color = Color.White, fontWeight = FontWeight.SemiBold)
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(Color.White)
                        .clickable {
                            onApply(fx, fy, trimRange.start.toLong(), trimRange.endInclusive.toLong())
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(text = stringResource(R.string.cbg_apply), color = Color.Black, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
