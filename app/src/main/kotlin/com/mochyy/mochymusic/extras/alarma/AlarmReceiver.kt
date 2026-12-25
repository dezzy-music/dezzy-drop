// AlarmReceiver.kt: wakes the alarm service when the time comes, and sets the alarm again after a restart, an app update or a clock change.

package com.mochyy.mochymusic.extras.alarma

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            AlarmStore.ACTION_RING -> {
                val c = AlarmStore.load(context)
                // an alarm that rings once turns itself off; a repeating one is set for its next day right away
                if (c.days == 0) AlarmStore.save(context, c.copy(enabled = false))
                AlarmStore.schedule(context)
                if (c.enabled) ContextCompat.startForegroundService(context, Intent(context, AlarmService::class.java))
            }
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED, Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED ->
                AlarmStore.schedule(context)
        }
    }
}
