// DjModels.kt: the 3D characters the DJ can wear: the list that comes with the app, the ones already downloaded and the one in use

package com.mochyy.mochymusic.dj

import android.content.Context
import android.net.Uri
import android.util.Base64
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import timber.log.Timber
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext

/** one character of the catalogue; [bytes] is 0 when its size is not known */
data class DjModel(
    val id: String,
    val name: String,
    val author: String,
    val group: String,
    val url: String,
    val bytes: Long,
    val license: String,
    val page: String,
) {
    /** its photo in the booth, inside the app */
    val photo: String get() = "file:///android_asset/dj3d/modelos/$id.webp"
}

enum class DjModelError { NETWORK, SPACE, BROKEN }

data class DjModelsState(
    /** "skull", "ella" or "el" come with the app; anything else is a file on the phone */
    val active: String = DjModels.Skull,
    val downloaded: Set<String> = emptySet(),
    /** downloads going on, from 0 to 1; below 0 while the size is unknown */
    val progress: Map<String, Float> = emptyMap(),
    val error: DjModelError? = null,
    /** goes up each time new pictures of the DJ are saved */
    val portrait: Int = 0,
)

object DjModels {
    const val Skull = "skull"

    /** the person's own .vrm file */
    const val Mine = "mio"

    private const val MaxBytes = 100L * 1024 * 1024
    private const val SpareBytes = 50L * 1024 * 1024
    private val Drawn = setOf("ella", "el")
    private val SafeId = Regex("[A-Za-z0-9_-]{1,80}")

    /** other doors to the same file, for when one is down */
    private val IpfsDoors = listOf("https://gateway.pinata.cloud/ipfs/", "https://ipfs.io/ipfs/", "https://dweb.link/ipfs/")

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val jobs = HashMap<String, Job>()

    /** closing the call is what stops a stuck read when the person cancels */
    private val calls = ConcurrentHashMap<String, Call>()
    private val _state = MutableStateFlow(DjModelsState())
    val state: StateFlow<DjModelsState> = _state.asStateFlow()

    @Volatile private var ready = false
    @Volatile private var wanted: String? = null
    @Volatile private var list: List<DjModel>? = null

    private val http by lazy {
        OkHttpClient.Builder().connectTimeout(20, TimeUnit.SECONDS).readTimeout(60, TimeUnit.SECONDS).build()
    }

    private fun root(context: Context) = File(context.filesDir, "dj3d")
    private fun folder(context: Context) = File(root(context), "modelos").apply { mkdirs() }
    private fun marker(context: Context) = File(root(context), "activo.txt")
    private fun file(context: Context, id: String) = File(folder(context), "$id.vrm")
    private fun isFile(id: String) = id != Skull && id !in Drawn

    /** Reads what is on the phone. Cheap after the first time. */
    @Synchronized
    fun load(context: Context) {
        if (ready) return
        val dir = folder(context)
        dir.listFiles()?.forEach { if (it.extension == "tmp") it.delete() }
        // before there was a catalogue the person's own file lived one folder up
        val old = File(root(context), "personaje.vrm")
        val moved = old.isFile && old.renameTo(file(context, Mine))
        val saved = runCatching { marker(context).readText().trim() }.getOrNull()?.takeIf { SafeId.matches(it) }
        val have = dir.listFiles()?.filter { it.extension == "vrm" }?.map { it.nameWithoutExtension }?.toSet().orEmpty()
        val active = when {
            moved -> Mine
            saved == null || (isFile(saved) && saved !in have) -> Skull
            else -> saved
        }
        _state.update { it.copy(active = active, downloaded = have) }
        ready = true
        if (moved) saveMarker(context, active)
    }

    private fun saveMarker(context: Context, id: String) {
        runCatching {
            root(context).mkdirs()
            marker(context).writeText(id)
        }.onFailure { Timber.w(it, "dj model marker") }
    }

    /** the catalogue; read from the app's own files, so call it off the main thread */
    fun catalogue(context: Context): List<DjModel> = list ?: run {
        val text = context.assets.open("dj3d/modelos.json").bufferedReader().use { it.readText() }
        val rows = JSONArray(text)
        List(rows.length()) { i ->
            val o = rows.getJSONObject(i)
            DjModel(
                id = o.getString("i"), name = o.getString("n"), author = o.getString("a"), group = o.getString("g"),
                url = o.optString("u"), bytes = o.optLong("b"), license = o.optString("l", "CC0"), page = o.optString("p"),
            )
        }.also { list = it }
    }

