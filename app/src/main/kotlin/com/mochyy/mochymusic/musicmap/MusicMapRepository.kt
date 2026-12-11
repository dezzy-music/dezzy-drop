/*
 * Dezzy Project Original (2026)
 * Dezzy (github.com/dezzy-music)
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.mochyy.mochymusic.musicmap

import android.content.Context
import android.net.ConnectivityManager
import com.mochyy.mochymusic.constants.ContentCountryKey
import com.mochyy.mochymusic.constants.SYSTEM_DEFAULT
import com.mochyy.mochymusic.utils.dataStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.util.Locale

internal data class SongCountryPresence(
    val country: Country,
    val rank: Int,
    val weekSeries: List<Int?>,
    val consecutiveDays: Int,
    val streamsToday: Long? = null,
)

internal data class WhereSongPlaysSummary(
    val presences: List<SongCountryPresence>,
    val bestCountry: Country?,
    val bestRank: Int?,
    val maxConsecutiveDays: Int,
    val totalStreamsToday: Long?,
    val totalCountriesChecked: Int,
    val usesKworbHistory: Boolean,
)

/**
 * Repositorio del Mapa musical: coordina Apple Music + kworb + respaldo YouTube Music,
 * y la región del usuario sin usar GPS.
 */
internal data class WorldChartState(
    val charts: Map<String, CountryChartBundle> = emptyMap(),
    val loading: Boolean = true,
    val unavailable: Boolean = false,
)

internal object MusicMapRepository {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val state = MutableStateFlow(WorldChartState())
    val worldCharts = state.asStateFlow()
    private var loadingJob: Job? = null
    private var lastSuccess = 0L

    @Synchronized
    fun refreshWorldCharts(context: Context, retry: Boolean = false) {
        if (loadingJob?.isActive == true) return
        if (!retry && lastSuccess != 0L && System.currentTimeMillis() - lastSuccess < 3_600_000L) return
        val app = context.applicationContext
        loadingJob = scope.launch {
            state.value = state.value.copy(loading = true, unavailable = false)
            try {
                val countryCode = resolveUserCountryCode(app)
                val codes = (listOf(countryCode, "MX", "US", "BR", "CO", "AR") + MusicMapCountries.ALL.map { it.code }).distinct()
                val cached = MusicMapCharts.readAllCachedUnified(app, codes)
                if (app.getSystemService(ConnectivityManager::class.java)?.activeNetwork == null) {
                    state.value = WorldChartState(cached, loading = false, unavailable = true)
                    return@launch
                }
                if (cached.isNotEmpty()) state.value = WorldChartState(charts = cached)
                val fresh = MusicMapCharts.loadUnified(app, codes) { partial ->
                    state.value = WorldChartState(charts = cached + partial)
                }
                synchronized(this@MusicMapRepository) {
                    if (fresh.isNotEmpty()) lastSuccess = System.currentTimeMillis()
                }
                state.value = WorldChartState(cached + fresh, loading = false, unavailable = fresh.isEmpty())
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                android.util.Log.w("DezzyMap", "World charts failed: " + chartFailureReason(error))
                state.value = state.value.copy(loading = false, unavailable = true)
            }
        }
    }


    suspend fun resolveUserCountryCode(context: Context): String {
        val pref = runCatching {
            context.dataStore.data.first()[ContentCountryKey]
        }.getOrNull()
        val raw = when {
            !pref.isNullOrBlank() && pref != SYSTEM_DEFAULT -> pref
            else -> Locale.getDefault().country
        }.uppercase()
        return if (MusicMapCountries.find(raw) != null) raw else "US"
    }

    suspend fun loadAllCharts(
        context: Context,
        onPartial: suspend (Map<String, CountryChartBundle>) -> Unit = {},
    ): Map<String, CountryChartBundle> {
        val codes = MusicMapCountries.ALL.map { it.code }
        return MusicMapCharts.loadUnified(context, codes, onPartial)
    }

