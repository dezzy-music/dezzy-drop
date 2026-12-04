// ClipsStore.kt: what Dezzy remembers about clips on this phone: the videos already seen, the people hidden,
// what the person asked to see less of, and the songs already recognised (by video id, so a clip is never
// recognised twice). A small file in noBackupFilesDir; no videos are stored, only ids and text.

package com.mochyy.mochymusic.clips

import android.content.Context
import com.mochyy.mochymusic.clips.loops.LoopsRules
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/** the song a clip was recognised as */
data class ClipSong(val title: String, val artist: String, val coverUrl: String?, val youtubeVideoId: String?)

@Singleton
class ClipsStore @Inject constructor(@ApplicationContext context: Context) {
    private val file = File(context.noBackupFilesDir, "clips_state.json")
    private val lock = Mutex()
    private var loaded = false

    private val seen = LinkedHashSet<String>()
    private val hidden = HashSet<String>()
    private val tagPenalty = HashMap<String, Int>()
    private val creatorPenalty = HashMap<String, Int>()
    private val songs = HashMap<String, ClipSong>()

    private suspend fun <T> locked(write: Boolean = false, block: () -> T): T = withContext(Dispatchers.IO) {
        lock.withLock {
            if (!loaded) {
                loaded = true
                runCatching { read() }
            }
            block().also { if (write) runCatching { save() } }
        }
    }

    private fun read() {
        if (!file.exists()) return
        val o = JSONObject(file.readText())
        o.optJSONArray("seen")?.let { for (i in 0 until it.length()) seen += it.getString(i) }
        o.optJSONArray("hidden")?.let { for (i in 0 until it.length()) hidden += it.getString(i) }
        o.optJSONObject("tags")?.let { t -> t.keys().forEach { tagPenalty[it] = t.optInt(it) } }
        o.optJSONObject("creators")?.let { t -> t.keys().forEach { creatorPenalty[it] = t.optInt(it) } }
        o.optJSONObject("songs")?.let { s ->
            s.keys().forEach { id ->
                val song = s.optJSONObject(id) ?: return@forEach
                songs[id] = ClipSong(
                    song.optString("title"),
                    song.optString("artist"),
                    song.optString("cover").ifBlank { null },
                    song.optString("yt").ifBlank { null },
                )
            }
        }
    }

    private fun save() {
        val o = JSONObject()
            .put("seen", JSONArray(LoopsRules.trimSeen(seen.toList())))
            .put("hidden", JSONArray(hidden.toList()))
            .put("tags", JSONObject(tagPenalty as Map<*, *>))
            .put("creators", JSONObject(creatorPenalty as Map<*, *>))
            .put(
                "songs",
                JSONObject().also { out ->
                    songs.forEach { (id, s) ->
                        out.put(id, JSONObject().put("title", s.title).put("artist", s.artist).put("cover", s.coverUrl.orEmpty()).put("yt", s.youtubeVideoId.orEmpty()))
                    }
                },
            )
        val temp = File(file.path + ".tmp")
        temp.writeText(o.toString())
        if (!temp.renameTo(file)) {
            temp.copyTo(file, overwrite = true)
            temp.delete()
        }
    }

    suspend fun seenIds(): Set<String> = locked { seen.toSet() }

    suspend fun markSeen(id: String) = locked(write = true) {
        seen.remove(id)
        seen += id
        while (seen.size > LoopsRules.SeenLimit) seen.remove(seen.first())
    }

    suspend fun hiddenCreators(): Set<String> = locked { hidden.toSet() }

    suspend fun hideCreator(username: String) = locked(write = true) { hidden += username.lowercase() }

    suspend fun penalties(): Pair<Map<String, Int>, Map<String, Int>> = locked { tagPenalty.toMap() to creatorPenalty.toMap() }

    /** "Menos como este": its tags and its creator weigh less from now on */
    suspend fun lessLike(tags: List<String>, username: String) = locked(write = true) {
        tags.map(LoopsRules::normTag).filter { it.isNotEmpty() }.forEach { tagPenalty[it] = (tagPenalty[it] ?: 0) + 1 }
        val key = username.lowercase()
        creatorPenalty[key] = (creatorPenalty[key] ?: 0) + 1
    }

    suspend fun song(videoId: String): ClipSong? = locked { songs[videoId] }

    suspend fun saveSong(videoId: String, song: ClipSong) = locked(write = true) { songs[videoId] = song }
}
