// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow). SPDX-License-Identifier: GPL-3.0-only
package com.mochyy.mochymusic.video.data.recommendation

import com.mochyy.mochymusic.video.data.model.Video

/**
 * Whether any of [channelIds] made this video, as its channel or as one of its collaborators, so a
 * blocked channel also leaves the collaborations it joins. Only rows that carry the collaborator
 * list can match a guest; RSS rows name the lead channel alone.
 */
fun Video.featuresAnyChannel(channelIds: Set<String>): Boolean =
    channelIds.isNotEmpty() &&
        (
            (channelId.isNotBlank() && channelId in channelIds) ||
                collaborators.any { it.channelId.isNotBlank() && it.channelId in channelIds }
        )
