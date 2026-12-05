// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.player

import androidx.media3.common.C

internal fun isEndBoundarySeek(requestedPositionMs: Long, durationMs: Long): Boolean =
    durationMs > 0L &&
        durationMs != C.TIME_UNSET &&
        requestedPositionMs >= durationMs
