package com.lagradost.cloudstream3.ui.home

import android.content.Context
import com.lagradost.cloudstream3.APIHolder

/** One included extension that is turned on, as the Stream home shows it. */
class HomeExtensionChip(
    val name: String,
    /** the providers (MainAPI names) this extension brought; empty when none is installed yet */
    val apiNames: List<String>,
    /** true when its repository did not answer a quick check */
    val failed: Boolean,
)

class HomeExtensionsTexts(
    val all: String,
    val cardTitle: String,
    val cardBody: String,
    val cardOk: String,
    val down: (String) -> String,
)

/**
 * Set by the host. With no bridge, or with no included extension turned on, the home shows
 * nothing extra: no chips, no first-time card, no warning.
 */
interface HomeExtensionsBridge {
    fun texts(context: Context): HomeExtensionsTexts
    suspend fun chips(context: Context): List<HomeExtensionChip>
    fun cardPending(context: Context): Boolean
    fun markCardSeen(context: Context)
}

object HomeExtensions {
    @Volatile
    var bridge: HomeExtensionsBridge? = null

    /** Providers whose plugin file lives in one of these repository folders. */
    fun apiNamesFor(folders: List<String>): List<String> =
        APIHolder.apis.filter { api -> api.sourcePlugin?.let { path -> folders.any { it in path } } == true }
            .map { it.name }.distinct()
}
