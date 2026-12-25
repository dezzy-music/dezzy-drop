package com.mochyy.mochymusic.cast

internal data class CastReceiverApp(
    val appId: String,
    val sessionId: String,
    val transportId: String,
    val idleScreen: Boolean,
)

internal enum class CastReconnectAction { RESUME, LAUNCH, LOST }

/** Correlates Cast responses with the current LOAD, independent of the socket. */
internal class CastSessionState {
    private var loadRequestId = 0
    private var mediaSessionId: Int? = null
    private var requestFloor = 0
    private var loadStartedAt: Long? = null
    private var lastActivityAt: Long? = null
    private var confirmed = false
    private var startPositionMs = 0L
    private var currentMaxLoadTimeoutMs = MaxLoadTimeoutMs

    @Synchronized
    fun beginLoad(requestId: Int, nowMs: Long, positionMs: Long, maxLoadTimeoutMs: Long = MaxLoadTimeoutMs) {
        loadRequestId = requestId
        requestFloor = requestId
        mediaSessionId = null
        loadStartedAt = nowMs
        lastActivityAt = null
        startPositionMs = positionMs
        currentMaxLoadTimeoutMs = maxLoadTimeoutMs.coerceAtLeast(BaseLoadTimeoutMs)
        confirmed = false
    }

    @Synchronized
    fun acceptStatus(requestId: Int, sessionId: Int): Boolean {
        if (sessionId <= 0 || (requestId != 0 && requestId < requestFloor)) return false
        val current = mediaSessionId
        if (current != null) return sessionId == current
        if (loadRequestId == 0 || requestId != loadRequestId) return false
        mediaSessionId = sessionId
        return true
    }

    /** the receiver page is gone, and what was on it with it */
    @Synchronized
    fun forget() {
        loadRequestId = 0
        mediaSessionId = null
        loadStartedAt = null
        lastActivityAt = null
        confirmed = false
    }

    @Synchronized
    fun statusSession(): Int? = mediaSessionId

    @Synchronized
    fun acceptFailure(type: String, requestId: Int): Boolean {
        if (requestId == 0 || requestId != loadRequestId) return false
        if (type != "LOAD_FAILED" && type != "INVALID_REQUEST") return false
        loadStartedAt = null
        lastActivityAt = null
        loadRequestId = 0
        mediaSessionId = null
        return true
    }

    @Synchronized
    fun observePosition(playing: Boolean, positionMs: Long, durationMs: Long) {
        val requiredAdvanceMs = if (durationMs > 0L) {
            minOf(3_000L, (durationMs - startPositionMs - 250L).coerceAtLeast(0L))
        } else {
            3_000L
        }
        if (playing && positionMs >= startPositionMs && positionMs - startPositionMs >= requiredAdvanceMs) {
            confirmed = true
            loadStartedAt = null
        }
    }

    @Synchronized
    fun paused() {
        if (mediaSessionId != null) loadStartedAt = null
    }

    @Synchronized
    fun resumed(nowMs: Long, positionMs: Long) {
        if (!confirmed && mediaSessionId != null) {
            loadStartedAt = nowMs
            lastActivityAt = null
            startPositionMs = positionMs
        }
    }

    @Synchronized
    fun restartLoadDeadline(nowMs: Long) {
        if (loadStartedAt != null) {
            loadStartedAt = nowMs
            lastActivityAt = null
        }
    }

    @Synchronized
    fun noteActivity(nowMs: Long) {
        if (loadStartedAt != null && !confirmed) lastActivityAt = nowMs
    }

    @Synchronized
    fun loadExpired(nowMs: Long): Boolean {
        val startedAt = loadStartedAt ?: return false
        val elapsed = nowMs - startedAt
        if (elapsed < BaseLoadTimeoutMs) return false
        val activeAt = lastActivityAt
        if (activeAt != null && (nowMs - activeAt) < ActiveGraceMs && elapsed < currentMaxLoadTimeoutMs) {
            return false
        }
        loadStartedAt = null
        lastActivityAt = null
        loadRequestId = 0
        mediaSessionId = null
        return true
    }

    @Synchronized
    fun isConfirmed(): Boolean = confirmed

    companion object {
        internal const val BaseLoadTimeoutMs = 20_000L
        internal const val ActiveGraceMs = 15_000L
        internal const val MaxLoadTimeoutMs = 60_000L
        internal const val ExtendedMaxLoadTimeoutMs = 180_000L

        fun reconnect(apps: List<CastReceiverApp>, previousSessionId: String?): CastReconnectAction =
            when {
                previousSessionId != null && apps.any {
                    it.sessionId == previousSessionId && it.transportId.isNotBlank()
                } -> CastReconnectAction.RESUME
                apps.all { it.idleScreen } -> CastReconnectAction.LAUNCH
                else -> CastReconnectAction.LOST
            }
    }
}

/**
 * How often the page may be opened again by itself after the tv closed it. Closed several times in a row, someone is closing it on
 * purpose (or turned the tv off): then it stays closed until the person plays something again.
 */
internal class ReopenLimit(private val most: Int = 3, private val withinMs: Long = 90_000L) {
    private val openedAt = ArrayDeque<Long>()

    @Synchronized
    fun tired(nowMs: Long): Boolean {
        while (openedAt.isNotEmpty() && nowMs - openedAt.first() > withinMs) openedAt.removeFirst()
        return openedAt.size >= most
    }

    @Synchronized
    fun opened(nowMs: Long) {
        openedAt.addLast(nowMs)
    }

    @Synchronized
    fun reset() = openedAt.clear()
}

/** Notices a tv that says it plays but stands still: at the very end (it never reports the end) or in the middle. */
internal class StallWatch {
    enum class Action { NONE, ENDED, RELOAD, GIVE_UP }

    private var load = -1L
    private var place = -1L
    private var since = 0L
    private var reloads = 0

    /** [positionMs] as the tv last reported it, not moved on by the phone; [wanted] is false when the person paused it */
    fun look(nowMs: Long, loadId: Long, positionMs: Long, durationMs: Long, playing: Boolean, wanted: Boolean): Action {
        if (loadId != load) {
            load = loadId
            place = -1L
            reloads = 0
        }
        if (place < 0L || kotlin.math.abs(positionMs - place) > 250L) {
            // a reload starts at the same place, so only real progress clears the count
            if (positionMs - place > 10_000L) reloads = 0
            place = positionMs
            since = nowMs
            return Action.NONE
        }
        if (durationMs <= 0L || !wanted) {
            since = nowMs
            return Action.NONE
        }
        val still = nowMs - since
        val left = durationMs - positionMs
        return when {
            left <= if (playing) 5_000L else 1_500L -> if (positionMs > 0L && still >= 12_000L) fire(nowMs, Action.ENDED) else Action.NONE
            !playing -> Action.NONE.also { since = nowMs }
            still < 30_000L -> Action.NONE
            reloads < 2 -> {
                reloads++
                fire(nowMs, Action.RELOAD)
            }
            else -> fire(nowMs, Action.GIVE_UP)
        }
    }

    private fun fire(nowMs: Long, action: Action): Action {
        since = nowMs
        return action
    }
}
