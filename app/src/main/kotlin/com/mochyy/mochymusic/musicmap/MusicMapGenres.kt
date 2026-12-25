/*
 * Dezzy Project Original (2026)
 * Dezzy (github.com/dezzy-music)
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.mochyy.mochymusic.musicmap

import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.i18n.appText
import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import timber.log.Timber
import java.text.Normalizer
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Género de cada artista para las secciones por género del Mapa musical.
 *
 * YouTube Music no da géneros en sus charts, así que se pregunta a la búsqueda pública de
 * iTunes (sin clave, una petición por artista) y se guarda para siempre en el teléfono: el
 * género de un artista casi nunca cambia. Sólo se clasifican los artistas del país que el
 * usuario abre, así que son pocas peticiones y cada teléfono reparte su propia carga.
 */
object MusicMapGenres {
    private const val TAG = "MusicMapGenres"
    private const val PREFS = "music_map_genres"
    private const val MISS_TTL_MS = 3L * 24 * 60 * 60 * 1000
    private const val SEARCH_URL = "https://itunes.apple.com/search"

    /** Grupo para los artistas que no se pudieron clasificar. */
    const val OTHER_KEY = "other"
    val OTHER: String get() = displayName(OTHER_KEY)

    private val legacyToKey = mapOf(
        "Otros" to "other",
        "Regional mexicano" to "regional_mexican",
        "Urbano latino" to "urban_latin",
        "Pop latino" to "latin_pop",
        "Hip-hop y rap" to "hip_hop_rap",
        "R&B y soul" to "rnb_soul",
        "Electrónica" to "electronic",
        "Rock y alternativa" to "rock_alt",
        "Música india" to "indian",
        "Música brasileña" to "brazilian",
        "Cumbia" to "cumbia",
        "Tropical" to "tropical",
        "Latina" to "latin",
        "Country" to "country",
        "Cristiana" to "christian",
        "Árabe" to "arabic",
        "Pop turco" to "turkish_pop",
        "K-pop" to "k_pop",
        "J-pop" to "j_pop",
        "Afrobeats" to "afrobeats",
        "Pop" to "pop",
    )

    fun displayName(rawOrKey: String): String = when (legacyToKey[rawOrKey] ?: rawOrKey) {
        "other" -> appText(R.string.mm_genre_other)
        "regional_mexican" -> appText(R.string.mm_genre_regional_mexican)
        "urban_latin" -> appText(R.string.mm_genre_urban_latin)
        "latin_pop" -> appText(R.string.mm_genre_latin_pop)
        "k_pop" -> "K-pop"
        "j_pop" -> "J-pop"
        "hip_hop_rap" -> appText(R.string.mm_genre_hip_hop_rap)
        "rnb_soul" -> appText(R.string.mm_genre_rnb_soul)
        "electronic" -> appText(R.string.mm_genre_electronic)
        "rock_alt" -> appText(R.string.mm_genre_rock_alt)
        "afrobeats" -> "Afrobeats"
        "indian" -> appText(R.string.mm_genre_indian)
        "brazilian" -> appText(R.string.mm_genre_brazilian)
        "cumbia" -> appText(R.string.mm_genre_cumbia)
        "tropical" -> appText(R.string.mm_genre_tropical)
        "latin" -> appText(R.string.mm_genre_latin)
        "country" -> appText(R.string.mm_genre_country)
        "christian" -> appText(R.string.mm_genre_christian)
        "arabic" -> appText(R.string.mm_genre_arabic)
        "turkish_pop" -> appText(R.string.mm_genre_turkish_pop)
        "pop" -> "Pop"
        else -> rawOrKey
    }

    private val client = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()

    private val memory = ConcurrentHashMap<String, String>()

    @Volatile private var prefs: SharedPreferences? = null

    private fun prefs(context: Context): SharedPreferences =
        prefs ?: synchronized(this) {
            prefs ?: context.applicationContext
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .also { prefs = it }
        }

    /** Clave estable de un artista: minúsculas, sin acentos ni signos. */
    fun key(artist: String): String =
        Normalizer.normalize(artist.lowercase(), Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "")
            .replace(Regex("[^a-z0-9]+"), " ")
            .trim()

    /** Género ya conocido (memoria o disco) o null si aún no se ha preguntado. */
    fun cached(context: Context, artist: String): String? {
        val k = key(artist)
        if (k.isEmpty()) return OTHER
        memory[k]?.let { return displayName(it) }
        val p = prefs(context)
        p.getString("g_$k", null)?.let {
            val normalized = legacyToKey[it] ?: it
            memory[k] = normalized
            return displayName(normalized)
        }
        val missAt = p.getLong("miss_$k", 0L)
        if (missAt > 0 && System.currentTimeMillis() - missAt < MISS_TTL_MS) {
            memory[k] = OTHER_KEY
            return OTHER
        }
        return null
    }

