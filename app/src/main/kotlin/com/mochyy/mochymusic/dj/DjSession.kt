// Ported from OpenTune (DJ)
package com.mochyy.mochymusic.dj

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.datastore.preferences.core.edit
import androidx.media3.common.Player
import com.mochyy.mochymusic.constants.DjLanguageKey
import com.mochyy.mochymusic.constants.DjNameKey
import com.mochyy.mochymusic.constants.DjStyleKey
import com.mochyy.mochymusic.constants.DjTalkKey
import com.mochyy.mochymusic.constants.DjTasteKey
import com.mochyy.mochymusic.constants.UsernameKey
import com.mochyy.mochymusic.db.MusicDatabase
import com.mochyy.mochymusic.extensions.metadata
import com.mochyy.mochymusic.extensions.toMediaItem
import com.mochyy.mochymusic.playback.MusicService
import com.mochyy.mochymusic.playback.PlayerConnection
import com.mochyy.mochymusic.playback.queues.ListQueue
import com.mochyy.mochymusic.utils.dataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import java.io.File
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.math.sin
import kotlin.random.Random

enum class DjPhase { IDLE, GENERATING, PLAYING, SPEAKING }

enum class DjStatus { NONE, THINKING, READING_TASTE, SEARCHING, WRITING, RECORDING, ON_AIR }

enum class DjError { NO_RESULTS, OFFLINE_NO_SONGS, FAILED }

data class DjUpcoming(
    val mediaId: String,
    val title: String,
    val artist: String,
    val artworkUri: String?,
    val talksBefore: Boolean,
)

data class DjState(
    val phase: DjPhase = DjPhase.IDLE,
    val status: DjStatus = DjStatus.NONE,
    val djName: String,
    val script: String? = null,
    val voiceDurationMs: Long = 0,
    val askingTaste: Boolean = false,
    val hasBrain: Boolean? = null,
    val upcoming: List<DjUpcoming> = emptyList(),
    /** the song playing now, counted from 1, and how many the session has; 0 when there is no session */
    val position: Int = 0,
    val total: Int = 0,
    val offline: Boolean = false,
    val error: DjError? = null,
)

internal enum class TrackOutcome { SKIPPED, HEARD, NEITHER }

/** Skipped: under 30 s of a song longer than a minute. Heard: at least 85% of it. */
internal fun trackOutcome(playedMs: Long, durationMs: Long): TrackOutcome = when {
    playedMs > 0 && playedMs < 30_000L && durationMs > 60_000L -> TrackOutcome.SKIPPED
    durationMs > 0 && playedMs >= durationMs * 0.85 -> TrackOutcome.HEARD
    else -> TrackOutcome.NEITHER
}

/**
 * The DJ session lives here (not in a screen) so it survives leaving the DJ screen.
 * Nothing runs at construction; every job starts from a public call.
 */
