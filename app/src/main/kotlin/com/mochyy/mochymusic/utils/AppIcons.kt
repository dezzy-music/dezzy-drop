// every launcher icon the app can wear, ready-made, on a custom colour, or imported from an SVG

package com.mochyy.mochymusic.utils

import android.app.Activity
import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.Icon
import android.os.Build
import androidx.annotation.ColorRes
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.caverock.androidsvg.SVG
import com.mochyy.mochymusic.MainActivity
import com.mochyy.mochymusic.R
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.io.File

enum class AppIconFamily(@StringRes val title: Int) {
    DPlay(R.string.app_icon_family_d),
    Star(R.string.app_icon_family_star),
    Anime(R.string.app_icon_family_anime),
    ;

    // the art this family wears on a custom colour: dark ink on pale backgrounds
    @DrawableRes
    fun artOn(color: AppIconColor): Int = when (this) {
        DPlay -> if (color.pale) R.drawable.ic_app_fg_d_custom_dark else R.drawable.ic_app_mono_d
        Star -> if (color.pale) R.drawable.ic_app_fg_star_custom_dark else R.drawable.ic_app_mono_star
        Anime -> R.drawable.ic_launcher_anime
    }
}

/** a custom background any family can sit on; [pale] ones take dark foreground art */
enum class AppIconColor(@ColorRes val background: Int, @StringRes val label: Int, val pale: Boolean = false) {
    Red(R.color.app_icon_custom_red, R.string.app_icon_color_red),
    Orange(R.color.app_icon_custom_orange, R.string.app_icon_color_orange),
    Yellow(R.color.app_icon_custom_yellow, R.string.app_icon_color_yellow, pale = true),
    Green(R.color.app_icon_custom_green, R.string.app_icon_color_green),
    Teal(R.color.app_icon_custom_teal, R.string.app_icon_color_teal),
    Sky(R.color.app_icon_custom_sky, R.string.app_icon_color_sky, pale = true),
    Blue(R.color.app_icon_custom_blue, R.string.app_icon_color_blue),
    Indigo(R.color.app_icon_custom_indigo, R.string.app_icon_color_indigo),
    Purple(R.color.app_icon_custom_purple, R.string.app_icon_color_purple),
    Pink(R.color.app_icon_custom_pink, R.string.app_icon_color_pink),
    Graphite(R.color.app_icon_custom_graphite, R.string.app_icon_color_graphite),
    Cream(R.color.app_icon_custom_cream, R.string.app_icon_color_cream, pale = true),
}

enum class AppMarkKind {
    DPlay,
    Star,
    CustomSvg,
}

/**
 * [background] and [backgroundDrawable] both null is see-through: the launcher shows the wallpaper behind the art;
 * [color] is set on a custom one.
 */
