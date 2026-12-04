// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.data.profile

/** A part of a profile a sync merge writes outside the profile database, which a failed merge restores. */
enum class RollbackPart {
    LIKES,
    SUBSCRIBED_CHANNELS,
    SETTINGS,
    VIDEO_BRAIN,
    MUSIC_BRAIN,
}
