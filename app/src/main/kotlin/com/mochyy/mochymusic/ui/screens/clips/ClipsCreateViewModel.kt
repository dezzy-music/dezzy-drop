// ClipsCreateViewModel.kt: making a clip. Prepares the picked video (no sound, no location), looks for a song and proposes the
// 15 seconds of it (the chorus when its lyrics have timing, otherwise the point 30 % in), then publishes: to friends (encrypted)
// or to everyone on Nostr, and also to the person's Loops account when they asked for it and are signed in.

package com.mochyy.mochymusic.ui.screens.clips

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.clips.ClipPublishResult
import com.mochyy.mochymusic.clips.ClipSegment
import com.mochyy.mochymusic.clips.ClipVideo
import com.mochyy.mochymusic.clips.ClipVideoPrep
import com.mochyy.mochymusic.clips.ClipsFriendsRepository
import com.mochyy.mochymusic.clips.loops.LoopsApi
import com.mochyy.mochymusic.clips.loops.LoopsAuth
import com.mochyy.mochymusic.db.MusicDatabase
import com.mochyy.mochymusic.lyrics.LyricsUtils
import com.mochyy.mochymusic.social.ChatSong
import com.mochyy.mochymusic.social.MediaProblem
import com.mochyy.mochymusic.backend.CatalogBackend
import com.mochyy.mochymusic.module.catalog.SearchFilter
import com.mochyy.mochymusic.module.catalog.SongItem
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject

enum class CreateStep { Edit, Publish }
enum class Audience { Friends, Everyone }

data class CreateUi(
    val step: CreateStep = CreateStep.Edit,
    val preparing: Boolean = false,
    @StringRes val problem: Int? = null,
    val poster: Bitmap? = null,
    val song: ChatSong? = null,
    val songDurationSec: Int = 0,
    val startSec: Int = 0,
    val lengthSec: Int = ClipSegment.LENGTH_SEC,
    /** the piece was proposed from the lyrics (the chorus), not just the 30 % point */
    val chorus: Boolean = false,
    val caption: String = "",
    val audience: Audience = Audience.Friends,
    val alsoLoops: Boolean = false,
    val publishing: Boolean = false,
    /** shown as a message after publishing; [done] closes the screen */
    @StringRes val result: Int? = null,
    val done: Boolean = false,
    val loopsSignedIn: Boolean = false,
    val loopsServer: String = "",
)

data class SongSearchUi(val query: String = "", val searching: Boolean = false, val results: List<SongItem> = emptyList(), val failed: Boolean = false)

