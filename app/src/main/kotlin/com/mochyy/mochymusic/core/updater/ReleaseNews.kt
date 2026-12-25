package com.mochyy.mochymusic.core.updater

import android.content.Context
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.google.gson.JsonPrimitive
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.Locale
import java.util.zip.ZipInputStream

// what a version brings, as data: the previews and notes travel with each release (novedades.zip) and also inside the APK (assets/novedades), because an installed app can't draw screens it doesn't have yet

enum class NewsKind { New, Improved, Fixed }

data class NewsAction(val title: Map<String, String>, val text: Map<String, String>)

data class NewsCard(
    val title: Map<String, String>,
    val text: Map<String, String>,
    val imageDark: String?,
    val imageLight: String?,
    val icon: String?,
    val open: String?,
    val action: NewsAction?,
) {
    /** The picture for the current look, the other one when only one was given. */
    fun imageFor(dark: Boolean): String? = if (dark) imageDark ?: imageLight else imageLight ?: imageDark
}

data class NewsItem(val icon: String?, val text: Map<String, String>)

data class NewsSection(val kind: NewsKind, val items: List<NewsItem>)

sealed interface NewsSource {
    data object Assets : NewsSource
    data class Folder(val dir: File) : NewsSource
}

data class ReleaseNews(
    val version: String,
    val cards: List<NewsCard>,
    val sections: List<NewsSection>,
    val source: NewsSource,
) {
    /** What Coil loads for one of the pack's images. */
    fun imageModel(name: String): Any = when (source) {
        NewsSource.Assets -> "file:///android_asset/$AssetsFolder/$name"
        is NewsSource.Folder -> File(source.dir, name)
    }

    companion object {
        const val AssetsFolder = "novedades"
        const val JsonName = "novedades.json"
        const val MaxZipBytes = 6L * 1024 * 1024
        const val MaxEntries = 40
        const val MaxEntryBytes = 3L * 1024 * 1024
        const val MaxTotalBytes = 12L * 1024 * 1024

        private val NameRegex = Regex("[A-Za-z0-9._-]+")
        private val AllowedExtensions = setOf("json", "webp", "png")

        /** A file name a pack may contain: no folders, no dots first, and only json or images. */
        fun isSafeEntryName(name: String): Boolean =
            name.length <= 100 && NameRegex.matches(name) && !name.startsWith('.') &&
                name.substringAfterLast('.', "").lowercase() in AllowedExtensions

        private fun isSafeImageName(name: String): Boolean =
            isSafeEntryName(name) && !name.endsWith(".json", ignoreCase = true)

        // the codes java and android still use for a few languages
        private fun canonLang(language: String): String = when (language) {
            "in" -> "id"
            "iw" -> "he"
            "nb", "nn" -> "no"
            else -> language
        }

        private fun canonTag(tag: String): String {
            val parts = tag.replace('_', '-').lowercase().split('-')
            return (listOf(canonLang(parts[0])) + parts.drop(1)).joinToString("-")
        }

        /** The text in the user's language: exact tag (pt-BR), then the language alone, then English, then whatever there is. */
        fun pickText(map: Map<String, String>, locale: Locale): String {
            if (map.isEmpty()) return ""
            val byTag = map.entries.associate { canonTag(it.key) to it.value }
            val language = canonLang(locale.language.lowercase())
            val exact = canonTag(locale.toLanguageTag())
            val withCountry = if (locale.country.isNotBlank()) "$language-${locale.country.lowercase()}" else null
            return byTag[exact]
                ?: withCountry?.let { byTag[it] }
                ?: byTag[language]
                ?: byTag["en"]
                ?: map.values.first()
        }

        private fun JsonObject.str(key: String): String? =
            (get(key) as? JsonPrimitive)?.takeIf { it.isString }?.asString?.takeIf { it.isNotBlank() }

        private fun JsonObject.texts(key: String): Map<String, String> =
            (get(key) as? JsonObject)?.entrySet().orEmpty().mapNotNull { (lang, value) ->
                (value as? JsonPrimitive)?.takeIf { it.isString }?.asString?.takeIf { it.isNotBlank() }?.let { lang to it }
            }.toMap()

        private fun JsonObject.list(key: String): List<JsonObject> =
            ((get(key) as? JsonArray) ?: JsonArray()).mapNotNull { it as? JsonObject }

        private fun parseCard(card: JsonObject): NewsCard? {
            val title = card.texts("title")
            if (title.isEmpty()) return null
            val image = card.get("image") as? JsonObject
            val action = (card.get("action") as? JsonObject)?.let {
                NewsAction(it.texts("title"), it.texts("text")).takeIf { a -> a.title.isNotEmpty() }
            }
            return NewsCard(
                title = title,
                text = card.texts("text"),
                imageDark = image?.str("dark")?.takeIf(::isSafeImageName),
                imageLight = image?.str("light")?.takeIf(::isSafeImageName),
                icon = card.str("icon"),
                open = card.str("open"),
                action = action,
            )
        }

        private fun parseSection(section: JsonObject): NewsSection? {
            val kind = when (section.str("kind")) {
                "new" -> NewsKind.New
                "improved" -> NewsKind.Improved
                "fixed" -> NewsKind.Fixed
                else -> return null
            }
            val items = section.list("items").mapNotNull { item ->
                item.texts("text").takeIf { it.isNotEmpty() }?.let { NewsItem(item.str("icon"), it) }
            }
            return NewsSection(kind, items).takeIf { items.isNotEmpty() }
        }

        /** Reads a pack, null when it holds nothing usable. Unknown fields are ignored, and a newer `format` is read as far as it is understood. */
        fun parse(json: String, source: NewsSource): ReleaseNews? = runCatching {
            val root = JsonParser.parseString(json) as? JsonObject ?: return@runCatching null
            val cards = root.list("cards").mapNotNull(::parseCard)
            val sections = root.list("sections").mapNotNull(::parseSection)
            if (cards.isEmpty() && sections.isEmpty()) return@runCatching null
            ReleaseNews(root.str("version").orEmpty(), cards, sections, source)
        }.getOrNull()

        /** The pack that shipped inside this APK, so it works without internet. */
        suspend fun loadInstalled(context: Context): ReleaseNews? = withContext(Dispatchers.IO) {
            runCatching {
                val json = context.assets.open("$AssetsFolder/$JsonName").bufferedReader().use { it.readText() }
                parse(json, NewsSource.Assets)
            }.getOrNull()
        }

        private fun saneVersion(version: String): String =
            version.replace(Regex("[^A-Za-z0-9._-]"), "_").trimStart('.').take(40).ifBlank { "x" }

        private fun readFolder(dir: File): ReleaseNews? {
            val file = File(dir, JsonName)
            if (!file.isFile) return null
            return parse(file.readText(), NewsSource.Folder(dir))
        }

        /** The pack of a release: the saved copy, or its novedades.zip downloaded and checked once. Null when there is none or anything fails. */
        suspend fun loadFor(context: Context, release: GithubRelease): ReleaseNews? = withContext(Dispatchers.IO) {
            val url = release.newsUrl ?: return@withContext null
            runCatching {
                val root = File(context.filesDir, AssetsFolder).apply { mkdirs() }
                val dir = File(root, saneVersion(release.version))
                readFolder(dir)?.let { return@runCatching it }
                if (release.newsSize > MaxZipBytes) return@runCatching null

                // written aside and renamed at the end, so a half download is never read
                val work = File(root, ".work-${System.nanoTime()}").apply { mkdirs() }
                try {
                    val connection = ApkVerifier.openVerifiedConnection(url, allowNightlyLink = false)
                    try {
                        unzipLimited(LimitedInput(connection.inputStream, MaxZipBytes), work)
                    } finally {
                        connection.disconnect()
                    }
                    if (!File(work, JsonName).isFile) return@runCatching null
                    dir.deleteRecursively()
                    if (!work.renameTo(dir)) return@runCatching null
                } finally {
                    work.deleteRecursively()
                }
                readFolder(dir)
            }.getOrNull()
        }

        /** Unpacks a news zip into [dest] within the limits, throws on anything unexpected. */
        internal fun unzipLimited(input: InputStream, dest: File) {
            var entries = 0
            var total = 0L
            ZipInputStream(input).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    if (++entries > MaxEntries) throw IOException("Too many entries")
                    if (entry.isDirectory || !isSafeEntryName(entry.name)) throw IOException("Refused entry name")
                    val out = File(dest, entry.name)
                    var size = 0L
                    out.outputStream().use { sink ->
                        val buffer = ByteArray(16 * 1024)
                        while (true) {
                            val read = zip.read(buffer)
                            if (read == -1) break
                            size += read
                            total += read
                            if (size > MaxEntryBytes || total > MaxTotalBytes) throw IOException("Entry too large")
                            sink.write(buffer, 0, read)
                        }
                    }
                }
            }
        }
    }
}

/** Stops a stream that gives more than [limit] bytes. */
private class LimitedInput(private val inner: InputStream, private val limit: Long) : InputStream() {
    private var count = 0L
    override fun read(): Int {
        val b = inner.read()
        if (b >= 0 && ++count > limit) throw IOException("Download too large")
        return b
    }

    override fun read(buffer: ByteArray, off: Int, len: Int): Int {
        val n = inner.read(buffer, off, len)
        if (n > 0) {
            count += n
            if (count > limit) throw IOException("Download too large")
        }
        return n
    }

    override fun close() = inner.close()
}
