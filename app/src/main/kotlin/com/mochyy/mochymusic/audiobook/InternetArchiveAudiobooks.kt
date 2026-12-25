package com.mochyy.mochymusic.audiobook

import android.content.Context
import android.util.AtomicFile
import com.mochyy.mochymusic.BuildConfig
import com.mochyy.mochymusic.podcast.podcastId
import com.mochyy.mochymusic.utils.OfflineMode
import com.mochyy.mochymusic.utils.await
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup
import timber.log.Timber
import java.io.File
import java.io.IOException
import java.time.Duration
import java.util.Locale
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

internal data class ArchivePage(
    val books: List<Audiobook>,
    val count: Int,
    val rawSize: Int = books.size,
    val reachedDepthLimit: Boolean = false,
    val builtinError: Throwable? = null,
)

@Singleton
class InternetArchiveAudiobooks @Inject constructor(@ApplicationContext private val context: Context) {
    private val cacheLock = Mutex()
    private val http = OkHttpClient.Builder().followSslRedirects(false)
        .callTimeout(16, TimeUnit.SECONDS).build()
    private val cacheDir get() = File(context.cacheDir, "archive_audiobooks")

    internal suspend fun search(
        text: String, language: ArchiveLanguage, genre: ArchiveGenre?, alphabetical: Boolean, page: Int,
    ): ArchivePage {
        if ((page - 1) * ArchiveRows >= ArchiveDeepPagingLimit) {
            return ArchivePage(emptyList(), count = 0, rawSize = 0, reachedDepthLimit = true)
        }
        val query = buildList {
            add("collection:audio_bookspoetry")
            add("mediatype:audio")
            when (language) {
                ArchiveLanguage.Spanish -> add("language:(spa OR Spanish OR español)")
                ArchiveLanguage.English -> add("language:(eng OR English)")
                ArchiveLanguage.All -> Unit
            }
            if (genre != null) add("subject:(${genre.subjects.joinToString(" OR ", transform = ::archivePhrase)})")
            val words = text.trim().take(250).split(Regex("\\s+")).filter(String::isNotBlank)
            if (words.isNotEmpty()) {
                val terms = words.joinToString(" AND ", transform = ::archivePhrase)
                add("(title:($terms) OR creator:($terms) OR subject:($terms))")
            }
        }.joinToString(" AND ")
        val url = ArchiveBase.newBuilder().addPathSegment("advancedsearch.php")
            .addQueryParameter("q", query)
            .apply {
                listOf("identifier", "title", "creator", "language", "downloads", "runtime", "audio_count")
                    .forEach { addQueryParameter("fl[]", it) }
            }
            .addQueryParameter("sort[]", if (alphabetical) "titleSorter asc" else "downloads desc")
            .addQueryParameter("sort[]", "identifier asc")
            .addQueryParameter("rows", ArchiveRows.toString())
            .addQueryParameter("page", page.toString())
            .addQueryParameter("output", "json")
            .build()
        val parsed = cached(url, ::parseArchiveSearch)
        val depthReached = page * ArchiveRows >= ArchiveDeepPagingLimit && parsed.count > ArchiveDeepPagingLimit
        return if (depthReached) parsed.copy(reachedDepthLimit = true) else parsed
    }

    internal suspend fun book(identifier: String): Audiobook {
        require(validArchiveId(identifier))
        val url = ArchiveBase.newBuilder().addPathSegment("metadata").addPathSegment(identifier).build()
        return cached(url) { readArchiveMetadata(it, identifier) }
    }

