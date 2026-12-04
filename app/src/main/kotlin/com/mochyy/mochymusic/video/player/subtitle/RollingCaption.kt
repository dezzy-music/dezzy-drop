// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.player.subtitle

import androidx.media3.common.text.Cue

fun List<Cue>.toRollingCaptionText(): String? =
    mapNotNull { it.text?.toString()?.trim() }.filter { it.isNotEmpty() }.joinToString("\n").ifBlank { null }
