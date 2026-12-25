// PartyMode.kt: listens now and then for hours and writes down every song that plays, with its hour. The list stays on the phone
// until it is saved as a playlist or thrown away, even if the app closes.

package com.mochyy.mochymusic.recognition

import android.content.Context
import com.mochyy.mochymusic.backend.CatalogBackend
import com.mochyy.mochymusic.db.MusicDatabase
import com.mochyy.mochymusic.models.MediaMetadata
import com.mochyy.mochymusic.models.toMediaMetadata
import com.mochyy.mochymusic.module.catalog.SearchFilter
import com.mochyy.mochymusic.module.catalog.SongItem
import com.mochyy.mochymusic.ui.screens.timemachine.saveAsPlaylist
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import timber.log.Timber
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/** A song of the party, heard at [at] (ms since 1970); [historyId] is its place in the recognition history. */
data class PartySong(val historyId: Long, val at: Long, val title: String, val artist: String, val cover: String?, val videoId: String?) {
    /** The same song heard again, even if the server gives it another version's number. */
    fun sameAs(other: PartySong): Boolean = title.equals(other.title, ignoreCase = true) && artist.equals(other.artist, ignoreCase = true)
}

/** The party going on, or finished and not saved yet ([running] false). It stops by itself at [until]. */
data class Party(val since: Long, val until: Long, val running: Boolean, val songs: List<PartySong> = emptyList())

@Singleton
class PartyMode @Inject internal constructor(
    @ApplicationContext private val context: Context,
    private val database: MusicDatabase,
    private val search: SongSearch,
) {
    private val file = File(context.filesDir, "recognize/party.json")
    private val _party = MutableStateFlow(read())
    val party: StateFlow<Party?> = _party.asStateFlow()

    val isRunning: Boolean get() = party.value?.running == true

    fun begin(hours: Int = DefaultHours) {
        val now = System.currentTimeMillis()
        // one that was cut short goes on with the songs it already had
        set(Party(party.value?.since ?: now, now + hours * HourMs, true, party.value?.songs.orEmpty()))
    }

    /** Changes the hour it stops at to [hours] from now. */
    fun last(hours: Int) = change { it.copy(until = System.currentTimeMillis() + hours * HourMs) }

    fun finish() = change { it.copy(running = false) }

    fun forget() = set(null)

    /** Listens until its hour comes or someone stops it. */
    internal suspend fun listen() {
        while (true) {
            val party = party.value ?: return
            if (!party.running) return
            if (System.currentTimeMillis() >= party.until) {
                finish()
                return
            }
            val found = runCatching { hear() }.onFailure {
                if (it is kotlinx.coroutines.CancellationException) throw it
                Timber.tag("Recognize").w(it, "the party couldn't listen this time")
            }.getOrNull()
            val fresh = found != null && _party.value?.songs?.lastOrNull()?.sameAs(found) != true
            if (found != null && fresh) {
                val heard = found.copy(historyId = search.rememberQuietly(found))
                change { it.copy(songs = it.songs + heard) }
            }
            // a song lasts minutes: no need to listen again at once after knowing one
            delay(if (found != null) AfterFoundMs else AfterNothingMs)
        }
    }

    private suspend fun hear(): PartySong? = coroutineScope {
        val tap = SoundTap()
        val listening = launch { tap.listen(null, SampleMs) {} }
        listening.join()
        val sound = tap.take(SampleMs)
        listening.cancelAndJoin()
        if (SoundCleaner.isSilent(sound.samples)) return@coroutineScope null
        var answer: SearchAnswer? = search.onPhone(sound)
        if (answer == null) {
            for (treatment in listOf(Treatment(SampleMs, clean = true), Treatment(SampleMs))) {
                answer = search.onServer(sound, treatment)
                if (answer !is SearchAnswer.NoMatch) break
            }
        }
        val result = (answer as? SearchAnswer.Found)?.result ?: return@coroutineScope null
        lastHeard = result
        PartySong(-1, System.currentTimeMillis(), result.title, result.artist, result.coverArtHqUrl ?: result.coverArtUrl, result.youtubeVideoId)
    }

    @Volatile
    private var lastHeard: com.music.shazamkit.models.RecognitionResult? = null

    private suspend fun SongSearch.rememberQuietly(song: PartySong): Long =
        lastHeard?.takeIf { it.title == song.title }?.let { runCatching { remember(it) }.getOrNull() } ?: -1

    /** Saves the songs as a playlist called [name] and ends the party. Gives how many it could save, 0 when it couldn't. */
    suspend fun save(name: String): Int = withContext(Dispatchers.IO) {
        val songs = party.value?.songs.orEmpty()
        val ids = LinkedHashSet<String>()
        val fresh = ArrayList<MediaMetadata>()
        for (song in songs) {
            val own = song.videoId?.let { id -> database.getSongsByIds(listOf(id)).firstOrNull() }
            if (own != null) {
                ids += own.id
                continue
            }
            val item = findSong(song.title, song.artist) ?: continue
            if (ids.add(item.id)) fresh += item.toMediaMetadata()
        }
        if (ids.isEmpty() || !saveAsPlaylist(database, name, ids.toList(), fresh)) return@withContext 0
        forget()
        ids.size
    }

    // the songs can change from the screen and from the loop at once
    private fun change(edit: (Party) -> Party) {
        synchronized(file) { _party.value?.let { set(edit(it)) } }
    }

    private fun set(party: Party?) {
        _party.update { party }
        runCatching {
            if (party == null) {
                file.delete()
                return
            }
            file.parentFile?.mkdirs()
            val songs = JSONArray()
            party.songs.forEach {
                songs.put(
                    JSONObject().put("id", it.historyId).put("at", it.at).put("title", it.title).put("artist", it.artist)
                        .putOpt("cover", it.cover).putOpt("video", it.videoId),
                )
            }
            file.writeText(JSONObject().put("since", party.since).put("until", party.until).put("songs", songs).toString())
        }.onFailure { Timber.tag("Recognize").w(it, "couldn't keep the party") }
    }

    // after a restart nothing is listening, so what is read is a party waiting to be saved or gone on with
    private fun read(): Party? = runCatching {
        if (!file.exists()) return null
        val json = JSONObject(file.readText())
        val list = json.getJSONArray("songs")
        Party(
            json.getLong("since"),
            json.getLong("until"),
            running = false,
            songs = List(list.length()) { i ->
                list.getJSONObject(i).run {
                    PartySong(getLong("id"), getLong("at"), getString("title"), getString("artist"), optString("cover").ifEmpty { null }, optString("video").ifEmpty { null })
                }
            },
        )
    }.getOrNull()

    companion object {
        const val DefaultHours = 3
        private const val HourMs = 3_600_000L
        private const val SampleMs = 10_000L
        private const val AfterFoundMs = 45_000L
        private const val AfterNothingMs = 12_000L
    }
}

/** The song itself (not its video) for a title and an artist, or null. */
internal suspend fun findSong(title: String, artist: String): SongItem? =
    CatalogBackend.search("$title $artist", SearchFilter.FILTER_SONG).getOrNull()?.items?.filterIsInstance<SongItem>()?.firstOrNull()
