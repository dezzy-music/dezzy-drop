package com.mochyy.mochymusic.video.data.backup

import android.content.Context
import com.mochyy.mochymusic.constants.DataSyncIdKey
import com.mochyy.mochymusic.constants.InnerTubeCookieKey
import com.mochyy.mochymusic.utils.dataStore
import com.mochyy.mochymusic.utils.get
import com.mochyy.mochymusic.video.data.engagement.VideoEngagementUseCase
import com.mochyy.mochymusic.video.data.local.LikedVideoInfo
import com.mochyy.mochymusic.video.data.local.LikedVideosRepository
import com.mochyy.mochymusic.video.data.local.PlaylistRepository
import com.mochyy.mochymusic.video.data.local.SubscriptionRepository
import com.mochyy.mochymusic.video.data.local.dao.PlaylistDao
import com.mochyy.mochymusic.video.data.local.dao.VideoDao
import com.mochyy.mochymusic.video.data.local.dao.WatchHistoryDao
import com.mochyy.mochymusic.video.data.local.entity.PlaylistEntity
import com.mochyy.mochymusic.video.data.local.entity.VideoEntity
import com.mochyy.mochymusic.video.data.local.entity.WatchHistoryEntity
import com.mochyy.mochymusic.video.data.model.Video
import com.mochyy.mochymusic.video.innertube.utils.parseCookieString
import com.mochyy.mochymusic.video.innertube.utils.sha1
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import javax.inject.Inject
import javax.inject.Singleton

data class AccountImportSelection(
    val subscriptions: Boolean = true,
    val playlists: Boolean = true,
    val likes: Boolean = true,
    val watchLater: Boolean = true,
    val history: Boolean = false,
)

data class AccountImportResult(
    val notSignedIn: Boolean = false,
    val subscriptionsAdded: Int = 0,
    val playlistsSynced: Int = 0,
    val likesAdded: Int = 0,
    val watchLaterAdded: Int = 0,
    val historyAdded: Int = 0,
    val failedSections: List<String> = emptyList(),
)

/**
 * One-way read-only import from the user's signed-in Google/YouTube cookie ([InnerTubeCookieKey])
 * into dezzy_video.db. Never writes back to YouTube, never stores or logs the cookie.
 */
