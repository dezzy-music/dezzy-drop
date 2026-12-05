// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.ui.screens.settings.index

import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.video.ui.components.settings.SettingAvailability
import com.mochyy.mochymusic.video.ui.components.settings.SettingEntry
import com.mochyy.mochymusic.video.ui.components.settings.SettingsDestination

internal object PlaybackGesturesIndex {
    private val page = SettingsDestination.PLAYBACK

    val doubleTapSeek =
        SettingEntry(
            key = "playback.double_tap_seek",
            title = R.string.vid_player_settings_double_tap_seek,
            keywords = R.string.vid_settings_keywords_gestures,
            section = R.string.vid_player_appearance_gestures_header,
            destination = page,
            availability = SettingAvailability.NotOnTv,
        )
    val seekZoneWidth =
        SettingEntry(
            key = "playback.seek_zone_width",
            title = R.string.vid_player_settings_seek_zone_width,
            keywords = R.string.vid_settings_keywords_gestures,
            section = R.string.vid_player_appearance_gestures_header,
            destination = page,
            availability = SettingAvailability.NotOnTv,
        )
    val seekIndicator =
        SettingEntry(
            key = "playback.seek_indicator",
            title = R.string.vid_player_settings_seek_indicator,
            summary = R.string.vid_player_settings_seek_indicator_summary,
            keywords = R.string.vid_settings_keywords_gestures,
            section = R.string.vid_player_appearance_gestures_header,
            destination = page,
            availability = SettingAvailability.NotOnTv,
        )
    val brightnessGesture =
        SettingEntry(
            key = "playback.brightness_gesture",
            title = R.string.vid_player_appearance_brightness_gesture_title,
            summary = R.string.vid_player_appearance_brightness_gesture_subtitle,
            keywords = R.string.vid_settings_keywords_gestures,
            section = R.string.vid_player_appearance_gestures_header,
            destination = page,
            availability = SettingAvailability.NotOnTv,
        )
    val rememberBrightness =
        SettingEntry(
            key = "playback.remember_brightness",
            title = R.string.vid_player_appearance_remember_brightness_title,
            summary = R.string.vid_player_appearance_remember_brightness_subtitle,
            section = R.string.vid_player_appearance_gestures_header,
            destination = page,
            availability = SettingAvailability.NotOnTv,
        )
    val volumeGesture =
        SettingEntry(
            key = "playback.volume_gesture",
            title = R.string.vid_player_appearance_volume_gesture_title,
            summary = R.string.vid_player_appearance_volume_gesture_subtitle,
            keywords = R.string.vid_settings_keywords_gestures,
            section = R.string.vid_player_appearance_gestures_header,
            destination = page,
            availability = SettingAvailability.NotOnTv,
        )
    val volumeBoost =
        SettingEntry(
            key = "playback.volume_boost",
            title = R.string.vid_player_appearance_volume_boost_title,
            summary = R.string.vid_player_appearance_volume_boost_subtitle,
            section = R.string.vid_player_appearance_gestures_header,
            destination = page,
            availability = SettingAvailability.NotOnTv,
        )
    val speedSwipe =
        SettingEntry(
            key = "playback.speed_swipe",
            title = R.string.vid_player_settings_speed_swipe,
            keywords = R.string.vid_settings_keywords_gestures,
            section = R.string.vid_player_appearance_gestures_header,
            destination = page,
            availability = SettingAvailability.NotOnTv,
        )
    val holdSpeedSlide =
        SettingEntry(
            key = "playback.hold_speed_slide",
            title = R.string.vid_player_settings_hold_speed_slide,
            summary = R.string.vid_player_settings_hold_speed_slide_summary,
            keywords = R.string.vid_settings_keywords_gestures,
            section = R.string.vid_player_appearance_gestures_header,
            destination = page,
            availability = SettingAvailability.NotOnTv,
        )
    val twoFingerSpeedSwipe =
        SettingEntry(
            key = "playback.two_finger_speed_swipe",
            title = R.string.vid_player_settings_two_finger_speed_swipe,
            summary = R.string.vid_player_settings_two_finger_speed_swipe_summary,
            keywords = R.string.vid_settings_keywords_gestures,
            section = R.string.vid_player_appearance_gestures_header,
            destination = page,
            availability = SettingAvailability.NotOnTv,
        )
    val speedSwipeStep =
        SettingEntry(
            key = "playback.speed_swipe_step",
            title = R.string.vid_player_settings_speed_swipe_step,
            section = R.string.vid_player_appearance_gestures_header,
            destination = page,
            availability = SettingAvailability.NotOnTv,
        )
    val seekGesture =
        SettingEntry(
            key = "playback.seek_gesture",
            title = R.string.vid_player_appearance_seek_gesture_title,
            summary = R.string.vid_player_appearance_seek_gesture_subtitle,
            keywords = R.string.vid_settings_keywords_gestures,
            section = R.string.vid_player_appearance_gestures_header,
            destination = page,
            availability = SettingAvailability.NotOnTv,
        )
    val moreVideosGesture =
        SettingEntry(
            key = "playback.more_videos_gesture",
            title = R.string.vid_player_appearance_more_videos_gesture_title,
            summary = R.string.vid_player_appearance_more_videos_gesture_subtitle,
            keywords = R.string.vid_settings_keywords_gestures,
            section = R.string.vid_player_appearance_gestures_header,
            destination = page,
            availability = SettingAvailability.NotOnTv,
        )
    val chapterSkipGesture =
        SettingEntry(
            key = "playback.chapter_skip_gesture",
            title = R.string.vid_player_appearance_chapter_skip_gesture_title,
            summary = R.string.vid_player_appearance_chapter_skip_gesture_subtitle,
            keywords = R.string.vid_settings_keywords_gestures,
            section = R.string.vid_player_appearance_gestures_header,
            destination = page,
            availability = SettingAvailability.NotOnTv,
        )
    val controlsWhileLoading =
        SettingEntry(
            key = "playback.controls_while_loading",
            title = R.string.vid_player_appearance_controls_while_loading_title,
            summary = R.string.vid_player_appearance_controls_while_loading_subtitle,
            section = R.string.vid_player_appearance_gestures_header,
            destination = page,
        )

    val all =
        listOf(
            doubleTapSeek,
            seekZoneWidth,
            seekIndicator,
            brightnessGesture,
            rememberBrightness,
            volumeGesture,
            volumeBoost,
            speedSwipe,
            holdSpeedSlide,
            twoFingerSpeedSwipe,
            speedSwipeStep,
            seekGesture,
            moreVideosGesture,
            chapterSkipGesture,
            controlsWhileLoading,
        )
}
