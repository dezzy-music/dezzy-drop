package com.mochyy.mochymusic.musicmap

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.io.File
import java.text.Normalizer
import java.util.concurrent.TimeUnit

@Serializable
private data class AppleRssResponse(
    val feed: AppleRssFeed? = null,
)

@Serializable
private data class AppleRssFeed(
    val results: List<AppleRssItem> = emptyList(),
)

@Serializable
private data class AppleRssItem(
    val id: String = "",
    val name: String = "",
    val artistName: String = "",
    val artworkUrl100: String = "",
    val genres: List<AppleRssGenre> = emptyList(),
    val releaseDate: String? = null,
)

@Serializable
private data class AppleRssGenre(
    val name: String = "",
)

internal data class AppleChartEntry(
    val id: String,
    val rank: Int,
    val title: String,
    val artist: String,
    val artworkUrl: String,
    val genres: List<String>,
    val releaseDate: String?,
)

/**
 * Top oficial de canciones por país desde el feed RSS público de Apple Music (JSON, sin clave).
 */
internal object AppleMusicCharts {
    private const val TTL_MS = 24L * 60 * 60 * 1000
    private const val LIMIT = 100

    private val client by lazy { OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .callTimeout(12, TimeUnit.SECONDS)
        .build() }

    private fun cacheFile(context: Context, code: String): File {
        val dir = File(context.filesDir, "music_map/apple")
        if (!dir.exists()) dir.mkdirs()
        return File(dir, "${code.uppercase()}.json")
    }

    suspend fun load(
        context: Context,
        countryCodes: List<String>,
        onPartial: suspend (Map<String, List<AppleChartEntry>>) -> Unit = {},
    ): Map<String, List<AppleChartEntry>> = withContext(Dispatchers.IO) {
        val result = LinkedHashMap<String, List<AppleChartEntry>>()
        val missing = ArrayList<String>()
        val failures = ConcurrentHashMap<String, Int>()

        countryCodes.forEach { code ->
            val cached = readFresh(context, code)
            if (cached != null) {
                if (cached.isNotEmpty()) result[code] = cached
            } else {
                missing += code
            }
        }
        if (result.isNotEmpty()) onPartial(LinkedHashMap(result))

        if (missing.isNotEmpty()) {
            val gate = Semaphore(4)
            coroutineScope {
                missing.map { code ->
                    async {
                        val entries = gate.withPermit {
                            runCatching { fetchFeed(context, code) }
                                .onFailure { failures.merge(chartFailureReason(it), 1, Int::plus) }
                                .getOrNull()
                        }
                        if (!entries.isNullOrEmpty()) {
                            val snapshot = synchronized(result) {
                                result[code] = entries
                                LinkedHashMap(result)
                            }
                            onPartial(snapshot)
                        }
                    }
                }.awaitAll()
            }
        }
        logChartResults("Apple", countryCodes.size, result.size, failures)
        result
    }

    fun readCached(context: Context, code: String): List<AppleChartEntry> {
        val file = cacheFile(context, code)
        if (!file.exists()) return emptyList()
        return runCatching { parseFeed(file.readText()) }.getOrDefault(emptyList())
    }

    private fun readFresh(context: Context, code: String): List<AppleChartEntry>? {
        val file = cacheFile(context, code)
        if (!file.exists()) return null
        if (System.currentTimeMillis() - file.lastModified() > TTL_MS) return null
        return runCatching { parseFeed(file.readText()) }.getOrNull()?.takeIf { it.isNotEmpty() }
    }

    private fun fetchFeed(context: Context, code: String): List<AppleChartEntry> {
        val cc = code.lowercase()
        val url = "https://rss.marketingtools.apple.com/api/v2/$cc/music/most-played/$LIMIT/songs.json"
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "MochyMusic/1.0")
            .build()
        val raw = client.newCall(request).execute().use { resp ->
            if (!resp.isSuccessful) throw ChartHttpFailure(resp.code)
            resp.body.string()
        }
        val parsed = parseFeed(raw)
        if (parsed.isEmpty()) throw IOException("empty_chart")
        runCatching { cacheFile(context, code).writeText(raw) }
        return parsed
    }

    private val jsonParser = Json { ignoreUnknownKeys = true }

    /**
     * Parsea el JSON de Apple Music. Función pura para pruebas unitarias.
     */
    fun parseFeed(jsonText: String): List<AppleChartEntry> {
        if (jsonText.isBlank()) return emptyList()
        val parsed = runCatching { jsonParser.decodeFromString<AppleRssResponse>(jsonText) }.getOrNull()
            ?: return emptyList()
        val results = parsed.feed?.results ?: return emptyList()
        val out = ArrayList<AppleChartEntry>(results.size)
        results.forEachIndexed { i, item ->
            if (item.id.isBlank() || item.name.isBlank() || item.artistName.isBlank()) return@forEachIndexed
            val art600 = item.artworkUrl100.replace("100x100bb", "600x600bb")
            val genres = item.genres
                .map { it.name.trim() }
                .filter { it.isNotBlank() && !isGenericMusicGenre(it) }
            out += AppleChartEntry(
                id = item.id,
                rank = i + 1,
                title = item.name,
                artist = item.artistName,
                artworkUrl = art600,
                genres = genres,
                releaseDate = item.releaseDate?.takeIf { it.isNotBlank() },
            )
        }
        return out
    }

    internal fun isGenericMusicGenre(name: String): Boolean {
        val norm = Normalizer.normalize(name.lowercase().trim(), Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "")
        return norm == "music" || norm == "musica"
    }
}
