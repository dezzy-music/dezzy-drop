package com.mochyy.mochymusic.extras

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** the weather when a song sounded; [condition] is the name of a clima Condicion; every field can be missing */
data class WeatherSnap(val tempC: Int?, val condition: String?, val place: String?)

/**
 * The Extras' own small JSON files in the app's private folder (the Room database is never touched):
 * saved radio edits, the diary notes the person corrected and the weather stamped on diary moments.
 */
class ExtrasStore(context: Context) {
    private val dir = File(context.filesDir, "extras").apply { mkdirs() }
    private val lock = Any()

    private fun read(name: String): JSONObject = runCatching { JSONObject(File(dir, name).readText()) }.getOrDefault(JSONObject())

    private fun write(name: String, json: JSONObject) {
        runCatching {
            val file = File(dir, name)
            val tmp = File(dir, "$name.tmp")
            tmp.writeText(json.toString())
            tmp.renameTo(file)
        }
    }

    fun radioEdit(songId: String): List<Segment>? = synchronized(lock) {
        val arr = read("radio_edits.json").optJSONArray(songId) ?: return null
        List(arr.length()) { i -> arr.getJSONArray(i).let { Segment(it.getLong(0), it.getLong(1)) } }
    }

    fun saveRadioEdit(songId: String, cuts: List<Segment>) = synchronized(lock) {
        val root = read("radio_edits.json")
        root.put(songId, JSONArray().also { a -> cuts.forEach { a.put(JSONArray().put(it.startMs).put(it.endMs)) } })
        write("radio_edits.json", root)
    }

    private fun diaryKey(songId: String, epochDay: Long) = "$songId|$epochDay"

    fun note(songId: String, epochDay: Long): String? = synchronized(lock) {
        read("diary.json").optJSONObject("notes")?.optString(diaryKey(songId, epochDay), "")?.takeIf { it.isNotBlank() }
    }

    fun saveNote(songId: String, epochDay: Long, text: String) = synchronized(lock) {
        val root = read("diary.json")
        val notes = root.optJSONObject("notes") ?: JSONObject().also { root.put("notes", it) }
        if (text.isBlank()) notes.remove(diaryKey(songId, epochDay)) else notes.put(diaryKey(songId, epochDay), text.trim())
        write("diary.json", root)
    }

    fun weather(songId: String, epochDay: Long): WeatherSnap? = synchronized(lock) {
        val o = read("diary.json").optJSONObject("weather")?.optJSONObject(diaryKey(songId, epochDay)) ?: return null
        WeatherSnap(
            tempC = if (o.has("t")) o.optInt("t") else null,
            condition = o.optString("c", "").ifBlank { null },
            place = o.optString("p", "").ifBlank { null },
        )
    }

    fun stampWeather(songId: String, epochDay: Long, snap: WeatherSnap): Unit = synchronized(lock) {
        val root = read("diary.json")
        val all = root.optJSONObject("weather") ?: JSONObject().also { root.put("weather", it) }
        val key = diaryKey(songId, epochDay)
        if (all.has(key)) return
        all.put(key, JSONObject().apply {
            snap.tempC?.let { put("t", it) }
            snap.condition?.let { put("c", it) }
            snap.place?.let { put("p", it) }
        })
        write("diary.json", root)
    }
}
