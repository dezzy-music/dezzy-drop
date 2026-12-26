// ClipsScreen.kt: "Clips". A full-screen, swipe-up list of short music videos. "Para ti" plays videos straight from
// Loops (never copied elsewhere); "Amigos" is a placeholder until clips from friends arrive. Dezzy's own music
// pauses while a clip plays and carries on when you leave, if it was playing.

package com.mochyy.mochymusic.ui.screens.clips

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AllInclusive
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.getSystemService
import androidx.core.net.toUri
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.LocalDatabase
import com.mochyy.mochymusic.LocalPlayerAwareWindowInsets
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.ui.player.share.item.ItemShare
import com.mochyy.mochymusic.ui.player.share.item.ShareItem
import com.mochyy.mochymusic.ui.player.share.item.ShareKind
import com.mochyy.mochymusic.clips.ClipSong
import com.mochyy.mochymusic.clips.ClipsCache
import com.mochyy.mochymusic.clips.loops.LoopsVideo
import com.mochyy.mochymusic.constants.ClipsMusicOnlyKey
import com.mochyy.mochymusic.constants.ClipsWifiOnlyKey
import com.mochyy.mochymusic.db.entities.SongEntity
import com.mochyy.mochymusic.module.catalog.WatchEndpoint
import com.mochyy.mochymusic.playback.PlayerConnection
import com.mochyy.mochymusic.playback.queues.ListQueue
import com.mochyy.mochymusic.playback.queues.YouTubeQueue
import com.mochyy.mochymusic.ui.component.SkeletonPage
import com.mochyy.mochymusic.ui.menu.AddToPlaylistDialog
import com.mochyy.mochymusic.ui.screens.recognize.PillButton
import com.mochyy.mochymusic.ui.screens.search.searchRoute
import com.mochyy.mochymusic.utils.rememberPreference
import kotlinx.coroutines.delay
import android.graphics.Color as AndroidColor

private val Accent = Color(0xFFFFC2A3)
private val Scrim = Color.Black.copy(alpha = 0.38f)

/** the two tabs; the second batch of Clips fills "Friends" in without touching "For you" */
private enum class ClipsTab { ForYou, Friends }

@OptIn(UnstableApi::class)
internal fun buildClipPlayer(context: Context): ExoPlayer =
    ExoPlayer.Builder(context)
        .setMediaSourceFactory(DefaultMediaSourceFactory(ClipsCache.dataSourceFactory(context)))
        .setAudioAttributes(
            AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(),
            true,
        )
        .build()
        .apply { repeatMode = Player.REPEAT_MODE_ONE }

/**
 * pauses Dezzy's music while a clip plays, and gives it back on leaving if it was playing.
 * A friend's clip plays its song through Dezzy, which replaces the queue: the queue is kept
 * first and put back on leaving, at the same song and second.
 */
private class MusicDuck(private val connection: PlayerConnection?) {
    private var wasPlaying = false
    private var ducked = false
    private var giveBack = true
    private var savedItems: List<MediaItem> = emptyList()
    private var savedIndex = 0
    private var savedPosition = 0L

    fun clipStarted() {
        val player = connection?.player ?: return
        if (!ducked) {
            ducked = true
            wasPlaying = player.playWhenReady
        }
        player.pause()
    }

    /** a friend's clip is about to play its song through Dezzy: keep the queue to give it back */
    fun beforeQueueTakeOver() {
        val player = connection?.player ?: return
        if (savedItems.isEmpty() && player.mediaItemCount > 0) {
            savedItems = (0 until player.mediaItemCount).map { player.getMediaItemAt(it) }
            savedIndex = player.currentMediaItemIndex.coerceAtLeast(0)
            savedPosition = player.currentPosition.coerceAtLeast(0L)
        }
        clipStarted()
    }

    /** a song was chosen from a clip: it keeps playing when the screen closes */
    fun keepSongPlaying() {
        giveBack = false
    }

