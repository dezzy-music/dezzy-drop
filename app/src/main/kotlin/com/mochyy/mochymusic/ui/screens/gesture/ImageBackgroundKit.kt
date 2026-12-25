// the pieces both faces share to choose an image as the app's background: big live preview, source tiles, moods and fine tuning

package com.mochyy.mochymusic.ui.screens.gesture

import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.R
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

// each face passes its own colours, so the same pieces look at home in both
@Immutable
internal data class BgPanelColors(
    val tile: Color,
    val text: Color,
    val sub: Color,
    val accent: Color,
    val pickedBg: Color,
    val pickedText: Color,
)

// drawn when there is no image yet, so the preview is never an empty box
private val EmptyImageBrush = Brush.linearGradient(listOf(Color(0xFF1D5D82), Color(0xFF2B6F63), Color(0xFF121824)))

@Composable
internal fun BgHeroPreview(
    model: Any?,
    modifier: Modifier = Modifier,
    focal: Offset = Offset(0.5f, 0.5f),
    imageAlpha: Float = 1f,
    base: Color = Color.Black,
    scrim: Float = 0f,
    glass: Float = 0f,
    ink: Color = Color.White,
    card: Color = Color(0xFF16161A),
    onFocal: ((Offset) -> Unit)? = null,
    actions: @Composable () -> Unit,
) {
    var box by remember { mutableStateOf(IntSize.Zero) }
    var image by remember(model) { mutableStateOf(Size.Zero) }
    var taps by remember { mutableIntStateOf(0) }
    var showDot by remember { mutableStateOf(false) }
    LaunchedEffect(taps) {
        if (taps == 0) return@LaunchedEffect
        showDot = true
        delay(1_400)
        showDot = false
    }
    val dotAlpha by animateFloatAsState(if (showDot) 1f else 0f, label = "bgFocalDot")
    val currentFocal by rememberUpdatedState(focal)
    val currentOnFocal by rememberUpdatedState(onFocal)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(270.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(base)
            .onSizeChanged { box = it }
            .then(
                if (onFocal != null && model != null) {
                    Modifier.pointerInput(model) {
                        detectTapGestures { tap ->
                            if (box.width == 0 || box.height == 0 || image.width <= 0f || image.height <= 0f) return@detectTapGestures
                            // the box shows only a piece of the image: turn the tap into a point of the whole image
                            val scale = maxOf(box.width / image.width, box.height / image.height)
                            val seenX = (box.width / (image.width * scale)).coerceIn(0f, 1f)
                            val seenY = (box.height / (image.height * scale)).coerceIn(0f, 1f)
                            val f = currentFocal
                            currentOnFocal?.invoke(
                                Offset(
                                    (f.x * (1f - seenX) + tap.x / box.width * seenX).coerceIn(0f, 1f),
                                    (f.y * (1f - seenY) + tap.y / box.height * seenY).coerceIn(0f, 1f),
                                ),
                            )
                            taps++
                        }
                    }
                } else {
                    Modifier
                },
            ),
    ) {
        if (model != null) {
            AsyncImage(
                model = model,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                alignment = BiasAlignment(focal.x * 2f - 1f, focal.y * 2f - 1f),
                onSuccess = { image = it.painter.intrinsicSize.takeIf { s -> s != Size.Unspecified } ?: Size.Zero },
                modifier = Modifier.matchParentSize().graphicsLayer { alpha = imageAlpha.coerceIn(0f, 1f) },
            )
        } else {
            Box(Modifier.matchParentSize().graphicsLayer { alpha = imageAlpha.coerceIn(0f, 1f) }.background(EmptyImageBrush))
        }
        if (scrim > 0f) {
            Box(
                Modifier.matchParentSize().background(
                    Brush.verticalGradient(
                        0f to Color.Black.copy(alpha = (scrim + 0.18f).coerceAtMost(0.9f)),
                        0.45f to Color.Black.copy(alpha = scrim * 0.28f),
                        1f to Color.Black.copy(alpha = (scrim + 0.14f).coerceAtMost(0.88f)),
                    ),
                ),
            )
        }

        // a small copy of Home on top, to judge whether the text still reads
        Column(Modifier.fillMaxWidth().padding(18.dp)) {
            Text(
                text = stringResource(R.string.firma_greet_afternoon),
                color = ink,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .padding(top = 12.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(card.copy(alpha = (1f - glass * 0.65f).coerceIn(0.24f, 0.92f)))
                    .padding(10.dp),
            ) {
                Box(
                    Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(Brush.linearGradient(listOf(Color(0xFF7C3AED), Color(0xFFED5564)))),
                )
                Column(verticalArrangement = Arrangement.spacedBy(7.dp), modifier = Modifier.weight(1f)) {
                    Box(Modifier.fillMaxWidth(0.6f).height(6.dp).clip(CircleShape).background(ink.copy(alpha = 0.9f)))
                    Box(Modifier.fillMaxWidth(0.36f).height(5.dp).clip(CircleShape).background(ink.copy(alpha = 0.55f)))
                }
                Icon(painterResource(R.drawable.play), null, tint = ink, modifier = Modifier.size(18.dp))
            }
        }

        if (dotAlpha > 0f) {
            Box(
                Modifier
                    .offset {
                        val half = 17.dp.roundToPx()
                        IntOffset((focal.x * box.width).roundToInt() - half, (focal.y * box.height).roundToInt() - half)
                    }
                    .size(34.dp)
                    .graphicsLayer { alpha = dotAlpha }
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.16f))
                    .border(2.dp, Color.White, CircleShape),
            )
        }

        Box(Modifier.align(Alignment.BottomStart).padding(12.dp)) { actions() }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BgHeroActions(content: @Composable () -> Unit) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) { content() }
}