class AppIcon private constructor(
    /** what's saved for the icon in use, so it must never change */
    val name: String,
    val alias: String,
    val family: AppIconFamily,
    @DrawableRes val foreground: Int,
    @ColorRes val background: Int?,
    @StringRes val label: Int,
    val color: AppIconColor? = null,
    @DrawableRes val backgroundDrawable: Int? = null,
) {
    companion object {
        val Default = AppIcon(
            name = "Default",
            alias = "IconDefault",
            family = AppIconFamily.DPlay,
            foreground = R.drawable.ic_app_fg_d_0,
            background = R.color.app_icon_bg_0,
            label = R.string.app_icon_palette_0,
        )

        private val dPlayPresets: List<AppIcon> = listOf(
            Default,
            AppIcon("DPlay1", "IconD1", AppIconFamily.DPlay, R.drawable.ic_app_fg_d_1, R.color.app_icon_bg_1, R.string.app_icon_palette_1),
            AppIcon("DPlay2", "IconD2", AppIconFamily.DPlay, R.drawable.ic_app_fg_d_2, R.color.app_icon_bg_2, R.string.app_icon_palette_2),
            AppIcon("DPlay3", "IconD3", AppIconFamily.DPlay, R.drawable.ic_app_fg_d_3, R.color.app_icon_bg_3, R.string.app_icon_palette_3),
            AppIcon("DPlay4", "IconD4", AppIconFamily.DPlay, R.drawable.ic_app_fg_d_4, R.color.app_icon_bg_4, R.string.app_icon_palette_4),
            AppIcon("DPlay5", "IconD5", AppIconFamily.DPlay, R.drawable.ic_app_fg_d_5, R.color.app_icon_bg_5, R.string.app_icon_palette_5),
            AppIcon("DPlay6", "IconD6", AppIconFamily.DPlay, R.drawable.ic_app_fg_d_6, R.color.app_icon_bg_6, R.string.app_icon_palette_6),
            AppIcon("DPlay7", "IconD7", AppIconFamily.DPlay, R.drawable.ic_app_fg_d_7, R.color.app_icon_bg_7, R.string.app_icon_palette_7),
            AppIcon("DPlay8", "IconD8", AppIconFamily.DPlay, R.drawable.ic_app_fg_d_8, null, R.string.app_icon_palette_8, backgroundDrawable = R.drawable.ic_app_bg_8),
            AppIcon("DPlay9", "IconD9", AppIconFamily.DPlay, R.drawable.ic_app_fg_d_9, null, R.string.app_icon_palette_9, backgroundDrawable = R.drawable.ic_app_bg_9),
            AppIcon("DPlay10", "IconD10", AppIconFamily.DPlay, R.drawable.ic_app_fg_d_10, null, R.string.app_icon_palette_10, backgroundDrawable = R.drawable.ic_app_bg_10),
        )

        private val starPresets: List<AppIcon> = listOf(
            AppIcon("Star0", "IconStar0", AppIconFamily.Star, R.drawable.ic_app_fg_star_0, R.color.app_icon_bg_0, R.string.app_icon_palette_0),
            AppIcon("Star1", "IconStar1", AppIconFamily.Star, R.drawable.ic_app_fg_star_1, R.color.app_icon_bg_1, R.string.app_icon_palette_1),
            AppIcon("Star2", "IconStar2", AppIconFamily.Star, R.drawable.ic_app_fg_star_2, R.color.app_icon_bg_2, R.string.app_icon_palette_2),
            AppIcon("Star3", "IconStar3", AppIconFamily.Star, R.drawable.ic_app_fg_star_3, R.color.app_icon_bg_3, R.string.app_icon_palette_3),
            AppIcon("Star4", "IconStar4", AppIconFamily.Star, R.drawable.ic_app_fg_star_4, R.color.app_icon_bg_4, R.string.app_icon_palette_4),
            AppIcon("Star5", "IconStar5", AppIconFamily.Star, R.drawable.ic_app_fg_star_5, R.color.app_icon_bg_5, R.string.app_icon_palette_5),
            AppIcon("Star6", "IconStar6", AppIconFamily.Star, R.drawable.ic_app_fg_star_6, R.color.app_icon_bg_6, R.string.app_icon_palette_6),
            AppIcon("Star7", "IconStar7", AppIconFamily.Star, R.drawable.ic_app_fg_star_7, R.color.app_icon_bg_7, R.string.app_icon_palette_7),
            AppIcon("Star8", "IconStar8", AppIconFamily.Star, R.drawable.ic_app_fg_star_8, null, R.string.app_icon_palette_8, backgroundDrawable = R.drawable.ic_app_bg_8),
            AppIcon("Star9", "IconStar9", AppIconFamily.Star, R.drawable.ic_app_fg_star_9, null, R.string.app_icon_palette_9, backgroundDrawable = R.drawable.ic_app_bg_9),
            AppIcon("Star10", "IconStar10", AppIconFamily.Star, R.drawable.ic_app_fg_star_10, null, R.string.app_icon_palette_10, backgroundDrawable = R.drawable.ic_app_bg_10),
        )

        private val animePresets: List<AppIcon> = listOf(
            AppIcon("AnimeWhite", "IconAnimeWhite", AppIconFamily.Anime, R.drawable.ic_launcher_anime, R.color.app_icon_white, R.string.app_icon_anime_white),
            AppIcon("AnimeDark", "IconAnimeDark", AppIconFamily.Anime, R.drawable.ic_launcher_anime, R.color.app_icon_black, R.string.app_icon_anime_dark),
            AppIcon("AnimeMaterial", "IconAnimeMaterial", AppIconFamily.Anime, R.drawable.ic_launcher_anime, R.color.app_icon_material, R.string.app_icon_anime_material),
            AppIcon("AnimeTransparent", "IconAnimeTransparent", AppIconFamily.Anime, R.drawable.ic_launcher_anime, null, R.string.app_icon_anime_transparent),
        )

        // the ready-made ones, each family's in the order its row shows them
        val presets: List<AppIcon> = dPlayPresets + starPresets + animePresets

        // every family on every custom colour, named DPlayRed with the alias IconDPlayRed, as the manifest has them
        private val customs: List<AppIcon> = AppIconFamily.entries.flatMap { family ->
            AppIconColor.entries.map { color ->
                AppIcon(
                    name = family.name + color.name,
                    alias = "Icon${family.name}${color.name}",
                    family = family,
                    foreground = family.artOn(color),
                    background = color.background,
                    label = color.label,
                    color = color,
                )
            }
        }

        val entries: List<AppIcon> = presets + customs

        fun custom(family: AppIconFamily, color: AppIconColor): AppIcon = customs.first { it.family == family && it.color == color }
    }
}