    /**
     * Clasifica [artists] y devuelve clave de artista → grupo de género. [onPartial] recibe los
     * resultados según llegan. Si iTunes limita las peticiones, se para y lo que falte queda en
     * [OTHER] hasta la próxima vez.
     */
    suspend fun classify(
        context: Context,
        artists: List<String>,
        onPartial: suspend (Map<String, String>) -> Unit = {},
    ): Map<String, String> = withContext(Dispatchers.IO) {
        val result = ConcurrentHashMap<String, String>()
        val pending = ArrayList<String>()
        artists.distinctBy { key(it) }.forEach { artist ->
            val k = key(artist)
            if (k.isEmpty()) return@forEach
            val known = cached(context, artist)
            if (known != null) result[k] = known else pending += artist
        }
        if (result.isNotEmpty()) onPartial(HashMap(result))
        if (pending.isEmpty()) return@withContext HashMap(result)

        val gate = Semaphore(2)
        val throttled = AtomicBoolean(false)
        val p = prefs(context)
        coroutineScope {
            pending.map { artist ->
                async {
                    gate.withPermit {
                        if (throttled.get()) return@withPermit
                        val k = key(artist)
                        val genre = runCatching { lookup(artist) }
                            .onFailure {
                                if (it is ThrottledException) throttled.set(true)
                                Timber.tag(TAG).w(it, "Género de %s falló", artist)
                            }
                            .getOrElse { return@withPermit }
                        if (genre != null) {
                            p.edit().putString("g_$k", genre).apply()
                            memory[k] = genre
                            result[k] = displayName(genre)
                        } else {
                            p.edit().putLong("miss_$k", System.currentTimeMillis()).apply()
                            memory[k] = OTHER_KEY
                            result[k] = OTHER
                        }
                        onPartial(HashMap(result))
                    }
                }
            }.awaitAll()
        }
        HashMap(result)
    }

    private class ThrottledException : RuntimeException(appText(R.string.mm_err_throttled))

    private fun lookup(artist: String): String? {
        for (store in listOf("mx", "us")) {
            val url = SEARCH_URL.toHttpUrl().newBuilder()
                .addQueryParameter("entity", "musicArtist")
                .addQueryParameter("limit", "3")
                .addQueryParameter("country", store)
                .addQueryParameter("term", artist)
                .build()
            val json = client.newCall(Request.Builder().url(url).build()).execute().use { response ->
                if (response.code == 403 || response.code == 429) throw ThrottledException()
                if (!response.isSuccessful) return null
                JSONObject(response.body.string())
            }
            val results = json.optJSONArray("results") ?: continue
            val wanted = key(artist)
            for (i in 0 until results.length()) {
                val r = results.optJSONObject(i) ?: continue
                val name = key(r.optString("artistName"))
                if (name.isEmpty() || !(name == wanted || name.contains(wanted) || wanted.contains(name))) continue
                val raw = r.optString("primaryGenreName").takeIf { it.isNotBlank() } ?: continue
                return group(raw)
            }
        }
        return null
    }

    /** Junta los nombres de iTunes (en español o inglés) en grupos fáciles de leer. */
    fun group(raw: String): String = displayName(groupKey(raw))

    private fun groupKey(raw: String): String {
        val g = key(raw)
        fun has(vararg words: String) = words.any { g.contains(it) }
        return when {
            has("mexican", "regional", "banda", "norten", "grupera") -> "regional_mexican"
            has("urbano", "urban", "reggaeton", "trap latino") -> "urban_latin"
            has("pop latino", "latin pop") -> "latin_pop"
            has("k pop", "kpop", "korean") -> "k_pop"
            has("j pop", "jpop", "anime", "japanese") -> "j_pop"
            has("hip hop", "rap") -> "hip_hop_rap"
            has("r b", "soul") -> "rnb_soul"
            has("electr", "dance", "house", "techno") -> "electronic"
            has("rock", "alternativ", "metal", "indie", "punk") -> "rock_alt"
            has("afro", "african", "amapiano") -> "afrobeats"
            has("bollywood", "indian", "india", "punjabi", "tamil") -> "indian"
            has("sertanejo", "brasil", "brazil", "mpb", "pagode", "forro") -> "brazilian"
            has("cumbia") -> "cumbia"
            has("salsa", "tropical", "bachata", "merengue") -> "tropical"
            has("latin", "latina", "latino") -> "latin"
            has("country") -> "country"
            has("christian", "cristian", "gospel", "worship") -> "christian"
            has("arab", "khaleeji") -> "arabic"
            has("turk") -> "turkish_pop"
            has("pop") -> "pop"
            else -> raw.trim().replaceFirstChar { it.uppercase() }
        }
    }
}