@Composable
internal fun BgHeroButton(
    label: String,
    @DrawableRes icon: Int,
    primary: Boolean,
    onClick: () -> Unit,
) {
    val ink = if (primary) Color(0xFF111113) else Color.White
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
        modifier = Modifier
            .clip(CircleShape)
            .background(if (primary) Color.White else Color.Black.copy(alpha = 0.66f))
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 40.dp)
            .padding(horizontal = 14.dp, vertical = 8.dp),
    ) {
        Icon(painterResource(icon), null, tint = ink, modifier = Modifier.size(17.dp))
        Text(label, color = ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
internal fun BgIconTile(
    label: String,
    @DrawableRes icon: Int,
    selected: Boolean,
    colors: BgPanelColors,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    badge: String? = null,
) {
    val shape = RoundedCornerShape(18.dp)
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterVertically),
        modifier = modifier
            .clip(shape)
            .background(colors.tile)
            .border(2.dp, if (selected) colors.accent else Color.Transparent, shape)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .heightIn(min = 80.dp)
            .padding(horizontal = 6.dp, vertical = 10.dp),
    ) {
        Icon(painterResource(icon), null, tint = colors.text, modifier = Modifier.size(22.dp))
        Text(
            text = label,
            color = colors.text,
            fontSize = 12.5.sp,
            lineHeight = 15.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (badge != null) {
            Text(
                text = badge,
                color = colors.sub,
                fontSize = 11.sp,
                lineHeight = 13.sp,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
internal fun BgPanelLabel(text: String, colors: BgPanelColors, modifier: Modifier = Modifier) {
    Text(text, color = colors.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = modifier)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BgMoodPills(
    labels: List<String>,
    selectedIndex: Int,
    colors: BgPanelColors,
    onSelect: (Int) -> Unit,
) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        labels.forEachIndexed { index, label ->
            val picked = index == selectedIndex
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(if (picked) colors.pickedBg else colors.tile)
                    .selectable(selected = picked, role = Role.RadioButton) { onSelect(index) }
                    .heightIn(min = 40.dp)
                    .padding(horizontal = 15.dp, vertical = 8.dp),
            ) {
                Text(
                    text = label,
                    color = if (picked) colors.pickedText else colors.text,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

@Composable
internal fun BgFineTune(
    summary: String,
    colors: BgPanelColors,
    content: @Composable ColumnScope.() -> Unit,
) {
    var open by rememberSaveable { mutableStateOf(false) }
    val turn by animateFloatAsState(if (open) 180f else 0f, label = "bgFineTuneArrow")
    Column(Modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .clickable(role = Role.Button) { open = !open }
                .heightIn(min = 48.dp)
                .padding(vertical = 6.dp),
        ) {
            Column(Modifier.weight(1f).padding(end = 10.dp)) {
                BgPanelLabel(stringResource(R.string.cbg_fine_tune), colors)
                Text(summary, color = colors.sub, fontSize = 12.sp, lineHeight = 16.sp)
            }
            Icon(
                painter = painterResource(R.drawable.expand_more),
                contentDescription = null,
                tint = colors.sub,
                modifier = Modifier.size(22.dp).rotate(turn),
            )
        }
        AnimatedVisibility(visible = open) {
            Column(Modifier.fillMaxWidth().padding(top = 6.dp), content = content)
        }
    }
}

@Composable
internal fun BgSlider(
    title: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    colors: BgPanelColors,
    onValueChange: (Float) -> Unit,
) {
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(title, color = colors.text, fontSize = 13.sp, modifier = Modifier.weight(1f))
            Text(
                text = stringResource(R.string.ap_opacity_value, (value * 100f).roundToInt()),
                color = colors.sub,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Bold,
            )
        }
        Slider(
            value = value.coerceIn(range),
            onValueChange = onValueChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = colors.text,
                activeTrackColor = colors.text,
                inactiveTrackColor = colors.text.copy(alpha = 0.18f),
            ),
        )
    }
}

internal fun nearly(a: Float, b: Float) = abs(a - b) < 0.015f
