/*
 * Dezzy Project Original (2026).
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.mochyy.mochymusic.connect

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put

/**
 * Reglas del mensaje `sync` / `backup` (copia de todo el celular en la computadora). Kotlin puro,
 * sin Android, para poder probarlo con pruebas de JVM. Ver `design/protocolo/PROTOCOLO-DEZZY.md`.
 *
 * LISTA CERRADA: de cada tipo de dato sólo salen los campos de [ALLOWED]. Cualquier otro campo
 * (claves API, contraseñas, cookies, tokens, `social.sk`, `spotify.spDc`, rutas locales...) se
 * descarta aunque venga en la entrada.
 */
object DezzyBackupProtocol {
    const val PART = "backup"
    const val PART_ACK = "backup.ack"
    const val MAX_CHUNK_BYTES = 48 * 1024
    const val MAX_ITEMS_PER_CHUNK = 400
    const val MAX_TEXT = 300
    const val MAX_LONG_TEXT = 1000

    /** Orden en que se manda cada tipo de dato. */
    val KINDS = listOf(
        "playlists", "playlist_songs", "songs", "albums", "artists", "radio", "podcasts",
        "audiobooks", "stats", "dj", "appearance", "history",
    )

    private val SONG_REF = setOf("id", "title", "artists", "thumb", "dur")

    /** Campos permitidos por tipo. Lo que no está aquí no sale del celular. */
    val ALLOWED: Map<String, Set<String>> = mapOf(
        "playlists" to setOf("id", "name", "thumb", "desc", "n", "created", "updated"),
        "playlist_songs" to setOf("id", "pid", "part", "songs"),
        "songs" to setOf("id", "title", "artists", "album", "thumb", "dur", "liked", "at"),
        "albums" to setOf("id", "title", "artists", "year", "thumb", "n", "at"),
        "artists" to setOf("id", "name", "thumb", "at"),
        "radio" to setOf("id", "name", "thumb", "country", "tags", "stream"),
        "podcasts" to setOf("id", "feed", "title", "author", "thumb", "pos", "dur", "at", "fin"),
        "audiobooks" to setOf("id", "title", "author", "narrator", "thumb", "chapter", "pos", "speed", "fin", "at", "total"),
        "stats" to setOf("id", "secs", "plays", "songs", "artists", "since"),
        "dj" to setOf("id", "name", "style", "talk", "taste", "language"),
        "appearance" to setOf("id", "dark", "pureBlack", "dynamic", "color", "face"),
        "history" to setOf("id", "e", "s", "t", "d"),
    )

    /** Campos que son direcciones web: sólo https, nunca una ruta local. */
    private val URL_FIELDS = setOf("thumb", "stream", "feed")
    private val LONG_FIELDS = setOf("desc", "taste")
    private val LOCAL_PATH = Regex("""^([a-zA-Z]:[\\/]|/|\\\\|file:|content:|\.\.)""")

    fun isSafeUrl(raw: String): Boolean =
        raw.length <= 2048 && raw.startsWith("https://", ignoreCase = true) && raw.none { it <= ' ' }

    /** Deja sólo los campos permitidos de [kind]. Devuelve null si no queda un `id`. */
    fun sanitize(kind: String, input: JsonObject): JsonObject? {
        val allowed = ALLOWED[kind] ?: return null
        val out = LinkedHashMap<String, JsonElement>()
        for ((key, value) in input) {
            if (key !in allowed) continue
            val clean = cleanValue(kind, key, value) ?: continue
            out[key] = clean
        }
        val id = (out["id"] as? JsonPrimitive)?.contentOrNull
        if (id.isNullOrBlank()) return null
        return JsonObject(out)
    }

    private fun cleanValue(kind: String, key: String, value: JsonElement): JsonElement? {
        if (value is JsonNull) return null
        if (value is JsonArray) {
            // La única lista permitida son las canciones de una lista de reproducción.
            if (kind != "playlist_songs" || key != "songs") return null
            val songs = value.mapNotNull { (it as? JsonObject)?.let(::sanitizeRef) }
            return JsonArray(songs)
        }
        if (value !is JsonPrimitive) return null
        if (!value.isString) return value
        val text = value.content
        if (key in URL_FIELDS) return if (isSafeUrl(text)) value else null
        if (LOCAL_PATH.containsMatchIn(text)) return null
        return JsonPrimitive(text.take(if (key in LONG_FIELDS) MAX_LONG_TEXT else MAX_TEXT))
    }

