/*
 * Dezzy Project Original (2026).
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.mochyy.mochymusic.connect

import android.content.Context
import com.mochyy.mochymusic.cast.CastMediaProxy
import com.mochyy.mochymusic.cast.PassthroughRoute
import com.mochyy.mochymusic.cast.SourceHttp
import com.mochyy.mochymusic.connect.DezzyProtocol.int
import com.mochyy.mochymusic.connect.DezzyProtocol.str
import com.mochyy.mochymusic.utils.AppProxy
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import okhttp3.Interceptor
import timber.log.Timber
import java.io.File
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import kotlin.coroutines.Continuation
import kotlin.coroutines.intrinsics.suspendCoroutineUninterceptedOrReturn

/**
 * Camino B (protocol section 2.5): lets a trusted LAN peer in the same Connect group ask this phone
 * to search, load details, and resolve proxied stream/subtitle URLs via existing CloudStream APIs
 * and [CastMediaProxy]. Never duplicates any scraper logic.
 *
 * Uses runtime lookup against `com.lagradost.cloudstream3.APIHolder` because `:app` compiles
 * against `cloudstream3-app` without exposing `library` symbols directly at compile time.
 */
object DezzyStreamResolver {
    /** Menos que [DezzyProtocol.STREAM_TIMEOUT_MS], para contestar con las filas que sí llegaron. */
    private const val HOME_ROW_MS = 14_000L
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @Volatile private var proxy: CastMediaProxy? = null

    private fun getProxy(context: Context): CastMediaProxy =
        proxy ?: synchronized(this) {
            proxy ?: CastMediaProxy(
                cacheDir = File(context.cacheDir, "connect_stream_proxy"),
                maxEntries = 12,
                cleartextAllowed = { false },
            ).also { proxy = it }
        }

    fun release() {
        synchronized(this) {
            runCatching { proxy?.stop() }
            proxy = null
        }
    }

    fun handle(context: Context, fromId: String, msg: JsonObject) {
        val type = msg.str("t") ?: return
        val reqId = msg.str("reqId")?.take(80)?.ifBlank { null } ?: return
        val app = context.applicationContext
        scope.launch {
            val response = withTimeoutOrNull(DezzyProtocol.STREAM_TIMEOUT_MS) {
                loadExtensions(app)
                when (type) {
                    "stream.exts" -> handleExts(reqId)
                    "stream.home" -> handleHome(reqId, msg)
                    "stream.search" -> handleSearch(reqId, msg)
                    "stream.load" -> handleLoad(reqId, msg)
                    "stream.links" -> handleLinks(app, fromId, reqId, msg)
                    else -> null
                }
            } ?: errorRes("$type.res", reqId, "Timeout")
            if (response != null) {
                DezzyConnect.send(capped(response, "$type.res", reqId), to = fromId)
            }
        }
    }

    private val loading = Mutex()

    private fun installedApis(): List<Any> = runCatching {
        val holder = Class.forName("com.lagradost.cloudstream3.APIHolder")
        (holder.getMethod("getApis").invoke(holder.getField("INSTANCE").get(null)) as? Iterable<*>)
            ?.filterNotNull()?.toList()
    }.getOrNull().orEmpty()

    /** Las extensiones se cargan al abrir Dezzy Stream; si aún no se abrió, se cargan aquí. */
    private suspend fun loadExtensions(context: Context) = loading.withLock {
        if (installedApis().isNotEmpty()) return@withLock
        runCatching {
            val type = Class.forName("com.lagradost.cloudstream3.plugins.PluginManager")
            val manager = type.getField("INSTANCE").get(null) ?: return@runCatching
            findSuspendMethod(manager, "___DO_NOT_CALL_FROM_A_PLUGIN_loadAllOnlinePlugins", 1)
                ?.let { invokeSuspend(manager, it, context) }
            findSuspendMethod(manager, "___DO_NOT_CALL_FROM_A_PLUGIN_loadAllLocalPlugins", 2)
                ?.let { invokeSuspend(manager, it, context, false) }
        }.onFailure { Timber.tag("DezzyConnect").w(it, "Could not load the extensions") }
    }

