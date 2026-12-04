// LoopsModels.kt: what Dezzy keeps from a Loops answer, and a reader that copes with fields being missing.
// The tag feed of Loops is not documented and leaves out the video address, the tags and the embed
// permission, so every field here has a safe default and unknown fields are ignored.

package com.mochyy.mochymusic.clips.loops

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull

data class LoopsVideo(
    val id: String,
    /** the video's page on Loops, for "Ver en Loops" */
    val url: String,
    val username: String,
    val displayName: String,
    val avatarUrl: String?,
    val accountId: String?,
    val caption: String,
    val thumbnailUrl: String?,
    val srcUrl: String?,
    val hlsUrl: String?,
    val durationSec: Double,
    val width: Int,
    val height: Int,
    val likes: Long,
    val comments: Long,
    val shares: Long,
    val hasLiked: Boolean,
    val tags: List<String>,
    val isSensitive: Boolean,
    val containsAd: Boolean,
    /** null when the answer has no permissions block (the tag feed), so it has to be asked again with video/{id} */
    val canEmbed: Boolean?,
    val soundId: String?,
) {
    val playUrl: String? get() = srcUrl?.takeIf { it.isNotBlank() } ?: hlsUrl?.takeIf { it.isNotBlank() }

    /** true when this came with everything needed to show it, so no second request is needed */
    val isComplete: Boolean get() = canEmbed != null && playUrl != null

    val handle: String get() = "@$username"
}

data class LoopsTag(val name: String, val id: String?)

data class LoopsPage(val videos: List<LoopsVideo>, val nextCursor: String?)

object LoopsParse {
    val json = Json { ignoreUnknownKeys = true; isLenient = true }

    private fun JsonElement?.obj(): JsonObject? = this as? JsonObject
    private fun JsonElement?.arr(): JsonArray? = this as? JsonArray

