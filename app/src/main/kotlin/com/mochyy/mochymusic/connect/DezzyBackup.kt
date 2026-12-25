/*
 * Dezzy Project Original (2026).
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.mochyy.mochymusic.connect

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import com.mochyy.mochymusic.constants.AppFaceKey
import com.mochyy.mochymusic.constants.DarkModeKey
import com.mochyy.mochymusic.constants.DjLanguageKey
import com.mochyy.mochymusic.constants.DjNameKey
import com.mochyy.mochymusic.constants.DjStyleKey
import com.mochyy.mochymusic.constants.DjTalkKey
import com.mochyy.mochymusic.constants.DjTasteKey
import com.mochyy.mochymusic.constants.DynamicThemeKey
import com.mochyy.mochymusic.constants.PureBlackKey
import com.mochyy.mochymusic.constants.SelectedThemeColorKey
import com.mochyy.mochymusic.db.MusicDatabase
import com.mochyy.mochymusic.db.entities.Song
import com.mochyy.mochymusic.di.ListensEntryPoint
import com.mochyy.mochymusic.utils.dataStore
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import timber.log.Timber
import java.io.File
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.concurrent.ConcurrentHashMap

/**
 * Copia de todo el celular en la computadora de la misma persona: listas, canciones, álbumes,
 * artistas, historial, radios, podcasts, audiolibros, tiempo, gustos del DJ y apariencia. Va por
 * la conexión cifrada de Connect, en trozos numerados con confirmación. Sólo corre si la persona
 * lo aceptó (interruptor al vincular) y sólo hacia computadoras (`kind == "pc"`).
 *
 * La primera vez manda todo; después sólo lo que cambió. Si se corta, se reanuda donde iba. Los
 * campos que salen están en la lista cerrada de [DezzyBackupProtocol.ALLOWED].
 */
object DezzyBackup {
    private const val PREFS = "dezzy_backup"
    private const val HISTORY_PER_CHUNK = 250
    private const val PLAYLIST_PART = 200
    private const val ACK_TIMEOUT_MS = 10_000L
    private const val TRIES = 3
    private const val EVERY_MS = 5 * 60_000L

    /** Lo que ve la persona en Dispositivos. */
    data class Status(
        val enabled: Boolean = false,
        val lastAt: Long = 0L,
        val playlists: Int = 0,
        val songs: Int = 0,
        val running: Boolean = false,
        /** Trozos mandados y total de la copia en curso. */
        val sent: Int = 0,
        val total: Int = 0,
        val failed: Boolean = false,
    )

    private val _status = MutableStateFlow(Status())
    val status: StateFlow<Status> = _status.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val mutex = Mutex()
    private val acks = ConcurrentHashMap<String, CompletableDeferred<DezzyBackupProtocol.Ack>>()
    private val peers = HashMap<String, PeerState>()
    private lateinit var appContext: Context
    private var started = false

    private class Pending(
        val id: String,
        val mode: String,
        val chunks: List<DezzyBackupProtocol.Chunk>,
        val histIds: List<Long>,
        val counts: Map<String, Int>,
        val baseline: Map<String, Map<String, Int>>,
        val acked: MutableSet<Int> = HashSet(),
    ) {
        val total: Int get() = chunks.size + (histIds.size + HISTORY_PER_CHUNK - 1) / HISTORY_PER_CHUNK
    }

    private class PeerState {
        var baseline: Map<String, Map<String, Int>>? = null
        var pending: Pending? = null
    }

    fun init(context: Context) {
        if (started) return
        started = true
        appContext = context.applicationContext
        val p = prefs()
        _status.value = Status(
            enabled = p.getBoolean("enabled", false),
            lastAt = p.getLong("lastAt", 0L),
            playlists = p.getInt("playlists", 0),
            songs = p.getInt("songs", 0),
        )
        scope.launch {
            while (isActive) {
                delay(EVERY_MS)
                if (_status.value.enabled) syncAll()
            }
        }
    }

