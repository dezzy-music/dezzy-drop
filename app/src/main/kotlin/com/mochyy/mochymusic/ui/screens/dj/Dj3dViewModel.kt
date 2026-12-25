// Dj3dViewModel.kt: songs, voice and keys for the 3D DJ screen (the page itself is in assets/dj3d)

package com.mochyy.mochymusic.ui.screens.dj

import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.lifecycle.ViewModel
import com.mochyy.mochymusic.constants.DjLanguageKey
import com.mochyy.mochymusic.constants.DjNameKey
import com.mochyy.mochymusic.constants.DjStyleKey
import com.mochyy.mochymusic.constants.DjVoiceKey
import com.mochyy.mochymusic.constants.UsernameKey
import com.mochyy.mochymusic.db.MusicDatabase
import com.mochyy.mochymusic.dj.DjSession
import com.mochyy.mochymusic.dj.DjSetBuilder
import com.mochyy.mochymusic.dj.DjVoice
import com.mochyy.mochymusic.dj.GeminiDjClient
import com.mochyy.mochymusic.dj.TasteProfile
import com.mochyy.mochymusic.i18n.AppLanguage
import com.mochyy.mochymusic.utils.OfflineMode
import com.mochyy.mochymusic.utils.dataStore
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import javax.inject.Inject

/** What the 3D page asks for when a deck needs words. */
class Dj3dVoiceAsk(
    val n: Int,
    val k: String,
    val ia: Boolean,
    val frase: String,
    val titulo: String,
    val artista: String,
    val bpm: Int,
    val genero: String,
    val animo: String,
    /** language of the page (es, en, ru, de, az): the DJ writes in it unless the DJ card says otherwise */
    val idioma: String = "",
)

/**
 * Keeps what the page was told about: the songs it may stream, the voice files it may read.
 * Nothing here logs keys, request texts or stream links.
 */
