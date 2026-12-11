/*
 * Dezzy Project Original (2026)
 * Dezzy (github.com/dezzy-music)
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.mochyy.mochymusic.musicmap

import android.content.Context
import android.os.SystemClock
import android.util.Log
import com.mochyy.mochymusic.backend.CatalogBackend
import com.mochyy.mochymusic.module.catalog.CatalogArtistRef as Artist
import com.mochyy.mochymusic.module.catalog.SongItem
import com.mochyy.mochymusic.video.innertube.models.YouTubeClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import timber.log.Timber
import java.io.File
import java.io.IOException
import java.time.LocalDate
import java.util.concurrent.TimeUnit

internal class ChartHttpFailure(val status: Int) : IOException()

internal fun chartFailureReason(error: Throwable): String = when {
    error is ChartHttpFailure -> "HTTP ${error.status}"
    error.message == "empty_chart" -> "empty_or_invalid_chart"
    else -> error.javaClass.simpleName
}

internal fun logChartResults(source: String, expected: Int, loaded: Int, reasons: Map<String, Int>) {
    Log.i("DezzyMap", "$source loaded=$loaded failed=${expected - loaded} reasons=$reasons")
}

internal enum class ChartSource {
    APPLE,
    YOUTUBE,
    KWORB,
}

internal data class MapChartEntry(
    val id: String,
    val rank: Int,
    val title: String,
    val artist: String,
    val artworkUrl: String,
    val genres: List<String> = emptyList(),
    val source: ChartSource,
    val youtubeVideoId: String? = null,
    val streams: Long? = null,
    val streamsDelta: Long? = null,
    val kworbTrackId: String? = null,
    val kworbDays: Int? = null,
)

internal data class CountryChartBundle(
    val source: ChartSource,
    val hasKworb: Boolean,
    val entries: List<MapChartEntry>,
)

/**
 * Charts por país para el Mapa musical:
 *  1. Ranking principal: Apple Music (top oficial de canciones).
 *  2. Cifras reales: kworb.net (reproducciones diarias de Spotify), unidas por artista y título.
 *  3. Respaldo: YouTube Music, SOLO su lista de "top songs" (nunca "trending" ni videos).
 */
object MusicMapCharts {
    private const val TAG = "MusicMapCharts"
    private const val LOCAL_TTL_MS = 24L * 60 * 60 * 1000
    private const val PLAYLIST_ID_TTL_MS = 7L * 24 * 60 * 60 * 1000
    private const val SONGS_PER_COUNTRY = 100
    private const val MAX_HISTORY_DAYS = 7
    private const val BROWSE_URL = "https://music.youtube.com/youtubei/v1/browse?prettyPrint=false"
    private const val CHARTS_PARAMS = "ggMGCgQIgAQ%3D"

    /** Código que YouTube Music usa para el chart mundial. */
    const val GLOBAL = "ZZ"

    private val JSON_TYPE = "application/json".toMediaType()

    private val client by lazy { OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .callTimeout(12, TimeUnit.SECONDS)
        .build() }

    private fun countryFile(context: Context, code: String): File {
        val dir = File(context.filesDir, "music_map/countries")
        if (!dir.exists()) dir.mkdirs()
        return File(dir, "${code.uppercase()}.json")
    }

