// Ported from Seal (github.com/JunkFood02/Seal), GPL-3.0, adapted for Dezzy.
// Seal moves between its download pages with a NavHost. Dezzy's downloader is one route with its own small
// page stack, so the app's navigation does not need to know about every page.
package com.mochyy.mochymusic.downloader.seal

import androidx.compose.runtime.mutableStateListOf
import kotlinx.coroutines.flow.MutableStateFlow

/** What the "exact format" page needs. */
data class SealFormatsRequest(
    val url: String,
    val info: VideoInfo,
    val preferences: DownloadPreferences,
    val playlistIndex: Int? = null,
    val playlistUrl: String = "",
)

/** What the playlist page needs. */
data class SealPlaylistRequest(val url: String, val result: PlaylistResult, val preferences: DownloadPreferences)

sealed interface SealPage {
    data object Home : SealPage
    data object Settings : SealPage
    data object Folders : SealPage
    data object FormatSettings : SealPage
    data object Network : SealPage
    data object Cookies : SealPage
    data object Sponsor : SealPage
    data object Subtitles : SealPage
    data object Templates : SealPage
    data class TemplateEdit(val id: Int) : SealPage
    data class CookieEdit(val id: Int) : SealPage
    data class WebLogin(val profile: CookieProfile) : SealPage
    data class Log(val taskId: String?) : SealPage
    data class Formats(val request: SealFormatsRequest) : SealPage
    data class Playlist(val request: SealPlaylistRequest) : SealPage
}

object SealRouter {
    val stack = mutableStateListOf<SealPage>(SealPage.Home)

    /** True when something outside the downloader screen asked it to open. */
    val openScreen = MutableStateFlow(false)

    val current: SealPage get() = stack.last()

    fun push(page: SealPage) {
        stack.add(page)
    }

    /** Leaves the current page; false when already at the home page. */
    fun pop(): Boolean {
        if (stack.size <= 1) return false
        stack.removeAt(stack.lastIndex)
        return true
    }

    /** Opens a page from outside (the sheet) and asks the host to show the downloader screen. */
    fun open(page: SealPage) {
        stack.removeAll { it !is SealPage.Home }
        stack.add(page)
        openScreen.value = true
    }

    fun reset() {
        stack.removeAll { it !is SealPage.Home }
    }
}