    fun use(context: Context, id: String) {
        load(context)
        if (isFile(id) && !file(context, id).isFile) return
        wanted = null
        _state.update { it.copy(active = id, error = null) }
        saveMarker(context, id)
    }

    fun clearError() = _state.update { it.copy(error = null) }

    // ---- what the booth asks for ----

    /** The downloaded file to show, or null for one of the DJs inside the app. */
    fun activeFile(context: Context): File? {
        load(context)
        val id = _state.value.active
        return if (isFile(id)) file(context, id).takeIf { it.isFile } else null
    }

    /** the path inside the app of the built-in DJ, for the one the page has picked ([page]) */
    fun builtIn(context: Context, page: String?): String {
        load(context)
        // the first time after updating, the DJ picked in the booth before the catalogue existed stays
        if (page in Drawn && !marker(context).isFile) pagePicked(context, page)
        return if (_state.value.active != Skull && page in Drawn) "dj3d/lib/personaje.vrm" else "dj3d/lib/skull.vrm"
    }

    /** the page changed to a built-in DJ by itself */
    fun pagePicked(context: Context, page: String?) = use(context, page?.takeIf { it in Drawn } ?: Skull)

    /** The booth could not open the file in use: back to a built-in one. True when there was one to drop. */
    fun dropBroken(context: Context): Boolean {
        val id = _state.value.active
        if (!isFile(id)) return false
        use(context, Skull)
        // a file of the person's own that can't be opened would only fail again
        if (id == Mine) delete(context, id)
        return true
    }

    // ---- getting them ----

    /** Downloads [model] and puts it on when it is done, unless something else was picked meanwhile. */
    @Synchronized
    fun download(context: Context, model: DjModel) {
        val app = context.applicationContext
        load(app)
        wanted = model.id
        if (jobs[model.id]?.isActive == true) return
        _state.update { it.copy(progress = it.progress + (model.id to if (model.bytes > 0) 0f else -1f), error = null) }
        jobs[model.id] = scope.launch {
            val failure = try {
                fetch(app, model)
                null
            } catch (e: kotlinx.coroutines.CancellationException) {
                _state.update { it.copy(progress = it.progress - model.id) }
                throw e
            } catch (e: NoSpace) {
                DjModelError.SPACE
            } catch (e: NotAModel) {
                DjModelError.BROKEN
            } catch (e: Exception) {
                Timber.w(e, "dj model download")
                DjModelError.NETWORK
            }
            _state.update {
                it.copy(
                    progress = it.progress - model.id,
                    downloaded = if (failure == null) it.downloaded + model.id else it.downloaded,
                    error = failure ?: it.error,
                )
            }
            if (failure == null && wanted == model.id) use(app, model.id)
        }
    }

    @Synchronized
    fun cancel(id: String) {
        if (wanted == id) wanted = null
        jobs.remove(id)?.cancel()
        calls.remove(id)?.cancel()
    }

    fun delete(context: Context, id: String) {
        if (!isFile(id) || _state.value.active == id) return
        file(context, id).delete()
        _state.update { it.copy(downloaded = it.downloaded - id) }
    }

    private class NoSpace : IOException("no space")
    private class NotAModel : IOException("not a vrm")

    private suspend fun fetch(context: Context, model: DjModel) {
        val door = IpfsDoors.first()
        val urls = if (model.url.startsWith(door)) IpfsDoors.map { it + model.url.removePrefix(door) } else listOf(model.url)
        var last: Exception = IOException("no address")
        for (url in urls) {
            coroutineContext.ensureActive()
            try {
                val call = http.newCall(Request.Builder().url(url).build())
                calls[model.id] = call
                try {
                    call.execute().use { response ->
                        if (!response.isSuccessful) throw IOException("http ${response.code}")
                        val total = response.body.contentLength().takeIf { it > 0 } ?: model.bytes
                        save(context, model.id, response.body.byteStream(), total) { done ->
                            if (total > 0) _state.update { it.copy(progress = it.progress + (model.id to (done.toFloat() / total).coerceIn(0f, 1f))) }
                        }
                    }
                    return
                } finally {
                    calls.remove(model.id, call)
                }
            } catch (e: NoSpace) {
                throw e
            } catch (e: Exception) {
                coroutineContext.ensureActive()
                last = e
            }
        }
        throw last
    }

