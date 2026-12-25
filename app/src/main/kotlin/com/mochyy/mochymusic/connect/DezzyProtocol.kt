/*
 * Dezzy Project Original (2026).
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.mochyy.mochymusic.connect

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/**
 * Shared wire rules for `dezzy-link-v1` and `dezzy-connect-v1` (see `design/protocolo/PROTOCOLO-DEZZY.md`).
 * Pure Kotlin so JVM unit tests can verify the exact same JSON vectors as Rust.
 */
object DezzyProtocol {
    const val APP_ANDROID = "android"
    const val MAX_QR_PLAINTEXT_BYTES = 48 * 1024
    const val MAX_COOKIE_BYTES = 32 * 1024
    const val MAX_REPOS = 50
    const val MAX_REPO_URL_CHARS = 2048
    const val MAX_LIBRARY_ITEMS = 500
    const val MAX_RESUME_ITEMS = 30
    const val MAX_FRAME_BYTES = 512 * 1024
    const val MAX_RESPONSE_BYTES = MAX_FRAME_BYTES - 1024
    const val STREAM_TIMEOUT_MS = 20_000L

    val PHONE_CAPS = listOf("music", "video", "stream", "podcast", "audiobook", "radio", "resolver")
    val KNOWN_ITEM_KINDS = setOf("song", "video", "film", "episode", "podcast", "audiobook", "radio", "local")
    private val LEGACY_FORWARDED = setOf("take", "state", "cmd", "join", "handoff", "stop", "drift", "offset", "ctrl")
    private val EXT_FORWARDED = setOf(
        "resume",
        "sync",
        "stream.exts",
        "stream.exts.res",
        "stream.home",
        "stream.home.res",
        "stream.search",
        "stream.search.res",
        "stream.load",
        "stream.load.res",
        "stream.links",
        "stream.links.res",
        // the computer tells how a file sent to it is going (`media:1`); only that one comes back
        "media.state",
    )
    private val VIDEO_ID_RE = Regex("^[A-Za-z0-9_-]{11}$")
    private val SAPISID_RE = Regex("""(^|;\s*)(SAPISID|__Secure-3PAPISID)=""")
    private val HEX64_RE = Regex("^[0-9a-f]{64}$")

    fun isForwardedConnectType(t: String?): Boolean =
        t != null && (t in LEGACY_FORWARDED || t in EXT_FORWARDED)

    fun isValidYoutubeCookie(cookie: String?): Boolean {
        if (cookie.isNullOrEmpty()) return false
        if (cookie.toByteArray(Charsets.UTF_8).size > MAX_COOKIE_BYTES) return false
        if ('\r' in cookie || '\n' in cookie) return false
        return SAPISID_RE.containsMatchIn(cookie)
    }

    fun isValidHttpsUrl(raw: String?, maxChars: Int = MAX_REPO_URL_CHARS): Boolean {
        if (raw.isNullOrBlank()) return false
        val trimmed = raw.trim()
        return trimmed.length <= maxChars && trimmed.startsWith("https://", ignoreCase = true) &&
            trimmed.none { it <= ' ' }
    }

    fun filterHttpsRepos(urls: List<String>): List<String> =
        urls.asSequence()
            .map { it.trim() }
            .filter { isValidHttpsUrl(it, MAX_REPO_URL_CHARS) }
            .distinct()
            .take(MAX_REPOS)
            .toList()

    fun isValidConnectKey(key: String?): Boolean =
        key != null && HEX64_RE.matches(key.lowercase())

    data class LinkOffer(
        val mac: String,
        val kind: String?,
        val name: String?,
        val app: String?,
        val caps: List<String>,
    ) {
        val allowAccountTransfer: Boolean get() = kind == "desktop"
    }

    data class LinkYoutube(val cookie: String, val name: String? = null, val handle: String? = null)

    data class LinkLibrary(
        val podcasts: List<String> = emptyList(),
        val audiobooks: List<String> = emptyList(),
        val radio: List<String> = emptyList(),
        val more: Boolean = false,
    ) {
        val totalCount: Int get() = podcasts.size + audiobooks.size + radio.size
    }

