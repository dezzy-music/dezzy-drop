// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.service

import android.app.Notification
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.CommandButton
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaNotification
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.google.common.collect.ImmutableList
import dagger.hilt.android.EntryPointAccessors
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.cast.CastHub
import com.mochyy.mochymusic.utils.AppIcons
import com.mochyy.mochymusic.video.data.localmedia.LocalMediaIds
import com.mochyy.mochymusic.video.data.model.Video
import com.mochyy.mochymusic.video.notification.NotificationHelper
import com.mochyy.mochymusic.video.player.EnhancedPlayerManager
import com.mochyy.mochymusic.video.player.GlobalPlayerState
import com.mochyy.mochymusic.video.player.PopupPlayerWindow
import com.mochyy.mochymusic.video.player.error.PlayerDiagnostics
import com.mochyy.mochymusic.video.utils.FlowCrashHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

@UnstableApi
class VideoPlayerService : MediaSessionService() {
    companion object {
        private const val TAG = "VideoPlayerService"
        const val ACTION_SHOW_POPUP = "com.mochyy.mochymusic.video.action.SHOW_POPUP_PLAYER"
        const val ACTION_HIDE_POPUP = "com.mochyy.mochymusic.video.action.HIDE_POPUP_PLAYER"

        const val EXTRA_VIDEO_ID = "video_id"
        const val EXTRA_VIDEO_TITLE = "video_title"
        const val EXTRA_VIDEO_CHANNEL = "video_channel"
        const val EXTRA_VIDEO_THUMBNAIL = "video_thumbnail"
    }

    private var popupPlayerWindow: PopupPlayerWindow? = null

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private fun serviceSnapshot(): String {
        val player = EnhancedPlayerManager.getInstance().getPlayer()
        val state =
            when (player?.playbackState) {
                Player.STATE_IDLE -> "IDLE"
                Player.STATE_BUFFERING -> "BUFFERING"
                Player.STATE_READY -> "READY"
                Player.STATE_ENDED -> "ENDED"
                null -> "NO_PLAYER"
                else -> "UNKNOWN(${player.playbackState})"
            }
        return "exo=$state pwr=${player?.playWhenReady} playing=${player?.isPlaying} " +
            "pos=${player?.currentPosition}/${player?.duration} " +
            "idx=${player?.currentMediaItemIndex} count=${player?.mediaItemCount} " +
            "ongoing=${runCatching { isPlaybackOngoing() }.getOrDefault(false)}"
    }

    private fun serviceLog(message: String) {
        val full = "$message | ${serviceSnapshot()}"
        Log.w(TAG, full)
        PlayerDiagnostics.logWarning(TAG, full)
    }

    override fun onCreate() {
        super.onCreate()
        val notificationProvider =
            DefaultMediaNotificationProvider
                .Builder(this)
                .setChannelId(NotificationHelper.CHANNEL_PLAYBACK)
                .setChannelName(R.string.vid_notification_channel_video_playback)
                .setNotificationId(NotificationHelper.NOTIFICATION_PLAYBACK)
                .build()
                .apply { setSmallIcon(AppIcons.brandMark(this@VideoPlayerService).resId) }
        setMediaNotificationProvider(DynamicBrandMarkNotificationProvider(this, notificationProvider))
        serviceScope.launch {
            AppIcons.markChangeFlow(this@VideoPlayerService)
                .drop(1)
                .collect {
                    val mark = AppIcons.brandMark(this@VideoPlayerService)
                    notificationProvider.setSmallIcon(mark.resId)
                    EnhancedPlayerManager.getInstance().getVideoMediaSession()?.let { session ->
                        runCatching { onUpdateNotification(session, session.player.playWhenReady) }
                    }
                }
        }
        recordForegroundStartFailures("video-service")

        FlowCrashHandler.recordPhase("video-service", "onCreate")
        serviceLog("onCreate")

        EnhancedPlayerManager.getInstance().initialize(applicationContext)

        serviceScope.launch {
            EnhancedPlayerManager
                .getInstance()
                .playerState
                .map { it.isPlaying }
                .distinctUntilChanged()
                .filter { it }
                .collect { com.mochyy.mochymusic.playback.MusicService.pauseFromVideo() }
        }

        // a video that begins here while a tv is connected goes to the tv, like a song does
        serviceScope.launch {
            combine(
                EnhancedPlayerManager.getInstance().playerState,
                GlobalPlayerState.currentVideo,
                EnhancedPlayerManager.getInstance().withheldForTv,
            ) { state, video, withheld ->
                // also the video the phone never started because the tv takes it
                video?.takeIf { (state.isPlaying || withheld == it.id) && state.currentVideoId == it.id && !it.isLive }
            }.distinctUntilChangedBy { it?.id }
                .filterNotNull()
                .collect(::sendToTv)
        }
        serviceScope.launch {
            GlobalPlayerState.currentVideo
                .filter { it == null }
                .collect { CastHub.videoClosed() }
        }
    }

