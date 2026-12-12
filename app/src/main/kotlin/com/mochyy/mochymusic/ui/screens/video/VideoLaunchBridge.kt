package com.mochyy.mochymusic.ui.screens.video

import com.mochyy.mochymusic.video.data.model.Video

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class PendingVideoLaunch(
    val videoId: String,
    val startPositionMs: Long? = null,
)

/**
 * Carries a video playback request from Music (e.g., "Watch in Videos") into the Videos tab.
 */
object VideoLaunchBridge {
    private val _pending = MutableStateFlow<PendingVideoLaunch?>(null)
    val pending: StateFlow<PendingVideoLaunch?> = _pending.asStateFlow()

    private val _pendingChannel = MutableStateFlow<String?>(null)
    val pendingChannel: StateFlow<String?> = _pendingChannel.asStateFlow()

    private val _pendingSearch = MutableStateFlow<String?>(null)
    val pendingSearch: StateFlow<String?> = _pendingSearch.asStateFlow()

    fun requestPlay(
        videoId: String,
        startPositionMs: Long? = null,
    ) {
        _pending.value = PendingVideoLaunch(videoId = videoId, startPositionMs = startPositionMs)
    }

    private val _pendingLocalVideo = MutableStateFlow<Video?>(null)
    val pendingLocalVideo = _pendingLocalVideo.asStateFlow()
    private val _pendingLocalLibrary = MutableStateFlow(false)
    val pendingLocalLibrary = _pendingLocalLibrary.asStateFlow()

    fun requestLocalVideo(video: Video) { _pendingLocalVideo.value = video }
    fun consumeLocalVideo() { _pendingLocalVideo.value = null }
    fun requestLocalLibrary() { _pendingLocalLibrary.value = true }
    fun consumeLocalLibrary() { _pendingLocalLibrary.value = false }

    private val _pendingRoute = MutableStateFlow<String?>(null)
    val pendingRoute = _pendingRoute.asStateFlow()
    fun requestRoute(route: String) { _pendingRoute.value = route }
    fun consumeRoute() { _pendingRoute.value = null }

    fun consume() {
        _pending.value = null
    }

    fun requestChannel(channelIdOrHandle: String) {
        _pendingChannel.value = channelIdOrHandle
    }

    fun consumeChannel() {
        _pendingChannel.value = null
    }

    fun requestSearch(query: String) {
        _pendingSearch.value = query
    }

    fun consumeSearch() {
        _pendingSearch.value = null
    }
}
