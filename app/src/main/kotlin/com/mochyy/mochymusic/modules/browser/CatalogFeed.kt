package com.mochyy.mochymusic.modules.browser

import android.content.Context
import android.net.Uri
import android.util.AtomicFile
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.modules.ModuleRegistry
import com.mochyy.mochymusic.movies.movieRepositoryAddress
import com.mochyy.mochymusic.modules.security.ModuleUrlGuard
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

data class CatalogSource(val address: String, val enabled: Boolean = true)

@Singleton
class CatalogFeed @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val preferences = context.getSharedPreferences("module_catalog_sources", Context.MODE_PRIVATE)
    private val client = ModuleUrlGuard.buildSandboxedClient(OkHttpClient())
    private val _sources = MutableStateFlow(readSources())
    val sources = _sources.asStateFlow()

    private fun readSources(): List<CatalogSource> {
        val additional = runCatching { JSONArray(preferences.getString("sources", "[]").orEmpty()) }.getOrDefault(JSONArray())
        return listOf(CatalogSource(DefaultUrl, preferences.getBoolean("factory", true))) +
            List(additional.length()) { additional.getString(it) }.map { CatalogSource(it) }
    }

    fun setFactory(enabled: Boolean) {
        preferences.edit().putBoolean("factory", enabled).apply()
        _sources.value = readSources()
    }

    fun add(address: String): Boolean {
        val url = safeUrl(address)?.toString() ?: return false
        if (_sources.value.size >= 12 || _sources.value.any { it.address == url }) return false
        writeAdditional(_sources.value.drop(1).map(CatalogSource::address) + url)
        return true
    }

    fun remove(address: String) {
        writeAdditional(_sources.value.drop(1).map(CatalogSource::address).filterNot { it == address })
    }

    private fun writeAdditional(addresses: List<String>) {
        preferences.edit().putString("sources", JSONArray(addresses).toString()).apply()
        _sources.value = readSources()
    }

    suspend fun load(): FeedResult.Modules = withContext(Dispatchers.IO) {
        val entries = coroutineScope {
            sources.value.filter(CatalogSource::enabled).map { async { read(it.address) } }.awaitAll().flatten()
        }
        val modules = entries.groupBy { it.id }.values.map { matches ->
            matches.firstOrNull(FeedModule::available) ?: matches.first()
        }.sortedWith(compareByDescending<FeedModule> { it.downloads }.thenBy { it.name.lowercase() })
        val available = modules.filter(FeedModule::available)
        val categories = modules.flatMap(FeedModule::tags).distinct().sorted()
        FeedResult.Modules(null, modules, available.take(8), categories, available, mapOf(StoreChart.Popular to available))
    }

    private fun read(address: String): List<FeedModule> {
        val key = MessageDigest.getInstance("SHA-256").digest(address.encodeToByteArray()).joinToString("") { "%02x".format(it) }
        val directory = File(context.filesDir, "module_catalog").apply { mkdirs() }
        val cache = AtomicFile(File(directory, key))
        val remote = runCatching { ModuleUrlGuard.fetchCappedText(client, address, MaxCatalogBytes) }.getOrNull()
        if (remote != null) {
            val parsed = parse(remote)
            if (parsed != null) {
                runCatching {
                    val stream = cache.startWrite()
                    try {
                        stream.write(remote.encodeToByteArray())
                        cache.finishWrite(stream)
                    } catch (error: IOException) {
                        cache.failWrite(stream)
                        throw error
                    }
                }
                return parsed
            }
        }
        val fallback = runCatching { cache.readFully().decodeToString() }.getOrNull()?.let(::parse)
        if (fallback != null) return fallback
        if (address != DefaultUrl) return emptyList()
        return runCatching {
            context.assets.open("catalog/catalog.json").bufferedReader().use { parse(it.readText()) }
        }.getOrNull().orEmpty()
    }

    private fun parse(text: String): List<FeedModule>? = runCatching {
        val root = JSONObject(text)
        if (root.getInt("version") != 1) return null
        val owner = root.getString("owner").take(80)
        val name = root.getString("name").take(100)
        val catalog = "$owner/$name"
        val rows = root.getJSONArray("entries")
        List(minOf(rows.length(), 1500)) { rows.optJSONObject(it) }.mapNotNull { row ->
            val repo = row?.optString("repo")?.takeIf(Repo::matches) ?: return@mapNotNull null
            // a repo with several modules has one row each, told apart by the folder they live in
            val path = row.optString("path").trim('/').take(200)
            val assets = row.optJSONArray("assets") ?: JSONArray()
            val items = List(minOf(assets.length(), 24)) { assets.optJSONObject(it) }.mapNotNull { item ->
                val url = safeUrl(item?.optString("url").orEmpty())?.toString() ?: return@mapNotNull null
                val format = item?.optString("format").orEmpty()
                if (format !in setOf("manifest", "pack", "zip")) return@mapNotNull null
                fun said(key: String) = item?.optString(key)?.trim()?.take(100)?.takeIf(String::isNotEmpty)
                PackItem(url, format == "manifest", said("module") ?: said("name") ?: repo, said("moduleId"), said("version"), null, null, url)
            }
            val kind = row.optString("kind")
            val isMovieRepo = kind == "cloudstream" || kind == "stream_repo"
            val movieRepository = if (isMovieRepo) {
                sequenceOf(row.optString("url"), row.optString("repository"), row.optString("repositoryUrl"),
                    row.optString("link"), row.optString("manifest"))
                    .plus((0 until minOf(assets.length(), 24)).asSequence().map { assets.optJSONObject(it)?.optString("url").orEmpty() })
                    .mapNotNull(::movieRepositoryAddress).firstOrNull()
            } else null
            // some modules can't be added from here (they are an app of their own or need a server), their project page says how
            val pageOnly = !isMovieRepo && items.isEmpty()
            val available = if (isMovieRepo) movieRepository != null else row.optBoolean("available") || pageOnly
            val asset = items.singleOrNull()
            val labels = row.optJSONArray("modules") ?: JSONArray()
            val modules = List(minOf(labels.length(), 24)) { labels.optString(it).take(80) }.filter(String::isNotBlank)
            val summary = row.optString("description").take(450)
            val details = listOf(summary, row.optString("readme").take(600), modules.joinToString(", ")).filter(String::isNotBlank)
            FeedModule(
                id = (repo + path.takeIf(String::isNotEmpty)?.let { "/$it" }.orEmpty()).lowercase().replace(Regex("[^a-z0-9._-]"), "~"),
                name = modules.singleOrNull() ?: row.optString("name", repo).take(100),
                moduleId = asset?.moduleId, version = asset?.version, author = row.optString("author", repo.substringBefore('/')).take(80),
                description = details.joinToString("\n\n"), blurb = summary.ifBlank { modules.joinToString(", ") },
                kind = when (kind) { "theme" -> FeedKind.Look; "source" -> FeedKind.Source; else -> FeedKind.Other },
                tags = listOf(context.getString(when (kind) {
                    "source" -> R.string.catalog_kind_source
                    "lyrics" -> R.string.catalog_kind_lyrics
                    "theme" -> R.string.catalog_kind_theme
                    "radio" -> R.string.module_section_radio
                    "podcast", "podcasts" -> R.string.module_section_podcasts
                    "audiobook", "audiobooks" -> R.string.module_section_books
                    "cloudstream", "stream_repo" -> R.string.module_section_movies
                    else -> R.string.catalog_kind_other
                })),
                paid = false, locked = false,
                icon = safeUrl(row.optString("image"))?.toString(), banner = null, previews = emptyList(),
                install = when {
                    isMovieRepo -> FeedInstall.Link
                    pageOnly -> FeedInstall.Web
                    items.size > 1 -> FeedInstall.Pack
                    asset?.isLink == true -> FeedInstall.Link
                    else -> FeedInstall.Zip
                },
                pack = if (items.size > 1) items else emptyList(), size = null,
                updated = runCatching { java.time.Instant.parse(row.getString("updatedAt")).toEpochMilli() }.getOrNull(),
                link = movieRepository ?: asset?.link,
                postUrl = if (path.isEmpty()) "https://github.com/$repo" else "https://github.com/$repo/tree/HEAD/$path",
                downloads = row.optLong("downloads").coerceIn(0L, Int.MAX_VALUE.toLong()).toInt(),
                category = if (isMovieRepo) "movies" else null,
                fromCatalog = catalog, available = available, movieRepository = movieRepository,
            )
        }
    }.getOrNull()

    suspend fun check(registry: ModuleRegistry, address: String?, manifest: Boolean): ModuleRegistry.LinkCheck =
        withContext(Dispatchers.IO) {
            val url = safeUrl(address.orEmpty()) ?: return@withContext ModuleRegistry.LinkCheck.NotALink
            if (manifest) return@withContext registry.check(url.toString())
            val target = File.createTempFile("catalog-", if (url.encodedPath.endsWith(".mochypck", true)) ".mochypck" else ".zip", context.cacheDir)
            try {
                download(url, target)
                val result = registry.checkZip(Uri.fromFile(target))
                if (result !is ModuleRegistry.LinkCheck.Ready) target.delete()
                result
            } catch (_: IOException) {
                target.delete()
                ModuleRegistry.LinkCheck.Unreachable
            }
        }

    private fun download(initial: HttpUrl, target: File) {
        var url = initial
        repeat(6) {
            val response = client.newCall(Request.Builder().url(url).build()).execute()
            response.use {
                if (it.isRedirect) {
                    url = safeUrl(it.header("Location")?.let(url::resolve)?.toString().orEmpty())
                        ?: throw IOException("Invalid download redirect")
                    return@use
                }
                if (!it.isSuccessful) throw IOException("HTTP ${it.code}")
                var total = 0L
                val buffer = ByteArray(32 * 1024)
                target.outputStream().use { output ->
                    val input = it.body.byteStream()
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) return
                        total += read
                        if (total > MaxAssetBytes) throw IOException("Catalog module is too large")
                        output.write(buffer, 0, read)
                    }
                }
            }
        }
        throw IOException("Too many redirects")
    }

    companion object {
        const val DefaultUrl = "https://raw.githubusercontent.com/dezzy-music/mochy-module-catalog/main/catalog.json"
        private const val MaxCatalogBytes = 2 * 1024 * 1024
        private const val MaxAssetBytes = 64L * 1024 * 1024
        private val Repo = Regex("[a-zA-Z0-9_.-]+/[a-zA-Z0-9_.-]+")

        private fun safeUrl(raw: String): HttpUrl? = raw.trim().toHttpUrlOrNull()?.takeIf {
            it.isHttps && it.username.isEmpty() && it.password.isEmpty() && it.host != "api.github.com" &&
                ModuleUrlGuard.isSafeRemoteUrl(it.toString(), checkBlockedHosts = false)
        }
    }
}
