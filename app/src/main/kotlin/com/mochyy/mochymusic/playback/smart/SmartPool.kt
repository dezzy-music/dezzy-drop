// the new songs that go with each list, found online and kept ready, so the list's screen and the queue show the same ones

package com.mochyy.mochymusic.playback.smart

import android.content.Context
import android.os.SystemClock
import androidx.media3.common.MediaItem
import com.mochyy.mochymusic.backend.CatalogBackend
import com.mochyy.mochymusic.backend.ServiceIntegrationBackend
import com.mochyy.mochymusic.db.MusicDatabase
import com.mochyy.mochymusic.extensions.metadata
import com.mochyy.mochymusic.extensions.toMediaItem
import com.mochyy.mochymusic.models.MediaMetadata
import com.mochyy.mochymusic.module.ServiceIds
import com.mochyy.mochymusic.module.catalog.WatchEndpoint
import com.mochyy.mochymusic.playback.queues.QueueRecommendations
import com.mochyy.mochymusic.playback.queues.YouTubeQueue
import com.mochyy.mochymusic.utils.AiMusicFilter
import com.mochyy.mochymusic.utils.NotRecommended
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.random.Random

internal fun MediaMetadata.toSmartSong() = SmartSong(id, title, artists.map { it.name }, duration, isVideoSong)

internal fun MediaItem.toSmartSong(): SmartSong = metadata?.toSmartSong()
    ?: SmartSong(mediaId, mediaMetadata.title?.toString().orEmpty(), listOf(mediaMetadata.artist?.toString().orEmpty()))

object SmartPool {
    private class Pool {
        val born = SystemClock.elapsedRealtime()
        val answers = ArrayList<SmartAnswer>()
        val items = HashMap<String, MediaItem>()
        val usedSeeds = HashSet<String>()
        val heard = HashSet<String>()
        var askedList = false
    }

    private val pools = HashMap<String, Pool>()
    private val mutex = Mutex()
    private val readyFlow = MutableStateFlow<Map<String, List<MediaItem>>>(emptyMap())

    /** what each list has ready, best first */
    val ready: StateFlow<Map<String, List<MediaItem>>> get() = readyFlow

    /**
     * the best [want] songs for [list] that aren't in [skip]. Asks online only when what's already found runs out,
     * each time with songs of the list it hasn't asked about yet.
     */
    suspend fun take(
        context: Context,
        database: MusicDatabase,
        listId: String,
        list: List<MediaItem>,
        want: Int,
        skip: Set<String> = emptySet(),
        hideExplicit: Boolean = false,
        hideVideos: Boolean = false,
    ): List<MediaItem> = mutex.withLock {
        withContext(Dispatchers.IO) {
            val pool = pools[listId]?.takeIf { SystemClock.elapsedRealtime() - it.born < FreshMs } ?: Pool().also { pools[listId] = it }
            val songs = list.map { it.toSmartSong() }
            // a list on repeat of a few hundred plays must not count for more than the last days
            val recent = runCatching { database.recentEvents(RecentPlays).first().mapTo(HashSet()) { it.song.id } }.getOrDefault(HashSet())
            var found = emptyList<MediaItem>()
            for (round in 0..Rounds) {
                val hidden = NotRecommended.songs + SmartShuffleStore.removed(listId)
                val hideAi = AiMusicFilter.isOn
                val ranked = SmartPicker.rank(pool.answers, songs, hidden, SmartShuffleStore.removedArtists(listId), recent)
                    .mapNotNull { pool.items[it.id] }
                    .filterNot { item ->
                        (hideExplicit && item.metadata?.explicit == true) ||
                            (hideVideos && item.metadata?.isVideoSong == true) ||
                            (hideAi && AiMusicFilter.looksAi(item))
                    }
                readyFlow.update { it + (listId to ranked) }
                found = ranked.filter { it.mediaId !in skip && it.mediaId !in pool.heard }
                if (found.size >= want || round == Rounds) break
                if (!ask(context, database, listId, pool, list, songs)) break
            }
            found.take(want)
        }
    }

