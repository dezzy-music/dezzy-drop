package com.mochyy.mochymusic.audiobook

import kotlinx.serialization.Serializable

const val AudiobookMediaIdPrefix = "AB_"

fun audiobookChapterMediaId(bookId: String, chapterIndex: Int): String =
    "${AudiobookMediaIdPrefix}${bookId}_ch_$chapterIndex"

fun parseAudiobookBookId(mediaId: String?): String? {
    if (mediaId == null || !mediaId.startsWith(AudiobookMediaIdPrefix)) return null
    val rest = mediaId.removePrefix(AudiobookMediaIdPrefix)
    val idx = rest.lastIndexOf("_ch_")
    return if (idx > 0) rest.substring(0, idx) else null
}

fun parseAudiobookChapterIndex(mediaId: String?): Int? {
    if (mediaId == null || !mediaId.startsWith(AudiobookMediaIdPrefix)) return null
    val idx = mediaId.lastIndexOf("_ch_")
    if (idx < 0) return null
    return mediaId.substring(idx + 4).toIntOrNull()
}

fun isAudiobookMediaId(mediaId: String?): Boolean =
    mediaId?.startsWith(AudiobookMediaIdPrefix) == true

@Serializable
enum class SyncType {
    EXACT_SMIL,
    APPROXIMATE_GUTENBERG,
    AUDIO_ONLY,
}

@Serializable
enum class AudiobookSource {
    LIBRIVOX,
    LOCAL_EPUB,
    LOCAL_AUDIO,
}

@Serializable
enum class ReadingLightMode {
    AUTO,
    ALWAYS,
    NEVER,
}

@Serializable
data class AudiobookWord(
    val text: String,
    val startMs: Long,
    val endMs: Long,
)

@Serializable
data class AudiobookSentence(
    val id: String,
    val text: String,
    val paragraphIndex: Int,
    val startMs: Long,
    val endMs: Long,
    val words: List<AudiobookWord> = emptyList(),
)

@Serializable
data class AudiobookChapter(
    val id: String,
    val index: Int,
    val title: String,
    val audioUrl: String,
    val durationMs: Long,
    val sentences: List<AudiobookSentence> = emptyList(),
    val pageCountEstimate: Int = 0,
)

@Serializable
data class Audiobook(
    val id: String,
    val title: String,
    val author: String,
    val narrator: String,
    val coverUrl: String? = null,
    val description: String? = null,
    val language: String? = null,
    val chapters: List<AudiobookChapter> = emptyList(),
    val syncType: SyncType = SyncType.AUDIO_ONLY,
    val totalDurationMs: Long = 0L,
    val totalPages: Int = 0,
    val source: AudiobookSource = AudiobookSource.LIBRIVOX,
    val localPath: String? = null,
) {
    val hasSyncedText: Boolean
        get() = syncType != SyncType.AUDIO_ONLY && chapters.any { it.sentences.isNotEmpty() }
}

@Serializable
data class AudiobookProgress(
    val bookId: String,
    val chapterIndex: Int = 0,
    val positionMs: Long = 0L,
    val speed: Float = 1.0f,
    val updatedAtMs: Long = 0L,
    val approxBannerShown: Boolean = false,
    val anchorSentenceIndex: Int? = null,
    val anchorPositionMs: Long? = null,
)

@Serializable
data class AudiobookPrefs(
    val selectedTabIndex: Int = 1, // 0 = Podcasts, 1 = Audiolibros
    val readingLightMode: ReadingLightMode = ReadingLightMode.AUTO,
)

sealed interface SleepTimerMode {
    data class Minutes(val minutes: Int, val endsAtMs: Long) : SleepTimerMode
    data object EndOfChapter : SleepTimerMode
}