    private fun prefs() = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun isEnabled(): Boolean = started && _status.value.enabled

    /** El interruptor «Copia de todo mi celular». Apagarlo no borra lo que ya está en la computadora. */
    fun setEnabled(context: Context, on: Boolean) {
        if (!started) init(context)
        prefs().edit().putBoolean("enabled", on).apply()
        _status.value = _status.value.copy(enabled = on)
        if (on) syncAll()
    }

    /** «Copiar ahora». */
    fun syncAll() {
        if (!started || !_status.value.enabled) return
        DezzyConnect.peers.value.filter { it.kind == "pc" }.forEach { share(it.id) }
    }

    /** Una computadora se conectó. */
    fun onPeer(id: String) {
        if (isEnabled()) share(id)
    }

    fun share(peerId: String) {
        scope.launch {
            runCatching { sendTo(peerId) }
                .onFailure {
                    Timber.tag("DezzyBackup").w(it, "Phone copy failed")
                    _status.value = _status.value.copy(running = false, failed = true)
                }
        }
    }

    /** Llega una respuesta de la computadora (`backup.ack`). */
    fun onMessage(from: String, message: JsonObject) {
        val ack = DezzyBackupProtocol.parseAck(message) ?: return
        acks["$from|${ack.id}|${ack.seq}"]?.complete(ack)
    }

    private fun connected(peer: String) = DezzyConnect.peers.value.any { it.id == peer && it.kind == "pc" }

    private suspend fun sendTo(peerId: String) = mutex.withLock {
        if (!_status.value.enabled || !connected(peerId)) return@withLock
        val state = peers.getOrPut(peerId) { PeerState().also { it.baseline = loadBaseline(peerId) } }

        // 1) Saludo: la computadora contesta con lo último que tiene del historial.
        val helloWait = scopeAck(peerId, "hello", 0)
        DezzyConnect.send(buildJsonObject { put("t", "sync"); put("part", DezzyBackupProtocol.PART); put("op", "hello") }, to = peerId)
        val hello = helloWait.await() ?: return@withLock // computadora sin esta función: se ignora
        if (!hello.has) {
            // La computadora no tiene la copia (la borraron o es otra): se manda completa.
            state.baseline = null
            state.pending = null
            saveBaseline(peerId, null)
        }
        // 2) Plan: lo que sigue pendiente de antes o lo nuevo.
        val pending = state.pending ?: withContext(Dispatchers.IO) { plan(state, hello.hist) } ?: run {
            markDone(null)
            return@withLock
        }
        state.pending = pending
        _status.value = _status.value.copy(running = true, failed = false, sent = pending.acked.size, total = pending.total)

        // 3) Principio: la computadora dice qué trozos ya tiene (reanudación).
        val beginWait = scopeAck(peerId, pending.id, 0)
        DezzyConnect.send(
            DezzyBackupProtocol.buildBegin(pending.id, System.currentTimeMillis(), pending.mode, pending.total, pending.counts),
            to = peerId,
        )
        val begin = beginWait.await()
        if (begin == null || !begin.ok) {
            _status.value = _status.value.copy(running = false, failed = true)
            return@withLock
        }
        pending.acked += begin.have
        // 4) Trozos que faltan, uno por uno con confirmación.
        for (seq in DezzyBackupProtocol.missing(pending.total, pending.acked)) {
            var done = false
            repeat(TRIES) {
                if (done || !connected(peerId)) return@repeat
                val wait = scopeAck(peerId, pending.id, seq)
                DezzyConnect.send(withContext(Dispatchers.IO) { chunkMessage(pending, seq) }, to = peerId)
                val ack = wait.await()
                if (ack != null && ack.ok) done = true
            }
            if (!done) {
                // Se queda guardado: al reconectar sigue desde aquí.
                _status.value = _status.value.copy(running = false, failed = true)
                return@withLock
            }
            pending.acked += seq
            _status.value = _status.value.copy(sent = pending.acked.size)
        }
        state.baseline = pending.baseline
        state.pending = null
        saveBaseline(peerId, pending.baseline)
        markDone(pending)
    }

