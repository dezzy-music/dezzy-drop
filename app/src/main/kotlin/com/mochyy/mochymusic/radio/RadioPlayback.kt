package com.mochyy.mochymusic.radio

import android.content.Context
import android.util.AtomicFile
import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import com.mochyy.mochymusic.playback.PlayerConnection
import com.mochyy.mochymusic.playback.queues.ListQueue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import timber.log.Timber
import java.io.File

private const val RadioPrefix = "radio:"

internal fun String?.isRadioMediaId(): Boolean = this?.startsWith(RadioPrefix) == true
internal val RadioStation.mediaId: String get() = RadioPrefix + id

@Serializable
internal data class RadioTrack(val title: String, val artist: String, val playedAt: Long) {
    val query: String get() = "$title $artist".trim()
}

@Serializable
internal data class RadioLibrary(
    val country: String? = null,
    val favorites: List<RadioStation> = emptyList(),
    val recent: List<RadioStation> = emptyList(),
    val tracks: Map<String, List<RadioTrack>> = emptyMap(),
)

internal object RadioStore {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()
    private val json = Json { ignoreUnknownKeys = true }
    private val libraryState = MutableStateFlow(RadioLibrary())
    private val stationState = MutableStateFlow<RadioStation?>(null)
    private val trackState = MutableStateFlow<RadioTrack?>(null)
    val library = libraryState.asStateFlow()
    val station = stationState.asStateFlow()
    val track = trackState.asStateFlow()
    private var loaded = false

    fun load(context: Context) {
        val app = context.applicationContext
        scope.launch { mutex.withLock { loadLocked(file(app)) } }
    }

    fun setCountry(context: Context, code: String) = update(context) { it.copy(country = code) }

    fun toggleFavorite(context: Context, station: RadioStation) = update(context) { library ->
        val favorites = library.favorites
        library.copy(favorites = if (favorites.any { it.id == station.id }) {
            favorites.filterNot { it.id == station.id }
        } else {
            favorites + station
        })
    }

    fun select(station: RadioStation) {
        trackState.value = null
        stationState.value = station
    }

    fun clearSelection() {
        stationState.value = null
        trackState.value = null
    }

    fun onReady(context: Context, mediaId: String?) {
        val station = stationState.value?.takeIf { it.mediaId == mediaId } ?: return
        update(context) { library ->
            library.copy(recent = (listOf(station) + library.recent.filterNot { it.id == station.id }).take(30))
        }
    }

    fun onIcyTitle(context: Context, mediaId: String?, raw: String) {
        val station = stationState.value?.takeIf { it.mediaId == mediaId } ?: return
        val parts = raw.trim().split(" - ", " – ", limit = 2).map(String::trim)
        val title = parts.last().takeIf { it.isNotBlank() } ?: return
        val artist = if (parts.size == 2) parts.first() else ""
        if (title.equals(station.name, ignoreCase = true)) return
        if (trackState.value?.let { it.title == title && it.artist == artist } == true) return
        val track = RadioTrack(title, artist, System.currentTimeMillis())
        trackState.value = track
        update(context) { library ->
            library.copy(tracks = library.tracks + (station.id to
                (listOf(track) + library.tracks[station.id].orEmpty()).take(30)))
        }
    }

    private fun update(context: Context, transform: (RadioLibrary) -> RadioLibrary) {
        val app = context.applicationContext
        scope.launch {
            mutex.withLock {
                val file = file(app)
                loadLocked(file)
                val next = transform(libraryState.value)
                if (next == libraryState.value) return@withLock
                try {
                    val output = file.startWrite()
                    try {
                        output.write(json.encodeToString(next).encodeToByteArray())
                        file.finishWrite(output)
                    } catch (e: Exception) {
                        file.failWrite(output)
                        throw e
                    }
                } catch (e: Exception) {
                    Timber.w(e, "Could not save radio library")
                }
                libraryState.value = next
            }
        }
    }

    private fun loadLocked(file: AtomicFile) {
        if (loaded) return
        if (file.baseFile.exists()) {
            try {
                libraryState.value = json.decodeFromString(file.readFully().decodeToString())
            } catch (e: Exception) {
                Timber.w(e, "Could not read radio library")
            }
        }
        loaded = true
    }

    private fun file(context: Context) = AtomicFile(File(context.filesDir, "radio/library.json"))
}

internal fun playRadioStation(connection: PlayerConnection, station: RadioStation, stream: RadioStream) {
    val metadata = MediaMetadata.Builder()
        .setTitle(station.name)
        .setArtist(station.location)
        .setArtworkUri(station.logo?.toUri())
        .setIsPlayable(true)
        .build()
    val item = MediaItem.Builder()
        .setMediaId(station.mediaId)
        .setUri(stream.url)
        .setMimeType(if (stream.hls) MimeTypes.APPLICATION_M3U8 else null)
        .setMediaMetadata(metadata)
        .build()
    connection.service.djSession.stop()
    connection.playRadioQueue(station, ListQueue(station.name, listOf(item)))
}
