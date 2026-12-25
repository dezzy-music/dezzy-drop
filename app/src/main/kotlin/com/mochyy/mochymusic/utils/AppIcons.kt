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
import kotlin.math.roundToInt

// To add a new icon family: add one entry to [AppIconFamily] (plus its presets and
// manifest alias), then fill every exhaustive `when` below (no `else` branches so the
// compiler refuses to build if a mark, color art, or splash is forgotten).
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
    Anime,
    CustomSvg,
}

/**
 * Single model representing the user's currently chosen brand mark.
 * Use [AppIcons.brandMark] everywhere (notifications, headers, TVs, launch intro).
 */
data class BrandMark(
    @DrawableRes val resId: Int,
    /** Non-null when a custom SVG is active; callers should prefer this over [resId]. */
    val bitmap: Bitmap?,
    /** Monotonic tag that changes whenever the icon family, preset, or imported SVG changes. */
    val version: Long,
    val kind: AppMarkKind,
)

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
            name = "Star1",
            alias = "IconStar1",
            family = AppIconFamily.Star,
            foreground = R.drawable.ic_app_fg_star_1,
            background = R.color.app_icon_bg_1,
            label = R.string.app_icon_palette_1,
        )

        private val dPlayPresets: List<AppIcon> = listOf(
            // the first icon the app had, still saved under that name
            AppIcon("Default", "IconDefault", AppIconFamily.DPlay, R.drawable.ic_app_fg_d_0, R.color.app_icon_bg_0, R.string.app_icon_palette_0),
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
            Default,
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

    private data class SvgCacheKey(
        val kind: String,
        val sizePx: Int,
        val tintWhite: Boolean,
        val version: Long,
    )

    private val svgCacheLock = Any()

    @Volatile
    private var svgTextVersion: Long = -1L

    @Volatile
    private var cachedSvgText: String? = null

    /** Unified bitmap cache keyed by (kind, size, tint, version); wiped whenever version changes. */
    private val svgBitmapCache = HashMap<SvgCacheKey, Bitmap>()

    @Volatile
    private var cacheEpochVersion: Long = -1L

    private fun clearBitmapCacheIfVersionChanged(version: Long) {
        if (cacheEpochVersion != version) {
            svgBitmapCache.clear()
            cacheEpochVersion = version
        }
    }

    private fun markTagOf(sp: SharedPreferences): Long =
        (sp.getLong(KeyCustomSvgVersion, 0L) shl 2) +
            (if (sp.getBoolean(KeyCustomSvgActive, false)) 1L else 0L) +
            (sp.getString(Key, null)?.hashCode()?.toLong() ?: 0L) * 31L +
            (sp.getString(KeyCustomSvgColor, null)?.hashCode()?.toLong() ?: 0L) * 131L

    /** Single source of truth for the active brand mark (family or custom SVG) and its version tag. */
    fun brandMark(context: Context, sizePx: Int = smallMarkPx(context)): BrandMark {
        val sp = prefs(context)
        val kind = activeMarkKind(context)
        val resId = smallIconRes(context)
        val bmp = if (kind == AppMarkKind.CustomSvg) smallIconBitmap(context, sizePx = sizePx) else null
        return BrandMark(resId = resId, bitmap = bmp, version = markTagOf(sp), kind = kind)
    }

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

    fun activeMarkKind(context: Context): AppMarkKind =
        if (isCustomSvgActive(context)) {
            AppMarkKind.CustomSvg
        } else {
            when (current(context).family) {
                AppIconFamily.DPlay -> AppMarkKind.DPlay
                AppIconFamily.Star -> AppMarkKind.Star
                AppIconFamily.Anime -> AppMarkKind.Anime
            }
        }

    /** Monochrome brand mark drawable for video headers, notifications, and TVs (exhaustive, no else). */
    @DrawableRes
    fun videoMarkRes(context: Context): Int = smallIconFor(current(context))

    @DrawableRes
    fun smallIconFor(icon: AppIcon): Int = when (icon.family) {
        AppIconFamily.DPlay -> R.drawable.small_icon_d
        AppIconFamily.Star -> R.drawable.small_icon_star
        AppIconFamily.Anime -> R.drawable.small_icon_anime
    }

    @DrawableRes
    fun smallIconRes(context: Context): Int = smallIconFor(current(context))

    /** the status bar draws its icons at 24dp, some makers a bit larger: this gives each screen all the dots it can show */
    private fun smallMarkPx(context: Context): Int =
        (32 * context.resources.displayMetrics.density).roundToInt().coerceIn(72, 144)

    /** The full quality mark every size is made from; drawing it is the slow part, so it is kept. */
    private fun monoMaster(context: Context, version: Long): Bitmap? {
        val key = SvgCacheKey("master", 0, true, version)
        synchronized(svgCacheLock) {
            clearBitmapCacheIfVersionChanged(version)
            svgBitmapCache[key]?.let { return it }
        }
        val svgText = loadSanitizedSvg(context) ?: return null
        val rendered = CustomSvgRenderer.renderMonoMaster(svgText)
        synchronized(svgCacheLock) {
            clearBitmapCacheIfVersionChanged(version)
            svgBitmapCache[key] = rendered
        }
        return rendered
    }

    fun smallIconBitmap(context: Context, sizePx: Int = smallMarkPx(context)): Bitmap? {
        if (!isCustomSvgActive(context)) return null
        val version = prefs(context).getLong(KeyCustomSvgVersion, 0L)
        val key = SvgCacheKey("notif", sizePx, true, version)
        synchronized(svgCacheLock) {
            clearBitmapCacheIfVersionChanged(version)
            svgBitmapCache[key]?.let { return it }
        }
        val master = monoMaster(context, version) ?: return null
        val rendered = CustomSvgRenderer.fitMono(master, sizePx = sizePx, paddingFraction = 0.08f)
        synchronized(svgCacheLock) {
            clearBitmapCacheIfVersionChanged(version)
            svgBitmapCache[key] = rendered
        }
        return rendered
    }

    fun customSvgColorBitmap(context: Context, sizePx: Int = 192, color: AppIconColor? = customSvgColor(context)): Bitmap? {
        val version = prefs(context).getLong(KeyCustomSvgVersion, 0L)
        val tintWhite = color?.pale != true
        val key = SvgCacheKey("color", sizePx, tintWhite, version)
        synchronized(svgCacheLock) {
            clearBitmapCacheIfVersionChanged(version)
            svgBitmapCache[key]?.let { return it }
        }
        val svgText = loadSanitizedSvg(context) ?: return null
        val rendered = CustomSvgRenderer.renderColorBitmap(
            sanitizedSvg = svgText,
            sizePx = sizePx,
            paddingFraction = 0.14f,
            tintDarkMonoWhite = tintWhite,
        )
        synchronized(svgCacheLock) {
            clearBitmapCacheIfVersionChanged(version)
            svgBitmapCache[key] = rendered
        }
        return rendered
    }

    fun customSvgMonoBitmap(context: Context, sizePx: Int = 192): Bitmap? {
        val version = prefs(context).getLong(KeyCustomSvgVersion, 0L)
        val key = SvgCacheKey("mono", sizePx, true, version)
        synchronized(svgCacheLock) {
            clearBitmapCacheIfVersionChanged(version)
            svgBitmapCache[key]?.let { return it }
        }
        val master = monoMaster(context, version) ?: return null
        val rendered = CustomSvgRenderer.fitMono(master, sizePx = sizePx, paddingFraction = 0.06f)
        synchronized(svgCacheLock) {
            clearBitmapCacheIfVersionChanged(version)
            svgBitmapCache[key] = rendered
        }
        return rendered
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

    /**
     * Single source of truth for TVs (Roku & Chromecast): returns the current monochrome
     * brand mark (including custom SVG or Anime) encoded as PNG bytes with its version tag.
     */
    fun activeMarkPngBytes(context: Context, sizePx: Int = 192): Pair<ByteArray, Long>? {
        val sp = prefs(context)
        val version = markTagOf(sp)
        val bmp = activeMarkBitmap(context, sizePx = sizePx) ?: return null
        val out = java.io.ByteArrayOutputStream()
        return if (bmp.compress(Bitmap.CompressFormat.PNG, 100, out) && out.size() > 0) {
            out.toByteArray() to version
        } else {
            null
        }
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
            val emitCurrent = { trySend(markTagOf(sp)) }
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
        invalidateSvgCache()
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
            // Android SplashScreen only accepts a static @StyleRes theme (not a runtime SVG bitmap).
            // Use the neutral starting theme so the launcher never flashes the wrong preset icon.
            isCustomSvgActive(activity) -> R.style.Theme_App_Starting
            icon.family == AppIconFamily.Anime -> R.style.Theme_App_Starting_Icon
            icon.family == AppIconFamily.Star -> R.style.Theme_App_Starting
            icon.family == AppIconFamily.DPlay -> R.style.Theme_App_Starting_D
            else -> R.style.Theme_App_Starting
        }
        runCatching { activity.splashScreen.setSplashScreenTheme(theme) }
    }

    /** switches the launcher to [icon]; the launcher redraws it on its own time, a few seconds on some phones */
    fun apply(context: Context, icon: AppIcon) {
        val nextVersion = System.currentTimeMillis()
        invalidateSvgCache()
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
        if (cachedSvgText != null && svgTextVersion == version) return cachedSvgText
        return runCatching {
            val sanitized = CustomSvgRenderer.sanitizeSvg(file.readText(Charsets.UTF_8))
            // ensure it still parses cleanly
            CustomSvgRenderer.parse(sanitized)
            cachedSvgText = sanitized
            svgTextVersion = version
            sanitized
        }.getOrNull()
    }

    private fun invalidateSvgCache() {
        synchronized(svgCacheLock) {
            cachedSvgText = null
            svgTextVersion = -1L
            cacheEpochVersion = -1L
            svgBitmapCache.clear()
        }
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