    private fun sendToTv(video: Video) {
        val player = EnhancedPlayerManager.getInstance()
        val localUri = LocalMediaIds.videoUri(video.id)?.toString()
        CastHub.videoStarted(
            videoId = video.id,
            localUri = localUri,
            audioOrdinal = if (localUri != null) player.selectedLocalAudioOrdinal() else null,
            title = video.title,
            author = video.channelName,
            thumbnailUrl = video.thumbnailUrl.takeIf { it.isNotBlank() },
            durationMs = video.duration * 1000L,
            // until the new video is loaded here the player still stands where the one before was left
            startMs = if (player.playerState.value.isPrepared) player.getCurrentPosition() else 0L,
            onStarted = { Handler(Looper.getMainLooper()).post { player.pauseOnPhone() } },
            onEnded = { player.finishedOnTv(video.id) },
        )
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        val manager = EnhancedPlayerManager.getInstance()
        manager.initialize(applicationContext)
        serviceLog("onGetSession controller=${controllerInfo.packageName}")
        if (controllerInfo.declinesMediaButtonStart(hasMediaItem = manager.getPlayer()?.currentMediaItem != null)) {
            serviceLog("onGetSession declined: media button with nothing to play")
            return null
        }
        return manager.getVideoMediaSession()
    }

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int,
    ): Int {
        val startResult = super.onStartCommand(intent, flags, startId)
        FlowCrashHandler.recordPhase("video-service", "onStartCommand action=${intent?.action}")
        serviceLog("onStartCommand action=${intent?.action}")

        when (intent?.action) {
            ACTION_SHOW_POPUP -> showPopupPlayer()
            ACTION_HIDE_POPUP -> popupPlayerWindow?.dismiss()
        }

        return startResult
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val root = rootIntent?.component?.className
        if (isSideTaskRemoval(root)) {
            serviceLog("onTaskRemoved ignored, side task $root")
            return
        }
        serviceLog("onTaskRemoved root=$root pip=${GlobalPlayerState.isInPipMode.value}")
        if (GlobalPlayerState.isInPipMode.value) {
            GlobalPlayerState.requestDismiss()
            EnhancedPlayerManager.getInstance().stop()
            stopSelf()
            return
        }

        val keepPlayingAfterSwipe =
            EntryPointAccessors
                .fromApplication(applicationContext, PlaybackServiceEntryPoint::class.java)
                .lifecyclePlaybackPreferences()
                .settings.keepPlayingAfterSwipe
        val player = EnhancedPlayerManager.getInstance().getPlayer()
        if (player?.keepsPlayingOnTaskRemoved(keepPlayingAfterSwipe, isPlaybackOngoing()) == true) return

        EnhancedPlayerManager.getInstance().stop()
        // Unlike a bare stopSelf(), this clears Media3's user-engaged state, so the pause cannot put
        // the stopped service back into the foreground (#1025).
        pauseAllPlayersAndStopSelf()
    }

    override fun onDestroy() {
        serviceLog("onDestroy")
        popupPlayerWindow?.dismiss()
        popupPlayerWindow = null
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun showPopupPlayer() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M || !android.provider.Settings.canDrawOverlays(this)) return
        val player = EnhancedPlayerManager.getInstance().getPlayer() ?: return
        if (popupPlayerWindow == null) {
            popupPlayerWindow =
                PopupPlayerWindow(this) {
                    popupPlayerWindow?.dismiss()
                    EnhancedPlayerManager.getInstance().stop()
                    stopSelf()
                }
        }
        popupPlayerWindow?.show(player)
    }

    private class DynamicBrandMarkNotificationProvider(
        private val context: Context,
        private val delegate: DefaultMediaNotificationProvider,
    ) : MediaNotification.Provider by delegate {
        override fun createNotification(
            mediaSession: MediaSession,
            customLayout: ImmutableList<CommandButton>,
            actionFactory: MediaNotification.ActionFactory,
            onNotificationChangedCallback: MediaNotification.Provider.Callback,
        ): MediaNotification {
            val mediaNotification = delegate.createNotification(
                mediaSession,
                customLayout,
                actionFactory,
                onNotificationChangedCallback,
            )
            val mark = AppIcons.brandMark(context)
            val customBmp = mark.bitmap ?: return mediaNotification
            val updated = Notification.Builder.recoverBuilder(context, mediaNotification.notification)
                .setSmallIcon(android.graphics.drawable.Icon.createWithBitmap(customBmp))
                .build()
            if (Build.VERSION.SDK_INT >= 33) {
                mediaNotification.notification.extras.getParcelable(
                    Notification.EXTRA_MEDIA_SESSION,
                    android.media.session.MediaSession.Token::class.java,
                )?.let {
                    updated.extras.putParcelable(Notification.EXTRA_MEDIA_SESSION, it)
                }
            } else {
                @Suppress("DEPRECATION")
                mediaNotification.notification.extras.getParcelable<android.media.session.MediaSession.Token>(
                    Notification.EXTRA_MEDIA_SESSION,
                )?.let {
                    updated.extras.putParcelable(Notification.EXTRA_MEDIA_SESSION, it)
                }
            }
            return MediaNotification(mediaNotification.notificationId, updated)
        }
    }
}
