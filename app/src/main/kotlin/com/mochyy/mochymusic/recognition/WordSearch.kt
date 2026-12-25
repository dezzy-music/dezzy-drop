// WordSearch.kt: finds a song by a piece of its lyrics, and says how much of what was said is really in them

package com.mochyy.mochymusic.recognition

import com.mochyy.mochymusic.backend.CatalogBackend
import com.mochyy.mochymusic.db.entities.LyricsEntity.Companion.LYRICS_NOT_FOUND
import com.mochyy.mochymusic.lyrics.LyricsHelper
import com.mochyy.mochymusic.lyrics.LyricsUtils
import com.mochyy.mochymusic.models.MediaMetadata
import com.mochyy.mochymusic.models.toMediaMetadata
import com.mochyy.mochymusic.module.catalog.SearchFilter
import com.mochyy.mochymusic.module.catalog.SongItem
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.text.Normalizer
import javax.inject.Inject

/** [match] is how much of what was said is in the lyrics, from 0 to 1; null while it isn't known, or when the song has no lyrics to compare with. */
data class WordHit(val song: MediaMetadata, val match: Float? = null) {
    val almostAll: Boolean get() = (match ?: 0f) >= 0.8f
    val aPart: Boolean get() = (match ?: 0f) in 0.35f..0.8f
}

class WordSearch @Inject constructor(private val lyrics: LyricsHelper) {
    /** The songs as soon as they are found, and again each time one's lyrics have been compared, best first. Fails when the search can't be done. */
    fun search(said: String): Flow<List<WordHit>> = channelFlow {
        val songs = CatalogBackend.search(said, SearchFilter.FILTER_SONG).getOrThrow().items.filterIsInstance<SongItem>().distinctBy { it.id }.take(Most)
        var hits = songs.map { WordHit(it.toMediaMetadata()) }
        send(hits)
        val lock = Mutex()
        songs.forEach { item ->
            launch {
                val text = withTimeoutOrNull(LyricsMs) {
                    runCatching { lyrics.getLyrics(item.toMediaMetadata()).lyrics }.getOrNull()?.takeIf { it != LYRICS_NOT_FOUND }
                } ?: return@launch
                val match = share(said, LyricsUtils.parseLyricsCached(text).joinToString(" ") { it.text }.ifBlank { text })
                lock.withLock {
                    // the ones that match first; the rest stay in the order the search gave them
                    hits = hits.map { if (it.song.id == item.id) it.copy(match = match) else it }.sortedByDescending { it.match?.takeIf { m -> m >= 0.35f } ?: 0f }
                    send(hits)
                }
            }
        }
    }

    internal companion object {
        private const val Most = 6
        private const val LyricsMs = 14_000L
        private val Marks = Regex("\\p{M}+")
        private val Gaps = Regex("[^\\p{L}\\p{N}]+")

        private fun words(text: String): List<String> =
            Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD).replace(Marks, "").split(Gaps).filter { it.isNotEmpty() }

        /** How much of [said] is in [text]: counts pairs of words that follow each other, since single words are in any song. */
        fun share(said: String, text: String): Float {
            val a = words(said)
            val b = words(text)
            if (a.isEmpty() || b.isEmpty()) return 0f
            if (a.size == 1) return if (a[0] in b) 1f else 0f
            val pairs = b.zipWithNext().toHashSet()
            val asked = a.zipWithNext()
            return asked.count { it in pairs } / asked.size.toFloat()
        }
    }
}
