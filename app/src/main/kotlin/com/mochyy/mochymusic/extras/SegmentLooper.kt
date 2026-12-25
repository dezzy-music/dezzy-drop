package com.mochyy.mochymusic.extras

/** a stretch of one song, in milliseconds */
data class Segment(val startMs: Long, val endMs: Long) {
    val lengthMs: Long get() = endMs - startMs
}

/** what the player should do right now */
sealed interface LoopMove {
    /** keep playing */
    data object Stay : LoopMove

    /** seek to [toMs]; [smooth] asks for a tiny volume dip around the seek so the join isn't heard */
    data class Jump(val toMs: Long, val smooth: Boolean) : LoopMove

    /** the engine has nothing left to do: the song plays on from where it is */
    data object Done : LoopMove
}

/**
 * The one engine behind Endless song, Radio edit and Practice.
 * It plays the pieces of [plan] in the order given (not sorted: a join preview plays the end before the start). With [loop] the last piece jumps back to the first one
 * (Endless song, Practice); without it the pieces just follow each other (Radio edit) and the
 * engine is done when the last one ends.
 * No Android in here: it is fed the player position and answers with a move, so it can be tested.
 */
class SegmentLooper(
    plan: List<Segment>,
    private val loop: Boolean,
    /** after this many laps it lets the song go on; null means never */
    private val stopAfterLaps: Int? = null,
    /** how early the jump is asked for, to cover the player's seek delay */
    private val leadMs: Long = 40L,
) {
    private val pieces: List<Segment> = plan.filter { it.lengthMs >= MinPieceMs }
    private var index = 0
    private var finishRequested = false

    /** laps finished so far */
    var lapsDone: Int = 0
        private set

    var isDone: Boolean = pieces.isEmpty()
        private set

    /** the lap being played now, starting at 1 */
    val lap: Int get() = lapsDone + 1

    val firstStartMs: Long get() = pieces.firstOrNull()?.startMs ?: 0L

    /** the piece being played, or null when there are none */
    val current: Segment? get() = pieces.getOrNull(index)

    /** leave when the current lap ends instead of jumping back */
    fun requestFinish() {
        finishRequested = true
    }

    fun onPosition(positionMs: Long): LoopMove {
        if (isDone) return LoopMove.Done
        val piece = pieces[index]
        // the listener skipped far past the piece on their own: not ours to fight
        if (positionMs > piece.endMs + OverrunMs) {
            isDone = true
            return LoopMove.Done
        }
        if (positionMs < piece.endMs - leadMs) return LoopMove.Stay
        if (index < pieces.lastIndex) {
            index++
            val next = pieces[index]
            // pieces that touch need no jump at all
            return if (next.startMs == piece.endMs) LoopMove.Stay else LoopMove.Jump(next.startMs, smooth = true)
        }
        if (!loop) {
            isDone = true
            return LoopMove.Done
        }
        lapsDone++
        if (finishRequested || (stopAfterLaps != null && lapsDone >= stopAfterLaps)) {
            isDone = true
            return LoopMove.Done
        }
        index = 0
        return LoopMove.Jump(pieces[0].startMs, smooth = true)
    }

    companion object {
        const val MinPieceMs = 500L
        const val OverrunMs = 3_000L
    }
}