    /** Una canción dentro de una lista o del historial: sólo id, título, artistas, portada y duración. */
    fun sanitizeRef(input: JsonObject): JsonObject? {
        val out = LinkedHashMap<String, JsonElement>()
        for ((key, value) in input) {
            if (key !in SONG_REF) continue
            val primitive = value as? JsonPrimitive ?: continue
            if (!primitive.isString) {
                out[key] = primitive
                continue
            }
            val text = primitive.content
            if (key == "thumb") {
                if (isSafeUrl(text)) out[key] = primitive
            } else if (!LOCAL_PATH.containsMatchIn(text)) {
                out[key] = JsonPrimitive(text.take(MAX_TEXT))
            }
        }
        return if ((out["id"] as? JsonPrimitive)?.contentOrNull.isNullOrBlank()) null else JsonObject(out)
    }

    /** Un trozo de un tipo de dato: lo que hay que guardar y los `id` que ya no existen. */
    data class Chunk(val kind: String, val items: List<JsonObject>, val del: List<String> = emptyList())

    private fun bytes(el: JsonElement): Int = el.toString().toByteArray(Charsets.UTF_8).size

    /** Parte [items] en trozos que caben en [MAX_CHUNK_BYTES] y [MAX_ITEMS_PER_CHUNK]. */
    fun planChunks(
        kind: String,
        items: List<JsonObject>,
        del: List<String> = emptyList(),
        maxBytes: Int = MAX_CHUNK_BYTES,
        maxItems: Int = MAX_ITEMS_PER_CHUNK,
    ): List<Chunk> {
        val clean = items.mapNotNull { sanitize(kind, it) }
        val chunks = ArrayList<Chunk>()
        var current = ArrayList<JsonObject>()
        var size = 0
        for (item in clean) {
            val n = bytes(item) + 1
            if (current.isNotEmpty() && (size + n > maxBytes || current.size >= maxItems)) {
                chunks += Chunk(kind, current)
                current = ArrayList()
                size = 0
            }
            current += item
            size += n
        }
        if (current.isNotEmpty()) chunks += Chunk(kind, current)
        // Los borrados van en trozos propios, tan chicos como haga falta.
        val ids = del.filter { it.isNotBlank() }.distinct()
        var from = 0
        while (from < ids.size) {
            var to = from
            var delSize = 0
            while (to < ids.size && to - from < maxItems && delSize + ids[to].length + 3 <= maxBytes) {
                delSize += ids[to].length + 3
                to++
            }
            if (to == from) to++
            chunks += Chunk(kind, emptyList(), ids.subList(from, to))
            from = to
        }
        return chunks
    }

    /** Principio de una copia: cuántos trozos vienen. */
    fun buildBegin(id: String, at: Long, mode: String, total: Int, counts: Map<String, Int>): JsonObject = buildJsonObject {
        put("t", "sync")
        put("part", PART)
        put("op", "begin")
        put("id", id)
        put("at", at)
        put("mode", mode)
        put("total", total)
        put("counts", JsonObject(counts.mapValues { JsonPrimitive(it.value) }))
    }

    /** Un trozo numerado (`seq` de 1 a `total`). */
    fun buildChunk(id: String, seq: Int, total: Int, chunk: Chunk, refs: List<JsonObject> = emptyList()): JsonObject = buildJsonObject {
        put("t", "sync")
        put("part", PART)
        put("op", "chunk")
        put("id", id)
        put("seq", seq)
        put("total", total)
        put("kind", chunk.kind)
        put("items", JsonArray(chunk.items))
        if (chunk.del.isNotEmpty()) put("del", JsonArray(chunk.del.map { JsonPrimitive(it) }))
        if (refs.isNotEmpty()) put("refs", JsonArray(refs))
    }

    /** Respuesta de la computadora: `seq` 0 = respuesta al principio, con lo que ya tiene. */
    data class Ack(val id: String, val seq: Int, val have: Set<Int>, val hist: Long, val ok: Boolean, val has: Boolean = true)

    fun parseAck(obj: JsonObject): Ack? {
        if ((obj["part"] as? JsonPrimitive)?.contentOrNull != PART_ACK) return null
        val id = (obj["id"] as? JsonPrimitive)?.contentOrNull?.take(40)?.takeIf { it.isNotBlank() } ?: return null
        val seq = (obj["seq"] as? JsonPrimitive)?.takeIf { !it.isString }?.intOrNull ?: return null
        val have = (obj["have"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> !p.isString }?.intOrNull }?.toSet().orEmpty()
        val hist = (obj["hist"] as? JsonPrimitive)?.takeIf { !it.isString }?.content?.toLongOrNull() ?: 0L
        val ok = (obj["ok"] as? JsonPrimitive)?.takeIf { !it.isString }?.content != "false"
        // Un saludo viejo sin `has` cuenta como «sí tiene», para no reenviar todo de más.
        val has = (obj["has"] as? JsonPrimitive)?.takeIf { !it.isString }?.content != "false"
        return Ack(id, seq, have, hist, ok, has)
    }

    /** Números de trozo (1..total) que aún faltan por mandar. */
    fun missing(total: Int, have: Set<Int>): List<Int> = (1..total).filter { it !in have }
}