    fun release() {
        val c = connection ?: return
        if (!ducked || !giveBack) return
        if (savedItems.isNotEmpty()) {
            val queue = ListQueue(items = savedItems, startIndex = savedIndex, position = savedPosition)
            if (wasPlaying) c.playQueue(queue) else c.service.playQueue(queue, playWhenReady = false)
        } else if (wasPlaying) {
            c.player.play()
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
fun ClipsScreen(navController: NavController, viewModel: ClipsViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val playerConnection = LocalPlayerConnection.current
    val database = LocalDatabase.current
    val ui by viewModel.ui.collectAsState()
    val complete by viewModel.complete.collectAsState()
    val songs by viewModel.songs.collectAsState()
    val (wifiOnly) = rememberPreference(ClipsWifiOnlyKey, true)
    val (musicOnly, setMusicOnly) = rememberPreference(ClipsMusicOnlyKey, true)
    var tab by rememberSaveable { mutableIntStateOf(ClipsTab.ForYou.ordinal) }
    var allowMobile by rememberSaveable { mutableStateOf(false) }
    var decideFor by remember { mutableStateOf<LoopsVideo?>(null) }
    var addToList by remember { mutableStateOf<ClipSong?>(null) }
    var commentsFor by remember { mutableStateOf<CommentsTarget?>(null) }

    val pageCount = ui.clips.size + if (ui.ended) 1 else 0
    val pagerState = rememberPagerState(pageCount = { pageCount })
    val current = ui.clips.getOrNull(pagerState.settledPage)
    val currentState = rememberUpdatedState(current)
    var paused by remember(current?.id) { mutableStateOf(false) }
    val pausedState = rememberUpdatedState(paused)
    val metered = remember(current?.id) { context.getSystemService<ConnectivityManager>()?.isActiveNetworkMetered == true }
    val canPlay = !(wifiOnly && metered && !allowMobile)

    val exo = remember { buildClipPlayer(context) }
    val duck = remember { MusicDuck(playerConnection) }

    DisposableEffect(exo) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (isPlaying) duck.clipStarted()
            }

            override fun onPlayerError(error: PlaybackException) {
                val cause = error.cause
                if (cause is HttpDataSource.InvalidResponseCodeException && cause.responseCode == 404) {
                    currentState.value?.let { viewModel.drop(it) }
                }
            }
        }
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> exo.pause()
                Lifecycle.Event.ON_START -> if (!pausedState.value && exo.currentMediaItem != null) exo.play()
                else -> Unit
            }
        }
        exo.addListener(listener)
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            exo.removeListener(listener)
            exo.release()
            duck.release()
        }
    }

    LaunchedEffect(pagerState.settledPage, ui.clips.size) { viewModel.onPage(pagerState.settledPage) }

    LaunchedEffect(current?.id, canPlay, tab) {
        val url = current?.playUrl
        if (tab != ClipsTab.ForYou.ordinal || url == null || !canPlay) {
            exo.stop()
            exo.clearMediaItems()
            return@LaunchedEffect
        }
        exo.setMediaItem(MediaItem.fromUri(url))
        exo.prepare()
        exo.playWhenReady = true
    }
    LaunchedEffect(paused) { if (exo.currentMediaItem != null) exo.playWhenReady = !paused }

    fun toast(res: Int) = Toast.makeText(context, res, Toast.LENGTH_SHORT).show()

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (tab == ClipsTab.ForYou.ordinal) {
            ForYouContent(
                ui = ui,
                musicOnly = musicOnly,
                pageCount = pageCount,
                pagerState = pagerState,
                exo = exo,
                canPlay = canPlay,
                paused = paused,
                songs = songs,
                onTogglePause = { paused = !paused },
                onAllowMobile = { allowMobile = true },
                onLike = { clip -> if (ui.signedIn) viewModel.toggleLike(clip) else navController.navigate("clips/loops-login") },
                onComments = { clip -> commentsFor = CommentsTarget.Loops(clip) },
                onCreate = { navController.navigate("clips/create") },
                onShare = { clip -> shareClip(context, clip) },
                onMore = { decideFor = it },
                onComplete = { viewModel.complete(it) },
                onRetry = viewModel::retry,
                onRefresh = viewModel::restart,
                onShowEverything = {
                    setMusicOnly(false)
                    viewModel.restart()
                },
            )
        } else {
            FriendsClipsContent(
                navController = navController,
                canPlay = canPlay,
                onAllowMobile = { allowMobile = true },
                onTakeOverMusic = { duck.keepSongPlaying() },
                onClipStarts = { duck.beforeQueueTakeOver() },
                onCreate = { navController.navigate("clips/create") },
                onComments = { commentsFor = CommentsTarget.Friend(it) },
            )
        }
        ClipsTopBar(
            selected = tab,
            onSelect = { tab = it },
            onBack = { navController.navigateUp() },
            onCreate = { navController.navigate("clips/create") },
            onAccount = { navController.navigate("clips/loops-login") },
        )
    }

    commentsFor?.let { target ->
        CommentsSheet(
            target = target,
            onDismiss = { commentsFor = null },
            onSignIn = {
                commentsFor = null
                navController.navigate("clips/loops-login")
            },
        )
    }

    decideFor?.let { clip ->
        DecideSheet(
            clip = clip,
            signedIn = ui.signedIn,
            viewModel = viewModel,
            onDismiss = { decideFor = null },
            onFiltersChanged = viewModel::restart,
            onOpenLoops = { openInLoops(context, clip) },
            onToast = { toast(it) },
        )
    }

    CompleteSheet(
        state = complete,
        onDismiss = viewModel::dismissComplete,
        onRetry = { clip -> viewModel.complete(clip) },
        onListen = { song ->
            // the song takes over: the clip stops and Dezzy's music is left playing on leaving
            exo.pause()
            paused = true
            duck.keepSongPlaying()
            val id = song.youtubeVideoId
            if (id != null) {
                playerConnection?.playQueue(YouTubeQueue(WatchEndpoint(videoId = id)))
            } else {
                navController.navigate(searchRoute("${song.title} ${song.artist}"))
            }
            viewModel.dismissComplete()
        },
        onAddToList = { song ->
            addToList = song
            viewModel.dismissComplete()
        },
    )

    addToList?.let { song ->
        val videoId = song.youtubeVideoId
        if (videoId != null) {
            AddToPlaylistDialog(
                isVisible = true,
                onGetSong = {
                    // a song already in the library is left as it is
                    database.withTransaction { insert(SongEntity(id = videoId, title = song.title, thumbnailUrl = song.coverUrl)) }
                    listOf(videoId)
                },
                onDismiss = { addToList = null },
                topSongId = videoId,
                topSongArtworkUrl = song.coverUrl,
            )
        }
    }
}

