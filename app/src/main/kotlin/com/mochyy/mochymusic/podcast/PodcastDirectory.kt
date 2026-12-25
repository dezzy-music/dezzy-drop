/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Basado en AntennaPod (net/discovery), by the AntennaPod contributors.
 * https://github.com/AntennaPod/AntennaPod
 */
package com.mochyy.mochymusic.podcast

import android.content.Context
import androidx.annotation.StringRes
import com.mochyy.mochymusic.BuildConfig
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.modules.web.sectionRegistry
import com.mochyy.mochymusic.utils.OfflineMode
import com.mochyy.mochymusic.utils.await
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.Locale
import java.util.concurrent.TimeUnit

internal const val PodcastChartLimit = 200
internal const val PodcastChartBatchSize = 25

internal enum class PodcastGenre(val genreId: Int?, @StringRes val labelRes: Int?) {
    Top(null, null),
    Arts(1301, R.string.podcast_genre_arts),
    Business(1321, R.string.podcast_genre_business),
    Comedy(1303, R.string.podcast_genre_comedy),
    Education(1304, R.string.podcast_genre_education),
    Fiction(1483, R.string.podcast_genre_fiction),
    Government(1511, R.string.podcast_genre_government),
    HealthFitness(1512, R.string.podcast_genre_health),
    History(1487, R.string.podcast_genre_history),
    KidsFamily(1305, R.string.podcast_genre_kids),
    Leisure(1502, R.string.podcast_genre_leisure),
    Music(1310, R.string.podcast_genre_music),
    News(1489, R.string.podcast_genre_news),
    ReligionSpirituality(1314, R.string.podcast_genre_religion),
    Science(1533, R.string.podcast_genre_science),
    SocietyCulture(1324, R.string.podcast_genre_society),
    Sports(1545, R.string.podcast_genre_sports),
    TvFilm(1309, R.string.podcast_genre_tv_film),
    Technology(1318, R.string.podcast_genre_technology),
    TrueCrime(1488, R.string.podcast_genre_true_crime),
}

internal data class PodcastResult(
    val title: String,
    val author: String,
    val image: String?,
    val feed: String,
)

internal data class PodcastSearchCursor(
    val fyydPage: Int = 0,
    val fyydDone: Boolean = false,
) {
    val isInitial: Boolean get() = fyydPage == 0 && !fyydDone
}

internal data class PodcastSearchPage(
    val results: List<PodcastResult>,
    val nextCursor: PodcastSearchCursor?,
)

internal data class FyydSearchPage(
    val results: List<PodcastResult>,
    val nextPage: Int?,
)

internal fun parseFyydSearchPage(body: String): FyydSearchPage {
    val root = JSONObject(body)
    val items = root.optJSONArray("data")?.objects().orEmpty().mapNotNull {
        PodcastDirectory.buildResult(
            it.optString("title"),
            it.optString("author"),
            it.optString("imgURL"),
            it.optString("xmlURL"),
        )
    }
    val paging = root.optJSONObject("meta")?.optJSONObject("paging")
    val nextPage = if (paging != null && !paging.isNull("next_page")) {
        paging.optInt("next_page", -1).takeIf { it >= 0 }
    } else {
        null
    }
    return FyydSearchPage(items, nextPage)
}

internal object PodcastNetwork {
    val userAgent = "Dezzy/${BuildConfig.VERSION_NAME}"
    private val http = com.mochyy.mochymusic.modules.web.sectionMediaHttp.newBuilder()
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

    suspend fun feed(context: Context, location: String): PodcastFeed = withContext(Dispatchers.IO) {
        val feedUrl = podcastLink(location) ?: throw IOException("Invalid feed URL")
        if (!sectionRegistry(context).permitsPodcastAddress(feedUrl, saving = false)) {
            throw IOException(context.getString(R.string.module_lossless_required))
        }
        val (responseUrl, body) = text(feedUrl, maxBytes = 16L * 1024 * 1024)
        PodcastFeedReader.read(body, feedUrl, responseUrl)
    }
}

