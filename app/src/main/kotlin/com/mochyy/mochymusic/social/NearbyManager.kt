// NearbyManager.kt: "Aparecer cerca" (publish a 6-character zone for 24 h) and "Cerca de ti" / the map (read the zones around mine).
// Off by default. Location is read once, from the system's own LocationManager (coarse permission only, no Google Play services),
// and only the geohash zone leaves the phone. No coordinate, zone or key is ever written to the logs.

package com.mochyy.mochymusic.social

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.SystemClock
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import androidx.core.os.CancellationSignal
import com.mochyy.mochymusic.p2p.nostr.NostrEvent
import com.mochyy.mochymusic.p2p.nostr.RelayPool
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume

/** What the screens show about my own "Aparecer cerca" switch. */
data class NearbyState(
    val on: Boolean = false,
    /** Seconds; 0 when off. The switch turns itself off 24 h after this. */
    val startedAt: Long = 0,
    /** My zone (6 characters), kept in memory only. */
    val zone: String? = null,
    val locating: Boolean = false,
    val searching: Boolean = false,
    /** True once the relays answered at least once since the switch was turned on. */
    val searched: Boolean = false,
    /** The last attempt could not read a location (location is off in the phone, or there is no reading). */
    val noLocation: Boolean = false,
) {
    val expiresAt: Long get() = if (startedAt == 0L) 0L else startedAt + NearbyCodec.LIFE_SECONDS
}

enum class TurnOnResult { OK, NO_ACCOUNT, PRIVATE_ACCOUNT, NO_PERMISSION, NO_LOCATION }

/** One place to read the approximate location of the phone. Needs only ACCESS_COARSE_LOCATION. */
internal object NearbyLocation {
    private const val FRESH_SECONDS = 10 * 60L
    private const val STALE_SECONDS = 2 * 60 * 60L
    private const val READ_TIMEOUT_MS = 15_000L

    fun hasPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    private fun ageSeconds(location: Location): Long =
        (SystemClock.elapsedRealtimeNanos() - location.elapsedRealtimeNanos) / 1_000_000_000L

    /** The zone (6 characters) of the phone now: the last known place if it is recent, otherwise one new reading. Null when there is none. */
    suspend fun currentZone(context: Context): String? {
        if (!hasPermission(context)) return null
        val manager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
        val known = listOf(LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER)
            .mapNotNull { provider -> runCatching { manager.getLastKnownLocation(provider) }.getOrNull() }
            .filter { Geohash.isPlace(it.latitude, it.longitude) }
            .minByOrNull { ageSeconds(it) }
        val chosen = if (known != null && ageSeconds(known) <= FRESH_SECONDS) {
            known
        } else {
            readOnce(context, manager) ?: known?.takeIf { ageSeconds(it) <= STALE_SECONDS }
        }
        return chosen?.takeIf { Geohash.isPlace(it.latitude, it.longitude) }
            ?.let { Geohash.encode(it.latitude, it.longitude, NearbyCodec.ZONE) }
    }

    private suspend fun readOnce(context: Context, manager: LocationManager): Location? {
        val provider = LocationManager.NETWORK_PROVIDER
        if (!runCatching { manager.isProviderEnabled(provider) }.getOrDefault(false)) return null
        return withTimeoutOrNull(READ_TIMEOUT_MS) {
            suspendCancellableCoroutine<Location?> { cont ->
                val signal = CancellationSignal()
                cont.invokeOnCancellation { signal.cancel() }
                val started = runCatching {
                    LocationManagerCompat.getCurrentLocation(manager, provider, signal, ContextCompat.getMainExecutor(context)) { location ->
                        if (cont.isActive) cont.resume(location)
                    }
                }
                if (started.isFailure && cont.isActive) cont.resume(null)
            }
        }
    }
}

