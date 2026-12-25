// VideoOnTv.kt

package com.mochyy.mochymusic.cast

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The video of the Videos section that is on the tv right now, if any. While there is one, the phone's player stays still and its buttons
 * and seek bar drive the tv instead: without this it looked paused by itself, and playing it again started a second copy on the phone.
 */
object VideoOnTv {
    interface Remote {
        fun play()

        fun pause()

        fun seekTo(positionMs: Long)
    }

    class State(val videoId: String, val playing: Boolean, val positionMs: Long, val durationMs: Long, internal val remote: Remote)

    /** where the tv was when it let go of [videoId], so the phone stands at the same moment */
    class Left(val videoId: String, val positionMs: Long)

    private val _state = MutableStateFlow<State?>(null)
    val state: StateFlow<State?> = _state.asStateFlow()

    @Volatile var left: Left? = null
        private set

    fun of(videoId: String?): State? = _state.value?.takeIf { it.videoId == videoId }

    @Synchronized
    fun update(videoId: String, playing: Boolean, positionMs: Long, durationMs: Long, remote: Remote) {
        _state.value = State(videoId, playing, positionMs, durationMs, remote)
    }

    /** [remote]'s video left the tv; does nothing when another one is already there. [positionMs] is null when it played to its end. */
    @Synchronized
    fun end(remote: Remote, positionMs: Long?) {
        val now = _state.value ?: return
        if (now.remote !== remote) return
        left = positionMs?.let { Left(now.videoId, it) }
        _state.value = null
    }

    fun play(videoId: String?): Boolean = drive(videoId) { it.play() }

    fun pause(videoId: String?): Boolean = drive(videoId) { it.pause() }

    fun seekTo(videoId: String?, positionMs: Long): Boolean = drive(videoId) { it.seekTo(positionMs) }

    private inline fun drive(videoId: String?, action: (Remote) -> Unit): Boolean {
        val now = of(videoId) ?: return false
        action(now.remote)
        return true
    }
}
