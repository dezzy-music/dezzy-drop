package com.mochyy.mochymusic.radio

import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import com.mochyy.mochymusic.BuildConfig
import com.mochyy.mochymusic.utils.OfflineMode
import com.mochyy.mochymusic.utils.await
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit

internal const val RadioPageSize = 60

@Serializable
internal data class RadioStation(
    @SerialName("stationuuid") val id: String,
    val name: String,
    val favicon: String = "",
    val tags: String = "",
    val state: String = "",
    val country: String = "",
    @SerialName("countrycode") val countryCode: String = "",
    @SerialName("lastcheckok") val lastCheckOk: Int = 0,
    @SerialName("url_resolved") val resolvedUrl: String = "",
    val hls: Int = 0,
    val bitrate: Int = 0,
    val votes: Int = 0,
    @SerialName("clickcount") val clicks: Int = 0,
    val sourceName: String = "",
    @SerialName("geo_lat") val lat: Double? = null,
    @SerialName("geo_long") val lon: Double? = null,
) {
    val logo: String? get() = if (id.startsWith("module:")) com.mochyy.mochymusic.modules.web.sectionArtwork(favicon)
        else favicon.toHttpUrlOrNull()?.takeIf { it.isHttps }?.toString()
    val genres: List<String> get() = tags.split(',').map(String::trim).filter(String::isNotEmpty)
    val location: String get() = state.ifBlank { country }
}

@Serializable
internal data class RadioCountry(
    val name: String,
    @SerialName("iso_3166_1") val code: String,
    @SerialName("stationcount") val stationCount: Int = 0,
)

@Serializable
internal data class RadioLanguage(
    val name: String,
    @SerialName("stationcount") val stationCount: Int = 0,
)

internal data class RadioStream(val url: String, val hls: Boolean)

internal data class RadioCatalogCursor(
    val browseOffset: Int = 0,
    val nameOffset: Int = 0,
    val nameDone: Boolean = false,
    val stateOffset: Int = 0,
    val stateDone: Boolean = false,
    val tagOffset: Int = 0,
    val tagDone: Boolean = false,
) {
    val isInitial: Boolean
        get() = browseOffset == 0 && nameOffset == 0 && stateOffset == 0 && tagOffset == 0 &&
            !nameDone && !stateDone && !tagDone

    val searchDone: Boolean
        get() = nameDone && stateDone && tagDone
}

internal data class RadioCatalogPage(
    val stations: List<RadioStation>,
    val nextCursor: RadioCatalogCursor?,
)

internal data class RadioSearchBranch(
    val stations: List<RadioStation>,
    val rawCount: Int,
)

internal fun mergeRadioSearchBranches(
    name: RadioSearchBranch?,
    state: RadioSearchBranch?,
    tag: RadioSearchBranch?,
    prevCursor: RadioCatalogCursor,
    pageSize: Int = RadioPageSize,
): RadioCatalogPage {
    val nextNameDone = prevCursor.nameDone || (name != null && name.rawCount < pageSize)
    val nextStateDone = prevCursor.stateDone || (state != null && state.rawCount < pageSize)
    val nextTagDone = prevCursor.tagDone || (tag != null && tag.rawCount < pageSize)
    val nextCursor = prevCursor.copy(
        nameOffset = prevCursor.nameOffset + (name?.rawCount ?: 0),
        nameDone = nextNameDone,
        stateOffset = prevCursor.stateOffset + (state?.rawCount ?: 0),
        stateDone = nextStateDone,
        tagOffset = prevCursor.tagOffset + (tag?.rawCount ?: 0),
        tagDone = nextTagDone,
    )
    val merged = buildList {
        if (name != null) addAll(name.stations)
        if (state != null) addAll(state.stations)
        if (tag != null) addAll(tag.stations)
    }
        .sortedWith(compareByDescending<RadioStation> { it.clicks }.thenBy { it.id })
        .distinctBy { it.id }

    return RadioCatalogPage(
        stations = merged,
        nextCursor = if (nextCursor.searchDone) null else nextCursor,
    )
}