data class CustomSvgIconInfo(
    val exists: Boolean,
    val active: Boolean,
    val color: AppIconColor?,
    val version: Long,
)

object AppIcons {

    private val _markVersion = MutableStateFlow(0L)
    val markVersion = _markVersion.asStateFlow()

    @Volatile
    private var cachedSvgVersion: Long = -1L

    @Volatile
    private var cachedSvgText: String? = null

    @Volatile
    private var cachedColorBitmap: Bitmap? = null

    @Volatile
    private var cachedColorTintWhite: Boolean = false

    @Volatile
    private var cachedMonoMarkBitmap: Bitmap? = null

    @Volatile
    private var cachedSmallNotifBitmap: Bitmap? = null

    fun current(context: Context): AppIcon =
        prefs(context).getString(Key, null)?.let { name -> AppIcon.entries.firstOrNull { it.name == name } } ?: AppIcon.Default

    fun hasCustomSvg(context: Context): Boolean = svgFile(context).exists() && loadSanitizedSvg(context) != null

    fun isCustomSvgActive(context: Context): Boolean =
        prefs(context).getBoolean(KeyCustomSvgActive, false) && hasCustomSvg(context)

    fun customSvgColor(context: Context): AppIconColor? {
        val raw = prefs(context).getString(KeyCustomSvgColor, null) ?: return null
        return AppIconColor.entries.firstOrNull { it.name == raw }
    }

    fun customSvgInfo(context: Context): CustomSvgIconInfo {
        val sp = prefs(context)
        val version = sp.getLong(KeyCustomSvgVersion, 0L)
        val exists = hasCustomSvg(context)
        return CustomSvgIconInfo(
            exists = exists,
            active = exists && sp.getBoolean(KeyCustomSvgActive, false),
            color = customSvgColor(context),
            version = version,
        )
    }

    fun activeMarkKind(context: Context): AppMarkKind = when {
        isCustomSvgActive(context) -> AppMarkKind.CustomSvg
        current(context).family == AppIconFamily.Star -> AppMarkKind.Star
        else -> AppMarkKind.DPlay
    }

    @DrawableRes
    fun videoMarkRes(context: Context): Int = when (current(context).family) {
        AppIconFamily.Star -> R.drawable.small_icon_star
        AppIconFamily.DPlay -> R.drawable.small_icon_d
        // Use the star until the Anime mark is approved for video headers.
        AppIconFamily.Anime -> R.drawable.small_icon_star
    }

    @DrawableRes
    fun smallIconFor(icon: AppIcon): Int = when (icon.family) {
        AppIconFamily.DPlay -> R.drawable.small_icon_d
        AppIconFamily.Star -> R.drawable.small_icon_star
        AppIconFamily.Anime -> R.drawable.small_icon_anime
    }

