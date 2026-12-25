package com.mochyy.mochymusic.movies

import android.content.Context
import com.lagradost.cloudstream3.plugins.RepositoryManager
import com.lagradost.cloudstream3.ui.settings.extensions.RepositoryData
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Extensions that come with Dezzy for movies and series. The list is the file `assets/extensiones_incluidas.json`,
 * a JSON array that is empty until the list is given. Each entry looks like this, and only `id` and `enlace` are required:
 *
 *     { "id": "mi-extension",        // short unique text, never changes: it is how "already added once" is remembered
 *       "nombre": "Mi extension",    // name shown if the extension's own manifest has none
 *       "enlace": "https://.../repo.json",   // the repository link, same kind of link a person pastes by hand
 *       "idiomas": ["es", "en"],     // optional
 *       "calidad": "HD",             // optional
 *       "autor": "Alguien",          // optional
 *       "version": "1.0",            // optional
 *       "color": "#E5484D" }         // optional accent, #RRGGBB
 *
 * Each id is added once, on the first start that sees it. After that the person's choice wins: if they turned it
 * off or removed it, it is never added again. On/off is real: off removes the repository from Stream, on adds it back.
 */
internal data class IncludedExtension(
    val id: String,
    val name: String,
    val link: String,
    val languages: List<String>,
    val quality: String?,
    val author: String?,
    val version: String?,
    val colorArgb: Int?,
)

/** a repository's answer to a quick check: [failed] means it did not reply with a valid manifest */
internal data class ExtensionStatus(val failed: Boolean, val millis: Long, val repository: RepositoryData?)

internal object IncludedExtensions {
    private const val ASSET = "extensiones_incluidas.json"
    private const val STATE = "extensiones_incluidas_estado.json"

    fun load(context: Context): List<IncludedExtension> = runCatching {
        val array = JSONArray(context.assets.open(ASSET).bufferedReader().use { it.readText() })
        (0 until array.length()).mapNotNull { i ->
            val o = array.optJSONObject(i) ?: return@mapNotNull null
            val id = o.optString("id").trim().takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            val link = movieRepositoryAddress(o.optString("enlace")) ?: return@mapNotNull null
            IncludedExtension(
                id = id,
                name = o.optString("nombre").trim().ifEmpty { id },
                link = link,
                languages = o.optJSONArray("idiomas")?.let { a -> (0 until a.length()).map { a.optString(it) }.filter { it.isNotBlank() } }.orEmpty(),
                quality = o.optString("calidad").trim().takeIf { it.isNotEmpty() },
                author = o.optString("autor").trim().takeIf { it.isNotEmpty() },
                version = o.optString("version").trim().takeIf { it.isNotEmpty() },
                colorArgb = runCatching { android.graphics.Color.parseColor(o.optString("color")) }.getOrNull(),
            )
        }.distinctBy { it.id }
    }.getOrDefault(emptyList())

    // ---- what the person did: ids already added once, ones they turned off, and whether the first-time card was closed ----
    private class State(val seeded: MutableSet<String>, val off: MutableMap<String, String>, var cardSeen: Boolean)

    private val lock = Any()

    private fun read(context: Context): State = runCatching {
        val o = JSONObject(File(context.filesDir, STATE).readText())
        val off = mutableMapOf<String, String>()
        o.optJSONObject("off")?.let { j -> j.keys().forEach { off[it] = j.optString(it) } }
        State(
            seeded = o.optJSONArray("seeded")?.let { a -> (0 until a.length()).map { a.optString(it) }.toMutableSet() } ?: mutableSetOf(),
            off = off,
            cardSeen = o.optBoolean("cardSeen"),
        )
    }.getOrElse { State(mutableSetOf(), mutableMapOf(), false) }

    private fun write(context: Context, s: State) {
        val o = JSONObject()
            .put("seeded", JSONArray(s.seeded.toList()))
            .put("off", JSONObject(s.off as Map<*, *>))
            .put("cardSeen", s.cardSeen)
        runCatching { File(context.filesDir, STATE).writeText(o.toString()) }
    }

    /** the repository links the person turned off, by link, with the name they had */
    fun turnedOff(context: Context): Map<String, String> = synchronized(lock) { read(context).off.toMap() }

    fun cardSeen(context: Context): Boolean = synchronized(lock) { read(context).cardSeen }

    fun markCardSeen(context: Context) = synchronized(lock) { write(context, read(context).also { it.cardSeen = true }) }

    /** adds every included extension that was never added before; with an empty list it does nothing at all */
    suspend fun seedOnce(context: Context) = withContext(Dispatchers.IO) {
        val list = load(context)
        if (list.isEmpty()) return@withContext
        val state = synchronized(lock) { read(context) }
        for (item in list.filter { it.id !in state.seeded }) {
            val data = readMovieRepository(item.link) ?: RepositoryData(null, item.name, item.link)
            runCatching { installMovieRepository(data) }.onSuccess { state.seeded.add(item.id) }
        }
        synchronized(lock) { write(context, state) }
    }

    /** asks the repository for its manifest, timing the reply */
    suspend fun check(link: String): ExtensionStatus = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        val data = readMovieRepository(link)
        ExtensionStatus(failed = data == null, millis = System.currentTimeMillis() - start, repository = data)
    }

    /** the repositories Stream has now, as saved by Stream itself */
    fun active(): List<RepositoryData> = runCatching { RepositoryManager.getRepositories().toList() }.getOrDefault(emptyList())

    fun isOn(link: String): Boolean = active().any { movieRepositoryAddress(it.url) == link }

    /** off removes the repository (and its downloaded parts) from Stream and remembers it; on adds it back */
    suspend fun setOn(context: Context, link: String, name: String, on: Boolean) = withContext(Dispatchers.IO) {
        if (on) {
            val data = readMovieRepository(link) ?: RepositoryData(null, name, link)
            installMovieRepository(data)
            synchronized(lock) { write(context, read(context).also { it.off.remove(link) }) }
        } else {
            val current = active().firstOrNull { movieRepositoryAddress(it.url) == link }
            synchronized(lock) { write(context, read(context).also { it.off[link] = current?.name ?: name }) }
            if (current != null) RepositoryManager.removeRepository(context, current)
        }
    }

    /** adds a repository the person chose */
    suspend fun add(context: Context, data: RepositoryData) {
        installMovieRepository(data)
        synchronized(lock) { write(context, read(context).also { it.off.remove(data.url) }) }
    }

    /** the catalog of a repository: the plugins its lists name (name, language and authors come from the plugins' own entries) */
    suspend fun catalog(data: RepositoryData): List<com.lagradost.cloudstream3.plugins.SitePlugin> = withContext(Dispatchers.IO) {
        runCatching { RepositoryManager.getRepoPlugins(data)?.map { it.plugin } }.getOrNull().orEmpty()
    }
}