    private fun handleExts(reqId: String): JsonObject = buildJsonObject {
        put("t", "stream.exts.res")
        put("reqId", reqId)
        put("ok", true)
        putJsonArray("exts") {
            installedApis().distinctBy { propString(it, "name") }.take(200).forEach { api ->
                val name = propString(api, "name")?.ifBlank { null } ?: return@forEach
                add(
                    buildJsonObject {
                        put("name", name.take(100))
                        put("lang", propString(api, "lang").orEmpty().take(12))
                        put("home", prop(api, "hasMainPage") == true)
                        putJsonArray("types") {
                            (prop(api, "supportedTypes") as? Iterable<*>)?.take(20)?.forEach { add(it.toString()) }
                        }
                    },
                )
            }
        }
    }

    /** Las filas de la portada de una extensión. Las que tardan de más se quedan fuera. */
    private suspend fun handleHome(reqId: String, msg: JsonObject): JsonObject {
        val res = "stream.home.res"
        val ext = msg.str("ext")?.trim()?.take(100) ?: return errorRes(res, reqId, "Missing extension")
        val api = lookupApi(ext) ?: return errorRes(res, reqId, "Extension not installed")
        val method = findSuspendMethod(api, "getMainPage", 2) ?: return errorRes(res, reqId, "Home unavailable")
        val pages = (prop(api, "mainPage") as? List<*>)?.filterNotNull().orEmpty().take(6)
        val request = method.parameterTypes[1]
            .getConstructor(String::class.java, String::class.java, Boolean::class.javaPrimitiveType)
        val rows = coroutineScope {
            pages.map { page ->
                async {
                    withTimeoutOrNull(HOME_ROW_MS) {
                        runCatching {
                            val ask = request.newInstance(
                                propString(page, "name").orEmpty(),
                                propString(page, "data").orEmpty(),
                                prop(page, "horizontalImages") == true,
                            )
                            invokeSuspend(api, method, 1, ask)
                                ?.let { prop(it, "items") as? List<*> }?.filterNotNull()
                        }.getOrNull()
                    }.orEmpty()
                }
            }.awaitAll().flatten()
        }
        if (rows.isEmpty()) return errorRes(res, reqId, "Home unavailable")
        return buildJsonObject {
            put("t", res)
            put("reqId", reqId)
            put("ok", true)
            putJsonArray("rows") {
                rows.take(12).forEach { row ->
                    add(
                        buildJsonObject {
                            put("name", propString(row, "name").orEmpty().take(120))
                            putJsonArray("items") {
                                (prop(row, "list") as? List<*>)?.filterNotNull().orEmpty().take(24)
                                    .forEach { add(resultJson(it)) }
                            }
                        },
                    )
                }
            }
        }
    }

    private fun resultJson(r: Any): JsonObject = buildJsonObject {
        put("title", propString(r, "name").orEmpty().take(200))
        put("url", propString(r, "url").orEmpty().take(DezzyProtocol.MAX_REPO_URL_CHARS))
        propString(r, "posterUrl")?.takeIf { DezzyProtocol.isValidHttpsUrl(it) }?.let { put("poster", it) }
        put("type", prop(r, "type")?.toString().orEmpty())
        propInt(r, "year")?.let { put("year", it) }
        propString(r, "apiName")?.takeIf { it.isNotBlank() }?.let { put("ext", it) }
    }

    private fun lookupApi(extName: String): Any? = runCatching {
        val holderClass = Class.forName("com.lagradost.cloudstream3.APIHolder")
        val instance = holderClass.getField("INSTANCE").get(null)
        val method = holderClass.getMethod("getApiFromNameNull", String::class.java)
        method.invoke(instance, extName)
    }.getOrNull()