    /**
     * Carga los tops combinando Apple Music + kworb + respaldo YouTube ("top songs").
     * [onPartial] recibe avances según van llegando para pintar el mapa poco a poco.
     */
    internal suspend fun loadUnified(
        context: Context,
        countryCodes: List<String>,
        onPartial: suspend (Map<String, CountryChartBundle>) -> Unit = {},
    ): Map<String, CountryChartBundle> = withContext(Dispatchers.IO) {
        val lock = Mutex()
        val appleMap = HashMap<String, List<AppleChartEntry>>()
        val kworbMap = HashMap<String, List<KworbDailyEntry>>()
        val ytBackup = HashMap<String, List<SongItem>>()
        val merged = LinkedHashMap<String, CountryChartBundle>()
        val dirty = LinkedHashSet<String>()
        var lastPartial = -300L

        fun <T> update(target: MutableMap<String, T>, partial: Map<String, T>) {
            partial.forEach { (code, entries) ->
                if (target.put(code, entries) !== entries) dirty.add(code)
            }
        }

        suspend fun publish(force: Boolean = false) {
            val now = SystemClock.elapsedRealtime()
            if (!force && (dirty.isEmpty() || now - lastPartial < 300L)) return
            dirty.forEach { code ->
                bundle(appleMap[code].orEmpty(), kworbMap[code].orEmpty(), ytBackup[code].orEmpty())
                    ?.let { merged[code] = it }
            }
            dirty.clear()
            lastPartial = now
            onPartial(LinkedHashMap(merged))
        }

        coroutineScope {
            val appleJob = async {
                AppleMusicCharts.load(context, countryCodes) { partial ->
                    lock.withLock {
                        update(appleMap, partial)
                        publish()
                    }
                }
            }
            val kworbJob = async {
                KworbCharts.load(context, countryCodes) { partial ->
                    lock.withLock {
                        update(kworbMap, partial)
                        publish()
                    }
                }
            }
            val apple = appleJob.await()
            val kworb = kworbJob.await()
            lock.withLock {
                update(appleMap, apple)
                update(kworbMap, kworb)
                publish()
            }
            val missing = countryCodes.filter { apple[it].isNullOrEmpty() }
            if (missing.isNotEmpty()) {
                val youtube = loadYouTubeTopSongs(context, missing) { partial ->
                    lock.withLock {
                        update(ytBackup, partial)
                        publish()
                    }
                }
                update(ytBackup, youtube)
            }
        }
        publish(force = true)
        merged.forEach { (code, bundle) -> writeHistorySnapshot(context, code, bundle.entries) }
        merged
    }

    /**
     * Lee los tops ya guardados en caché local sin hacer red.
     */
    internal suspend fun readAllCachedUnified(
        context: Context,
        countryCodes: List<String>,
    ): Map<String, CountryChartBundle> = withContext(Dispatchers.IO) {
        val kworbCached = KworbCharts.readAllCachedDaily(context, countryCodes)
        val out = LinkedHashMap<String, CountryChartBundle>()
        countryCodes.forEach { code ->
            val apple = AppleMusicCharts.readCached(context, code)
            val kworb = kworbCached[code].orEmpty()
            val yt = readCachedYt(context, code)
            bundle(apple, kworb, yt)?.let { out[code] = it }
        }
        out
    }

    private fun bundle(
        apple: List<AppleChartEntry>,
        kworb: List<KworbDailyEntry>,
        yt: List<SongItem>,
    ): CountryChartBundle? = when {
            apple.isNotEmpty() -> CountryChartBundle(
                source = ChartSource.APPLE,
                hasKworb = kworb.isNotEmpty(),
                entries = mergeAppleWithKworb(apple, kworb),
            )
            yt.isNotEmpty() -> CountryChartBundle(
                source = ChartSource.YOUTUBE,
                hasKworb = kworb.isNotEmpty(),
                entries = mergeYouTubeWithKworb(yt, kworb),
            )
            kworb.isNotEmpty() -> CountryChartBundle(
                source = ChartSource.KWORB,
                hasKworb = true,
                entries = kworb.take(SONGS_PER_COUNTRY).map { k ->
                    MapChartEntry(
                        id = "kworb:${k.trackId.ifBlank { "${k.artist}_${k.title}" }}",
                        rank = k.rank,
                        title = k.title,
                        artist = k.artist,
                        artworkUrl = "",
                        source = ChartSource.KWORB,
                        streams = k.streams,
                        streamsDelta = k.streamsDelta,
                        kworbTrackId = k.trackId.takeIf { it.isNotBlank() },
                        kworbDays = k.days,
                    )
                },
            )
            else -> null
        }

    // ---- Unión pura con kworb (fácil de probar en tests unitarios) ----

    internal fun mergeAppleWithKworb(
        apple: List<AppleChartEntry>,
        kworb: List<KworbDailyEntry>,
    ): List<MapChartEntry> {
        val byTitle = kworb.groupBy { ChartSongMatcher.normalizeTitle(it.title) }
        return apple.map { a ->
            val title = ChartSongMatcher.normalizeTitle(a.title)
            val match = byTitle[title.takeIf { it.isNotBlank() }].orEmpty().firstOrNull { k ->
                ChartSongMatcher.artistsMatch(a.artist, k.artist)
            }
            MapChartEntry(
                id = a.id,
                rank = a.rank,
                title = a.title,
                artist = a.artist,
                artworkUrl = a.artworkUrl,
                genres = a.genres,
                source = ChartSource.APPLE,
                streams = match?.streams,
                streamsDelta = match?.streamsDelta,
                kworbTrackId = match?.trackId?.takeIf { it.isNotBlank() },
                kworbDays = match?.days,
            )
        }
    }

