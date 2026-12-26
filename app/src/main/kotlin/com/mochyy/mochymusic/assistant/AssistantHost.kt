/*
 * Dezzy Project Original (2026)
 * Dezzy (github.com/dezzy-music)
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.mochyy.mochymusic.assistant

import android.annotation.SuppressLint
import com.mochyy.mochymusic.playback.PlayerConnection
import kotlinx.coroutines.flow.MutableStateFlow

/** What the assistant can reach right now: the player, and the screens while the app is open. */
@SuppressLint("StaticFieldLeak")
object AssistantHost {
    /** the open app's connection */
    @Volatile var screen: PlayerConnection? = null
    /** the hands-free service's own, for when the app is closed */
    @Volatile var background: PlayerConnection? = null

    val connection: PlayerConnection? get() = if (visible.value) screen ?: background else background ?: screen

    /** true while the app is in front, only then there is a sheet to answer on */
    val visible = MutableStateFlow(false)

    /** opens a screen; the flag says it is one of the bar's tabs */
    @Volatile var navigate: ((route: String, tab: Boolean) -> Unit)? = null
    /** opens or shrinks the player */
    @Volatile var expandPlayer: ((Boolean) -> Unit)? = null

    /** a screen asked for from a notification, waiting for the app to open */
    val pendingRoute = MutableStateFlow<String?>(null)
}
