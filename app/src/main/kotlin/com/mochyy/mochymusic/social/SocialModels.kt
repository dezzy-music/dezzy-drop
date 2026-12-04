// SocialModels.kt: the plain data of Dezzy's social network (profiles, requests, privacy) and how a profile is written to / read from a Nostr kind 0 event

package com.mochyy.mochymusic.social

import androidx.compose.runtime.Immutable
import com.mochyy.mochymusic.p2p.crypto.Bech32
import com.mochyy.mochymusic.p2p.nostr.Kinds
import com.mochyy.mochymusic.p2p.nostr.NostrEvent
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/** How I relate to another person. FRIENDS = we follow each other. */
enum class FollowState { NONE, REQUESTED, FOLLOWING, FRIENDS }

/** Who may write to me. */
enum class WhoCanWrite { EVERYONE, FRIENDS }

/** NIP-56 report reasons. */
enum class ReportReason(val code: String) {
    SPAM("spam"),
    PROFANITY("profanity"),
    NUDITY("nudity"),
    ILLEGAL("illegal"),
    IMPERSONATION("impersonation"),
    OTHER("other"),
}

/** How an action that talks to the network ended. */
enum class ActionResult {
    /** At least one relay took it. */
    OK,

    /** Saved on the phone, but no relay answered (no connection): it goes out when one connects. */
    OFFLINE,

    /** Nothing was done (no key, blocked, or the person is me). */
    REJECTED,
}

@Serializable
@Immutable
data class ProfileSong(
    val id: String,
    val title: String = "",
    val artist: String = "",
    val thumbnail: String? = null,
)

/** A person's public profile (kind 0). Always public, even when the account is private. */
@Serializable
@Immutable
data class SocialUser(
    val pubkey: String,
    /** The name people see ("display_name"). */
    val name: String = "",
    /** The @handle (Nostr's "name" field). Not unique: there is no server to hand them out. */
    val username: String = "",
    val about: String = "",
    val picture: String? = null,
    /** Cover: a https image (the video's first frame when there is a cover video). */
    val banner: String? = null,
    /** Cover video, muted and looping (15 s, 30 MB at most). */
    val bannerVideo: String? = null,
    val song: ProfileSong? = null,
    val isPrivate: Boolean = false,
    /** When the kind 0 event behind this was made (seconds); 0 = built locally. */
    val updatedAt: Long = 0,
) {
    val npub: String get() = Bech32.npub(pubkey)

    /** "dezzy:7f3a·c19e·88b2": a short fingerprint to check by eye that it is the right person. */
    val fingerprint: String get() = "dezzy:" + pubkey.take(12).chunked(4).joinToString("·")

    val handle: String? get() = username.takeIf { it.isNotBlank() }?.let { "@$it" }

    /** The name, or a short piece of the key when there is none (the screens add their own wording). */
    val nameOrShortKey: String get() = name.ifBlank { pubkey.take(6) }

    val initial: String get() = nameOrShortKey.trim().firstOrNull()?.uppercase() ?: "?"

    /** The kind 0 content. Extra Nostr fields are standard ("display_name", "name", "about", "picture", "banner"). */
    fun toContent(): String = buildJsonObject {
        put("display_name", name.trim())
        put("name", username.trim())
        put("about", about.trim())
        picture?.let { put("picture", it) }
        banner?.let { put("banner", it) }
        bannerVideo?.let { put(BANNER_VIDEO_FIELD, it) }
        song?.let {
            put(
                SONG_FIELD,
                buildJsonObject {
                    put("id", it.id)
                    put("title", it.title)
                    put("artist", it.artist)
                    it.thumbnail?.let { t -> put("thumb", t) }
                },
            )
        }
        put(PRIVATE_FIELD, isPrivate)
    }.toString()

    companion object {
        const val APP_TAG = "dezzy"
        const val PRIVATE_FIELD = "dezzy_private"
        const val BANNER_VIDEO_FIELD = "dezzy_banner_video"
        const val SONG_FIELD = "dezzy_song"

        const val NAME_MAX = 30
        const val USERNAME_MIN = 3
        const val USERNAME_MAX = 20
        const val ABOUT_MAX = 160

        private val json = Json { ignoreUnknownKeys = true }

        /** Lowercase letters, digits, dot and underscore. */
        fun cleanUsername(raw: String): String =
            raw.trim().removePrefix("@").lowercase().filter { it in 'a'..'z' || it in '0'..'9' || it == '.' || it == '_' }.take(USERNAME_MAX)

        fun isValidUsername(value: String): Boolean =
            value.length in USERNAME_MIN..USERNAME_MAX && cleanUsername(value) == value

        /** Reads a kind 0 event; null when it is not one or its content is not JSON. */
        fun fromEvent(event: NostrEvent): SocialUser? {
            if (event.kind != Kinds.METADATA) return null
            return runCatching {
                val o = json.parseToJsonElement(event.content).jsonObject
                fun str(key: String) = o[key]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
                SocialUser(
                    pubkey = event.pubkey,
                    name = (str("display_name") ?: str("name") ?: "").take(NAME_MAX * 3),
                    username = cleanUsername(str("name") ?: ""),
                    about = (str("about") ?: "").take(ABOUT_MAX * 3),
                    picture = str("picture")?.takeIf { it.startsWith("https://") },
                    banner = str("banner")?.takeIf { it.startsWith("https://") },
                    bannerVideo = str(BANNER_VIDEO_FIELD)?.takeIf { it.startsWith("https://") },
                    song = (o[SONG_FIELD] as? JsonObject)?.let(::songFrom),
                    isPrivate = o[PRIVATE_FIELD]?.jsonPrimitive?.booleanOrNull ?: false,
                    updatedAt = event.createdAt,
                )
            }.getOrNull()
        }

        private fun songFrom(o: JsonObject): ProfileSong? {
            val id = o["id"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: return null
            return ProfileSong(
                id = id,
                title = o["title"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                artist = o["artist"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                thumbnail = o["thumb"]?.jsonPrimitive?.contentOrNull?.takeIf { it.startsWith("https://") },
            )
        }
    }
}

/** A follow request, waiting for an answer. [createdAt] is in seconds. */
@Serializable
@Immutable
data class SocialRequest(val pubkey: String, val createdAt: Long)

@Serializable
@Immutable
data class PrivacySettings(
    /** Private account: only friends see the posts, new people have to send a request. */
    val isPrivate: Boolean = false,
    val whoCanWrite: WhoCanWrite = WhoCanWrite.EVERYONE,
    /** Publish what I am listening to (NIP-38, public on Nostr). Off until I turn it on. */
    val shareListening: Boolean = false,
    val showFriends: Boolean = false,
    val appearNearby: Boolean = false,
) {
    /** The status is public on Nostr, so a private account never publishes it, whatever was chosen before. */
    val listeningOn: Boolean get() = !isPrivate && shareListening
}
