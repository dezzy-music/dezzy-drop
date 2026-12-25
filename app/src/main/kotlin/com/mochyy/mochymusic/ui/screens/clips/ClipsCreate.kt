// ClipsCreate.kt: route `clips/create`. Two steps like the sketch: 5 "Crear un clip" (pick a video from the gallery with the system
// Photo Picker, so no storage permission; pick a song and the 15 seconds of it) and 6 "Publicar" (who sees it, also on Loops,
// and the note that it goes out without location). The video loses its sound and location when it is picked (see ClipVideoPrep).

package com.mochyy.mochymusic.ui.screens.clips

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.People
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.social.ChatSong
import com.mochyy.mochymusic.ui.component.SkeletonMark
import com.mochyy.mochymusic.ui.component.SkeletonRows
import com.mochyy.mochymusic.ui.screens.recognize.PillButton
import com.mochyy.mochymusic.ui.screens.social.toChatSong

private val Peach = Color(0xFFFFC2A3)
private val Panel = Color(0xFF1C1C1E)

private fun clock(seconds: Int): String = "%d:%02d".format(seconds / 60, seconds % 60)

@Composable
fun ClipsCreateScreen(navController: NavController, viewModel: ClipsCreateViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val ui by viewModel.ui.collectAsState()
    var pickSong by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> uri?.let(viewModel::pick) }
    val pickVideo = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)) }
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val hasVideo = ui.poster != null

    BackHandler(enabled = ui.step == CreateStep.Publish && !ui.publishing) { viewModel.goTo(CreateStep.Edit) }
    LaunchedEffect(ui.done) {
        if (ui.done) {
            ui.result?.let { Toast.makeText(context, it, Toast.LENGTH_LONG).show() }
            navController.navigateUp()
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        ui.poster?.let {
            Image(it.asImageBitmap(), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = if (ui.step == CreateStep.Publish) 0.72f else 0.25f)))
        }
        when (ui.step) {
            CreateStep.Edit -> EditStep(
                ui = ui, top = top, bottom = bottom, hasVideo = hasVideo,
                onClose = { navController.navigateUp() },
                onPickVideo = { pickVideo() },
                onPickSong = { pickSong = true },
                onStart = viewModel::setStart,
                onNext = { viewModel.goTo(CreateStep.Publish) },
            )
            CreateStep.Publish -> PublishStep(
                ui = ui, top = top, bottom = bottom, friendCount = viewModel.friendCount,
                onBack = { viewModel.goTo(CreateStep.Edit) },
                onCaption = viewModel::setCaption,
                onAudience = viewModel::setAudience,
                onAlsoLoops = viewModel::setAlsoLoops,
                onPublish = viewModel::publish,
            )
        }
    }

    if (pickSong) {
        SongPickerSheet(
            viewModel = viewModel,
            onPick = { song, seconds ->
                viewModel.chooseSong(song, seconds)
                pickSong = false
            },
            onClear = {
                viewModel.clearSong()
                pickSong = false
            },
            hasSong = ui.song != null,
            onDismiss = { pickSong = false },
        )
    }
}

