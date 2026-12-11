/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Basado en AntennaPod (net/discovery), by the AntennaPod contributors.
 * https://github.com/AntennaPod/AntennaPod
 */
package com.mochyy.mochymusic.podcast

import com.mochyy.mochymusic.BuildConfig
import com.mochyy.mochymusic.utils.OfflineMode
import com.mochyy.mochymusic.utils.await
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.Locale
import java.util.concurrent.TimeUnit

internal data class PodcastResult(
    val title: String,
    val author: String,
    val image: String?,
    val feed: String,
)

internal object PodcastNetwork {
    val userAgent = "Dezzy/${BuildConfig.VERSION_NAME}"
    private val http = OkHttpClient.Builder()
        .followSslRedirects(false)
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .build()

    suspend fun request(url: String): Response {
        if (OfflineMode.isOn) throw IOException("Offline mode")
        val https = podcastLink(url) ?: throw IOException("Invalid podcast URL")
        return http.newCall(Request.Builder().url(https).header("User-Agent", userAgent).build()).await()
    }

    suspend fun text(url: String, maxBytes: Long = 5L * 1024 * 1024): Pair<String, String> =
        withContext(Dispatchers.IO) {
            request(url).use { response ->
                if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
                val body = response.peekBody(maxBytes + 1)
                if (body.contentLength() > maxBytes) {
                    body.close()
                    throw IOException("Podcast document is too large")
                }
                response.request.url.toString() to body.string()
            }
        }

    suspend fun feed(location: String): PodcastFeed = withContext(Dispatchers.IO) {
        val feedUrl = podcastLink(location) ?: throw IOException("Invalid feed URL")
        val (responseUrl, body) = text(feedUrl, maxBytes = 16L * 1024 * 1024)
        PodcastFeedReader.read(body, feedUrl, responseUrl)
    }
}

internal object PodcastDirectory {
    suspend fun search(query: String, country: String): List<PodcastResult> = coroutineScope {
        val apple = async {
            available {
                appleResults(withQuery("https://itunes.apple.com/search", "media" to "podcast", "entity" to "podcast",
                    "term" to query, "country" to country, "limit" to "25")).map { it.second }
            }
        }
        val fyyd = async {
            available {
                val body = PodcastNetwork.text(withQuery("https://api.fyyd.de/0.2/search/podcast", "title" to query, "count" to "25")).second
                JSONObject(body).getJSONArray("data").objects().mapNotNull {
                    result(it.optString("title"), it.optString("author"), it.optString("imgURL"), it.optString("xmlURL"))
                }
            }
        }
        val gpodder = async {
            available {
                val body = PodcastNetwork.text(withQuery("https://gpodder.net/search.json", "q" to query, "scale_logo" to "128")).second
                JSONArray(body).objects().mapNotNull {
                    result(it.optString("title"), "", it.optString("scaled_logo_url").ifBlank { it.optString("logo_url") },
                        it.optString("url"))
                }
            }
        }
        val outcomes = listOf(apple.await(), fyyd.await(), gpodder.await())
        if (outcomes.none { it.isSuccess }) throw IOException("Podcast directories unavailable", outcomes.first().exceptionOrNull())
        outcomes.flatMap { it.getOrDefault(emptyList()) }.distinctBy { it.feed }
    }

    suspend fun top(country: String, genre: Int? = null): List<PodcastResult> {
        val region = country.lowercase(Locale.ROOT)
        val path = "/api/v2/$region/podcasts/top/100/podcasts.json"
        val marketing = available { PodcastNetwork.text("https://rss.applemarketingtools.com$path").second }.getOrNull()
            ?: available { PodcastNetwork.text("https://rss.marketingtools.apple.com$path").second }.getOrNull()
        val ids = marketing?.let { body ->
            JSONObject(body).getJSONObject("feed").getJSONArray("results").objects()
                .filter { show -> genre == null || show.optJSONArray("genres")?.objects().orEmpty().any {
                    it.optString("genreId") == genre.toString()
                } }
                .map { it.optString("id") }.filter(String::isNotBlank)
        }.orEmpty()
        if (ids.isNotEmpty()) return resolveChart(ids.take(25), country)
        val genrePath = genre?.let { "/genre=$it" }.orEmpty()
        val legacy = PodcastNetwork.text("https://itunes.apple.com/$region/rss/toppodcasts/limit=25$genrePath/json").second
        val entries = JSONObject(legacy).optJSONObject("feed")?.optJSONArray("entry")?.objects().orEmpty()
        return resolveChart(entries.mapNotNull {
            it.optJSONObject("id")?.optJSONObject("attributes")?.optString("im:id")
        }.filter(String::isNotBlank), country)
    }

    private suspend fun resolveChart(ids: List<String>, country: String): List<PodcastResult> {
        if (ids.isEmpty()) return emptyList()
        val lookup = appleResults(withQuery("https://itunes.apple.com/lookup", "id" to ids.joinToString(","),
            "entity" to "podcast", "country" to country))
        return lookup.filter { it.first in ids }.sortedBy { ids.indexOf(it.first) }.map { it.second }.distinctBy { it.feed }
    }

    private suspend fun appleResults(url: String): List<Pair<String, PodcastResult>> {
        val body = PodcastNetwork.text(url).second
        return JSONObject(body).getJSONArray("results").objects().mapNotNull {
            val show = result(it.optString("collectionName").ifBlank { it.optString("trackName") },
                it.optString("artistName"), it.optString("artworkUrl600").ifBlank { it.optString("artworkUrl100") },
                it.optString("feedUrl")) ?: return@mapNotNull null
            it.optString("collectionId").ifBlank { it.optString("trackId") } to show
        }
    }

    private fun result(title: String, author: String, image: String, feed: String): PodcastResult? {
        val url = podcastLink(feed) ?: return null
        return PodcastResult(podcastText(title).ifBlank { url }, podcastText(author), podcastLink(image), url)
    }

    private fun withQuery(url: String, vararg parameters: Pair<String, String>): String =
        url.toHttpUrl().newBuilder().apply {
            parameters.forEach { (key, value) -> addQueryParameter(key, value) }
        }.build().toString()

    internal suspend fun <T> available(request: suspend () -> T): Result<T> = try {
        Result.success(request())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }
}

internal fun JSONArray.objects(): List<JSONObject> =
    (0 until length()).mapNotNull(::optJSONObject)
