// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.player

internal enum class ServicePlaybackCommitDecision {
    COMMIT,
    SKIP_ALREADY_PREPARED,
    SKIP_STALE_REQUEST,
}

internal object ServicePlaybackLoadPolicy {
    fun decide(
        requestedVideoId: String,
        playerVideoId: String?,
        globalVideoId: String?,
        isPreparedForRequestedVideo: Boolean,
    ): ServicePlaybackCommitDecision = when {
        playerVideoId != requestedVideoId || globalVideoId != requestedVideoId ->
            ServicePlaybackCommitDecision.SKIP_STALE_REQUEST
        isPreparedForRequestedVideo ->
            ServicePlaybackCommitDecision.SKIP_ALREADY_PREPARED
        else -> ServicePlaybackCommitDecision.COMMIT
    }
}
