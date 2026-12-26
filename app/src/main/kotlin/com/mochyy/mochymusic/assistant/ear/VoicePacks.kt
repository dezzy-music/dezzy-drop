/*
 * Dezzy Project Original (2026)
 * Dezzy (github.com/dezzy-music)
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.mochyy.mochymusic.assistant.ear

import android.content.Context
import com.mochyy.mochymusic.assistant.AssistantStore
import com.mochyy.mochymusic.assistant.phrases.PhraseShelf
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import java.util.zip.ZipInputStream
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request

/** One language's voice, made by the Vosk project. Size and md5 come from its own list, so a wrong file is never opened. */
class VoicePack(val lang: String, val file: String, val bytes: Long, val md5: String) {
    val megabytes: Int get() = (bytes / 1_000_000).toInt()
}

sealed interface PackState {
    data object None : PackState
    data class Loading(val share: Float) : PackState
    data object Ready : PackState
    data object Failed : PackState
}

/** The voices the user downloads. They live inside the phone and work with no internet. */
object VoicePacks {
    val All = listOf(
        VoicePack("es", "vosk-model-small-es-0.42", 39817833, "2d5c94f9859a84881a0ef744738ebd31"),
        VoicePack("en", "vosk-model-small-en-us-0.15", 41205931, "09ab50ccd62b674cbaa231b825f9c1cb"),
        VoicePack("pt", "vosk-model-small-pt-0.3", 32453112, "458c69371c5a0b9ab6ee8fa417bf89da"),
        VoicePack("fr", "vosk-model-small-fr-0.22", 42233323, "8873b1234503f6edd55f54bfff31cf3e"),
        VoicePack("de", "vosk-model-small-de-0.15", 46499967, "4f21f92c0897b48287ef8839420608eb"),
        VoicePack("ru", "vosk-model-small-ru-0.22", 46236750, "d1759dc83eb8fd87850129afbd9f4b7b"),
        VoicePack("zh", "vosk-model-small-cn-0.22", 43898754, "d1a8e82933dcc7632667c036b0bb3dbb"),
        VoicePack("hi", "vosk-model-small-hi-0.22", 44458845, "80f1265262c9a8a515f2707498e1b485"),
        VoicePack("ja", "vosk-model-small-ja-0.22", 49704573, "0e3163dd62dfb0d823353718ac3cbf79"),
        VoicePack("ko", "vosk-model-small-ko-0.22", 86914329, "fa8029a173787a159e0e72fe6135f890"),
        VoicePack("tr", "vosk-model-small-tr-0.3", 36855784, "198511631860597639a0ebf779263fcf"),
        VoicePack("vi", "vosk-model-small-vn-0.4", 33656337, "b31b474a1ef75488c5fa575f8e2a1269"),
        VoicePack("ar", "vosk-model-small-ar-0.3", 104351896, "0eb578c0779f85ef039b7ee5bc1b64ed"),
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val jobs = HashMap<String, Job>()
    private val flow = MutableStateFlow<Map<String, PackState>>(emptyMap())
    val states: StateFlow<Map<String, PackState>> = flow.asStateFlow()
    private val http by lazy { OkHttpClient.Builder().connectTimeout(15, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS).build() }

    private fun root(context: Context) = File(context.filesDir, "assistant/voices")
    private fun home(context: Context, lang: String) = File(root(context), lang)
    private fun mark(context: Context, lang: String) = File(home(context, lang), ".ready")

    /** where the voice is, or null while it isn't there whole */
    fun folder(context: Context, lang: String): File? = home(context, lang).takeIf { mark(context, lang).exists() }

    /** the voice to use: the spoken language's, and if there's none, one the user did download */
    fun current(context: Context): String? {
        val spoken = PhraseShelf.spoken(context)
        return if (folder(context, spoken) != null) spoken
        else if (AssistantStore.load(context).lang == null) PhraseShelf.Built.firstOrNull { folder(context, it) != null } else null
    }

    fun look(context: Context) {
        flow.update { old -> All.associate { pack ->
            pack.lang to (old[pack.lang].takeIf { it is PackState.Loading } ?: if (folder(context, pack.lang) != null) PackState.Ready else PackState.None)
        } }
    }

    private fun set(lang: String, state: PackState) = flow.update { it + (lang to state) }

    @Synchronized
    fun download(context: Context, pack: VoicePack) {
        if (jobs[pack.lang]?.isActive == true) return
        val app = context.applicationContext
        set(pack.lang, PackState.Loading(0f))
        jobs[pack.lang] = scope.launch {
            val zip = File(app.cacheDir, "voice-${pack.lang}.zip")
            var done = false
            try {
                // a cut connection picks up where it was, twice before giving up
                for (attempt in 0 until 3) {
                    if (runCatching { fetch(pack, zip) { coroutineContext.ensureActive() } }.isSuccess) break
                    ensureActive()
                    kotlinx.coroutines.delay(1500)
                }
                if (zip.length() == pack.bytes) {
                    if (md5(zip) == pack.md5) {
                        unzip(zip, home(app, pack.lang), root(app)) { coroutineContext.ensureActive() }
                        mark(app, pack.lang).createNewFile()
                        done = true
                    }
                    zip.delete()
                }
            } catch (e: IOException) {
                timber.log.Timber.tag("Assistant").w(e, "voice pack")
                zip.delete()
            }
            set(pack.lang, if (done) PackState.Ready else PackState.Failed)
        }
    }

    @Synchronized
    fun cancel(context: Context, lang: String) {
        val job = jobs.remove(lang) ?: return
        scope.launch {
            job.cancelAndJoin()
            set(lang, if (folder(context, lang) != null) PackState.Ready else PackState.None)
        }
    }

    fun delete(context: Context, lang: String) {
        mark(context, lang).delete()
        set(lang, PackState.None)
        VoskVoice.forget(lang)
        scope.launch { home(context, lang).deleteRecursively() }
    }

    private fun fetch(pack: VoicePack, zip: File, check: () -> Unit) {
        var have = zip.length()
        if (have > pack.bytes) { zip.delete(); have = 0 }
        if (have == pack.bytes) return
        val request = Request.Builder().url("https://alphacephei.com/vosk/models/${pack.file}.zip")
            .apply { if (have > 0) header("Range", "bytes=$have-") }.build()
        http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("voice pack ${response.code}")
            val resumed = response.code == 206
            RandomAccessFile(zip, "rw").use { out ->
                if (!resumed) { out.setLength(0); have = 0 }
                out.seek(have)
                val source = response.body?.byteStream() ?: throw IOException("empty")
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    check()
                    val read = source.read(buffer)
                    if (read < 0) break
                    out.write(buffer, 0, read)
                    have += read
                    if (have > pack.bytes) throw IOException("bigger than expected")
                    set(pack.lang, PackState.Loading(((have * 100 / pack.bytes) / 100f).coerceAtMost(0.99f)))
                }
            }
            if (have != pack.bytes) throw IOException("cut")
        }
    }

    private fun md5(file: File): String {
        val digest = MessageDigest.getInstance("MD5")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) { val read = input.read(buffer); if (read < 0) break; digest.update(buffer, 0, read) }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun unzip(zip: File, target: File, root: File, check: () -> Unit) {
        val fresh = File(root, target.name + ".new")
        fresh.deleteRecursively()
        fresh.mkdirs()
        val base = fresh.canonicalPath + File.separator
        ZipInputStream(zip.inputStream().buffered()).use { input ->
            while (true) {
                check()
                val entry = input.nextEntry ?: break
                // everything comes inside one folder with the voice's name
                val name = entry.name.substringAfter('/', "")
                if (name.isEmpty()) continue
                val file = File(fresh, name)
                if (!file.canonicalPath.startsWith(base)) throw IOException("path outside")
                if (entry.isDirectory) file.mkdirs() else {
                    file.parentFile?.mkdirs()
                    file.outputStream().use { input.copyTo(it) }
                }
            }
        }
        target.deleteRecursively()
        if (!fresh.renameTo(target)) throw IOException("couldn't move")
    }
}