    /* Huella de lo que la computadora ya confirmó, en disco: tras reiniciar la app sólo se manda lo que cambió. */

    private fun baselineFile(peer: String) =
        File(appContext.filesDir, "dezzy_backup_base_" + peer.filter { it.isLetterOrDigit() || it == '-' || it == '_' }.take(60) + ".json")

    private fun saveBaseline(peer: String, base: Map<String, Map<String, Int>>?) {
        val f = baselineFile(peer)
        runCatching {
            if (base == null) {
                f.delete()
                return
            }
            val obj = buildJsonObject {
                for ((kind, items) in base) put(kind, buildJsonObject { for ((id, h) in items) put(id, h) })
            }
            val tmp = File(f.parentFile, f.name + ".tmp")
            tmp.writeText(obj.toString())
            if (!tmp.renameTo(f)) {
                f.delete()
                tmp.renameTo(f)
            }
        }.onFailure { Timber.tag("DezzyBackup").w(it, "Could not save the copy fingerprint") }
    }

    private fun loadBaseline(peer: String): Map<String, Map<String, Int>>? = runCatching {
        val f = baselineFile(peer)
        if (!f.exists()) return@runCatching null
        (json.parseToJsonElement(f.readText()) as JsonObject).mapValues { (_, items) ->
            (items as JsonObject).mapValues { (_, h) -> (h as JsonPrimitive).content.toInt() }
        }
    }.getOrNull()

    /** Registra la espera antes de mandar, para no perder una respuesta rápida. */
    private fun scopeAck(peer: String, id: String, seq: Int): Waiter {
        val key = "$peer|$id|$seq"
        val waiter = CompletableDeferred<DezzyBackupProtocol.Ack>()
        acks[key] = waiter
        return Waiter(key, waiter)
    }

    private class Waiter(val key: String, val deferred: CompletableDeferred<DezzyBackupProtocol.Ack>)

    private suspend fun Waiter.await(): DezzyBackupProtocol.Ack? = try {
        withTimeoutOrNull(ACK_TIMEOUT_MS) { deferred.await() }
    } finally {
        acks.remove(key)
    }

    private fun markDone(pending: Pending?) {
        val now = System.currentTimeMillis()
        val old = _status.value
        val playlists = pending?.counts?.get("playlists") ?: old.playlists
        val songs = pending?.counts?.get("songs") ?: old.songs
        prefs().edit().putLong("lastAt", now).putInt("playlists", playlists).putInt("songs", songs).apply()
        _status.value = old.copy(lastAt = now, playlists = playlists, songs = songs, running = false, failed = false, sent = 0, total = 0)
    }

    private suspend fun chunkMessage(p: Pending, seq: Int): JsonObject {
        if (seq <= p.chunks.size) return DezzyBackupProtocol.buildChunk(p.id, seq, p.total, p.chunks[seq - 1])
        val k = seq - p.chunks.size - 1
        val ids = p.histIds.subList(k * HISTORY_PER_CHUNK, minOf(p.histIds.size, (k + 1) * HISTORY_PER_CHUNK))
        val rows = database().eventsBetween(ids.first(), ids.last())
        val wanted = ids.toHashSet()
        val items = ArrayList<JsonObject>()
        val refs = LinkedHashMap<String, JsonObject>()
        for (row in rows) {
            if (row.event.id !in wanted || row.song.song.isLocal || !DezzyProtocol.isValidVideoId(row.song.id)) continue
            items += buildJsonObject {
                put("id", row.event.id.toString())
                put("e", row.event.id)
                put("s", row.song.id)
                put("t", row.event.timestamp.millis())
                put("d", row.event.playTime / 1000)
            }
            if (row.song.id !in refs) refs[row.song.id] = songRef(row.song)
        }
        val chunk = DezzyBackupProtocol.Chunk("history", items.mapNotNull { DezzyBackupProtocol.sanitize("history", it) })
        return DezzyBackupProtocol.buildChunk(p.id, seq, p.total, chunk, refs.values.mapNotNull { DezzyBackupProtocol.sanitizeRef(it) })
    }

