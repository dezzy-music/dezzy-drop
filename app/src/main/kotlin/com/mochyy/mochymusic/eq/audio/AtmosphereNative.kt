package com.mochyy.mochymusic.eq.audio

import com.mochyy.mochymusic.eq.stage.StageNative

internal object AtmosphereNative {
    val loaded get() = StageNative.loaded
    external fun create(rate: Int, channels: Int): Long
    external fun process(handle: Long, pcm: ShortArray, frames: Int, target: Float): Boolean
    external fun destroy(handle: Long)
}
