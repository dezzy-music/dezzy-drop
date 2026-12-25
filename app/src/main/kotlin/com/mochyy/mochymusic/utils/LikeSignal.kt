package com.mochyy.mochymusic.utils

import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/**
 * Says "something was just liked", from wherever it was liked. The window on screen listens to it and shows
 * the like animation when the button that was tapped didn't show one itself, so no like is ever left without it.
 */
object LikeSignal {
    private val _likes = MutableSharedFlow<Unit>(extraBufferCapacity = 8, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    val likes: SharedFlow<Unit> = _likes.asSharedFlow()

    fun liked() {
        _likes.tryEmit(Unit)
    }
}