    /* ── Qué se junta ── */

    private fun database(): MusicDatabase =
        EntryPointAccessors.fromApplication(appContext, ListensEntryPoint::class.java).musicDatabase()

    private fun LocalDateTime.millis(): Long = atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    private fun songRef(song: Song): JsonObject = buildJsonObject {
        put("id", song.id)
        put("title", song.song.title)
        put("artists", song.artists.joinToString { it.name })
        song.song.thumbnailUrl?.let { put("thumb", it) }
        if (song.song.duration > 0) put("dur", song.song.duration)
    }

    private fun songItem(song: Song): JsonObject = buildJsonObject {
        put("id", song.id)
        put("title", song.song.title)
        put("artists", song.artists.joinToString { it.name })
        song.song.albumName?.let { put("album", it) }
        song.song.thumbnailUrl?.let { put("thumb", it) }
        if (song.song.duration > 0) put("dur", song.song.duration)
        put("liked", song.song.liked)
        (song.song.inLibrary ?: song.song.likedDate)?.let { put("at", it.millis()) }
    }

    private fun usable(song: Song) = !song.song.isLocal && DezzyProtocol.isValidVideoId(song.id) && song.song.title.isNotBlank()

    private suspend fun collect(db: MusicDatabase): Map<String, Map<String, JsonObject>> {
        val out = LinkedHashMap<String, Map<String, JsonObject>>()
        fun JsonObject.idOf() = (this["id"] as? JsonPrimitive)?.contentOrNull.orEmpty()

        val playlists = db.playlistsByCreateDateAsc().first()
        out["playlists"] = playlists.map { pl ->
            buildJsonObject {
                put("id", pl.playlist.id)
                put("name", pl.playlist.name)
                pl.thumbnails.firstOrNull()?.let { put("thumb", it) }
                pl.playlist.description?.takeIf { it.isNotBlank() }?.let { put("desc", it) }
                put("n", pl.songCount)
                pl.playlist.createdAt?.let { put("created", it.millis()) }
                pl.playlist.lastUpdateTime?.let { put("updated", it.millis()) }
            }
        }.associateBy { it.idOf() }

        val parts = LinkedHashMap<String, JsonObject>()
        for (pl in playlists) {
            val songs = db.playlistSongs(pl.playlist.id).first().map { it.song }.filter(::usable)
            songs.chunked(PLAYLIST_PART).forEachIndexed { index, part ->
                val id = "${pl.playlist.id}#$index"
                parts[id] = buildJsonObject {
                    put("id", id)
                    put("pid", pl.playlist.id)
                    put("part", index)
                    put("songs", JsonArray(part.map(::songRef)))
                }
            }
        }
        out["playlist_songs"] = parts

        val saved = LinkedHashMap<String, Song>()
        (db.songsByCreateDateAsc().first() + db.likedSongsByCreateDateAsc().first()).filter(::usable).forEach { saved.putIfAbsent(it.id, it) }
        out["songs"] = saved.mapValues { songItem(it.value) }

        val albums = LinkedHashMap<String, JsonObject>()
        (db.albumsLikedByCreateDateAsc().first() + db.albumsByCreateDateAsc().first()).filter { !it.album.isLocal }.forEach { a ->
            albums.putIfAbsent(
                a.id,
                buildJsonObject {
                    put("id", a.id)
                    put("title", a.album.title)
                    put("artists", a.artists.joinToString { it.name })
                    a.album.year?.let { put("year", it) }
                    a.album.thumbnailUrl?.let { put("thumb", it) }
                    put("n", a.album.songCount)
                    (a.album.bookmarkedAt ?: a.album.inLibrary)?.let { put("at", it.millis()) }
                },
            )
        }
        out["albums"] = albums

        out["artists"] = db.artistsBookmarkedByCreateDateAsc().first().filter { !it.artist.isLocal }.associate { a ->
            a.id to buildJsonObject {
                put("id", a.id)
                put("name", a.artist.name)
                a.artist.thumbnailUrl?.let { put("thumb", it) }
                a.artist.bookmarkedAt?.let { put("at", it.millis()) }
            }
        }

        out["radio"] = readRadio()
        out["podcasts"] = readPodcasts()
        out["audiobooks"] = readAudiobooks()
        out["stats"] = mapOf(
            "stats" to buildJsonObject {
                put("id", "stats")
                put("secs", db.eventsTotalPlayTime() / 1000)
                put("plays", db.eventCount().first())
                put("songs", db.eventsDistinctSongs())
            },
        )
        val prefs = appContext.dataStore.data.first()
        out["dj"] = mapOf("dj" to djItem(prefs))
        out["appearance"] = mapOf("appearance" to appearanceItem(prefs))
        return out
    }