@HiltViewModel
class ClipsCreateViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repository: ClipsFriendsRepository,
    private val api: LoopsApi,
    private val auth: LoopsAuth,
    private val database: MusicDatabase,
) : ViewModel() {
    private val _ui = MutableStateFlow(CreateUi())
    val ui: StateFlow<CreateUi> = _ui.asStateFlow()

    private val _search = MutableStateFlow(SongSearchUi())
    val search: StateFlow<SongSearchUi> = _search.asStateFlow()

    private var video: ClipVideo? = null
    private var searchJob: Job? = null
    private var segmentJob: Job? = null

    val friendCount: Int get() = repository.friendCount

    init {
        viewModelScope.launch {
            auth.load()
            auth.session.collect { s ->
                _ui.update { it.copy(loopsSignedIn = s != null, loopsServer = s?.server?.removePrefix("https://").orEmpty(), alsoLoops = it.alsoLoops && s != null) }
            }
        }
    }

    fun pick(uri: Uri) {
        _ui.update { it.copy(preparing = true, problem = null) }
        viewModelScope.launch {
            try {
                val prepared = ClipVideoPrep.prepare(context, uri)
                val poster = withContext(Dispatchers.Default) { BitmapFactory.decodeByteArray(prepared.prepared.poster, 0, prepared.prepared.poster.size) }
                video = prepared
                _ui.update { it.copy(preparing = false, poster = poster) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: MediaProblem) {
                _ui.update {
                    it.copy(
                        preparing = false,
                        problem = if (e.reason == MediaProblem.Reason.TOO_BIG) R.string.clips_create_too_big else R.string.clips_create_unreadable,
                    )
                }
            } catch (e: Exception) {
                _ui.update { it.copy(preparing = false, problem = R.string.clips_create_unreadable) }
            }
        }
    }

    /** the song and its piece: from its synced lyrics when this phone has them, otherwise the 30 % point */
    fun chooseSong(song: ChatSong, durationSec: Int) {
        segmentJob?.cancel()
        _ui.update { it.copy(song = song, songDurationSec = durationSec) }
        val fallback = ClipSegment.pick(durationSec, null)
        _ui.update { it.copy(startSec = fallback.first, lengthSec = fallback.second, chorus = false) }
        segmentJob = viewModelScope.launch {
            val lines = withContext(Dispatchers.IO) {
                runCatching {
                    val raw = database.lyrics(song.videoId).first()?.lyrics?.takeIf { it.isNotBlank() } ?: return@runCatching null
                    val parsed = LyricsUtils.parseLyricsCached(raw).filterNot { it.isBackground }
                    if (parsed.isEmpty() || LyricsUtils.isUnsynced(parsed)) null else parsed.map { it.time to it.text }
                }.getOrNull()
            }
            val (start, length) = ClipSegment.pick(durationSec, lines)
            val proposed = lines != null && ClipSegment.pick(durationSec, null).first != start
            _ui.update { if (it.song?.videoId == song.videoId) it.copy(startSec = start, lengthSec = length, chorus = proposed) else it }
        }
    }

    fun clearSong() {
        segmentJob?.cancel()
        _ui.update { it.copy(song = null, songDurationSec = 0, startSec = 0, chorus = false) }
    }

    fun setStart(sec: Int) = _ui.update {
        val latest = (it.songDurationSec - it.lengthSec).coerceAtLeast(0)
        it.copy(startSec = sec.coerceIn(0, latest), chorus = false)
    }

    fun setCaption(text: String) = _ui.update { it.copy(caption = text.take(com.mochyy.mochymusic.clips.ClipCodec.CAPTION_MAX)) }
    fun setAudience(value: Audience) = _ui.update { it.copy(audience = value) }
    fun setAlsoLoops(value: Boolean) = _ui.update { it.copy(alsoLoops = value && it.loopsSignedIn) }
    fun goTo(step: CreateStep) = _ui.update { it.copy(step = step, result = null) }
    fun dismissResult() = _ui.update { it.copy(result = null) }

    val hasVideo: Boolean get() = video != null

    fun searchSongs(query: String) {
        searchJob?.cancel()
        _search.value = SongSearchUi(query = query)
        if (query.isBlank()) return
        searchJob = viewModelScope.launch {
            kotlinx.coroutines.delay(350)
            _search.update { it.copy(searching = true) }
            val found = runCatching { CatalogBackend.search(query.trim(), SearchFilter.FILTER_SONG).getOrThrow().items.filterIsInstance<SongItem>() }
            _search.update { it.copy(searching = false, results = found.getOrDefault(emptyList()), failed = found.isFailure) }
        }
    }

    fun publish() {
        val clip = video ?: return
        val state = _ui.value
        if (state.publishing) return
        _ui.update { it.copy(publishing = true, result = null) }
        viewModelScope.launch {
            val outcome = repository.publish(
                video = clip,
                caption = state.caption,
                song = state.song,
                songStartSec = state.startSec,
                songLengthSec = state.lengthSec,
                everyone = state.audience == Audience.Everyone,
            )
            if (outcome != ClipPublishResult.Ok) {
                val message = when (outcome) {
                    ClipPublishResult.NoFriends -> R.string.clips_publish_no_friends
                    ClipPublishResult.NoAccount -> R.string.clips_publish_no_account
                    else -> R.string.clips_publish_failed
                }
                _ui.update { it.copy(publishing = false, result = message) }
                return@launch
            }
            var message = R.string.clips_publish_done
            if (state.alsoLoops && state.loopsSignedIn) {
                val sent = toLoops(clip, state)
                if (!sent) message = R.string.clips_publish_loops_failed
            }
            _ui.update { it.copy(publishing = false, result = message, done = true) }
        }
    }

    /** the same video (no sound, no location) to the person's own Loops account, from a temporary file that is deleted right after */
    private suspend fun toLoops(clip: ClipVideo, state: CreateUi): Boolean = withContext(Dispatchers.IO) {
        val file = File(context.cacheDir, "clip_loops_${System.nanoTime()}.mp4")
        try {
            file.writeBytes(clip.prepared.video)
            val song = state.song
            val description = listOfNotNull(
                state.caption.trim().takeIf { it.isNotEmpty() },
                song?.let { listOf(it.title, it.artist).filter(String::isNotBlank).joinToString(" - ") },
            ).joinToString(" · ")
            api.uploadVideo(file, description).isSuccess
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            false
        } finally {
            file.delete()
        }
    }
}