    data class SyncLibrary(
        val podcasts: List<String> = emptyList(),
        val audiobooks: List<String> = emptyList(),
        val radio: List<String> = emptyList(),
        val stream: List<String> = emptyList(),
    )

    data class ConnectItem(
        val kind: String,
        val id: String? = null,
        val ext: String? = null,
        val repo: String? = null,
        val url: String? = null,
        val season: Int? = null,
        val episode: Int? = null,
        val feed: String? = null,
        val guid: String? = null,
        val ia: String? = null,
        val file: String? = null,
        val uuid: String? = null,
        val name: String? = null,
        val title: String = "",
        val poster: String? = null,
        val sub: String? = null,
        val art: String? = null,
        val pos: Double? = null,
        val dur: Double? = null,
        val at: Long = 0L,
        val device: String? = null,
    ) {
        fun key(): String = when (kind) {
            "song", "video" -> "$kind:${id.orEmpty()}"
            "film", "episode" -> "$kind:${ext.orEmpty()}:${url.orEmpty()}:${season ?: 0}:${episode ?: 0}"
            "podcast" -> "podcast:${feed.orEmpty()}:${guid.orEmpty()}"
            "audiobook" -> "audiobook:${ia.orEmpty()}:${file.orEmpty()}"
            "radio" -> "radio:${uuid.orEmpty()}"
            "local" -> "local:${device.orEmpty()}:${name.orEmpty()}"
            else -> "$kind:${title}"
        }

        fun toJson(): JsonObject = buildJsonObject {
            put("kind", kind)
            id?.let { put("id", it) }
            ext?.let { put("ext", it) }
            repo?.let { put("repo", it) }
            url?.let { put("url", it) }
            season?.let { put("season", it) }
            episode?.let { put("episode", it) }
            feed?.let { put("feed", it) }
            guid?.let { put("guid", it) }
            ia?.let { put("ia", it) }
            file?.let { put("file", it) }
            uuid?.let { put("uuid", it) }
            name?.let { put("name", it) }
            if (title.isNotEmpty()) put("title", title)
            poster?.let { put("poster", it) }
            sub?.let { put("sub", it) }
            art?.let { put("art", it) }
            pos?.let { put("pos", it) }
            dur?.let { put("dur", it) }
            if (at > 0L) put("at", at)
            device?.let { put("device", it) }
        }
    }

