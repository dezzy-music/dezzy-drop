// Ported from OpenTune (DJ)
/*
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.mochyy.mochymusic.dj

import androidx.media3.common.MediaItem
import com.mochyy.mochymusic.dj.TasteProfile.Companion.soft
import com.mochyy.mochymusic.extensions.toMediaItem
import com.mochyy.mochymusic.backend.CatalogBackend
import com.mochyy.mochymusic.module.catalog.SearchFilter
import com.mochyy.mochymusic.module.catalog.PlaylistItem
import com.mochyy.mochymusic.module.catalog.SongItem
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.i18n.appPlural
import com.mochyy.mochymusic.i18n.appText
import com.mochyy.mochymusic.module.catalog.WatchEndpoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.time.Duration
import java.time.LocalDateTime
import kotlin.math.roundToInt
import kotlin.random.Random

/**
 * Arma las sesiones del DJ a partir de tus gustos reales, al estilo del DJ de Spotify.
 *
 * 1. Perfil ([TasteProfile]): todo tu historial del último año (no sólo la biblioteca), con más
 *    peso a lo reciente y a lo que sueles oír a esta hora; me gusta suman, saltos restan.
 * 2. Candidatas:
 *    - En repeat: lo que más escuchas estas semanas y a esta hora.
 *    - Recuerdos: lo que ponías mucho hace meses y ya no (calculado aquí, no con la consulta
 *      de la portada, que exigía escuchas recientes).
 *    - Nuevas de tus artistas: canciones que no conoces de artistas que sí escuchas.
 *    - Descubrimientos: la radio de varias favoritas, puntuada. Sube lo que aparece en la radio
 *      de varias semillas (encaja con tu gusto, no con una sola canción) y lo de artistas que te
 *      gustan; baja o se descarta lo que saltas, lo que ya conoces en otra versión y el relleno
 *      (karaoke, 8D, slowed, nightcore, «1 hora»…) salvo que tú escuches ese tipo de versión.
 * 3. Orden con sentido: abre con algo que te encanta ahora; cada favorita va seguida de su
 *    «racimo» de descubrimientos (la transición es natural porque salen de su radio) y se
 *    alternan nuevas de tus artistas y recuerdos. Lo nuevo se dosifica según cuánto descubres tú.
 * 4. Variedad: un artista no vuelve hasta [MIN_GAP] canciones después y como mucho
 *    [MAX_PER_ARTIST] por sesión (si lo pides tú, sí se repite, alternando).
 *
 * Cada canción lleva su [Pick.reason]: el DJ cuenta por qué viene con datos de verdad.
 * Durante la sesión el DJ se ajusta a lo que haces (ver [moreLike] y el monitor del ViewModel).
 */
object DjSetBuilder {
    enum class Kind { REQUEST, FAVORITES, THROWBACK, ARTIST_NEW, DISCOVERY, /** already in your own queue, not picked by the DJ */ YOURS }

    data class Pick(
        val item: MediaItem,
        val kind: Kind,
        val seed: String? = null,
        private val reasonResolver: (() -> String?)? = null,
    ) {
        /** Motivo concreto para el DJ; se resuelve al leerlo para seguir el idioma actual de la app. */
        val reason: String? get() = reasonResolver?.invoke()
    }

    /** Tramo de la cola con un mismo motivo. [start] es el índice de su primera canción. */
    data class Block(val kind: Kind, val start: Int, val size: Int, val seed: String?, private val reasonResolver: (() -> String?)? = null) {
        val reason: String? get() = reasonResolver?.invoke()
    }

    class DjSet(val picks: List<Pick>) {
        val items: List<MediaItem> = picks.map { it.item }
        val blocks: List<Block> = blocksOf(picks)
        fun blockStartingAt(index: Int): Block? = blocks.firstOrNull { it.start == index }
        fun blockAt(index: Int): Block? = blocks.lastOrNull { it.start <= index }

        companion object {
            val EMPTY = DjSet(emptyList())
        }
    }

    private const val MIN_GAP = 4
    private const val MAX_PER_ARTIST = 2
    private const val MAX_FOCUS = 8
    private const val SESSION_SIZE = 40

    fun artistKeys(item: MediaItem): Set<String> = DjText.artistKeys(item.mediaMetadata.artist?.toString())

