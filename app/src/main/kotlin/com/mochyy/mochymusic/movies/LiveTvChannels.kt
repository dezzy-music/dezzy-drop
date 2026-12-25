package com.mochyy.mochymusic.movies

import android.content.Context
import android.content.res.Resources
import android.telephony.TelephonyManager
import com.mochyy.mochymusic.BuildConfig
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.utils.OfflineMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.util.Locale
import java.util.concurrent.TimeUnit

/** one open channel of the iptv-org list; [group] is the list's own category name, in English */
internal data class LiveChannel(val name: String, val quality: String?, val logo: String?, val group: String, val url: String) {
    val groupRes: Int?
        get() = when (group.substringBefore(';')) {
            "Movies" -> R.string.livetv_group_movies
            "Series" -> R.string.livetv_group_series
            "News" -> R.string.livetv_group_news
            "Music" -> R.string.livetv_group_music
            "Kids", "Animation" -> R.string.livetv_group_kids
            "Culture", "Documentary", "Education" -> R.string.livetv_group_culture
            else -> null
        }
}

/** what the person picked the first time; an empty country and language means everything, unfiltered */
internal data class LiveTvChoice(val country: String, val language: String) {
    val everything get() = country.isEmpty() && language.isEmpty()
}

internal class LiveTvLists(val own: List<LiveChannel>, val sameLanguage: List<LiveChannel>)

private val QualityMark = Regex("""\((\d{3,4}p)\)""")
private val LogoMark = Regex("""tvg-logo="([^"]*)"""")
private val GroupMark = Regex("""group-title="([^"]*)"""")
private val NameNotes = Regex("""\s*[\[(][^\])]*[\])]""")

/**
 * Reads an .m3u list. Left out on purpose: channels that only answer when the app pretends to be another site or browser
 * (they carry a referrer or user agent), sports, and plain http, which the app blocks.
 */
internal fun parseLiveChannels(text: String): List<LiveChannel> {
    val out = ArrayList<LiveChannel>()
    var info: String? = null
    var pretends = false
    text.lineSequence().map { it.trim() }.forEach { line ->
        when {
            line.startsWith("#EXTINF") -> {
                info = line
                pretends = "http-referrer=" in line || "http-user-agent=" in line
            }
            line.startsWith("#EXTVLCOPT") -> if ("http-referrer" in line || "http-user-agent" in line) pretends = true
            line.isEmpty() || line.startsWith("#") -> Unit
            else -> {
                val about = info
                info = null
                if (about != null && !pretends && line.startsWith("https://")) {
                    val group = GroupMark.find(about)?.groupValues?.get(1).orEmpty()
                    // the name follows the last quoted value, and may itself have commas
                    val title = about.substring(about.lastIndexOf('"') + 1).substringAfter(',').trim()
                    val name = title.replace(NameNotes, "").trim().ifEmpty { title }
                    if (name.isNotEmpty() && "Sports" !in group) {
                        out += LiveChannel(
                            name = name,
                            quality = QualityMark.find(title)?.groupValues?.get(1),
                            logo = LogoMark.find(about)?.groupValues?.get(1)?.takeIf { it.startsWith("https://") },
                            group = group,
                            url = line,
                        )
                    }
                }
            }
        }
    }
    return out.distinctBy { it.url }.sortedBy { if (it.groupRes == R.string.livetv_group_movies || it.groupRes == R.string.livetv_group_series) 0 else 1 }
}

/** the channels of the country in that language first, then the rest of that language */
internal fun splitLiveChannels(country: List<LiveChannel>, language: List<LiveChannel>?): LiveTvLists {
    if (language == null) return LiveTvLists(country, emptyList())
    val spoken = language.mapTo(HashSet()) { it.url }
    val own = country.filter { it.url in spoken }.ifEmpty { country }
    val shown = own.mapTo(HashSet()) { it.url }
    return LiveTvLists(own, language.filter { it.url !in shown })
}

internal object LiveTv {
    private const val Base = "https://iptv-org.github.io/iptv/"
    private const val FreshMs = 12 * 60 * 60 * 1000L
    private val client by lazy {
        OkHttpClient.Builder().connectTimeout(12, TimeUnit.SECONDS).callTimeout(60, TimeUnit.SECONDS).build()
    }

    private fun prefs(context: Context) = context.getSharedPreferences("live_tv", Context.MODE_PRIVATE)

    fun choice(context: Context): LiveTvChoice? = prefs(context).run {
        if (!contains("country")) null else LiveTvChoice(getString("country", "").orEmpty(), getString("language", "").orEmpty())
    }

    fun save(context: Context, choice: LiveTvChoice) =
        prefs(context).edit().putString("country", choice.country).putString("language", choice.language).apply()

    // the app can speak another language than the phone, so the phone's own settings are what is read here
    private fun phoneLocale(): Locale = Resources.getSystem().configuration.locales[0]

    fun phoneCountry(context: Context): String {
        val phone = context.getSystemService(TelephonyManager::class.java)
        return listOf(phone?.networkCountryIso, phone?.simCountryIso, phoneLocale().country)
            .firstOrNull { it?.length == 2 }?.uppercase(Locale.ROOT) ?: "US"
    }

    fun phoneLanguage(): String = phoneLocale().language

    fun countryName(code: String): String = Locale("", code).getDisplayCountry(Locale.getDefault())

    fun languageName(code: String): String =
        Locale(code).getDisplayLanguage(Locale.getDefault()).replaceFirstChar { it.titlecase(Locale.getDefault()) }

    suspend fun load(context: Context, choice: LiveTvChoice): LiveTvLists = withContext(Dispatchers.IO) {
        if (choice.everything) return@withContext LiveTvLists(parseLiveChannels(read(context, "index").orEmpty()), emptyList())
        val country = parseLiveChannels(read(context, "countries/" + if (choice.country == "GB") "uk" else choice.country.lowercase(Locale.ROOT)).orEmpty())
        val iso3 = runCatching { Locale(choice.language).isO3Language }.getOrNull().orEmpty()
        val language = if (iso3.isEmpty()) null else read(context, "languages/$iso3")?.let(::parseLiveChannels)
        splitLiveChannels(country, language)
    }

    /** null when the list does not have that country or language; an old copy is better than none without internet */
    private fun read(context: Context, name: String): String? {
        val saved = File(File(context.cacheDir, "live_tv").apply { mkdirs() }, name.replace('/', '_') + ".m3u")
        if (saved.isFile && System.currentTimeMillis() - saved.lastModified() < FreshMs) return saved.readText()
        return try {
            if (OfflineMode.isOn) throw IOException("Offline mode")
            val request = Request.Builder().url("$Base$name.m3u").header("User-Agent", "Dezzy/${BuildConfig.VERSION_NAME}").build()
            client.newCall(request).execute().use { answer ->
                if (answer.code == 404) return null
                if (!answer.isSuccessful) throw IOException("HTTP ${answer.code}")
                answer.body.string().also { saved.writeText(it) }
            }
        } catch (e: IOException) {
            if (saved.isFile) saved.readText() else throw e
        }
    }
}
