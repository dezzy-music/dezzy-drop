// ClipsFriends.kt: the "Amigos" tab. A swipe-up list of the clips of the people I follow (Nostr, NIP-71), public ones and friends-only
// (encrypted) ones. The clip has no sound: its song plays from Dezzy, only the 15 seconds that were chosen, in a loop with the video.

package com.mochyy.mochymusic.ui.screens.clips

import com.mochyy.mochymusic.ui.component.SkeletonMark
import com.mochyy.mochymusic.social.SocialFeatures

import android.content.Context
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.widget.Toast
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.net.toUri
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.LocalPlayerAwareWindowInsets
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.clips.FriendClip
import com.mochyy.mochymusic.playback.queues.YouTubeQueue
import com.mochyy.mochymusic.ui.screens.recognize.PillButton
import com.mochyy.mochymusic.ui.screens.social.SocialAvatar
import com.mochyy.mochymusic.module.catalog.WatchEndpoint
import kotlinx.coroutines.delay

private val FriendAccent = Color(0xFFFFC2A3)

/** plays the video of a friend's clip with no sound: the song comes from Dezzy, whose queue the clips screen keeps and gives back */
@OptIn(UnstableApi::class)
private fun buildFriendClipPlayer(context: Context): ExoPlayer =
    ExoPlayer.Builder(context).build().apply {
        repeatMode = Player.REPEAT_MODE_ONE
        volume = 0f
    }

