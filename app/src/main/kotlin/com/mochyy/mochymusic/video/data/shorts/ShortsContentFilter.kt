// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.data.shorts

import com.mochyy.mochymusic.video.data.local.PlayerPreferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ShortsContentFilter(
    val enabled: Flow<Boolean>,
    /** The search Shorts chip stays while [enabled] is off. */
    val keptInSearch: Flow<Boolean> = flowOf(false),
) {
    @Inject
    constructor(preferences: PlayerPreferences) : this(
        preferences.shortsContentEnabled.distinctUntilChanged(),
        preferences.searchShortsWhenHidden.distinctUntilChanged(),
    )

    suspend fun isEnabled(): Boolean = enabled.first()
}