    @DrawableRes
    fun smallIconRes(context: Context): Int = smallIconFor(current(context))

    fun smallIconBitmap(context: Context): Bitmap? {
        if (!isCustomSvgActive(context)) return null
        val version = prefs(context).getLong(KeyCustomSvgVersion, 0L)
        if (cachedSmallNotifBitmap != null && cachedSvgVersion == version) return cachedSmallNotifBitmap
        val svgText = loadSanitizedSvg(context) ?: return null
        return CustomSvgRenderer.renderMonoBitmap(svgText, sizePx = 72, paddingFraction = 0.08f).also {
            cachedSmallNotifBitmap = it
            cachedSvgVersion = version
        }
    }

    fun customSvgColorBitmap(context: Context, sizePx: Int = 192, color: AppIconColor? = customSvgColor(context)): Bitmap? {
        val version = prefs(context).getLong(KeyCustomSvgVersion, 0L)
        val tintWhite = color?.pale != true
        if (cachedColorBitmap != null && cachedSvgVersion == version && cachedColorBitmap?.width == sizePx && cachedColorTintWhite == tintWhite) {
            return cachedColorBitmap
        }
        val svgText = loadSanitizedSvg(context) ?: return null
        return CustomSvgRenderer.renderColorBitmap(
            sanitizedSvg = svgText,
            sizePx = sizePx,
            paddingFraction = 0.14f,
            tintDarkMonoWhite = tintWhite,
        ).also {
            if (sizePx == 192) {
                cachedColorBitmap = it
                cachedColorTintWhite = tintWhite
                cachedSvgVersion = version
            }
        }
    }

    fun customSvgMonoBitmap(context: Context, sizePx: Int = 192): Bitmap? {
        val version = prefs(context).getLong(KeyCustomSvgVersion, 0L)
        if (cachedMonoMarkBitmap != null && cachedSvgVersion == version && cachedMonoMarkBitmap?.width == sizePx) {
            return cachedMonoMarkBitmap
        }
        val svgText = loadSanitizedSvg(context) ?: return null
        return CustomSvgRenderer.renderMonoBitmap(svgText, sizePx = sizePx, paddingFraction = 0.06f).also {
            if (sizePx == 192) {
                cachedMonoMarkBitmap = it
                cachedSvgVersion = version
            }
        }
    }

    fun activeMarkBitmap(context: Context, sizePx: Int = 128): Bitmap? {
        if (isCustomSvgActive(context)) {
            customSvgMonoBitmap(context, sizePx = sizePx)?.let { return it }
        }
        val resId = when (current(context).family) {
            AppIconFamily.Star -> R.drawable.small_icon_star
            AppIconFamily.Anime -> R.drawable.small_icon_anime
            AppIconFamily.DPlay -> R.drawable.small_icon_d
        }
        val drawable = ContextCompat.getDrawable(context, resId) ?: return null
        val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        drawable.setBounds(0, 0, sizePx, sizePx)
        drawable.draw(canvas)
        return bmp
    }

    fun applySmallIcon(builder: NotificationCompat.Builder, context: Context): NotificationCompat.Builder {
        val customBmp = smallIconBitmap(context)
        return if (customBmp != null) {
            builder.setSmallIcon(IconCompat.createWithBitmap(customBmp))
        } else {
            builder.setSmallIcon(smallIconRes(context))
        }
    }

    fun applySmallIcon(builder: Notification.Builder, context: Context): Notification.Builder {
        val customBmp = smallIconBitmap(context)
        return if (customBmp != null) {
            builder.setSmallIcon(Icon.createWithBitmap(customBmp))
        } else {
            builder.setSmallIcon(smallIconRes(context))
        }
    }

