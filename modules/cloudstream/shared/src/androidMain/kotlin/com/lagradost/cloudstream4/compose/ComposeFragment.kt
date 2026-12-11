package com.lagradost.cloudstream4.compose

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.Color
import com.lagradost.cloudstream4.theme.CloudStreamThemeMode
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.ViewCompositionStrategy
import com.lagradost.cloudstream4.rememberAppSettings
import com.lagradost.cloudstream4.theme.CloudStreamTheme
import com.lagradost.cloudstream4.theme.perfToColor
import com.lagradost.cloudstream4.theme.perfToMode
import com.mihon.presentation.LocalBackPress
import com.mihon.presentation.settings.collectAsState

/** Backwards compatible fragment for compose, before we switch entirely to compose navigation */
fun Screen.createComposeView(
    inflater: LayoutInflater,
    container: ViewGroup?,
    savedInstanceState: Bundle?,
): View = ComposeView(inflater.context).apply {
    setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
    setContent {
        CloudStreamThemeAppSettings(this@createComposeView::Content)
    }
}

@Composable
fun CloudStreamThemeAppSettings(content: @Composable () -> Unit) {
    val settings = rememberAppSettings()
    val mode by settings.ui.theme.collectAsState()
    val primaryColor by settings.ui.primaryColor.collectAsState()
    val layout by settings.ui.layout.collectAsState()
    val layoutFlag = DeviceLayout.layoutToFlag(LocalContext.current, layout)

    val hostDark = AndroidStreamAppearance.dark
    val hostMode = when (hostDark) {
        true -> if (AndroidStreamAppearance.pureBlack) CloudStreamThemeMode.Amoled else CloudStreamThemeMode.Dark
        false -> CloudStreamThemeMode.Light
        null -> perfToMode(mode)
    }
    CloudStreamTheme(
        mode = hostMode,
        primaryColor = perfToColor(primaryColor),
    ) {
        val backDispatcher = checkNotNull(LocalOnBackPressedDispatcherOwner.current) {
            "No OnBackPressedDispatcherOwner was provided via LocalOnBackPressedDispatcherOwner"
        }.onBackPressedDispatcher

        CompositionLocalProvider(
            LocalBackPress provides backDispatcher::onBackPressed,
            DeviceLayout.LocalLayout provides layoutFlag
        ) {
            if (hostDark == null) {
                content()
            } else {
                val colors = MaterialTheme.colorScheme
                val glass = if (hostDark) Color(0xDA191719) else Color(0xEAF9F6F8)
                val foreground = if (hostDark) Color.White else Color(0xFF151515)
                MaterialTheme(
                    colorScheme = colors.copy(
                        primary = foreground,
                        onPrimary = if (hostDark) Color.Black else Color.White,
                        background = glass,
                        surface = glass,
                        surfaceContainer = glass,
                        surfaceVariant = foreground.copy(alpha = 0.10f),
                        outlineVariant = Color.Transparent,
                    ),
                    content = content,
                )
            }
        }
    }
}

// Host override for the XML activity and every Compose fragment in it.
object AndroidStreamAppearance {
    var dark: Boolean? by androidx.compose.runtime.mutableStateOf(null)
    var pureBlack: Boolean by androidx.compose.runtime.mutableStateOf(false)
}
