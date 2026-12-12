package com.mochyy.mochymusic.modules.web

import com.mochyy.mochymusic.modules.security.ModuleUrlGuard
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

internal const val SectionResponseLimit = 512 * 1024
private val sectionJson = Json { ignoreUnknownKeys = true }
private val resources = setOf("radio", "podcasts", "audiobooks")
private val itemId = Regex("[A-Za-z0-9._-]{1,128}")

internal fun sectionEndpoint(base: String, resource: String, route: String, query: Map<String, String>): String? {
    val origin = base.toHttpUrlOrNull()?.takeIf { ModuleUrlGuard.isSafeRemoteUrl(base, checkBlockedHosts = false,
        reach = ModuleUrlGuard.thisPhonePortOf(base)?.let { ModuleUrlGuard.Reach.ThisPhone(it) }
            ?: ModuleUrlGuard.Reach.LocalNetwork) } ?: return null
    if (resource !in resources || route != "search" && (resource != "audiobooks" || !itemId.matches(route))) return null
    if (route == "." || route == "..") return null
    return origin.newBuilder().query(null).fragment(null).addPathSegment(resource).addPathSegment(route).apply {
        query.forEach { (key, value) -> addQueryParameter(key, value.take(300)) }
    }.build().toString()
}

internal fun sectionMedia(raw: String?): String? =
    raw?.trim()?.toHttpUrlOrNull()?.takeIf { it.isHttps && ModuleUrlGuard.isSafeRemoteUrl(raw) }?.toString()

@Serializable
internal data class SectionStation(
    val id: String,
    val name: String,
    val url: String,
    val logo: String? = null,
    val country: String = "",
    val genre: String = "",
    val city: String = "",
    val hls: Boolean = false,
)

@Serializable
internal data class SectionPodcast(
    val title: String,
    val feed: String,
    val author: String = "",
    val image: String? = null,
)

@Serializable
internal data class SectionChapter(val title: String, val url: String, val durationMs: Long = 0)

@Serializable
internal data class SectionBook(
    val id: String,
    val title: String,
    val author: String = "",
    val language: String? = null,
    val cover: String? = null,
    val description: String? = null,
    val durationMs: Long = 0,
    val chapters: List<SectionChapter> = emptyList(),
)

private inline fun <reified T> sectionDecode(body: ByteArray): T? =
    body.takeIf { it.size in 1..SectionResponseLimit }
        ?.let { runCatching { sectionJson.decodeFromString<T>(it.decodeToString()) }.getOrNull() }

internal fun readSectionRadio(body: ByteArray): List<SectionStation> =
    sectionDecode<List<SectionStation>>(body).orEmpty().take(100).mapNotNull { station ->
        val url = sectionMedia(station.url) ?: return@mapNotNull null
        if (!itemId.matches(station.id) || station.name.isBlank()) return@mapNotNull null
        station.copy(name = station.name.take(160), url = url, logo = sectionMedia(station.logo),
            country = station.country.take(80), city = station.city.take(80), genre = station.genre.take(160))
    }.distinctBy { it.id }

internal fun readSectionPodcasts(body: ByteArray): List<SectionPodcast> =
    sectionDecode<List<SectionPodcast>>(body).orEmpty().take(100).mapNotNull { show ->
        val feed = sectionMedia(show.feed) ?: return@mapNotNull null
        if (show.title.isBlank()) return@mapNotNull null
        show.copy(title = show.title.take(160), author = show.author.take(160), feed = feed, image = sectionMedia(show.image))
    }.distinctBy { it.feed }

internal fun readSectionBooks(body: ByteArray): List<SectionBook> =
    sectionDecode<List<SectionBook>>(body).orEmpty().take(60).mapNotNull(::validBook).distinctBy { it.id }

internal fun readSectionBook(body: ByteArray, id: String): SectionBook? =
    sectionDecode<SectionBook>(body)?.takeIf { it.id == id }?.let(::validBook)

private fun validBook(book: SectionBook): SectionBook? {
    if (!itemId.matches(book.id) || book.id == "." || book.id == ".." || book.title.isBlank()) return null
    val chapters = book.chapters.take(2_000).mapNotNull { chapter ->
        val url = sectionMedia(chapter.url) ?: return@mapNotNull null
        chapter.copy(title = chapter.title.take(160), url = url, durationMs = chapter.durationMs.coerceIn(0L, 86_400_000L))
    }
    return book.copy(chapters = chapters, cover = sectionMedia(book.cover), title = book.title.take(160),
        author = book.author.take(160), language = book.language?.take(24), description = book.description?.take(4_000),
        durationMs = book.durationMs.coerceIn(0L, 100_000_000_000L))
}

