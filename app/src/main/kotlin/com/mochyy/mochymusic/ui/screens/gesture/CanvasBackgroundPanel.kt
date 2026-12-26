package com.mochyy.mochymusic.ui.screens.gesture

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.constants.CanvasWifiOnlyKey
import com.mochyy.mochymusic.ui.component.SkeletonMark
import com.mochyy.mochymusic.ui.screens.settings.modules.LocalModuleNavController
import com.mochyy.mochymusic.ui.screens.settings.modules.ModuleBrowserRoute
import com.mochyy.mochymusic.ui.theme.BgClip
import com.mochyy.mochymusic.ui.theme.BgLive
import com.mochyy.mochymusic.ui.theme.CustomBackgroundConfig
import com.mochyy.mochymusic.ui.theme.CustomBackgroundStore
import com.mochyy.mochymusic.ui.theme.HorizontalMediaException
import com.mochyy.mochymusic.ui.theme.SongBackdrop
import com.mochyy.mochymusic.ui.theme.isSquareCanvas
import com.mochyy.mochymusic.ui.theme.rememberOwnImage
import com.mochyy.mochymusic.utils.rememberPreference
import java.io.File
import kotlinx.coroutines.launch

/** "Canvas and clips": the playing song or one fixed clip behind the app. Both faces show this same panel in their own colours. */
@Composable
internal fun CanvasBackgroundPanel(colors: BgPanelColors) {
    val context = LocalContext.current
    val cfg by CustomBackgroundStore.config.collectAsState()
    val scope = rememberCoroutineScope()
    var framing by remember { mutableStateOf<BgClip?>(null) }
    var bringing by remember { mutableStateOf(false) }
    val pickClip = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            bringing = true
            val result = CustomBackgroundStore.importClip(context, uri)
            bringing = false
            result.onSuccess { framing = it }.onFailure { err ->
                val message = if (err is HorizontalMediaException) R.string.cbg_horizontal_rejected else R.string.cbg_clip_failed
                Toast.makeText(context, message, Toast.LENGTH_LONG).show()
            }
        }
    }
    fun pick() = pickClip.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))

    Column(verticalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.fillMaxWidth()) {
        LiveSegments(cfg.live, colors) { CustomBackgroundStore.goLive(context, it) }
        if (cfg.live == BgLive.CLIP) {
            FixedClip(cfg, colors, bringing, onPick = ::pick, onFrame = { framing = it })
        } else {
            PlayingSong(cfg, colors)
        }
    }

    framing?.let { clip ->
        ClipFrameDialog(clip = clip, onDone = { framing = null })
    }
}

/** frames and trims [clip], and puts it behind the app when it is accepted */
@Composable
internal fun ClipFrameDialog(clip: BgClip, onDone: (used: Boolean) -> Unit) {
    val context = LocalContext.current
    VerticalFrameDialog(
        filePath = clip.path,
        isVideo = true,
        initialFocalX = clip.focalX,
        initialFocalY = clip.focalY,
        durationMs = clip.durationMs,
        initialStartMs = clip.startMs,
        initialEndMs = clip.endMs,
        maxPieceMs = 15_000L,
        trimLabel = stringResource(R.string.cbg_clip_trim),
        live = true,
        onDismiss = {
            CustomBackgroundStore.dropClip(context, clip)
            onDone(false)
        },
        onApply = { fx, fy, start, end ->
            CustomBackgroundStore.useClip(context, clip.copy(focalX = fx, focalY = fy, startMs = start, endMs = end))
            onDone(true)
        },
    )
}

