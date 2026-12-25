package com.mochyy.mochymusic.movies

import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.ui.theme.MochyTheme
import com.mochyy.mochymusic.ui.theme.AppPalette
import com.mochyy.mochymusic.constants.LightCardBorderKey
import com.mochyy.mochymusic.constants.LightWarmPaperKey
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.remember
import com.lagradost.cloudstream3.ui.StreamSkin
import com.mochyy.mochymusic.constants.DarkModeKey
import com.mochyy.mochymusic.constants.PureBlackKey
import com.mochyy.mochymusic.modules.skin.ActiveSkin
import com.mochyy.mochymusic.ui.player.rememberFallbackBlurredImage
import com.mochyy.mochymusic.ui.screens.Screens
import com.mochyy.mochymusic.ui.screens.settings.modules.ModuleAppBackground
import com.mochyy.mochymusic.ui.theme.CustomBackgroundOverlay
import com.mochyy.mochymusic.ui.theme.CustomBackgroundStore
import com.mochyy.mochymusic.utils.dataStore
import com.mochyy.mochymusic.utils.get
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import androidx.core.content.ContextCompat
import com.mochyy.mochymusic.utils.AppIcons
import java.io.File

// same stored name as ProfileStore's local cover (the banner is only ever changed in Music)
private val StreamCoverKey = androidx.datastore.preferences.core.stringPreferencesKey("profileCoverImage")

private fun asImageUri(value: String?): String? = value?.takeIf { it.isNotBlank() }?.let {
    if (it.contains("://")) it else Uri.fromFile(File(it)).toString()
}

internal fun installStreamSkin() {
    StreamSkin.profile = { context ->
        StreamSkin.Profile(
            name = context.dataStore[com.mochyy.mochymusic.constants.UsernameKey],
            image = asImageUri(context.dataStore[com.mochyy.mochymusic.constants.ProfilePicUriKey]),
            banner = asImageUri(context.dataStore[StreamCoverKey]),
        )
    }
    StreamSkin.profileUpdates = { context ->
        context.applicationContext.dataStore.data.map { prefs ->
            StreamSkin.Profile(
                name = prefs[com.mochyy.mochymusic.constants.UsernameKey],
                image = asImageUri(prefs[com.mochyy.mochymusic.constants.ProfilePicUriKey]),
                banner = asImageUri(prefs[StreamCoverKey]),
            )
        }.distinctUntilChanged()
    }
    StreamSkin.appearance = ::streamAppearance
    StreamSkin.background = { activity, cover ->
        CustomBackgroundStore.init(activity.applicationContext)
        ComposeView(activity).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                val artwork by cover.collectAsState()
                StreamBackground(artwork)
            }
        }
    }
}

private fun streamPalette(context: Context): AppPalette {
    val dark = when (context.dataStore[DarkModeKey]) {
        "ON" -> true
        "OFF" -> false
        else -> context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
    }
    // the same palette Dezzy's own screens use (MainActivity -> MochyTheme), never colors of our own
    return AppPalette.create(
        darkTheme = dark,
        pureBlack = dark && context.dataStore[PureBlackKey] == true,
        warmPaper = context.dataStore[LightWarmPaperKey] ?: true,
        cardBorder = context.dataStore[LightCardBorderKey] ?: true,
    )
}

private fun streamAppearance(context: Context): StreamSkin.Appearance {
    val p = streamPalette(context)
    return StreamSkin.Appearance(
        dark = p.isDark,
        pureBlack = p.pureBlack,
        text = p.primary.toArgb(),
        glass = p.chromeGlass.copy(alpha = 0.82f).toArgb(),
        pillBg = p.pillActiveBg.toArgb(),
        pillText = p.pillActiveText.toArgb(),
        mark = AppIcons.markChangeFlow(context)
            .distinctUntilChanged()
            .map {
                val brand = AppIcons.brandMark(context, sizePx = 192)
                val bmp = brand.bitmap
                if (bmp != null) {
                    android.graphics.drawable.BitmapDrawable(context.resources, bmp)
                } else {
                    ContextCompat.getDrawable(context, brand.resId)
                }
            },
    )
}

@Composable
internal fun StreamBackground(artwork: String?) {
    val context = LocalContext.current
    val palette = remember { streamPalette(context) }
    val background by CustomBackgroundStore.config.collectAsState()
    val route = Screens.Videos.route
    val module = ActiveSkin.appBackground
    val showModule = module != null &&
        (module.background.screens.isEmpty() || route in module.background.screens)
    val showCustom = background.enabled && !background.localFilePath.isNullOrBlank()
    MochyTheme(
        darkTheme = palette.isDark,
        pureBlack = palette.pureBlack,
        warmPaper = palette.warmPaper,
        cardBorder = palette.cardBorder,
    ) {
        val page = palette.page
        Box(Modifier.fillMaxSize().background(page)) {
            if (showCustom || showModule) {
                // exactly what Dezzy draws behind its own screens: the user's blur, focus, scrim and
                // breathing settings all live inside these two, so no extra veil on top
                ModuleAppBackground(currentRoute = route)
                CustomBackgroundOverlay(isMusicPlaying = { false })
            } else if (artwork != null && !palette.pureBlack) {
                // no wallpaper: the first cover, blurred, melting into the page color like Home's hero
                StreamArtwork(artwork)
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
                    0f to page.copy(alpha = 0.55f),
                    0.45f to page.copy(alpha = 0.45f),
                    0.8f to page,
                    1f to page,
                )))
            }
        }
    }
}

@Composable
internal fun StreamArtwork(artwork: String, modifier: Modifier = Modifier) {
    val nativeBlur = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val model = if (nativeBlur) artwork else rememberFallbackBlurredImage(artwork, 52f)
    val blur = if (nativeBlur) Modifier.blur(52.dp) else Modifier
    AsyncImage(model, null, modifier.fillMaxSize().then(blur), contentScale = ContentScale.Crop)
}
