package com.mochyy.mochymusic.audiobook

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class LibriVoxAndGutenbergClient @Inject constructor() {

    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    /**
     * Fetches LibriVox audiobooks via Internet Archive `advancedsearch.php` (filtered by language/query),
     * then enriches with LibriVox API (`extended=1`) or Internet Archive metadata for chapters & `url_text_source`.
     */
    suspend fun fetchCatalog(
        query: String? = null,
        languageCode: String = Locale.getDefault().language,
    ): Result<List<Audiobook>> = withContext(Dispatchers.IO) {
        runCatching {
            val iaQuery = buildIaSearchQuery(query = query, languageCode = languageCode)
            val encodedQ = URLEncoder.encode(iaQuery, "UTF-8")
            val url = "https://archive.org/advancedsearch.php?q=$encodedQ" +
                "&fl[]=identifier,title,creator,language&rows=18&output=json"

            val body = httpGet(url) ?: error("Failed to query Internet Archive")
            val root = json.parseToJsonElement(body).jsonObject
            val docs = root["response"]?.jsonObject?.get("docs")?.jsonArray ?: return@runCatching emptyList()

            val books = mutableListOf<Audiobook>()
            for (docEl in docs) {
                val doc = docEl.jsonObject
                val identifier = doc["identifier"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: continue
                val title = doc["title"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: continue
                val creator = doc["creator"]?.jsonPrimitive?.contentOrNull ?: "Unknown"
                val lang = doc["language"]?.jsonPrimitive?.contentOrNull

                books.add(
                    Audiobook(
                        id = "ia_$identifier",
                        title = title,
                        author = creator,
                        narrator = "LibriVox",
                        coverUrl = "https://archive.org/services/img/$identifier",
                        language = lang,
                        chapters = emptyList(),
                        syncType = SyncType.AUDIO_ONLY,
                        source = AudiobookSource.LIBRIVOX,
                    )
                )
            }
            books
        }
    }

    /**
     * Loads full chapters, narrator, duration, and `url_text_source` from LibriVox API
     * (falling back to Internet Archive metadata if LibriVox title lookup misses).
     */
    suspend fun fetchBookDetails(book: Audiobook): Audiobook = withContext(Dispatchers.IO) {
        if (book.chapters.isNotEmpty()) return@withContext book
        val identifier = book.id.removePrefix("ia_")

        // 1. Try LibriVox API by title first
        val lvMatch = runCatching {
            val cleanTitle = book.title.substringBefore('(').trim()
            val encoded = URLEncoder.encode("^$cleanTitle", "UTF-8")
            val lvUrl = "https://librivox.org/api/feed/audiobooks?format=json&extended=1&title=$encoded"
            val body = httpGet(lvUrl) ?: return@runCatching null
            val root = json.parseToJsonElement(body).jsonObject
            val booksEl = root["books"] ?: return@runCatching null
            val arr = when (booksEl) {
                is JsonArray -> booksEl
                is JsonObject -> JsonArray(booksEl.values.toList())
                else -> JsonArray(emptyList())
            }
            arr.mapNotNull { runCatching { it.jsonObject }.getOrNull() }
                .firstOrNull { obj ->
                    val iaUrl = obj["url_iarchive"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    iaUrl.contains(identifier, ignoreCase = true)
                } ?: arr.firstOrNull()?.jsonObject
        }.getOrNull()

        if (lvMatch != null) {
            val parsed = parseLibriVoxBook(lvMatch, fallbackId = book.id, fallbackIdentifier = identifier)
            if (parsed.chapters.isNotEmpty()) return@withContext parsed
        }

        // 2. Fallback: Internet Archive /metadata/{identifier}
        runCatching {
            val metaBody = httpGet("https://archive.org/metadata/$identifier") ?: return@runCatching book
            val metaRoot = json.parseToJsonElement(metaBody).jsonObject
            val files = metaRoot["files"]?.jsonArray.orEmpty()
            val mp3Files = files.mapNotNull { it.jsonObject }
                .filter { f ->
                    val name = f["name"]?.jsonPrimitive?.contentOrNull.orEmpty().lowercase()
                    val format = f["format"]?.jsonPrimitive?.contentOrNull.orEmpty().lowercase()
                    name.endsWith(".mp3") && !format.contains("64kbps")
                }
                .sortedBy { it["track"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 999 }

            val chapters = mp3Files.mapIndexed { idx, f ->
                val name = f["name"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val chTitle = f["title"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                    ?: "Chapter ${idx + 1}"
                val lenSec = f["length"]?.jsonPrimitive?.contentOrNull?.toDoubleOrNull()?.toLong() ?: 0L
                val encodedFile = URLEncoder.encode(name, "UTF-8").replace("+", "%20")
                AudiobookChapter(
                    id = "${book.id}_ch_$idx",
                    index = idx,
                    title = chTitle,
                    audioUrl = "https://archive.org/download/$identifier/$encodedFile",
                    durationMs = lenSec * 1000L,
                )
            }
            if (chapters.isEmpty()) book else book.copy(
                chapters = chapters,
                totalDurationMs = chapters.sumOf { it.durationMs },
            )
        }.getOrDefault(book)
    }

    private fun parseLibriVoxBook(
        obj: JsonObject,
        fallbackId: String,
        fallbackIdentifier: String,
    ): Audiobook {
        val rawId = obj["id"]?.jsonPrimitive?.contentOrNull ?: fallbackId
        val bookId = fallbackId.ifBlank { "lv_$rawId" }
        val title = cleanHtml(obj["title"]?.jsonPrimitive?.contentOrNull.orEmpty()).ifBlank { "Untitled" }
        val description = cleanHtml(obj["description"]?.jsonPrimitive?.contentOrNull.orEmpty()).takeIf { it.isNotBlank() }
        val language = obj["language"]?.jsonPrimitive?.contentOrNull
        val totalSecs = obj["totaltimesecs"]?.jsonPrimitive?.intOrNull
            ?: obj["totaltimesecs"]?.jsonPrimitive?.contentOrNull?.toIntOrNull()
            ?: 0

        val authorsArr = (obj["authors"] as? JsonArray).orEmpty()
        val author = authorsArr.mapNotNull { a ->
            val ao = a as? JsonObject ?: return@mapNotNull null
            val first = ao["first_name"]?.jsonPrimitive?.contentOrNull.orEmpty().trim()
            val last = ao["last_name"]?.jsonPrimitive?.contentOrNull.orEmpty().trim()
            "$first $last".trim().takeIf { it.isNotEmpty() }
        }.joinToString(", ").ifBlank { "Unknown" }

        val urlIArchive = obj["url_iarchive"]?.jsonPrimitive?.contentOrNull
        val iaIdentifier = extractIaIdentifier(urlIArchive) ?: fallbackIdentifier
        val coverUrl = "https://archive.org/services/img/$iaIdentifier"
        val urlTextSource = obj["url_text_source"]?.jsonPrimitive?.contentOrNull

        val sectionsArr = (obj["sections"] as? JsonArray).orEmpty()
        val chapters = sectionsArr.mapIndexedNotNull { idx, sEl ->
            val so = sEl as? JsonObject ?: return@mapIndexedNotNull null
            val listenUrl = so["listen_url"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                ?: return@mapIndexedNotNull null
            val secTitle = cleanHtml(so["title"]?.jsonPrimitive?.contentOrNull.orEmpty())
                .ifBlank { "Chapter ${idx + 1}" }
            val playtimeSec = so["playtime"]?.jsonPrimitive?.intOrNull
                ?: so["playtime"]?.jsonPrimitive?.contentOrNull?.toIntOrNull()
                ?: 0
            val readers = (so["readers"] as? JsonArray).orEmpty()
                .mapNotNull { (it as? JsonObject)?.get("display_name")?.jsonPrimitive?.contentOrNull }
                .firstOrNull()
            AudiobookChapter(
                id = "${bookId}_ch_$idx",
                index = idx,
                title = secTitle,
                audioUrl = listenUrl,
                durationMs = playtimeSec * 1000L,
            ) to readers
        }

        val narrator = chapters.mapNotNull { it.second }.firstOrNull() ?: "LibriVox"
        val chapterList = chapters.map { it.first }
        val totalDurationMs = if (totalSecs > 0) totalSecs * 1000L else chapterList.sumOf { it.durationMs }

        return Audiobook(
            id = bookId,
            title = title,
            author = author,
            narrator = narrator,
            coverUrl = coverUrl,
            description = description,
            language = language,
            chapters = chapterList,
            syncType = SyncType.AUDIO_ONLY,
            totalDurationMs = totalDurationMs,
            totalPages = 0,
            source = AudiobookSource.LIBRIVOX,
            localPath = urlTextSource, // Store url_text_source for Gutenberg lookup
        )
    }

    /**
     * Attempts to attach Project Gutenberg plain text:
     * 1. If `url_text_source` (saved in `localPath`) points to `gutenberg.org`, extracts its ID and downloads it directly.
     * 2. Otherwise queries Gutendex (`gutendex.com/books?search=...&languages=...`) and matches ONLY if title, author, AND language match.
     */
    suspend fun tryAttachGutenbergText(book: Audiobook): Audiobook = withContext(Dispatchers.IO) {
        if (book.syncType != SyncType.AUDIO_ONLY || book.chapters.isEmpty()) return@withContext book
        runCatching {
            val directGutenbergId = extractGutenbergId(book.localPath)
            val fullText: String? = if (directGutenbergId != null) {
                httpGet("https://www.gutenberg.org/cache/epub/$directGutenbergId/pg$directGutenbergId.txt")
                    ?: httpGet("https://www.gutenberg.org/files/$directGutenbergId/$directGutenbergId-0.txt")
            } else {
                findGutenbergTextViaGutendex(book)
            }

            if (fullText.isNullOrBlank() || fullText.length < 500) return@runCatching book

            val stripped = stripGutenbergHeaderFooter(fullText)
            val chapterTexts = splitGutenbergIntoChapters(stripped, book.chapters.size)
            if (chapterTexts.size != book.chapters.size) return@runCatching book

            val updatedChapters = book.chapters.mapIndexed { idx, ch ->
                val rawSentences = AudiobookSyncEngine.splitTextIntoSentences(chapterTexts[idx])
                val sentences = AudiobookSyncEngine.distributeApproximateTimings(
                    rawSentences = rawSentences,
                    chapterDurationMs = ch.durationMs.coerceAtLeast(60_000L),
                )
                val words = sentences.sumOf { it.text.split(' ').size }
                val pages = (words / 260).coerceAtLeast(if (sentences.isNotEmpty()) 1 else 0)
                ch.copy(sentences = sentences, pageCountEstimate = pages)
            }

            if (updatedChapters.none { it.sentences.isNotEmpty() }) return@runCatching book

            book.copy(
                chapters = updatedChapters,
                syncType = SyncType.APPROXIMATE_GUTENBERG,
                totalPages = updatedChapters.sumOf { it.pageCountEstimate },
            )
        }.getOrDefault(book)
    }

    private fun findGutenbergTextViaGutendex(book: Audiobook): String? {
        val langCode = reverseLanguageCode(book.language) ?: return null
        val cleanTitle = book.title.substringBefore('(').substringBefore(':').trim()
        val encodedQuery = URLEncoder.encode(cleanTitle, "UTF-8")
        val gutendexUrl = "https://gutendex.com/books?search=$encodedQuery&languages=$langCode"
        val body = httpGet(gutendexUrl) ?: return null
        val results = json.parseToJsonElement(body).jsonObject["results"]?.jsonArray ?: return null

        val targetAuthorLast = book.author.split(' ').lastOrNull()?.lowercase()?.trim().orEmpty()
        if (targetAuthorLast.length < 3) return null

        val match = results.firstOrNull { el ->
            val obj = el.jsonObject
            val gTitle = obj["title"]?.jsonPrimitive?.contentOrNull?.lowercase().orEmpty()
            val gLangs = obj["languages"]?.jsonArray.orEmpty().mapNotNull { it.jsonPrimitive.contentOrNull?.lowercase() }
            val gAuthors = obj["authors"]?.jsonArray.orEmpty().joinToString(" ") {
                it.jsonObject["name"]?.jsonPrimitive?.contentOrNull.orEmpty().lowercase()
            }
            val titleMatches = gTitle.contains(cleanTitle.lowercase().take(18)) ||
                cleanTitle.lowercase().contains(gTitle.take(18))
            val authorMatches = gAuthors.contains(targetAuthorLast)
            val langMatches = langCode in gLangs
            titleMatches && authorMatches && langMatches
        }?.jsonObject ?: return null

        val formats = match["formats"]?.jsonObject ?: return null
        val textUrl = formats.entries.firstOrNull { (mime, _) ->
            mime.startsWith("text/plain")
        }?.value?.jsonPrimitive?.contentOrNull ?: return null

        return httpGet(textUrl)
    }

    private fun httpGet(url: String): String? {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "MochyMusic/1.0 (Audiobooks)")
            .build()
        return client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) null else resp.body?.string()
        }
    }

    private fun buildIaSearchQuery(query: String?, languageCode: String): String {
        val langClause = when (languageCode.lowercase()) {
            "es" -> "language:(Spanish OR spa)"
            "en" -> "language:(English OR eng)"
            "fr" -> "language:(French OR fre)"
            "de" -> "language:(German OR ger)"
            "it" -> "language:(Italian OR ita)"
            "pt" -> "language:(Portuguese OR por)"
            else -> "language:(English OR eng)"
        }
        return if (query.isNullOrBlank()) {
            "collection:librivoxaudio AND $langClause"
        } else {
            val safeQ = query.trim().replace("\"", "")
            "collection:librivoxaudio AND title:($safeQ)"
        }
    }

    companion object {
        /**
         * Extracts a Project Gutenberg book number from `url_text_source`
         * (e.g. "https://www.gutenberg.org/etext/1184" or "https://www.gutenberg.org/ebooks/2000").
         */
        fun extractGutenbergId(urlTextSource: String?): String? {
            if (urlTextSource.isNullOrBlank()) return null
            if (!urlTextSource.contains("gutenberg.org", ignoreCase = true)) return null
            val match = Regex("/(?:ebooks|etext|files)/(\\d+)").find(urlTextSource)
                ?: Regex("(\\d{2,6})(?:[/?#]|$)").find(urlTextSource)
            return match?.groupValues?.getOrNull(1)
        }

        fun stripGutenbergHeaderFooter(text: String): String {
            val startMarker = Regex("\\*\\*\\*\\s*START OF (?:THE|THIS) PROJECT GUTENBERG EBOOK[^*]*\\*\\*\\*", RegexOption.IGNORE_CASE)
            val endMarker = Regex("\\*\\*\\*\\s*END OF (?:THE|THIS) PROJECT GUTENBERG EBOOK[^*]*\\*\\*\\*", RegexOption.IGNORE_CASE)
            val afterStart = startMarker.find(text)?.let { text.substring(it.range.last + 1) } ?: text
            val beforeEnd = endMarker.find(afterStart)?.let { afterStart.substring(0, it.range.first) } ?: afterStart
            return beforeEnd.trim()
        }
    }

    private fun splitGutenbergIntoChapters(text: String, targetCount: Int): List<String> {
        if (targetCount <= 1) return listOf(text)
        val chapterRegex = Regex(
            "(?m)^(?:CHAPTER|CAP[IÍ]TULO|BOOK|LIBRO|PART|PARTE)\\s+[IVXLCDM\\d]+.*$"
        )
        val matches = chapterRegex.findAll(text).toList()
        if (matches.size >= targetCount) {
            val slices = mutableListOf<String>()
            for (i in 0 until targetCount) {
                val start = matches[i].range.first
                val end = if (i + 1 < targetCount) matches[i + 1].range.first else text.length
                slices.add(text.substring(start, end).trim())
            }
            return slices
        }
        val paragraphs = text.split(Regex("\r?\n\r?\n")).filter { it.isNotBlank() }
        if (paragraphs.size < targetCount) return emptyList()
        val perChapter = (paragraphs.size + targetCount - 1) / targetCount
        return paragraphs.chunked(perChapter).take(targetCount).map { it.joinToString("\n\n") }
    }

    private fun extractIaIdentifier(url: String?): String? {
        if (url.isNullOrBlank()) return null
        val marker = "/details/"
        val idx = url.indexOf(marker)
        if (idx < 0) return null
        return url.substring(idx + marker.length).substringBefore('/').substringBefore('?').takeIf { it.isNotBlank() }
    }

    private fun cleanHtml(raw: String): String =
        raw.replace(Regex("<[^>]+>"), " ")
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&apos;", "'")
            .replace("&#39;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&nbsp;", " ")
            .replace(Regex("\\s+"), " ")
            .trim()

    private fun reverseLanguageCode(name: String?): String? = when (name?.lowercase()) {
        "spanish", "español", "spa" -> "es"
        "english", "eng" -> "en"
        "french", "fre", "fra" -> "fr"
        "german", "ger", "deu" -> "de"
        "italian", "ita" -> "it"
        "portuguese", "por" -> "pt"
        else -> null
    }
}
