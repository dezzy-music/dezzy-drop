package com.mochyy.mochymusic.extras

import com.mochyy.mochymusic.models.MediaMetadata
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * While a blind tasting runs, the player shows a neutral title and no cover instead of the song:
 * the mini player and the player sheet read their metadata through [apply]. The notification and the lock screen
 * get the same by playing the tasting songs with a neutral media item (see the tasting screen).
 */
object BlindMask {
    private val _label = MutableStateFlow<String?>(null)

    /** the neutral title while a tasting is on, null when it is off */
    val label: StateFlow<String?> = _label.asStateFlow()

    fun on(neutralTitle: String) {
        _label.value = neutralTitle
    }

    fun off() {
        _label.value = null
    }

    fun apply(metadata: MediaMetadata): MediaMetadata {
        val title = _label.value ?: return metadata
        return metadata.copy(title = title, artists = emptyList(), thumbnailUrl = null, album = null)
    }
}
