// ExternalCast.kt

package com.mochyy.mochymusic.cast

/**
 * Something for the tv that doesn't come from the phone's music queue (a film, a video). The orchestrator implements it and hands it to
 * CastConnectionHandler.loadExternal; the handler then drives the tv with what [plan] returns and reports back through the other calls.
 * Every call may come from any thread.
 */
interface ExternalCast {
    val id: String

    /** What the tv's cards show the instant this is asked for, before [plan] ends (it can take seconds); null keeps what was there. */
    val initialNow: CastNow? get() = null

    /** What to load on [tv]; null when it can't be had (the handler then tells the person and lets go). [loadId] marks this load. */
    suspend fun plan(tv: RemoteRenderer, proxy: CastMediaProxy, loadId: Long): ExternalPlan?

    /** Where the tv is, about twice a second. */
    fun onPosition(positionMs: Long, durationMs: Long, playing: Boolean)

    /** The tv played it to its end. */
    fun onFinished()

    /** The tv turned it down. true = already dealt with (another source: it will ask loadExternal again). */
    fun onFailed(positionMs: Long): Boolean

    /** The tv let go of it (disconnected, or [replaced] by a song from the queue). */
    fun onStopped(positionMs: Long, durationMs: Long, wasPlaying: Boolean, replaced: Boolean)

    fun onNext()

    fun onPrevious()
}

/** What a load of external content puts on the tv. [tvMessages] go to Dezzy's page just before the load: key to json. */
class ExternalPlan(
    val served: CastMediaProxy.ServedTrack,
    val media: RemoteMedia,
    val startMs: Long,
    val now: CastNow,
    val tvMessages: List<Pair<String, String>> = emptyList(),
)

/** The tv page's own "cancion" message for a film or video (name, author, cover and length, no lyrics), so the card never keeps the last song's name. */
internal fun externalTitleMessage(id: String, kind: String, title: String, author: String, coverUrl: String?, durationMs: Long): Pair<String, String> =
    "cancion" to TvLyrics.songMessage(
        TvLyrics.Song(
            id = id,
            title = title,
            artist = author,
            durationMs = durationMs,
            coverUrl = coverUrl?.takeIf { it.startsWith("http", ignoreCase = true) },
            kind = kind,
        ),
    )
