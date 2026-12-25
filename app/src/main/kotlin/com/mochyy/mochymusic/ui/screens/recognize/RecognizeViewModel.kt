// RecognizeViewModel.kt

package com.mochyy.mochymusic.ui.screens.recognize

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mochyy.mochymusic.db.MusicDatabase
import com.mochyy.mochymusic.db.entities.LyricsEntity.Companion.LYRICS_NOT_FOUND
import com.mochyy.mochymusic.db.entities.RecognitionHistory
import com.mochyy.mochymusic.lyrics.LyricsEntry
import com.mochyy.mochymusic.lyrics.LyricsHelper
import com.mochyy.mochymusic.lyrics.LyricsUtils
import com.mochyy.mochymusic.models.MediaMetadata
import com.mochyy.mochymusic.models.toMediaMetadata
import com.mochyy.mochymusic.recognition.Party
import com.mochyy.mochymusic.recognition.PartyMode
import com.mochyy.mochymusic.recognition.PartyService
import com.mochyy.mochymusic.recognition.RecognitionController
import com.mochyy.mochymusic.recognition.RecognizeUi
import com.mochyy.mochymusic.recognition.WaitingSounds
import com.mochyy.mochymusic.recognition.WordHit
import com.mochyy.mochymusic.recognition.WordSearch
import com.mochyy.mochymusic.recognition.findSong
import com.mochyy.mochymusic.utils.LikeSignal
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// the recognize screens' link to the one shared controller and the history table
@HiltViewModel
class RecognizeViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val controller: RecognitionController,
    private val database: MusicDatabase,
    private val partyMode: PartyMode,
    private val words: WordSearch,
    private val lyrics: LyricsHelper,
) : ViewModel() {
    val state: StateFlow<RecognizeUi> = controller.state

    /** How loud what is being heard is, 0..1. */
    val level: StateFlow<Float> = controller.level

    /** Sounds waiting to be searched when the internet is back. */
    val waiting: StateFlow<Int> = WaitingSounds.count

    val party: StateFlow<Party?> = partyMode.party

    private val _wordHits = MutableStateFlow<WordState>(WordState.Quiet)
    val wordHits: StateFlow<WordState> = _wordHits.asStateFlow()
    private var wordJob: Job? = null

    // the song in the catalog that goes with each history entry, looked up once
    private val songs = ConcurrentHashMap<Long, MediaMetadata>()

    // the newest ten, for the row on the search page
    val recent: StateFlow<List<RecognitionHistory>> = database.recognitionHistory()
        .map { it.take(RecentCount) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val hasHistory: StateFlow<Boolean> = database.recognitionHistory()
        .map { it.isNotEmpty() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    fun history(query: String): Flow<List<RecognitionHistory>> =
        if (query.isBlank()) database.recognitionHistory() else database.searchRecognitionHistory(query.trim())

    fun item(id: Long): Flow<RecognitionHistory?> = database.recognitionHistoryById(id)

    fun lyricsFor(id: Long): List<String>? = controller.lyricsFor(id)

    fun start() {
        controller.start()
    }

    /** The recognition behind a result while the app remembers it: how long it took and where in the song it was. */
    fun foundFor(id: Long): RecognizeUi.Found? = controller.foundFor(id)

    fun keepWaiting(done: () -> Unit) {
        viewModelScope.launch { if (controller.keepWaiting()) done() }
    }

    /** The song to play for a result: the one on this phone, the song itself in the catalog, or the video the server named. */
    suspend fun songOf(entry: RecognitionHistory): MediaMetadata? = songs[entry.id] ?: withContext(Dispatchers.IO) {
        val named = entry.youtubeVideoId?.takeIf { it.isNotBlank() }
        val own = named?.let { database.getSongsByIds(listOf(it)).firstOrNull()?.toMediaMetadata() }
        (own ?: runCatching { findSong(entry.title, entry.artist)?.toMediaMetadata() }.getOrNull())?.also { songs[entry.id] = it }
            // not kept: with internet the next try can find the song itself
            ?: named?.let { MediaMetadata(id = it, title = entry.title, artists = listOf(MediaMetadata.Artist(null, entry.artist)), duration = -1, thumbnailUrl = entry.coverArtHqUrl ?: entry.coverArtUrl) }
    }

    /** The lines of the song with their times; empty when there are none, or none with times and [timed]. */
    suspend fun linesOf(song: MediaMetadata): List<LyricsEntry> = withContext(Dispatchers.IO) {
        val saved = database.lyrics(song.id).first()?.lyrics?.takeIf { it != LYRICS_NOT_FOUND }
        val text = saved ?: runCatching { lyrics.getLyrics(song).lyrics }.getOrNull()?.takeIf { it != LYRICS_NOT_FOUND } ?: return@withContext emptyList()
        LyricsUtils.parseLyricsCached(text)
    }

    fun searchWords(said: String) {
        wordJob?.cancel()
        wordJob = viewModelScope.launch {
            _wordHits.value = WordState.Searching(said)
            words.search(said)
                .catch { _wordHits.value = WordState.Failed(said) }
                .collect { _wordHits.value = WordState.Hits(said, it) }
        }
    }

    fun startParty(hours: Int): Boolean {
        // one microphone for everybody
        leave()
        return PartyService.start(context, hours)
    }

    fun partyHours(hours: Int) = partyMode.last(hours)

    fun forgetParty() {
        partyMode.forget()
        PartyService.stop(context)
    }

    /** Ends the party and saves its songs; [done] gets how many were saved. The list is only thrown away once it is saved. */
    fun saveParty(name: String, done: (Int) -> Unit) {
        viewModelScope.launch {
            partyMode.finish()
            val saved = runCatching { partyMode.save(name) }.getOrDefault(0)
            if (saved > 0) PartyService.stop(context)
            done(saved)
        }
    }

    // leaving the screen stops a listen still going; a finished result is left alone
    fun leave() {
        if (controller.isBusy) controller.cancel()
    }

    fun cancel() = controller.cancel()

    fun dismiss() = controller.dismiss()

    fun setLiked(id: Long, liked: Boolean) {
        if (liked) LikeSignal.liked()
        viewModelScope.launch(Dispatchers.IO) { database.updateRecognitionHistoryLiked(id, liked) }
    }

    fun delete(id: Long) {
        viewModelScope.launch(Dispatchers.IO) { database.deleteRecognitionHistoryById(id) }
    }

    fun clearAll() {
        viewModelScope.launch(Dispatchers.IO) { database.clearRecognitionHistory() }
    }

    private companion object {
        const val RecentCount = 10
    }
}

/** What the search by lyrics is showing. */
sealed interface WordState {
    data object Quiet : WordState
    data class Searching(val said: String) : WordState
    data class Hits(val said: String, val songs: List<WordHit>) : WordState
    data class Failed(val said: String) : WordState
}