    private suspend fun <T> cached(url: HttpUrl, parse: (String) -> T): T = withContext(Dispatchers.IO) {
        val file = File(cacheDir, podcastId(url.toString()) + ".json")
        val cache = AtomicFile(file)
        val age = System.currentTimeMillis() - file.lastModified()
        val online = !OfflineMode.isOn
        val stored = cacheLock.withLock {
            if (file.isFile && (!online || age in 0L until 86_400_000L)) {
                runCatching { parse(cache.readFully().decodeToString()) }.getOrNull()
            } else null
        }
        if (stored != null) return@withContext stored
        if (!online) throw IOException("Offline mode")
        val request = Request.Builder().url(url).header("User-Agent", "Dezzy/${BuildConfig.VERSION_NAME}").build()
        val body = http.newCall(request).await().use { response ->
            if (!response.isSuccessful) throw IOException("Internet Archive HTTP ${response.code}")
            response.peekBody(12L * 1024 * 1024 + 1).use {
                if (it.contentLength() > 12L * 1024 * 1024) throw IOException("Archive metadata is too large")
                it.string()
            }
        }
        val result = parse(body)
        cacheLock.withLock {
            try {
                val stream = cache.startWrite()
                try {
                    stream.write(body.encodeToByteArray())
                    cache.finishWrite(stream)
                } catch (e: Exception) {
                    cache.failWrite(stream)
                    throw e
                }
                cacheDir.listFiles { item -> item.name.endsWith(".json") }
                    ?.sortedByDescending { it.lastModified() }?.drop(96)?.forEach { it.delete() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.w(e, "Could not cache Archive audiobooks")
            }
        }
        result
    }
}

internal const val ArchiveRows = 30
internal const val ArchiveDeepPagingLimit = 10_000
private val ArchiveBase = "https://archive.org/".toHttpUrl()

private fun archivePhrase(raw: String): String = "\"" + raw.replace("\\", "\\\\").replace("\"", "\\\"") + "\""

internal fun archiveTime(raw: String?): Long {
    val value = raw?.trim().orEmpty()
    if (value.isEmpty()) return 0L
    if (value.startsWith("PT", ignoreCase = true)) {
        return runCatching { Duration.parse(value.uppercase(Locale.ROOT)).toMillis() }.getOrDefault(0L).coerceAtLeast(0L)
    }
    val parts = value.replace(',', '.').split(':')
    if (parts.size !in 1..3) return 0L
    val seconds = parts.fold(0.0) { elapsed, part ->
        val number = part.toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0 } ?: return 0L
        elapsed * 60 + number
    }
    return (seconds * 1000).toLong()
}

private fun parseArchiveSearch(body: String): ArchivePage {
    val root = Json.parseToJsonElement(body).jsonObject
    val errorText = root.value("error")
    if (errorText != null && errorText.contains("DEEP_PAGING", ignoreCase = true)) {
        return ArchivePage(emptyList(), count = 0, rawSize = 0, reachedDepthLimit = true)
    }
    val response = root["response"]?.jsonObject
        ?: throw IOException("Missing Archive search response")
    val docs = response.list("docs")
    val books = docs.mapNotNull { element ->
        val row = element as? JsonObject ?: return@mapNotNull null
        val id = row.value("identifier")?.takeIf(::validArchiveId) ?: return@mapNotNull null
        val title = row.value("title") ?: return@mapNotNull null
        Audiobook(
            id = "ia_$id", title = cleanArchiveText(title),
            author = row.values("creator").joinToString(", ", transform = ::cleanArchiveText),
            language = row.values("language").joinToString(", ").ifBlank { null },
            coverUrl = archiveCover(id), archiveId = id, source = AudiobookSource.INTERNET_ARCHIVE,
            totalDurationMs = row.values("runtime").maxOfOrNull(::archiveTime) ?: 0L,
            catalogChapterCount = row.value("audio_count")?.toIntOrNull()?.takeIf { it > 0 },
        )
    }
    return ArchivePage(books, response.value("numFound")?.toIntOrNull() ?: books.size, rawSize = docs.size)
}

