// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.ui.components.profiles

import androidx.annotation.StringRes
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.video.data.profile.SwitchRefusal

/** What to tell someone whose switch didn't happen. */
@StringRes
fun switchRefusalText(reason: SwitchRefusal?): Int =
    when (reason) {
        SwitchRefusal.CAR_CONNECTED -> R.string.vid_profiles_switch_refused_car
        SwitchRefusal.SYNC_RUNNING -> R.string.vid_profiles_switch_refused_sync
        SwitchRefusal.BACKUP_RUNNING -> R.string.vid_profiles_switch_refused_backup
        SwitchRefusal.UNKNOWN_PROFILE, SwitchRefusal.ALREADY_ACTIVE, null -> R.string.vid_profiles_switch_failed
    }
