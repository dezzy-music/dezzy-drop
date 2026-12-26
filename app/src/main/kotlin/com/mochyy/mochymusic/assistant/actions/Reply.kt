/*
 * Dezzy Project Original (2026)
 * Dezzy (github.com/dezzy-music)
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.mochyy.mochymusic.assistant.actions

import androidx.annotation.DrawableRes
import com.mochyy.mochymusic.R

/** One thing to pick when there are several. */
class Choice(
    val title: String,
    val subtitle: String? = null,
    val cover: String? = null,
    @DrawableRes val icon: Int = R.drawable.play,
    val run: suspend () -> Reply,
)

/** What the assistant answers after an order. */
sealed interface Reply {
    class Done(
        val title: String,
        val subtitle: String? = null,
        val cover: String? = null,
        @DrawableRes val icon: Int = R.drawable.check,
        /** what it says out loud; null says the title */
        val speech: String? = null,
        val undo: (suspend () -> Unit)? = null,
    ) : Reply

    class Choices(val items: List<Choice>) : Reply

    /** needs a tap, a voice is never enough to delete something */
    class Confirm(val title: String, val subtitle: String?, @DrawableRes val icon: Int, val yes: String, val run: suspend () -> Reply) : Reply

    class Failed(val title: String, val subtitle: String? = null, val action: String? = null, val run: (() -> Unit)? = null) : Reply

    data object NotUnderstood : Reply

    /** done and nothing to show, a screen opened for example */
    data object Quiet : Reply
}