    private fun prop(target: Any, name: String): Any? = runCatching {
        val getter = "get" + name.replaceFirstChar { it.uppercaseChar() }
        target.javaClass.methods.firstOrNull { it.name == getter && it.parameterCount == 0 }?.invoke(target)
            ?: target.javaClass.fields.firstOrNull { it.name == name }?.get(target)
    }.getOrNull()

    private fun propString(target: Any, name: String): String? = prop(target, name) as? String
    private fun propInt(target: Any, name: String): Int? = prop(target, name) as? Int

    private fun findSuspendMethod(target: Any, name: String, nonContArgs: Int): Method? =
        target.javaClass.methods.firstOrNull {
            !Modifier.isStatic(it.modifiers) &&
                it.name == name &&
                it.parameterCount == nonContArgs + 1 &&
                Continuation::class.java.isAssignableFrom(it.parameterTypes.last())
        }

    private suspend fun invokeSuspend(target: Any, method: Method, vararg args: Any?): Any? =
        suspendCoroutineUninterceptedOrReturn { cont ->
            method.invoke(target, *args, cont)
        }

    @Suppress("UNCHECKED_CAST")
    private fun propMap(target: Any, name: String): Map<String, String> =
        (prop(target, name) as? Map<*, *>)
            ?.entries
            ?.mapNotNull { (k, v) -> if (k is String && v is String) k to v else null }
            ?.toMap()
            .orEmpty()

    private suspend fun handleSearch(reqId: String, msg: JsonObject): JsonObject {
        val ext = msg.str("ext")?.trim()?.take(100) ?: return errorRes("stream.search.res", reqId, "Missing extension")
        val q = msg.str("q")?.trim()?.take(200) ?: return errorRes("stream.search.res", reqId, "Missing query")
        val api = lookupApi(ext) ?: return errorRes("stream.search.res", reqId, "Extension not installed")
        // Las extensiones nuevas buscan por páginas; la forma vieja queda de respaldo.
        val paged = findSuspendMethod(api, "search", 2)
        val method = paged ?: findSuspendMethod(api, "search", 1)
            ?: return errorRes("stream.search.res", reqId, "Search unavailable")
        val rows = runCatching {
            val found = if (paged != null) {
                invokeSuspend(api, method, q, 1)?.let { prop(it, "items") }
            } else {
                invokeSuspend(api, method, q)
            }
            (found as? List<*>).orEmpty().filterNotNull()
        }
            .getOrElse { return errorRes("stream.search.res", reqId, it.message ?: "Search failed") }

        return buildJsonObject {
            put("t", "stream.search.res")
            put("reqId", reqId)
            put("ok", true)
            putJsonArray("results") {
                rows.take(40).forEach { add(resultJson(it)) }
            }
        }
    }