@Composable
internal fun FriendsClipsContent(
    navController: NavController,
    canPlay: Boolean,
    onAllowMobile: () -> Unit,
    onTakeOverMusic: () -> Unit,
    onCreate: () -> Unit,
    onComments: (FriendClip) -> Unit,
    onClipStarts: () -> Unit = {},
    viewModel: ClipsFriendsViewModel = hiltViewModel(),
) {
    if (!SocialFeatures.Enabled) return
    val clips by viewModel.clips.collectAsState()
    val me by viewModel.me.collectAsState()
    val refreshing by viewModel.refreshing.collectAsState()
    when {
        me == null -> FriendsMessage(
            R.string.clips_friends_no_account_title, R.string.clips_friends_no_account_body,
            R.string.clips_friends_no_account_action,
        ) { navController.navigate("social/welcome") }
        clips.isEmpty() && refreshing -> Column(
            Modifier.fillMaxSize().padding(horizontal = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            SkeletonMark(modifier = Modifier.size(width = 72.dp, height = 24.dp), color = FriendAccent)
            Spacer(Modifier.height(16.dp))
            Text(stringResource(R.string.clips_loading), color = Color.White, fontSize = 16.sp)
        }
        clips.isEmpty() -> FriendsMessage(
            R.string.clips_friends_empty_title, R.string.clips_friends_empty_body,
            R.string.clips_friends_empty_action, onAction = onCreate,
            secondary = R.string.clips_refresh to viewModel::refresh,
        )
        else -> FriendsPager(clips, viewModel, canPlay, onAllowMobile, onTakeOverMusic, onCreate, onComments, onClipStarts)
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun FriendsPager(
    clips: List<FriendClip>,
    viewModel: ClipsFriendsViewModel,
    canPlay: Boolean,
    onAllowMobile: () -> Unit,
    onTakeOverMusic: () -> Unit,
    onCreate: () -> Unit,
    onComments: (FriendClip) -> Unit,
    onClipStarts: () -> Unit,
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val playerConnection = LocalPlayerConnection.current
    val music = playerConnection?.player
    val profiles by viewModel.profiles.collectAsState()
    val pagerState = rememberPagerState(pageCount = { clips.size })
    val current = clips.getOrNull(pagerState.settledPage)
    var paused by remember(current?.id) { mutableStateOf(false) }
    var ready by remember(current?.id) { mutableStateOf(false) }
    var failed by remember(current?.id) { mutableStateOf(false) }
    // the person chose "Completa": the whole song plays and the loop of the piece stops
    var fullSong by remember(current?.id) { mutableStateOf(false) }
    val songStarted = remember { mutableStateOf(false) }
    val pausedState = rememberUpdatedState(paused)
    var hide by remember { mutableStateOf<FriendClip?>(null) }
    val exo = remember { buildFriendClipPlayer(context) }

    DisposableEffect(exo) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> {
                    exo.pause()
                    if (songStarted.value) music?.pause()
                }
                Lifecycle.Event.ON_START -> if (!pausedState.value) {
                    if (exo.currentMediaItem != null) exo.play()
                    if (songStarted.value) music?.play()
                }
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            exo.release()
            if (songStarted.value) music?.pause()
        }
    }

    // the video: straight from its address when public; decrypted into the cache when friends-only
    LaunchedEffect(current?.id, canPlay) {
        val clip = current
        if (clip == null || !canPlay) {
            exo.stop()
            exo.clearMediaItems()
            return@LaunchedEffect
        }
        val uri: Uri? = if (clip.isPrivate) viewModel.localFile(clip)?.let { Uri.fromFile(it) } else clip.url.toUri()
        if (uri == null) {
            failed = true
            return@LaunchedEffect
        }
        exo.setMediaItem(MediaItem.fromUri(uri))
        exo.prepare()
        exo.playWhenReady = true
        ready = true
    }
    LaunchedEffect(paused) {
        if (exo.currentMediaItem != null) exo.playWhenReady = !paused
        if (songStarted.value) music?.playWhenReady = !paused
    }

    // the song: from Dezzy, only the chosen piece, repeated
    LaunchedEffect(current?.id, canPlay) {
        val clip = current
        val song = clip?.song
        // any clip that plays pauses Dezzy's music (and keeps its queue to give it back on leaving)
        if (clip != null && canPlay) onClipStarts()
        if (music == null || clip == null || song == null || !canPlay) {
            if (songStarted.value) {
                music?.pause()
                songStarted.value = false
            }
            return@LaunchedEffect
        }
        if (music.currentMediaItem?.mediaId == song.videoId) {
            music.play()
        } else {
            playerConnection?.playQueue(YouTubeQueue(WatchEndpoint(videoId = song.videoId)))
        }
        songStarted.value = true
        val startMs = clip.songStartSec * 1000L
        val endMs = startMs + clip.songLengthSec * 1000L
        var tries = 0
        while (tries++ < 80 && !(music.currentMediaItem?.mediaId == song.videoId && music.playbackState == Player.STATE_READY)) delay(250)
        music.seekTo(startMs)
        while (!fullSong) {
            delay(300)
            if (music.currentMediaItem?.mediaId != song.videoId) break
            if (music.currentPosition >= endMs) music.seekTo(startMs)
        }
    }

    VerticalPager(state = pagerState, modifier = Modifier.fillMaxSize()) { page ->
        val clip = clips[page]
        val profile = profiles[clip.author]
        FriendClipPage(
            clip = clip,
            name = profile?.nameOrShortKey ?: clip.author.take(6),
            picture = profile?.picture,
            isCurrent = page == pagerState.settledPage,
            exo = exo,
            canPlay = canPlay,
            paused = paused,
            ready = ready,
            failed = failed,
            onTogglePause = { paused = !paused },
            onAllowMobile = onAllowMobile,
            onCreate = onCreate,
            onComments = { onComments(clip) },
            onMore = { hide = clip },
            onPlayFull = {
                val id = clip.song?.videoId ?: return@FriendClipPage
                fullSong = true
                exo.pause()
                paused = true
                songStarted.value = false
                onTakeOverMusic()
                playerConnection?.playQueue(YouTubeQueue(WatchEndpoint(videoId = id)))
            },
        )
    }

    hide?.let { clip ->
        AlertDialog(
            onDismissRequest = { hide = null },
            title = { Text(stringResource(R.string.clips_friends_hide_title)) },
            text = { Text(stringResource(R.string.clips_friends_hide_body)) },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.hide(clip)
                    Toast.makeText(context, R.string.clips_hide_done, Toast.LENGTH_SHORT).show()
                    hide = null
                }) { Text(stringResource(R.string.clips_hide_person)) }
            },
            dismissButton = { TextButton(onClick = { hide = null }) { Text(stringResource(R.string.clips_cancel)) } },
        )
    }
}

