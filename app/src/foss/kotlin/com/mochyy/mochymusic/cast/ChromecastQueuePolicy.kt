// ChromecastQueuePolicy.kt

package com.mochyy.mochymusic.cast

/**
 * Pure decision logic for Chromecast gapless queueing (`QUEUE_INSERT` / `QUEUE_REMOVE`).
 * Keeps all rules (eligibility, skip, queue edit, repeat-one, silent advance, fallback)
 * in one JVM-testable class without Android dependencies.
 */
object ChromecastQueuePolicy {
    const val PRELOAD_WINDOW_MS = 20_000L
    const val PRELOAD_TIME_SEC = 20.0
    const val REPEAT_MODE_ONE = 1

    enum class SourceKind {
        SONG,
        CACHED_SONG,
        LOCAL_FILE,
        RADIO,
        PODCAST,
        AUDIOBOOK,
    }

    data class State(
        val currentItemId: Int = -1,
        val currentMediaId: String? = null,
        val queuedItemId: Int = -1,
        val queuedMediaId: String? = null,
        val queueInsertPending: Boolean = false,
        val failedMediaId: String? = null,
    ) {
        val hasQueuedOrPending: Boolean get() = queuedMediaId != null || queueInsertPending
    }

    sealed class QueueAction {
        data object None : QueueAction()
        data class CancelQueued(val itemId: Int, val mediaId: String?) : QueueAction()
        data class AdvancePhoneSilently(val itemId: Int, val mediaId: String) : QueueAction()
        data object FallbackLoad : QueueAction()
    }

    /** Whether we should prepare and `QUEUE_INSERT` the next track onto Chromecast now. */
    fun canQueueNext(
        isChromecast: Boolean,
        newEngineEnabled: Boolean,
        hasExternal: Boolean,
        tvStyleIsVideo: Boolean,
        currentSource: SourceKind?,
        nextSource: SourceKind?,
        repeatMode: Int,
        durationMs: Long,
        positionMs: Long,
        nextMediaId: String?,
        state: State,
    ): Boolean {
        if (!isChromecast || !newEngineEnabled) return false
        if (hasExternal || tvStyleIsVideo) return false
        if (repeatMode == REPEAT_MODE_ONE) return false
        if (nextMediaId.isNullOrBlank()) return false
        if (currentSource != SourceKind.SONG && currentSource != SourceKind.CACHED_SONG) return false
        if (nextSource != SourceKind.SONG) return false
        if (durationMs <= 0L) return false
        val remainingMs = durationMs - positionMs
        if (remainingMs !in 1L..PRELOAD_WINDOW_MS) return false
        if (state.queuedMediaId == nextMediaId && (state.queuedItemId >= 0 || state.queueInsertPending)) return false
        if (state.failedMediaId == nextMediaId) return false
        return true
    }

    /** Records that a `QUEUE_INSERT` request was sent for [mediaId]. */
    fun markQueueInsertSent(state: State, mediaId: String): State =
        state.copy(
            queuedItemId = -1,
            queuedMediaId = mediaId,
            queueInsertPending = true,
            failedMediaId = null,
        )

    /** Records a `QUEUE_INSERT` failure so the fallback `LOAD` path is used on song end. */
    fun markQueueInsertFailed(state: State, mediaId: String?): State {
        if (mediaId != null && state.queuedMediaId != null && state.queuedMediaId != mediaId) {
            return state
        }
        return state.copy(
            queuedItemId = -1,
            queuedMediaId = null,
            queueInsertPending = false,
            failedMediaId = mediaId ?: state.queuedMediaId,
        )
    }

    /** Called when a user skips or a fresh `LOAD` replaces the entire TV queue. */
    fun onFreshLoad(state: State, mediaId: String?): State =
        State(
            currentItemId = -1,
            currentMediaId = mediaId,
            queuedItemId = -1,
            queuedMediaId = null,
            queueInsertPending = false,
            failedMediaId = if (state.failedMediaId == mediaId) null else state.failedMediaId,
        )

    /** Called when the phone queue, repeat mode, shuffle mode, or TV style changes while casting. */
    fun onQueueOrModeChanged(
        state: State,
        nextMediaId: String?,
        repeatMode: Int,
        tvStyleIsVideo: Boolean,
    ): Pair<State, QueueAction> {
        if (!state.hasQueuedOrPending) return state to QueueAction.None
        val stillValid = repeatMode != REPEAT_MODE_ONE &&
            !tvStyleIsVideo &&
            !nextMediaId.isNullOrBlank() &&
            nextMediaId == state.queuedMediaId
        if (stillValid) return state to QueueAction.None
        val cleared = state.copy(
            queuedItemId = -1,
            queuedMediaId = null,
            queueInsertPending = false,
        )
        return cleared to QueueAction.CancelQueued(state.queuedItemId, state.queuedMediaId)
    }

    /**
     * Reconciles a Chromecast `MEDIA_STATUS` queue snapshot against [state].
     * Returns [QueueAction.AdvancePhoneSilently] when the TV moved onto the item we queued,
     * so the phone moves its own queue without sending another `LOAD`.
     */
    fun onMediaStatus(
        state: State,
        tvCurrentItemId: Int,
        tvCurrentMediaId: String?,
        queueItems: List<Pair<Int, String?>>,
    ): Pair<State, QueueAction> {
        var nextState = state

        // Record receiver-assigned itemId for our queued track as soon as it shows up in items.
        val queuedId = nextState.queuedMediaId
        if (queuedId != null && nextState.queuedItemId < 0) {
            val match = queueItems.firstOrNull { (id, mId) ->
                id >= 0 && mId == queuedId && id != tvCurrentItemId
            }
            if (match != null) {
                nextState = nextState.copy(queuedItemId = match.first, queueInsertPending = false)
            }
        }

        val itemIdChanged = tvCurrentItemId >= 0 && tvCurrentItemId != nextState.currentItemId
        val movedToQueuedById = nextState.queuedItemId >= 0 &&
            tvCurrentItemId == nextState.queuedItemId &&
            itemIdChanged
        val movedToQueuedByMedia = nextState.queuedMediaId != null &&
            tvCurrentMediaId == nextState.queuedMediaId &&
            (itemIdChanged || tvCurrentItemId < 0) &&
            nextState.currentMediaId != nextState.queuedMediaId

        if (movedToQueuedById || movedToQueuedByMedia) {
            val advancedMediaId = nextState.queuedMediaId ?: tvCurrentMediaId ?: return nextState to QueueAction.None
            val updated = State(
                currentItemId = tvCurrentItemId,
                currentMediaId = advancedMediaId,
                queuedItemId = -1,
                queuedMediaId = null,
                queueInsertPending = false,
                failedMediaId = null,
            )
            return updated to QueueAction.AdvancePhoneSilently(tvCurrentItemId, advancedMediaId)
        }

        if (tvCurrentItemId >= 0 && nextState.currentItemId != tvCurrentItemId) {
            nextState = nextState.copy(currentItemId = tvCurrentItemId)
        }
        return nextState to QueueAction.None
    }

    /** Called when the current item reports finished without advancing to a queued item. */
    fun onTrackFinished(state: State): Pair<State, QueueAction> {
        val cleared = state.copy(
            queuedItemId = -1,
            queuedMediaId = null,
            queueInsertPending = false,
        )
        return cleared to QueueAction.FallbackLoad
    }
}