    /**
     * Reordena y recorta [picks] para que ningún artista se repita antes de [minGap] canciones
     * ni pase de [maxPerArtist]. Mantiene el orden de entrada todo lo posible: si una canción no
     * cabe aún, se adelanta la siguiente que sí, y la otra espera su turno. Lo que no cabe se
     * descarta (mejor una sesión más corta que repetir).
     */
    fun diversify(
        picks: List<Pick>,
        minGap: Int = MIN_GAP,
        maxPerArtist: Int = MAX_PER_ARTIST,
        focus: Set<String> = emptySet(),
        limit: Int = SESSION_SIZE,
    ): List<Pick> {
        val pool = picks.distinctBy { it.item.mediaId }.toMutableList()
        val out = ArrayList<Pick>()
        val count = HashMap<String, Int>()
        val titles = HashSet<String>()
        while (out.size < limit && pool.isNotEmpty()) {
            val recent = out.takeLast(minGap).flatMapTo(HashSet()) { artistKeys(it.item) - focus }
            val lastFocus = out.lastOrNull()?.let { artistKeys(it.item) intersect focus }.orEmpty()
            val index = pool.indexOfFirst { pick ->
                val keys = artistKeys(pick.item)
                (keys - focus).none { it in recent } &&
                    (keys intersect focus).none { it in lastFocus } &&
                    keys.all { (count[it] ?: 0) < if (it in focus) MAX_FOCUS else maxPerArtist }
            }
            if (index < 0) break
            val pick = pool.removeAt(index)
            // La misma canción en otro vídeo (audio, videoclip, lyric video) no se repite.
            val key = DjText.songKey(pick.item.mediaMetadata.title?.toString(), pick.item.mediaMetadata.artist?.toString())
            if (!titles.add(key)) continue
            artistKeys(pick.item).forEach { count[it] = (count[it] ?: 0) + 1 }
            out += pick
        }
        return out
    }

    /** Junta canciones seguidas del mismo motivo en bloques; los sueltos se unen al anterior. */
    private fun blocksOf(picks: List<Pick>): List<Block> {
        val blocks = ArrayList<Block>()
        picks.forEachIndexed { index, pick ->
            val last = blocks.lastOrNull()
            val sameRun = last != null && last.kind == pick.kind && (pick.kind != Kind.DISCOVERY || last.seed == pick.seed)
            val orphan = last != null && picks.getOrNull(index + 1)?.let { it.kind != pick.kind } ?: true
            if (last != null && (sameRun || orphan)) {
                blocks[blocks.lastIndex] = last.copy(size = last.size + 1)
            } else {
                blocks += Block(pick.kind, index, 1, pick.seed) { pick.reason }
            }
        }
        return blocks
    }

    // ── Puntuación ───────────────────────────────────────────────────────────────

    /** Lo que sale de la radio de una semilla, con su posición (cuanto antes, más parecida). */
    private class Candidate(val song: SongItem) {
        var hits = 0
        var bestPos = Int.MAX_VALUE
        val seeds = LinkedHashMap<String, Int>()
    }

    private suspend fun radioOf(id: String): List<SongItem> =
        runCatching { CatalogBackend.next(WatchEndpoint(videoId = id)).getOrNull()?.items.orEmpty() }
            .getOrDefault(emptyList())
            .filterIsInstance<SongItem>()
            .filterNot(::isLiveLike)

    /** The catalog gives no "live" flag on a song: no length plus a live-looking title is how a broadcast shows up. */
    private fun isLiveLike(song: SongItem): Boolean {
        if ((song.duration ?: 0) > 0) return false
        return LIVE_TITLE.containsMatchIn(song.title)
    }