@Singleton
class DjSession @Inject constructor(
    @ApplicationContext private val context: Context,
    private val database: MusicDatabase,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val http: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .build()
    }
    private val omni: OmniVoiceTtsClient by lazy {
        OmniVoiceTtsClient(http.newBuilder().callTimeout(20, TimeUnit.SECONDS).build())
    }

    private val _state = MutableStateFlow(DjState(djName = DEFAULT_NAME))
    val state: StateFlow<DjState> = _state.asStateFlow()

    private var buildJob: Job? = null
    private var monitorJob: Job? = null
    private var voiceJob: Job? = null
    private var watchJob: Job? = null

    // everything below is touched on the main thread only
    private var set: DjSetBuilder.DjSet? = null
    private var profile: TasteProfile? = null
    private var serviceRef: MusicService? = null
    private var geminiKey = ""
    private var language = "auto"
    private var talkMode = "blocks"
    private var curIndex = 0
    private var lastSpokenIndex = 0
    private val recentLines = ArrayDeque<String>()
    private var voicePlayer: MediaPlayer? = null
    private var voiceToken = 0
    private var envelope: FloatArray? = null
    private var envelopeJob: Job? = null

    private class Prefs(
        val djName: String,
        val username: String,
        val language: String,
        val talk: String,
        val style: String,
        val taste: String,
    )

    /* ---------------- public API ---------------- */

    /** Re-reads the keys and the DJ name (also when coming back from settings). */
    fun refreshKeys() {
        scope.launch {
            attempt {
                loadKey()
                applyPrefs(readPrefs())
            }
        }
    }

    fun start(pc: PlayerConnection) {
        if (_state.value.phase == DjPhase.GENERATING) return
        launchBuild(pc) {
            val prefs = beginBuild()
            _state.update { it.copy(status = DjStatus.READING_TASTE) }
            val p = loadProfile()
            val offline = _state.value.offline
            val session = if (offline) offlineSet(p) else p?.let { attempt { DjSetBuilder.buildSession(it) } }
            when {
                session != null && session.items.size >= (if (offline) 1 else 5) ->
                    begin(pc, session, prefs, null)
                offline -> fail(DjError.OFFLINE_NO_SONGS)
                prefs.taste.isBlank() -> askTaste(pc.service, prefs)
                else -> buildForText(pc, prefs, prefs.taste.ifBlank { tasteQuery().orEmpty() }, refine = false)
            }
        }
    }

    fun request(text: String, pc: PlayerConnection) = requestInternal(text.trim(), pc, saveAsTaste = false)

    fun answerTaste(text: String, pc: PlayerConnection) {
        val taste = text.trim().take(300)
        if (taste.isBlank()) return
        requestInternal(taste, pc, saveAsTaste = true)
    }

    fun cancelTaste() {
        buildJob?.cancel()
        finishVoice(DjPhase.IDLE)
        _state.update { it.copy(askingTaste = false, phase = DjPhase.IDLE, status = DjStatus.NONE) }
    }

    /** Stops building. The queue is only replaced in one step at the very end, so nothing is left half-queued. */
    fun cancel() {
        buildJob?.cancel()
        buildJob = null
        _state.update {
            if (it.phase == DjPhase.GENERATING) it.copy(phase = restPhase(), status = DjStatus.NONE) else it
        }
    }

    fun skipVoice() {
        finishVoice(if (_state.value.askingTaste) DjPhase.IDLE else DjPhase.PLAYING)
    }

    /** Ends the session, the voice and the monitoring. The music keeps playing. */
    fun stop() {
        buildJob?.cancel()
        buildJob = null
        endSession()
        serviceRef = null
        recentLines.clear()
        _state.update { DjState(djName = it.djName, hasBrain = it.hasBrain) }
    }

    /** Position of the DJ voice, so the UI can time words. No ticking loop here. */
    fun voicePositionMs(): Long = try {
        voicePlayer?.currentPosition?.toLong() ?: 0L
    } catch (e: IllegalStateException) {
        0L
    }

    /** How loud the voice is right now, 0 to 1, for the girl's mouth. Made-up rhythm when the file couldn't be read; 0 when not talking. */
    fun voiceLevel(): Float {
        if (voicePlayer == null || _state.value.phase != DjPhase.SPEAKING) return 0f
        val pos = voicePositionMs()
        val env = envelope
        if (env != null) return env.getOrElse((pos / VoiceEnvelope.WINDOW_MS).toInt()) { 0f }
        val t = pos / 1000.0
        return ((sin(t * 11.0) + sin(t * 27.0) * 0.6 + 1.6) / 3.2).toFloat().coerceIn(0f, 1f)
    }

    /** Short ideas for the UI. Empty without a Gemini key or without network. */
    suspend fun vibeCards(): List<String> {
        val key = loadKey()
        if (key.isBlank() || !online()) return emptyList()
        val topContext = withContext(Dispatchers.IO) {
            val top = attempt { database.songsByPlayTimeAsc().first().reversed().take(5) }.orEmpty()
            top.joinToString(", ") { "${it.title} de ${it.artists.firstOrNull()?.name ?: "Unknown"}" }
        }
        if (topContext.isBlank()) return emptyList()
        return GeminiDjClient(http, key).generateVibeCards(topContext)
    }

    /* ---------------- building ---------------- */

    private fun launchBuild(pc: PlayerConnection, block: suspend () -> Unit) {
        serviceRef = pc.service
        buildJob?.cancel()
        buildJob = scope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                fail(DjError.FAILED)
            }
        }
    }

    private fun requestInternal(text: String, pc: PlayerConnection, saveAsTaste: Boolean) {
        if (text.isBlank()) return
        launchBuild(pc) {
            if (_state.value.askingTaste) finishVoice(DjPhase.IDLE)
            val prefs = beginBuild()
            if (saveAsTaste || prefs.taste.isBlank()) saveTaste(text.take(300))
            _state.update { it.copy(status = DjStatus.READING_TASTE) }
            loadProfile()
            buildForText(pc, prefs, text, refine = true)
        }
    }

    private suspend fun beginBuild(): Prefs {
        val prefs = readPrefs()
        applyPrefs(prefs)
        loadKey()
        val off = !online()
        _state.update {
            it.copy(
                phase = DjPhase.GENERATING,
                status = DjStatus.THINKING,
                error = null,
                offline = off,
                askingTaste = false,
            )
        }
        return prefs
    }

    private suspend fun buildForText(pc: PlayerConnection, prefs: Prefs, text: String, refine: Boolean) {
        val current = profile
        val newSet: DjSetBuilder.DjSet? = if (_state.value.offline) {
            offlineSet(current)
        } else {
            _state.update { it.copy(status = DjStatus.SEARCHING) }
            var query = text
            if (refine && geminiKey.isNotBlank()) {
                query = GeminiDjClient(http, geminiKey).generateSearchQuery(text).getOrNull()
                    ?.takeIf { it.isNotBlank() } ?: text
            }
            // "pick your vibe" and similar say nothing concrete: the usual session, not a search
            val personal = if (current != null && DjSetBuilder.requestWords(text).isEmpty()) {
                attempt { DjSetBuilder.buildSession(current) }?.takeIf { it.items.size >= 5 }
            } else null
            personal
                ?: DjSetBuilder.buildForRequest(text, query, current).takeIf { it.items.isNotEmpty() }
                ?: current?.let { p -> attempt { DjSetBuilder.buildSession(p) } }
        }
        if (newSet == null || newSet.items.isEmpty()) {
            fail(if (_state.value.offline) DjError.OFFLINE_NO_SONGS else DjError.NO_RESULTS)
            return
        }
        begin(pc, newSet, prefs, if (refine) "El oyente pidió: «$text»." else null)
    }

    /** Queues the set in one step, starts watching it and says the intro. */
    private suspend fun begin(
        pc: PlayerConnection,
        newSet: DjSetBuilder.DjSet,
        prefs: Prefs,
        extraContext: String?,
    ) {
        val first = newSet.items.first()
        val title = first.mediaMetadata.title?.toString().orEmpty().ifBlank { "una canción" }
        val artist = first.mediaMetadata.artist?.toString().orEmpty().ifBlank { "tu artista favorito" }
        val block = newSet.blockAt(0)
        currentCoroutineContext().ensureActive()
        // no suspension from here to playQueue: a cancel can't leave a half-queued session
        monitorJob?.cancel()
        set = newSet
        curIndex = 0
        lastSpokenIndex = 0
        recentLines.clear()
        pc.playQueue(ListQueue(title = "${prefs.djName} Mix", items = newSet.items))
        _state.update {
            it.copy(
                phase = DjPhase.PLAYING,
                status = DjStatus.NONE,
                error = null,
                askingTaste = false,
                upcoming = upcomingOf(newSet, 0),
                position = 1,
                total = newSet.items.size,
            )
        }
        val describe = block?.let { DjSetBuilder.describe(it, title, artist, first = true) }
        val svc = pc.service // the intro must not keep the screen's connection alive
        startMonitor(svc, newSet) {
            talk(
                svc, prefs, title, artist, first = true,
                customRequest = listOfNotNull(extraContext, describe).joinToString(" ").ifBlank { null },
                fallback = DjSetBuilder.fallbackLine(block, title, artist, prefs.username, prefs.djName, first = true),
            )
        }
    }

    /** A new session that failed or was cancelled leaves the one already playing as it was. */
    private fun restPhase() = if (set != null) DjPhase.PLAYING else DjPhase.IDLE

    private fun fail(error: DjError) {
        _state.update { it.copy(phase = restPhase(), status = DjStatus.NONE, error = error) }
    }

    private suspend fun loadProfile(): TasteProfile? =
        attempt { TasteProfile.build(database, context) }?.also { profile = it }

    /** Fallback search from your taste (most listened artist), not a generic "Top Hits". */
    private fun tasteQuery(): String? {
        val p = profile ?: return null
        val top = p.songScore.entries.sortedByDescending { it.value }.take(10)
            .mapNotNull { p.songs[it.key]?.artists?.firstOrNull()?.name }
            .groupingBy { it }.eachCount().maxByOrNull { it.value }?.key
        return top?.let { "$it mix" }
    }

    /** Offline: only downloaded songs, the ones you like most first. */
    private suspend fun offlineSet(p: TasteProfile?): DjSetBuilder.DjSet? {
        val songs = withContext(Dispatchers.IO) {
            attempt { database.downloadedSongsByCreateDateAsc().first() }.orEmpty()
        }
        if (songs.isEmpty()) return null
        val picks = songs
            .sortedByDescending { (p?.songScore?.get(it.id) ?: 0.0) + Random.nextDouble() }
            .take(40)
            .map { DjSetBuilder.Pick(it.toMediaItem(), DjSetBuilder.Kind.FAVORITES) }
        return DjSetBuilder.DjSet(picks)
    }

    private suspend fun askTaste(svc: MusicService, prefs: Prefs) {
        val en = prefs.language == "en"
        val shortName = prefs.djName.removePrefix("DJ ").ifBlank { "Mochy" }
        val name = prefs.username
        val fallback = if (en) {
            "Hi${if (name.isNotBlank()) " $name" else ""}, I'm $shortName. I don't know you yet: tell me what you like (artists, genres, the mood you're in) and I'll build you a station around it."
        } else {
            "Hola${if (name.isNotBlank()) ", $name" else ""}, soy $shortName. Todavía no te conozco: cuéntame qué te gusta (artistas, géneros, el plan que tienes) y te pongo una estación basada en eso."
        }
        _state.update {
            it.copy(askingTaste = true, phase = DjPhase.IDLE, status = DjStatus.WRITING, script = fallback, error = null)
        }
        val line = if (geminiKey.isNotBlank() && !_state.value.offline) {
            GeminiDjClient(http, geminiKey)
                .generateTasteQuestion(prefs.djName, name, prefs.language, prefs.style).getOrNull() ?: fallback
        } else fallback
        if (!_state.value.askingTaste) return
        speak(svc, tasteQuestion = true) { line }
    }

    /* ---------------- watching the queue ---------------- */

    private data class Deck(val index: Int, val mediaId: String?, val playing: Boolean)

    /**
     * What the service is playing. Read from the service and not from [PlayerConnection]: the app makes a new
     * connection each time it comes back to the front, and the old one goes deaf. Follows crossfade's player swaps.
     */
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private fun decks(svc: MusicService): Flow<Deck> =
        svc.playerFlow.filterNotNull().flatMapLatest { player ->
            callbackFlow {
                fun push() {
                    trySend(
                        Deck(
                            player.currentMediaItemIndex,
                            player.currentMediaItem?.mediaId,
                            player.playWhenReady && player.playbackState != Player.STATE_ENDED,
                        ),
                    )
                }
                val listener = object : Player.Listener {
                    override fun onEvents(p: Player, events: Player.Events) = push()
                }
                player.addListener(listener)
                push()
                awaitClose { player.removeListener(listener) }
            }
        }.distinctUntilChanged()

    private fun startMonitor(svc: MusicService, initial: DjSetBuilder.DjSet, intro: () -> Unit) {
        monitorJob?.cancel()
        monitorJob = scope.launch {
            val prefs = attempt { readPrefs() }
            var previousIndex = -1
            var lastId: String? = null
            var previousTitle = ""
            var previousArtist = ""
            var expansions = 0
            val blockSkips = HashMap<Int, Int>()
            var playedMs = 0L
            var playingSince = -1L
            var durationMs = 0L

            val ticks = decks(svc)
            // wait until the queue we just started is really the one playing
            val firstId = initial.items.first().mediaId
            val ready = withTimeoutOrNull(8_000L) {
                ticks.first { it.mediaId == firstId }
            }
            if (ready == null) {
                endSession()
                return@launch
            }
            intro()

            // play time from the clock between play/pause changes: no polling loop
            launch {
                ticks.collect { deck ->
                    val playing = deck.playing
                    val now = SystemClock.elapsedRealtime()
                    if (playing) {
                        if (playingSince < 0) playingSince = now
                        val d = svc.player.duration
                        if (d > durationMs) durationMs = d
                    } else if (playingSince >= 0) {
                        playedMs += now - playingSince
                        playingSince = -1
                    }
                }
            }

            ticks.collect { deck ->
                val cur = svc.player.currentMediaItem ?: return@collect
                val s = this@DjSession.set ?: return@collect
                // the queue is no longer the DJ's: the current song is not in the set
                if (s.items.none { it.mediaId == cur.mediaId }) {
                    endSession()
                    return@collect
                }
                val index = deck.index
                if (index == previousIndex && cur.mediaId == lastId) return@collect
                curIndex = index

                val now = SystemClock.elapsedRealtime()
                if (playingSince >= 0) {
                    playedMs += now - playingSince
                    playingSince = now
                }
                val played = playedMs
                val previousDuration = durationMs
                playedMs = 0L
                durationMs = ((cur.metadata?.duration ?: 0).coerceAtLeast(0)) * 1000L

                // Adapts to what you do: skip and the similar ones that were coming go away;
                // love something new and more in that line comes right after.
                val prevPick = s.picks.getOrNull(previousIndex)
                if (prevPick != null && index == previousIndex + 1) {
                    val outcome = trackOutcome(played, previousDuration)
                    if (outcome == TrackOutcome.SKIPPED) {
                        val skippedId = prevPick.item.mediaId
                        val skippedArtist = prevPick.item.mediaMetadata.artist?.toString()
                        launch { attempt { DjSkipMemory.recordSkip(context, skippedId, skippedArtist) } }
                        adaptToSkip(svc, previousIndex, prevPick, index, blockSkips)
                    } else if (prevPick.kind in NEW_KINDS && expansions < 4 && !_state.value.offline) {
                        val liked = outcome == TrackOutcome.HEARD ||
                            attempt { database.getSongById(prevPick.item.mediaId)?.song?.liked } == true
                        if (liked) {
                            expansions++
                            launch { attempt { expandAfter(svc, prevPick) } }
                        }
                    }
                }
                previousIndex = index
                lastId = cur.mediaId

                val songTitle = cur.mediaMetadata.title?.toString() ?: "una canción"
                val artistName = cur.mediaMetadata.artist?.toString() ?: "tu artista favorito"

                val s2 = this@DjSession.set ?: return@collect
                val followsSet = s2.blocks.size > 1 && s2.items.getOrNull(index)?.mediaId == cur.mediaId
                val block = if (followsSet) s2.blockStartingAt(index) else null
                val talkSetting = prefs?.talk ?: "blocks"
                val speakNow = when {
                    talkSetting == "start" -> false
                    talkSetting == "often" -> index > 0 && index - lastSpokenIndex >= 2
                    followsSet -> block != null && index > 0 && index - lastSpokenIndex >= 2
                    else -> index > 0 && index - lastSpokenIndex >= 4
                }
                if (speakNow && prefs != null) {
                    lastSpokenIndex = index
                    val request = when {
                        block != null -> DjSetBuilder.describe(block, songTitle, artistName, first = false)
                        previousTitle.isNotEmpty() ->
                            "Acabamos de escuchar $previousTitle de $previousArtist, y ahora viene $songTitle de $artistName. Haz una transición fluida."
                        else -> null
                    }
                    talk(
                        svc, prefs, songTitle, artistName, first = false,
                        customRequest = request,
                        fallback = block?.let {
                            DjSetBuilder.fallbackLine(it, songTitle, artistName, prefs.username, prefs.djName, first = false)
                        },
                    )
                }
                previousTitle = songTitle
                previousArtist = artistName
                publishUpcoming()
            }
        }
    }

    /** The queue is not the DJ's any more (or the user ended it): back to idle, music untouched. */
    private fun endSession() {
        monitorJob?.cancel()
        monitorJob = null
        set = null
        finishVoice(DjPhase.IDLE)
        _state.update {
            it.copy(
                phase = DjPhase.IDLE,
                status = DjStatus.NONE,
                upcoming = emptyList(),
                position = 0,
                total = 0,
                askingTaste = false,
                voiceDurationMs = 0,
            )
        }
    }

    /**
     * You skipped [skipped]: out go the new songs by the same artist and, after two skips in a block
     * of new songs, the rest of that block. Only behind the current song, so indexes of what plays don't move.
     */
    private fun adaptToSkip(
        svc: MusicService,
        skippedIndex: Int,
        skipped: DjSetBuilder.Pick,
        currentIndex: Int,
        blockSkips: MutableMap<Int, Int>,
    ) {
        val s = set ?: return
        if (svc.player.currentMediaItem?.mediaId != s.items.getOrNull(currentIndex)?.mediaId) return
        val keys = DjSetBuilder.artistKeys(skipped.item)
        val block = s.blockAt(skippedIndex)
        val skipsInBlock = block?.let { b -> ((blockSkips[b.start] ?: 0) + 1).also { blockSkips[b.start] = it } } ?: 0
        val dropBlock = skipped.kind in NEW_KINDS && skipsInBlock >= 2 && block != null
        val drop = s.picks.indices.filter { i ->
            val p = s.picks[i]
            i > currentIndex && p.kind in NEW_KINDS && (
                (DjSetBuilder.artistKeys(p.item) intersect keys).isNotEmpty() ||
                    (dropBlock && block != null && i < block.start + block.size)
                )
        }
        if (drop.isEmpty()) return
        drop.sortedDescending().forEach { svc.player.removeMediaItem(it) }
        val gone = drop.toHashSet()
        set = DjSetBuilder.DjSet(s.picks.filterIndexed { i, _ -> i !in gone })
        publishUpcoming()
    }

    /** You liked [seed]: three similar ones right after the current song. */
    private suspend fun expandAfter(svc: MusicService, seed: DjSetBuilder.Pick) {
        val exclude = set?.items?.mapTo(HashSet()) { it.mediaId } ?: return
        val more = DjSetBuilder.moreLike(seed.item, profile, exclude)
        if (more.isEmpty()) return
        val s = set ?: return
        val player = svc.player
        val current = player.currentMediaItemIndex
        if (s.items.getOrNull(current)?.mediaId != player.currentMediaItem?.mediaId) return
        val inSet = s.items.mapTo(HashSet()) { it.mediaId }
        val fresh = more.filter { it.item.mediaId !in inSet }
        if (fresh.isEmpty()) return
        val at = current + 1
        player.addMediaItems(at, fresh.map { it.item })
        set = DjSetBuilder.DjSet(s.picks.take(at) + fresh + s.picks.drop(at))
        publishUpcoming()
    }

    private fun publishUpcoming() {
        val s = set ?: return
        _state.update { it.copy(upcoming = upcomingOf(s, curIndex), position = curIndex + 1, total = s.items.size) }
    }

    private fun upcomingOf(s: DjSetBuilder.DjSet, index: Int): List<DjUpcoming> =
        s.picks.drop(index + 1).take(20).mapIndexed { n, pick ->
            val md = pick.item.mediaMetadata
            DjUpcoming(
                mediaId = pick.item.mediaId,
                title = md.title?.toString().orEmpty(),
                artist = md.artist?.toString().orEmpty(),
                artworkUri = md.artworkUri?.toString(),
                talksBefore = talksAt(s, index + 1 + n),
            )
        }

    private fun talksAt(s: DjSetBuilder.DjSet, i: Int): Boolean = when {
        i <= 0 || talkMode == "start" -> false
        talkMode == "often" -> i - lastSpokenIndex >= 2 && (i - lastSpokenIndex) % 2 == 0
        s.blocks.size > 1 -> s.blockStartingAt(i) != null
        else -> i - lastSpokenIndex >= 4 && (i - lastSpokenIndex) % 4 == 0
    }

    /* ---------------- the voice ---------------- */

    private fun talk(
        svc: MusicService,
        prefs: Prefs,
        title: String,
        artist: String,
        first: Boolean,
        customRequest: String?,
        fallback: String?,
    ) {
        speak(svc, tasteQuestion = false) { silent ->
            _state.update { it.copy(status = DjStatus.WRITING) }
            val ai = !silent && !_state.value.offline && geminiKey.isNotBlank()
            val written = if (ai) {
                GeminiDjClient(http, geminiKey).generateScript(
                    prefs.djName, prefs.username, prefs.language, title, artist, first, customRequest,
                    style = prefs.style,
                    recentLines = if (first) emptyList() else recentLines.toList(),
                ).getOrNull()
            } else null
            val script = written ?: fallback ?: plainFallback(prefs, title, artist, first)
            recentLines.addLast(script)
            while (recentLines.size > 6) recentLines.removeFirst()
            script
        }
    }

    private fun plainFallback(prefs: Prefs, title: String, artist: String, first: Boolean): String {
        val who = prefs.username.takeIf { it.isNotBlank() }?.let { " $it" } ?: ""
        return if (first) {
            listOf(
                "¡Hola$who! Soy ${prefs.djName}. Aquí viene una mezcla empezando con $title. ¡Súbele al volumen!",
                "¿Qué tal$who? Te habla ${prefs.djName}. Que suene la música con $artist.",
            ).random()
        } else {
            listOf(
                "Ahora, $artist con «$title».",
                "Va «$title». Atento a cómo arranca.",
                "Cambio de aires: $artist.",
                "Ésta de $artist me encanta. «$title».",
            ).filterNot { line -> recentLines.any { it == line } }.ifEmpty { listOf("Que suene $artist.") }.random()
        }
    }

    /**
     * Writes the line, records it and plays it over the music. If nothing can be recorded the script
     * stays on screen and the music is never ducked.
     */
    private fun speak(svc: MusicService, tasteQuestion: Boolean, write: suspend (silent: Boolean) -> String) {
        serviceRef = svc
        val after = if (tasteQuestion) DjPhase.IDLE else DjPhase.PLAYING
        finishVoice(after)
        val token = ++voiceToken
        voiceJob = scope.launch {
            try {
                val muted = svc.isMuted.value
                val playing = tasteQuestion ||
                    withTimeoutOrNull(8_000L) { decks(svc).first { it.playing } } != null
                val silent = muted || !playing
                if (silent) {
                    // muted or paused: the script only, no voice
                    val text = write(true)
                    _state.update { it.copy(script = text) }
                    finishVoice(after)
                    return@launch
                }
                if (!tasteQuestion) startWatch(svc, after)
                val text = write(false)
                _state.update { it.copy(script = text, status = DjStatus.RECORDING) }
                val file = withContext(Dispatchers.IO) {
                    deleteIntros()
                    File(context.cacheDir, "dj_intro_${System.currentTimeMillis()}.mp3")
                }
                val audio = synthesize(text, file)
                if (audio == null || token != voiceToken) {
                    if (token == voiceToken) finishVoice(after)
                    return@launch
                }
                playVoice(svc, audio, after, token)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (token == voiceToken) finishVoice(after)
            }
        }
    }

    /** Pause, mute or another song while the DJ talks: the voice stops. */
    private fun startWatch(svc: MusicService, after: DjPhase) {
        watchJob?.cancel()
        val startId = svc.player.currentMediaItem?.mediaId
        watchJob = scope.launch {
            combine(decks(svc), svc.isMuted) { deck, muted ->
                !deck.playing || muted || deck.mediaId != startId
            }.first { it }
            finishVoice(after)
        }
    }

    private suspend fun synthesize(text: String, file: File): File? {
        if (!_state.value.offline) {
            if (attempt { DjVoice.synthesize(context, text, file) }?.isSuccess == true && file.length() > 0) return file
            file.delete()
            if (attempt { omni.synthesize(text, DjVoice.ELEVENLABS_DEFAULT, file) }?.isSuccess == true && file.length() > 0) return file
            file.delete()
        }
        val wav = File(file.parentFile, file.nameWithoutExtension + ".wav")
        if (androidTts(text, wav) && wav.length() > 0) return wav
        wav.delete()
        return null
    }

    private suspend fun androidTts(text: String, out: File): Boolean {
        var tts: TextToSpeech? = null
        try {
            return withTimeoutOrNull(10_000L) {
                suspendCancellableCoroutine<Boolean> { cont ->
                    val fired = AtomicBoolean(false)
                    fun done(ok: Boolean) {
                        if (fired.compareAndSet(false, true)) cont.resume(ok)
                    }
                    tts = TextToSpeech(context) { status ->
                        val engine = tts
                        if (status != TextToSpeech.SUCCESS || engine == null) {
                            done(false)
                            return@TextToSpeech
                        }
                        val locale = when (language) {
                            "es" -> Locale.forLanguageTag("es")
                            "en" -> Locale.ENGLISH
                            else -> Locale.getDefault()
                        }
                        if (engine.setLanguage(locale) < TextToSpeech.LANG_AVAILABLE) {
                            done(false)
                            return@TextToSpeech
                        }
                        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                            override fun onStart(utteranceId: String?) {}
                            override fun onDone(utteranceId: String?) = done(true)

                            @Deprecated("Deprecated in Java")
                            override fun onError(utteranceId: String?) = done(false)
                            override fun onError(utteranceId: String?, errorCode: Int) = done(false)
                        })
                        if (engine.synthesizeToFile(text, null, out, "dj") != TextToSpeech.SUCCESS) done(false)
                    }
                }
            } ?: false
        } finally {
            tts?.shutdown()
        }
    }

    private fun playVoice(svc: MusicService, file: File, after: DjPhase, token: Int) {
        val volume = svc.playerVolume.value.coerceIn(0f, 1f)
        val player = MediaPlayer()
        voicePlayer = player
        try {
            player.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build(),
            )
            player.setDataSource(file.absolutePath)
            player.setVolume(volume, volume)
            player.setOnPreparedListener { p ->
                if (token != voiceToken || voicePlayer !== p) return@setOnPreparedListener
                try {
                    p.start()
                } catch (e: IllegalStateException) {
                    finishVoice(after)
                    return@setOnPreparedListener
                }
                svc.setDjDucked(true)
                _state.update {
                    it.copy(
                        phase = DjPhase.SPEAKING,
                        status = DjStatus.ON_AIR,
                        voiceDurationMs = p.duration.toLong().coerceAtLeast(0L),
                    )
                }
            }
            player.setOnCompletionListener { p -> if (token == voiceToken && voicePlayer === p) finishVoice(after) }
            player.setOnErrorListener { p, _, _ ->
                if (token == voiceToken && voicePlayer === p) finishVoice(after)
                true
            }
            player.prepareAsync()
            envelopeJob?.cancel()
            envelopeJob = scope.launch {
                val levels = VoiceEnvelope.compute(file)
                if (token == voiceToken) envelope = levels
            }
        } catch (e: Exception) {
            finishVoice(after)
        }
    }

    /**
     * The one way a voice ends (done, error, skip, cancel, stop). Safe to call any number of times:
     * always releases the player, deletes the file and brings the music back up.
     */
    private fun finishVoice(after: DjPhase) {
        voiceToken++
        voiceJob?.cancel()
        voiceJob = null
        watchJob?.cancel()
        watchJob = null
        envelopeJob?.cancel()
        envelopeJob = null
        envelope = null
        voicePlayer?.let { p ->
            voicePlayer = null
            try {
                p.setOnPreparedListener(null)
                p.setOnCompletionListener(null)
                p.setOnErrorListener(null)
                p.release()
            } catch (e: Exception) {
                // already released: nothing to do
            }
        }
        deleteIntros()
        serviceRef?.setDjDucked(false)
        _state.update {
            it.copy(
                phase = if (after == DjPhase.IDLE || it.phase == DjPhase.SPEAKING) after else it.phase,
                status = if (it.status == DjStatus.WRITING || it.status == DjStatus.RECORDING || it.status == DjStatus.ON_AIR) {
                    DjStatus.NONE
                } else it.status,
                voiceDurationMs = 0,
            )
        }
    }

    private fun deleteIntros() {
        context.cacheDir.listFiles { f -> f.name.startsWith("dj_intro_") }?.forEach { it.delete() }
    }

    /* ---------------- settings and helpers ---------------- */

    private suspend fun readPrefs(): Prefs = withContext(Dispatchers.IO) {
        val p = context.dataStore.data.first()
        val custom = p[DjNameKey].orEmpty()
        Prefs(
            djName = if (custom.isNotBlank()) "DJ $custom" else DEFAULT_NAME,
            username = p[UsernameKey].orEmpty(),
            language = p[DjLanguageKey] ?: "auto",
            talk = p[DjTalkKey] ?: "blocks",
            style = p[DjStyleKey] ?: "radio",
            taste = p[DjTasteKey].orEmpty(),
        )
    }

    private fun applyPrefs(prefs: Prefs) {
        language = prefs.language
        talkMode = prefs.talk
        _state.update { it.copy(djName = prefs.djName) }
    }

    private suspend fun saveTaste(taste: String) = withContext(Dispatchers.IO) {
        context.dataStore.edit { it[DjTasteKey] = taste }
    }

    private suspend fun loadKey(): String {
        val key = withContext(Dispatchers.IO) { DjVoice.geminiKey(context) }
        geminiKey = key
        _state.update { it.copy(hasBrain = key.isNotBlank()) }
        return key
    }

    /** A network that really reaches the internet, not a wifi with a login page in front. */
    private fun online(): Boolean = try {
        val cm = context.getSystemService(ConnectivityManager::class.java)
        val caps = cm?.getNetworkCapabilities(cm.activeNetwork)
        caps != null &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    } catch (e: Exception) {
        false
    }

    /** Runs [block]; any failure becomes null, but cancellation always goes through. */
    private suspend fun <T> attempt(block: suspend () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }

    private companion object {
        const val DEFAULT_NAME = "DJ Dezzy"
        val NEW_KINDS = setOf(DjSetBuilder.Kind.DISCOVERY, DjSetBuilder.Kind.ARTIST_NEW)
    }
}