    /**
     * Busca dónde suena una canción usando:
     *  1. kworb.net (busca artista + título en los tops cargados y abre `track/{id}.html` para
     *     sacar puestos reales por día, días seguidos y reproducciones de hoy sumadas).
     *  2. Si no está en kworb, usa los tops de Apple / YouTube guardados (solo puestos).
     */
    suspend fun whereSongPlays(
        context: Context,
        songId: String,
        artistHint: String = "",
        titleHint: String = "",
    ): WhereSongPlaysSummary = withContext(Dispatchers.IO) {
        val codes = MusicMapCountries.ALL.map { it.code }
        var charts = MusicMapCharts.readAllCachedUnified(context, codes)
        if (charts.isEmpty()) {
            charts = MusicMapCharts.loadUnified(context, codes)
        }

        // Buscar trackId de kworb por artista y título (o si ya venía en un CountryChartBundle)
        var kworbTrackId: String? = null
        var matchedArtist = artistHint
        var matchedTitle = titleHint
        val kworbDailyByCountry = LinkedHashMap<String, KworbDailyEntry>()

        // Revisar caché de kworb de todos los países disponibles en kworb
        val kworbCached = KworbCharts.readAllCachedDaily(context, codes)
        kworbCached.forEach { (code, list) ->
            val hit = list.firstOrNull { k ->
                (matchedArtist.isNotBlank() && matchedTitle.isNotBlank() &&
                    ChartSongMatcher.songsMatch(matchedArtist, matchedTitle, k.artist, k.title)) ||
                    k.trackId == songId
            }
            if (hit != null) {
                kworbDailyByCountry[code] = hit
                if (kworbTrackId == null && hit.trackId.isNotBlank()) kworbTrackId = hit.trackId
            }
        }

        // También buscar en los bundles unificados (Apple / YT / kworb)
        val bundleHits = LinkedHashMap<String, MapChartEntry>()
        charts.forEach { (code, bundle) ->
            val hit = bundle.entries.firstOrNull { e ->
                e.id == songId ||
                    e.youtubeVideoId == songId ||
                    (matchedArtist.isNotBlank() && matchedTitle.isNotBlank() &&
                        ChartSongMatcher.songsMatch(matchedArtist, matchedTitle, e.artist, e.title))
            }
            if (hit != null) {
                bundleHits[code] = hit
                if (matchedArtist.isBlank()) matchedArtist = hit.artist
                if (matchedTitle.isBlank()) matchedTitle = hit.title
                if (kworbTrackId == null && !hit.kworbTrackId.isNullOrBlank()) {
                    kworbTrackId = hit.kworbTrackId
                }
            }
        }

        // Si tenemos trackId de kworb, abrimos su historial real (`track/{id}.html`)
        val trackHistory = kworbTrackId?.let { KworbCharts.loadTrackHistory(context, it) }
        val today = LocalDate.now()

        if (trackHistory != null && trackHistory.byCountry.isNotEmpty()) {
            val presences = ArrayList<SongCountryPresence>()
            trackHistory.byCountry.forEach { (code, days) ->
                if (code == MusicMapCharts.GLOBAL) return@forEach
                val country = MusicMapCountries.find(code) ?: return@forEach
                val latestDay = days.lastOrNull() ?: return@forEach
                val dailyEntry = kworbDailyByCountry[code]
                val series = days.takeLast(7).map { it.rank as Int? }
                val streak = dailyEntry?.days ?: computeTrailingStreak(days)
                presences += SongCountryPresence(
                    country = country,
                    rank = dailyEntry?.rank ?: latestDay.rank,
                    weekSeries = series,
                    consecutiveDays = maxOf(streak, 1),
                    streamsToday = dailyEntry?.streams ?: latestDay.streams.takeIf { it > 0L },
                )
            }
            if (presences.isNotEmpty()) {
                presences.sortBy { it.rank }
                val best = presences.first()
                val sumStreams = presences.mapNotNull { it.streamsToday }.takeIf { it.isNotEmpty() }?.sum()
                return@withContext WhereSongPlaysSummary(
                    presences = presences,
                    bestCountry = best.country,
                    bestRank = best.rank,
                    maxConsecutiveDays = presences.maxOf { it.consecutiveDays },
                    totalStreamsToday = sumStreams,
                    totalCountriesChecked = charts.size.coerceAtLeast(MusicMapCountries.ALL.size),
                    usesKworbHistory = true,
                )
            }
        }

        // Respaldo: usar Apple / YouTube / kworb diario sin página de track
        val presences = ArrayList<SongCountryPresence>()
        bundleHits.forEach { (code, entry) ->
            val country = MusicMapCountries.find(code) ?: return@forEach
            val history = MusicMapCharts.historyByDate(context, code)
            val key = ChartSongMatcher.matchKey(entry.artist, entry.title)
            val series = MusicMapAnalytics.computeSevenDaySeries(key, history, today)
            val streak = entry.kworbDays ?: MusicMapAnalytics.computeConsecutiveDays(key, history, today)
            presences += SongCountryPresence(
                country = country,
                rank = entry.rank,
                weekSeries = series,
                consecutiveDays = maxOf(streak, 1),
                streamsToday = entry.streams,
            )
        }
        presences.sortBy { it.rank }
        val best = presences.firstOrNull()
        val sumStreams = presences.mapNotNull { it.streamsToday }.takeIf { it.isNotEmpty() }?.sum()
        WhereSongPlaysSummary(
            presences = presences,
            bestCountry = best?.country,
            bestRank = best?.rank,
            maxConsecutiveDays = presences.maxOfOrNull { it.consecutiveDays } ?: 0,
            totalStreamsToday = sumStreams,
            totalCountriesChecked = charts.size.coerceAtLeast(MusicMapCountries.ALL.size),
            usesKworbHistory = false,
        )
    }

    private fun computeTrailingStreak(days: List<KworbTrackDay>): Int {
        if (days.isEmpty()) return 0
        var streak = 1
        for (i in days.lastIndex downTo 1) {
            if (days[i].date.minusDays(1) == days[i - 1].date) streak++ else break
        }
        return streak
    }
}
