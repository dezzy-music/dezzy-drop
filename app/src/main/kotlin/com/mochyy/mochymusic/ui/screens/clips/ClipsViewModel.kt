// ClipsViewModel.kt: the "Para ti" list. It asks Loops for ids from the musical tag feeds, completes each one with
// video/{id} (the tag feed has no video address and no embed permission), keeps only what Loops allows to show,
// and stays two or three videos ahead of the one on screen.

package com.mochyy.mochymusic.ui.screens.clips

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mochyy.mochymusic.clips.ClipRecognition
import com.mochyy.mochymusic.clips.ClipSong
import com.mochyy.mochymusic.clips.ClipsCache
import com.mochyy.mochymusic.clips.ClipsRecognizer
import com.mochyy.mochymusic.clips.ClipsStore
import com.mochyy.mochymusic.clips.loops.LoopsApi
import com.mochyy.mochymusic.clips.loops.LoopsAuth
import com.mochyy.mochymusic.clips.loops.LoopsException
import com.mochyy.mochymusic.clips.loops.LoopsRules
import com.mochyy.mochymusic.clips.loops.LoopsVideo
import com.mochyy.mochymusic.constants.ClipsHideSensitiveKey
import com.mochyy.mochymusic.constants.ClipsMusicOnlyKey
import com.mochyy.mochymusic.utils.dataStore
import com.mochyy.mochymusic.utils.get
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class ClipsProblem { Offline, RateLimited, Empty, Failed }

data class ClipsUi(
    val clips: List<LoopsVideo> = emptyList(),
    val loading: Boolean = true,
    val problem: ClipsProblem? = null,
    /** nothing more to fetch right now: the last page says so */
    val ended: Boolean = false,
    val signedIn: Boolean = false,
)

/** the "Completa" sheet */
sealed interface CompleteUi {
    data object Idle : CompleteUi
    data class Working(val clip: LoopsVideo) : CompleteUi
    data class Found(val clip: LoopsVideo, val song: ClipSong) : CompleteUi
    data class Missing(val clip: LoopsVideo, val kind: ClipRecognition) : CompleteUi
}