@Singleton
class YouTubeAccountImportUseCase
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val subscriptionRepository: SubscriptionRepository,
        private val engagement: VideoEngagementUseCase,
        private val likedVideosRepository: LikedVideosRepository,
        private val playlistDao: PlaylistDao,
        private val videoDao: VideoDao,
        private val watchHistoryDao: WatchHistoryDao,
    ) {
        private val json = Json { ignoreUnknownKeys = true }
        private val http = OkHttpClient()

        suspend fun isSignedIn(): Boolean =
            withContext(Dispatchers.IO) {
                val cookie = context.dataStore.get(InnerTubeCookieKey) ?: return@withContext false
                val map = parseCookieString(cookie)
                map.containsKey("SAPISID") || map.containsKey("__Secure-3PAPISID")
            }

        suspend fun importSelected(selection: AccountImportSelection): AccountImportResult =
            withContext(Dispatchers.IO) {
                val cookie = context.dataStore.get(InnerTubeCookieKey)
                val cookieMap = cookie?.let(::parseCookieString).orEmpty()
                val sapisid = cookieMap["SAPISID"] ?: cookieMap["__Secure-3PAPISID"]
                if (cookie.isNullOrBlank() || sapisid.isNullOrBlank()) {
                    return@withContext AccountImportResult(notSignedIn = true)
                }
                val dataSyncId = context.dataStore.get(DataSyncIdKey)

                var subsAdded = 0
                var playlistsSynced = 0
                var likesAdded = 0
                var watchLaterAdded = 0
                var historyAdded = 0
                val failed = mutableListOf<String>()

                if (selection.subscriptions) {
                    runCatching {
                        val root = browseAll("FEchannels", cookie, sapisid, dataSyncId)
                        val channels = extractChannels(root)
                        channels.forEach { (id, name, thumb) ->
                            if (!subscriptionRepository.isSubscribed(id).first()) {
                                engagement.applySubscription(
                                    channelId = id,
                                    channelName = name,
                                    channelThumbnail = thumb,
                                    subscribed = true,
                                )
                                subsAdded++
                            }
                        }
                    }.onFailure { failed += "subscriptions" }
                }

                if (selection.playlists) {
                    runCatching {
                        val root = browseAll("FEplaylist_aggregation", cookie, sapisid, dataSyncId)
                        val playlists = extractPlaylists(root)
                        playlists.forEach { (plId, plTitle, plThumb) ->
                            val plRoot = browseAll("VL$plId", cookie, sapisid, dataSyncId)
                            val videos = extractVideos(plRoot)
                            if (videos.isNotEmpty()) {
                                videoDao.insertVideosOrIgnore(videos.map(VideoEntity::fromDomain))
                                if (playlistDao.getPlaylist(plId) == null) {
                                    playlistDao.insertPlaylist(
                                        PlaylistEntity(
                                            id = plId,
                                            name = plTitle.ifBlank { plId },
                                            description = "",
                                            thumbnailUrl = plThumb.ifBlank { videos.first().thumbnailUrl },
                                            isPrivate = false,
                                            createdAt = System.currentTimeMillis(),
                                            isUserCreated = false,
                                            syncId = plId,
                                        ),
                                    )
                                }
                                playlistDao.appendPlaylistVideos(
                                    plId,
                                    videos.map { it.id },
                                    plThumb.ifBlank { videos.first().thumbnailUrl },
                                )
                                playlistsSynced++
                            }
                        }
                    }.onFailure { failed += "playlists" }
                }

                if (selection.likes) {
                    runCatching {
                        val root = browseAll("VLLL", cookie, sapisid, dataSyncId)
                        val videos = extractVideos(root)
                        val imported =
                            likedVideosRepository.importLikes(
                                videos.map { v ->
                                    LikedVideoInfo(
                                        videoId = v.id,
                                        title = v.title,
                                        thumbnail = v.thumbnailUrl,
                                        channelName = v.channelName,
                                        channelId = v.channelId.takeIf { it.isNotBlank() },
                                        durationSeconds = v.duration,
                                    )
                                },
                            )
                        likesAdded = imported.size
                    }.onFailure { failed += "likes" }
                }

                if (selection.watchLater) {
                    runCatching {
                        val root = browseAll("VLWL", cookie, sapisid, dataSyncId)
                        val videos = extractVideos(root)
                        if (videos.isNotEmpty()) {
                            videoDao.insertVideosOrIgnore(videos.map(VideoEntity::fromDomain))
                            val wlId = PlaylistRepository.WATCH_LATER_ID
                            if (playlistDao.getPlaylist(wlId) == null) {
                                playlistDao.insertPlaylist(
                                    PlaylistEntity(
                                        id = wlId,
                                        name = "Watch later",
                                        description = "",
                                        thumbnailUrl = videos.first().thumbnailUrl,
                                        isPrivate = true,
                                        createdAt = System.currentTimeMillis(),
                                        isUserCreated = false,
                                    ),
                                )
                            }
                            val existing = playlistDao.getVideoIdsInPlaylist(wlId).toHashSet()
                            val newIds = videos.map { it.id }.filter { it !in existing }
                            if (newIds.isNotEmpty()) {
                                playlistDao.appendPlaylistVideos(wlId, newIds, videos.first().thumbnailUrl)
                                watchLaterAdded = newIds.size
                            }
                        }
                    }.onFailure { failed += "watch_later" }
                }

                if (selection.history) {
                    runCatching {
                        val root = browseAll("FEhistory", cookie, sapisid, dataSyncId)
                        val videos = extractVideos(root)
                        if (videos.isNotEmpty()) {
                            val now = System.currentTimeMillis()
                            val entries =
                                videos.mapIndexed { idx, v ->
                                    WatchHistoryEntity(
                                        videoId = v.id,
                                        position = 0L,
                                        duration = v.duration.toLong() * 1000L,
                                        timestamp = now - idx * 1000L,
                                        title = v.title,
                                        thumbnailUrl = v.thumbnailUrl,
                                        channelName = v.channelName,
                                        channelId = v.channelId,
                                        isMusic = false,
                                    )
                                }
                            watchHistoryDao.insertAll(entries)
                            historyAdded = entries.size
                        }
                    }.onFailure { failed += "history" }
                }

                AccountImportResult(
                    subscriptionsAdded = subsAdded,
                    playlistsSynced = playlistsSynced,
                    likesAdded = likesAdded,
                    watchLaterAdded = watchLaterAdded,
                    historyAdded = historyAdded,
                    failedSections = failed,
                )
            }

        /**
         * Reads a list and all its next pages: YouTube sends long lists in parts, each ending with a
         * continuation token that asks for the next part. Stops when no new token comes or after
         * [MAX_PAGES], so a broken answer can't loop forever. All pages come back as one JsonArray.
         */
        private fun browseAll(
            browseId: String,
            cookie: String,
            sapisid: String,
            dataSyncId: String?,
        ): JsonArray {
            val pages = mutableListOf<JsonElement>()
            val seenTokens = HashSet<String>()
            var page = browseWeb(browseId, null, cookie, sapisid, dataSyncId)
            while (true) {
                pages += page
                if (pages.size >= MAX_PAGES) break
                val token = findContinuationToken(page)?.takeIf { seenTokens.add(it) } ?: break
                page = browseWeb(null, token, cookie, sapisid, dataSyncId)
            }
            return JsonArray(pages)
        }

        private fun findContinuationToken(page: JsonElement): String? {
            var token: String? = null
            walkObjects(page) { obj ->
                val found =
                    obj["continuationCommand"]?.jsonObject?.get("token")?.jsonPrimitive?.contentOrNull
                        ?: obj["nextContinuationData"]?.jsonObject?.get("continuation")?.jsonPrimitive?.contentOrNull
                if (!found.isNullOrBlank()) token = found
            }
            return token
        }

        private fun browseWeb(
            browseId: String?,
            continuation: String?,
            cookie: String,
            sapisid: String,
            dataSyncId: String?,
        ): JsonObject {
            val timestamp = System.currentTimeMillis() / 1000L
            val origin = "https://www.youtube.com"
            val hash = sha1("$timestamp $sapisid $origin")
            val bodyJson =
                buildJsonObject {
                    putJsonObject("context") {
                        putJsonObject("client") {
                            put("clientName", "WEB")
                            put("clientVersion", "2.20261123.08.00")
                            put("hl", "en")
                            put("gl", "US")
                        }
                        if (!dataSyncId.isNullOrBlank()) {
                            putJsonObject("user") {
                                put("onBehalfOfUser", dataSyncId)
                            }
                        }
                    }
                    if (continuation != null) put("continuation", continuation) else put("browseId", browseId)
                }.toString()

            val request =
                Request
                    .Builder()
                    .url("https://www.youtube.com/youtubei/v1/browse?prettyPrint=false")
                    .post(bodyJson.toRequestBody("application/json; charset=utf-8".toMediaType()))
                    .header("Cookie", cookie)
                    .header("Authorization", "SAPISIDHASH ${timestamp}_$hash")
                    .header("Origin", origin)
                    .header("X-Origin", origin)
                    .header("X-Goog-AuthUser", "0")
                    .build()

            http.newCall(request).execute().use { response ->
                check(response.isSuccessful) { "HTTP ${response.code}" }
                val text = response.body.string()
                return json.parseToJsonElement(text).jsonObject
            }
        }

        private companion object {
            const val MAX_PAGES = 60
        }

        private fun extractChannels(root: JsonElement): List<Triple<String, String, String>> {
            val out = LinkedHashMap<String, Triple<String, String, String>>()
            walkObjects(root) { obj ->
                val renderer =
                    obj["channelRenderer"]?.jsonObject
                        ?: obj["gridChannelRenderer"]?.jsonObject
                        ?: return@walkObjects
                val id = renderer["channelId"]?.jsonPrimitive?.contentOrNull?.takeIf { it.startsWith("UC") } ?: return@walkObjects
                val title = readText(renderer["title"]) ?: return@walkObjects
                val thumb = readThumbnail(renderer["thumbnail"])
                out.putIfAbsent(id, Triple(id, title, thumb))
            }
            return out.values.toList()
        }

        private fun extractPlaylists(root: JsonElement): List<Triple<String, String, String>> {
            val out = LinkedHashMap<String, Triple<String, String, String>>()
            walkObjects(root) { obj ->
                val renderer =
                    obj["gridPlaylistRenderer"]?.jsonObject
                        ?: obj["playlistRenderer"]?.jsonObject
                        ?: return@walkObjects
                val id = renderer["playlistId"]?.jsonPrimitive?.contentOrNull ?: return@walkObjects
                if (id == "LL" || id == "WL" || id == "LM") return@walkObjects
                val title = readText(renderer["title"]) ?: ""
                val thumb = readThumbnail(renderer["thumbnail"])
                out.putIfAbsent(id, Triple(id, title, thumb))
            }
            return out.values.toList()
        }

        private fun extractVideos(root: JsonElement): List<Video> {
            val out = LinkedHashMap<String, Video>()
            walkObjects(root) { obj ->
                val renderer =
                    obj["playlistVideoRenderer"]?.jsonObject
                        ?: obj["videoRenderer"]?.jsonObject
                        ?: return@walkObjects
                val videoId = renderer["videoId"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: return@walkObjects
                val title = readText(renderer["title"]) ?: return@walkObjects
                val channelRun =
                    renderer["shortBylineText"]?.jsonObject?.get("runs")?.jsonArray?.firstOrNull()?.jsonObject
                        ?: renderer["longBylineText"]?.jsonObject?.get("runs")?.jsonArray?.firstOrNull()?.jsonObject
                val channelName = channelRun?.get("text")?.jsonPrimitive?.contentOrNull.orEmpty()
                val channelId =
                    channelRun
                        ?.get("navigationEndpoint")
                        ?.jsonObject
                        ?.get("browseEndpoint")
                        ?.jsonObject
                        ?.get("browseId")
                        ?.jsonPrimitive
                        ?.contentOrNull
                        .orEmpty()
                val durationSec =
                    renderer["lengthSeconds"]?.jsonPrimitive?.contentOrNull?.toIntOrNull()
                        ?: parseDurationText(readText(renderer["lengthText"]))
                val thumb = readThumbnail(renderer["thumbnail"]).ifBlank { "https://i.ytimg.com/vi/$videoId/hqdefault.jpg" }
                out.putIfAbsent(
                    videoId,
                    Video(
                        id = videoId,
                        title = title,
                        channelName = channelName,
                        channelId = channelId,
                        thumbnailUrl = thumb,
                        duration = durationSec,
                        viewCount = 0L,
                        uploadDate = "",
                    ),
                )
            }
            return out.values.toList()
        }

        private fun walkObjects(
            element: JsonElement,
            visit: (JsonObject) -> Unit,
        ) {
            when (element) {
                is JsonObject -> {
                    visit(element)
                    element.values.forEach { walkObjects(it, visit) }
                }
                is JsonArray -> element.forEach { walkObjects(it, visit) }
                is JsonPrimitive -> Unit
            }
        }

        private fun readText(element: JsonElement?): String? {
            val obj = element as? JsonObject ?: return null
            obj["simpleText"]?.jsonPrimitive?.contentOrNull?.let { return it }
            val runs = obj["runs"] as? JsonArray ?: return null
            return runs.mapNotNull { (it as? JsonObject)?.get("text")?.jsonPrimitive?.contentOrNull }.joinToString("").takeIf { it.isNotBlank() }
        }

        private fun readThumbnail(element: JsonElement?): String {
            val obj = element as? JsonObject ?: return ""
            val list =
                obj["thumbnails"] as? JsonArray
                    ?: (obj["thumbnail"] as? JsonObject)?.get("thumbnails") as? JsonArray
                    ?: return ""
            val url = (list.lastOrNull() as? JsonObject)?.get("url")?.jsonPrimitive?.contentOrNull.orEmpty()
            return if (url.startsWith("//")) "https:$url" else url
        }

        private fun parseDurationText(text: String?): Int {
            if (text.isNullOrBlank()) return 0
            val parts = text.split(":").mapNotNull { it.trim().toIntOrNull() }
            return when (parts.size) {
                2 -> parts[0] * 60 + parts[1]
                3 -> parts[0] * 3600 + parts[1] * 60 + parts[2]
                else -> 0
            }
        }
    }
