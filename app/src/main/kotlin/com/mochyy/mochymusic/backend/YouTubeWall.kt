// YouTubeWall.kt

package com.mochyy.mochymusic.backend

import kotlinx.coroutines.delay
import java.io.IOException
import kotlin.random.Random

/** YouTube asked every route for a bot check. [waited] is true once the song already waited for the wall to lift and it never did. */
class YouTubeWallException(cause: Throwable? = null, val waited: Boolean = false) :
    IOException("Sign in to confirm you're not a bot", cause)

/**
 * How long YouTube is left alone after it turned every route down. The wall is on the network and lifts by itself in a while,
 * and asking for more songs meanwhile keeps it up, so nothing is asked until the pause ends. Each wall in a row pauses longer.
 */
internal class YouTubeWall(private val clock: () -> Long = System::currentTimeMillis) {
    private var strikes = 0
    private var pauseMs = 0L
    private var until = 0L

    /** What is left of the pause, 0 when YouTube can be asked. */
    @Synchronized
    fun leftMs(): Long = (until - clock()).coerceIn(0L, pauseMs)

    @Synchronized
    fun walled() {
        val now = clock()
        // songs asked at the same time are turned down together, which is one wall and not several
        if (now < until) return
        if (now - until > ForgetMs) strikes = 0
        pauseMs = PausesMs[strikes.coerceAtMost(PausesMs.lastIndex)]
        until = now + pauseMs
        strikes++
    }

    /** A song came through, or the phone changed networks. */
    @Synchronized
    fun lifted() {
        strikes = 0
        until = 0L
    }

    /**
     * Asks with [ask] and, while the wall is up, waits it out and asks again for the same song.
     * [mayWait] gets the waits done so far and the milliseconds left, and ends it with false; [networkChanged] cuts a wait short.
     */
    suspend fun <T> waitOut(
        mayWait: suspend (waits: Int, leftMs: Long) -> Boolean,
        networkChanged: () -> Boolean = { false },
        ask: suspend () -> Result<T>,
    ): Result<T> {
        var waits = 0
        while (true) {
            val answer = ask()
            val wall = answer.exceptionOrNull() as? YouTubeWallException ?: return answer
            if (!mayWait(waits, leftMs())) return if (waits == 0) answer else Result.failure(YouTubeWallException(wall.cause, waited = true))
            waits++
            while (leftMs() > 0L) {
                if (networkChanged()) {
                    lifted()
                    break
                }
                delay(leftMs().coerceIn(1L, CheckEveryMs))
            }
            // the songs that were waiting don't all ask in the same instant
            delay(Random.nextLong(SpreadMs))
        }
    }

    companion object {
        val PausesMs = longArrayOf(30_000L, 45_000L, 60_000L, 90_000L, 120_000L)
        private const val ForgetMs = 10 * 60 * 1000L
        private const val CheckEveryMs = 1000L
        private const val SpreadMs = 2000L
    }
}