@HiltViewModel
class ClipsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val api: LoopsApi,
    private val auth: LoopsAuth,
    private val store: ClipsStore,
    private val recognizer: ClipsRecognizer,
) : ViewModel() {
    private val _ui = MutableStateFlow(ClipsUi())
    val ui: StateFlow<ClipsUi> = _ui.asStateFlow()

    private val _complete = MutableStateFlow<CompleteUi>(CompleteUi.Idle)
    val complete: StateFlow<CompleteUi> = _complete.asStateFlow()

    /** songs already known for the clips met so far, by video id */
    private val _songs = MutableStateFlow<Map<String, ClipSong>>(emptyMap())
    val songs: StateFlow<Map<String, ClipSong>> = _songs.asStateFlow()

    private val pending = ArrayDeque<LoopsVideo>()
    private val musicOrigin = HashSet<String>()
    private var tagNames: List<String>? = null
    private val cursors = HashMap<String, String?>()
    private val exhausted = HashSet<String>()
    private var forYouCursor: String? = null
    private var forYouDone = false
    private var currentIndex = 0
    private var fillJob: Job? = null
    private var recognizeJob: Job? = null

    private val hideSensitive get() = context.dataStore.get(ClipsHideSensitiveKey, true)
    private val musicOnly get() = context.dataStore.get(ClipsMusicOnlyKey, true)

    init {
        viewModelScope.launch {
            auth.load()
            auth.session.collect { s -> _ui.update { it.copy(signedIn = s != null) } }
        }
        ensureAhead()
    }

    /** called when the switches in "Tú decides" change what should be shown */
    fun restart() {
        fillJob?.cancel()
        pending.clear()
        musicOrigin.clear()
        tagNames = null
        cursors.clear()
        exhausted.clear()
        forYouCursor = null
        forYouDone = false
        currentIndex = 0
        _ui.update { it.copy(clips = emptyList(), loading = true, problem = null, ended = false) }
        ensureAhead()
    }

    fun onPage(index: Int) {
        currentIndex = index
        val clip = _ui.value.clips.getOrNull(index) ?: return
        viewModelScope.launch {
            store.markSeen(clip.id)
            store.song(clip.id)?.let { song -> _songs.update { it + (clip.id to song) } }
        }
        ensureAhead()
    }

    private fun ensureAhead() {
        if (fillJob?.isActive == true) return
        fillJob = viewModelScope.launch { fill() }
    }

    private suspend fun fill() {
        auth.load()
        _ui.update { it.copy(loading = it.clips.isEmpty(), problem = null) }
        var problem: ClipsProblem? = null
        var rounds = 0
        while (_ui.value.clips.size - currentIndex < Ahead && rounds++ < MaxRounds) {
            if (pending.isEmpty()) {
                val outcome = fetchStubs()
                if (outcome != null) { problem = outcome; break }
                if (pending.isEmpty() && sourcesLeft().not()) break
                continue
            }
            val stopped = resolveSome()
            if (stopped != null) { problem = stopped; break }
        }
        val nothingLeft = pending.isEmpty() && !sourcesLeft()
        val emptyProblem = problem ?: if (nothingLeft) ClipsProblem.Empty else null
        _ui.update {
            it.copy(
                loading = false,
                problem = if (it.clips.isEmpty()) emptyProblem else null,
                ended = it.clips.isNotEmpty() && nothingLeft && problem == null,
            )
        }
    }

    private fun sourcesLeft(): Boolean {
        val names = tagNames ?: return true
        return names.any { it !in exhausted } || (auth.session.value != null && !forYouDone)
    }

    /** puts a new batch of videos (ids, mostly) in [pending]; returns the problem that stopped it, or null */
    private suspend fun fetchStubs(): ClipsProblem? {
        val signedIn = auth.session.value != null
        if (tagNames == null) {
            val trending = api.trendingTags().getOrElse { return problemOf(it) }.map { it.name }
            tagNames = if (musicOnly) LoopsRules.musicTagsAmong(trending) else trending.take(8)
        }
        val names = tagNames.orEmpty()
        val batch = names.filter { it !in exhausted }.take(TagsPerRound)
        // the tags asked now go to the back, so the next round asks others
        tagNames = names.filter { it !in batch } + batch
        val feeds = ArrayList<List<LoopsVideo>>()
        for (tag in batch) {
            val page = api.tagFeed(tag, if (signedIn) cursors[tag] else null).getOrElse { e ->
                if ((e as? LoopsException)?.kind == LoopsException.Kind.NotFound) {
                    exhausted += tag
                    continue
                }
                return problemOf(e)
            }
            cursors[tag] = page.nextCursor
            if (!signedIn || page.nextCursor == null) exhausted += tag
            page.videos.forEach { musicOrigin += it.id }
            feeds += page.videos
        }
        if (signedIn && !forYouDone) {
            val page = api.forYou(forYouCursor).getOrElse { e ->
                // a refused session isn't a reason to stop the public feeds
                if ((e as? LoopsException)?.kind == LoopsException.Kind.Unauthorized) {
                    forYouDone = true
                    null
                } else {
                    return problemOf(e)
                }
            }
            if (page != null) {
                forYouCursor = page.nextCursor
                if (page.nextCursor == null) forYouDone = true
                feeds += page.videos
            }
        }
        val known = store.seenIds() + _ui.value.clips.map { it.id } + pending.map { it.id }
        val hidden = store.hiddenCreators()
        val hide = hideSensitive
        val mixed = LoopsRules.mix(feeds, known) { v -> v.username.lowercase() in hidden || (hide && v.isSensitive) }
        val (tagPenalty, creatorPenalty) = store.penalties()
        pending += LoopsRules.demote(mixed, tagPenalty, creatorPenalty)
        return null
    }

    /** completes and filters the next videos in [pending]; returns the problem that stopped it, or null */
    private suspend fun resolveSome(): ClipsProblem? {
        val hide = hideSensitive
        val onlyMusic = musicOnly
        val hidden = store.hiddenCreators()
        while (pending.isNotEmpty() && _ui.value.clips.size - currentIndex < Ahead) {
            val stub = pending.removeFirst()
            val full = if (stub.isComplete) {
                stub
            } else {
                api.video(stub.id).getOrElse { e ->
                    when ((e as? LoopsException)?.kind) {
                        // gone from Loops: dropped, and out of the cache
                        LoopsException.Kind.NotFound -> continue
                        LoopsException.Kind.Offline, LoopsException.Kind.RateLimited -> {
                            pending.addFirst(stub)
                            return problemOf(e)
                        }
                        else -> continue
                    }
                }
            }
            val musical = full.id in musicOrigin || LoopsRules.isMusical(full)
            if (!LoopsRules.isShowable(full, hide) || (onlyMusic && !musical) || full.username.lowercase() in hidden) continue
            if (_ui.value.clips.any { it.id == full.id }) continue
            _ui.update { it.copy(clips = it.clips + full, loading = false) }
        }
        return null
    }

    private fun problemOf(e: Throwable): ClipsProblem = when ((e as? LoopsException)?.kind) {
        LoopsException.Kind.Offline -> ClipsProblem.Offline
        LoopsException.Kind.RateLimited -> ClipsProblem.RateLimited
        else -> ClipsProblem.Failed
    }

    fun retry() {
        _ui.update { it.copy(problem = null, loading = it.clips.isEmpty()) }
        ensureAhead()
    }

    /** a clip that can't play any more (404): out of the list and the cache */
    fun drop(clip: LoopsVideo) {
        clip.playUrl?.let { ClipsCache.remove(context, it) }
        _ui.update { s -> s.copy(clips = s.clips.filter { it.id != clip.id }) }
        ensureAhead()
    }

    fun toggleLike(clip: LoopsVideo) {
        val liked = !clip.hasLiked
        fun set(value: Boolean, delta: Long) = _ui.update { s ->
            s.copy(clips = s.clips.map { if (it.id == clip.id) it.copy(hasLiked = value, likes = (it.likes + delta).coerceAtLeast(0)) else it })
        }
        set(liked, if (liked) 1 else -1)
        viewModelScope.launch {
            if (api.setLiked(clip.id, liked).isFailure) set(!liked, if (liked) -1 else 1)
        }
    }

    /** "Menos como este" */
    fun lessLikeThis(clip: LoopsVideo) {
        viewModelScope.launch {
            store.lessLike(clip.tags, clip.username)
            val (tagPenalty, creatorPenalty) = store.penalties()
            val rest = LoopsRules.demote(pending.toList(), tagPenalty, creatorPenalty)
            pending.clear()
            pending += rest
            drop(clip)
        }
    }

    /** "Ocultar a esta persona": none of their videos appear again, here only */
    fun hideCreator(clip: LoopsVideo) {
        viewModelScope.launch {
            store.hideCreator(clip.username)
            val name = clip.username.lowercase()
            pending.removeAll { it.username.lowercase() == name }
            _ui.update { s -> s.copy(clips = s.clips.filter { it.username.lowercase() != name }) }
            ensureAhead()
        }
    }

    suspend fun reportReasons(): List<Pair<String, String>> = api.reportReasons().getOrDefault(emptyList())

    fun report(clip: LoopsVideo, key: String, onDone: (Boolean) -> Unit) {
        viewModelScope.launch {
            val ok = api.report("video", clip.id, key).isSuccess
            if (ok) hideCreator(clip)
            onDone(ok)
        }
    }

    // "Completa"

    fun complete(clip: LoopsVideo) {
        recognizeJob?.cancel()
        recognizeJob = viewModelScope.launch {
            store.song(clip.id)?.let {
                _complete.value = CompleteUi.Found(clip, it)
                return@launch
            }
            val url = clip.playUrl
            if (url == null) {
                _complete.value = CompleteUi.Missing(clip, ClipRecognition.Failed)
                return@launch
            }
            _complete.value = CompleteUi.Working(clip)
            _complete.value = when (val result = recognizer.identify(url)) {
                is ClipRecognition.Found -> {
                    store.saveSong(clip.id, result.song)
                    _songs.update { it + (clip.id to result.song) }
                    CompleteUi.Found(clip, result.song)
                }
                else -> CompleteUi.Missing(clip, result)
            }
        }
    }

    fun dismissComplete() {
        recognizeJob?.cancel()
        _complete.value = CompleteUi.Idle
    }

    private companion object {
        /** videos kept ready after the one on screen (at most two are fetched in advance) */
        const val Ahead = 3
        const val TagsPerRound = 4
        const val MaxRounds = 12
    }
}