    /**
     * Junta las radios de varias semillas y puntúa cada canción contra el perfil. Devuelve sólo
     * lo que pasa los filtros, de mejor a peor. [exclude]: ids que ya están en la sesión.
     */
    private fun scoreRadios(
        radios: List<Pair<MediaItem, List<SongItem>>>,
        profile: TasteProfile?,
        exclude: Set<String>,
        newOnly: Boolean,
    ): List<Pick> {
        val byId = LinkedHashMap<String, Candidate>()
        for ((seed, list) in radios) {
            val seedTitle = seed.mediaMetadata.title?.toString().orEmpty()
            list.forEachIndexed { pos, song ->
                if (song.id == seed.mediaId || song.id in exclude) return@forEachIndexed
                val c = byId.getOrPut(song.id) { Candidate(song) }
                c.hits++
                c.bestPos = minOf(c.bestPos, pos)
                c.seeds[seedTitle] = minOf(c.seeds[seedTitle] ?: Int.MAX_VALUE, pos)
            }
        }
        val scored = byId.values.mapNotNull { c ->
            val artist = c.song.artists.joinToString { it.name }
            val keys = DjText.artistKeys(artist)
            val variant = DjText.variantOf(c.song.title)
            if (profile == null) {
                if (variant != null) return@mapNotNull null
                return@mapNotNull c to (c.hits * 1.5 + 1.0 / (1 + c.bestPos / 6.0))
            }
            // Ya la conoces (aunque sea en otro vídeo): no es un descubrimiento.
            if (newOnly && ((profile.songScore[c.song.id] ?: 0.0) > 0.3 || profile.knows(c.song.title, artist))) return@mapNotNull null
            if (profile.songSkips(c.song.id) >= 2) return@mapNotNull null
            val skipRatio = profile.artistSkipRatio(keys)
            if (skipRatio > 0.6) return@mapNotNull null
            var score = 1.6 * (c.hits - 1) + 1.0 / (1 + c.bestPos / 6.0) + 1.1 * soft(profile.artistAffinity(keys))
            score -= 4.0 * skipRatio + 1.5 * profile.songSkips(c.song.id)
            if (variant != null && !profile.likesVariant(variant)) score -= 4.0
            val seconds = c.song.duration ?: 200
            if (seconds < 75 || seconds > 480) score -= 1.5
            if (score < -1.0) null else c to score
        }
        return scored.sortedByDescending { it.second }.map { (c, _) ->
            val artist = c.song.artists.joinToString { it.name }
            val keys = DjText.artistKeys(artist)
            val seed = c.seeds.minByOrNull { it.value }?.key
            val knownArtist = profile != null && profile.artistAffinity(keys) >= 1.0
            if (knownArtist) {
                val name = c.song.artists.firstOrNull()?.name ?: artist
                val plays = profile!!.topArtistOf(keys)?.let { profile.artistPlays[it] } ?: 0
                Pick(
                    c.song.toMediaItem(), Kind.ARTIST_NEW, seed,
                    reasonResolver = {
                        if (plays >= 5) appPlural(R.plurals.dj_reason_artist_new_plays, plays, name, plays)
                        else appText(R.string.dj_reason_artist_new, name)
                    },
                )
            } else {
                val hits = c.hits
                Pick(
                    c.song.toMediaItem(), Kind.DISCOVERY, seed,
                    reasonResolver = {
                        when {
                            hits >= 3 -> appPlural(R.plurals.dj_reason_discovery_many, hits, hits)
                            hits == 2 -> if (seed != null) appText(R.string.dj_reason_discovery_two_seed, seed) else appText(R.string.dj_reason_discovery_two)
                            else -> seed?.let { appText(R.string.dj_reason_discovery_seed, it) }
                        }
                    },
                )
            }
        }
    }

    /** Orden «con ruido»: respeta la puntuación pero cada sesión sale distinta. */
    private fun <T> noisy(items: List<T>, score: (T) -> Double): List<T> =
        items.map { it to score(it) * Random.nextDouble(0.75, 1.25) }.sortedByDescending { it.second }.map { it.first }

    // ── Sesión personal ─────────────────────────────────────────────────────────

