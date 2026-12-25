package com.mochyy.mochymusic.core.updater

import com.mochyy.mochymusic.R

// the icons a news pack may name, anything else shows a check. design/novedades/empaquetar.py reads these names
internal val NewsIcons: Map<String, Int> = mapOf(
    "grid_view" to R.drawable.grid_view,
    "playlist_add" to R.drawable.playlist_add,
    "language" to R.drawable.language,
    "graphic_eq" to R.drawable.graphic_eq,
    "lyrics" to R.drawable.lyrics,
    "cast" to R.drawable.cast,
    "check" to R.drawable.check,
    "search_outline" to R.drawable.search_outline,
    "download" to R.drawable.download,
    "palette" to R.drawable.palette,
    "favorite" to R.drawable.favorite,
    "mic" to R.drawable.mic,
    "sparks" to R.drawable.sparks,
    "settings" to R.drawable.settings,
)

internal fun newsIconRes(name: String?): Int = NewsIcons[name] ?: R.drawable.check

// the pages a news row may open, "library" is a key and not a route
internal val NewsOpenKeys = setOf("customisation_settings", "library", "general_settings")

internal fun newsRoute(key: String?): String? = when (key) {
    "customisation_settings" -> "customisation_settings"
    "general_settings" -> "general_settings"
    "library" -> com.mochyy.mochymusic.ui.screens.Screens.Library.route
    else -> null
}
