package com.mochyy.mochymusic.ui.screens.gesture

import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.constants.DarkModeKey
import com.mochyy.mochymusic.ui.component.AppSwitch
import com.mochyy.mochymusic.ui.component.SkeletonMark
import com.mochyy.mochymusic.ui.screens.DarkMode
import com.mochyy.mochymusic.ui.screens.audiolab.LabColors
import com.mochyy.mochymusic.ui.theme.AppThemeState
import com.mochyy.mochymusic.ui.theme.BgLive
import com.mochyy.mochymusic.ui.theme.CustomBackgroundConfig
import com.mochyy.mochymusic.ui.theme.CustomBackgroundStore
import com.mochyy.mochymusic.ui.theme.CustomBgMediaType
import com.mochyy.mochymusic.ui.theme.CustomBgSource
import com.mochyy.mochymusic.ui.theme.HorizontalMediaException
import com.mochyy.mochymusic.ui.theme.LoopingVideo
import com.mochyy.mochymusic.ui.theme.accentFrom
import com.mochyy.mochymusic.ui.theme.rememberWallpaperTint
import com.mochyy.mochymusic.utils.rememberEnumPreference
import java.io.File
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun CustomBackgroundSection(
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { CustomBackgroundStore.init(context) }

    val cfg by CustomBackgroundStore.config.collectAsState()
    var selectedTab by remember(cfg.source) { mutableStateOf(if (cfg.live == BgLive.NONE) cfg.source else CustomBgSource.CLIP) }
    val live = cfg.live != BgLive.NONE
    val (darkMode, onDarkMode) = rememberEnumPreference(DarkModeKey, defaultValue = DarkMode.AUTO)
    val systemDark = isSystemInDarkTheme()
    // the user's own picture always wears light letters; only the song and the clips can be on a light page
    fun backToPicture() {
        if (!live) return
        CustomBackgroundStore.update(context) { it.copy(live = BgLive.NONE, offWithoutLive = false) }
        onDarkMode(DarkMode.ON)
    }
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
                res.onSuccess { onDarkMode(DarkMode.ON) }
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

    val palette = AppThemeState.palette
    val colors = BgPanelColors(
        tile = LabColors.Row,
        text = LabColors.Primary,
        sub = LabColors.Secondary,
        accent = palette.accent,
        pickedBg = palette.pillActiveBg,
        pickedText = palette.pillActiveText,
    )
    val file = remember(cfg.localFilePath) { cfg.localFilePath?.let { File(it) }?.takeIf { it.exists() } }
    fun pickMedia() {
        errorMessage = null
        mediaPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
    }

    Column(
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        if (selectedTab != CustomBgSource.CLIP) BgHeroPreview(
            model = file,
            focal = Offset(cfg.focalX, cfg.focalY),
            scrim = cfg.scrimStrength.coerceIn(0f, 0.85f),
            glass = cfg.glassStrength,
            onFocal = { f -> CustomBackgroundStore.update(context) { it.copy(focalX = f.x, focalY = f.y) } },
        ) {
            BgHeroActions {
                BgHeroButton(
                    label = stringResource(if (file != null) R.string.cbg_change else R.string.cbg_pick_media),
                    icon = R.drawable.insert_photo,
                    primary = true,
                    onClick = ::pickMedia,
                )
                if (file != null) {
                    BgHeroButton(
                        label = stringResource(R.string.cbg_frame),
                        icon = R.drawable.crop,
                        primary = false,
                        onClick = { showFrameDialog = true },
                    )
                }
            }
        }

        BgPanelLabel(stringResource(R.string.cbg_from), colors)
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Max),
        ) {
            BgIconTile(
                label = stringResource(R.string.cbg_source_gallery),
                icon = R.drawable.image,
                selected = selectedTab == CustomBgSource.GALLERY,
                colors = colors,
                onClick = {
                    selectedTab = CustomBgSource.GALLERY
                    if (live && file != null) backToPicture() else pickMedia()
                },
                modifier = Modifier.weight(1f).fillMaxHeight(),
            )
            BgIconTile(
                label = stringResource(R.string.cbg_source_pinterest),
                icon = R.drawable.saved_pin,
                selected = selectedTab == CustomBgSource.PINTEREST,
                colors = colors,
                onClick = {
                    selectedTab = CustomBgSource.PINTEREST
                    errorMessage = null
                    // a picture from the gallery stays put while the link is still to be pasted
                    if (file != null && cfg.source == CustomBgSource.PINTEREST) backToPicture()
                },
                modifier = Modifier.weight(1f).fillMaxHeight(),
            )
            BgIconTile(
                label = stringResource(R.string.cbg_source_canvas),
                icon = R.drawable.slow_motion_video,
                selected = selectedTab == CustomBgSource.CLIP,
                colors = colors,
                onClick = {
                    selectedTab = CustomBgSource.CLIP
                    errorMessage = null
                    if (!live) CustomBackgroundStore.goLive(context, BgLive.SONG)
                },
                modifier = Modifier.weight(1f).fillMaxHeight(),
            )
        }

        when (selectedTab) {
            CustomBgSource.GALLERY -> BgHint(stringResource(R.string.cbg_vertical_only_hint), colors)

            CustomBgSource.PINTEREST -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                BgHint(stringResource(R.string.cbg_pinterest_hint), colors)
                OutlinedTextField(
                    value = pinInput,
                    onValueChange = { pinInput = it },
                    placeholder = { Text(stringResource(R.string.cbg_pinterest_placeholder), color = colors.sub) },
                    singleLine = true,
                    shape = RoundedCornerShape(18.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = colors.text,
                        unfocusedTextColor = colors.text,
                        cursorColor = colors.text,
                        focusedBorderColor = colors.accent,
                        unfocusedBorderColor = colors.text.copy(alpha = 0.2f),
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (isFetchingPin) {
                        SkeletonMark(modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(10.dp))
                    }
                    val ready = !isFetchingPin && pinInput.isNotBlank()
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(if (ready) colors.pickedBg else colors.tile)
                            .clickable(enabled = ready) {
                                scope.launch {
                                    isFetchingPin = true
                                    errorMessage = null
                                    val res = CustomBackgroundStore.importPinterestUrl(context, pinInput)
                                    isFetchingPin = false
                                    res.onSuccess { onDarkMode(DarkMode.ON) }
                                    res.onFailure { err ->
                                        errorMessage = if (err is HorizontalMediaException) {
                                            context.getString(R.string.cbg_horizontal_rejected)
                                        } else {
                                            context.getString(R.string.cbg_pinterest_error)
                                        }
                                    }
                                }
                            }
                            .heightIn(min = 42.dp)
                            .padding(horizontal = 18.dp, vertical = 8.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.cbg_pinterest_apply),
                            color = if (ready) colors.pickedText else colors.sub,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }

            CustomBgSource.CLIP -> {
                CanvasBackgroundPanel(colors)
                BgPanelLabel(stringResource(R.string.customise_theme), colors)
                val dark = darkMode == DarkMode.ON || darkMode == DarkMode.AUTO && systemDark
                BgMoodPills(
                    labels = listOf(stringResource(R.string.customise_theme_dark), stringResource(R.string.customise_theme_light)),
                    selectedIndex = if (dark) 0 else 1,
                    colors = colors,
                    onSelect = { onDarkMode(if (it == 0) DarkMode.ON else DarkMode.OFF) },
                )
            }
        }

        errorMessage?.let { message ->
            Text(text = message, color = Color(0xFFFF6B7A), fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
        }

        BgLookControls(cfg, colors)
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

// darkness behind the text and glass of the cards, set together with one touch; "balanced" is the factory setting
private val Moods = listOf(0.12f to 0.30f, 0.42f to 0.75f, 0.68f to 0.55f, 0.30f to 1f)

/** how dark, how glassy and which colours: the same for the user's picture, the song and the clips */
@Composable
internal fun BgLookControls(cfg: CustomBackgroundConfig, colors: BgPanelColors) {
    val context = LocalContext.current
    val tint = rememberWallpaperTint(cfg)
    BgPanelLabel(stringResource(R.string.cbg_mood), colors)
    BgMoodPills(
        labels = listOf(
            stringResource(R.string.cbg_mood_crisp),
            stringResource(R.string.cbg_mood_balanced),
            stringResource(R.string.cbg_mood_cinema),
            stringResource(R.string.cbg_mood_glass),
        ),
        selectedIndex = Moods.indexOfFirst { nearly(it.first, cfg.scrimStrength) && nearly(it.second, cfg.glassStrength) },
        colors = colors,
        onSelect = { i ->
            CustomBackgroundStore.update(context) { it.copy(scrimStrength = Moods[i].first, glassStrength = Moods[i].second) }
        },
    )

    BgFineTune(
        summary = stringResource(
            R.string.cbg_fine_tune_summary,
            (cfg.scrimStrength * 100).roundToInt(),
            (cfg.glassStrength * 100).roundToInt(),
        ),
        colors = colors,
    ) {
        BgSlider(stringResource(R.string.cbg_scrim_title), cfg.scrimStrength, 0f..0.85f, colors) { v ->
            CustomBackgroundStore.update(context) { it.copy(scrimStrength = v) }
        }
        BgSlider(stringResource(R.string.cbg_glass_title), cfg.glassStrength, 0f..1f, colors) { v ->
            CustomBackgroundStore.update(context) { it.copy(glassStrength = v) }
        }
    }

    BgToggleRow(
        title = stringResource(R.string.cbg_colors_title),
        subtitle = stringResource(R.string.cbg_colors_desc),
        checked = cfg.useBgColors,
        colors = colors,
        swatch = if (cfg.live == BgLive.NONE) cfg.extractedAccentArgb?.let { Color(it) } else tint?.let { accentFrom(it, dark = true) },
    ) { checked -> CustomBackgroundStore.update(context) { it.copy(useBgColors = checked) } }
    BgToggleRow(
        title = stringResource(R.string.cbg_breathing_title),
        subtitle = stringResource(R.string.cbg_breathing_desc),
        checked = cfg.musicBreathing,
        colors = colors,
    ) { checked -> CustomBackgroundStore.update(context) { it.copy(musicBreathing = checked) } }
}

@Composable
internal fun BgHint(text: String, colors: BgPanelColors) {
    Text(text = text, color = colors.sub, fontSize = 12.5.sp, lineHeight = 17.sp)
}

@Composable
internal fun BgToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    colors: BgPanelColors,
    swatch: Color? = null,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            BgPanelLabel(title, colors)
            BgHint(subtitle, colors)
        }
        if (swatch != null) {
            Box(
                Modifier
                    .size(20.dp)
                    .clip(CircleShape)
                    .background(swatch)
                    .border(1.dp, colors.text.copy(alpha = 0.3f), CircleShape),
            )
            Spacer(Modifier.width(10.dp))
        }
        AppSwitch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
internal fun VerticalFrameDialog(
    filePath: String,
    isVideo: Boolean,
    initialFocalX: Float,
    initialFocalY: Float,
    durationMs: Long,
    initialStartMs: Long,
    initialEndMs: Long,
    onDismiss: () -> Unit,
    onApply: (Float, Float, Long, Long) -> Unit,
    maxPieceMs: Long = 8_000L,
    trimLabel: String = stringResource(R.string.cbg_trim_label),
    // the chosen piece plays here, with the whole video under it in little pictures
    live: Boolean = false,
) {
    var fx by remember { mutableFloatStateOf(initialFocalX) }
    var fy by remember { mutableFloatStateOf(initialFocalY) }
    val maxDur = durationMs.coerceAtLeast(if (live) 1_000L else 8_000L).toFloat()
    var trimRange by remember {
        mutableStateOf(
            initialStartMs.toFloat()..initialEndMs.coerceAtLeast(initialStartMs + 3_000L).coerceAtMost(maxDur.toLong()).toFloat()
        )
    }
    // the piece on screen follows the finger only once it lets go
    var shownRange by remember { mutableStateOf(trimRange) }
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
                if (live) {
                    LoopingVideo(
                        path = filePath,
                        startMs = shownRange.start.toLong(),
                        endMs = shownRange.endInclusive.toLong(),
                        focalX = fx,
                        focalY = fy,
                        playing = { true },
                        meltLoop = true,
                    )
                } else {
                    AsyncImage(
                        model = File(filePath),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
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
                    text = trimLabel,
                    color = Color.White,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                if (live) FilmStrip(filePath, durationMs, trimRange.start / maxDur, trimRange.endInclusive / maxDur)
                RangeSlider(
                    value = trimRange,
                    onValueChange = { next ->
                        val span = (next.endInclusive - next.start).coerceIn(3_000f, maxPieceMs.toFloat())
                        val start = next.start.coerceIn(0f, (maxDur - span).coerceAtLeast(0f))
                        trimRange = start..(start + span).coerceAtMost(maxDur)
                    },
                    onValueChangeFinished = { shownRange = trimRange },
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

// the whole video in a row of little pictures, with what stays out of the piece dimmed
@Composable
private fun FilmStrip(path: String, durationMs: Long, from: Float, to: Float) {
    val frames = remember(path) { mutableStateListOf<ImageBitmap>() }
    LaunchedEffect(path) {
        withContext(Dispatchers.IO) {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(path)
                repeat(StripFrames) { i ->
                    ensureActive()
                    val at = durationMs * 1_000L * i / StripFrames
                    val frame = retriever.getFrameAtTime(at, MediaMetadataRetriever.OPTION_CLOSEST_SYNC) ?: return@repeat
                    val small = Bitmap.createScaledBitmap(frame, 72, (72 * frame.height / frame.width).coerceAtLeast(1), true)
                    if (small !== frame) frame.recycle()
                    withContext(Dispatchers.Main) { frames.add(small.asImageBitmap()) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // without pictures the slider still trims
            } finally {
                runCatching { retriever.release() }
            }
        }
    }
    Row(
        modifier = Modifier
            .padding(top = 8.dp)
            .fillMaxWidth()
            .height(44.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xFF26262A))
            .drawWithContent {
                drawContent()
                val dim = Color.Black.copy(alpha = 0.62f)
                val left = if (layoutDirection == LayoutDirection.Rtl) 1f - to else from
                val right = if (layoutDirection == LayoutDirection.Rtl) 1f - from else to
                drawRect(dim, size = Size(size.width * left, size.height))
                drawRect(dim, topLeft = Offset(size.width * right, 0f), size = Size(size.width * (1f - right), size.height))
            },
    ) {
        repeat(StripFrames) { i ->
            Box(Modifier.weight(1f).fillMaxHeight()) {
                frames.getOrNull(i)?.let {
                    Image(bitmap = it, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                }
            }
        }
    }
}

private const val StripFrames = 7