    private fun djItem(p: Preferences): JsonObject = buildJsonObject {
        put("id", "dj")
        // Sólo gustos y estilo. Nunca las claves del DJ (Gemini, voz) ni nada parecido.
        p[DjNameKey]?.let { put("name", it) }
        p[DjStyleKey]?.let { put("style", it) }
        p[DjTalkKey]?.let { put("talk", it) }
        p[DjTasteKey]?.let { put("taste", it) }
        p[DjLanguageKey]?.let { put("language", it) }
    }

    private fun appearanceItem(p: Preferences): JsonObject = buildJsonObject {
        put("id", "appearance")
        p[DarkModeKey]?.let { put("dark", it) }
        p[PureBlackKey]?.let { put("pureBlack", it) }
        p[DynamicThemeKey]?.let { put("dynamic", it) }
        p[SelectedThemeColorKey]?.let { put("color", it) }
        p[AppFaceKey]?.let { put("face", it) }
    }

    private val json = Json { ignoreUnknownKeys = true }

    private fun readFile(path: String): kotlinx.serialization.json.JsonElement? {
        val file = File(appContext.filesDir, path)
        if (!file.exists()) return null
        return runCatching { json.parseToJsonElement(file.readText()) }.getOrNull()
    }

    private fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content?.takeIf { it.isNotBlank() }

    private fun JsonObject.num(key: String): Double? = (this[key] as? JsonPrimitive)?.takeIf { !it.isString }?.content?.toDoubleOrNull()