    fun parseOffer(obj: JsonObject): LinkOffer? {
        if (obj.int("v") != 1 || obj.str("type") != "offer") return null
        val mac = obj.str("mac") ?: return null
        val kind = obj.str("kind")?.trim()?.take(32)?.ifBlank { null }
        val name = obj.str("name")?.trim()?.take(60)?.ifBlank { null }
        val app = obj.str("app")?.trim()?.take(60)?.ifBlank { null }
        val caps = (obj["caps"] as? JsonArray)?.mapNotNull { el ->
            (el as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull?.trim()?.take(32)?.ifBlank { null }
        }.orEmpty()
        return LinkOffer(mac = mac, kind = kind, name = name, app = app, caps = caps)
    }

    /**
     * Builds the `sessions` JSON payload for `dezzy-link-v1`.
     * Never emits `social` or `spotify` (decisión 2026-12-20).
     * Trims library lists to fit under [MAX_QR_PLAINTEXT_BYTES] (48 KiB) and sets `more: true` if trimmed.
     */
    fun buildSessionsPayload(
        mac: String,
        device: String,
        connectKey: String,
        allowExtras: Boolean,
        youtube: LinkYoutube? = null,
        streamRepos: List<String>? = null,
        library: LinkLibrary? = null,
    ): JsonObject {
        val validYoutube = if (allowExtras && youtube != null && isValidYoutubeCookie(youtube.cookie)) youtube else null
        val validRepos = if (allowExtras && streamRepos != null) filterHttpsRepos(streamRepos) else emptyList()

        var podcasts = if (allowExtras && library != null) {
            library.podcasts.asSequence().map { it.trim() }.filter { isValidHttpsUrl(it) }.distinct().take(MAX_LIBRARY_ITEMS).toList()
        } else {
            emptyList()
        }
        var audiobooks = if (allowExtras && library != null) {
            library.audiobooks.asSequence().map { it.trim() }.filter { it.isNotEmpty() && it.length <= 160 }.distinct().take(MAX_LIBRARY_ITEMS).toList()
        } else {
            emptyList()
        }
        var radio = if (allowExtras && library != null) {
            library.radio.asSequence().map { it.trim() }.filter { it.isNotEmpty() && it.length <= 160 }.distinct().take(MAX_LIBRARY_ITEMS).toList()
        } else {
            emptyList()
        }
        var more = library?.more == true ||
            (library != null && (library.podcasts.size > MAX_LIBRARY_ITEMS || library.audiobooks.size > MAX_LIBRARY_ITEMS || library.radio.size > MAX_LIBRARY_ITEMS))

        fun assemble(p: List<String>, a: List<String>, r: List<String>, m: Boolean): JsonObject = buildJsonObject {
            put("v", 1)
            put("type", "sessions")
            put("mac", mac)
            put("device", device.trim().take(80))
            putJsonObject("connect") { put("key", connectKey.lowercase()) }
            if (validYoutube != null) {
                putJsonObject("youtube") {
                    put("cookie", validYoutube.cookie)
                    validYoutube.name?.trim()?.take(120)?.takeIf { it.isNotEmpty() }?.let { put("name", it) }
                    validYoutube.handle?.trim()?.take(120)?.takeIf { it.isNotEmpty() }?.let { put("handle", it) }
                }
            }
            if (validRepos.isNotEmpty()) {
                putJsonObject("stream") {
                    putJsonArray("repos") { validRepos.forEach { add(JsonPrimitive(it)) } }
                }
            }
            if (allowExtras && library != null && (p.isNotEmpty() || a.isNotEmpty() || r.isNotEmpty() || m)) {
                putJsonObject("library") {
                    putJsonArray("podcasts") { p.forEach { add(JsonPrimitive(it)) } }
                    putJsonArray("audiobooks") { a.forEach { add(JsonPrimitive(it)) } }
                    putJsonArray("radio") { r.forEach { add(JsonPrimitive(it)) } }
                    if (m) put("more", true)
                }
            }
        }

        var payload = assemble(podcasts, audiobooks, radio, more)
        // Shrink library lists cleanly until the NIP-44 plaintext fits within 48 KiB.
        while (payload.toString().toByteArray(Charsets.UTF_8).size > MAX_QR_PLAINTEXT_BYTES &&
            (podcasts.isNotEmpty() || audiobooks.isNotEmpty() || radio.isNotEmpty())
        ) {
            more = true
            when {
                podcasts.size >= audiobooks.size && podcasts.size >= radio.size -> podcasts = podcasts.dropLast((podcasts.size / 4).coerceAtLeast(1))
                audiobooks.size >= radio.size -> audiobooks = audiobooks.dropLast((audiobooks.size / 4).coerceAtLeast(1))
                else -> radio = radio.dropLast((radio.size / 4).coerceAtLeast(1))
            }
            payload = assemble(podcasts, audiobooks, radio, more)
        }
        return payload
    }

    fun parseAckGot(obj: JsonObject): List<String> =
        (obj["got"] as? JsonArray)?.mapNotNull { el ->
            (el as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull?.trim()?.take(32)?.ifBlank { null }
        }.orEmpty()

    /**
     * Parses a `dezzy-connect-v1` `item` (used in `state`, `handoff`, and `resume`).
     * Unknown `kind` values and invalid `http://` repos return `null` so callers ignore them silently.
     */
    fun parseConnectItem(raw: JsonElement?): ConnectItem? {
        val o = raw as? JsonObject ?: return null
        val kind = o.str("kind")?.trim()?.ifBlank { null } ?: "song"
        if (kind !in KNOWN_ITEM_KINDS) return null
        val title = o.str("title")?.trim()?.take(300).orEmpty()
        val sub = o.str("sub")?.trim()?.take(300)?.ifBlank { null }
        val art = o.str("art")?.trim()?.take(MAX_REPO_URL_CHARS)?.takeIf { isValidHttpsUrl(it) }
        val poster = o.str("poster")?.trim()?.take(MAX_REPO_URL_CHARS)?.takeIf { isValidHttpsUrl(it) }
        val pos = o.num("pos")?.takeIf { it >= 0.0 }
        val dur = o.num("dur")?.takeIf { it >= 0.0 }
        val at = o.long("at") ?: 0L
        val device = o.str("device")?.trim()?.take(80)?.ifBlank { null }

        return when (kind) {
            "song", "video" -> {
                val id = o.str("id")?.trim() ?: return null
                if (!VIDEO_ID_RE.matches(id)) return null
                ConnectItem(kind = kind, id = id, title = title, sub = sub, art = art, pos = pos, dur = dur, at = at, device = device)
            }
            "film", "episode" -> {
                val ext = o.str("ext")?.trim()?.take(100)?.takeIf { it.isNotEmpty() } ?: return null
                val repoRaw = o.str("repo")?.trim()
                val repo = if (repoRaw != null) {
                    if (!isValidHttpsUrl(repoRaw)) return null else repoRaw
                } else null
                val url = o.str("url")?.trim()?.take(MAX_REPO_URL_CHARS)?.takeIf { it.isNotEmpty() } ?: return null
                ConnectItem(
                    kind = kind,
                    ext = ext,
                    repo = repo,
                    url = url,
                    season = o.int("season"),
                    episode = o.int("episode"),
                    title = title,
                    poster = poster,
                    sub = sub,
                    art = art,
                    pos = pos,
                    dur = dur,
                    at = at,
                    device = device,
                )
            }
            "podcast" -> {
                val feed = o.str("feed")?.trim()?.takeIf { isValidHttpsUrl(it) } ?: return null
                val guid = o.str("guid")?.trim()?.take(300)?.takeIf { it.isNotEmpty() } ?: return null
                ConnectItem(kind = kind, feed = feed, guid = guid, title = title, sub = sub, art = art, pos = pos, dur = dur, at = at, device = device)
            }
            "audiobook" -> {
                val ia = o.str("ia")?.trim()?.take(160)?.takeIf { it.isNotEmpty() } ?: return null
                val file = o.str("file")?.trim()?.take(300)?.ifBlank { null }
                ConnectItem(kind = kind, ia = ia, file = file, title = title, sub = sub, art = art, pos = pos, dur = dur, at = at, device = device)
            }
            "radio" -> {
                val uuid = o.str("uuid")?.trim()?.take(160)?.takeIf { it.isNotEmpty() } ?: return null
                ConnectItem(kind = kind, uuid = uuid, title = title, sub = sub, art = art, at = at, device = device)
            }
            "local" -> {
                val name = o.str("name")?.trim()?.take(200)?.takeIf { it.isNotEmpty() } ?: return null
                ConnectItem(kind = kind, name = name, title = title.ifEmpty { name }, sub = sub, pos = pos, dur = dur, at = at, device = device)
            }
            else -> null
        }
    }

    fun parseResumeMessage(obj: JsonObject): List<ConnectItem> {
        val arr = obj["items"] as? JsonArray ?: return emptyList()
        return arr.mapNotNull(::parseConnectItem)
            .sortedByDescending { it.at }
            .distinctBy { it.key() }
            .take(MAX_RESUME_ITEMS)
    }

    fun mergeResumeLists(existing: List<ConnectItem>, incoming: List<ConnectItem>): List<ConnectItem> {
        val byKey = LinkedHashMap<String, ConnectItem>()
        for (item in (existing + incoming).sortedByDescending { it.at }) {
            val k = item.key()
            if (k !in byKey) byKey[k] = item
        }
        return byKey.values.take(MAX_RESUME_ITEMS)
    }

    fun parseSyncMessage(obj: JsonObject): SyncLibrary? {
        if (obj.str("part") != "library") return null
        fun list(name: String, max: Int, filter: (String) -> Boolean): List<String> =
            (obj[name] as? JsonArray)?.mapNotNull { el ->
                (el as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull?.trim()?.takeIf(filter)
            }?.distinct()?.take(max).orEmpty()
        return SyncLibrary(
            podcasts = list("podcasts", MAX_LIBRARY_ITEMS) { isValidHttpsUrl(it) },
            audiobooks = list("audiobooks", MAX_LIBRARY_ITEMS) { it.isNotEmpty() && it.length <= 160 },
            radio = list("radio", MAX_LIBRARY_ITEMS) { it.isNotEmpty() && it.length <= 160 },
            stream = filterHttpsRepos(list("stream", MAX_REPOS) { true }),
        )
    }

    fun mergeSyncLibrary(local: SyncLibrary, remote: SyncLibrary): SyncLibrary = SyncLibrary(
        podcasts = (local.podcasts + remote.podcasts).distinct().take(MAX_LIBRARY_ITEMS),
        audiobooks = (local.audiobooks + remote.audiobooks).distinct().take(MAX_LIBRARY_ITEMS),
        radio = (local.radio + remote.radio).distinct().take(MAX_LIBRARY_ITEMS),
        stream = filterHttpsRepos(local.stream + remote.stream),
    )

    fun buildResumeMessage(items: List<ConnectItem>): JsonObject = buildJsonObject {
        put("t", "resume")
        put("items", JsonArray(items.take(MAX_RESUME_ITEMS).map { it.toJson() }))
    }

    fun buildSyncMessage(lib: SyncLibrary): JsonObject = buildJsonObject {
        put("t", "sync")
        put("part", "library")
        putJsonArray("podcasts") { lib.podcasts.take(MAX_LIBRARY_ITEMS).forEach { add(JsonPrimitive(it)) } }
        putJsonArray("audiobooks") { lib.audiobooks.take(MAX_LIBRARY_ITEMS).forEach { add(JsonPrimitive(it)) } }
        putJsonArray("radio") { lib.radio.take(MAX_LIBRARY_ITEMS).forEach { add(JsonPrimitive(it)) } }
        putJsonArray("stream") { filterHttpsRepos(lib.stream).forEach { add(JsonPrimitive(it)) } }
    }

    /** Lo que la computadora necesita de una canción escuchada o con me gusta en este teléfono. */
    data class ListenSong(
        val id: String,
        val title: String,
        val artists: String,
        val album: String?,
        val thumb: String?,
        /** Segundos; 0 o menos si no se sabe. */
        val dur: Int,
        val plays: Int,
        val secs: Long,
        val last: Long,
        val liked: Boolean,
    )

    fun isValidVideoId(id: String): Boolean = VIDEO_ID_RE.matches(id)

    /** Cada canción con sus reproducciones: [cuándo empezó en ms, segundos]. */
    fun buildListensMessage(songs: List<Pair<ListenSong, List<LongArray>>>): JsonObject = buildJsonObject {
        put("t", "sync")
        put("part", "listens")
        putJsonArray("songs") {
            songs.forEach { (s, _) ->
                add(
                    buildJsonObject {
                        put("id", s.id)
                        put("title", s.title.take(300))
                        put("artists", s.artists.take(300))
                        s.album?.takeIf { it.isNotBlank() }?.let { put("album", it.take(300)) }
                        s.thumb?.takeIf { isValidHttpsUrl(it) }?.let { put("thumb", it) }
                        if (s.dur > 0) put("dur", s.dur)
                        put("plays", s.plays)
                        put("secs", s.secs)
                        put("last", s.last)
                        put("liked", s.liked)
                    },
                )
            }
        }
        putJsonArray("events") {
            songs.forEachIndexed { index, (_, events) ->
                events.forEach { e ->
                    add(JsonArray(listOf(JsonPrimitive(index), JsonPrimitive(e[0]), JsonPrimitive(e[1]))))
                }
            }
        }
    }

    fun JsonObject.str(key: String): String? =
        (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull

    fun JsonObject.int(key: String): Int? =
        (this[key] as? JsonPrimitive)?.takeIf { !it.isString }?.intOrNull

    fun JsonObject.long(key: String): Long? =
        (this[key] as? JsonPrimitive)?.takeIf { !it.isString }?.longOrNull

    fun JsonObject.num(key: String): Double? =
        (this[key] as? JsonPrimitive)?.takeIf { !it.isString }?.doubleOrNull?.takeIf { it.isFinite() }

    fun JsonObject.bool(key: String): Boolean? =
        (this[key] as? JsonPrimitive)?.booleanOrNull

    fun parseCaps(raw: JsonElement?): List<String> =
        (raw as? JsonArray)?.mapNotNull { el ->
            (el as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull?.trim()?.take(32)?.ifBlank { null }
        }.orEmpty()
}