internal object RadioBrowser {
    val userAgent = "Dezzy/${BuildConfig.VERSION_NAME}"
    private val discovery = "https://all.api.radio-browser.info/json/servers".toHttpUrl()
    private val json = Json { ignoreUnknownKeys = true }
    private val http = OkHttpClient.Builder()
        .callTimeout(7, TimeUnit.SECONDS)
        .followSslRedirects(false)
        .build()

    @Volatile private var mirrors: List<String> = emptyList()

    @Serializable
    private data class Mirror(val name: String)

    @Serializable
    private data class Click(val ok: Boolean = false, val url: String = "")

    suspend fun stationsPage(
        country: String?,
        query: String,
        tag: String?,
        language: String?,
        cursor: RadioCatalogCursor,
    ): RadioCatalogPage = fromMirror { host ->
        suspend fun fetch(field: String?, offset: Int): RadioSearchBranch {
            val url = endpoint(host, "json/stations/search").newBuilder()
                .addQueryParameter("order", "clickcount")
                .addQueryParameter("reverse", "true")
                .addQueryParameter("hidebroken", "true")
                .addQueryParameter("limit", RadioPageSize.toString())
                .addQueryParameter("offset", offset.toString())
                .apply {
                    country?.takeIf(String::isNotBlank)?.let { addQueryParameter("countrycode", it) }
                    tag?.takeIf(String::isNotBlank)?.let { addQueryParameter("tag", it) }
                    language?.takeIf(String::isNotBlank)?.let { addQueryParameter("language", it) }
                    field?.let { addQueryParameter(it, query) }
                }
                .build()
            val raw = json.decodeFromString<List<RadioStation>>(body(url))
            val valid = raw.filter { it.lastCheckOk == 1 && it.id.isNotBlank() && it.name.isNotBlank() }
                .distinctBy { it.id }
            return RadioSearchBranch(valid, raw.size)
        }

        if (query.isBlank()) {
            val branch = fetch(field = null, offset = cursor.browseOffset)
            val next = if (branch.rawCount >= RadioPageSize) {
                cursor.copy(browseOffset = cursor.browseOffset + branch.rawCount)
            } else {
                null
            }
            RadioCatalogPage(branch.stations, next)
        } else {
            coroutineScope {
                val nameJob = if (!cursor.nameDone) async { fetch("name", cursor.nameOffset) } else null
                val stateJob = if (!cursor.stateDone) async { fetch("state", cursor.stateOffset) } else null
                val tagJob = if (!cursor.tagDone) async { fetch("tag", cursor.tagOffset) } else null
                mergeRadioSearchBranches(
                    name = nameJob?.await(),
                    state = stateJob?.await(),
                    tag = tagJob?.await(),
                    prevCursor = cursor,
                    pageSize = RadioPageSize,
                )
            }
        }
    }

    suspend fun countries(): List<RadioCountry> = fromMirror { host ->
        json.decodeFromString<List<RadioCountry>>(body(endpoint(host, "json/countries")))
            .filter { it.code.length == 2 }.sortedBy { it.name }
    }

    suspend fun languages(): List<RadioLanguage> = fromMirror { host ->
        val url = endpoint(host, "json/languages").newBuilder()
            .addQueryParameter("order", "stationcount")
            .addQueryParameter("reverse", "true")
            .addQueryParameter("hidebroken", "true")
            .addQueryParameter("limit", "25")
            .build()
        json.decodeFromString<List<RadioLanguage>>(body(url))
            .filter { it.name.isNotBlank() && it.stationCount > 0 }
    }