    internal fun mergeYouTubeWithKworb(
        yt: List<SongItem>,
        kworb: List<KworbDailyEntry>,
    ): List<MapChartEntry> {
        val byTitle = kworb.groupBy { ChartSongMatcher.normalizeTitle(it.title) }
        return yt.mapIndexed { idx, s ->
            val artistName = s.artists.joinToString { it.name }
            val title = ChartSongMatcher.normalizeTitle(s.title)
            val match = byTitle[title.takeIf { it.isNotBlank() }].orEmpty().firstOrNull { k ->
                ChartSongMatcher.artistsMatch(artistName, k.artist)
            }
            MapChartEntry(
                id = s.id,
                rank = idx + 1,
                title = s.title,
                artist = artistName,
                artworkUrl = s.thumbnail,
                source = ChartSource.YOUTUBE,
                youtubeVideoId = s.id,
                streams = match?.streams,
                streamsDelta = match?.streamsDelta,
                kworbTrackId = match?.trackId?.takeIf { it.isNotBlank() },
                kworbDays = match?.days,
            )
        }
    }

    /**
     * Elige SOLO la lista de "top songs" de YouTube Music.
     * Nunca elige "trending", "top music videos" ni directos.
     */
    internal fun chooseYouTubeTopSongsPlaylist(playlists: List<Pair<String, String>>): String? {
        val clean = playlists.filterNot { (title, _) ->
            val t = title.lowercase()
            t.contains("trending") || t.contains("music video") || t.contains("live")
        }
        return listOf(
            { t: String -> t.startsWith("top songs") },
            { t: String -> t.startsWith("top 100 songs") },
            { t: String -> t.contains("top songs") },
        ).firstNotNullOfOrNull { matcher ->
            clean.firstOrNull { (title, _) -> matcher(title.lowercase()) }?.second
        }
    }

    // ---- Respaldo YouTube Music ("top songs") ----

    private suspend fun loadYouTubeTopSongs(
        context: Context,
        countryCodes: List<String>,
        onPartial: suspend (Map<String, List<SongItem>>) -> Unit = {},
    ): Map<String, List<SongItem>> = withContext(Dispatchers.IO) {
        val result = LinkedHashMap<String, List<SongItem>>()
        val missing = ArrayList<String>()
        val failures = java.util.concurrent.ConcurrentHashMap<String, Int>()

        countryCodes.forEach { code ->
            val cached = readFreshYt(context, code)
            if (cached != null) result[code] = cached else missing += code
        }
        if (result.isNotEmpty()) onPartial(LinkedHashMap(result))

        if (missing.isNotEmpty()) {
            val gate = Semaphore(4)
            coroutineScope {
                missing.map { code ->
                    async {
                        val songs = gate.withPermit {
                            runCatching { fetchYouTubeCountry(context, code) }
                                .onFailure { failures.merge(chartFailureReason(it), 1, Int::plus) }
                                .getOrNull()
                        }.orEmpty()
                        if (songs.isNotEmpty()) {
                            writeYt(context, code, songs)
                            val snap = synchronized(result) {
                                result[code] = songs
                                LinkedHashMap(result)
                            }
                            onPartial(snap)
                        }
                    }
                }.awaitAll()
            }
        }
        val unclassified = countryCodes.size - result.size - failures.values.sum()
        if (unclassified > 0) failures["no_top_songs"] = unclassified
        logChartResults("YouTube", countryCodes.size, result.size, failures)
        result
    }

    /** Marca de tiempo de la última descarga de [code], o null si no existe. */
    fun fetchedAtMs(context: Context, code: String): Long? {
        val json = readJson(context, code) ?: return null
        val ts = json.optLong("fetchedAtMs", 0L)
        return ts.takeIf { it > 0L }
    }

