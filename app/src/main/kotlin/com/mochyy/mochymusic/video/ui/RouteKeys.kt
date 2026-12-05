// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.ui

import com.mochyy.mochymusic.video.ui.components.layout.navigation.DOWNLOADS_ROUTE
import com.mochyy.mochymusic.video.ui.components.layout.navigation.DOWNLOADS_TAB_ROUTE
import com.mochyy.mochymusic.video.ui.components.layout.navigation.LOCAL_MEDIA_ROUTE
import com.mochyy.mochymusic.video.ui.components.layout.navigation.LOCAL_MEDIA_TAB_ROUTE
import com.mochyy.mochymusic.video.ui.screens.recap.RecapRoutes
import com.mochyy.mochymusic.video.ui.screens.search.SEARCH_ROUTE_PATTERN
import com.mochyy.mochymusic.video.ui.screens.settings.wellbeing.TIMES_UP_ROUTE

private val ROUTE_KEYS: Map<String, String> =
    mapOf(
        "home" to "home",
        TIMES_UP_ROUTE to TIMES_UP_ROUTE,
        "notifications" to "notifications",
        SHORTS_ROUTE_PATTERN to SHORTS_ROUTE_KEY,
        "subscriptions" to "subscriptions",
        "library" to "library",
        SEARCH_ROUTE_PATTERN to "search",
        "categories" to "categories",
        "settings?target={target}" to "settings",
        RecapRoutes.STATS to "recap",
        RecapRoutes.STORY to "recap_story",
        "channel?url={channelUrl}" to "channel",
        "history" to "history",
        "playlists?kind={kind}" to "playlists",
        "playlist/{playlistId}" to "playlist",
        "savedShorts" to "savedShorts",
        "notes" to "notes",
        LOCAL_MEDIA_ROUTE to LOCAL_MEDIA_ROUTE,
        "youtube_browse/{browseId}?params={params}" to "youtube_browse",
        DOWNLOADS_ROUTE to DOWNLOADS_ROUTE,
        DOWNLOADS_TAB_ROUTE to DOWNLOADS_TAB_ROUTE,
        LOCAL_MEDIA_TAB_ROUTE to LOCAL_MEDIA_TAB_ROUTE,
    )

/**
 * The shell's key for the screen at [route], or null for screens that leave the key as it was: an
 * artist, album or player page keeps the key of the page that opened it, as it always has.
 */
internal fun routeKeyFor(route: String?): String? = route?.let(ROUTE_KEYS::get)
