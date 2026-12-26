package com.mochyy.mochymusic.movies

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.view.ViewGroup
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.hls.HlsManifest
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.trackselection.AdaptiveTrackSelection
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.ui.PlayerView
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.cast.CastHub
import com.mochyy.mochymusic.ui.theme.MochyTheme
import com.mochyy.mochymusic.utils.AppProxy
import com.mochyy.mochymusic.video.ui.components.shared.ShimmerBone
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit

internal fun openLiveChannel(context: Context, channel: LiveChannel) = context.startActivity(
    Intent(context, LiveChannelActivity::class.java).putExtra("url", channel.url).putExtra("name", channel.name).putExtra("logo", channel.logo)
        .putExtra("group", channel.groupRes?.let(context::getString)),
)

/**
 * plays one open channel; always dark, as a video page is. It has no progress bar: a channel is always now. With a tv connected the channel
 * goes there and this page only shows that it did.
 */
@androidx.annotation.OptIn(UnstableApi::class)
class LiveChannelActivity : ComponentActivity() {
    private var player by mutableStateOf<ExoPlayer?>(null)
    private var waiting by mutableStateOf(true)
    private var failed by mutableStateOf(false)
    private var playing by mutableStateOf(true)
    private var onTv by mutableStateOf(false)

    // true once a picture was seen: from then on a cut keeps the last picture instead of covering it
    private var seen by mutableStateOf(false)

    // the place in the channel's window was already chosen for this load
    private var placed = false
    private var recoveries = 0
    private var readyAt = 0L
    private var pausedAt = 0L
    private var recovering: Job? = null

    private val url by lazy { intent.getStringExtra("url").orEmpty() }
    private val name by lazy { intent.getStringExtra("name").orEmpty() }
    private val logo by lazy { intent.getStringExtra("logo") }
    private val group by lazy { intent.getStringExtra("group") }

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(com.mochyy.mochymusic.i18n.AppLanguage.wrapActivityContext(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (url.isEmpty()) return finish()
        val bars = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        enableEdgeToEdge(bars, bars)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContent {
            MochyTheme(darkTheme = true, pureBlack = true) { Page() }
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                LiveOnTv.watching = url
                CastHub.channelOpened(url, name, logo)
                LiveOnTv.url.collect {
                    onTv = it == url
                    if (onTv) release() else start()
                }
            }
        }
    }