    /** Historial guardado por fecha (`yyyy-MM-dd` -> lista ordenada de claves). */
    fun historyByDate(context: Context, code: String): Map<String, List<String>> {
        val json = readJson(context, code) ?: return emptyMap()
        val histObj = json.optJSONObject("history") ?: return emptyMap()
        val out = LinkedHashMap<String, List<String>>()
        val keys = histObj.keys()
        while (keys.hasNext()) {
            val date = keys.next()
            val arr = histObj.optJSONArray(date) ?: continue
            val ids = ArrayList<String>(arr.length())
            for (i in 0 until arr.length()) {
                val id = arr.optString(i)
                if (id.isNotBlank()) ids += id
            }
            if (ids.isNotEmpty()) out[date] = ids
        }
        return out
    }

    /** Lista ordenada del día guardado inmediatamente anterior a hoy, o null si no hay. */
    fun previousIds(context: Context, code: String, today: LocalDate = LocalDate.now()): List<String>? {
        val history = historyByDate(context, code)
        val todayStr = today.toString()
        val prevDate = history.keys.filter { it < todayStr }.maxOrNull() ?: return null
        return history[prevDate]
    }

    private fun readJson(context: Context, code: String): JSONObject? {
        val file = countryFile(context, code)
        if (!file.exists()) return null
        return runCatching { JSONObject(file.readText()) }.getOrNull()
    }

    private fun readFreshYt(context: Context, code: String): List<SongItem>? {
        val json = readJson(context, code) ?: return null
        val fetchedAt = json.optLong("ytFetchedAtMs", 0L)
        if (System.currentTimeMillis() - fetchedAt > LOCAL_TTL_MS) return null
        return parseSongs(json.optJSONArray("songs")).takeIf { it.isNotEmpty() }
    }

    private fun readCachedYt(context: Context, code: String): List<SongItem> {
        val json = readJson(context, code) ?: return emptyList()
        return parseSongs(json.optJSONArray("songs"))
    }

    private fun writeYt(context: Context, code: String, songs: List<SongItem>) {
        val existing = readJson(context, code) ?: JSONObject()
        val now = System.currentTimeMillis()
        existing.put("ytFetchedAtMs", now)
        existing.put("fetchedAtMs", now)
        existing.put("songs", songsToJson(songs))
        runCatching { countryFile(context, code).writeText(existing.toString()) }
    }

