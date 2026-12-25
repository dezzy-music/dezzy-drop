// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.ui.screens.settings.playback

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.video.data.local.SpeedSwipeSide
import com.mochyy.mochymusic.video.player.stream.CaptionTrackResolver
import com.mochyy.mochymusic.video.ui.components.shared.playbackSpeedLabel
import com.mochyy.mochymusic.video.utils.LanguageCatalog
import com.mochyy.mochymusic.video.utils.formatMultiplierLabel

/** How long a pause must last before a video rewinds on resume: seconds, then minutes and seconds. */
@Composable
internal fun resumeRewindPauseLabel(seconds: Int): String {
    val minutes = seconds / 60
    val rest = seconds % 60
    return when {
        seconds <= 0 -> stringResource(R.string.vid_settings_resume_rewind_any_pause)
        minutes == 0 -> pluralStringResource(R.plurals.vid_player_settings_autoplay_countdown_seconds_template, seconds, seconds)
        rest == 0 -> pluralStringResource(R.plurals.vid_duration_minutes, minutes, minutes)
        else -> stringResource(R.string.vid_duration_minutes_seconds, minutes, rest)
    }
}

@Composable
internal fun countdownLabel(seconds: Int): String =
    if (seconds <= 0) {
        stringResource(R.string.vid_player_settings_autoplay_countdown_none)
    } else {
        pluralStringResource(R.plurals.vid_player_settings_autoplay_countdown_seconds_template, seconds, seconds)
    }

@Composable
internal fun longPressSpeedLabel(speed: Float): String =
    if (speed <= 0f) stringResource(R.string.vid_player_appearance_long_press_speed_disabled) else playbackSpeedLabel(speed)

@Composable
internal fun speedSwipeSideLabel(side: SpeedSwipeSide): String =
    stringResource(
        when (side) {
            SpeedSwipeSide.OFF -> R.string.vid_player_settings_speed_swipe_off
            SpeedSwipeSide.LEFT -> R.string.vid_player_settings_speed_swipe_left
            SpeedSwipeSide.RIGHT -> R.string.vid_player_settings_speed_swipe_right
        },
    )

@Composable
internal fun speedSwipeStepLabel(step: Float): String =
    stringResource(R.string.vid_player_settings_speed_swipe_step_value, formatMultiplierLabel(step))

@Composable
internal fun doubleTapSeekLabel(seconds: Int): String =
    if (seconds <= 0) {
        stringResource(R.string.vid_player_settings_double_tap_seek_off)
    } else {
        pluralStringResource(R.plurals.vid_player_settings_autoplay_countdown_seconds_template, seconds, seconds)
    }

@Composable
internal fun audioLanguageLabel(code: String): String =
    if (code == PlaybackSettingsViewModel.ORIGINAL_AUDIO) {
        stringResource(R.string.vid_player_settings_audio_original)
    } else {
        LanguageCatalog.displayName(code)
    }

@Composable
internal fun subtitleLanguageLabel(code: String): String =
    if (code == CaptionTrackResolver.NO_PREFERRED_LANGUAGE) {
        stringResource(R.string.vid_player_settings_subtitle_language_none)
    } else {
        LanguageCatalog.displayName(code)
    }

@Composable
internal fun shortsModeLabel(
    mode: String,
    seconds: Int,
): String =
    when (mode) {
        ShortsPlaybackModes.AUTO_NEXT -> {
            stringResource(R.string.vid_player_settings_shorts_playback_mode_auto_next)
        }

        ShortsPlaybackModes.AUTO_INTERVAL -> {
            pluralStringResource(R.plurals.vid_player_settings_shorts_playback_mode_auto_interval_summary, seconds, seconds)
        }

        else -> {
            stringResource(R.string.vid_player_settings_shorts_playback_mode_loop)
        }
    }