@HiltViewModel
class Dj3dViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    val session: DjSession,
    private val database: MusicDatabase,
) : ViewModel() {

    private val http: OkHttpClient by lazy {
        OkHttpClient.Builder().connectTimeout(30, TimeUnit.SECONDS).readTimeout(60, TimeUnit.SECONDS).build()
    }

    /** the songs sent to the page, by id: only these can be streamed or have a cover fetched */
    val sent = ConcurrentHashMap<String, MediaItem>()

    /** the voice files by the number the page asked with */
    val voices = ConcurrentHashMap<Int, File>()

    /** every song described so far, kept when the list starts over because one of them may still be playing */
    private val known = ConcurrentHashMap<String, MediaItem>()

    private val pending = ArrayDeque<MediaItem>()
    private var profile: TasteProfile? = null
    private var lastSent: MediaItem? = null
    private val recentLines = ArrayDeque<String>()
    private val voiceDir = File(context.cacheDir, "dj3d_voz")

    suspend fun keys(): Pair<Boolean, Boolean> = withContext(Dispatchers.IO) {
        val guion = DjVoice.geminiKey(context).isNotBlank()
        val voz = DjVoice.provider(context) != DjVoice.FREE && DjVoice.apiKey(context).isNotBlank()
        guion to voz
    }

    /* ---------------- songs ---------------- */

    /** The queue from the current song on, or a session built from your taste when there is no queue. */
    suspend fun firstList(player: Player): JSONArray {
        val queued = withContext(Dispatchers.Main.immediate) {
            val from = player.currentMediaItemIndex.coerceAtLeast(0)
            (from until player.mediaItemCount).map { player.getMediaItemAt(it) }
        }
        // what you are hearing always comes first, whatever the filters below say
        val current = queued.firstOrNull()
        // a new page starts from zero, also when coming back from the DJ settings
        sent.clear()
        voices.clear()
        pending.clear()
        var playable = queued.filter { it.mediaId.isNotBlank() }.distinctBy { it.mediaId }
        if (offline() && playable.isNotEmpty()) {
            // without internet a song that is not on the phone would only leave the deck waiting
            val saved = withContext(Dispatchers.IO) {
                runCatching { database.downloadedSongsByCreateDateAsc().first().mapTo(HashSet()) { it.id } }.getOrDefault(hashSetOf())
            }
            playable = playable.filter { it.mediaId in saved || it.mediaId == current?.mediaId }
        }
        pending.addAll(playable)
        if (pending.isEmpty()) pending.addAll(sessionItems())
        return nextChunk()
    }

    /** More of the same: what is still waiting, then songs close to the last one, then a fresh session. */
    suspend fun more(): JSONArray {
        if (pending.isEmpty()) {
            val seed = lastSent
            val extra = if (seed != null && !offline()) {
                runCatching { DjSetBuilder.moreLike(seed, profile, sent.keys.toSet(), 5).map { it.item } }.getOrDefault(emptyList())
            } else emptyList()
            pending.addAll(extra.ifEmpty { sessionItems() }.filter { !sent.containsKey(it.mediaId) })
        }
        return nextChunk()
    }

    /** The smart mode asks what goes well after the song that is playing: its radio, sorted by your taste. */
    suspend fun similarTo(id: String): JSONArray {
        val seed = known[id] ?: return JSONArray()
        if (offline()) return JSONArray()
        val taste = profile ?: profile()
        val close = runCatching { DjSetBuilder.moreLike(seed, taste, sent.keys.toSet(), 4).map { it.item } }.getOrDefault(emptyList())
        return describe(ArrayDeque(close))
    }

    /** Same search as the old DJ: Gemini turns the words into a search, then the set is built from it. */
    suspend fun forText(text: String): JSONArray {
        pending.clear()
        val p = profile()
        val items = if (offline()) {
            session.offlineSet(p)?.items.orEmpty()
        } else {
            val key = withContext(Dispatchers.IO) { DjVoice.geminiKey(context) }
            val query = if (key.isNotBlank()) {
                GeminiDjClient(http, key).generateSearchQuery(text).getOrNull()?.takeIf { it.isNotBlank() } ?: text
            } else text
            val set = runCatching { DjSetBuilder.buildForRequest(text, query, p) }.getOrNull()
            set?.items?.takeIf { it.isNotEmpty() }
                ?: p?.let { runCatching { DjSetBuilder.buildSession(it) }.getOrNull()?.items }.orEmpty()
        }
        // asking for the same thing twice must bring the same songs again
        sent.clear()
        pending.clear()
        pending.addAll(items.distinctBy { it.mediaId })
        return nextChunk()
    }

    /** the song behind an id the page was told about, also from an earlier list */
    fun songOf(id: String): MediaItem? = sent[id] ?: known[id]

    /** the song the host has on air: the page only shows its cover, the phone's own player plays it */
    fun showing(item: MediaItem) {
        sent[item.mediaId] = item
    }

    private suspend fun sessionItems(): List<MediaItem> {
        val p = profile()
        return if (offline()) {
            session.offlineSet(p)?.items.orEmpty()
        } else {
            p?.let { runCatching { DjSetBuilder.buildSession(it) }.getOrNull()?.items }.orEmpty()
        }
    }

    private suspend fun profile(): TasteProfile? =
        runCatching { TasteProfile.build(database, context) }.getOrNull()?.also { profile = it } ?: profile

    private fun offline(): Boolean = OfflineMode.isOn || !hasInternet()

    private fun hasInternet(): Boolean = try {
        val cm = context.getSystemService(android.net.ConnectivityManager::class.java)
        val caps = cm?.getNetworkCapabilities(cm.activeNetwork)
        caps != null && caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    } catch (e: Exception) {
        false
    }

    /** takes up to 8 waiting songs, remembers them as streamable and describes them for the page */
    private fun nextChunk(): JSONArray = describe(pending)

    private fun describe(waiting: ArrayDeque<MediaItem>): JSONArray {
        val out = JSONArray()
        var taken = 0
        while (taken < 8 && waiting.isNotEmpty()) {
            val item = waiting.removeFirst()
            val id = item.mediaId
            if (id.isBlank() || sent.containsKey(id)) continue
            val meta = item.mediaMetadata
            sent[id] = item
            known[id] = item
            lastSent = item
            taken++
            out.put(
                JSONObject()
                    .put("id", id)
                    .put("n", meta.title?.toString() ?: meta.displayTitle?.toString().orEmpty())
                    .put("ar", meta.artist?.toString().orEmpty())
                    .put("cover", "/cover/" + java.net.URLEncoder.encode(id, "UTF-8").replace("+", "%20"))
                    .put("dur", ((meta.durationMs ?: 0L) / 1000L).toInt()),
            )
        }
        return out
    }

    /** where a song's cover comes from, only for songs the page was told about */
    fun coverUri(id: String): String? {
        val item = sent[id] ?: return null
        return item.mediaMetadata.artworkUri?.toString()
            ?: item.mediaMetadata.extras?.getString("artwork_uri")
    }

    /** the cover bytes and their type, for a song the page was told about; blocking, call it off the main thread */
    fun coverStream(id: String): Pair<String, java.io.InputStream>? {
        val raw = coverUri(id) ?: return null
        val uri = android.net.Uri.parse(raw)
        return when (uri.scheme) {
            "https", "http" -> {
                val response = http.newCall(okhttp3.Request.Builder().url(raw).build()).execute()
                val body = response.body
                if (!response.isSuccessful || body == null) {
                    response.close()
                    null
                } else {
                    (response.header("Content-Type")?.substringBefore(';')?.trim() ?: "image/jpeg") to body.byteStream()
                }
            }
            "content" -> context.contentResolver.openInputStream(uri)?.let { "image/jpeg" to it }
            "file" -> File(uri.path ?: return null)
                .takeIf { it.canonicalPath.startsWith(context.filesDir.canonicalPath) && it.isFile }
                ?.let { "image/jpeg" to it.inputStream() }
            else -> null
        }
    }

    /* ---------------- voice ---------------- */

    /** Words and sound for the page; only the words when the voice is missing or fails, null when there is no Gemini key. */
    suspend fun voice(ask: Dj3dVoiceAsk): JSONObject? = withContext(Dispatchers.IO) {
        val (guion, voz) = keys()
        // offline there is nobody to write or to speak: the page carries on with the music at once
        if (!guion || offline()) return@withContext null
        val prefs = context.dataStore.data.first()
        val djName = prefs[DjNameKey].orEmpty().let { if (it.isNotBlank()) "DJ $it" else "DJ Dezzy" }
        var text = ask.frase.trim()
        if (ask.ia) {
            val moment = buildString {
                append("Momento: ").append(ask.k).append('.')
                if (ask.bpm > 0) append(" BPM ").append(ask.bpm).append('.')
                if (ask.genero.isNotBlank()) append(" Género: ").append(ask.genero).append('.')
                if (ask.animo.isNotBlank()) append(" Ánimo: ").append(ask.animo).append('.')
                append(" Idea base: ").append(ask.frase).append(" Di como máximo 2 frases cortas.")
            }
            val said = GeminiDjClient(http, DjVoice.geminiKey(context)).generateScript(
                djName, prefs[UsernameKey].orEmpty(),
                (prefs[DjLanguageKey] ?: "auto").let {
                    if (it == "auto") ask.idioma.ifBlank { AppLanguage.current.value.take(2) } else it
                },
                ask.titulo, ask.artista, false, moment, prefs[DjStyleKey] ?: "radio",
                recentLines.takeLast(6),
            ).getOrNull()
            if (!said.isNullOrBlank()) text = said.trim()
        }
        if (text.isBlank()) return@withContext null
        val onlyText = JSONObject().put("t", "voz").put("n", ask.n).put("texto", text)
        if (!voz) return@withContext onlyText
        val provider = DjVoice.provider(context)
        val voiceId = DjVoice.voiceFor(provider, prefs[DjVoiceKey])
        val file = File(voiceDir, sha("$text|$provider|$voiceId") + ".mp3")
        if (!(file.exists() && file.length() > 0)) {
            voiceDir.mkdirs()
            val ok = runCatching { DjVoice.synthesize(context, text, file).isSuccess }.getOrDefault(false)
            if (!ok || file.length() == 0L) {
                file.delete()
                return@withContext onlyText
            }
        }
        file.setLastModified(System.currentTimeMillis())
        prune()
        recentLines.addLast(text)
        while (recentLines.size > 6) recentLines.removeFirst()
        voices[ask.n] = file
        voices.keys.filter { it < ask.n - 20 }.forEach { voices.remove(it) }
        JSONObject().put("t", "voz").put("n", ask.n).put("texto", text).put("url", "/voz/${ask.n}")
    }

    private fun prune() {
        val files = voiceDir.listFiles()?.sortedByDescending { it.lastModified() } ?: return
        files.drop(40).forEach { it.delete() }
    }

    private fun sha(s: String): String =
        MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }.take(40)
}
