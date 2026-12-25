/*
 * Dezzy Project Original (2026).
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.mochyy.mochymusic.connect

import android.content.Context
import android.util.AtomicFile
import com.mochyy.mochymusic.movies.installedMovieRepositories
import com.mochyy.mochymusic.movies.readMovieRepository
import com.mochyy.mochymusic.movies.installMovieRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import java.io.File

/**
 * Persists shared `resume` items and `sync` library references received over Dezzy Connect,
 * and exports the phone's current public library lists (podcasts, audiobooks, radio, stream repos)
 * without requiring Hilt injection inside the Connect singletons.
 */
object DezzyConnectStore {
    private val json = Json { ignoreUnknownKeys = true }
    private val _resume = MutableStateFlow<List<DezzyProtocol.ConnectItem>>(emptyList())
    val resume: StateFlow<List<DezzyProtocol.ConnectItem>> = _resume.asStateFlow()

    private val _pendingHandoff = MutableSharedFlow<DezzyProtocol.ConnectItem>(extraBufferCapacity = 8)
    val pendingHandoff: SharedFlow<DezzyProtocol.ConnectItem> = _pendingHandoff.asSharedFlow()

    private val _syncedLibrary = MutableStateFlow(DezzyProtocol.SyncLibrary())
    val syncedLibrary: StateFlow<DezzyProtocol.SyncLibrary> = _syncedLibrary.asStateFlow()

    @Volatile private var loaded = false

    private fun root(context: Context) = File(context.filesDir, "connect").apply { mkdirs() }
    private fun resumeFile(context: Context) = AtomicFile(File(root(context), "resume.json"))
    private fun syncFile(context: Context) = AtomicFile(File(root(context), "synced_library.json"))

    fun ensureLoaded(context: Context) {
        if (loaded) return
        loaded = true
        val app = context.applicationContext
        _resume.value = readJsonObject(resumeFile(app))?.let(DezzyProtocol::parseResumeMessage).orEmpty()
        _syncedLibrary.value = readJsonObject(syncFile(app))?.let(DezzyProtocol::parseSyncMessage)
            ?: DezzyProtocol.SyncLibrary()
    }

    fun mergeResume(context: Context, incoming: List<DezzyProtocol.ConnectItem>) {
        if (incoming.isEmpty()) return
        ensureLoaded(context)
        val merged = DezzyProtocol.mergeResumeLists(_resume.value, incoming)
        _resume.value = merged
        writeJsonObject(resumeFile(context.applicationContext), DezzyProtocol.buildResumeMessage(merged))
    }

    fun recordLocalResume(context: Context, item: DezzyProtocol.ConnectItem) {
        mergeResume(context, listOf(item))
        DezzyConnect.send(DezzyProtocol.buildResumeMessage(_resume.value))
    }

    fun emitHandoff(item: DezzyProtocol.ConnectItem) {
        _pendingHandoff.tryEmit(item)
    }

    /** Merges an incoming `sync` payload (never deletes existing entries). */
    suspend fun applySync(context: Context, remote: DezzyProtocol.SyncLibrary) = withContext(Dispatchers.IO) {
        ensureLoaded(context)
        val merged = DezzyProtocol.mergeSyncLibrary(_syncedLibrary.value, remote)
        _syncedLibrary.value = merged
        writeJsonObject(syncFile(context.applicationContext), DezzyProtocol.buildSyncMessage(merged))

        // Best-effort: register any new valid https:// Dezzy Stream repositories that aren't already present.
        val existingRepos = runCatching { installedMovieRepositories() }.getOrDefault(emptyList()).toSet()
        for (repoUrl in remote.stream) {
            if (repoUrl !in existingRepos) {
                runCatching {
                    val data = readMovieRepository(repoUrl)
                    if (data != null) installMovieRepository(data)
                }
            }
        }
    }