@Composable
private fun ClipsTopBar(selected: Int, onSelect: (Int) -> Unit, onBack: () -> Unit, onCreate: () -> Unit, onAccount: () -> Unit) {
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    Row(
        Modifier.fillMaxWidth().padding(top = top + 8.dp, start = 12.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RoundButton(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.clips_back), onBack)
        Spacer(Modifier.weight(1f))
        Row(
            Modifier.clip(RoundedCornerShape(50)).background(Scrim).padding(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TabPill(stringResource(R.string.clips_tab_for_you), selected == ClipsTab.ForYou.ordinal) { onSelect(ClipsTab.ForYou.ordinal) }
            TabPill(stringResource(R.string.clips_tab_friends), selected == ClipsTab.Friends.ordinal) { onSelect(ClipsTab.Friends.ordinal) }
        }
        Spacer(Modifier.weight(1f))
        RoundButton(Icons.Rounded.Videocam, stringResource(R.string.clips_create_a11y), onCreate)
        Spacer(Modifier.width(8.dp))
        RoundButton(Icons.Rounded.AllInclusive, stringResource(R.string.clips_loops_account), onAccount)
    }
}

@Composable
private fun TabPill(text: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(50))
            .background(if (selected) Color.White else Color.Transparent)
            .clickable(role = Role.Tab, onClick = onClick)
            .semantics { this.selected = selected }
            .padding(horizontal = 18.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = if (selected) Color.Black else Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
internal fun RoundButton(icon: ImageVector, description: String, onClick: () -> Unit) {
    Box(
        Modifier
            .size(48.dp)
            .clip(CircleShape)
            .background(Scrim)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(24.dp))
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun ForYouContent(
    ui: ClipsUi,
    musicOnly: Boolean,
    pageCount: Int,
    pagerState: androidx.compose.foundation.pager.PagerState,
    exo: ExoPlayer,
    canPlay: Boolean,
    paused: Boolean,
    songs: Map<String, ClipSong>,
    onTogglePause: () -> Unit,
    onAllowMobile: () -> Unit,
    onLike: (LoopsVideo) -> Unit,
    onComments: (LoopsVideo) -> Unit,
    onCreate: () -> Unit,
    onShare: (LoopsVideo) -> Unit,
    onMore: (LoopsVideo) -> Unit,
    onComplete: (LoopsVideo) -> Unit,
    onRetry: () -> Unit,
    onRefresh: () -> Unit,
    onShowEverything: () -> Unit,
) {
    if (ui.clips.isEmpty()) {
        StateMessage(ui, musicOnly, onRetry, onShowEverything)
        return
    }
    VerticalPager(state = pagerState, modifier = Modifier.fillMaxSize()) { page ->
        val clip = ui.clips.getOrNull(page)
        if (clip == null) {
            EndPage(onRefresh)
        } else {
            ClipPage(
                clip = clip,
                isCurrent = page == pagerState.settledPage,
                exo = exo,
                canPlay = canPlay,
                paused = paused,
                song = songs[clip.id],
                signedIn = ui.signedIn,
                onTogglePause = onTogglePause,
                onAllowMobile = onAllowMobile,
                onLike = { onLike(clip) },
                onComments = { onComments(clip) },
                onCreate = onCreate,
                onShare = { onShare(clip) },
                onMore = { onMore(clip) },
                onComplete = { onComplete(clip) },
            )
        }
    }
}

@Composable
private fun StateMessage(ui: ClipsUi, musicOnly: Boolean, onRetry: () -> Unit, onShowEverything: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        if (ui.loading && ui.problem == null) {
            SkeletonPage(color = Accent)
            Spacer(Modifier.height(16.dp))
            Text(stringResource(R.string.clips_loading), color = Color.White, fontSize = 16.sp)
            return@Column
        }
        val message = when (ui.problem) {
            ClipsProblem.Offline -> R.string.clips_offline
            ClipsProblem.RateLimited -> R.string.clips_rate_limited
            ClipsProblem.Empty -> R.string.clips_empty
            else -> R.string.clips_failed
        }
        Text(stringResource(message), color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        if (ui.problem == ClipsProblem.Empty && musicOnly) {
            Spacer(Modifier.height(8.dp))
            Text(stringResource(R.string.clips_empty_hint), color = Color.White.copy(alpha = 0.7f), fontSize = 14.sp, textAlign = TextAlign.Center)
            Spacer(Modifier.height(20.dp))
            PillButton(stringResource(R.string.clips_show_everything), onShowEverything, container = Color.White, content = Color.Black)
            Spacer(Modifier.height(12.dp))
        } else {
            Spacer(Modifier.height(20.dp))
        }
        PillButton(stringResource(R.string.clips_retry), onRetry, container = Color.White.copy(alpha = 0.16f), content = Color.White)
    }
}

@Composable
private fun EndPage(onRefresh: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(stringResource(R.string.clips_ended), color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text(stringResource(R.string.clips_ended_hint), color = Color.White.copy(alpha = 0.7f), fontSize = 14.sp, textAlign = TextAlign.Center)
        Spacer(Modifier.height(20.dp))
        PillButton(stringResource(R.string.clips_refresh), onRefresh, container = Color.White, content = Color.Black)
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun ClipPage(
    clip: LoopsVideo,
    isCurrent: Boolean,
    exo: ExoPlayer,
    canPlay: Boolean,
    paused: Boolean,
    song: ClipSong?,
    signedIn: Boolean,
    onTogglePause: () -> Unit,
    onAllowMobile: () -> Unit,
    onLike: () -> Unit,
    onComments: () -> Unit,
    onCreate: () -> Unit,
    onShare: () -> Unit,
    onMore: () -> Unit,
    onComplete: () -> Unit,
) {
    val bottom = LocalPlayerAwareWindowInsets.current.asPaddingValues().calculateBottomPadding()
    val tall = clip.width > 0 && clip.height.toFloat() / clip.width >= 1.5f
    var progress by remember(clip.id) { mutableFloatStateOf(0f) }
    if (isCurrent && canPlay) {
        LaunchedEffect(exo, clip.id) {
            while (true) {
                val d = exo.duration
                progress = if (d > 0) (exo.currentPosition.toFloat() / d).coerceIn(0f, 1f) else 0f
                delay(200)
            }
        }
    }
    val caption = clip.caption.ifBlank { stringResource(R.string.clips_no_caption) }
    val pageLabel = stringResource(R.string.clips_a11y_video, clip.handle, caption)

    Box(Modifier.fillMaxSize()) {
        AsyncImage(
            model = clip.thumbnailUrl,
            contentDescription = null,
            contentScale = if (tall) ContentScale.Crop else ContentScale.Fit,
            modifier = Modifier.fillMaxSize(),
        )
        if (isCurrent && canPlay) {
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
        // a tap on the video pauses it or plays it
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
        if (isCurrent && !canPlay) {
            Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(stringResource(R.string.clips_mobile_data_hint), color = Color.White, fontSize = 14.sp, textAlign = TextAlign.Center)
                Spacer(Modifier.height(12.dp))
                PillButton(stringResource(R.string.clips_play), onAllowMobile, container = Color.White, content = Color.Black, icon = Icons.Rounded.PlayArrow)
            }
        }

        // the rail on the right
        Column(
            Modifier.align(Alignment.BottomEnd).padding(end = 12.dp, bottom = bottom + 150.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            RailButton(Icons.Rounded.Add, Color.White, null, stringResource(R.string.clips_create_a11y), onCreate)
            val clipLikeTarget = com.mochyy.mochymusic.ui.player.rememberLikeTarget()
            Box(modifier = clipLikeTarget.modifier) {
                RailButton(
                    icon = if (clip.hasLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                    tint = if (clip.hasLiked) Accent else Color.White,
                    label = compactCount(clip.likes),
                    description = stringResource(if (clip.hasLiked) R.string.clips_unlike else R.string.clips_like) + ", " + compactCount(clip.likes),
                    onClick = { clipLikeTarget.like(clip.hasLiked, onLike) },
                )
            }
            RailButton(Icons.Rounded.ChatBubble, Color.White, compactCount(clip.comments), stringResource(R.string.clips_comments, compactCount(clip.comments)), onComments)
            RailButton(Icons.Rounded.Share, Color.White, null, stringResource(R.string.clips_share), onShare)
            RailButton(Icons.Rounded.MoreVert, Color.White, null, stringResource(R.string.clips_more), onMore)
        }

        // who made it, what it says and the "Completa" card
        Column(
            Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(start = 16.dp, end = 76.dp, bottom = bottom + 16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Avatar(clip)
                Spacer(Modifier.width(8.dp))
                Text(clip.handle, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                Spacer(Modifier.width(8.dp))
                Row(
                    Modifier.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.18f)).padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.Language, null, tint = Color.White, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(stringResource(R.string.clips_from_loops), color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(hashtagged(caption), color = Color.White, fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(12.dp))
            CompleteCard(song = song, description = stringResource(R.string.clips_a11y_complete, clip.handle, caption), onClick = onComplete)
        }

        if (isCurrent && canPlay) {
            Box(
                Modifier.align(Alignment.BottomStart).fillMaxWidth(progress).height(3.dp).background(Accent),
            )
        }
    }
}

@Composable
private fun CompleteCard(song: ClipSong?, description: String, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(Color.White.copy(alpha = 0.14f))
            .padding(start = 14.dp, top = 8.dp, bottom = 8.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.GraphicEq, null, tint = Color.White, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                song?.title ?: stringResource(R.string.clips_complete_question),
                color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Text(
                song?.artist ?: stringResource(R.string.clips_complete_sub),
                color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(8.dp))
        Box(
            Modifier
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(50))
                .background(Color.White)
                .clickable(role = Role.Button, onClick = onClick)
                .semantics { contentDescription = description }
                .padding(horizontal = 18.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(stringResource(R.string.clips_complete_button), color = Color.Black, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
internal fun RailButton(icon: ImageVector, tint: Color, label: String?, description: String, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier
                .size(48.dp)
                .clip(CircleShape)
                .background(Scrim)
                .clickable(role = Role.Button, onClick = onClick)
                .semantics { contentDescription = description },
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, null, tint = tint, modifier = Modifier.size(24.dp))
        }
        if (label != null) Text(label, color = Color.White, fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp))
    }
}

@Composable
private fun Avatar(clip: LoopsVideo) {
    Box(
        Modifier.size(36.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.25f)),
        contentAlignment = Alignment.Center,
    ) {
        Text(clip.username.firstOrNull()?.uppercase() ?: "?", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        if (clip.avatarUrl != null) {
            AsyncImage(model = clip.avatarUrl, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
    }
}

/** the caption with its #tags in Dezzy's accent colour */
private fun hashtagged(text: String): AnnotatedString = buildAnnotatedString {
    text.split(' ').forEachIndexed { i, word ->
        if (i > 0) append(' ')
        if (word.startsWith("#") && word.length > 1) {
            withStyle(SpanStyle(color = Accent)) { append(word) }
        } else {
            append(word)
        }
    }
}

internal fun compactCount(n: Long): String = when {
    n >= 1_000_000 -> String.format(java.util.Locale.getDefault(), "%.1f M", n / 1_000_000.0)
    n >= 1_000 -> String.format(java.util.Locale.getDefault(), "%.1f k", n / 1_000.0)
    else -> n.toString()
}

/** opens the video's own page on Loops in the browser (https only) */
internal fun openInLoops(context: Context, clip: LoopsVideo) {
    if (!clip.url.startsWith("https://")) return
    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, clip.url.toUri())) }
}

private fun shareClip(context: Context, clip: LoopsVideo) {
    if (clip.url.isBlank()) return
    // the clip's page on Loops is not YouTube's, so it only travels as the text, never inside Dezzy's own link
    ItemShare.open(
        ShareItem(
            kind = ShareKind.CLIP,
            title = clip.displayName.ifBlank { clip.username },
            subtitle = clip.caption.ifBlank { null },
            imageUrl = clip.thumbnailUrl,
            text = clip.url,
        ),
    )
}
