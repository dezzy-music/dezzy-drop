// GenreDescriptions.kt

package com.mochyy.mochymusic.ui.screens.search

import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.i18n.appText

private val Descriptions: Map<String, Int> = mapOf(
    "chill" to R.string.txt_genre_desc_chill,
    "commute" to R.string.txt_genre_desc_commute,
    "energize" to R.string.txt_genre_desc_energize,
    "feel good" to R.string.txt_genre_desc_feel_good,
    "focus" to R.string.txt_genre_desc_focus,
    "gaming" to R.string.txt_genre_desc_gaming,
    "party" to R.string.txt_genre_desc_party,
    "romance" to R.string.txt_genre_desc_romance,
    "sad" to R.string.txt_genre_desc_sad,
    "sleep" to R.string.txt_genre_desc_sleep,
    "workout" to R.string.txt_genre_desc_workout,
    "african" to R.string.txt_genre_desc_african,
    "arabic" to R.string.txt_genre_desc_arabic,
    "blues" to R.string.txt_genre_desc_blues,
    "bollywood & indian" to R.string.txt_genre_desc_bollywood_indian,
    "country" to R.string.txt_genre_desc_country,
    "dance & electronic" to R.string.txt_genre_desc_dance_electronic,
    "decades" to R.string.txt_genre_desc_decades,
    "family" to R.string.txt_genre_desc_family,
    "folk & acoustic" to R.string.txt_genre_desc_folk_acoustic,
    "hip hop" to R.string.txt_genre_desc_hip_hop,
    "indie & alternative" to R.string.txt_genre_desc_indie_alternative,
    "j-pop" to R.string.txt_genre_desc_j_pop,
    "jazz" to R.string.txt_genre_desc_jazz,
    "k-pop" to R.string.txt_genre_desc_k_pop,
    "latin" to R.string.txt_genre_desc_latin,
    "metal" to R.string.txt_genre_desc_metal,
    "pop" to R.string.txt_genre_desc_pop,
    "r&b & soul" to R.string.txt_genre_desc_r_b_soul,
    "reggae" to R.string.txt_genre_desc_reggae,
    "rock" to R.string.txt_genre_desc_rock,
    "soundtracks & musicals" to R.string.txt_genre_desc_soundtracks_musicals,
)

fun genreDescription(title: String): String {
    if (title.isBlank()) return ""
    val key = title.lowercase()
        .replace("&amp;", "&")
        .replace("-", " ")
        .replace(Regex("\\s+"), " ")
        .trim()

    Descriptions[key]?.let { return appText(it) }

    Descriptions.entries
        .firstOrNull { (candidate, _) -> key.startsWith(candidate) || candidate.startsWith(key) }
        ?.let { return appText(it.value) }

    return appText(R.string.txt_featured_playlists_albums_and_artists, title)
}
