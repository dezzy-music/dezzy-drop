// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.platform

import android.content.Context
import android.view.KeyEvent
import android.view.KeyboardShortcutGroup
import android.view.KeyboardShortcutInfo
import com.mochyy.mochymusic.R

/** The player's keys as the system lists them under Meta + /, matching [com.mochyy.mochymusic.video.ui.components.shared.MediaKeyMapper]. */
object PlayerKeyboardShortcutHelp {
    fun group(context: Context): KeyboardShortcutGroup {
        fun key(
            label: Int,
            keyCode: Int,
            modifiers: Int = 0,
        ) = KeyboardShortcutInfo(context.getString(label), keyCode, modifiers)

        return KeyboardShortcutGroup(
            context.getString(R.string.vid_keyboard_shortcuts_player),
            listOf(
                key(R.string.vid_keyboard_shortcut_play_pause, KeyEvent.KEYCODE_SPACE),
                key(R.string.vid_keyboard_shortcut_seek_back, KeyEvent.KEYCODE_DPAD_LEFT),
                key(R.string.vid_keyboard_shortcut_seek_forward, KeyEvent.KEYCODE_DPAD_RIGHT),
                key(R.string.vid_keyboard_shortcut_volume_up, KeyEvent.KEYCODE_DPAD_UP),
                key(R.string.vid_keyboard_shortcut_volume_down, KeyEvent.KEYCODE_DPAD_DOWN),
                key(R.string.vid_fullscreen, KeyEvent.KEYCODE_F),
                key(R.string.vid_keyboard_shortcut_exit_fullscreen, KeyEvent.KEYCODE_ESCAPE),
                key(R.string.vid_captions, KeyEvent.KEYCODE_C),
                key(R.string.vid_next, KeyEvent.KEYCODE_N, KeyEvent.META_SHIFT_ON),
                key(R.string.vid_previous, KeyEvent.KEYCODE_P, KeyEvent.META_SHIFT_ON),
                key(R.string.vid_keyboard_shortcut_faster, KeyEvent.KEYCODE_PERIOD, KeyEvent.META_SHIFT_ON),
                key(R.string.vid_keyboard_shortcut_slower, KeyEvent.KEYCODE_COMMA, KeyEvent.META_SHIFT_ON),
                key(R.string.vid_player_frame_save, KeyEvent.KEYCODE_S, KeyEvent.META_SHIFT_ON),
                key(R.string.vid_keyboard_shortcut_related_videos, KeyEvent.KEYCODE_TAB),
                key(R.string.vid_keyboard_shortcut_back_to_player, KeyEvent.KEYCODE_TAB, KeyEvent.META_SHIFT_ON),
                key(R.string.vid_keyboard_shortcut_play_pause, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE),
                key(R.string.vid_pause, KeyEvent.KEYCODE_MEDIA_STOP),
                key(R.string.vid_keyboard_shortcut_seek_back, KeyEvent.KEYCODE_MEDIA_REWIND),
                key(R.string.vid_keyboard_shortcut_seek_forward, KeyEvent.KEYCODE_MEDIA_FAST_FORWARD),
                key(R.string.vid_next, KeyEvent.KEYCODE_MEDIA_NEXT),
                key(R.string.vid_previous, KeyEvent.KEYCODE_MEDIA_PREVIOUS),
            ),
        )
    }
}