    /** Reads public repo URLs currently installed in CloudStream (never throws). */
    suspend fun exportStreamRepos(): List<String> = withContext(Dispatchers.IO) {
        DezzyProtocol.filterHttpsRepos(runCatching { installedMovieRepositories() }.getOrDefault(emptyList()))
    }

    /**
     * Reads current podcast feed URLs, Internet Archive audiobook IDs, and favorite radio UUIDs
     * directly from their existing JSON stores on disk (read-only).
     */
    suspend fun exportLibrary(context: Context): DezzyProtocol.LinkLibrary = withContext(Dispatchers.IO) {
        val app = context.applicationContext
        val podcasts = readPodcastFeeds(app)
        val audiobooks = readAudiobookIds(app)
        val radio = readRadioFavoriteIds(app)
        val more = podcasts.size > DezzyProtocol.MAX_LIBRARY_ITEMS ||
            audiobooks.size > DezzyProtocol.MAX_LIBRARY_ITEMS ||
            radio.size > DezzyProtocol.MAX_LIBRARY_ITEMS
        DezzyProtocol.LinkLibrary(
            podcasts = podcasts.take(DezzyProtocol.MAX_LIBRARY_ITEMS),
            audiobooks = audiobooks.take(DezzyProtocol.MAX_LIBRARY_ITEMS),
            radio = radio.take(DezzyProtocol.MAX_LIBRARY_ITEMS),
            more = more,
        )
    }

    private fun readPodcastFeeds(context: Context): List<String> {
        val file = File(context.filesDir, "podcasts/library.json")
        if (!file.exists()) return emptyList()
        val obj = runCatching { json.parseToJsonElement(file.readText()).jsonObject }.getOrNull() ?: return emptyList()
        val follows = (obj["follows"] as? JsonArray)
            ?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
            ?.toSet()
            .orEmpty()
        val shows = obj["shows"] as? JsonObject ?: return emptyList()
        val targetKeys = if (follows.isNotEmpty()) follows else shows.keys
        return targetKeys.mapNotNull { id ->
            val show = shows[id] as? JsonObject ?: return@mapNotNull null
            (show["feed"] as? JsonPrimitive)?.contentOrNull?.trim()
                ?.takeIf { DezzyProtocol.isValidHttpsUrl(it) }
        }.distinct()
    }

    private fun readAudiobookIds(context: Context): List<String> {
        val file = File(context.filesDir, "audiobooks/library.json")
        if (!file.exists()) return emptyList()
        val arr = runCatching { json.parseToJsonElement(file.readText()) as? JsonArray }.getOrNull() ?: return emptyList()
        return arr.mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            val direct = (o["archiveId"] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
            if (direct != null) return@mapNotNull direct
            val id = (o["id"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
            id.removePrefix("ia_").takeIf { id.startsWith("ia_") && it.isNotEmpty() }
        }.distinct()
    }

    private fun readRadioFavoriteIds(context: Context): List<String> {
        val file = File(context.filesDir, "radio/library.json")
        if (!file.exists()) return emptyList()
        val obj = runCatching { json.parseToJsonElement(file.readText()).jsonObject }.getOrNull() ?: return emptyList()
        val favs = obj["favorites"] as? JsonArray ?: return emptyList()
        return favs.mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            (o["stationuuid"] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
                ?: (o["id"] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
        }.distinct()
    }

    private fun readJsonObject(file: AtomicFile): JsonObject? = runCatching {
        if (!file.baseFile.exists()) return null
        json.parseToJsonElement(file.readFully().decodeToString()).jsonObject
    }.getOrNull()

    private fun writeJsonObject(file: AtomicFile, obj: JsonObject) {
        runCatching {
            val out = file.startWrite()
            try {
                out.write(obj.toString().toByteArray(Charsets.UTF_8))
                file.finishWrite(out)
            } catch (e: Exception) {
                file.failWrite(out)
                throw e
            }
        }
    }
}
