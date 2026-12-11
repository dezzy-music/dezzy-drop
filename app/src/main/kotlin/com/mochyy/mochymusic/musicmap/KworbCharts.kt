package com.mochyy.mochymusic.musicmap

import android.content.Context
import com.mochyy.mochymusic.video.innertube.models.YouTubeClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup
import timber.log.Timber
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.io.File
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit

internal data class KworbDailyEntry(
    val rank: Int,
    val movementText: String,
    val artist: String,
    val title: String,
    val trackId: String,
    val days: Int,
    val peak: Int,
    val streams: Long,
    val streamsDelta: Long?,
)

internal data class KworbTrackDay(
    val date: LocalDate,
    val rank: Int,
    val streams: Long,
)

internal data class KworbTrackHistory(
    val trackId: String,
    val byCountry: Map<String, List<KworbTrackDay>>,
)

/**
 * Lector respetuoso de kworb.net (tops diarios de Spotify y su historial por canción).
 * Máximo 2 peticiones en paralelo, pausa corta entre peticiones y caché de 24 h en `filesDir`.
 * Si kworb falla o cambia su HTML, devuelve listas vacías/null sin romper el mapa.
 */
internal object KworbCharts {
    private const val TAG = "KworbCharts"
    private const val TTL_MS = 24L * 60 * 60 * 1000
    private const val INDEX_URL = "https://kworb.net/spotify/"
    private val DATE_FMT = DateTimeFormatter.ofPattern("yyyy/MM/dd")

    private val client by lazy { OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .callTimeout(12, TimeUnit.SECONDS)
        .build() }

    private val gate = Semaphore(4)

    private fun cacheDir(context: Context): File =
        File(context.filesDir, "music_map/kworb").apply { if (!exists()) mkdirs() }

    private fun dailyFile(context: Context, code: String): File {
        val slug = if (code.equals("ZZ", true) || code.equals("global", true)) "global" else code.lowercase()
        return File(cacheDir(context), "${slug}_daily.html")
    }

    private fun trackFile(context: Context, trackId: String): File =
        File(cacheDir(context), "track_$trackId.html")

    private fun indexFile(context: Context): File =
        File(cacheDir(context), "index.html")

    suspend fun fetchAvailableCountries(context: Context): List<String> = withContext(Dispatchers.IO) {
        val file = indexFile(context)
        val html = if (file.exists() && System.currentTimeMillis() - file.lastModified() <= TTL_MS) {
            runCatching { file.readText() }.getOrNull()
        } else {
            runCatching { fetchUrl(INDEX_URL) }.getOrNull()?.also { body -> runCatching { file.writeText(body) } }
        }
        if (html.isNullOrBlank()) return@withContext emptyList()
        parseCountryIndexHtml(html)
    }