@Singleton
class NearbyManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val identity: SocialIdentity,
    private val repository: SocialRepository,
    private val feed: SocialFeed,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val prefs = context.getSharedPreferences("dezzy_nearby", Context.MODE_PRIVATE)
    private val switchLock = Mutex()
    private val refreshLock = Mutex()
    private var expiryJob: Job? = null

    private val _state = MutableStateFlow(NearbyState())
    val state: StateFlow<NearbyState> = _state.asStateFlow()

    /** Raw events from the relays: kept raw so a newer "cleared" event can remove an older presence. Memory only. */
    private val events = MutableStateFlow<List<NostrEvent>>(emptyList())

    private fun <T> kotlinx.coroutines.flow.Flow<T>.share(initial: T): StateFlow<T> = stateIn(scope, SharingStarted.Eagerly, initial)

    /** Valid, not expired, not me, nobody muted, blocked or reported. */
    private val visible: StateFlow<List<NearbyPresence>> = combine(events, repository.me, repository.hidden) { list, me, hidden ->
        NearbyRules.visible(list, me, hidden, NostrEvent.now())
    }.share(emptyList())

    private val zone: kotlinx.coroutines.flow.Flow<String?> = _state.map { it.zone }.distinctUntilChanged()

    /** The people in my nine zones, the closest first. */
    val people: StateFlow<List<NearbyPerson>> = combine(visible, zone) { v, z -> if (z == null) emptyList() else NearbyRules.people(v, z) }.share(emptyList())

    /** What plays in my area (4 characters), by number of people. */
    val ranking: StateFlow<List<SongRank>> = combine(visible, zone) { v, z -> if (z == null) emptyList() else NearbyRules.topSongs(v, z) }.share(emptyList())

    /** The nine zones of the map. */
    val zones: StateFlow<List<MapZone>> = combine(visible, zone) { v, z -> if (z == null) emptyList() else NearbyRules.zones(v, z) }.share(emptyList())

    fun hasPermission(): Boolean = NearbyLocation.hasPermission(context)

    // ───────────────────────────── The switch ─────────────────────────────

    /** Turns "Aparecer cerca" on: needs an account, a public account, the permission and one location reading. */
    suspend fun turnOn(): TurnOnResult = withContext(Dispatchers.IO) {
        switchLock.withLock {
            val k = identity.keys.value ?: return@withLock TurnOnResult.NO_ACCOUNT
            repository.awaitReady()
            if (repository.privacy.value.isPrivate) return@withLock TurnOnResult.PRIVATE_ACCOUNT
            if (!NearbyLocation.hasPermission(context)) return@withLock TurnOnResult.NO_PERMISSION
            _state.value = NearbyState(locating = true)
            val place = NearbyLocation.currentZone(context)
            if (place == null) {
                _state.value = NearbyState(noLocation = true)
                return@withLock TurnOnResult.NO_LOCATION
            }
            val now = NostrEvent.now()
            prefs.edit().putLong(KEY_STARTED, now).putString(KEY_OWNER, k.publicKey).apply()
            events.value = emptyList()
            _state.value = NearbyState(on = true, startedAt = now, zone = place)
            scheduleExpiry(now + NearbyCodec.LIFE_SECONDS)
            scope.launch { refresh() }
            TurnOnResult.OK
        }
    }

    /** Turns it off now: the switch goes off at once, then the presence is replaced by an empty event and deleted on the relays. */
    fun turnOff() {
        val k = identity.keys.value
        expiryJob?.cancel()
        prefs.edit().remove(KEY_STARTED).remove(KEY_OWNER).apply()
        _state.value = NearbyState()
        events.value = emptyList()
        if (k != null) {
            scope.launch {
                // the empty event first (it replaces the presence), then the deletion request
                runCatching { RelayPool.publish(NearbyCodec.buildCleared(k)) }
                runCatching { RelayPool.publish(NearbyCodec.buildDeletion(k)) }
            }
        }
    }

    private fun scheduleExpiry(at: Long) {
        expiryJob?.cancel()
        expiryJob = scope.launch {
            delay(((at - NostrEvent.now()) * 1000L).coerceAtLeast(0L))
            turnOff()
        }
    }

    // ───────────────────────────── Looking around ─────────────────────────────

    /** Reads the location once, then asks the relays who is in my nine zones. Does nothing while the switch is off. */
    suspend fun refresh() = withContext(Dispatchers.IO) {
        val before = _state.value
        if (!before.on) return@withContext
        if (NostrEvent.now() >= before.expiresAt) {
            turnOff()
            return@withContext
        }
        if (!refreshLock.tryLock()) return@withContext
        try {
            _state.update { it.copy(searching = true, locating = true, noLocation = false) }
            val place = NearbyLocation.currentZone(context) ?: before.zone
            if (place == null) {
                _state.update { it.copy(searching = false, locating = false, noLocation = true) }
                return@withContext
            }
            _state.update { if (it.on) it.copy(zone = place, locating = false) else it }
            val found = runCatching {
                RelayPool.query(listOf(NearbyCodec.filter(NearbyRules.cells(place) + place.take(NearbyCodec.AREA))), timeoutMs = 9000)
            }.getOrNull()
            if (found != null && _state.value.on) {
                events.value = found
                runCatching {
                    repository.loadProfiles(visible.value.map { it.pubkey }.distinct().filter { repository.cachedProfile(it) == null }.take(100))
                }
            }
            _state.update { if (it.on) it.copy(searching = false, searched = it.searched || found != null) else it }
        } finally {
            _state.update { it.copy(searching = false, locating = false) }
            refreshLock.unlock()
        }
    }

    // ───────────────────────────── Publishing ─────────────────────────────

    private data class Target(val startedAt: Long, val zone: String?, val song: ChatSong?, val key: String?)

    @Volatile private var lastPublishAt = 0L

    private suspend fun publish(target: Target) {
        val k = identity.keys.value ?: return
        val place = target.zone ?: return
        if (target.startedAt == 0L || k.publicKey != target.key) return
        lastPublishAt = System.currentTimeMillis()
        runCatching { RelayPool.publish(NearbyCodec.build(k, place, target.song, target.startedAt)) }
    }

    init {
        // load the switch saved by an earlier run: still inside its 24 h = on again, past them = off (and cleared on the relays)
        scope.launch {
            identity.awaitLoaded()
            val k = identity.keys.value
            val started = prefs.getLong(KEY_STARTED, 0L)
            if (started == 0L) return@launch
            if (k == null || prefs.getString(KEY_OWNER, null) != k.publicKey) {
                prefs.edit().remove(KEY_STARTED).remove(KEY_OWNER).apply()
                return@launch
            }
            if (NostrEvent.now() >= started + NearbyCodec.LIFE_SECONDS) {
                turnOff()
                return@launch
            }
            _state.value = NearbyState(on = true, startedAt = started)
            scheduleExpiry(started + NearbyCodec.LIFE_SECONDS)
            refresh()
        }
        // a private account cannot appear nearby (it is public on Nostr): if it turns private, the switch goes off
        scope.launch {
            repository.privacy.map { it.isPrivate }.distinctUntilChanged().collect { private ->
                if (private && _state.value.on) turnOff()
            }
        }
        // the key was taken away (signed out): nothing stays on in memory
        scope.launch {
            identity.keys.map { it?.publicKey }.distinctUntilChanged().collect { key ->
                if (key == null && _state.value.on) {
                    expiryJob?.cancel()
                    prefs.edit().remove(KEY_STARTED).remove(KEY_OWNER).apply()
                    _state.value = NearbyState()
                    events.value = emptyList()
                }
            }
        }
        // one event when the switch, my zone or my song changes, and never more than one a minute
        scope.launch {
            val song = combine(repository.privacy.map { it.listeningOn }.distinctUntilChanged(), feed.nowPlaying) { on, s -> if (on) s else null }
            combine(_state.map { it.startedAt }.distinctUntilChanged(), zone, song, identity.keys.map { it?.publicKey }) { started, z, s, key ->
                Target(started, z, s, key)
            }.distinctUntilChanged().collectLatest { target ->
                if (target.startedAt == 0L || target.zone == null) return@collectLatest
                val wait = lastPublishAt + MIN_GAP_MS - System.currentTimeMillis()
                if (wait > 0) delay(wait)
                if (_state.value.on) publish(target)
            }
        }
    }

    private companion object {
        const val KEY_STARTED = "started_at"
        const val KEY_OWNER = "owner"
        const val MIN_GAP_MS = 60_000L
    }
}
