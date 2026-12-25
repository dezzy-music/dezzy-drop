// Ported from OpenTune (DJ)
package com.mochyy.mochymusic.dj

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.PowerManager
import android.os.SystemClock
import androidx.datastore.preferences.core.edit
import androidx.media3.common.Player
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.constants.DjLanguageKey
import com.mochyy.mochymusic.i18n.appText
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
import com.mochyy.mochymusic.audiobook.isAudiobookMediaId
import com.mochyy.mochymusic.podcast.isPodcastMediaId
import com.mochyy.mochymusic.radio.isRadioMediaId
import com.mochyy.mochymusic.utils.OfflineMode
import com.mochyy.mochymusic.utils.dataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import java.io.File
import java.time.LocalTime
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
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
) {
    /** the host is on air: the queue is theirs, also with the app in the background */
    val active: Boolean get() = total > 0
}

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
    private var curIndex = 0

    /** the queue is yours and the host only talks over it; false when they put the set together themselves */
    private var following = false

    /** when the host last spoke, by songs and by minutes of music, and how chatty this session came out */
    private var songsSinceTalk = 0
    private var musicSinceTalkMs = 0L
    private var chattiness = 1.0
    private var dayPart = 0

    /** the words for the next song, written and recorded while this one plays */
    private class Ready(val mediaId: String, val script: String, val audio: File?)
    private var ready: Ready? = null
    private var prepareJob: Job? = null

    /** songs that need the internet, set aside when it went away */
    private var parked: List<DjSetBuilder.Pick> = emptyList()
    private val recentLines = ArrayDeque<String>()
    private var voicePlayer: MediaPlayer? = null
    private var voiceFile: File? = null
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

    /**
     * The host comes on air. With something in the queue they keep you company over your own songs, in your order and
     * without touching what is playing; only with an empty queue do they pick the music. Asking in words is [request].
     */
    fun start(pc: PlayerConnection) {
        if (_state.value.phase == DjPhase.GENERATING) return
        if (pc.service.player.currentMediaItem != null) {
            follow(pc)
            return
        }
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

    /** The one control people get in the host's player. */
    fun skipSong() {
        val svc = serviceRef ?: return
        if (set != null && svc.player.hasNextMediaItem()) svc.player.seekToNextMediaItem()
    }

    /** "What should I listen for?", "why this one?": the host answers about the song that is playing. */
    fun ask(kind: String) {
        val svc = serviceRef ?: return
        val s = set ?: return
        val pick = s.picks.getOrNull(curIndex) ?: return
        val title = pick.item.mediaMetadata.title?.toString().orEmpty()
        val artist = pick.item.mediaMetadata.artist?.toString().orEmpty()
        scope.launch {
            val prefs = attempt { readPrefs() } ?: return@launch
            val (question, plain) = when (kind) {
                "porque" -> if (pick.kind == DjSetBuilder.Kind.YOURS) {
                    "El oyente pregunta por qué suena esta canción. Es de su propia lista, la eligió él o ella: dilo con gracia y cuenta qué tiene de especial." to
                        appText(R.string.dj_ask_why_yours)
                } else "El oyente pregunta por qué pusiste esta canción. Motivo real: ${pick.reason ?: "encaja con lo que suele escuchar"}." to
                    (pick.reason?.let { appText(R.string.dj_ask_why_reason, it) } ?: appText(R.string.dj_ask_why_default))
                "ritmo" -> "El oyente pregunta por el ritmo de esta canción: descríbelo sin inventar cifras." to
                    appText(R.string.dj_ask_rhythm, title)
                else -> "El oyente pregunta en qué fijarse mientras suena esta canción." to
                    appText(R.string.dj_ask_listen_for)
            }
            talk(svc, prefs, title, artist, first = false, customRequest = question, fallback = plain)
        }
    }

    /** Talk less or more, from the DJ's own buttons. */
    fun talkMore(more: Boolean) {
        scope.launch {
            attempt {
                val order = listOf("start", "blocks", "often")
                context.dataStore.edit {
                    val now = order.indexOf(it[DjTalkKey] ?: "blocks").coerceAtLeast(0)
                    it[DjTalkKey] = order[(now + if (more) 1 else -1).coerceIn(0, 2)]
                }
            }
        }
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
            top.joinToString(", ") { "${it.title} - ${it.artists.firstOrNull()?.name ?: appText(R.string.dj_unknown_artist)}" }
        }
        if (topContext.isBlank()) return emptyList()
        val lang = attempt { readPrefs().language } ?: "auto"
        return GeminiDjClient(http, key).generateVibeCards(topContext, lang)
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

    /** your own queue, song by song, as the player has it now */
    private fun queueSet(player: Player) = DjSetBuilder.DjSet(
        (0 until player.mediaItemCount).map { DjSetBuilder.Pick(player.getMediaItemAt(it), DjSetBuilder.Kind.YOURS) },
    )

    /** The host over the music you already have on: not one song is added, removed, moved or restarted. */
    private fun follow(pc: PlayerConnection) {
        launchBuild(pc) {
            val prefs = beginBuild()
            val svc = pc.service
            val player = svc.player
            val item = player.currentMediaItem ?: return@launchBuild fail(DjError.NO_RESULTS)
            val title = item.mediaMetadata.title?.toString().orEmpty().ifBlank { appText(R.string.dj_generic_song) }
            val artist = item.mediaMetadata.artist?.toString().orEmpty().ifBlank { appText(R.string.dj_generic_artist) }
            val yours = queueSet(player)
            following = true
            resetSession(yours, player.currentMediaItemIndex)
            _state.update {
                it.copy(phase = DjPhase.PLAYING, status = DjStatus.NONE, error = null, askingTaste = false)
            }
            publishUpcoming()
            startMonitor(svc, item.mediaId) {
                if (isSpoken(item.mediaId)) return@startMonitor
                talk(
                    svc, prefs, title, artist, first = true,
                    customRequest = "El oyente ya estaba escuchando su propia música y su propia lista; tú no la cambias ni eliges nada, " +
                        "solo lo acompañas. Ahora mismo suena «$title» de $artist: preséntate y habla de lo que ya está sonando, sin anunciar un cambio.",
                    fallback = appText(
                        R.string.dj_follow_fallback,
                        prefs.username.takeIf { it.isNotBlank() }?.let { " $it" } ?: "",
                        prefs.djName,
                        title,
                    ),
                )
            }
        }
    }

    private fun isSpoken(id: String?) = id.isRadioMediaId() || id.isPodcastMediaId() || isAudiobookMediaId(id)

    /** a session starts from zero over [newSet] */
    private fun resetSession(newSet: DjSetBuilder.DjSet, index: Int) {
        monitorJob?.cancel()
        set = newSet
        curIndex = index
        forgetReady()
        // recordings a closed app left behind
        context.cacheDir.listFiles { f -> f.name.startsWith("dj_next_") }?.forEach { it.delete() }
        parked = emptyList()
        songsSinceTalk = 0
        musicSinceTalkMs = 0L
        chattiness = Random.nextDouble(0.75, 1.25)
        dayPart = DjTalkBrain.dayPart(LocalTime.now().hour)
        recentLines.clear()
    }

    /** Queues the set in one step, starts watching it and says the intro. */
    private suspend fun begin(
        pc: PlayerConnection,
        newSet: DjSetBuilder.DjSet,
        prefs: Prefs,
        extraContext: String?,
    ) {
        val first = newSet.items.first()
        val title = first.mediaMetadata.title?.toString().orEmpty().ifBlank { appText(R.string.dj_generic_song) }
        val artist = first.mediaMetadata.artist?.toString().orEmpty().ifBlank { appText(R.string.dj_generic_artist) }
        val block = newSet.blockAt(0)
        currentCoroutineContext().ensureActive()
        // no suspension from here to playQueue: a cancel can't leave a half-queued session
        following = false
        resetSession(newSet, 0)
        pc.playQueue(ListQueue(title = appText(R.string.dj_mix_title, prefs.djName), items = newSet.items))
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
        startMonitor(svc, first.mediaId) {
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
    internal suspend fun offlineSet(p: TasteProfile?): DjSetBuilder.DjSet? {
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
        val shortName = prefs.djName.removePrefix("DJ ").ifBlank { appText(R.string.dezzy_app_label) }
        val name = prefs.username
        val fallback = appText(
            R.string.dj_ask_taste_fallback,
            name.takeIf { it.isNotBlank() }?.let { " $it" } ?: "",
            shortName,
        )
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

    private data class Deck(val index: Int, val mediaId: String?, val playing: Boolean, val songs: Int)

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
                            player.mediaItemCount,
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

    private fun startMonitor(svc: MusicService, firstId: String, intro: () -> Unit) {
        monitorJob?.cancel()
        monitorJob = scope.launch {
            var previousIndex = -1
            var lastId: String? = null
            var previousTitle = ""
            var previousArtist = ""
            var expansions = 0
            val blockSkips = HashMap<Int, Int>()
            var skipsInRow = 0
            var playedMs = 0L
            var playingSince = -1L
            var durationMs = 0L

            val ticks = decks(svc)
            // wait until the queue we just started is really the one playing
            val started = withTimeoutOrNull(8_000L) {
                ticks.first { it.mediaId == firstId }
            }
            if (started == null) {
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

            launch { watchNetwork(svc) }

            ticks.collect { deck ->
                val cur = svc.player.currentMediaItem ?: return@collect
                val index = deck.index
                // the queue is no longer the DJ's: you put something of yours on, and the host stays with it
                if (this@DjSession.set?.items?.none { it.mediaId == cur.mediaId } == true) {
                    following = true
                    parked = emptyList()
                }
                if (following) {
                    this@DjSession.set = queueSet(svc.player)
                    curIndex = index
                    publishUpcoming()
                }
                val s = this@DjSession.set ?: return@collect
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
                musicSinceTalkMs += played
                if (previousIndex >= 0) songsSinceTalk++
                if (OfflineMode.isOn != _state.value.offline) launch { attempt { followNetwork(svc) } }

                // Adapts to what you do: skip and the similar ones that were coming go away;
                // love something new and more in that line comes right after.
                val prevPick = s.picks.getOrNull(previousIndex)
                var loved = false
                var skipped = false
                if (prevPick != null && index == previousIndex + 1) {
                    val outcome = trackOutcome(played, previousDuration)
                    skipped = outcome == TrackOutcome.SKIPPED
                    if (skipped) {
                        val skippedId = prevPick.item.mediaId
                        val skippedArtist = prevPick.item.mediaMetadata.artist?.toString()
                        launch { attempt { DjSkipMemory.recordSkip(context, skippedId, skippedArtist) } }
                        adaptToSkip(svc, previousIndex, prevPick, index, blockSkips)
                    } else if (prevPick.kind in NEW_KINDS) {
                        loved = outcome == TrackOutcome.HEARD ||
                            attempt { database.getSongById(prevPick.item.mediaId)?.song?.liked } == true
                        if (loved && expansions < 4 && !_state.value.offline) {
                            expansions++
                            launch { attempt { expandAfter(svc, prevPick) } }
                        }
                    }
                }
                skipsInRow = if (skipped) skipsInRow + 1 else 0
                val isFirst = previousIndex < 0
                previousIndex = index
                lastId = cur.mediaId

                val songTitle = cur.mediaMetadata.title?.toString() ?: appText(R.string.dj_generic_song)
                val artistName = cur.mediaMetadata.artist?.toString() ?: appText(R.string.dj_generic_artist)

                // the words for this song were prepared while the last one played, or it was decided to say nothing;
                // after a skip there is nothing prepared worth saying, except maybe about the skips
                val prepared = ready
                ready = null
                val wasPlanned = prepareJob?.isCompleted == true
                prepareJob?.cancel()
                if (prepared?.mediaId == cur.mediaId && !skipped) {
                    speakReady(svc, prepared, cur.mediaId)
                } else {
                    prepared?.audio?.delete()
                    if (!isFirst && (skipped || !wasPlanned)) {
                        val prefs = attempt { readPrefs() }
                        val s2 = this@DjSession.set ?: return@collect
                        val pick = s2.picks.getOrNull(index)
                        val why = if (prefs == null || pick == null) null else decide(s2, index, prefs, loved, skipsInRow)
                        if (prefs != null && why != null) {
                            val (request, plain) = requestFor(s2, index, why, previousTitle, previousArtist, prefs)
                            talk(svc, prefs, songTitle, artistName, first = false, customRequest = request, fallback = plain)
                        }
                    }
                }
                previousTitle = songTitle
                previousArtist = artistName
                val lovedNow = loved
                prepareJob = launch { attempt { prepareNext(svc, cur.mediaId, songTitle, artistName, lovedNow) } }
                publishUpcoming()
            }
        }
    }

    /** Whether to speak at the song in [index]. */
    private fun decide(s: DjSetBuilder.DjSet, index: Int, prefs: Prefs, loved: Boolean, skipsInRow: Int, extraMs: Long = 0L): DjTalkBrain.Reason? {
        if (isSpoken(s.items.getOrNull(index)?.mediaId)) return null
        val part = DjTalkBrain.dayPart(LocalTime.now().hour)
        return DjTalkBrain.decide(
            DjTalkBrain.Moment(
                songsSince = songsSinceTalk + if (index == curIndex) 0 else 1,
                minutesSince = (musicSinceTalkMs + extraMs) / 60_000.0,
                blockStarts = s.blocks.size > 1 && s.blockStartingAt(index) != null,
                newToYou = s.picks.getOrNull(index)?.kind in NEW_KINDS,
                lovedPrevious = loved,
                dayPartChanged = part != dayPart,
                skipsInRow = skipsInRow,
            ),
            prefs.talk, Random.nextDouble(), chattiness,
        )
    }

    /** What the writer gets told, and the line to use when there is nobody to write. */
    private fun requestFor(
        s: DjSetBuilder.DjSet,
        index: Int,
        why: DjTalkBrain.Reason,
        previousTitle: String,
        previousArtist: String,
        prefs: Prefs,
    ): Pair<String, String?> {
        val md = s.items[index].mediaMetadata
        val title = md.title?.toString() ?: appText(R.string.dj_generic_song)
        val artist = md.artist?.toString() ?: appText(R.string.dj_generic_artist)
        val block = if (s.blocks.size > 1) s.blockStartingAt(index) else null
        val request = listOfNotNull(
            block?.let { DjSetBuilder.describe(it, title, artist, first = false) },
            if (block == null && previousTitle.isNotEmpty()) "Acabamos de escuchar $previousTitle de $previousArtist." else null,
            if (following) "La lista es del oyente: no digas que tú elegiste la canción ni que cambias de rumbo." else null,
            DjTalkBrain.hint(why),
            // a host who always talks for the same time sounds like a machine
            if (Random.nextInt(5) < 2) "Esta vez, una sola frase muy corta." else null,
        ).joinToString(" ")
        val plain = when (why) {
            DjTalkBrain.Reason.AFTER_SKIPS ->
                if (following) appText(R.string.dj_skip_fallback_following) else appText(R.string.dj_skip_fallback_dj)
            else -> block?.let { DjSetBuilder.fallbackLine(it, title, artist, prefs.username, prefs.djName, first = false) }
        }
        return request to plain
    }

    /**
     * Near the end of the song decides about the next one and, if there is something to say, leaves it
     * written and recorded, so the voice comes in with the song and not half a minute late.
     */
    private suspend fun prepareNext(svc: MusicService, songId: String, title: String, artist: String, lovedThis: Boolean) {
        while (true) {
            val player = svc.player
            if (player.currentMediaItem?.mediaId != songId) return
            val left = player.duration - player.currentPosition
            if (player.duration > 0 && left <= PREPARE_BEFORE_MS) break
            delay(if (player.duration <= 0) 5_000L else (left - PREPARE_BEFORE_MS).coerceIn(1_000L, 30_000L))
        }
        val player = svc.player
        // your queue may be shuffled or have changed while the song played
        if (following) set = queueSet(player)
        val s = set ?: return
        val index = if (following) player.nextMediaItemIndex else curIndex + 1
        val next = s.picks.getOrNull(index) ?: return
        if (player.nextMediaItemIndex != index || index == curIndex || svc.isMuted.value) return
        val prefs = readPrefs()
        // the song that is ending counts too, it is not in the total until the next one starts
        val why = decide(s, index, prefs, lovedThis, skipsInRow = 0, extraMs = player.duration.coerceAtLeast(0L)) ?: return
        val (request, plain) = requestFor(s, index, why, title, artist, prefs)
        val md = next.item.mediaMetadata
        val script = write(prefs, md.title?.toString().orEmpty(), md.artist?.toString().orEmpty(), first = false, request, plain, silent = false)
        val file = File(context.cacheDir, "dj_next_${System.currentTimeMillis()}.mp3")
        val audio = try {
            synthesize(script, file)
        } catch (e: CancellationException) {
            file.delete()
            throw e
        }
        ready = Ready(next.item.mediaId, script, audio)
    }

    private fun forgetReady() {
        prepareJob?.cancel()
        prepareJob = null
        ready?.audio?.delete()
        ready = null
    }

    /* ---------------- without internet ---------------- */

    /** The network can go in the middle of a song: the queue has to be fixed before the next one, not when it fails. */
    private suspend fun watchNetwork(svc: MusicService) {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return
        callbackFlow {
            val callback = object : ConnectivityManager.NetworkCallback() {
                override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                    trySend(caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED))
                }
                override fun onLost(network: Network) {
                    trySend(false)
                }
            }
            cm.registerDefaultNetworkCallback(callback)
            awaitClose { cm.unregisterNetworkCallback(callback) }
        }.distinctUntilChanged().collectLatest {
            delay(4_000L) // a lift or a change of tower is not "no connection"
            attempt { followNetwork(svc) }
        }
    }

    /** Offline the session goes on with what is downloaded; back online it takes up what it had set aside. */
    private suspend fun followNetwork(svc: MusicService) {
        val off = !online()
        if (off == _state.value.offline || set == null) return
        _state.update { it.copy(offline = off) }
        if (following) return // your queue is not the DJ's to rearrange
        if (off) {
            val downloaded = withContext(Dispatchers.IO) {
                database.downloadedSongsByCreateDateAsc().first().mapTo(HashSet()) { it.id }
            }
            val extra = offlineSet(profile)?.picks.orEmpty()
            val s = set ?: return
            if (!inStep(svc, s)) return
            val gone = s.picks.indices.filter { it > curIndex && s.picks[it].item.mediaId !in downloaded }.toHashSet()
            val known = s.items.mapTo(HashSet()) { it.mediaId }
            val fresh = extra.filter { it.item.mediaId !in known }
            // nothing downloaded: what is already buffered may still play, so nothing is taken away
            if (fresh.isEmpty() && s.picks.size - gone.size <= curIndex + 1) return
            gone.sortedDescending().forEach { svc.player.removeMediaItem(it) }
            parked = s.picks.filterIndexed { i, _ -> i in gone }
            svc.player.addMediaItems(fresh.map { it.item })
            set = DjSetBuilder.DjSet(s.picks.filterIndexed { i, _ -> i !in gone } + fresh)
        } else {
            val s = set ?: return
            if (parked.isEmpty() || !inStep(svc, s)) return
            val at = (curIndex + 2).coerceAtMost(s.picks.size)
            svc.player.addMediaItems(at, parked.map { it.item })
            set = DjSetBuilder.DjSet(s.picks.take(at) + parked + s.picks.drop(at))
            parked = emptyList()
        }
        publishUpcoming()
    }

    /** the player's queue is still, song by song, the session's */
    private fun inStep(svc: MusicService, s: DjSetBuilder.DjSet): Boolean =
        svc.player.mediaItemCount == s.items.size &&
            svc.player.currentMediaItemIndex == curIndex &&
            svc.player.currentMediaItem?.mediaId == s.items.getOrNull(curIndex)?.mediaId

    /** The queue is not the DJ's any more (or the user ended it): back to idle, music untouched. */
    private fun endSession() {
        monitorJob?.cancel()
        monitorJob = null
        following = false
        set = null
        parked = emptyList()
        forgetReady()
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
        if (following || svc.player.currentMediaItem?.mediaId != s.items.getOrNull(currentIndex)?.mediaId) return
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
        s.picks.drop(index + 1).take(20).map { pick ->
            val md = pick.item.mediaMetadata
            DjUpcoming(
                mediaId = pick.item.mediaId,
                title = md.title?.toString().orEmpty(),
                artist = md.artist?.toString().orEmpty(),
                artworkUri = md.artworkUri?.toString(),
            )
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
            write(prefs, title, artist, first, customRequest, fallback, silent)
        }
    }

    private suspend fun write(
        prefs: Prefs,
        title: String,
        artist: String,
        first: Boolean,
        customRequest: String?,
        fallback: String?,
        silent: Boolean,
    ): String {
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
        return script
    }

    /** the count towards the next words starts again */
    private fun spoke() {
        songsSinceTalk = 0
        musicSinceTalkMs = 0L
        dayPart = DjTalkBrain.dayPart(LocalTime.now().hour)
    }

    /** Says what was left recorded, a moment into the song and never at the same second. */
    private fun speakReady(svc: MusicService, line: Ready, songId: String) {
        serviceRef = svc
        finishVoice(DjPhase.PLAYING)
        val token = ++voiceToken
        voiceJob = scope.launch {
            try {
                delay(Random.nextLong(900L, 6_500L))
                if (svc.isMuted.value || svc.player.currentMediaItem?.mediaId != songId || !svc.player.playWhenReady) {
                    line.audio?.delete()
                    return@launch
                }
                spoke()
                _state.update { it.copy(script = line.script) }
                val audio = line.audio ?: return@launch
                startWatch(svc, DjPhase.PLAYING)
                playVoice(svc, audio, DjPhase.PLAYING, token)
            } catch (e: CancellationException) {
                line.audio?.delete()
                throw e
            }
        }
    }

    private fun plainFallback(prefs: Prefs, title: String, artist: String, first: Boolean): String {
        val who = prefs.username.takeIf { it.isNotBlank() }?.let { " $it" } ?: ""
        return if (first) {
            listOf(
                appText(R.string.dj_plain_first_1, who, prefs.djName, title),
                appText(R.string.dj_plain_first_2, who, prefs.djName, artist),
            ).random()
        } else {
            listOf(
                appText(R.string.dj_plain_next_1, artist, title),
                appText(R.string.dj_plain_next_2, title),
                appText(R.string.dj_plain_next_3, artist),
                appText(R.string.dj_plain_next_4, artist, title),
            ).filterNot { line -> recentLines.any { it == line } }.ifEmpty { listOf(appText(R.string.dj_plain_next_fallback, artist)) }.random()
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
        if (!tasteQuestion) spoke()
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
        }
        // no free voice: without a voice key the script stays on screen and nothing is spoken
        return null
    }

    private fun playVoice(svc: MusicService, file: File, after: DjPhase, token: Int) {
        val volume = svc.playerVolume.value.coerceIn(0f, 1f)
        val player = MediaPlayer()
        voicePlayer = player
        voiceFile = file
        try {
            player.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build(),
            )
            // with the screen off the phone may doze between two words
            player.setWakeMode(context, PowerManager.PARTIAL_WAKE_LOCK)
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
        voiceFile?.delete()
        voiceFile = null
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
    private fun online(): Boolean = !OfflineMode.isOn && try {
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
        const val PREPARE_BEFORE_MS = 45_000L
        val NEW_KINDS = setOf(DjSetBuilder.Kind.DISCOVERY, DjSetBuilder.Kind.ARTIST_NEW)
    }
}
