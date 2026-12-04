// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.utils

import com.mochyy.mochymusic.R

/** The display name for a SponsorBlock category id, or null for one this build does not name. */
fun sponsorCategoryLabelRes(category: String): Int? =
    when (category) {
        "sponsor" -> R.string.vid_sb_category_sponsor
        "selfpromo" -> R.string.vid_sb_category_selfpromo
        "interaction" -> R.string.vid_sb_category_interaction
        "intro" -> R.string.vid_sb_category_intro
        "outro" -> R.string.vid_sb_category_outro
        "music_offtopic" -> R.string.vid_sb_category_music_offtopic
        "filler" -> R.string.vid_sb_category_filler
        "preview" -> R.string.vid_sb_category_preview
        "exclusive_access" -> R.string.vid_sb_category_exclusive_access
        "hook" -> R.string.vid_sb_category_hook
        "poi_highlight" -> R.string.vid_sb_category_highlight
        else -> null
    }