internal fun readArchiveMetadata(body: String, identifier: String): Audiobook {
    require(validArchiveId(identifier))
    val root = Json.parseToJsonElement(body).jsonObject
    val entry = root["metadata"] as? JsonObject ?: throw IOException("Missing Archive item metadata")
    val collections = entry.values("collection")
    if (entry.value("mediatype") != "audio" ||
        collections.none { it == "audio_bookspoetry" || it == "librivoxaudio" }
    ) throw IOException("Item outside the audiobook collection")

    val files = root.list("files").mapNotNull { element ->
        val file = element as? JsonObject ?: return@mapNotNull null
        val name = file.value("name")?.takeIf(::safeArchiveFilename) ?: return@mapNotNull null
        ArchiveFile(name, file.value("format").orEmpty(), file.value("original"), file.value("title"),
            archiveTime(file.value("length")), file.value("private") == "true")
    }
    val fileByName = files.associateBy { it.name }
    fun original(file: ArchiveFile): String {
        var origin = file.original ?: return file.name
        val seen = mutableSetOf(file.name)
        while (seen.add(origin)) {
            origin = fileByName[origin]?.original ?: return origin
        }
        return file.name
    }
    val byChapter = files.filter { it.preference != null && !it.restricted }
        .groupBy { archiveChapterName(original(it)) }
    val chapters = byChapter.toList().sortedWith { left, right -> compareArchiveNames(left.first, right.first) }
        .mapIndexed { index, (key, variants) ->
            val chosen = variants.minBy { it.preference ?: Int.MAX_VALUE }
            val originalFile = fileByName[original(chosen)]
            val name = chosen.title ?: originalFile?.title
            val title = name?.let(::cleanArchiveText)?.takeIf(String::isNotBlank) ?: key.substringAfterLast('/')
            AudiobookChapter(
                id = podcastId(key), index = index, title = title,
                audioUrl = ArchiveBase.newBuilder().addPathSegment("download").addPathSegment(identifier)
                    .apply { chosen.name.split('/').forEach { addPathSegment(it) } }.build().toString(),
                durationMs = chosen.length.takeIf { it > 0 } ?: variants.maxOf { it.length }
                    .takeIf { it > 0 } ?: originalFile?.length ?: 0L,
                archiveNames = (variants.map { archiveChapterName(it.name) } + key).distinct(),
            )
        }
    val ratings = root.list("reviews").mapNotNull {
        (it as? JsonObject)?.value("stars")?.toDoubleOrNull()?.takeIf { stars -> stars in 1.0..5.0 }
    }
    return Audiobook(
        id = "ia_$identifier", title = entry.value("title")?.let(::cleanArchiveText) ?: identifier,
        author = entry.values("creator").joinToString(", ", transform = ::cleanArchiveText),
        narrator = entry.values("narrator").joinToString(", ", transform = ::cleanArchiveText),
        coverUrl = archiveCover(identifier), description = entry.value("description")?.let(::cleanArchiveText),
        language = entry.values("language").joinToString(", ").ifBlank { null },
        chapters = chapters, totalDurationMs = if (chapters.isNotEmpty() && chapters.all { it.durationMs > 0L }) {
            chapters.sumOf { it.durationMs }
        } else archiveTime(entry.value("runtime")), source = AudiobookSource.INTERNET_ARCHIVE,
        archiveId = identifier, rating = ratings.takeIf { it.isNotEmpty() }?.average(),
    )
}

private data class ArchiveFile(
    val name: String, val format: String, val original: String?, val title: String?,
    val length: Long, val restricted: Boolean,
) {
    val preference: Int?
        get() {
            val extension = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
            if (extension != "mp3" && extension != "ogg" && extension != "oga") return null
            return when (format.lowercase(Locale.ROOT).replace(" ", "")) {
                "64kbpsmp3" -> 0
                "vbrmp3" -> 1
                else -> 2
            }
        }
}

private val ArchiveBitrateSuffix = Regex("(?i)[_. -]+(?:64kb(?:ps)?|vbr|128kb(?:ps)?|ogg)$")
internal fun archiveChapterName(path: String): String =
    path.substringBeforeLast('.').replace(ArchiveBitrateSuffix, "").lowercase(Locale.ROOT)

internal fun legacyChapterName(url: String): String? =
    url.toHttpUrlOrNull()?.pathSegments?.lastOrNull()?.let(::archiveChapterName)

private fun safeArchiveFilename(value: String): Boolean =
    value.split('/').all { it.isNotBlank() && it != "." && it != ".." } && '\\' !in value

private val ArchiveNameParts = Regex("[0-9]+|[^0-9]+")
private fun compareArchiveNames(left: String, right: String): Int {
    val a = ArchiveNameParts.findAll(left).map { it.value }.toList()
    val b = ArchiveNameParts.findAll(right).map { it.value }.toList()
    for ((x, y) in a.zip(b)) {
        val compared = if (x.first().isDigit() && y.first().isDigit()) {
            val nx = x.trimStart('0')
            val ny = y.trimStart('0')
            nx.length.compareTo(ny.length).takeIf { it != 0 } ?: nx.compareTo(ny)
        } else x.compareTo(y)
        if (compared != 0) return compared
    }
    return a.size.compareTo(b.size).takeIf { it != 0 } ?: left.compareTo(right)
}

private fun archiveCover(id: String): String = "https://archive.org/services/img/$id"
private fun cleanArchiveText(value: String): String = Jsoup.parse(value).text()
private fun JsonObject.list(key: String): List<JsonElement> = (get(key) as? JsonArray).orEmpty()
private fun JsonObject.values(key: String): List<String> = when (val value = get(key)) {
    is JsonArray -> value.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf(String::isNotEmpty) }
    is JsonPrimitive -> listOfNotNull(value.contentOrNull?.trim()?.takeIf(String::isNotEmpty))
    else -> emptyList()
}
private fun JsonObject.value(key: String): String? = values(key).firstOrNull()