@Composable
private fun EditStep(
    ui: CreateUi,
    top: androidx.compose.ui.unit.Dp,
    bottom: androidx.compose.ui.unit.Dp,
    hasVideo: Boolean,
    onClose: () -> Unit,
    onPickVideo: () -> Unit,
    onPickSong: () -> Unit,
    onStart: (Int) -> Unit,
    onNext: () -> Unit,
) {
    Column(Modifier.fillMaxSize().padding(top = top + 8.dp, bottom = bottom + 16.dp, start = 12.dp, end = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            RoundButton(Icons.Rounded.Close, stringResource(R.string.clips_close), onClose)
            Spacer(Modifier.weight(1f))
            if (hasVideo) {
                Row(
                    Modifier
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Color.Black.copy(alpha = 0.38f))
                        .clickable(role = Role.Button, onClick = onPickVideo)
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.Videocam, null, tint = Color.White, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.clips_create_change_video), color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        Spacer(Modifier.weight(1f))
        if (ui.preparing) {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                SkeletonMark(modifier = Modifier.size(width = 72.dp, height = 24.dp), color = Peach)
                Spacer(Modifier.height(12.dp))
                Text(stringResource(R.string.clips_create_preparing), color = Color.White, fontSize = 16.sp)
            }
            Spacer(Modifier.weight(1f))
        } else if (!hasVideo) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(stringResource(R.string.clips_create_title), color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center)
                Spacer(Modifier.height(8.dp))
                Text(stringResource(R.string.clips_create_pick_body), color = Color.White.copy(alpha = 0.75f), fontSize = 16.sp, textAlign = TextAlign.Center)
                ui.problem?.let {
                    Spacer(Modifier.height(12.dp))
                    Text(stringResource(it), color = Color(0xFFFF6B7A), fontSize = 14.sp, textAlign = TextAlign.Center)
                }
                Spacer(Modifier.height(20.dp))
                PillButton(stringResource(R.string.clips_create_pick), onPickVideo, container = Color.White, content = Color.Black, icon = Icons.Rounded.Videocam)
            }
            Spacer(Modifier.weight(1f))
        } else {
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(Panel.copy(alpha = 0.92f)).padding(16.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(48.dp).clip(RoundedCornerShape(10.dp)).background(Color.White.copy(alpha = 0.12f))) {
                        AsyncImage(model = ui.song?.thumbnail, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            ui.song?.title ?: stringResource(R.string.clips_create_no_song), color = Color.White, fontSize = 17.sp,
                            fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            ui.song?.artist ?: stringResource(R.string.clips_create_no_song_sub), color = Color.White.copy(alpha = 0.7f),
                            fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    PillButton(
                        stringResource(if (ui.song == null) R.string.clips_create_choose_song else R.string.clips_create_change_song),
                        onPickSong, container = Color.White.copy(alpha = 0.16f), content = Color.White,
                    )
                }
                if (ui.song != null && ui.songDurationSec > 0) {
                    Spacer(Modifier.height(14.dp))
                    Text(
                        stringResource(if (ui.chorus) R.string.clips_create_chorus_hint else R.string.clips_create_segment_hint),
                        color = Color.White.copy(alpha = 0.8f), fontSize = 14.sp,
                    )
                    val latest = (ui.songDurationSec - ui.lengthSec).coerceAtLeast(0)
                    val description = stringResource(R.string.clips_create_slider_a11y, clock(ui.startSec), clock(ui.startSec + ui.lengthSec))
                    Slider(
                        value = ui.startSec.toFloat(),
                        onValueChange = { onStart(it.toInt()) },
                        valueRange = 0f..latest.toFloat().coerceAtLeast(1f),
                        enabled = latest > 0,
                        colors = SliderDefaults.colors(thumbColor = Peach, activeTrackColor = Peach, inactiveTrackColor = Color.White.copy(alpha = 0.25f)),
                        modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = description },
                    )
                    Row(Modifier.fillMaxWidth()) {
                        Text(clock(ui.startSec), color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp)
                        Spacer(Modifier.weight(1f))
                        Text(stringResource(R.string.clips_create_seconds, ui.lengthSec), color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.weight(1f))
                        Text(clock(ui.startSec + ui.lengthSec), color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp)
                    }
                }
                Spacer(Modifier.height(14.dp))
                PillButton(stringResource(R.string.clips_create_next), onNext, modifier = Modifier.fillMaxWidth(), container = Color.White, content = Color.Black)
            }
        }
    }
}

@Composable
private fun PublishStep(
    ui: CreateUi,
    top: androidx.compose.ui.unit.Dp,
    bottom: androidx.compose.ui.unit.Dp,
    friendCount: Int,
    onBack: () -> Unit,
    onCaption: (String) -> Unit,
    onAudience: (Audience) -> Unit,
    onAlsoLoops: (Boolean) -> Unit,
    onPublish: () -> Unit,
) {
    Column(
        Modifier.fillMaxSize().imePadding().padding(top = top + 8.dp, bottom = bottom + 16.dp, start = 16.dp, end = 16.dp),
    ) {
        Row { RoundButton(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.clips_back), onBack) }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.fillMaxWidth().padding(top = 12.dp), contentAlignment = Alignment.Center) {
                Box(Modifier.width(128.dp).height(200.dp).clip(RoundedCornerShape(16.dp))) {
                    ui.poster?.let { Image(it.asImageBitmap(), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
                    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.7f)))))
                    Column(Modifier.align(Alignment.BottomStart).padding(10.dp)) {
                        Text(ui.song?.title ?: stringResource(R.string.clips_create_no_song), color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(stringResource(R.string.clips_create_seconds_short, ui.lengthSec), color = Color.White.copy(alpha = 0.8f), fontSize = 12.sp)
                    }
                }
            }
            TextField(
                value = ui.caption,
                onValueChange = onCaption,
                placeholder = { Text(stringResource(R.string.clips_publish_caption_hint), color = Color.White.copy(alpha = 0.55f), fontSize = 16.sp) },
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                shape = RoundedCornerShape(28.dp),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.White.copy(alpha = 0.12f), unfocusedContainerColor = Color.White.copy(alpha = 0.12f),
                    focusedTextColor = Color.White, unfocusedTextColor = Color.White, cursorColor = Color.White,
                    focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                ),
                maxLines = 3,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                AudienceCard(
                    selected = ui.audience == Audience.Friends, onClick = { onAudience(Audience.Friends) },
                    icon = { tint -> Icon(Icons.Rounded.People, null, tint = tint, modifier = Modifier.size(26.dp)) },
                    title = stringResource(R.string.clips_publish_friends), subtitle = stringResource(R.string.clips_publish_friends_sub),
                    modifier = Modifier.weight(1f),
                )
                AudienceCard(
                    selected = ui.audience == Audience.Everyone, onClick = { onAudience(Audience.Everyone) },
                    icon = { tint -> Icon(Icons.Rounded.Language, null, tint = tint, modifier = Modifier.size(26.dp)) },
                    title = stringResource(R.string.clips_publish_everyone), subtitle = stringResource(R.string.clips_publish_everyone_sub),
                    modifier = Modifier.weight(1f),
                )
            }
            if (ui.audience == Audience.Friends && friendCount == 0) {
                Text(stringResource(R.string.clips_publish_no_friends), color = Color(0xFFFFB38F), fontSize = 14.sp)
            }
            if (ui.loopsSignedIn) {
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Color.White.copy(alpha = 0.12f)).padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.clips_publish_loops), color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                        Text(stringResource(R.string.clips_publish_loops_sub, ui.loopsServer), color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp)
                    }
                    Switch(
                        checked = ui.alsoLoops,
                        onCheckedChange = onAlsoLoops,
                        colors = SwitchDefaults.colors(checkedTrackColor = Peach, checkedThumbColor = Color(0xFF3A2418)),
                        modifier = Modifier.heightIn(min = 48.dp),
                    )
                }
            }
            Text(stringResource(R.string.clips_publish_no_location), color = Color.White.copy(alpha = 0.8f), fontSize = 14.sp, modifier = Modifier.padding(top = 4.dp))
            ui.result?.let { Text(stringResource(it), color = Color(0xFFFF6B7A), fontSize = 14.sp) }
        }
        Spacer(Modifier.height(12.dp))
        if (ui.publishing) {
            Row(Modifier.fillMaxWidth().heightIn(min = 52.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                SkeletonMark(modifier = Modifier.size(24.dp), color = Peach)
                Spacer(Modifier.width(12.dp))
                Text(stringResource(R.string.clips_publish_working), color = Color.White, fontSize = 16.sp)
            }
        } else {
            PillButton(stringResource(R.string.clips_publish_button), onPublish, modifier = Modifier.fillMaxWidth(), container = Color.White, content = Color.Black)
        }
    }
}