    @Composable
    private fun Page() {
        var controls by remember { mutableStateOf(true) }
        val tvPlaying by LiveOnTv.playing.collectAsState()
        val failure by LiveOnTv.failure.collectAsState()
        // each touch counts again
        var touched by remember { mutableStateOf(0) }
        val stay = !seen || failed || onTv || !playing
        LaunchedEffect(controls, touched, stay) {
            if (controls && !stay) {
                delay(ControlsMs)
                controls = false
            }
        }
        Box(
            Modifier.fillMaxSize().background(Color.Black)
                .clickable(remember { MutableInteractionSource() }, null) { controls = !controls; touched++ },
        ) {
            if (!onTv) AndroidView(
                factory = { context ->
                    PlayerView(context).apply {
                        layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                        useController = false
                        setKeepContentOnPlayerReset(true)
                        setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER)
                    }
                },
                update = { it.player = player },
                onRelease = { it.player = null },
                modifier = Modifier.fillMaxSize().safeDrawingPadding(),
            )
            if (waiting && !failed && !onTv) {
                if (seen) ShimmerBone(Modifier.align(Alignment.BottomCenter).safeDrawingPadding().padding(bottom = 22.dp).width(120.dp).height(5.dp), CircleShape)
                else ShimmerBone(Modifier.align(Alignment.Center).fillMaxWidth().aspectRatio(16f / 9f), RectangleShape)
            }
            if (onTv) Notice(if (tvPlaying) R.string.livetv_on_tv else R.string.livetv_tv_opening, R.string.livetv_watch_here) { LiveOnTv.backToPhone() }
            else if (failed) Notice(R.string.livetv_channel_failed, R.string.livetv_retry) { retry() }

            failure?.takeIf { it.url == url && !onTv }?.let { TvFailure(it.text) }

            AnimatedVisibility(controls || stay, enter = fadeIn(), exit = fadeOut()) {
                Box(Modifier.fillMaxSize()) {
                    Row(
                        Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = .72f), Color.Transparent)))
                            .safeDrawingPadding().padding(start = 6.dp, end = 6.dp, top = 6.dp, bottom = 26.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Round(R.drawable.arrow_back, R.string.livetv_back) { finish() }
                        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                name, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold, maxLines = 1,
                                overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false).padding(horizontal = 4.dp),
                            )
                            Text(
                                stringResource(R.string.exp_live), color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(start = 6.dp).clip(CircleShape).background(LiveRed).padding(horizontal = 9.dp, vertical = 3.dp),
                            )
                        }
                        if (CastHub.takesChannels) {
                            Round(if (onTv) R.drawable.cast_connected else R.drawable.cast, R.string.livetv_cast) {
                                CastHub.castChannel(this@LiveChannelActivity, url, name, logo)
                            }
                        }
                        Round(R.drawable.share, R.string.share) {
                            // the card carries the name, the kind of channel and the logo; never the channel's address or the list's
                            com.mochyy.mochymusic.ui.player.share.item.ItemShareActivity.open(
                                this@LiveChannelActivity,
                                com.mochyy.mochymusic.ui.player.share.item.ShareItem(
                                    kind = com.mochyy.mochymusic.ui.player.share.item.ShareKind.TV,
                                    title = name,
                                    detail = group?.takeIf { it.isNotBlank() },
                                    imageUrl = logo?.takeIf { it.startsWith("https://") && '?' !in it && '#' !in it && '@' !in it },
                                    text = name,
                                ),
                            )
                        }
                    }
                    if (seen && !failed && !onTv) Box(
                        Modifier.align(Alignment.Center).size(72.dp).clip(CircleShape).background(Color.Black.copy(alpha = .5f))
                            .clickable { touched++; toggle() },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painterResource(if (playing) R.drawable.pause else R.drawable.play),
                            stringResource(if (playing) R.string.pause else R.string.play), tint = Color.White, modifier = Modifier.size(34.dp),
                        )
                    }
                }
            }
        }
    }

    @Composable
    private fun Round(icon: Int, label: Int, onClick: () -> Unit) {
        Box(Modifier.size(48.dp).clip(CircleShape).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
            Icon(painterResource(icon), stringResource(label), tint = Color.White, modifier = Modifier.size(24.dp))
        }
    }

    @Composable
    private fun androidx.compose.foundation.layout.BoxScope.Notice(text: Int, action: Int, onClick: () -> Unit) {
        Column(Modifier.align(Alignment.Center).padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(stringResource(text), color = Color.White, fontSize = 15.sp, textAlign = TextAlign.Center)
            Text(
                stringResource(action), color = Color.Black, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(top = 14.dp).clip(CircleShape).background(Color.White).clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 12.dp),
            )
        }
    }

    // the tv couldn't open it: said here, over the channel that goes on on the phone
    @Composable
    private fun androidx.compose.foundation.layout.BoxScope.TvFailure(text: Int) {
        Row(
            Modifier.align(Alignment.BottomCenter).safeDrawingPadding().padding(horizontal = 16.dp, vertical = 40.dp)
                .clip(androidx.compose.foundation.shape.RoundedCornerShape(22.dp)).background(Color(0xF01C1C20)).padding(start = 18.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(text), color = Color.White, fontSize = 14.sp, modifier = Modifier.weight(1f, fill = false))
            Text(
                stringResource(R.string.livetv_retry), color = Color.Black, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(start = 12.dp).clip(CircleShape).background(Color.White).clickable {
                    LiveOnTv.forgetFailure()
                    if (!CastHub.channelAgain(url, name, logo)) CastHub.castChannel(this@LiveChannelActivity, url, name, logo)
                }.padding(horizontal = 16.dp, vertical = 12.dp),
            )
            Round(R.drawable.close, R.string.livetv_tv_close) { LiveOnTv.forgetFailure() }
        }
    }

    private fun toggle() {
        val p = player ?: return
        if (p.playWhenReady) {
            pausedAt = SystemClock.elapsedRealtime()
            p.pause()
        } else {
            // after a real pause it goes back to what is on now
            if (SystemClock.elapsedRealtime() - pausedAt > PauseMs) goLive()
            p.play()
        }
    }

    private fun goLive() {
        placed = false
        val p = player ?: return
        val stopped = p.playbackState == Player.STATE_IDLE || p.playbackState == Player.STATE_ENDED
        p.seekToDefaultPosition()
        // stopped, what it knows of the channel is old: the new list places it
        if (stopped) p.prepare() else place(p, p.currentTimeline)
    }

    private fun retry() {
        recovering?.cancel()
        failed = false
        waiting = true
        recoveries = 0
        goLive()
        player?.play()
    }

    // a cut of the network or of the channel: it is asked for again a few times before the person is told
    private fun recover() {
        if (seen && recoveries < MaxRecoveries) {
            recoveries++
            waiting = true
            recovering?.cancel()
            recovering = lifecycleScope.launch {
                delay(1_000L * recoveries)
                goLive()
            }
        } else {
            waiting = false
            failed = true
        }
    }

    /**
     * Starting right at the edge leaves nothing kept for when a piece is late, which is what cut the picture every so often. This goes as
     * far back as the channel lets, with two pieces to spare so that it doesn't fall out of what the channel keeps.
     */
    private fun place(p: ExoPlayer, timeline: Timeline) {
        if (placed || timeline.isEmpty) return
        val window = timeline.getWindow(p.currentMediaItemIndex, Timeline.Window())
        if (window.isPlaceholder) return
        placed = true
        val target = (p.currentManifest as? HlsManifest)?.mediaPlaylist?.targetDurationUs?.div(1_000L) ?: return
        val length = window.durationMs
        if (!window.isLive || length == C.TIME_UNSET || target <= 0L) return
        val back = (length - 2 * target).coerceAtMost(FarthestMs).coerceAtLeast(3 * target)
        val now = p.currentPosition
        val to = length - back
        if (to >= 0L && now - to > 1_000L) p.seekTo(to)
    }

    private fun start() {
        if (player != null) return
        failed = false
        waiting = true
        seen = false
        placed = false
        playing = true
        recoveries = 0
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val http = AppProxy.sharedClient.newBuilder()
            // some channels send from a safe address to one that isn't
            .followSslRedirects(true)
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()
        val patient = object : DefaultLoadErrorHandlingPolicy() {
            // a channel that never answered is told soon, one that was playing is worth insisting on
            override fun getMinimumLoadableRetryCount(dataType: Int): Int = if (seen) 8 else 2
        }
        player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(OkHttpDataSource.Factory(http).setDefaultRequestProperties(LiveOnTv.headers)).setLoadErrorHandlingPolicy(patient))
            .setLoadControl(
                DefaultLoadControl.Builder()
                    .setBufferDurationsMs(50_000, 60_000, StartBufferMs, AfterCutBufferMs)
                    .setPrioritizeTimeOverSizeThresholds(true)
                    .build(),
            )
            // climbs in quality slowly and only with speed to spare
            .setTrackSelector(DefaultTrackSelector(this, AdaptiveTrackSelection.Factory(15_000, 25_000, 25_000, .6f)))
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
        player?.apply {
            // asking for the audio pauses the music that was playing
            setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true)
            setHandleAudioBecomingNoisy(true)
            val self = this
            addListener(object : Player.Listener {
                override fun onTimelineChanged(timeline: Timeline, reason: Int) = place(self, timeline)

                override fun onRenderedFirstFrame() {
                    seen = true
                }

                override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                    playing = playWhenReady
                }

                override fun onPlaybackStateChanged(state: Int) {
                    when (state) {
                        Player.STATE_BUFFERING -> {
                            waiting = true
                            // it held for a while, so the tries start again
                            if (readyAt > 0L && SystemClock.elapsedRealtime() - readyAt > 30_000L) recoveries = 0
                            readyAt = 0L
                        }
                        Player.STATE_READY -> {
                            waiting = false
                            // a channel with sound only never shows a picture
                            if (currentTracks.groups.none { it.type == C.TRACK_TYPE_VIDEO && it.isSelected }) seen = true
                            readyAt = SystemClock.elapsedRealtime()
                        }
                        // a channel has no end, its list stopped growing
                        Player.STATE_ENDED -> recover()
                        else -> Unit
                    }
                }

                override fun onPlayerError(error: PlaybackException) {
                    if (readyAt > 0L && SystemClock.elapsedRealtime() - readyAt > 30_000L) recoveries = 0
                    readyAt = 0L
                    // paused for longer than the channel keeps, so it jumps back to what is on now
                    if (error.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW && recoveries < MaxRecoveries) {
                        recoveries++
                        goLive()
                    } else recover()
                }
            })
            setMediaItem(
                MediaItem.Builder().setUri(url)
                    // never plays faster to catch up: that empties what was kept
                    .setLiveConfiguration(MediaItem.LiveConfiguration.Builder().setMinPlaybackSpeed(1f).setMaxPlaybackSpeed(1f).build())
                    .build(),
            )
            playWhenReady = true
            prepare()
        }
    }

    private fun release() {
        recovering?.cancel()
        player?.release()
        player = null
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    override fun onStop() {
        if (LiveOnTv.watching == url) LiveOnTv.watching = null
        release()
        super.onStop()
    }

    override fun onDestroy() {
        if (isFinishing) {
            CastHub.channelClosed(url)
            LiveOnTv.forgetFailure()
        }
        super.onDestroy()
    }

    private companion object {
        val LiveRed = Color(0xFFD92D3A)
        const val ControlsMs = 3_000L
        const val PauseMs = 15_000L
        const val FarthestMs = 40_000L
        const val StartBufferMs = 4_000
        const val AfterCutBufferMs = 8_000
        const val MaxRecoveries = 5
    }
}
