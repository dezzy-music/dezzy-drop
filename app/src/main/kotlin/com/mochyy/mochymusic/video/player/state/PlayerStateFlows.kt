// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.player.state

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

internal fun Flow<EnhancedPlayerState>.queuePresence(): Flow<Boolean> =
    map { state -> state.queueTitle != null }
        .distinctUntilChanged()
