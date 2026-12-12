package com.lagradost.cloudstream3.ui

import android.app.Activity
import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.view.View
import com.lagradost.cloudstream3.R
import com.lagradost.cloudstream4.compose.AndroidStreamAppearance
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.Flow

/** The host supplies its background View without making CloudStream depend on the host app. */
object StreamSkin {
    /** Colors come from the host's own theme, so Dezzy Stream matches the rest of the app exactly. */
    data class Appearance(
        val dark: Boolean,
        val pureBlack: Boolean,
        val text: Int? = null,
        val glass: Int? = null,
        val pillBg: Int? = null,
        val pillText: Int? = null,
        val mark: Flow<Drawable?>? = null,
    )

    /** Dezzy's own profile: CloudStream's first profile shows it, and the banner is only displayed here. */
    data class Profile(val name: String?, val image: String?, val banner: String?)

    var profile: ((Context) -> Profile?)? = null
    var profileUpdates: ((Context) -> Flow<Profile>)? = null

    var appearance: ((Context) -> Appearance)? = null
    var background: ((Activity, StateFlow<String?>) -> View)? = null

    fun isDark(context: Context): Boolean =
        appearance?.invoke(context)?.dark
            ?: (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) != Configuration.UI_MODE_NIGHT_NO

    internal fun foreground(context: Context): Int =
        appearance?.invoke(context)?.text ?: if (isDark(context)) Color.WHITE else 0xFF151515.toInt()

    internal fun glass(context: Context): Int =
        appearance?.invoke(context)?.glass ?: if (isDark(context)) 0xC8111111.toInt() else 0xCCF7F7F7.toInt()

    internal fun pillBg(context: Context): Int =
        appearance?.invoke(context)?.pillBg ?: if (isDark(context)) Color.WHITE else 0xFF131313.toInt()

    internal fun pillText(context: Context): Int =
        appearance?.invoke(context)?.pillText ?: if (isDark(context)) Color.BLACK else Color.WHITE

    internal fun apply(activity: Activity): Int? {
        val look = appearance?.invoke(activity) ?: return null
        AndroidStreamAppearance.dark = look.dark
        AndroidStreamAppearance.pureBlack = look.pureBlack
        return when {
            look.pureBlack && look.dark -> R.style.DezzyStreamPureBlack
            look.dark -> R.style.DezzyStreamDark
            else -> R.style.DezzyStreamLight
        }.also { activity.theme.applyStyle(it, true) }
    }
}
