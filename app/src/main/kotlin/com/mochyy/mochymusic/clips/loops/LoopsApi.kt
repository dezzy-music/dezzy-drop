// LoopsApi.kt: Dezzy's client for the Loops API (https://joinloops.org/developers). Public reads need no account;
// the account (OAuth, see LoopsAuth) adds the for-you feed, likes, search and reports. It never logs tokens or video content.

package com.mochyy.mochymusic.clips.loops

import com.mochyy.mochymusic.utils.await
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONObject
import timber.log.Timber
import java.io.IOException
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

class LoopsException(val kind: Kind, val waitMs: Long = 0L, message: String? = null) : Exception(message ?: kind.name) {
    enum class Kind { Offline, NotFound, RateLimited, Unauthorized, Server, Bad }
}

/** the one HTTP client for Loops, also used to stream the videos themselves */
object LoopsHttp {
    val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .callTimeout(30, TimeUnit.SECONDS)
            .build()
    }
    val JsonType = "application/json; charset=utf-8".toMediaType()
}

@Singleton
class LoopsApi @Inject constructor(private val auth: LoopsAuth) {
    private val http get() = LoopsHttp.client

    /** a video upload takes longer than the other calls */
    private val uploadHttp: OkHttpClient by lazy {
        LoopsHttp.client.newBuilder().callTimeout(5, TimeUnit.MINUTES).writeTimeout(2, TimeUnit.MINUTES).build()
    }

    /** when a 429 (or an empty allowance) says to stop, until this time in ms */
    @Volatile private var blockedUntil = 0L

    private fun api(server: String, vararg path: String, query: Map<String, String?> = emptyMap()): HttpUrl {
        val builder = server.toHttpUrl().newBuilder().addPathSegment("api")
        path.forEach { builder.addPathSegment(it) }
        query.forEach { (k, v) -> if (v != null) builder.addQueryParameter(k, v) }
        return builder.build()
    }

    /** one call: waits out a rate limit, adds the account when [withAccount], turns failures into [LoopsException] */
    private suspend fun call(build: (String, String?) -> Request.Builder, withAccount: Boolean = false, retried: Boolean = false, uploading: Boolean = false): String {
        auth.load()
        val server = auth.server.value
        val token = if (withAccount) auth.accessToken() ?: throw LoopsException(LoopsException.Kind.Unauthorized) else null
        val wait = blockedUntil - System.currentTimeMillis()
        if (wait > 0) {
            if (wait > MaxInlineWaitMs) throw LoopsException(LoopsException.Kind.RateLimited, wait)
            delay(wait)
        }
        val request = build(server, token).header("Accept", "application/json").apply {
            if (token != null) header("Authorization", "Bearer $token")
        }.build()
        val response: Response = try {
            (if (uploading) uploadHttp else http).newCall(request).await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            throw LoopsException(LoopsException.Kind.Offline)
        }
        response.use { r ->
            noteLimits(r)
            when {
                r.isSuccessful -> return r.body?.string().orEmpty()
                r.code == 404 -> throw LoopsException(LoopsException.Kind.NotFound)
                r.code == 429 -> {
                    val waitMs = LoopsRules.rateLimitWaitMs(r.header("Retry-After"), r.header("X-RateLimit-Reset"), System.currentTimeMillis())
                    blockedUntil = System.currentTimeMillis() + waitMs
                    if (retried || waitMs > MaxInlineWaitMs) throw LoopsException(LoopsException.Kind.RateLimited, waitMs)
                    Unit
                }
                r.code == 401 || r.code == 403 -> {
                    // a renewed token falls through to the retry below
                    if (!(withAccount && !retried && token != null && auth.refreshAfter401(token) != null)) {
                        throw LoopsException(LoopsException.Kind.Unauthorized)
                    }
                }
                r.code in 500..599 -> throw LoopsException(LoopsException.Kind.Server)
                else -> throw LoopsException(LoopsException.Kind.Bad, message = "HTTP ${r.code}")
            }
            Unit
        }
        return call(build, withAccount, retried = true, uploading = uploading)
    }

    /** an empty allowance left: hold the next call until it resets, as the docs ask */
    private fun noteLimits(r: Response) {
        val remaining = r.header("X-RateLimit-Remaining")?.trim()?.toLongOrNull() ?: return
        if (remaining <= 0 && r.code != 429) {
            blockedUntil = System.currentTimeMillis() + LoopsRules.rateLimitWaitMs(null, r.header("X-RateLimit-Reset"), System.currentTimeMillis())
        }
    }

    private suspend fun <T> safe(block: suspend () -> T): Result<T> = try {
        Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: LoopsException) {
        Result.failure(e)
    } catch (e: Exception) {
        Timber.tag(Tag).d("Loops call failed: ${e.javaClass.simpleName}")
        Result.failure(LoopsException(LoopsException.Kind.Bad))
    }

    // public

    suspend fun trendingTags(): Result<List<LoopsTag>> = safe {
        LoopsParse.tags(call({ s, _ -> Request.Builder().url(api(s, "v1", "explore", "tags")) }))
    }