    /**
     * Sesión personal sin petición. Vacía si todavía no hay historial (entonces el DJ usa la
     * búsqueda de siempre).
     */
    suspend fun buildSession(profile: TasteProfile): DjSet = withContext(Dispatchers.IO) {
        if (profile.isEmpty) return@withContext DjSet.EMPTY
        val now = LocalDateTime.now()

        fun daysSince(id: String) = profile.lastPlayed[id]?.let { Duration.between(it, now).toHours() / 24.0 } ?: 999.0

        // En repeat: reciente + esta hora; nada de lo que sonó en las últimas 3 horas ni lo que saltas.
        val heavyIds = profile.songs.keys.filter { id ->
            profile.songSkips(id) < 2 && daysSince(id) > 0.125 &&
                ((profile.recentScore[id] ?: 0.0) >= 1.0 || (profile.hourScore[id] ?: 0.0) >= 1.5 || id in profile.liked)
        }
        val heavy = noisy(heavyIds) { id ->
            (profile.recentScore[id] ?: 0.0) + 0.8 * (profile.hourScore[id] ?: 0.0) + 0.3 * (profile.songScore[id] ?: 0.0)
        }.take(30).mapNotNull { id ->
            val song = profile.songs[id] ?: return@mapNotNull null
            val recent = (profile.recentScore[id] ?: 0.0).roundToInt()
            val atThisHour = (profile.hourScore[id] ?: 0.0) >= 2.0
            val isLiked = id in profile.liked
            Pick(
                song.toMediaItem(), Kind.FAVORITES,
                reasonResolver = {
                    when {
                        atThisHour -> appText(R.string.dj_reason_heavy_hour)
                        recent >= 5 -> appPlural(R.plurals.dj_reason_heavy_recent, recent, recent)
                        isLiked -> appText(R.string.dj_reason_heavy_liked)
                        else -> appText(R.string.dj_reason_heavy_default)
                    }
                },
            )
        }
        if (heavy.isEmpty()) return@withContext DjSet.EMPTY

        // Recuerdos de verdad: mucho antes, casi nada ahora.
        val throwbackIds = profile.songs.keys.filter { id ->
            val old = profile.oldScore[id] ?: 0.0
            profile.songSkips(id) < 2 && daysSince(id) > 45 &&
                (profile.recentScore[id] ?: 0.0) < 0.5 && (old >= 2.0 || id in profile.liked)
        }
        val throwback = noisy(throwbackIds) { id ->
            (profile.oldScore[id] ?: 0.0) + if (id in profile.liked) 3.0 else 0.0
        }.take(20).mapNotNull { id ->
            val song = profile.songs[id] ?: return@mapNotNull null
            val months = (daysSince(id) / 30).roundToInt().coerceAtLeast(1)
            Pick(
                song.toMediaItem(), Kind.THROWBACK,
                reasonResolver = {
                    if (months >= 12) appText(R.string.dj_reason_throwback_year)
                    else appPlural(R.plurals.dj_reason_throwback_months, months, months)
                },
            )
        }

        // Semillas: 5 favoritas de artistas distintos; la primera abre la sesión.
        val seeds = diversify(heavy, minGap = 5, maxPerArtist = 1, limit = 5)
        val inSession = (heavy + throwback).mapTo(HashSet()) { it.item.mediaId }
        val radios = coroutineScope {
            seeds.map { seed -> async { seed.item to radioOf(seed.item.mediaId) } }.awaitAll()
        }
        val fresh = scoreRadios(radios, profile, inSession, newOnly = true)
        val artistNew = ArrayDeque(fresh.filter { it.kind == Kind.ARTIST_NEW })
        // Racimos por semilla: cada favorita va seguida de lo que salió de su radio.
        val clusters = fresh.filter { it.kind == Kind.DISCOVERY }.groupBy { it.seed }
            .mapValues { ArrayDeque(it.value) }.toMutableMap()

        // Dosis de lo nuevo según cuánto descubres tú (entre 1 de cada 5 y algo más de la mitad).
        val newTarget = (SESSION_SIZE * profile.explorationRate).roundToInt()
        val heavyQ = ArrayDeque(heavy.filter { p -> seeds.none { it.item.mediaId == p.item.mediaId } })
        val throwQ = ArrayDeque(throwback)
        val ordered = ArrayList<Pick>()
        var newCount = 0
        var round = 0
        while (ordered.size < SESSION_SIZE * 2 && (heavyQ.isNotEmpty() || seeds.size > round || clusters.values.any { it.isNotEmpty() })) {
            val seed = seeds.getOrNull(round)
            // Favoritas: la semilla y otras dos.
            if (seed != null) ordered += seed
            repeat(if (seed != null) 2 else 3) { heavyQ.removeFirstOrNull()?.let { ordered += it } }
            // Su racimo de descubrimientos (o el más grande que quede).
            val clusterKey = seed?.item?.mediaMetadata?.title?.toString()
            val cluster = clusters[clusterKey]?.takeIf { it.isNotEmpty() } ?: clusters.values.maxByOrNull { it.size }
            val wantNew = newCount < newTarget
            if (wantNew && cluster != null) repeat(3) { cluster.removeFirstOrNull()?.let { ordered += it; newCount++ } }
            // Alternan nuevas de tus artistas y recuerdos.
            if (round % 2 == 0 && artistNew.isNotEmpty() && newCount < newTarget) {
                repeat(2) { artistNew.removeFirstOrNull()?.let { ordered += it; newCount++ } }
            } else {
                repeat(3) { throwQ.removeFirstOrNull()?.let { ordered += it } }
            }
            round++
            if (round > 20) break
        }
        DjSet(diversify(ordered))
    }

