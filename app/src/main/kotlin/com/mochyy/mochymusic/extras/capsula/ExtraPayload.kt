// ExtraPayload.kt: what is inside a capsule or a dedication before it is encrypted: songs, an optional note, an optional voice
// recording (AAC m4a, base64) and, for a dedication, the moment of the song where the voice appears.

package com.mochyy.mochymusic.extras.capsula

import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject

data class ExtraSong(val id: String, val title: String, val artist: String, val thumb: String)

class ExtraPayload(
    val note: String,
    val songs: List<ExtraSong>,
    val voice: ByteArray?,
    val voiceSeconds: Int,
    /** Dedication: where in the song the voice starts, in ms. */
    val atMs: Long,
) {
    fun toBytes(): ByteArray = JSONObject()
        .put("v", 1).put("note", note).put("secs", voiceSeconds).put("at", atMs)
        .put("songs", JSONArray(songs.map { JSONObject().put("id", it.id).put("t", it.title).put("a", it.artist).put("i", it.thumb) }))
        .also { if (voice != null) it.put("voice", Base64.encodeToString(voice, Base64.NO_WRAP)) }
        .toString().toByteArray()

    companion object {
        fun parse(bytes: ByteArray): ExtraPayload? = runCatching {
            val j = JSONObject(String(bytes))
            val list = j.optJSONArray("songs") ?: JSONArray()
            ExtraPayload(
                note = j.optString("note").take(500),
                songs = (0 until minOf(list.length(), 30)).mapNotNull {
                    val s = list.getJSONObject(it)
                    val id = s.optString("id")
                    if (!Regex("[A-Za-z0-9_-]{6,32}").matches(id)) null else ExtraSong(id, s.optString("t").take(200), s.optString("a").take(200), s.optString("i").take(500))
                },
                voice = j.optString("voice").takeIf { it.isNotEmpty() }?.let { Base64.decode(it, Base64.DEFAULT) },
                voiceSeconds = j.optInt("secs", 0).coerceIn(0, 120),
                atMs = j.optLong("at", 0L).coerceAtLeast(0L),
            )
        }.getOrNull()
    }
}
