// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.ui.screens.settings.index

import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.video.ui.components.settings.SettingEntry
import com.mochyy.mochymusic.video.ui.components.settings.SettingsDestination

internal object WellbeingIndex {
    private val page = SettingsDestination.WELLBEING

    private fun entry(
        key: String,
        title: Int,
        summary: Int? = null,
        revealVia: String? = null,
    ) = SettingEntry(
        key = "wellbeing.$key",
        title = title,
        summary = summary,
        section = R.string.vid_tools_to_manage_time,
        keywords = R.string.vid_settings_keywords_wellbeing,
        revealVia = revealVia,
        destination = page,
    )

    val bedtime = entry("bedtime", R.string.vid_bedtime_reminder_title, R.string.vid_bedtime_reminder_subtitle)
    val bedtimeStart = entry("bedtime_start", R.string.vid_bedtime_start_title, revealVia = "wellbeing.bedtime")
    val bedtimeEnd = entry("bedtime_end", R.string.vid_bedtime_end_title, revealVia = "wellbeing.bedtime")
    val breaks = entry("break", R.string.vid_break_reminder_title, R.string.vid_break_reminder_subtitle)
    val breakFrequency =
        entry("break_frequency", R.string.vid_reminder_frequency, R.string.vid_frequency_description, revealVia = "wellbeing.break")

    val dailyLimit = entry("daily_limit", R.string.vid_daily_limit_title, R.string.vid_daily_limit_subtitle)
    val dailyLimitTime =
        entry(
            "daily_limit_time",
            R.string.vid_daily_limit_time_title,
            R.string.vid_daily_limit_time_description,
            revealVia = "wellbeing.daily_limit",
        )
    val dailyLimitMusic =
        entry(
            "daily_limit_music",
            R.string.vid_daily_limit_music_title,
            R.string.vid_daily_limit_music_subtitle,
            revealVia = "wellbeing.daily_limit",
        )

    val all = listOf(bedtime, bedtimeStart, bedtimeEnd, breaks, breakFrequency, dailyLimit, dailyLimitTime, dailyLimitMusic)
}
