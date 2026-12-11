package com.mochyy.mochymusic.musicmap

import android.content.Context
import com.mochyy.mochymusic.backend.CatalogBackend
import com.mochyy.mochymusic.module.catalog.SearchFilter
import com.mochyy.mochymusic.module.catalog.SongItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import timber.log.Timber
import java.io.File
import java.text.Normalizer
import java.util.concurrent.ConcurrentHashMap

/**
 * Normaliza títulos y artistas para unir Apple Music con kworb, y resuelve el `videoId`
 * de YouTube Music (solo canciones, nunca videos) guardándolo en caché para no repetir búsquedas.
 */
internal object ChartSongMatcher {
    private const val TAG = "ChartSongMatcher"
    private val ACCENTS_REGEX = Regex("\\p{M}+")
    private val PARENS_REGEX = Regex("""\([^)]*\)|\[[^\]]*]""")
    private val SUFFIX_REGEX = Regex("""\s+-\s+(remix|live|acoustic|radio edit|version.*)$""")
    private val NON_ALNUM_REGEX = Regex("""[^a-z0-9]+""")

    private val memoryCache = ConcurrentHashMap<String, String>()
    @Volatile private var loadedFromDisk = false

    private fun cacheFile(context: Context): File {
        val dir = File(context.filesDir, "music_map")
        if (!dir.exists()) dir.mkdirs()
        return File(dir, "matched_videos.json")
    }

    fun normalizeTitle(title: String): String {
        val noAccents = stripAccents(title.lowercase())
        val noParens = PARENS_REGEX.replace(noAccents, " ")
        val noSuffix = SUFFIX_REGEX.replace(noParens.trim(), " ")
        return NON_ALNUM_REGEX.replace(noSuffix, " ").trim()
    }

    fun normalizeArtist(artist: String): String {
        val noAccents = stripAccents(artist.lowercase())
        val noParens = PARENS_REGEX.replace(noAccents, " ")
        return NON_ALNUM_REGEX.replace(noParens, " ").trim()
    }

    fun matchKey(artist: String, title: String): String =
        "${normalizeArtist(artist)}|${normalizeTitle(title)}"

    fun titlesMatch(a: String, b: String): Boolean {
        val na = normalizeTitle(a)
        val nb = normalizeTitle(b)
        if (na.isEmpty() || nb.isEmpty()) return false
        return na == nb
    }

    fun artistsMatch(a: String, b: String): Boolean {
        val na = normalizeArtist(a)
        val nb = normalizeArtist(b)
        if (na.isEmpty() || nb.isEmpty()) return false
        if (na == nb || na.contains(nb) || nb.contains(na)) return true
        val firstA = na.split(" ").take(2).joinToString(" ")
        val firstB = nb.split(" ").take(2).joinToString(" ")
        return firstA == firstB && firstA.length >= 3
    }

    fun songsMatch(artistA: String, titleA: String, artistB: String, titleB: String): Boolean =
        titlesMatch(titleA, titleB) && artistsMatch(artistA, artistB)

    fun formatStreams(streams: Long): String = when {
        streams >= 1_000_000L -> String.format("%.1f M", streams / 1_000_000.0).replace('.', ',')
        streams >= 1_000L -> "${(streams / 1_000.0).let { kotlin.math.round(it).toLong() }} mil"
        else -> streams.toString()
    }

    fun formatStreamsDelta(delta: Long): String {
        val sign = if (delta >= 0) "+" else "-"
        val abs = kotlin.math.abs(delta)
        return when {
            abs >= 1_000_000L -> "$sign${String.format("%.1f M", abs / 1_000_000.0).replace('.', ',')}"
            abs >= 1_000L -> "$sign${kotlin.math.round(abs / 1_000.0).toLong()} mil"
            else -> "$sign$abs"
        }
    }

    suspend fun resolveVideoId(
        context: Context,
        artist: String,
        title: String,
    ): String? = withContext(Dispatchers.IO) {
        ensureDiskLoaded(context)
        val key = matchKey(artist, title)
        memoryCache[key]?.let { return@withContext it }

        val query = "$artist $title".trim()
        val found = runCatching {
            val result = CatalogBackend.search(query, SearchFilter.FILTER_SONG).getOrThrow()
            result.items.filterIsInstance<SongItem>().firstOrNull { !it.isVideoSong }
                ?: result.items.filterIsInstance<SongItem>().firstOrNull()
        }.onFailure {
            Timber.tag(TAG).w(it, "No se pudo resolver videoId para %s", query)
        }.getOrNull() ?: return@withContext null

        memoryCache[key] = found.id
        saveDiskCache(context)
        found.id
    }

    private fun ensureDiskLoaded(context: Context) {
        if (loadedFromDisk) return
        synchronized(this) {
            if (loadedFromDisk) return
            val file = cacheFile(context)
            if (file.exists()) {
                runCatching {
                    val obj = JSONObject(file.readText())
                    val keys = obj.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        val v = obj.optString(k)
                        if (v.isNotBlank()) memoryCache[k] = v
                    }
                }
            }
            loadedFromDisk = true
        }
    }

    private fun saveDiskCache(context: Context) {
        runCatching {
            val obj = JSONObject()
            memoryCache.forEach { (k, v) -> obj.put(k, v) }
            cacheFile(context).writeText(obj.toString())
        }
    }

    private fun stripAccents(s: String): String =
        Normalizer.normalize(s, Normalizer.Form.NFD).replace(ACCENTS_REGEX, "")
}