    /** Copies a .vrm (a glTF file, at most 100 MB) next to the others; the old one stays until the new one is complete. */
    private suspend fun save(context: Context, id: String, input: InputStream, total: Long, onStep: (Long) -> Unit) {
        if (total > MaxBytes) throw NotAModel()
        if (folder(context).usableSpace < total + SpareBytes) throw NoSpace()
        val temp = File(folder(context), "$id.tmp")
        try {
            var done = 0L
            var told = 0L
            temp.outputStream().use { out ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    coroutineContext.ensureActive()
                    val n = input.read(buffer)
                    if (n < 0) break
                    out.write(buffer, 0, n)
                    done += n
                    if (done > MaxBytes) throw NotAModel()
                    if (done - told > 100_000) {
                        told = done
                        onStep(done)
                    }
                }
            }
            if (!looksWhole(temp, done)) throw NotAModel()
            val target = file(context, id)
            target.delete()
            if (!temp.renameTo(target)) throw IOException("rename")
        } finally {
            temp.delete()
        }
    }

    /** a glTF file says at the start what it is and how long it must be */
    private fun looksWhole(file: File, size: Long): Boolean {
        val head = ByteArray(12)
        if (file.inputStream().use { it.read(head) } != 12) return false
        if (String(head, 0, 4, Charsets.ISO_8859_1) != "glTF") return false
        val declared = (0..3).fold(0L) { sum, i -> sum or ((head[8 + i].toLong() and 0xff) shl (8 * i)) }
        return size >= declared
    }

    /** Keeps the person's own file and puts it on. False when it is not a .vrm or does not fit. */
    suspend fun importMine(context: Context, uri: Uri): Boolean {
        load(context)
        return try {
            val input = context.contentResolver.openInputStream(uri) ?: throw IOException("closed")
            input.use { save(context, Mine, it, 0L) {} }
            // the pictures of an earlier file of theirs are not of this one
            File(portraits(context), "id.txt").delete()
            _state.update { it.copy(downloaded = it.downloaded + Mine, portrait = it.portrait + 1) }
            use(context, Mine)
            true
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Timber.w(e, "dj model import")
            _state.update { it.copy(error = if (e is NoSpace) DjModelError.SPACE else DjModelError.BROKEN) }
            false
        }
    }

    // ---- her pictures for Home and the host's player ----

    private fun portraits(context: Context) = File(root(context), "retrato")

    /** the folder with the pictures of the DJ in use, or null when there are none (then the app's own are shown) */
    fun portraitFolder(context: Context): File? {
        load(context)
        val active = _state.value.active
        if (active == Skull) return null
        val dir = portraits(context)
        return dir.takeIf { runCatching { File(it, "id.txt").readText() }.getOrNull() == active }
    }

    /** Saves the pictures the booth took: `{id, con:{…}, loc:{…}}`, each with its layers as webp. */
    fun savePortrait(context: Context, message: JSONObject) {
        val id = message.optString("id")
        if (id != _state.value.active || id == Skull) return
        runCatching {
            val dir = portraits(context).apply { mkdirs() }
            File(dir, "id.txt").delete()
            for (pose in listOf("con", "loc")) {
                val shot = message.getJSONObject(pose)
                for (part in listOf("fondo", "dj", "ojos", "boca1", "boca2")) {
                    val data = shot.getString(part).substringAfter("base64,")
                    File(dir, "${pose}_$part.webp").writeBytes(Base64.decode(data, Base64.DEFAULT))
                }
                File(dir, "$pose.json").writeText(JSONObject().put("cara", shot.getJSONArray("cara")).put("mesa", shot.getDouble("mesa")).toString())
            }
            File(dir, "id.txt").writeText(id)
            _state.update { it.copy(portrait = it.portrait + 1) }
        }.onFailure { Timber.w(it, "dj portrait") }
    }
}