    fun markChangeFlow(context: Context): Flow<Long> {
        val appContext = context.applicationContext
        return callbackFlow {
            val sp = prefs(appContext)
            val emitCurrent = {
                val tag = (sp.getLong(KeyCustomSvgVersion, 0L) shl 2) +
                    (if (sp.getBoolean(KeyCustomSvgActive, false)) 1L else 0L) +
                    (sp.getString(Key, null)?.hashCode()?.toLong() ?: 0L) * 31L +
                    (sp.getString(KeyCustomSvgColor, null)?.hashCode()?.toLong() ?: 0L) * 131L
                trySend(tag)
            }
            val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> emitCurrent() }
            sp.registerOnSharedPreferenceChangeListener(listener)
            emitCurrent()
            awaitClose { sp.unregisterOnSharedPreferenceChangeListener(listener) }
        }.distinctUntilChanged()
    }

    fun smallIconFlow(context: Context): Flow<Pair<Int, Long>> {
        val appContext = context.applicationContext
        return markChangeFlow(appContext).map { version ->
            smallIconRes(appContext) to version
        }.distinctUntilChanged()
    }

    fun importSvg(context: Context, svgContent: String): Result<Unit> = runCatching {
        val sanitized = CustomSvgRenderer.sanitizeSvg(svgContent)
        // verify it actually parses and renders cleanly without throwing
        val bitmap = CustomSvgRenderer.renderColorBitmap(sanitized, sizePx = 128, paddingFraction = 0.1f)
        // an svg that draws nothing would save as a blank icon
        require(CustomSvgRenderer.hasVisiblePixels(bitmap)) { "SVG draws nothing" }
        svgFile(context).writeText(sanitized, Charsets.UTF_8)
        invalidateSvgCache()
        val nextVersion = System.currentTimeMillis()
        prefs(context).edit {
            putBoolean(KeyCustomSvgActive, true)
            putLong(KeyCustomSvgVersion, nextVersion)
        }
        _markVersion.value = nextVersion
    }

    fun selectCustomSvg(context: Context, color: AppIconColor? = customSvgColor(context)) {
        if (!hasCustomSvg(context)) return
        cachedColorBitmap = null
        val nextVersion = System.currentTimeMillis()
        prefs(context).edit {
            putBoolean(KeyCustomSvgActive, true)
            if (color == null) remove(KeyCustomSvgColor) else putString(KeyCustomSvgColor, color.name)
            putLong(KeyCustomSvgVersion, nextVersion)
        }
        _markVersion.value = nextVersion
    }

    /** Creates a home screen shortcut wearing the imported SVG on the chosen background. */
    fun pinCustomSvgShortcut(context: Context): Boolean {
        val shortcut = customSvgShortcut(context) ?: return false
        if (!ShortcutManagerCompat.isRequestPinShortcutSupported(context)) return false
        // android keeps the old picture for a reused id unless it's updated
        if (isCustomSvgPinned(context)) refreshPinnedSvg(context)
        // some launchers throw instead of returning false
        return runCatching { ShortcutManagerCompat.requestPinShortcut(context, shortcut, null) }.getOrDefault(false)
    }

    fun isCustomSvgPinned(context: Context): Boolean = runCatching {
        ShortcutManagerCompat.getShortcuts(context, ShortcutManagerCompat.FLAG_MATCH_PINNED).any { it.id == CustomSvgShortcutId }
    }.getOrDefault(false)

    /** redraws the pinned shortcut with the current svg and colour */
    fun refreshPinnedSvg(context: Context) {
        if (!isCustomSvgPinned(context)) return
        runCatching { customSvgShortcut(context)?.let { ShortcutManagerCompat.updateShortcuts(context, listOf(it)) } }
    }

    private fun customSvgShortcut(context: Context): ShortcutInfoCompat? {
        val svgText = loadSanitizedSvg(context) ?: return null
        val size = 288
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val pickedColor = customSvgColor(context)
        val bgColorRes = pickedColor?.background ?: R.color.app_icon_bg_1
        canvas.drawColor(ContextCompat.getColor(context, bgColorRes))
        // round launcher masks clip the corners of larger art
        val fgBmp = CustomSvgRenderer.renderColorBitmap(
            sanitizedSvg = svgText,
            sizePx = (size * 0.50f).toInt(),
            paddingFraction = 0.04f,
            tintDarkMonoWhite = pickedColor?.pale != true,
        )
        val offset = (size - fgBmp.width) / 2f
        canvas.drawBitmap(fgBmp, offset, offset, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        val launchIntent = Intent(context, MainActivity::class.java).apply {
            action = Intent.ACTION_MAIN
        }
        return ShortcutInfoCompat.Builder(context, CustomSvgShortcutId)
            .setShortLabel(context.getString(R.string.dezzy_app_label))
            .setLongLabel(context.getString(R.string.dezzy_app_label))
            .setIcon(IconCompat.createWithAdaptiveBitmap(bmp))
            .setIntent(launchIntent)
            .build()
    }

    /** the icon a launch came from, read off the alias that started it; null for anything but a tap on an icon */
    fun launchedFrom(intent: Intent?): AppIcon? {
        val started = intent?.component?.className ?: return null
        return AppIcon.entries.firstOrNull { started.endsWith(".${it.alias}") }
    }

    /** whether this launch's splash showed [icon] itself: only an anime one, and only on android 13+, which can pick a splash per launch */
    fun splashShows(icon: AppIcon?): Boolean = icon?.family == AppIconFamily.Anime && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

    // the next launch's splash: the launcher icon for anime/custom svg, or the D/Star splash mark matching the selected icon
    fun syncSplash(activity: Activity, icon: AppIcon = current(activity)) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val theme = when {
            isCustomSvgActive(activity) -> R.style.Theme_App_Starting_Icon
            icon.family == AppIconFamily.Anime -> R.style.Theme_App_Starting_Icon
            icon.family == AppIconFamily.Star -> R.style.Theme_App_Starting_Star
            else -> R.style.Theme_App_Starting
        }
        runCatching { activity.splashScreen.setSplashScreenTheme(theme) }
    }

    /** switches the launcher to [icon]; the launcher redraws it on its own time, a few seconds on some phones */
    fun apply(context: Context, icon: AppIcon) {
        val nextVersion = System.currentTimeMillis()
        prefs(context).edit {
            putString(Key, icon.name)
            putBoolean(KeyCustomSvgActive, false)
            putLong(KeyCustomSvgVersion, nextVersion)
        }
        _markVersion.value = nextVersion
        val pm = context.packageManager
        // the new one first, so for a moment there are two icons rather than none
        pm.setComponentEnabledSetting(componentOf(context, icon), PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP)
        AppIcon.entries.filter { it != icon }.forEach {
            pm.setComponentEnabledSetting(componentOf(context, it), PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP)
        }
    }

    private fun loadSanitizedSvg(context: Context): String? {
        val file = svgFile(context)
        if (!file.exists()) return null
        val version = prefs(context).getLong(KeyCustomSvgVersion, 0L)
        if (cachedSvgText != null && cachedSvgVersion == version) return cachedSvgText
        return runCatching {
            val sanitized = CustomSvgRenderer.sanitizeSvg(file.readText(Charsets.UTF_8))
            // ensure it still parses cleanly
            CustomSvgRenderer.parse(sanitized)
            cachedSvgText = sanitized
            cachedSvgVersion = version
            sanitized
        }.getOrNull()
    }

    private fun invalidateSvgCache() {
        cachedSvgText = null
        cachedColorBitmap = null
        cachedColorTintWhite = false
        cachedMonoMarkBitmap = null
        cachedSmallNotifBitmap = null
        cachedSvgVersion = -1L
    }

    private fun svgFile(context: Context) = File(context.filesDir, "custom_app_icon.svg")

    // the aliases are named after the code's package, which a debug build's app id doesn't share
    private fun componentOf(context: Context, icon: AppIcon) = ComponentName(context, "com.mochyy.mochymusic.${icon.alias}")

    private fun prefs(context: Context) = context.getSharedPreferences("app_icon", Context.MODE_PRIVATE)

    private const val Key = "icon"
    private const val CustomSvgShortcutId = "dezzy_custom_svg_shortcut"
    private const val KeyCustomSvgActive = "custom_svg_active"
    private const val KeyCustomSvgColor = "custom_svg_color"
    private const val KeyCustomSvgVersion = "custom_svg_version"
}