    /**
     * Más como [seed] (te gustó o la escuchaste entera): su radio puntuada, para meterla en la
     * sesión justo después. Sin perfil, la radio tal cual sin relleno.
     */
    suspend fun moreLike(seed: MediaItem, profile: TasteProfile?, exclude: Set<String>, count: Int = 3): List<Pick> =
        withContext(Dispatchers.IO) {
            val title = seed.mediaMetadata.title?.toString().orEmpty()
            scoreRadios(listOf(seed to radioOf(seed.mediaId)), profile, exclude, newOnly = true)
                .take(count)
                .map { it.copy(kind = Kind.DISCOVERY, seed = title, reasonResolver = { appText(R.string.dj_reason_more_like, title) }) }
        }

    // ── Petición ─────────────────────────────────────────────────────────────────

    /**
     * Sesión a partir de una petición («algo para entrenar», «pon Peso Pluma»). Los resultados se
     * reordenan por tu gusto (primero artistas que escuchas, fuera lo que saltas y el relleno) y
     * los descubrimientos salen de la radio de los dos resultados que más encajan contigo.
     * Si la petición nombra a un artista, ése puede repetirse (alternando con otros).
     */
    suspend fun buildFromRequest(query: String, results: List<SongItem>, profile: TasteProfile? = null): DjSet =
        withContext(Dispatchers.IO) {
            // live broadcasts never go in the DJ's queue: they have no end to mix out of
            val pool = results.filterNot(::isLiveLike)
            if (pool.isEmpty()) return@withContext DjSet.EMPTY
            val asked = DjText.normalize(query)
            val n = pool.size.toDouble()
            val ranked = pool.withIndex().mapNotNull { (i, song) ->
                val artist = song.artists.joinToString { it.name }
                val keys = DjText.artistKeys(artist)
                val variant = DjText.variantOf(song.title)
                if (variant != null && profile?.likesVariant(variant) != true && !asked.contains(variant)) return@mapNotNull null
                var score = 2.0 * (n - i) / n
                if (profile != null) {
                    score += 1.2 * soft(profile.artistAffinity(keys)) - 3.0 * profile.artistSkipRatio(keys) -
                        2.0 * profile.songSkips(song.id)
                }
                song to score
            }.sortedByDescending { it.second }.map { it.first }.ifEmpty { pool }

            val requested = ranked.map { Pick(it.toMediaItem(), Kind.REQUEST, reasonResolver = { appText(R.string.dj_reason_requested) }) }
            val focus = requested.flatMapTo(HashSet()) { artistKeys(it.item) }.filterTo(HashSet()) { it.length > 2 && asked.contains(it) }
            val exclude = results.mapTo(HashSet()) { it.id }
            val seeds = requested.take(2).map { it.item }
            val radios = coroutineScope { seeds.map { s -> async { s to radioOf(s.mediaId) } }.awaitAll() }
            // En una petición sí valen canciones que ya conoces: sólo se filtra el relleno y lo que saltas.
            val discovery = scoreRadios(radios, profile, exclude, newOnly = false)
                .map { pick ->
                    val s = pick.seed
                    pick.copy(
                        kind = Kind.DISCOVERY,
                        reasonResolver = {
                            if (s != null) appText(R.string.dj_reason_request_discovery_seed, s)
                            else appText(R.string.dj_reason_request_discovery)
                        },
                    )
                }
            val ordered = ArrayList<Pick>()
            val req = ArrayDeque(requested)
            val disc = ArrayDeque(discovery)
            while (req.isNotEmpty() || disc.isNotEmpty()) {
                repeat(4) { req.removeFirstOrNull()?.let { ordered += it } }
                repeat(3) { disc.removeFirstOrNull()?.let { ordered += it } }
            }
            val picked = diversify(ordered, minGap = 4, focus = focus, limit = 30)
            // Si la variedad dejó casi nada (búsqueda de un solo artista sin radio), mejor algo que nada.
            DjSet(picked.ifEmpty { requested.take(1) })
        }

    // ── Vibras ──────────────────────────────────────────────────────────────────

