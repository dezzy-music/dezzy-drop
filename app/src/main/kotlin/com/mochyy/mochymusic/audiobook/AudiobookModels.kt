package com.mochyy.mochymusic.audiobook

import kotlinx.serialization.Serializable
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

const val AudiobookMediaIdPrefix = "AB_"

fun audiobookChapterMediaId(bookId: String, chapterIndex: Int): String =
    "${AudiobookMediaIdPrefix}${bookId}_ch_$chapterIndex"

fun parseAudiobookBookId(mediaId: String?): String? {
    if (!isAudiobookMediaId(mediaId)) return null
    return mediaId?.removePrefix(AudiobookMediaIdPrefix)?.substringBeforeLast("_ch_", "")?.takeIf(String::isNotBlank)
}

fun parseAudiobookChapterIndex(mediaId: String?): Int? =
    mediaId?.takeIf(::isAudiobookMediaId)?.substringAfterLast("_ch_", "")?.toIntOrNull()

fun isAudiobookMediaId(mediaId: String?): Boolean = mediaId?.startsWith(AudiobookMediaIdPrefix) == true

internal fun audiobookModuleId(bookId: String): String? =
    bookId.takeIf { it.startsWith("module_") && '~' in it }?.removePrefix("module_")?.substringBefore('~')

@Serializable
enum class AudiobookSource { INTERNET_ARCHIVE, LIBRIVOX, LOCAL_EPUB, LOCAL_AUDIO, MODULE }

@Serializable
data class AudiobookChapter(
    val id: String,
    val index: Int,
    val title: String,
    val audioUrl: String,
    val durationMs: Long,
    val archiveNames: List<String> = emptyList(),
    val legacyIndex: Int? = null,
)

@Serializable
data class Audiobook(
    val id: String,
    val title: String,
    val author: String,
    val narrator: String = "",
    val coverUrl: String? = null,
    val description: String? = null,
    val language: String? = null,
    val chapters: List<AudiobookChapter> = emptyList(),
    val totalDurationMs: Long = 0L,
    val source: AudiobookSource = AudiobookSource.LIBRIVOX,
    val archiveId: String? = null,
    val rating: Double? = null,
    val catalogChapterCount: Int? = null,
) {
    val archiveIdentifier: String?
        get() {
            if (source == AudiobookSource.LOCAL_AUDIO || source == AudiobookSource.LOCAL_EPUB || source == AudiobookSource.MODULE) return null
            archiveId?.takeIf(::validArchiveId)?.let { return it }
            // Older remote entries store their Archive edition in the cover and audio URLs.
            for (raw in listOfNotNull(coverUrl, chapters.firstOrNull()?.audioUrl)) {
                val url = raw.toHttpUrlOrNull() ?: continue
                if (url.host != "archive.org" && !url.host.endsWith(".archive.org")) continue
                val path = url.pathSegments
                val identifier = when (path.firstOrNull()) {
                    "services" -> path.getOrNull(2).takeIf { path.getOrNull(1) == "img" }
                    "download", "details" -> path.getOrNull(1)
                    else -> null
                }
                if (identifier != null && validArchiveId(identifier)) return identifier
            }
            return id.removePrefix("ia_").takeIf { id.startsWith("ia_") && validArchiveId(it) }
        }
}

@Serializable
data class AudiobookProgress(
    val bookId: String,
    val chapterIndex: Int = 0,
    val positionMs: Long = 0L,
    val speed: Float = 1f,
    val updatedAtMs: Long = 0L,
    val finished: Boolean = false,
    val chapterId: String? = null,
)

@Serializable
internal data class AudiobookBookmark(
    val id: String,
    val bookId: String,
    val name: String,
    val chapterIndex: Int,
    val positionMs: Long,
    val chapterId: String? = null,
)

internal enum class ArchiveLanguage(val tokens: Set<String>) {
    Spanish(setOf("spa", "es", "spanish", "español")),
    English(setOf("eng", "en", "english")),
    All(emptySet()),
}

internal enum class ArchiveGenre(val subjects: List<String>) {
    Fiction(listOf("novela", "fiction")),
    Stories(listOf("cuentos", "short stories")),
    Poetry(listOf("poesía", "poetry")),
    Children(listOf("infantil", "children")),
    History(listOf("historia", "history")),
    Mystery(listOf("misterio", "mystery")),
}

internal enum class ArchiveDuration {
    Any, Short, Medium, Long;

    fun includes(ms: kotlin.Long): Boolean = when (this) {
        Any -> true
        Short -> ms in 1L until 3_600_000L
        Medium -> ms in 3_600_000L..18_000_000L
        Long -> ms > 18_000_000L
    }
}

internal fun AudiobookProgress.chapterIn(book: Audiobook): Int {
    val match = chapterId?.let { saved -> book.chapters.indexOfFirst { it.id == saved } } ?: -1
    if (match >= 0) return match
    val migrated = if (chapterId == null) book.chapters.indexOfFirst { it.legacyIndex == chapterIndex } else -1
    return if (migrated >= 0) migrated else chapterIndex.coerceIn(0, book.chapters.lastIndex.coerceAtLeast(0))
}

internal fun Audiobook.listenedMs(chapter: Int, position: Long): Long =
    chapters.take(chapter.coerceAtLeast(0)).sumOf { it.durationMs } + position.coerceAtLeast(0L)

internal fun validArchiveId(value: String): Boolean = value.length in 1..100 &&
    value[0].isLetterOrDigit() && value.all { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it in "-_." }