@Composable
private fun AudienceCard(
    selected: Boolean,
    onClick: () -> Unit,
    icon: @Composable (Color) -> Unit,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
) {
    val ink = if (selected) Color.Black else Color.White
    Column(
        modifier
            .heightIn(min = 112.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(if (selected) Color.White else Color.White.copy(alpha = 0.12f))
            .clickable(role = Role.RadioButton, onClick = onClick)
            .semantics { this.selected = selected }
            .padding(16.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        icon(ink)
        Spacer(Modifier.height(12.dp))
        Column {
            Text(title, color = ink, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            Text(subtitle, color = ink.copy(alpha = 0.7f), fontSize = 13.sp)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SongPickerSheet(
    viewModel: ClipsCreateViewModel,
    hasSong: Boolean,
    onPick: (ChatSong, Int) -> Unit,
    onClear: () -> Unit,
    onDismiss: () -> Unit,
) {
    val search by viewModel.search.collectAsState()
    val playing = LocalPlayerConnection.current?.mediaMetadata?.collectAsState()?.value
    val playingSong = playing?.toChatSong()
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = Panel, contentColor = Color.White) {
        Column(Modifier.fillMaxWidth().imePadding().padding(horizontal = 20.dp)) {
            Text(stringResource(R.string.clips_create_choose_song), color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold)
            Spacer(Modifier.height(12.dp))
            TextField(
                value = search.query,
                onValueChange = viewModel::searchSongs,
                placeholder = { Text(stringResource(R.string.clips_create_search_hint), color = Color.White.copy(alpha = 0.55f), fontSize = 15.sp) },
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                shape = RoundedCornerShape(28.dp),
                singleLine = true,
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.White.copy(alpha = 0.10f), unfocusedContainerColor = Color.White.copy(alpha = 0.10f),
                    focusedTextColor = Color.White, unfocusedTextColor = Color.White, cursorColor = Color.White,
                    focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                ),
            )
            Spacer(Modifier.height(8.dp))
            if (playing != null && playingSong != null && search.query.isBlank()) {
                SongRow(playingSong, stringResource(R.string.clips_create_now_playing, playingSong.title)) { onPick(playingSong, playing.duration) }
            }
            if (hasSong && search.query.isBlank()) {
                PillButton(stringResource(R.string.clips_create_no_song_button), onClear, modifier = Modifier.fillMaxWidth(), container = Color.White.copy(alpha = 0.12f), content = Color.White)
            }
            when {
                search.searching -> Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { SkeletonRows(color = Peach) }
                search.failed -> Text(stringResource(R.string.clips_failed), color = Color.White.copy(alpha = 0.75f), modifier = Modifier.padding(16.dp))
                else -> LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    items(search.results, key = { it.id }) { item ->
                        val song = ChatSong(
                            item.id, item.title.take(200), item.artists.joinToString(", ") { it.name }.take(200),
                            item.thumbnail.takeIf { it.startsWith("https://") },
                        )
                        SongRow(song, song.title + ", " + song.artist) { onPick(song, item.duration ?: 0) }
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun SongRow(song: ChatSong, description: String, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description }
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(44.dp).clip(RoundedCornerShape(8.dp)).background(Color.White.copy(alpha = 0.12f))) {
            AsyncImage(model = song.thumbnail, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(song.title, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(song.artist, color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
