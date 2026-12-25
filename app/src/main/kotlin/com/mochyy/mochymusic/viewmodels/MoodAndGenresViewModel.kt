// MoodAndGenresViewModel.kt

package com.mochyy.mochymusic.viewmodels

import com.mochyy.mochymusic.modules.graph.AppRoutes

import androidx.compose.runtime.mutableStateMapOf
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mochyy.mochymusic.backend.CatalogBackend
import com.mochyy.mochymusic.backend.ServiceIntegrationBackend
import com.mochyy.mochymusic.db.MusicDatabase
import com.mochyy.mochymusic.db.entities.Artist
import com.mochyy.mochymusic.db.entities.Song
import com.mochyy.mochymusic.module.catalog.BrowseResult
import com.mochyy.mochymusic.module.catalog.BrowseEndpoint
import com.mochyy.mochymusic.module.catalog.CatalogItem
import com.mochyy.mochymusic.module.catalog.MoodAndGenres
import com.mochyy.mochymusic.module.catalog.PlaylistItem
import com.mochyy.mochymusic.utils.reportException
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.launch
import javax.inject.Inject
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.i18n.appText

private object MoodCoverCache {
    @Volatile var language: String? = null
    val covers = mutableStateMapOf<String, List<String>>()
    val playlists = java.util.concurrent.ConcurrentHashMap<String, List<PlaylistItem>>()
    val requested = java.util.Collections.synchronizedSet(mutableSetOf<String>())
}

/** BrowseId prefix identifying categories supplied by an active ServiceIntegrationModule (Apple Music, Spotify, Navidrome). */
const val SERVICE_CATEGORY_PREFIX = "svc_cat:"

fun coverKey(browseId: String, params: String?): String = "$browseId|${params.orEmpty()}"

fun parseServiceCategoryQuery(browseId: String, fallbackTitle: String): String {
    val rest = browseId.removePrefix(SERVICE_CATEGORY_PREFIX)
    return rest.substringAfter(':', "").ifBlank { fallbackTitle }
}

private val DefaultCategoryPalette = longArrayOf(
    0xFFFA233BL, 0xFF5856D6L, 0xFF00C7BEL, 0xFFFF9500L,
    0xFFAF52DEL, 0xFF3478F6L, 0xFF30D158L, 0xFFFF2D55L,
)