    private suspend fun handleLoad(reqId: String, msg: JsonObject): JsonObject {
        val ext = msg.str("ext")?.trim()?.take(100) ?: return errorRes("stream.load.res", reqId, "Missing extension")
        val url = msg.str("url")?.trim()?.take(DezzyProtocol.MAX_REPO_URL_CHARS)
            ?: return errorRes("stream.load.res", reqId, "Missing url")
        val api = lookupApi(ext) ?: return errorRes("stream.load.res", reqId, "Extension not installed")
        val method = findSuspendMethod(api, "load", 1)
            ?: return errorRes("stream.load.res", reqId, "Load unavailable")
        val detail = runCatching { invokeSuspend(api, method, url) }
            .getOrElse { return errorRes("stream.load.res", reqId, it.message ?: "Load failed") }
            ?: return errorRes("stream.load.res", reqId, "Not found")

        val episodes = (prop(detail, "episodes") as? List<*>)?.filterNotNull().orEmpty()
        val isMovie = detail.javaClass.simpleName.contains("Movie", ignoreCase = true)

        return buildJsonObject {
            put("t", "stream.load.res")
            put("reqId", reqId)
            put("ok", true)
            put("detail", buildJsonObject {
                put("title", propString(detail, "name").orEmpty().take(200))
                put("url", propString(detail, "url").orEmpty().take(DezzyProtocol.MAX_REPO_URL_CHARS))
                propString(detail, "posterUrl")?.takeIf { DezzyProtocol.isValidHttpsUrl(it) }?.let { put("poster", it) }
                propString(detail, "plot")?.take(1200)?.let { put("plot", it) }
                propInt(detail, "year")?.let { put("year", it) }
                put("type", prop(detail, "type")?.toString().orEmpty())
                put("isMovie", isMovie)
                if (!isMovie && episodes.isNotEmpty()) {
                    putJsonArray("episodes") {
                        episodes.take(300).forEach { ep ->
                            add(
                                buildJsonObject {
                                    put("name", propString(ep, "name").orEmpty().take(200))
                                    put("season", propInt(ep, "season") ?: 1)
                                    put("episode", propInt(ep, "episode") ?: 0)
                                    put("data", propString(ep, "data").orEmpty().take(DezzyProtocol.MAX_REPO_URL_CHARS))
                                    propString(ep, "posterUrl")?.takeIf { DezzyProtocol.isValidHttpsUrl(it) }?.let { put("poster", it) }
                                },
                            )
                        }
                    }
                }
            })
        }
    }