    private fun JsonElement?.text(): String? =
        (this as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content?.takeIf { it.isNotEmpty() }

    private fun JsonElement?.long(): Long {
        val p = this as? JsonPrimitive ?: return 0L
        return p.content.toLongOrNull() ?: p.doubleOrNull?.toLong() ?: 0L
    }

    private fun JsonElement?.bool(): Boolean? {
        val p = this as? JsonPrimitive ?: return null
        if (p is JsonNull) return null
        p.booleanOrNull?.let { return it }
        return when (p.content) {
            "1" -> true
            "0" -> false
            else -> null
        }
    }

    private fun root(text: String): JsonElement? = runCatching { json.parseToJsonElement(text) }.getOrNull()

    /** one video from a bare resource, or from a `{ "data": resource }` wrapper; null when there is no id */
    fun video(element: JsonElement?): LoopsVideo? {
        var o = element.obj() ?: return null
        // the tag feed wraps each video in a hashtag row
        o["video"].obj()?.let { o = it }
        val id = o["id"].text() ?: return null
        val account = o["account"].obj()
        val media = o["media"].obj()
        val permissions = o["permissions"].obj()
        val meta = o["meta"].obj()
        val audio = o["audio"].obj()
        val username = account?.get("username").text() ?: account?.get("acct").text() ?: account?.get("name").text() ?: ""
        return LoopsVideo(
            id = id,
            url = o["url"].text().orEmpty(),
            username = username,
            displayName = account?.get("name").text() ?: username,
            avatarUrl = account?.get("avatar").text(),
            accountId = account?.get("id").text(),
            caption = o["caption"].text().orEmpty(),
            thumbnailUrl = media?.get("thumbnail").text(),
            srcUrl = media?.get("src_url").text(),
            hlsUrl = media?.get("hls_url").text() ?: o["hls_url"].text(),
            durationSec = (media?.get("duration") as? JsonPrimitive)?.doubleOrNull ?: 0.0,
            width = media?.get("width").long().toInt(),
            height = media?.get("height").long().toInt(),
            likes = o["likes"].long(),
            comments = o["comments"].long(),
            shares = o["shares"].long(),
            hasLiked = o["has_liked"].bool() ?: false,
            tags = o["tags"].arr()?.mapNotNull { it.text() ?: it.obj()?.get("name").text() } ?: emptyList(),
            isSensitive = o["is_sensitive"].bool() ?: false,
            containsAd = meta?.get("contains_ad").bool() ?: false,
            canEmbed = permissions?.get("can_embed").bool(),
            soundId = audio?.get("sound_id").text(),
        )
    }

    /** a list answer: `{ data: [...], meta: { next_cursor } }` or a bare array; items without an id (the empty `[]` rows) are skipped */
    fun page(text: String): LoopsPage {
        val r = root(text) ?: return LoopsPage(emptyList(), null)
        val list = r.arr() ?: r.obj()?.get("data").arr() ?: JsonArray(emptyList())
        val o = r.obj()
        val cursor = o?.get("meta").obj()?.get("next_cursor").text() ?: o?.get("next_cursor").text()
        return LoopsPage(list.mapNotNull { video(it) }, cursor)
    }

    /** the answer of video/{id}: the resource itself or inside `data` */
    fun single(text: String): LoopsVideo? {
        val r = root(text).obj() ?: return null
        return video(r["data"].obj() ?: r)
    }

    /**
     * the comments of a video (`GET video/comments/{id}`, public): `{ data: [ { id, caption, account, likes, replies, tombstone } ], meta/links }`.
     * Deleted ones (tombstone) and ones without text are left out.
     */
    fun comments(text: String): LoopsCommentPage {
        val r = root(text) ?: return LoopsCommentPage(emptyList(), null)
        val list = r.arr() ?: r.obj()?.get("data").arr() ?: JsonArray(emptyList())
        val o = r.obj()
        val cursor = o?.get("meta").obj()?.get("next_cursor").text() ?: o?.get("next_cursor").text()
        val comments = list.mapNotNull { item ->
            val c = item.obj() ?: return@mapNotNull null
            if (c["tombstone"].bool() == true) return@mapNotNull null
            val id = c["id"].text() ?: return@mapNotNull null
            val body = c["caption"].text() ?: return@mapNotNull null
            val account = c["account"].obj()
            val username = account?.get("username").text() ?: account?.get("acct").text() ?: ""
            LoopsComment(
                id = id,
                username = username,
                displayName = account?.get("name").text() ?: username,
                avatarUrl = account?.get("avatar").text(),
                text = body,
                likes = c["likes"].long(),
                replies = c["replies"].long(),
            )
        }
        return LoopsCommentPage(comments, cursor)
    }

    /** the trending tags: objects with a name, or plain strings */
    fun tags(text: String): List<LoopsTag> {
        val r = root(text) ?: return emptyList()
        val list = r.arr() ?: r.obj()?.get("data").arr() ?: return emptyList()
        return list.mapNotNull { item ->
            val o = item.obj()
            val name = item.text() ?: o?.get("name").text() ?: o?.get("tag").text() ?: return@mapNotNull null
            LoopsTag(name = name.removePrefix("#"), id = o?.get("id").text())
        }
    }

    /** the reasons a report can give: a list of objects with a key and a title, or an object of key to title */
    fun reportReasons(text: String): List<Pair<String, String>> {
        val r = root(text) ?: return emptyList()
        val data = r.obj()?.get("data") ?: r
        data.arr()?.let { list ->
            return list.mapNotNull { item ->
                val o = item.obj() ?: return@mapNotNull item.text()?.let { it to it }
                val key = o["key"].text() ?: o["id"].text() ?: return@mapNotNull null
                key to (o["title"].text() ?: o["name"].text() ?: o["label"].text() ?: key)
            }
        }
        return data.obj()?.mapNotNull { (key, value) ->
            val title = value.text() ?: value.obj()?.let { it["title"].text() ?: it["name"].text() } ?: key
            key to title
        } ?: emptyList()
    }
}

/** a comment on a Loops video (top level only) */
data class LoopsComment(
    val id: String,
    val username: String,
    val displayName: String,
    val avatarUrl: String?,
    val text: String,
    val likes: Long,
    val replies: Long,
)

data class LoopsCommentPage(val comments: List<LoopsComment>, val nextCursor: String?)