@HiltViewModel
class MoodAndGenresViewModel
@Inject
constructor(
    private val database: MusicDatabase,
) : ViewModel() {
    val moodAndGenres = MutableStateFlow<List<MoodAndGenres>?>(null)
    val genreCovers = MutableStateFlow<Map<String, String>>(emptyMap())
    /** up to three covers of each one, for the fanned cards */
    val genreCoverLists = MutableStateFlow<Map<String, List<String>>>(emptyMap())
    /** the playlists found while looking for those covers */
    val genrePlaylists = MutableStateFlow<Map<String, List<PlaylistItem>>>(emptyMap())

    /** the personalised mixes ("Mixed for you"); stays empty when signed out */
    val mixes = MutableStateFlow<List<BrowseResult.Item>>(emptyList())
    /** mixes built from what the person really plays: top artists with their most played song */
    val historyMixes = MutableStateFlow<List<Pair<Artist, Song>>>(emptyList())
    private val gate = Semaphore(4)

    init {
        // browse follows the service search opens on, from the app graph's search stack
        val providerPrefFlow = AppRoutes.plan.map { AppRoutes.searchServiceId() }.distinctUntilChanged()

        viewModelScope.launch(Dispatchers.IO) {
            combine(
                providerPrefFlow,
                ServiceIntegrationBackend.stateVersion,
                CatalogBackend.isAvailable,
                CatalogBackend.contentLanguage,
            ) { _, _, avail, language -> avail to language }
                .collectLatest { (catalogAvailable, language) ->
                    if (MoodCoverCache.language != language) {
                        // the playlists kept with the covers are titled in the language before
                        MoodCoverCache.language = language
                        MoodCoverCache.playlists.clear()
                        MoodCoverCache.covers.clear()
                        MoodCoverCache.requested.clear()
                        genrePlaylists.value = emptyMap()
                    }
                    val activeMod = ServiceHomeProvider.activeSearchModule()
                    if (activeMod != null) {
                        val rawCategories = runCatching { activeMod.categories() }.getOrDefault(emptyList())
                        if (rawCategories.isNotEmpty()) {
                            val grouped = LinkedHashMap<String, MutableList<MoodAndGenres.Item>>()
                            rawCategories.forEachIndexed { idx, cat ->
                                val sectionTitle = cat.subtitle?.takeIf { it.isNotBlank() } ?: appText(R.string.txt_categories, activeMod.info.name)
                                val query = cat.query?.takeIf { it.isNotBlank() } ?: cat.title
                                val browseId = "$SERVICE_CATEGORY_PREFIX${activeMod.serviceId}:$query"
                                val color = cat.colorHex ?: DefaultCategoryPalette[idx % DefaultCategoryPalette.size]
                                val item = MoodAndGenres.Item(
                                    title = cat.title,
                                    stripeColor = color,
                                    endpoint = BrowseEndpoint(browseId = browseId),
                                )
                                grouped.getOrPut(sectionTitle) { mutableListOf() } += item
                                cat.artworkUrl?.takeIf { it.isNotBlank() }?.let { art ->
                                    MoodCoverCache.covers[coverKey(browseId, null)] = listOf(art)
                                }
                            }
                            moodAndGenres.value = grouped.map { (title, items) ->
                                MoodAndGenres(title = title, items = items)
                            }
                        } else {
                            moodAndGenres.value = emptyList()
                        }
                        return@collectLatest
                    }

                    if (!catalogAvailable) {
                        moodAndGenres.value = emptyList()
                        return@collectLatest
                    }

                    CatalogBackend
                        .moodAndGenres()
                        .onSuccess {
                            moodAndGenres.value = it
                        }.onFailure {
                            reportException(it)
                        }
                }
        }
    }

    init {
        viewModelScope.launch(Dispatchers.IO) {
            combine(CatalogBackend.isAvailable, CatalogBackend.contentLanguage) { available, _ -> available }.collectLatest { available ->
                if (available) CatalogBackend.browse("FEmusic_mixed_for_you").onSuccess { mixes.value = it.items }
            }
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

    fun requestCovers(browseId: String, params: String?) {
        val key = coverKey(browseId, params)
        MoodCoverCache.covers[key]?.let { urls ->
            if (key !in genreCovers.value) viewModelScope.launch(Dispatchers.IO) { cacheCovers(key, urls) }
            return
        }
        if (!MoodCoverCache.requested.add(key)) return

        if (browseId.startsWith(SERVICE_CATEGORY_PREFIX)) {
            val rest = browseId.removePrefix(SERVICE_CATEGORY_PREFIX)
            val serviceId = rest.substringBefore(':', "")
            val query = rest.substringAfter(':', "")
            if (serviceId.isBlank() || query.isBlank()) return
            viewModelScope.launch(Dispatchers.IO) {
                gate.withPermit {
                    val result = runCatching { ServiceIntegrationBackend.search(serviceId, query, limit = 6) }.getOrNull()
                    val urls = buildList {
                        result?.playlists.orEmpty().mapNotNullTo(this) { it.artworkUrl }
                        result?.albums.orEmpty().mapNotNullTo(this) { it.artworkUrl }
                        result?.tracks.orEmpty().mapNotNullTo(this) { it.artworkUrl }
                    }.filter { it.isNotBlank() }.distinct().take(3)
                    if (urls.isNotEmpty()) {
                        cacheCovers(key, urls)
                    } else {
                        MoodCoverCache.requested.remove(key)
                    }
                }
            }
            return
        }

        viewModelScope.launch(Dispatchers.IO) {
            gate.withPermit {
                CatalogBackend.browse(browseId, params)
                    .onSuccess { result ->
                        val urls = result.items
                            .asSequence()
                            .flatMap { it.items.asSequence() }
                            .mapNotNull(CatalogItem::thumbnail)
                            .distinct()
                            .take(3)
                            .toList()
                        MoodCoverCache.playlists[key] = result.items
                            .flatMap { it.items }
                            .filterIsInstance<PlaylistItem>()
                            .distinctBy { it.id }
                        if (urls.isNotEmpty()) {
                            cacheCovers(key, urls)
                        }
                    }
                    .onFailure {
                        MoodCoverCache.requested.remove(key)
                    }
            }
        }
    }

    private fun cacheCovers(key: String, urls: List<String>) {
        MoodCoverCache.covers[key] = urls
        val cover = urls.first()
        genreCovers.update { it + (key to cover) }
        genreCoverLists.update { it + (key to urls) }
        MoodCoverCache.playlists[key]?.let { found -> genrePlaylists.update { it + (key to found) } }
    }

}
