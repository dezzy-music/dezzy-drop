// CallPip.kt: the two facts MainActivity needs for picture-in-picture during a video call:
// whether leaving the app should shrink it into a floating window, and whether it is in that window now.

package com.mochyy.mochymusic.calls

import kotlinx.coroutines.flow.MutableStateFlow

object CallPip {
    /** True while the video call screen is on screen with video on (set by that screen). */
    @Volatile var ready: Boolean = false

    /** True while the app is in the floating window (set by MainActivity). */
    val inPip = MutableStateFlow(false)
}
