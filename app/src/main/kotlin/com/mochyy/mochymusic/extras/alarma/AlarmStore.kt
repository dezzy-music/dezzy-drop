// AlarmStore.kt: the wake-up alarm settings (one alarm) in a small JSON file, and the scheduling with AlarmManager.setAlarmClock.
// setAlarmClock is the alarm Android itself treats as a real alarm: it fires on time even in Doze and needs no special permission.

package com.mochyy.mochymusic.extras.alarma

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.mochyy.mochymusic.MainActivity
import org.json.JSONObject
import java.io.File
import java.time.DayOfWeek
import java.time.LocalDateTime
import java.time.ZoneId

/** [days] has bit 0 = Monday ... bit 6 = Sunday; 0 means it rings once and turns itself off. [listId] is "liked" or a playlist id ("" = no list, only the system tone). */
data class AlarmConfig(
    val enabled: Boolean = false,
    val hour: Int = 7,
    val minute: Int = 0,
    val days: Int = 0b0011111,
    val listId: String = "",
    val listName: String = "",
    val rampMinutes: Int = 5,
    val djVoice: Boolean = false,
    val weather: Boolean = false,
)

object AlarmStore {
    const val ACTION_RING = "com.mochyy.mochymusic.extras.alarma.RING"
    private const val REQUEST_RING = 7401
    private const val REQUEST_SHOW = 7402

    private fun file(context: Context) = File(context.filesDir, "extras/alarm.json")

    fun load(context: Context): AlarmConfig = runCatching {
        val j = JSONObject(file(context).readText())
        AlarmConfig(
            enabled = j.optBoolean("enabled"), hour = j.optInt("hour", 7).coerceIn(0, 23), minute = j.optInt("minute", 0).coerceIn(0, 59),
            days = j.optInt("days", 0b0011111) and 0x7F, listId = j.optString("listId"), listName = j.optString("listName"),
            rampMinutes = j.optInt("ramp", 5).coerceIn(1, 30), djVoice = j.optBoolean("dj"), weather = j.optBoolean("weather"),
        )
    }.getOrDefault(AlarmConfig())

    fun save(context: Context, c: AlarmConfig) {
        val f = file(context)
        f.parentFile?.mkdirs()
        f.writeText(
            JSONObject().put("enabled", c.enabled).put("hour", c.hour).put("minute", c.minute).put("days", c.days)
                .put("listId", c.listId).put("listName", c.listName).put("ramp", c.rampMinutes)
                .put("dj", c.djVoice).put("weather", c.weather).toString(),
        )
    }

    /** The next time the alarm rings, in epoch ms, or null when it is off. */
    fun nextTrigger(c: AlarmConfig, now: LocalDateTime = LocalDateTime.now()): Long? {
        if (!c.enabled) return null
        for (offset in 0..7) {
            val day = now.toLocalDate().plusDays(offset.toLong())
            val at = day.atTime(c.hour, c.minute)
            if (!at.isAfter(now)) continue
            val bit = 1 shl (day.dayOfWeek.value - DayOfWeek.MONDAY.value)
            if (c.days == 0 || c.days and bit != 0) return at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        }
        return null
    }

    private fun ringIntent(context: Context): PendingIntent = PendingIntent.getBroadcast(
        context, REQUEST_RING,
        Intent(context, AlarmReceiver::class.java).setAction(ACTION_RING),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    /** Sets (or cancels) the system alarm from what is saved. Call after every change, after a reboot and after each ring. */
    fun schedule(context: Context) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val c = load(context)
        val at = nextTrigger(c)
        if (at == null) {
            am.cancel(ringIntent(context))
            return
        }
        val show = PendingIntent.getActivity(
            context, REQUEST_SHOW, Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        runCatching { am.setAlarmClock(AlarmManager.AlarmClockInfo(at, show), ringIntent(context)) }
    }
}