    private suspend fun handleLinks(
        context: Context,
        fromId: String,
        reqId: String,
        msg: JsonObject,
    ): JsonObject {
        val ext = msg.str("ext")?.trim()?.take(100) ?: return errorRes("stream.links.res", reqId, "Missing extension")
        val url = msg.str("url")?.trim()?.take(DezzyProtocol.MAX_REPO_URL_CHARS)
            ?: return errorRes("stream.links.res", reqId, "Missing url")
        val season = msg.int("season")
        val episode = msg.int("episode")
        val peerHost = DezzyConnect.peerHost(fromId)
            ?: return errorRes("stream.links.res", reqId, "Peer address unavailable")

        val api = lookupApi(ext) ?: return errorRes("stream.links.res", reqId, "Extension not installed")
        val loadMethod = findSuspendMethod(api, "load", 1)
            ?: return errorRes("stream.links.res", reqId, "Load unavailable")
        val loaded = runCatching { invokeSuspend(api, loadMethod, url) }.getOrNull()
            ?: return errorRes("stream.links.res", reqId, "Not found")

        val data: String = when {
            loaded.javaClass.simpleName.contains("Movie", ignoreCase = true) ->
                propString(loaded, "dataUrl") ?: url
            else -> {
                val episodes = (prop(loaded, "episodes") as? List<*>)?.filterNotNull().orEmpty()
                val match = episodes.firstOrNull { ep ->
                    (season == null || (propInt(ep, "season") ?: 1) == season) &&
                        (episode == null || propInt(ep, "episode") == episode)
                } ?: episodes.firstOrNull()
                match?.let { propString(it, "data") } ?: url
            }
        }

        val linksMethod = findSuspendMethod(api, "loadLinks", 4)
            ?: return errorRes("stream.links.res", reqId, "loadLinks unavailable")

        val rawLinks = mutableListOf<Any>()
        val rawSubs = mutableListOf<Any>()
        val subCb: (Any?) -> Unit = { s -> if (s != null) synchronized(rawSubs) { if (rawSubs.size < 20) rawSubs += s } }
        val linkCb: (Any?) -> Unit = { l -> if (l != null) synchronized(rawLinks) { if (rawLinks.size < 12) rawLinks += l } }

        runCatching {
            invokeSuspend(api, linksMethod, data, true, subCb, linkCb)
        }.onFailure {
            return errorRes("stream.links.res", reqId, it.message ?: "Failed to load links")
        }

        val mediaProxy = getProxy(context)
        val servedSubs = JsonArray(
            rawSubs.mapNotNull { sub ->
                val subUrl = propString(sub, "url") ?: return@mapNotNull null
                if (!DezzyProtocol.isValidHttpsUrl(subUrl)) return@mapNotNull null
                val lang = propString(sub, "lang").orEmpty().take(60)
                val served = runCatching {
                    mediaProxy.prepare(
                        receiverHost = peerHost,
                        upstreamUrl = subUrl,
                        mimeType = "text/vtt",
                        headers = propMap(sub, "headers"),
                        contentLength = -1L,
                        dlnaFeatures = "*",
                        remuxMp4 = false,
                    )
                }.getOrNull()
                buildJsonObject {
                    put("lang", lang)
                    put("url", served?.url ?: subUrl)
                }
            },
        )

        val interceptorMethod = api.javaClass.methods.firstOrNull {
            it.name == "getVideoInterceptor" && it.parameterCount == 1
        }
        val sources = JsonArray(
            rawLinks.mapNotNull { link ->
                val linkUrl = propString(link, "url") ?: return@mapNotNull null
                if (!DezzyProtocol.isValidHttpsUrl(linkUrl)) return@mapNotNull null
                val typeName = prop(link, "type")?.toString().orEmpty()
                val isHls = typeName.equals("M3U8", ignoreCase = true) || linkUrl.contains(".m3u8", ignoreCase = true)
                val referer = propString(link, "referer").orEmpty()
                val headers = buildMap {
                    putAll(propMap(link, "headers"))
                    if (referer.isNotBlank() && keys.none { it.equals("Referer", ignoreCase = true) }) {
                        put("Referer", referer)
                    }
                }
                val served = if (isHls) {
                    val ownHost = runCatching { java.net.URI(linkUrl).host }.getOrNull()
                    val ownClient = runCatching {
                        interceptorMethod?.invoke(api, link) as? Interceptor
                    }.getOrNull()?.let { interceptor ->
                        AppProxy.sharedClient.newBuilder().addInterceptor(interceptor).build()
                    }
                    val route = PassthroughRoute(
                        http = SourceHttp(
                            headers = headers,
                            ownHost = ownHost,
                            ownClient = ownClient,
                            plainClient = AppProxy.sharedClient,
                        ),
                        playlistUrl = linkUrl,
                    )
                    runCatching {
                        mediaProxy.serveRoute(peerHost, route, "index.m3u8", "application/x-mpegURL")
                    }.getOrNull()
                } else {
                    runCatching {
                        mediaProxy.prepare(
                            receiverHost = peerHost,
                            upstreamUrl = linkUrl,
                            mimeType = "video/mp4",
                            headers = headers,
                            contentLength = -1L,
                            dlnaFeatures = "*",
                            remuxMp4 = false,
                            readAhead = true,
                        )
                    }.getOrNull()
                } ?: return@mapNotNull null

                val quality = propInt(link, "quality") ?: 0
                val label = propString(link, "name")?.ifBlank { null } ?: "${quality}p"
                buildJsonObject {
                    put("label", label.take(120))
                    put("quality", quality)
                    put("url", served.url)
                    put("mime", served.mimeType)
                    put("subtitles", servedSubs)
                }
            },
        )

        return if (sources.isEmpty()) {
            errorRes("stream.links.res", reqId, "No playable sources found")
        } else {
            buildJsonObject {
                put("t", "stream.links.res")
                put("reqId", reqId)
                put("ok", true)
                put("sources", sources)
            }
        }
    }

    private fun errorRes(t: String, reqId: String, message: String): JsonObject = buildJsonObject {
        put("t", t)
        put("reqId", reqId)
        put("ok", false)
        put("error", message.take(200))
    }

    private fun capped(obj: JsonObject, t: String, reqId: String): JsonObject {
        val bytes = obj.toString().toByteArray(Charsets.UTF_8).size
        return if (bytes <= DezzyProtocol.MAX_RESPONSE_BYTES) obj
        else errorRes(t, reqId, "Response too large")
    }
}