@Composable
private fun FriendsMessage(
    title: Int,
    body: Int,
    action: Int,
    secondary: Pair<Int, () -> Unit>? = null,
    onAction: () -> Unit,
) {
    Column(
        Modifier.fillMaxSize().padding(horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(stringResource(title), color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text(stringResource(body), color = Color.White.copy(alpha = 0.7f), fontSize = 16.sp, textAlign = TextAlign.Center)
        Spacer(Modifier.height(20.dp))
        PillButton(stringResource(action), onAction, container = Color.White, content = Color.Black)
        if (secondary != null) {
            Spacer(Modifier.height(12.dp))
            PillButton(stringResource(secondary.first), secondary.second, container = Color.White.copy(alpha = 0.16f), content = Color.White)
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun FriendClipPage(
    clip: FriendClip,
    name: String,
    picture: String?,
    isCurrent: Boolean,
    exo: ExoPlayer,
    canPlay: Boolean,
    paused: Boolean,
    ready: Boolean,
    failed: Boolean,
    onTogglePause: () -> Unit,
    onAllowMobile: () -> Unit,
    onCreate: () -> Unit,
    onComments: () -> Unit,
    onMore: () -> Unit,
    onPlayFull: () -> Unit,
) {
    val bottom = LocalPlayerAwareWindowInsets.current.asPaddingValues().calculateBottomPadding()
    val tall = clip.width > 0 && clip.height.toFloat() / clip.width >= 1.5f
    val caption = clip.caption.ifBlank { stringResource(R.string.clips_no_caption) }
    val pageLabel = stringResource(R.string.clips_a11y_friend_video, name, caption)

    Box(Modifier.fillMaxSize()) {
        if (clip.poster != null) {
            AsyncImage(
                model = clip.poster,
                contentDescription = null,
                contentScale = if (tall) ContentScale.Crop else ContentScale.Fit,
                modifier = Modifier.fillMaxSize(),
            )
        }
        if (isCurrent && canPlay && ready) {
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        useController = false
                        setShutterBackgroundColor(AndroidColor.TRANSPARENT)
                        setKeepContentOnPlayerReset(true)
                    }
                },
                update = {
                    it.resizeMode = if (tall) AspectRatioFrameLayout.RESIZE_MODE_ZOOM else AspectRatioFrameLayout.RESIZE_MODE_FIT
                    it.player = exo
                },
                onRelease = { it.player = null },
                modifier = Modifier.fillMaxSize(),
            )
        }
        Box(
            Modifier
                .fillMaxSize()
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onTogglePause)
                .semantics { contentDescription = pageLabel },
        )
        Box(
            Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.45f)
                .align(Alignment.BottomCenter)
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.78f)))),
        )
        if (isCurrent && canPlay && paused) {
            Icon(Icons.Rounded.PlayArrow, null, tint = Color.White.copy(alpha = 0.9f), modifier = Modifier.align(Alignment.Center).size(72.dp))
        }
        if (isCurrent && canPlay && !ready && !failed) {
            SkeletonMark(modifier = Modifier.align(Alignment.Center).size(width = 72.dp, height = 24.dp), color = FriendAccent)
        }
        if (isCurrent && failed) {
            Text(
                stringResource(R.string.clips_friends_unavailable), color = Color.White, fontSize = 15.sp, textAlign = TextAlign.Center,
                modifier = Modifier.align(Alignment.Center).padding(horizontal = 40.dp),
            )
        }
        if (isCurrent && !canPlay) {
            Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(stringResource(R.string.clips_mobile_data_hint), color = Color.White, fontSize = 14.sp, textAlign = TextAlign.Center)
                Spacer(Modifier.height(12.dp))
                PillButton(stringResource(R.string.clips_play), onAllowMobile, container = Color.White, content = Color.Black, icon = Icons.Rounded.PlayArrow)
            }
        }

        Column(
            Modifier.align(Alignment.BottomEnd).padding(end = 12.dp, bottom = bottom + 150.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            RailButton(Icons.Rounded.Add, Color.White, null, stringResource(R.string.clips_create_open), onCreate)
            RailButton(Icons.Rounded.ChatBubble, Color.White, null, stringResource(R.string.clips_comments_button), onComments)
            RailButton(Icons.Rounded.MoreVert, Color.White, null, stringResource(R.string.clips_more), onMore)
        }

        Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(start = 16.dp, end = 76.dp, bottom = bottom + 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SocialAvatar(clip.author, name, picture, 36.dp)
                Spacer(Modifier.width(8.dp))
                Text(name, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.height(6.dp))
            Row(
                Modifier.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.18f)).padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(if (clip.isPrivate) Icons.Rounded.Lock else Icons.Rounded.Language, null, tint = Color.White, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(4.dp))
                Text(
                    stringResource(if (clip.isPrivate) R.string.clips_friends_chip_private else R.string.clips_friends_chip_public),
                    color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(caption, color = Color.White, fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            clip.song?.let { song ->
                Spacer(Modifier.height(12.dp))
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Color.White.copy(alpha = 0.14f)).padding(start = 8.dp, top = 8.dp, bottom = 8.dp, end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(44.dp).clip(RoundedCornerShape(10.dp)).background(Color.White.copy(alpha = 0.12f))) {
                        AsyncImage(model = song.thumbnail, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(song.title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(song.artist, color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Spacer(Modifier.width(8.dp))
                    val label = stringResource(R.string.clips_friends_play_full_a11y, song.title)
                    Box(
                        Modifier
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(50))
                            .background(Color.White)
                            .clickable(role = Role.Button, onClick = onPlayFull)
                            .semantics { contentDescription = label }
                            .padding(horizontal = 18.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(stringResource(R.string.clips_complete_button), color = Color.Black, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}