    private fun writeHistorySnapshot(context: Context, code: String, entries: List<MapChartEntry>) {
        val existing = readJson(context, code) ?: JSONObject()
        val now = System.currentTimeMillis()
        val today = LocalDate.now()
        val todayKey = today.toString()
        val cutoffKey = today.minusDays(MAX_HISTORY_DAYS.toLong()).toString()

        val historyObj = existing.optJSONObject("history") ?: JSONObject()
        val staleKeys = ArrayList<String>()
        val keys = historyObj.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            if (k < cutoffKey) staleKeys += k
        }
        staleKeys.forEach { historyObj.remove(it) }
        historyObj.put(
            todayKey,
            JSONArray().apply {
                entries.forEach { put(ChartSongMatcher.matchKey(it.artist, it.title)) }
            },
        )
        existing.put("fetchedAtMs", now)
        existing.put("history", historyObj)
        runCatching { countryFile(context, code).writeText(existing.toString()) }
    }

    private suspend fun fetchYouTubeCountry(context: Context, code: String): List<SongItem> {
        val playlistId = chartPlaylistId(context, code) ?: return emptyList()
        val page = CatalogBackend.playlist(playlistId).getOrThrow()
        return page.songs
            .distinctBy { it.id }
            .take(SONGS_PER_COUNTRY)
    }

    private fun chartPlaylistId(context: Context, code: String): String? {
        val existing = readJson(context, code)
        val cached = existing?.optString("playlistId")?.takeIf { it.isNotBlank() }
        val cachedAt = existing?.optLong("playlistAtMs", 0L) ?: 0L
        if (cached != null && System.currentTimeMillis() - cachedAt < PLAYLIST_ID_TTL_MS) {
            return cached
        }

        val ytClient = JSONObject()
            .put("clientName", YouTubeClient.WEB_REMIX.clientName)
            .put("clientVersion", YouTubeClient.WEB_REMIX.clientVersion)
            .put("hl", "en")
            .put("gl", if (code == GLOBAL) "US" else code)
        val body = JSONObject()
            .put("context", JSONObject().put("client", ytClient))
            .put("browseId", "FEmusic_charts")
            .put("params", CHARTS_PARAMS)
            .put("formData", JSONObject().put("selectedValues", JSONArray().put(code)))
        val request = Request.Builder()
            .url(BROWSE_URL)
            .post(body.toString().toRequestBody(JSON_TYPE))
            .header("User-Agent", YouTubeClient.WEB_REMIX.userAgent)
            .header("Origin", "https://music.youtube.com")
            .header("Referer", "https://music.youtube.com/")
            .build()
        val json = client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("charts HTTP ${response.code}")
            JSONObject(response.body.string())
        }

        val playlists = ArrayList<Pair<String, String>>()
        val sections = json.optJSONObject("contents")
            ?.optJSONObject("singleColumnBrowseResultsRenderer")
            ?.optJSONArray("tabs")?.optJSONObject(0)
            ?.optJSONObject("tabRenderer")?.optJSONObject("content")
            ?.optJSONObject("sectionListRenderer")?.optJSONArray("contents")
            ?: JSONArray()
        for (i in 0 until sections.length()) {
            val shelf = sections.optJSONObject(i)?.optJSONObject("musicCarouselShelfRenderer") ?: continue
            val items = shelf.optJSONArray("contents") ?: continue
            for (j in 0 until items.length()) {
                val item = items.optJSONObject(j)?.optJSONObject("musicTwoRowItemRenderer") ?: continue
                val browse = item.optJSONObject("navigationEndpoint")?.optJSONObject("browseEndpoint") ?: continue
                val pageType = browse.optJSONObject("browseEndpointContextSupportedConfigs")
                    ?.optJSONObject("browseEndpointContextMusicConfig")
                    ?.optString("pageType")
                if (pageType != "MUSIC_PAGE_TYPE_PLAYLIST") continue
                val title = item.optJSONObject("title")?.optJSONArray("runs")?.optJSONObject(0)?.optString("text").orEmpty()
                val id = browse.optString("browseId").removePrefix("VL")
                if (id.isNotBlank()) playlists += title.lowercase() to id
            }
        }

        if (code != GLOBAL) playlists.removeAll { it.first.contains("global") }
        val chosen = chooseYouTubeTopSongsPlaylist(playlists)

        if (chosen != null) {
            val obj = existing ?: JSONObject()
            obj.put("playlistId", chosen)
            obj.put("playlistAtMs", System.currentTimeMillis())
            runCatching { countryFile(context, code).writeText(obj.toString()) }
        }
        return chosen
    }

    private fun parseSongs(array: JSONArray?): List<SongItem> {
        if (array == null) return emptyList()
        val out = ArrayList<SongItem>(array.length())
        for (i in 0 until array.length()) {
            val o = array.optJSONObject(i) ?: continue
            val id = o.optString("id").takeIf { it.isNotBlank() } ?: continue
            val title = o.optString("title").takeIf { it.isNotBlank() } ?: continue
            val thumbnail = o.optString("thumbnail").takeIf { it.isNotBlank() }
                ?: "https://i.ytimg.com/vi/$id/hqdefault.jpg"
            val artistsJson = o.optJSONArray("artists") ?: JSONArray()
            val artists = (0 until artistsJson.length()).mapNotNull { k ->
                val a = artistsJson.optJSONObject(k) ?: return@mapNotNull null
                val name = a.optString("name").takeIf { it.isNotBlank() } ?: return@mapNotNull null
                Artist(name = name, id = a.optString("id").takeIf { it.isNotBlank() })
            }
            out += SongItem(
                id = id,
                title = title,
                artists = artists,
                duration = o.optInt("duration", 0).takeIf { it > 0 },
                thumbnail = thumbnail,
            )
        }
        return out
    }

    private fun songsToJson(songs: List<SongItem>): JSONArray = JSONArray().apply {
        songs.forEach { song ->
            put(
                JSONObject()
                    .put("id", song.id)
                    .put("title", song.title)
                    .put("thumbnail", song.thumbnail)
                    .put("duration", song.duration ?: 0)
                    .put(
                        "artists",
                        JSONArray().apply {
                            song.artists.forEach { a ->
                                put(JSONObject().put("name", a.name).put("id", a.id ?: ""))
                            }
                        },
                    ),
            )
        }
    }
}