    @androidx.annotation.OptIn(UnstableApi::class)
    suspend fun stream(station: RadioStation): RadioStream {
        if (station.id.startsWith("module:")) {
            val media = com.mochyy.mochymusic.modules.web.sectionMedia(station.resolvedUrl)
                ?: throw IOException("Unsafe radio URL")
            return RadioStream(media, station.hls == 1 || media.substringBefore('?').endsWith(".m3u8", true))
        }
        val clickUrl = fromMirror { host ->
            val url = endpoint(host, "json/url").newBuilder().addPathSegment(station.id).build()
            val result = json.decodeFromString<Click>(body(url))
            if (!result.ok || result.url.isBlank()) throw IOException("Station unavailable")
            result.url
        }
        val candidates = sequenceOf(clickUrl, station.resolvedUrl).mapNotNull { it.toHttpUrlOrNull() }.toList()
        var url = pickStream(candidates) ?: throw IOException("Station has no stream")
        repeat(4) {
            val extension = url.pathSegments.last().substringAfterLast('.', "").lowercase()
            if (extension != "m3u" && extension != "pls") {
                return RadioStream(url.toString(), station.hls == 1 || extension == "m3u8")
            }
            val (playlistUrl, list) = if (url.isHttps) {
                val request = Request.Builder().url(url).header("User-Agent", userAgent).build()
                withContext(Dispatchers.IO) {
                    http.newCall(request).await().use { response ->
                        if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
                        response.request.url to response.peekBody(64 * 1024L).string()
                    }
                }
            } else {
                // an http playlist is read through radio's own socket, the normal client is not allowed plain http
                val current = url
                withContext(Dispatchers.IO) {
                    val source = RadioDataSource(OkHttpDataSource.Factory(http).setUserAgent(userAgent).createDataSource(), userAgent)
                    readRadioPlaylist(source, current.toString()).let { (from, text) -> (from.toHttpUrlOrNull() ?: current) to text }
                }
            }
            if (list.lineSequence().any { it.startsWith("#EXT-X-") }) {
                return RadioStream(playlistUrl.toString(), hls = true)
            }
            url = list.removePrefix("\uFEFF").lineSequence().map(String::trim)
                .mapNotNull { line ->
                    if (extension == "pls") {
                        line.takeIf { it.substringBefore('=').matches(Regex("File[0-9]+", RegexOption.IGNORE_CASE)) }
                            ?.substringAfter('=', "")?.trim()
                    } else line.takeUnless { it.isBlank() || it.startsWith('#') }
                }
                .mapNotNull(playlistUrl::resolve)
                .toList().let { pickStream(it) } ?: throw IOException("Empty station playlist")
        }
        throw IOException("Station playlist redirects too many times")
    }

    // https first; an http-only station is tried over https once, and if that does not answer it plays through radio's own plain-http path
    private suspend fun pickStream(urls: List<HttpUrl>): HttpUrl? {
        urls.firstOrNull { it.isHttps }?.let { return it }
        val plain = urls.firstOrNull() ?: return null
        val secure = radioHttpsCandidate(plain.toString())?.toHttpUrlOrNull() ?: return plain
        val request = Request.Builder().url(secure).header("User-Agent", userAgent).build()
        val works = try {
            withContext(Dispatchers.IO) {
                http.newBuilder().callTimeout(4, TimeUnit.SECONDS).build().newCall(request).await().use { it.code < 400 }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }
        return if (works) secure else plain
    }

    private suspend fun discoverServers(): List<String> {
        val discovered = try {
            json.decodeFromString<List<Mirror>>(body(discovery))
                .map { it.name }.filter { it.endsWith(".api.radio-browser.info") }.distinct().shuffled()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
        return discovered.ifEmpty { listOf("de1.api.radio-browser.info", "nl1.api.radio-browser.info").shuffled() }
    }

    private suspend fun <T> fromMirror(request: suspend (String) -> T): T {
        if (OfflineMode.isOn) throw IOException("Offline mode")
        val initial = mirrors
        val servers = initial.ifEmpty { discoverServers() }
        var failure: Exception? = null
        for (server in servers) {
            try {
                return request(server).also { mirrors = listOf(server) + servers.filterNot { it == server } }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                failure = e
            }
        }
        if (initial.isNotEmpty()) {
            val fresh = discoverServers().filterNot { it in initial }
            for (server in fresh) {
                try {
                    return request(server).also { mirrors = listOf(server) + fresh.filterNot { it == server } }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    failure = e
                }
            }
        }
        mirrors = emptyList()
        throw IOException("Radio Browser unavailable", failure)
    }

    private fun endpoint(host: String, path: String) =
        HttpUrl.Builder().scheme("https").host(host).addPathSegments(path).build()

    private suspend fun body(url: HttpUrl): String = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(url).header("User-Agent", userAgent).build()
        http.newCall(request).await().use { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            response.body.string()
        }
    }
}