    private val LIVE_TITLE = Regex("24/7|live ?stream|\\blive\\b|en vivo|en directo|прямой эфир|в эфире|онлайн|canlı|canli|\uD83D\uDD34", RegexOption.IGNORE_CASE)

    /** Palabras que no dicen nada de la música que se quiere (en los 5 idiomas de la app). */
    private val EMPTY_WORDS = setOf(
        // ES
        "vibra", "vibras", "elige", "eligeme", "ponme", "pon", "quiero", "algo", "para", "esta",
        "este", "estos", "estas", "noche", "dia", "tarde", "manana", "musica", "canciones", "cancion", "mezcla",
        "sesion", "lista", "como", "una", "unos", "unas", "tus", "mis", "con", "sin", "que",
        // EN
        "vibe", "vibes", "the", "for", "some", "music", "songs", "song", "tonight", "your", "pick", "play",
        "want", "something", "this", "that", "night", "morning", "afternoon", "today", "with", "without", "like",
        "mix", "session", "playlist",
        // RU
        "вайб", "музыка", "песни", "песня", "поставь", "включи", "выбери", "хочу", "чтото", "что", "для",
        "этот", "эту", "эти", "ночь", "утро", "день", "вечер", "микс", "сессия", "плейлист", "список", "мои", "твои",
        // DE
        "musik", "lied", "lieder", "spiel", "spiele", "wähl", "wähle", "will", "etwas", "für", "diese", "diesen",
        "nacht", "morgen", "abend", "heute", "stimmung", "sitzung", "liste", "deine", "meine", "mit", "ohne",
        // AZ
        "mahnı", "mahnılar", "mahni", "mahnilar", "musiqi", "qoş", "qos", "seç", "sec", "istəyirəm", "isteyirem",
        "nəsə", "nese", "üçün", "ucun", "gecə", "gece", "səhər", "seher", "axşam", "axsam", "bugün", "siyahı", "siyahi",
        "miks", "mənim", "sənin",
    )

    /** Palabras con contenido de la petición, sin tildes. */
    fun requestWords(text: String): Set<String> =
        DjText.normalize(text).split(Regex("[^\\p{L}\\p{N}]+")).filter { it.length >= 4 && it !in EMPTY_WORDS }.toSet()

    /**
     * La canción sólo «encaja» porque su título repite palabras de la petición (pides «tu vibra» y
     * sale una canción que se llama «Vibra»). Si la palabra está en el artista, sí vale: «pon Peso Pluma».
     */
    private fun literalMatch(song: SongItem, words: Set<String>): Boolean {
        if (words.isEmpty()) return false
        val title = DjText.normalize(song.title)
        val artist = DjText.normalize(song.artists.joinToString(" ") { it.name })
        return words.any { title.contains(it) && !artist.contains(it) }
    }

    /** Canciones de las playlists que mejor encajan con [query]: traen el ambiente, no el texto. */
    private suspend fun vibeSongs(query: String): List<SongItem> = coroutineScope {
        val lists = listOf(SearchFilter.FILTER_FEATURED_PLAYLIST, SearchFilter.FILTER_COMMUNITY_PLAYLIST)
            .map { f -> async { runCatching { CatalogBackend.search(query, f).getOrNull()?.items.orEmpty() }.getOrDefault(emptyList()) } }
            .awaitAll()
            .flatMap { it.filterIsInstance<PlaylistItem>().take(2) }
            .distinctBy { it.id }
            .take(3)
        val pages = lists.map { pl ->
            async { runCatching { CatalogBackend.playlist(pl.id).getOrNull()?.songs.orEmpty() }.getOrDefault(emptyList()).take(25) }
        }.awaitAll()
        // Intercaladas: una de cada playlist, para no depender de una sola.
        val out = ArrayList<SongItem>()
        for (i in 0 until (pages.maxOfOrNull { it.size } ?: 0)) pages.forEach { page -> page.getOrNull(i)?.let { out += it } }
        out.distinctBy { it.id }
    }

