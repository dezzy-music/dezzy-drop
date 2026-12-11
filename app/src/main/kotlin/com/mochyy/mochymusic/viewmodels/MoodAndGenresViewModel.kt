// MoodAndGenresViewModel.kt

package com.mochyy.mochymusic.viewmodels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.music.innertube.YouTube
import com.mochyy.mochymusic.db.MusicDatabase
import com.mochyy.mochymusic.db.entities.Artist
import com.mochyy.mochymusic.db.entities.Song
import kotlinx.coroutines.flow.first
import android.content.Context
import com.music.innertube.pages.BrowseResult
import com.music.innertube.pages.MoodAndGenres
import com.mochyy.mochymusic.ui.screens.search.GenreCutout
import dagger.hilt.android.qualifiers.ApplicationContext
import com.mochyy.mochymusic.utils.reportException
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Collections
import javax.inject.Inject


@HiltViewModel
class MoodAndGenresViewModel
@Inject
constructor(
    @ApplicationContext private val context: Context,
    private val database: MusicDatabase,
) : ViewModel() {
    val moodAndGenres = MutableStateFlow<List<MoodAndGenres>?>(null)
    val genreCovers = MutableStateFlow<Map<String, String>>(emptyMap())
    /** the person cut out of each genre photo (file path), by the same key as genreCovers */
    val genreCutouts = MutableStateFlow<Map<String, String>>(emptyMap())

    /** the personalised mixes ("Mixed for you"); stays empty when signed out */
    val mixes = MutableStateFlow<List<BrowseResult.Item>>(emptyList())
    /** mixes built from what the person really plays: top artists with their most played song */
    val historyMixes = MutableStateFlow<List<Pair<Artist, Song>>>(emptyList())
    private val requestedKeys = Collections.synchronizedSet(mutableSetOf<String>())

    init {
        // on io: the page is parsed where it's read, and on the main thread that hitched the search tab opening
        viewModelScope.launch(Dispatchers.IO) {
            YouTube
                .moodAndGenres()
                .onSuccess {
                    moodAndGenres.value = it
                }.onFailure {
                    reportException(it)
                }
        }
    }

    init {
        viewModelScope.launch(Dispatchers.IO) {
            YouTube.browse("FEmusic_mixed_for_you", null).onSuccess { mixes.value = it.items }
        }
    }

    init {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val now = System.currentTimeMillis()
                var from = now - 86400000L * 30
                var artists = database.mostPlayedArtists(from, limit = 8, toTimeStamp = now).first()
                if (artists.size < 3) {
                    from = 0L
                    artists = database.mostPlayedArtists(from, limit = 8, toTimeStamp = now).first()
                }
                historyMixes.value = artists.mapNotNull { artist ->
                    database.mostPlayedSongsByArtist(artist.id, from, now).first().firstOrNull()?.let { artist to it }
                }
            }.onFailure { reportException(it) }
        }
    }

    fun requestGenreCover(browseId: String, params: String?) {
        val key = "$browseId|${params.orEmpty()}"
        if (!requestedKeys.add(key)) return
        viewModelScope.launch(Dispatchers.IO) {
            YouTube.browse(browseId, params).onSuccess { result ->
                val url = result.items.asSequence()
                    .flatMap { it.items.asSequence() }
                    .mapNotNull { it.thumbnail?.takeIf(String::isNotBlank) }
                    .firstOrNull()
                if (url != null) {
                    genreCovers.update { it + (key to url) }
                    GenreCutout.cut(context, url)?.let { path -> genreCutouts.update { it + (key to path) } }
                }
            }
        }
    }
}
