/*
 * Dezzy Project Original (2026).
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.mochyy.mochymusic.connect

import android.content.Context
import com.mochyy.mochymusic.db.entities.Song
import com.mochyy.mochymusic.di.ListensEntryPoint
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * Manda a la computadora de la misma persona lo que más escucha, sus me gusta y cada canción que
 * termina. Va por la conexión cifrada de Connect y solo lleva lo que cambió desde el último envío.
 */
object DezzyListens {
    private const val MAX_PLAYS = 6_000
    private const val SONGS_PER_MESSAGE = 250
    private const val EVENTS_PER_SONG = 24

    /** Por aparato conectado: lo último que se le mandó de cada canción. */
    private val sent = HashMap<String, HashMap<String, DezzyProtocol.ListenSong>>()
    private val mutex = Mutex()

    suspend fun sendTo(context: Context, peerId: String) = mutex.withLock {
        val before = sent.getOrPut(peerId) { HashMap() }
        val fresh = withContext(Dispatchers.IO) { collect(context) }.filter { (song, _) -> before[song.id] != song }
        // Un me gusta quitado en una canción sin reproducciones ya no sale de la base: se avisa aparte.
        val gone = if (before.isEmpty()) emptyList() else withContext(Dispatchers.IO) { unliked(context, before.values) }
        for (part in (fresh + gone.map { it to emptyList<LongArray>() }).chunked(SONGS_PER_MESSAGE)) {
            if (DezzyConnect.peers.value.none { it.id == peerId }) return@withLock
            DezzyConnect.send(DezzyProtocol.buildListensMessage(part), to = peerId)
            part.forEach { (song, _) -> before[song.id] = song }
        }
    }

    suspend fun forget(peerId: String) {
        mutex.withLock { sent.remove(peerId) }
    }

    private fun database(context: Context) =
        EntryPointAccessors.fromApplication(context.applicationContext, ListensEntryPoint::class.java).musicDatabase()

    private suspend fun collect(context: Context): List<Pair<DezzyProtocol.ListenSong, List<LongArray>>> {
        val db = database(context)
        val plays = db.recentEvents(MAX_PLAYS).first().groupBy { it.song.id }
        val liked = db.likedSongsByCreateDateAsc().first().filter { it.id !in plays }
        val heard = plays.values.mapNotNull { list ->
            val song = list.first().song
            val events = list.map { longArrayOf(it.event.timestamp.millis(), it.event.playTime / 1000) }
            val row = song.toListen(events.size, events.sumOf { it[1] }, events.maxOf { it[0] }) ?: return@mapNotNull null
            row to events.sortedByDescending { it[0] }.take(EVENTS_PER_SONG)
        }
        return heard + liked.mapNotNull { song ->
            song.toListen(0, 0L, song.song.likedDate?.millis() ?: 0L)?.let { it to emptyList<LongArray>() }
        }
    }

    private suspend fun unliked(
        context: Context,
        before: Collection<DezzyProtocol.ListenSong>,
    ): List<DezzyProtocol.ListenSong> {
        val likedNow = database(context).likedSongsByCreateDateAsc().first().mapTo(HashSet()) { it.id }
        return before.filter { it.liked && it.plays == 0 && it.id !in likedNow }.map { it.copy(liked = false) }
    }

    private fun Song.toListen(plays: Int, secs: Long, last: Long): DezzyProtocol.ListenSong? {
        if (song.isLocal || !DezzyProtocol.isValidVideoId(id) || song.title.isBlank()) return null
        return DezzyProtocol.ListenSong(
            id = id,
            title = song.title,
            artists = artists.joinToString { it.name },
            album = song.albumName,
            thumb = song.thumbnailUrl,
            dur = song.duration,
            plays = plays,
            secs = secs,
            last = last,
            liked = song.liked,
        )
    }

    private fun LocalDateTime.millis(): Long = atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
}