@Composable
private fun LiveSegments(live: BgLive, colors: BgPanelColors, onPick: (BgLive) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Max)
            .clip(RoundedCornerShape(20.dp))
            .background(colors.tile)
            .padding(4.dp)
            .selectableGroup(),
    ) {
        listOf(BgLive.SONG to R.string.cbg_live_song, BgLive.CLIP to R.string.cbg_live_clip).forEach { (mode, label) ->
            val picked = live == mode
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(16.dp))
                    .background(if (picked) colors.pickedBg else Color.Transparent)
                    .selectable(selected = picked, role = Role.RadioButton) { onPick(mode) }
                    .heightIn(min = 42.dp)
                    .padding(horizontal = 8.dp, vertical = 8.dp),
            ) {
                Text(
                    text = stringResource(label),
                    color = if (picked) colors.pickedText else colors.text,
                    fontSize = 13.sp,
                    lineHeight = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun PlayingSong(cfg: CustomBackgroundConfig, colors: BgPanelColors) {
    val context = LocalContext.current
    val song = SongBackdrop.song
    val canvas = SongBackdrop.canvas?.takeIf { it.songId == song?.id }
    val found = canvas?.status == SongBackdrop.CanvasStatus.FOUND
    val own = rememberOwnImage(cfg)

    BgHeroPreview(
        model = if (!found && !cfg.coverFallback && own != null) own else song?.cover,
        scrim = cfg.scrimStrength.coerceIn(0f, 0.85f),
        glass = cfg.glassStrength,
    ) {
        if (found) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp),
                modifier = Modifier
                    .clip(CircleShape)
                    .background(Color.White)
                    .padding(horizontal = 14.dp, vertical = 9.dp),
            ) {
                Icon(painterResource(R.drawable.graphic_eq), null, tint = Color(0xFF111113), modifier = Modifier.size(17.dp))
                Text(stringResource(R.string.cbg_live_active), color = Color(0xFF111113), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }

    if (song == null) {
        BgHint(stringResource(R.string.cbg_live_nothing), colors)
    } else {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(colors.tile)
                .padding(10.dp),
        ) {
            AsyncImage(
                model = song.cover,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(46.dp).clip(RoundedCornerShape(11.dp)),
            )
            Column(Modifier.weight(1f)) {
                Text(song.title, color = colors.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                BgHint(
                    stringResource(
                        when (canvas?.status) {
                            SongBackdrop.CanvasStatus.FOUND -> R.string.cbg_live_has_canvas
                            SongBackdrop.CanvasStatus.WAITING_WIFI -> R.string.cbg_live_waits_wifi
                            SongBackdrop.CanvasStatus.NONE, SongBackdrop.CanvasStatus.NO_MODULE -> R.string.cbg_live_no_canvas
                            else -> R.string.cbg_live_searching
                        },
                    ),
                    colors,
                )
            }
            val aspect = SongBackdrop.aspect
            if (found && aspect != null) {
                Text(
                    text = stringResource(if (isSquareCanvas(aspect)) R.string.cbg_live_square else R.string.cbg_live_vertical),
                    color = colors.text,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(colors.text.copy(alpha = 0.1f))
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                )
            }
        }
    }

    if (canvas?.status == SongBackdrop.CanvasStatus.NO_MODULE) MissingModule(colors)

    BgPanelLabel(stringResource(R.string.cbg_live_fallback), colors)
    BgMoodPills(
        labels = listOf(stringResource(R.string.cbg_live_fallback_cover), stringResource(R.string.cbg_mode_image)),
        selectedIndex = if (cfg.coverFallback) 0 else 1,
        colors = colors,
        onSelect = { i -> CustomBackgroundStore.update(context) { it.copy(coverFallback = i == 0) } },
    )
    if (!cfg.coverFallback && own == null) BgHint(stringResource(R.string.cbg_live_no_image), colors)

    val (wifiOnly, onWifiOnly) = rememberPreference(CanvasWifiOnlyKey, defaultValue = true)
    BgToggleRow(
        title = stringResource(R.string.cbg_live_wifi),
        subtitle = stringResource(R.string.cbg_live_wifi_desc),
        checked = wifiOnly,
        colors = colors,
        onCheckedChange = onWifiOnly,
    )
}

@Composable
private fun MissingModule(colors: BgPanelColors) {
    val navController = LocalModuleNavController.current
    Column(
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(colors.tile)
            .border(1.dp, colors.accent.copy(alpha = 0.5f), RoundedCornerShape(18.dp))
            .padding(14.dp),
    ) {
        BgPanelLabel(stringResource(R.string.cbg_live_module_title), colors)
        BgHint(stringResource(R.string.cbg_live_module_desc), colors)
        if (navController != null) {
            Text(
                text = stringResource(R.string.cbg_live_module_open),
                color = colors.pickedText,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .padding(top = 4.dp)
                    .clip(CircleShape)
                    .background(colors.pickedBg)
                    .clickable(role = Role.Button) { navController.navigate(ModuleBrowserRoute) }
                    .padding(horizontal = 16.dp, vertical = 10.dp),
            )
        }
    }
}

@Composable
private fun FixedClip(
    cfg: CustomBackgroundConfig,
    colors: BgPanelColors,
    bringing: Boolean,
    onPick: () -> Unit,
    onFrame: (BgClip) -> Unit,
) {
    val context = LocalContext.current
    val clip = cfg.clip
    BgHeroPreview(
        model = remember(clip?.path) { clip?.let { File(it.path) }?.takeIf { it.exists() } },
        focal = Offset(clip?.focalX ?: 0.5f, clip?.focalY ?: 0.5f),
        scrim = cfg.scrimStrength.coerceIn(0f, 0.85f),
        glass = cfg.glassStrength,
    ) {
        BgHeroActions {
            BgHeroButton(
                label = stringResource(if (clip == null) R.string.cbg_clip_pick else R.string.cbg_clip_change),
                icon = R.drawable.slow_motion_video,
                primary = true,
                onClick = onPick,
            )
            if (clip != null) {
                BgHeroButton(
                    label = stringResource(R.string.cbg_frame),
                    icon = R.drawable.crop,
                    primary = false,
                    onClick = { onFrame(clip) },
                )
            }
        }
    }
    if (bringing) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SkeletonMark(modifier = Modifier.size(20.dp))
            BgHint(stringResource(R.string.cbg_clip_preparing), colors)
        }
    }
    if (cfg.clips.isNotEmpty()) {
        BgPanelLabel(stringResource(R.string.cbg_clip_recent), colors)
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).selectableGroup(),
        ) {
            cfg.clips.forEach { recent ->
                val picked = recent.path == clip?.path
                Column(
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier
                        .width(72.dp)
                        .selectable(selected = picked, role = Role.RadioButton) {
                            if (!picked) CustomBackgroundStore.update(context) { it.copy(clip = recent) }
                        },
                ) {
                    AsyncImage(
                        model = File(recent.path),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(9f / 14f)
                            .clip(RoundedCornerShape(14.dp))
                            .background(colors.tile)
                            .border(2.dp, if (picked) colors.accent else Color.Transparent, RoundedCornerShape(14.dp)),
                    )
                    Text(
                        text = recent.title.ifBlank { stringResource(R.string.cbg_video) },
                        color = if (picked) colors.text else colors.sub,
                        fontSize = 11.5.sp,
                        lineHeight = 14.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
    BgHint(stringResource(R.string.cbg_clip_hint), colors)
}
