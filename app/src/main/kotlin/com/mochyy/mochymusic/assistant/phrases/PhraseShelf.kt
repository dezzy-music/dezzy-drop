/*
 * Dezzy Project Original (2026)
 * Dezzy (github.com/dezzy-music)
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.mochyy.mochymusic.assistant.phrases

import android.content.Context
import com.mochyy.mochymusic.assistant.AssistantState
import com.mochyy.mochymusic.assistant.AssistantStore
import com.mochyy.mochymusic.assistant.Taught
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/** Where the phrases come from: what the user taught, then what everybody taught, then what the app was born with. */
object PhraseShelf {
    private const val Server = "https://dezzy-frases.vercel.app"
    private const val DayMs = 24 * 60 * 60 * 1000L
    private const val MaxBook = 1_000_000L
    private const val TaughtMark = "taught#"

    /** in what was heard, says the user taught that phrase */
    const val Learned = "taught"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val busy = Mutex()
    private val http by lazy {
        OkHttpClient.Builder().connectTimeout(10, TimeUnit.SECONDS).callTimeout(20, TimeUnit.SECONDS).build()
    }

    private class Ready(val taught: List<Taught>, val lang: String, val matcher: PhraseMatcher)
    @Volatile private var ready: Ready? = null

    /** the languages it was born knowing orders in */
    val Built = listOf("es", "en")

    suspend fun understand(context: Context, text: String): List<Heard> = withContext(Dispatchers.Default) {
        val state = AssistantStore.load(context)
        val set = ready?.takeIf { it.taught == state.taught && it.lang == spoken(context, state) } ?: build(context, state)
        set.matcher.matchAll(text).mapNotNull { heard ->
            if (!heard.action.startsWith(TaughtMark)) return@mapNotNull heard
            val phrase = set.taught.getOrNull(heard.action.removePrefix(TaughtMark).toIntOrNull() ?: -1) ?: return@mapNotNull null
            Heard(phrase.action, heard.slots + phrase.fixed + (Learned to phrase.text))
        }
    }

    /** the language it is spoken to in, as a short code */
    fun spoken(context: Context, state: AssistantState = AssistantStore.load(context)): String =
        state.lang ?: appLanguage(context).takeIf { it in Built } ?: "en"

    private fun appLanguage(context: Context) = context.resources.configuration.locales[0].language.let { if (it == "in") "id" else it }

    /** the newest book of a language, to show what can be said */
    suspend fun examples(context: Context, lang: String): Phrasebook? = withContext(Dispatchers.IO) { book(context, lang) }

    /** another language or new phrases: the shelf is put together again */
    fun renew() { ready = null }

    private fun build(context: Context, state: AssistantState): Ready {
        val rules = ActionBook.rules(context)
        val lang = spoken(context, state)
        val exact = rules.filterValues { it.confirma }.keys.toMutableSet()
        val own = Phrasebook(phrases = buildMap {
            state.taught.forEachIndexed { index, phrase ->
                put("$TaughtMark$index", listOf(phrase.text))
                if (rules[phrase.action]?.confirma == true) exact += "$TaughtMark$index"
            }
        })
        val langs = (listOf(lang) + Built).distinct()
        val books = listOf(own) + langs.mapNotNull { book(context, it) }
        return Ready(state.taught, lang, PhraseMatcher(books, exact) { plain(it) in Genres }).also { ready = it }
    }

    private fun cached(context: Context, lang: String) = File(context.filesDir, "assistant/book-$lang.json")

    private fun book(context: Context, lang: String): Phrasebook? {
        val born = if (lang in Built) {
            runCatching { context.assets.open("assistant/$lang.json").use { it.readBytes().decodeToString() } }.getOrNull()?.let(Phrasebook::parse)
        } else {
            null
        }
        val fresh = runCatching { cached(context, lang).readText() }.getOrNull()?.let(Phrasebook::parse)
        return if (fresh != null && fresh.version >= (born?.version ?: 0)) fresh else born
    }

    /** once a day at most: brings the new phrases, and sends what the user chose to share */
    fun refresh(context: Context) {
        val app = context.applicationContext
        scope.launch {
            if (!busy.tryLock()) return@launch
            try {
                val state = AssistantStore.load(app)
                val now = System.currentTimeMillis()
                if (now - state.booksAt > DayMs || now < state.booksAt) {
                    val got = (listOf(spoken(app, state)) + Built).distinct().count { fetch(app, it) }
                    if (got > 0) {
                        ready = null
                        AssistantStore.change(app) { it.copy(booksAt = now) }
                    }
                }
                sync(app)
            } finally {
                busy.unlock()
            }
        }
    }

