package com.mochyy.mochymusic.radio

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
) {
    val logo: String? get() = favicon.toHttpUrlOrNull()?.takeIf { it.isHttps }?.toString()
    val genres: List<String> get() = tags.split(',').map(String::trim).filter(String::isNotEmpty)
    val location: String get() = state.ifBlank { country }
}

@Serializable
internal data class RadioCountry(
    val name: String,
    @SerialName("iso_3166_1") val code: String,
)

internal data class RadioStream(val url: String, val hls: Boolean)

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

    suspend fun stations(country: String, query: String, tag: String?): List<RadioStation> =
        fromMirror { host ->
            suspend fun search(field: String? = null): List<RadioStation> {
                val url = endpoint(host, "json/stations/search").newBuilder()
                    .addQueryParameter("countrycode", country)
                    .addQueryParameter("order", "clickcount")
                    .addQueryParameter("reverse", "true")
                    .addQueryParameter("hidebroken", "true")
                    .addQueryParameter("limit", "60")
                    .apply {
                        tag?.let { addQueryParameter("tag", it) }
                        field?.let { addQueryParameter(it, query) }
                    }
                    .build()
                return json.decodeFromString<List<RadioStation>>(body(url))
                    .filter { it.lastCheckOk == 1 && it.id.isNotBlank() && it.name.isNotBlank() }
            }
            if (query.isBlank()) search() else coroutineScope {
                listOf("name", "state", "tag").map { field -> async { search(field) } }
                    .flatMap { it.await() }.distinctBy { it.id }.sortedByDescending { it.clicks }.take(60)
            }
        }

    suspend fun countries(): List<RadioCountry> = fromMirror { host ->
        json.decodeFromString<List<RadioCountry>>(body(endpoint(host, "json/countries")))
            .filter { it.code.length == 2 }.sortedBy { it.name }
    }

    suspend fun stream(station: RadioStation): RadioStream {
        val clickUrl = fromMirror { host ->
            val url = endpoint(host, "json/url").newBuilder().addPathSegment(station.id).build()
            val result = json.decodeFromString<Click>(body(url))
            if (!result.ok || result.url.isBlank()) throw IOException("Station unavailable")
            result.url
        }
        var url = sequenceOf(clickUrl, station.resolvedUrl)
            .mapNotNull { it.toHttpUrlOrNull() }
            .firstOrNull { it.isHttps } ?: throw IOException("Station has no HTTPS stream")
        repeat(4) {
            val extension = url.pathSegments.last().substringAfterLast('.', "").lowercase()
            if (extension != "m3u" && extension != "pls") {
                return RadioStream(url.toString(), station.hls == 1 || extension == "m3u8")
            }
            val request = Request.Builder().url(url).header("User-Agent", userAgent).build()
            val (playlistUrl, list) = withContext(Dispatchers.IO) {
                http.newCall(request).await().use { response ->
                    if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
                    response.request.url to response.peekBody(64 * 1024L).string()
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
                .firstOrNull { it.isHttps } ?: throw IOException("Empty station playlist")
        }
        throw IOException("Station playlist redirects too many times")
    }

    private suspend fun <T> fromMirror(request: suspend (String) -> T): T {
        if (OfflineMode.isOn) throw IOException("Offline mode")
        val servers = mirrors.ifEmpty {
            val discovered = try {
                json.decodeFromString<List<Mirror>>(body(discovery))
                    .map { it.name }.filter { it.endsWith(".api.radio-browser.info") }.distinct().shuffled()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                emptyList()
            }
            discovered.ifEmpty { listOf("de1.api.radio-browser.info", "nl1.api.radio-browser.info").shuffled() }
        }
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