    /**
     * Sesión para una vibra o petición. Antes se buscaban canciones con el texto tal cual y salían
     * títulos o artistas que contenían «vibra». Ahora el ambiente sale de playlists de ese estilo,
     * se quitan las que sólo coinciden por el título, se ordena por tu gusto y se mezclan algunas
     * tuyas de los mismos artistas, para que sean canciones que van contigo.
     */
    suspend fun buildForRequest(request: String, query: String, profile: TasteProfile?): DjSet =
        withContext(Dispatchers.IO) {
            val words = requestWords(request)
            val vibe = vibeSongs(query)
            val songs = runCatching {
                CatalogBackend.search(query, SearchFilter.FILTER_SONG).getOrNull()?.items?.filterIsInstance<SongItem>().orEmpty()
            }.getOrDefault(emptyList())
            val clean = (vibe + songs).distinctBy { it.id }.filterNot { literalMatch(it, words) }
            val set = buildFromRequest(query, clean.ifEmpty { songs }, profile)
            if (profile == null || profile.isEmpty || set.picks.isEmpty()) return@withContext set

            // Tuyas que van con la vibra: de los mismos artistas que trae la sesión.
            val vibeArtists = clean.flatMapTo(HashSet()) { s -> DjText.artistKeys(s.artists.joinToString { it.name }) }
            val inSet = set.picks.mapTo(HashSet()) { it.item.mediaId }
            val mine = profile.songScore.entries.sortedByDescending { it.value }.asSequence()
                .mapNotNull { (id, _) -> profile.songs[id]?.takeIf { id !in inSet && profile.songSkips(id) < 2 } }
                .filter { song -> DjText.artistKeys(song.artists.joinToString { it.name }).any { it in vibeArtists } }
                .take(6)
                .map { Pick(it.toMediaItem(), Kind.FAVORITES, reasonResolver = { appText(R.string.dj_reason_vibe_yours) }) }
                .toList()
            if (mine.isEmpty()) return@withContext set
            val mixed = ArrayList<Pick>(set.picks)
            mine.forEachIndexed { i, pick -> mixed.add(minOf(mixed.size, 2 + i * 4), pick) }
            DjSet(diversify(mixed, limit = 30))
        }

    // ── Lo que dice el DJ ────────────────────────────────────────────────────────

    /** Lo que el DJ debe contar al empezar [block]. Se pasa a Gemini como contexto. */
    fun describe(block: Block, title: String, artist: String, first: Boolean): String {
        val why = when (block.kind) {
            Kind.FAVORITES -> "Ahora vienen canciones que el oyente tiene en repeat."
            Kind.THROWBACK -> "Ahora un regreso al pasado: canciones que el oyente escuchaba mucho y no pone desde hace tiempo."
            Kind.ARTIST_NEW -> "Ahora canciones nuevas para el oyente de artistas que ya le gustan."
            Kind.DISCOVERY -> "Ahora descubrimientos nuevos para el oyente" + (block.seed?.let { ", parecidos a «$it»" } ?: "") + "."
            Kind.REQUEST -> "Seguimos con lo que pidió el oyente."
            Kind.YOURS -> "Suena la propia lista del oyente."
        }
        val fact = block.reason?.let { " Dato real de su historial (úsalo con naturalidad, sin sonar a estadística): $it" }.orEmpty()
        return "$why$fact Cuenta en una frase por qué viene «$title» de $artist, con emoción y cercanía."
    }

    /** Frase de respaldo cuando la IA no responde: también explica el motivo del bloque. */
    fun fallbackLine(block: Block?, title: String, artist: String, username: String, djName: String, first: Boolean): String {
        val hi = if (first) appText(R.string.dj_fb_hi, username.takeIf { it.isNotBlank() }?.let { " $it" } ?: "", djName) else ""
        val body = when (block?.kind) {
            Kind.FAVORITES -> listOf(
                appText(R.string.dj_fb_fav_1, title, artist),
                appText(R.string.dj_fb_fav_2, artist),
            )
            Kind.THROWBACK -> listOf(
                appText(R.string.dj_fb_throw_1, title),
                appText(R.string.dj_fb_throw_2, artist),
            )
            Kind.ARTIST_NEW -> listOf(
                appText(R.string.dj_fb_artist_new_1, artist, title),
                appText(R.string.dj_fb_artist_new_2, artist),
            )
            Kind.DISCOVERY -> listOf(
                block.seed?.let { appText(R.string.dj_fb_disc_1_seed, it, title, artist) }
                    ?: appText(R.string.dj_fb_disc_1, title, artist),
                appText(R.string.dj_fb_disc_2, artist),
            )
            Kind.REQUEST, Kind.YOURS, null -> listOf(
                appText(R.string.dj_fb_req_1, title, artist),
                appText(R.string.dj_fb_req_2, artist),
            )
        }
        return hi + body.random()
    }
}