    private fun readRadio(): Map<String, JsonObject> {
        val favorites = (readFile("radio/library.json") as? JsonObject)?.get("favorites") as? JsonArray ?: return emptyMap()
        return favorites.mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            val id = o.text("stationuuid") ?: return@mapNotNull null
            val name = o.text("name") ?: return@mapNotNull null
            id to buildJsonObject {
                put("id", id)
                put("name", name)
                o.text("favicon")?.let { put("thumb", it) }
                o.text("country")?.let { put("country", it) }
                o.text("tags")?.let { put("tags", it) }
                o.text("url_resolved")?.let { put("stream", it) }
            }
        }.toMap()
    }

    private fun readPodcasts(): Map<String, JsonObject> {
        val root = readFile("podcasts/library.json") as? JsonObject ?: return emptyMap()
        val follows = (root["follows"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }?.toSet().orEmpty()
        val shows = root["shows"] as? JsonObject ?: return emptyMap()
        val out = LinkedHashMap<String, JsonObject>()
        for (showId in if (follows.isNotEmpty()) follows else shows.keys) {
            val show = shows[showId] as? JsonObject ?: continue
            val id = "show:$showId"
            out[id] = buildJsonObject {
                put("id", id)
                show.text("feed")?.let { put("feed", it) }
                show.text("title")?.let { put("title", it) }
                show.text("author")?.let { put("author", it) }
                show.text("image")?.let { put("thumb", it) }
            }
        }
        // Avance de cada episodio empezado (id del episodio, segundo en que va y cuánto dura).
        (root["progress"] as? JsonObject)?.forEach { (episode, value) ->
            val o = value as? JsonObject ?: return@forEach
            val id = "ep:$episode"
            out[id] = buildJsonObject {
                put("id", id)
                o.num("positionMs")?.let { put("pos", (it / 1000).toLong()) }
                o.num("durationMs")?.let { put("dur", (it / 1000).toLong()) }
                o.num("playedAt")?.let { put("at", it.toLong()) }
                (o["finished"] as? JsonPrimitive)?.let { put("fin", it.content == "true") }
            }
        }
        return out
    }

    private fun readAudiobooks(): Map<String, JsonObject> {
        val books = readFile("audiobooks/library.json") as? JsonArray ?: return emptyMap()
        val progress = readFile("audiobooks/progress.json") as? JsonObject
        return books.mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            val id = o.text("id") ?: return@mapNotNull null
            val title = o.text("title") ?: return@mapNotNull null
            val prog = progress?.get(id) as? JsonObject
            id to buildJsonObject {
                put("id", id)
                put("title", title)
                o.text("author")?.let { put("author", it) }
                o.text("narrator")?.let { put("narrator", it) }
                o.text("coverUrl")?.let { put("thumb", it) }
                o.num("totalDurationMs")?.let { put("total", (it / 1000).toLong()) }
                prog?.num("chapterIndex")?.let { put("chapter", it.toInt()) }
                prog?.num("positionMs")?.let { put("pos", (it / 1000).toLong()) }
                prog?.num("speed")?.let { put("speed", it) }
                (prog?.get("finished") as? JsonPrimitive)?.let { put("fin", it.content == "true") }
                prog?.num("updatedAtMs")?.let { put("at", it.toLong()) }
            }
        }.toMap()
    }

    /* ── Plan ── */

    private suspend fun plan(state: PeerState, histMax: Long): Pending? {
        val db = database()
        val all = collect(db)
        val hashes = all.mapValues { (_, items) -> items.mapValues { it.value.toString().hashCode() } }
        val before = state.baseline
        val mode = if (before == null) "full" else "delta"
        val chunks = ArrayList<DezzyBackupProtocol.Chunk>()
        for (kind in DezzyBackupProtocol.KINDS) {
            val items = all[kind] ?: continue
            val old = before?.get(kind)
            val changed = if (old == null) items.values.toList() else items.filter { (id, _) -> old[id] != hashes[kind]?.get(id) }.values.toList()
            val gone = if (old == null) emptyList() else old.keys.filter { it !in items }
            // «Todo» sobrescribe el tipo entero aunque esté vacío: manda un trozo vacío.
            val planned = DezzyBackupProtocol.planChunks(kind, changed, gone)
            if (planned.isEmpty() && before == null) chunks += DezzyBackupProtocol.Chunk(kind, emptyList())
            chunks += planned
        }
        val histIds = db.eventIdsAfter(histMax)
        if (before != null && chunks.isEmpty() && histIds.isEmpty()) return null
        val counts = mapOf(
            "playlists" to (all["playlists"]?.size ?: 0),
            "songs" to (all["songs"]?.size ?: 0),
            "albums" to (all["albums"]?.size ?: 0),
            "artists" to (all["artists"]?.size ?: 0),
            "history" to histIds.size,
        )
        return Pending(
            id = System.currentTimeMillis().toString(36),
            mode = mode,
            chunks = chunks,
            histIds = histIds,
            counts = counts,
            baseline = hashes,
        )
    }

    /** Para Dispositivos: hay una computadora conectada que recibiría la copia. */
    fun hasComputer(): Boolean = DezzyConnect.peers.value.any { it.kind == "pc" }
}