    /** it already played, so the next time this list starts it brings others */
    fun heard(listId: String, songId: String) {
        pools[listId]?.heard?.add(songId)
    }

    /** takes a song out of what's ready: it was thrown out, or it's now part of the list */
    fun drop(listId: String, songId: String) {
        readyFlow.update { all -> all + (listId to all[listId].orEmpty().filter { it.mediaId != songId }) }
    }

    // one round of questions, all at once; false when there was nothing left to ask or nobody answered
    private suspend fun ask(
        context: Context,
        database: MusicDatabase,
        listId: String,
        pool: Pool,
        list: List<MediaItem>,
        songs: List<SmartSong>,
    ): Boolean {
        val online = songs.filterNot { it.id.startsWith("LOCAL_") || ':' in it.id }
        val since = System.currentTimeMillis() - FavouritesMs
        val favourites = quietly { database.mostPlayedSongs(since, 100).first().withIndex().associate { (i, song) -> song.id to 8 - i / 13 } }.orEmpty()
        val seeds = SmartPicker.seeds(online, favourites, Seeds, pool.usedSeeds, Random.Default)
        // a list made only of files on the phone still has names the linked service understands
        val named = seeds.ifEmpty { SmartPicker.seeds(songs, favourites, Seeds, pool.usedSeeds, Random.Default) }
        if (named.isEmpty()) return false
        val byId = list.associateBy { it.mediaId }

        val answers = coroutineScope {
            val asked = ArrayList<kotlinx.coroutines.Deferred<Pair<Double, List<MediaItem>>?>>()
            fun source(weight: Double, load: suspend () -> List<MediaItem>?) {
                asked += async { withTimeoutOrNull(AnswerMs) { quietly { load() } }?.takeIf { it.isNotEmpty() }?.let { weight to it } }
            }
            if (!pool.askedList) source(ListRadioWeight) {
                val browseId = database.playlistEntityBlocking(listId)?.browseId?.removePrefix("VL")
                browseId?.let { CatalogBackend.next(WatchEndpoint(playlistId = "RDAMPL$it")).getOrNull()?.items?.map { song -> song.toMediaItem() } }
            }
            if (ServiceIntegrationBackend.isSignedIn(ServiceIds.SPOTIFY)) source(SpotifyWeight) {
                QueueRecommendations.songsLike(context, ServiceIds.SPOTIFY, named.take(5).mapNotNull { byId[it.id]?.metadata })
            }
            for (seed in seeds) {
                source(1.0) { YouTubeQueue(WatchEndpoint(videoId = seed.id, playlistId = "RDAMVM${seed.id}")).getInitialStatus().items }
                source(RelatedWeight) {
                    CatalogBackend.next(WatchEndpoint(videoId = seed.id)).getOrNull()?.relatedEndpoint
                        ?.let { CatalogBackend.related(it).getOrNull()?.songs?.map { song -> song.toMediaItem() } }
                }
            }
            asked.awaitAll().filterNotNull()
        }
        if (answers.isEmpty()) return false
        pool.askedList = true
        named.mapTo(pool.usedSeeds) { it.id }
        for ((weight, items) in answers) {
            pool.answers += SmartAnswer(items.map { it.toSmartSong() }, weight)
            items.forEach { pool.items.putIfAbsent(it.mediaId, it) }
        }
        return true
    }

    private suspend fun <T> quietly(block: suspend () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    private const val Rounds = 3
    private const val Seeds = 6
    private const val RecentPlays = 150
    private const val ListRadioWeight = 2.0
    private const val SpotifyWeight = 2.5
    private const val RelatedWeight = 0.8
    private const val AnswerMs = 15_000L
    private const val FreshMs = 6L * 60 * 60 * 1000
    private const val FavouritesMs = 60L * 24 * 60 * 60 * 1000
}
