// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.ui

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * Lets the page on screen say it draws under the status bar, so the window stops painting the bar
 * itself. A hero photo also turns the icons light; a page that scrolls its content under a scrim
 * keeps the theme's icons. Only the page that claimed it last can release it, so a page leaving
 * during a transition never clears the claim of the page that replaced it.
 */
@Stable
internal class StatusBarHeroState {
    private var owner: Any? by mutableStateOf(null)
    private var themedIcons by mutableStateOf(false)

    val heroUnderStatusBar: Boolean
        get() = owner != null && !themedIcons

    val pageUnderStatusBar: Boolean
        get() = owner != null && themedIcons

    fun claim(
        owner: Any,
        themedIcons: Boolean = false,
    ) {
        this.owner = owner
        this.themedIcons = themedIcons
    }

    fun release(owner: Any) {
        if (this.owner === owner) this.owner = null
    }
}

internal val LocalStatusBarHero = staticCompositionLocalOf<StatusBarHeroState?> { null }