    suspend fun load(
        context: Context,
        countryCodes: List<String>,
        onPartial: suspend (Map<String, List<KworbDailyEntry>>) -> Unit = {},
    ): Map<String, List<KworbDailyEntry>> = withContext(Dispatchers.IO) {
        val result = LinkedHashMap<String, List<KworbDailyEntry>>()
        val missing = ArrayList<String>()
        val failures = ConcurrentHashMap<String, Int>()

        countryCodes.forEach { code ->
            val cached = readFreshDaily(context, code)
            if (cached != null) {
                if (cached.isNotEmpty()) result[code] = cached
            } else {
                missing += code
            }
        }
        if (result.isNotEmpty()) onPartial(LinkedHashMap(result))

        if (missing.isNotEmpty()) {
            coroutineScope {
                missing.map { code ->
                    async {
                        val entries = gate.withPermit {
                            delay(180)
                            val slug = if (code.equals("ZZ", true) || code.equals("global", true)) "global" else code.lowercase()
                            val url = "https://kworb.net/spotify/country/${slug}_daily.html"
                            runCatching {
                                val html = fetchUrl(url)
                                val parsed = parseCountryDailyHtml(html)
                                if (parsed.isEmpty()) throw IOException("empty_chart")
                                runCatching { dailyFile(context, code).writeText(html) }
                                parsed
                            }.onFailure {
                                failures.merge(chartFailureReason(it), 1, Int::plus)
                            }.getOrDefault(emptyList())
                        }
                        if (entries.isNotEmpty()) {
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
        logChartResults("kworb", countryCodes.size, result.size, failures)
        result
    }

    fun readAllCachedDaily(context: Context, countryCodes: List<String>): Map<String, List<KworbDailyEntry>> {
        val out = LinkedHashMap<String, List<KworbDailyEntry>>()
        countryCodes.forEach { code ->
            val f = dailyFile(context, code)
            if (f.exists()) {
                val parsed = runCatching { parseCountryDailyHtml(f.readText()) }.getOrDefault(emptyList())
                if (parsed.isNotEmpty()) out[code] = parsed
            }
        }
        return out
    }

    suspend fun loadTrackHistory(context: Context, trackId: String): KworbTrackHistory? = withContext(Dispatchers.IO) {
        if (trackId.isBlank()) return@withContext null
        val file = trackFile(context, trackId)
        val html = if (file.exists() && System.currentTimeMillis() - file.lastModified() <= TTL_MS) {
            runCatching { file.readText() }.getOrNull()
        } else {
            gate.withPermit {
                delay(180)
                val url = "https://kworb.net/spotify/track/$trackId.html"
                runCatching {
                    fetchUrl(url).also { body -> file.writeText(body) }
                }.onFailure {
                    Timber.tag(TAG).w(it, "kworb track %s falló", trackId)
                }.getOrNull()
            }
        }
        if (html.isNullOrBlank()) return@withContext null
        runCatching { parseTrackHistoryHtml(html, trackId) }.getOrNull()
    }

    private fun readFreshDaily(context: Context, code: String): List<KworbDailyEntry>? {
        val file = dailyFile(context, code)
        if (!file.exists()) return null
        if (System.currentTimeMillis() - file.lastModified() > TTL_MS) return null
        return runCatching { parseCountryDailyHtml(file.readText()) }.getOrNull()?.takeIf { it.isNotEmpty() }
    }

    private fun fetchUrl(url: String): String {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", YouTubeClient.USER_AGENT_WEB)
            .build()
        return client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw ChartHttpFailure(resp.code)
            resp.body.string()
        }
    }

    // ---- Parsers puros (Jsoup) ----

    fun parseCountryIndexHtml(html: String): List<String> {
        val regex = Regex("""country/([a-z]{2}|global)_daily\.html""")
        return regex.findAll(html)
            .map { match ->
                val raw = match.groupValues[1].uppercase()
                if (raw == "GLOBAL") "ZZ" else raw
            }
            .distinct()
            .toList()
    }

    fun parseCountryDailyHtml(html: String): List<KworbDailyEntry> {
        if (html.isBlank()) return emptyList()
        val doc = Jsoup.parse(html)
        val rows = doc.select("table tbody tr")
        val out = ArrayList<KworbDailyEntry>(rows.size)
        for (row in rows) {
            val cells = row.select("td")
            if (cells.size < 8) continue
            val pos = cells[0].text().trim().toIntOrNull() ?: continue
            val movement = cells[1].text().trim()

            val titleCell = cells[2]
            val links = titleCell.select("a")
            val trackLink = links.firstOrNull { it.attr("href").contains("/track/") }
            val artistLink = links.firstOrNull { it.attr("href").contains("/artist/") }

            val trackId = trackLink?.attr("href")
                ?.substringAfter("/track/")
                ?.substringBefore(".html")
                .orEmpty()

            val fullText = titleCell.text().trim()
            val artist = artistLink?.text()?.trim()?.takeIf { it.isNotBlank() }
                ?: fullText.substringBefore(" - ").trim()
            val title = trackLink?.text()?.trim()?.takeIf { it.isNotBlank() }
                ?: fullText.substringAfter(" - ", "").trim()

            if (artist.isBlank() || title.isBlank()) continue

            val days = cells[3].text().trim().toIntOrNull() ?: 1
            val peak = cells[4].text().trim().toIntOrNull() ?: pos
            val streams = parseLongOrNull(cells[6].text()) ?: continue
            val delta = parseLongOrNull(cells[7].text())

            out += KworbDailyEntry(
                rank = pos,
                movementText = movement,
                artist = artist,
                title = title,
                trackId = trackId,
                days = days,
                peak = peak,
                streams = streams,
                streamsDelta = delta,
            )
        }
        return out
    }

    fun parseTrackHistoryHtml(html: String, trackId: String): KworbTrackHistory {
        if (html.isBlank()) return KworbTrackHistory(trackId, emptyMap())
        val doc = Jsoup.parse(html)
        val tables = doc.select("table")
        if (tables.isEmpty()) return KworbTrackHistory(trackId, emptyMap())

        // La página del track suele tener dos tablas: semanal (0) y diaria (1). Elegimos la diaria.
        val dailyTable = tables.lastOrNull { tbl ->
            tbl.select("th").firstOrNull()?.text()?.trim().equals("Date", ignoreCase = true)
        } ?: tables.lastOrNull() ?: return KworbTrackHistory(trackId, emptyMap())

        val headers = dailyTable.select("tr").firstOrNull()?.select("th")?.map { it.text().trim() }.orEmpty()
        if (headers.size < 2) return KworbTrackHistory(trackId, emptyMap())

        val map = LinkedHashMap<String, MutableList<KworbTrackDay>>()
        val rows = dailyTable.select("tr").drop(1)
        for (row in rows) {
            val cells = row.select("td")
            if (cells.size < 2) continue
            val dateStr = cells[0].text().trim()
            val date = runCatching { LocalDate.parse(dateStr, DATE_FMT) }.getOrNull() ?: continue
            for (col in 1 until minOf(cells.size, headers.size)) {
                val rawCode = headers[col].uppercase()
                val code = if (rawCode == "GLOBAL") "ZZ" else rawCode
                val cell = cells[col]
                val rank = cell.selectFirst("span.p")?.text()?.trim()?.toIntOrNull() ?: continue
                val streams = parseLongOrNull(cell.selectFirst("span.s")?.text().orEmpty()) ?: 0L
                map.getOrPut(code) { ArrayList() }.add(KworbTrackDay(date = date, rank = rank, streams = streams))
            }
        }
        map.values.forEach { list -> list.sortBy { it.date } }
        return KworbTrackHistory(trackId = trackId, byCountry = map)
    }

    private fun parseLongOrNull(raw: String): Long? {
        val cleaned = raw.trim().replace(",", "").replace("+", "")
        if (cleaned.isBlank() || cleaned == "--" || cleaned == "-") return null
        return cleaned.toLongOrNull()
    }
}