internal object PodcastDirectory {
    suspend fun searchPage(
        query: String,
        country: String,
        cursor: PodcastSearchCursor,
    ): PodcastSearchPage {
        if (cursor.fyydPage > 0) {
            if (cursor.fyydDone) return PodcastSearchPage(emptyList(), null)
            val body = PodcastNetwork.text(
                withQuery(
                    "https://api.fyyd.de/0.2/search/podcast",
                    "title" to query,
                    "count" to "50",
                    "page" to cursor.fyydPage.toString(),
                ),
            ).second
            val fyydPage = parseFyydSearchPage(body)
            val next = fyydPage.nextPage?.let { PodcastSearchCursor(fyydPage = it, fyydDone = false) }
            return PodcastSearchPage(fyydPage.results.distinctBy { it.feed }, next)
        }

        return coroutineScope {
            val apple = async {
                available {
                    appleResults(
                        withQuery(
                            "https://itunes.apple.com/search",
                            "media" to "podcast",
                            "entity" to "podcast",
                            "term" to query,
                            "country" to country,
                            "limit" to PodcastChartLimit.toString(),
                        ),
                    ).map { it.second }
                }
            }
            val fyyd = async {
                available {
                    val body = PodcastNetwork.text(
                        withQuery(
                            "https://api.fyyd.de/0.2/search/podcast",
                            "title" to query,
                            "count" to "50",
                            "page" to "0",
                        ),
                    ).second
                    parseFyydSearchPage(body)
                }
            }
            val gpodder = async {
                available {
                    val body = PodcastNetwork.text(
                        withQuery(
                            "https://gpodder.net/search.json",
                            "q" to query,
                            "scale_logo" to "128",
                        ),
                    ).second
                    JSONArray(body).objects().mapNotNull {
                        buildResult(
                            it.optString("title"),
                            "",
                            it.optString("scaled_logo_url").ifBlank { it.optString("logo_url") },
                            it.optString("url"),
                        )
                    }
                }
            }

            val appleRes = apple.await()
            val fyydRes = fyyd.await()
            val gpodderRes = gpodder.await()
            if (appleRes.isFailure && fyydRes.isFailure && gpodderRes.isFailure) {
                throw IOException("Podcast directories unavailable", appleRes.exceptionOrNull())
            }
            val merged = buildList {
                addAll(appleRes.getOrDefault(emptyList()))
                addAll(fyydRes.getOrNull()?.results.orEmpty())
                addAll(gpodderRes.getOrDefault(emptyList()))
            }.distinctBy { it.feed }
            val nextFyyd = fyydRes.getOrNull()?.nextPage?.let { PodcastSearchCursor(fyydPage = it, fyydDone = false) }
            PodcastSearchPage(merged, nextFyyd)
        }
    }

    suspend fun topIds(country: String, genre: Int? = null): List<String> {
        val region = country.lowercase(Locale.ROOT)
        val genrePath = genre?.let { "/genre=$it" }.orEmpty()
        val rssIds = available {
            val rss = PodcastNetwork.text(
                "https://itunes.apple.com/$region/rss/toppodcasts/limit=$PodcastChartLimit$genrePath/json",
            ).second
            val entries = JSONObject(rss).optJSONObject("feed")?.optJSONArray("entry")?.objects().orEmpty()
            entries.mapNotNull {
                it.optJSONObject("id")?.optJSONObject("attributes")?.optString("im:id")
            }.filter(String::isNotBlank).distinct().take(PodcastChartLimit)
        }.getOrNull().orEmpty()
        if (rssIds.isNotEmpty()) return rssIds

        val path = "/api/v2/$region/podcasts/top/100/podcasts.json"
        val marketing = available { PodcastNetwork.text("https://rss.applemarketingtools.com$path").second }.getOrNull()
            ?: available { PodcastNetwork.text("https://rss.marketingtools.apple.com$path").second }.getOrNull()
        val ids = marketing?.let { body ->
            JSONObject(body).getJSONObject("feed").getJSONArray("results").objects()
                .filter { show ->
                    genre == null || show.optJSONArray("genres")?.objects().orEmpty().any {
                        it.optString("genreId") == genre.toString()
                    }
                }
                .map { it.optString("id") }
                .filter(String::isNotBlank)
                .distinct()
        }.orEmpty()
        if (ids.isNotEmpty()) return ids
        throw IOException("Apple podcast chart unavailable")
    }

    suspend fun resolveChartBatch(
        ids: List<String>,
        offset: Int,
        country: String,
        batchSize: Int = PodcastChartBatchSize,
    ): Pair<List<PodcastResult>, Int?> {
        if (offset >= ids.size) return emptyList<PodcastResult>() to null
        val end = minOf(offset + batchSize, ids.size)
        val slice = ids.subList(offset, end)
        val resolved = resolveChart(slice, country)
        val nextOffset = if (end < ids.size) end else null
        return resolved to nextOffset
    }

    private suspend fun resolveChart(ids: List<String>, country: String): List<PodcastResult> {
        if (ids.isEmpty()) return emptyList()
        val lookup = appleResults(
            withQuery(
                "https://itunes.apple.com/lookup",
                "id" to ids.joinToString(","),
                "entity" to "podcast",
                "country" to country,
            ),
        )
        return lookup.filter { it.first in ids }
            .sortedBy { ids.indexOf(it.first) }
            .map { it.second }
            .distinctBy { it.feed }
    }

    private suspend fun appleResults(url: String): List<Pair<String, PodcastResult>> {
        val body = PodcastNetwork.text(url).second
        return JSONObject(body).getJSONArray("results").objects().mapNotNull {
            val show = buildResult(
                it.optString("collectionName").ifBlank { it.optString("trackName") },
                it.optString("artistName"),
                it.optString("artworkUrl600").ifBlank { it.optString("artworkUrl100") },
                it.optString("feedUrl"),
            ) ?: return@mapNotNull null
            it.optString("collectionId").ifBlank { it.optString("trackId") } to show
        }
    }

    internal fun buildResult(title: String, author: String, image: String, feed: String): PodcastResult? {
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
