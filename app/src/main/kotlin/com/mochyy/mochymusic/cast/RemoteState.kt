// RemoteState.kt

package com.mochyy.mochymusic.cast

/** what a receiver is doing, as far as mochy can tell */
data class RemoteState(
    val playing: Boolean = false,
    val buffering: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    /** the song it was given has played to its end */
    val finished: Boolean = false,
    val volume: Float = 1f,
    /** the connection dropped or the receiver was taken over by something else */
    val lost: Boolean = false,
    val reconnecting: Boolean = false,
    val loadId: Long = 0L,
    val confirmed: Boolean = false,
    /** the receiver turned the song down (a format it can't play, a link it couldn't open) */
    val failed: Boolean = false,
    /** the receiver is Dezzy's own page and answered the hello: it can draw the song's screens */
    val tvScreens: Boolean = false,
    /** receiver-assigned id of the active queue item on Chromecast (-1 when unknown or unsupported) */
    val currentItemId: Int = -1,
)