    /** a guest gets one fixed page (no cursor allowed); an account pages with [cursor] */
    suspend fun tagFeed(tag: String, cursor: String?, limit: Int = PageSize): Result<LoopsPage> = safe {
        LoopsParse.page(call({ s, _ ->
            Request.Builder().url(api(s, "v1", "explore", "tag-feed", tag, query = mapOf("cursor" to cursor, "limit" to limit.toString())))
        }))
    }

    /** the full video, with its address and what it allows */
    suspend fun video(id: String): Result<LoopsVideo> = safe {
        LoopsParse.single(call({ s, _ -> Request.Builder().url(api(s, "v1", "video", id)) }))
            ?: throw LoopsException(LoopsException.Kind.NotFound)
    }

    /** checks that [server] is a Loops server; true when it answers its config */
    suspend fun checkServer(server: String): Boolean = try {
        val request = Request.Builder().url(server.toHttpUrl().newBuilder().addPathSegments("api/v1/config").build())
            .header("Accept", "application/json").build()
        http.newCall(request).await().use { r ->
            r.isSuccessful && runCatching { LoopsParse.json.parseToJsonElement(r.body?.string().orEmpty()) }.getOrNull() is kotlinx.serialization.json.JsonObject
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        false
    }

    suspend fun reportReasons(): Result<List<Pair<String, String>>> = safe {
        LoopsParse.reportReasons(call({ s, _ -> Request.Builder().url(api(s, "v1", "web", "report-rules")) }))
    }

    /**
     * the comments of a video. Reading them is public (routes/api.php: `GET /api/v1/video/comments/{id}`, no login); a video with
     * comments turned off answers 404, which comes back as [LoopsException.Kind.NotFound]. Ten per page, newest first.
     */
    suspend fun comments(videoId: String, cursor: String? = null): Result<LoopsCommentPage> = safe {
        LoopsParse.comments(call({ s, _ ->
            Request.Builder().url(api(s, "v1", "video", "comments", videoId, query = mapOf("cursor" to cursor)))
        }))
    }

    // with an account

    /** writes a comment (routes/api.php: `POST /api/v1/video/comments/{id}`, needs the account; `comment` is 1 to 500 characters) */
    suspend fun postComment(videoId: String, text: String): Result<Unit> = safe {
        val body: RequestBody = JSONObject().put("comment", text.take(CommentMax)).toString().toRequestBody(LoopsHttp.JsonType)
        call({ s, _ -> Request.Builder().url(api(s, "v1", "video", "comments", videoId)).post(body) }, withAccount = true)
        Unit
    }

    /**
     * posts the person's own clip to their Loops account (routes/api.php: `POST /api/v1/studio/upload`, multipart with the `video`
     * file as MP4 and an optional `description`; StoreVideoRequest also limits the size, 40 MB by default, and needs the account
     * to be allowed to upload). A refusal comes back as Unauthorized (403) or Bad (422).
     */
    suspend fun uploadVideo(file: java.io.File, description: String): Result<Unit> = safe {
        call({ s, _ ->
            val form = okhttp3.MultipartBody.Builder().setType(okhttp3.MultipartBody.FORM)
                .addFormDataPart("video", "clip.mp4", file.asRequestBody("video/mp4".toMediaType()))
                .addFormDataPart("description", description.take(CaptionMax))
                .build()
            Request.Builder().url(api(s, "v1", "studio", "upload")).post(form)
        }, withAccount = true, uploading = true)
        Unit
    }

    suspend fun forYou(cursor: String?, limit: Int = PageSize): Result<LoopsPage> = safe {
        LoopsParse.page(call({ s, _ ->
            Request.Builder().url(api(s, "v1", "feed", "local", query = mapOf("cursor" to cursor, "limit" to limit.toString())))
        }, withAccount = true))
    }

    suspend fun search(query: String, cursor: String? = null): Result<LoopsPage> = safe {
        LoopsParse.page(call({ s, _ ->
            Request.Builder().url(api(s, "v1", "search", query = mapOf("q" to query, "cursor" to cursor)))
        }, withAccount = true))
    }

    suspend fun soundFeed(soundId: String, cursor: String? = null): Result<LoopsPage> = safe {
        LoopsParse.page(call({ s, _ ->
            Request.Builder().url(api(s, "v1", "sounds", "feed", soundId, query = mapOf("cursor" to cursor)))
        }, withAccount = true))
    }

    suspend fun setLiked(id: String, liked: Boolean): Result<Unit> = safe {
        call({ s, _ ->
            Request.Builder().url(api(s, "v1", "video", if (liked) "like" else "unlike", id)).post(ByteArray(0).toRequestBody(null))
        }, withAccount = true)
        Unit
    }

    /** [type] is what Loops reports on ("video" or "profile"), [key] one of the reasons from [reportReasons] */
    suspend fun report(type: String, id: String, key: String, comment: String? = null): Result<Unit> = safe {
        val body: RequestBody = JSONObject().put("type", type).put("id", id).put("key", key)
            .apply { if (!comment.isNullOrBlank()) put("comment", comment) }
            .toString().toRequestBody(LoopsHttp.JsonType)
        call({ s, _ -> Request.Builder().url(api(s, "v1", "report")).post(body) }, withAccount = true)
        Unit
    }

    companion object {
        const val PageSize = 10
        private const val Tag = "Clips"
        private const val CommentMax = 500
        private const val CaptionMax = 200
        private const val MaxInlineWaitMs = 60_000L
    }
}
