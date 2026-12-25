// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.player.stream

import android.os.SystemClock
import com.mochyy.mochymusic.video.data.localmedia.LocalMediaIds
import com.mochyy.mochymusic.video.utils.potoken.WebPoTokenSession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/**
 * Starts stream extraction the moment a video is tapped, ahead of the player screen composing and
 * the ViewModel running its load.
 *
 * This buys latency without buying network: a load that arrives while the extraction runs joins it
 * through [InFlightRequestCoalescer], and one that arrives after it finished takes its result
 * through [take] instead of running the client ladder again. Navigation, composition and the
 * player screen's own setup overlap with the extraction rather than following it.
 */
object PlaybackPrefetcher {
    private val tap =
        TapPrefetch(
            scope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
            extract = { videoId -> InnerTubeVideoStreamExtractor.extractForPage(videoId) },
            identity = InnerTubeVideoStreamExtractor::combinedIdentityGeneration,
            nowMs = { runCatching { SystemClock.elapsedRealtime() }.getOrElse { System.nanoTime() / 1_000_000L } },
        )

    /**
     * Warms extraction for [videoId]. Safe to call from the main thread; returns immediately.
     *
     * Local media plays from a `content://` URI and never touches extraction, so those ids are
     * ignored rather than sent through a client ladder that would certainly fail.
     */
    fun prefetch(videoId: String) {
        if (videoId.isBlank() || LocalMediaIds.isLocal(videoId)) return
        tap.prefetch(videoId)
    }

    /** The tap's finished extraction of [videoId] for the load that follows it, once. */
    internal fun take(videoId: String): InnerTubeVideoStreamExtractor.VideoExtractionResult? = tap.take(videoId)
}