    private fun fetch(context: Context, lang: String): Boolean = runCatching {
        http.newCall(Request.Builder().url("$Server/frases/$lang.json").build()).execute().use { response ->
            if (!response.isSuccessful) return@runCatching false
            val source = response.body?.source() ?: return@runCatching false
            if (source.request(MaxBook + 1)) return@runCatching false
            val text = source.readUtf8()
            if (Phrasebook.parse(text) == null) return@runCatching false
            val target = cached(context, lang)
            target.parentFile?.mkdirs()
            val part = File(target.path + ".part")
            part.writeText(text)
            part.renameTo(target) || (target.delete() && part.renameTo(target))
        }
    }.getOrDefault(false)

    /** what would be sent right now, as text and action */
    fun shareable(context: Context, state: AssistantState): List<Taught> {
        val rules = ActionBook.rules(context)
        return state.taught.filter { it.lang in ShareRules.Languages && ShareRules.canShare(ShareRules.clean(it.text), rules[it.action], it.fixed) }
    }

    /** the switch was moved, or something shared was changed */
    fun syncSoon(context: Context) {
        val app = context.applicationContext
        scope.launch { busy.lock(); try { sync(app) } finally { busy.unlock() } }
    }

    private fun sync(context: Context) {
        val state = AssistantStore.load(context)
        if (state.eraseSent) {
            val gone = send("DELETE", buildJsonObject { put("code", state.code) })
            // a new code, so what comes later can't be tied to what was there
            if (gone) AssistantStore.change(context) { it.copy(eraseSent = false, sentMark = "", sentAt = 0, code = AssistantStore.newCode()) }
            return
        }
        if (!state.share) return
        val list = shareable(context, state)
        val mark = list.joinToString("\n") { "${it.lang}|${it.text}|${it.action}" }.hashCode().toString()
        if (mark == state.sentMark || (list.isEmpty() && state.sentMark.isEmpty())) return
        if (System.currentTimeMillis() - state.sentAt < DayMs && state.sentAt <= System.currentTimeMillis()) return
        // each language is one list that replaces the last, so one that ran out of phrases is sent empty
        val langs = (list.map { it.lang } + state.taught.map { it.lang }).distinct()
        val all = langs.all { lang ->
            send("POST", buildJsonObject {
                put("code", state.code)
                put("lang", lang)
                put("phrases", buildJsonArray {
                    list.filter { it.lang == lang }.take(200).forEach { phrase ->
                        add(JsonObject(mapOf("p" to JsonPrimitive(ShareRules.clean(phrase.text)), "a" to JsonPrimitive(phrase.action))))
                    }
                })
            })
        }
        if (all) AssistantStore.change(context) { it.copy(sentMark = mark, sentAt = System.currentTimeMillis()) }
    }

    private fun send(method: String, body: JsonObject): Boolean = runCatching {
        val request = Request.Builder().url("$Server/api/ensenar")
            .method(method, body.toString().toRequestBody("application/json".toMediaType())).build()
        http.newCall(request).execute().use { it.isSuccessful }
    }.getOrDefault(false)

    private val Genres = setOf(
        "rock", "pop", "rap", "trap", "reggaeton", "regueton", "reggae", "cumbia", "cumbias", "salsa", "bachata", "merengue", "banda", "nortenas",
        "norteno", "corridos", "corridos tumbados", "ranchera", "rancheras", "mariachi", "boleros", "bolero", "balada", "baladas", "jazz", "blues",
        "soul", "funk", "disco", "house", "techno", "electronica", "electronic", "edm", "dance", "trance", "dubstep", "drum and bass", "metal",
        "heavy metal", "punk", "indie", "alternativo", "alternative", "grunge", "folk", "country", "clasica", "musica clasica", "classical", "opera",
        "gospel", "lofi", "lo-fi", "lo fi", "ambient", "k-pop", "kpop", "k pop", "j-pop", "jpop", "r&b", "rnb", "hip hop", "hiphop", "hip-hop",
        "ska", "tango", "flamenco", "samba", "bossa nova", "vallenato", "vallenatos", "musica para dormir", "phonk", "synthwave", "shoegaze",
        "rock en espanol", "latin", "latina", "urbano", "duranguense", "grupera", "gruperas", "dembow", "afrobeats", "amapiano", "drill", "emo",
    )
}
