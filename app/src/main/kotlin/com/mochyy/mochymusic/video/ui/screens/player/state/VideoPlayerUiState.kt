// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.ui.screens.player.state

import com.mochyy.mochymusic.video.data.local.VideoQuality
import com.mochyy.mochymusic.video.data.model.LiveChatMessage
import com.mochyy.mochymusic.video.data.model.RelatedCollection
import com.mochyy.mochymusic.video.data.model.SponsorBlockSegment
import com.mochyy.mochymusic.video.data.model.Video
import com.mochyy.mochymusic.video.innertube.models.response.PaidPromotionLabel
import com.mochyy.mochymusic.video.innertube.models.response.PlayerResponse
import com.mochyy.mochymusic.video.innertube.models.response.VideoChapter
import com.mochyy.mochymusic.video.innertube.models.response.VideoHeatmap
import com.mochyy.mochymusic.video.innertube.pages.WatchPageHeader
import com.mochyy.mochymusic.video.player.stream.StoryboardLevel
import com.mochyy.mochymusic.video.player.stream.model.AudioStream
import com.mochyy.mochymusic.video.player.stream.model.VideoStream

data class VideoPlayerUiState(
    val cachedVideo: Video? = null,
    val relatedVideos: List<Video> = emptyList(),
    /** YouTube's next pick when it heads [relatedVideos], for the lane to label it. */
    val upNextVideoId: String? = null,
    /** The next related page; null once the lane has reached its end. */
    val relatedContinuation: String? = null,
    val relatedAppend: RelatedAppend = RelatedAppend.IDLE,
    /** Playlists, Mixes and Shorts shelves placed among [relatedVideos]; autoplay never reads them. */
    val relatedCollections: List<RelatedCollection> = emptyList(),
    val videoStream: VideoStream? = null,
    val audioStream: AudioStream? = null,
    val availableQualities: List<VideoQuality> = emptyList(),
    val selectedQuality: VideoQuality = VideoQuality.AUTO,
    val isLoading: Boolean = false,
    val error: String? = null,
    /** Optional secondary hint shown below the primary error in the player's error panel. */
    val errorHint: String? = null,
    /** The error is a bot wall, which a fresh YouTube session may get past. */
    val errorOffersSessionReset: Boolean = false,
    /** YouTube asked to sign in or the saved session expired. */
    val errorOffersSignIn: Boolean = false,
    val savedPosition: Long? = null,
    val isAdaptiveMode: Boolean = false,
    val isSubscribed: Boolean = false,
    val isNotificationsEnabled: Boolean = false,
    val likeState: String? = null,
    val channelSubscriberCount: Long? = null,
    val streamClient: String? = null,
    val paidPromotion: PaidPromotionLabel? = null,
    val channelAvatarUrl: String? = null,
    val chapters: List<VideoChapter> = emptyList(),
    val storyboard: List<StoryboardLevel> = emptyList(),
    /** A livestream that has ended: its date reads "Streamed …" rather than a plain date. */
    val isArchivedLivestream: Boolean = false,
    /** False when the creator hides the video's likes, so no like or dislike count is shown. */
    val ratingsAllowed: Boolean = true,
    val heatmap: VideoHeatmap? = null,
    val autoplayEnabled: Boolean = true,
    val streamSizes: Map<String, Long> = emptyMap(),
    val localFilePath: String? = null,
    val localFileVideoId: String? = null,
    val dislikeCount: Long? = null,
    val queueTitle: String? = null,
    val hlsUrl: String? = null,
    val shouldDismissPlayer: Boolean = false,
    val isBackgroundPlaybackMode: Boolean = false,
    val isRestoredSession: Boolean = false,
    val resumedInMiniPlayer: Boolean = false,
    val isUpcoming: Boolean = false,
    val upcomingReleaseTimeMs: Long? = null,
    val isUpcomingReminderSet: Boolean = false,
    /** SponsorBlock segments loaded from local DB for offline playback. Null when streaming online. */
    val offlineSponsorBlockSegments: List<SponsorBlockSegment>? = null,
    val innerTubeVideoFormats: List<PlayerResponse.StreamingData.Format> = emptyList(),
    val innerTubeAudioFormats: List<PlayerResponse.StreamingData.Format> = emptyList(),
    /** The 30 fps limit left some of this video's qualities out, which the quality menu says. */
    val highFrameRateHidden: Boolean = false,
    val isLive: Boolean = false,
    val isLiveChatAvailable: Boolean = false,
    val liveChatMessages: List<LiveChatMessage> = emptyList(),
    val isLiveChatLoading: Boolean = false,
    val watchHeader: WatchPageHeader? = null,
) {
    /**
     * The state to show while [video] is being armed: its metadata, and every field that describes
     * the video that was playing before it cleared. Sheet flags, queue title and the live-chat
     * transcript are left alone — a caller that owns one of those re-applies it with `copy`.
     *
     * The subscription and like state survive a reload of the same channel or video: their collector
     * only emits on a change, so a value cleared here under a pair it is already watching never came
     * back (#1160).
     */
    fun resetForVideo(video: Video): VideoPlayerUiState =
        copy(
            cachedVideo = video,
            isRestoredSession = false,
            isLoading = true,
            error = null,
            errorHint = null,
            errorOffersSessionReset = false,
            errorOffersSignIn = false,
            videoStream = null,
            audioStream = null,
            streamSizes = emptyMap(),
            savedPosition = null,
            relatedVideos = emptyList(),
            upNextVideoId = null,
            relatedContinuation = null,
            relatedAppend = RelatedAppend.IDLE,
            relatedCollections = emptyList(),
            isSubscribed = isSubscribed && video.channelId.isNotBlank() && video.channelId == cachedVideo?.channelId,
            likeState = likeState.takeIf { video.id == cachedVideo?.id },
            hlsUrl = null,
            localFilePath = null,
            localFileVideoId = null,
            isUpcoming = false,
            upcomingReleaseTimeMs = null,
            // A video without these sends nothing, so they are cleared here or stay from the last one (#1111).
            chapters = emptyList(),
            heatmap = null,
            storyboard = emptyList(),
            ratingsAllowed = true,
            watchHeader = null,
        )
}

/** Where the next related page stands: a failure waits for a retry rather than asking again by itself. */
enum class RelatedAppend { IDLE, LOADING, FAILED }
