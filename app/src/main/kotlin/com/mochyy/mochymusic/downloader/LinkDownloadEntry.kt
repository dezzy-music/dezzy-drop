// Ported from Seal (github.com/JunkFood02/Seal), GPL-3.0, adapted for Dezzy.
// The doors into the downloader: the route, share and clipboard links, the bottom progress pill and the
// "before you download" sheet host. The engine and screens live in the seal package.
package com.mochyy.mochymusic.downloader

import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.mochyy.mochymusic.LocalPlayerAwareWindowInsets
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.downloader.seal.SealDownloadSheet
import com.mochyy.mochymusic.downloader.seal.SealDownloader
import com.mochyy.mochymusic.downloader.seal.SealEngine
import com.mochyy.mochymusic.downloader.seal.SealHost
import com.mochyy.mochymusic.downloader.seal.SealKeys
import com.mochyy.mochymusic.downloader.seal.SealPrefs
import com.mochyy.mochymusic.downloader.seal.SealPublisher
import com.mochyy.mochymusic.downloader.seal.SealRouter
import com.mochyy.mochymusic.downloader.seal.SealState
import com.mochyy.mochymusic.downloader.seal.SealSwitchRow
import com.mochyy.mochymusic.downloader.seal.SealUrls
import com.mochyy.mochymusic.downloader.seal.active
import com.mochyy.mochymusic.ui.component.LocalBottomSheetPageState
import com.mochyy.mochymusic.ui.component.SkeletonMark
import com.mochyy.mochymusic.ui.theme.AppThemeState
import com.mochyy.mochymusic.ui.theme.CircleShape
import com.mochyy.mochymusic.ui.theme.lookFill
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

internal const val LinkDownloadsRoute = "library/link_downloads"

/** Old name kept: other screens and the local video import still keep their small flags here. */
internal fun linkDownloadPrefs(context: Context) = context.getSharedPreferences("link-downloads", Context.MODE_PRIVATE)

internal suspend fun importPickedVideo(context: Context, source: Uri): Uri = SealPublisher.importPickedVideo(context, source)

private val ClipboardSites = listOf(
    "youtube.com", "youtu.be", "tiktok.com", "instagram.com", "facebook.com", "fb.watch",
    "x.com", "twitter.com", "pinterest.com", "pin.it", "reddit.com", "vimeo.com", "dailymotion.com",
    "pornhub.com", "xvideos.com", "xnxx.com", "xhamster.com", "redtube.com", "youporn.com", "spankbang.com",
    "eporner.com", "tube8.com", "tnaflix.com", "txxx.com", "hellporno.com", "xxxymovies.com",
)

private fun offerFromClipboard(url: String): Boolean {
    val host = SealUrls.host(url)
    return ClipboardSites.any { host == it || host.endsWith(".$it") }
}

internal object LinkDownloadOpener {
    data class Open(val url: String, val fromClipboard: Boolean)
    val pending = MutableStateFlow<Open?>(null)

    fun share(text: String): Boolean {
        val links = SealUrls.findAll(text).distinct()
        if (links.isEmpty()) return false
        pending.value = Open(links.joinToString("\n"), false)
        return true
    }

    fun clipboard(context: Context) {
        SealPrefs.init(context)
        if (!SealPrefs.getBoolean(SealKeys.SUGGEST_CLIPBOARD) || pending.value != null) return
        val clipboard = context.getSystemService(ClipboardManager::class.java)
        val text = clipboard.primaryClip?.run { if (itemCount > 0) getItemAt(0).text else null } ?: return
        val url = SealUrls.first(text.toString()) ?: return
        if (!offerFromClipboard(url)) return
        val prefs = linkDownloadPrefs(context)
        val key = "offered:" + java.util.UUID.nameUUIDFromBytes(url.toByteArray())
        if (prefs.getBoolean(key, false)) return
        prefs.edit().putBoolean(key, true).apply()
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch { SealEngine.warmUp(context) }
        pending.value = Open(url, true)
    }
}

@Composable
internal fun LinkDownloadHost(navController: NavController, enabled: Boolean, showProgress: Boolean) {
    val context = LocalContext.current
    val sheet = LocalBottomSheetPageState.current
    val pending by LinkDownloadOpener.pending.collectAsStateWithLifecycle()
    val items by SealDownloader.items.collectAsStateWithLifecycle()
    val openScreen by SealRouter.openScreen.collectAsStateWithLifecycle()
    var sheetOpen by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { SealDownloader.init(context) }
    LaunchedEffect(pending, enabled, sheetOpen) {
        val request = pending ?: return@LaunchedEffect
        if (!enabled || sheetOpen) return@LaunchedEffect
        LinkDownloadOpener.pending.value = null
        sheetOpen = true
        sheet.show(onClosed = { sheetOpen = false }) {
            SealDownloadSheet(request.url, onDismiss = { sheet.dismiss() })
        }
    }
    LaunchedEffect(openScreen) {
        if (openScreen) {
            SealRouter.openScreen.value = false
            navController.navigate(LinkDownloadsRoute) { launchSingleTop = true }
        }
    }

    val active = items.filter { it.state.active }
    if (enabled && showProgress && active.isNotEmpty()) {
        val running = active.mapNotNull { it.state as? SealState.Running }
        val percent = if (running.isEmpty()) 0 else (running.map { it.progress.coerceAtLeast(0f) }.average() * 100).toInt()
        val p = AppThemeState.palette
        Box(
            Modifier.fillMaxSize().windowInsetsPadding(LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Bottom)),
            contentAlignment = Alignment.BottomCenter,
        ) {
            Row(
                Modifier.padding(bottom = 8.dp).clip(CircleShape).lookFill(p.card, CircleShape)
                    .clickable { navController.navigate(LinkDownloadsRoute) { launchSingleTop = true } }
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                SkeletonMark(modifier = Modifier.size(18.dp), color = p.accent, progress = { percent / 100f })
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.seal_progress_pill, active.size, percent), color = p.primary, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
internal fun ClipboardDownloadToggle() {
    val context = LocalContext.current
    SealPrefs.init(context)
    SealSwitchRow(
        stringResource(R.string.seal_suggest_links), stringResource(R.string.seal_suggest_links_hint),
        SealPrefs.getBoolean(SealKeys.SUGGEST_CLIPBOARD), { SealPrefs.putBoolean(SealKeys.SUGGEST_CLIPBOARD, it) },
        Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
    )
}

@Composable
internal fun LinkDownloadsScreen(navController: NavController) {
    SealHost(navController)
}
