// CastRoute.kt

package com.mochyy.mochymusic.cast

/** One answer the phone's bridge gives the tv for something made on the fly. */
class RouteReply(val mimeType: String, val bytes: ByteArray)

/**
 * Something the bridge serves that isn't one file: a live radio's pieces, a film repackaged piece by piece.
 * The bridge gives it its own folder, `/media/<token>/<path>`, so a playlist can point at its pieces by name alone ("seg12.ts").
 */
interface CastRoute {
    /** The answer for [path] (what follows the token), or null for "not found". Called off the main thread; may wait for the piece. */
    suspend fun reply(path: String): RouteReply?

    /** The tv is done with it: stop reading the source and drop what was kept. Called once, from any thread. */
    fun close()
}
