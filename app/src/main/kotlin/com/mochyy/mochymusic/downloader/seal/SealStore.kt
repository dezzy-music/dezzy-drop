// Ported from Seal (github.com/JunkFood02/Seal), GPL-3.0, adapted for Dezzy.
// Seal keeps templates, cookie profiles and the download history in a Room database. Dezzy must not touch
// its own database schema, so these live as small JSON files in the app's private folder.
package com.mochyy.mochymusic.downloader.seal

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import org.json.JSONObject
import java.io.File

object SealStore {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private lateinit var dir: File
    private var started = false

    private val mutableHistory = MutableStateFlow<List<SealRecord>>(emptyList())
    private val mutableTemplates = MutableStateFlow<List<CommandTemplate>>(emptyList())
    private val mutableProfiles = MutableStateFlow<List<CookieProfile>>(emptyList())

    val history: StateFlow<List<SealRecord>> = mutableHistory
    val templates: StateFlow<List<CommandTemplate>> = mutableTemplates
    val cookieProfiles: StateFlow<List<CookieProfile>> = mutableProfiles

    /** The private folder of the downloader. Cookies and templates never leave it. */
    fun root(context: Context): File = File(context.applicationContext.filesDir, "seal").also { it.mkdirs() }

    @Synchronized
    fun init(context: Context) {
        if (started) return
        SealPrefs.init(context)
        dir = root(context)
        mutableHistory.value = read("history.json", ListSerializer(SealRecord.serializer()))
        mutableTemplates.value = read("templates.json", ListSerializer(CommandTemplate.serializer()))
        mutableProfiles.value = read("cookies.json", ListSerializer(CookieProfile.serializer()))
        started = true
        migrateOldHistory(context.applicationContext)
    }

    private fun <T> read(name: String, serializer: kotlinx.serialization.KSerializer<List<T>>): List<T> =
        runCatching { File(dir, name).takeIf { it.isFile }?.readText()?.let { json.decodeFromString(serializer, it) } }
            .getOrNull().orEmpty()

    @Synchronized
    private fun <T> write(name: String, serializer: kotlinx.serialization.KSerializer<List<T>>, value: List<T>) {
        runCatching {
            val target = File(dir, name)
            val temp = File(dir, "$name.tmp")
            temp.writeText(json.encodeToString(serializer, value))
            if (!temp.renameTo(target)) {
                target.delete()
                temp.renameTo(target)
            }
        }
    }

    // ---- history

    fun addRecord(record: SealRecord) {
        mutableHistory.update { listOf(record) + it.filterNot { old -> old.id == record.id } }
        write("history.json", ListSerializer(SealRecord.serializer()), mutableHistory.value)
    }

    fun removeRecord(id: String) {
        mutableHistory.update { list -> list.filterNot { it.id == id } }
        write("history.json", ListSerializer(SealRecord.serializer()), mutableHistory.value)
    }

    // ---- command templates

    fun upsertTemplate(template: CommandTemplate): CommandTemplate {
        val saved = if (template.id == 0) template.copy(id = (mutableTemplates.value.maxOfOrNull { it.id } ?: 0) + 1) else template
        mutableTemplates.update { list ->
            if (list.any { it.id == saved.id }) list.map { if (it.id == saved.id) saved else it } else list + saved
        }
        write("templates.json", ListSerializer(CommandTemplate.serializer()), mutableTemplates.value)
        return saved
    }

    fun deleteTemplate(id: Int) {
        mutableTemplates.update { list -> list.filterNot { it.id == id } }
        write("templates.json", ListSerializer(CommandTemplate.serializer()), mutableTemplates.value)
    }

    /** Seal: PreferenceUtil.getTemplate / initializeTemplateSample. */
    fun selectedTemplate(sampleName: String): CommandTemplate {
        val list = mutableTemplates.value
        list.firstOrNull { it.id == SealPrefs.getInt(SealKeys.TEMPLATE_ID) }?.let { return it }
        list.firstOrNull()?.let { return it }
        val sample = upsertTemplate(CommandTemplate(0, sampleName, SEAL_TEMPLATE_EXAMPLE))
        SealPrefs.putInt(SealKeys.TEMPLATE_ID, sample.id)
        return sample
    }

    // ---- cookie profiles

    fun upsertProfile(profile: CookieProfile): CookieProfile {
        val saved = if (profile.id == 0) profile.copy(id = (mutableProfiles.value.maxOfOrNull { it.id } ?: 0) + 1) else profile
        mutableProfiles.update { list ->
            if (list.any { it.id == saved.id }) list.map { if (it.id == saved.id) saved else it } else list + saved
        }
        write("cookies.json", ListSerializer(CookieProfile.serializer()), mutableProfiles.value)
        return saved
    }

    fun deleteProfile(id: Int) {
        mutableProfiles.update { list -> list.filterNot { it.id == id } }
        write("cookies.json", ListSerializer(CookieProfile.serializer()), mutableProfiles.value)
    }

    // ---- tasks that were not finished when the app closed

    fun readTasks(): String? = runCatching { File(dir, "tasks.json").takeIf { it.isFile }?.readText() }.getOrNull()

    @Synchronized
    fun writeTasks(text: String) {
        runCatching { File(dir, "tasks.json").writeText(text) }
    }

    // ---- the old downloader's list ("link-downloads" preferences, keys "saved:<id>")

    private fun migrateOldHistory(context: Context) {
        if (SealPrefs.getBoolean(SealKeys.HISTORY_MIGRATED)) return
        val old = context.getSharedPreferences("link-downloads", Context.MODE_PRIVATE)
        val migrated = old.all.filterKeys { it.startsWith("saved:") }.mapNotNull { (key, entry) ->
            runCatching {
                val item = JSONObject(entry as String)
                val kind = when (item.getString("kind")) {
                    "VIDEO" -> SEAL_KIND_VIDEO
                    "IMAGE" -> SEAL_KIND_IMAGE
                    else -> SEAL_KIND_AUDIO
                }
                val detail = when (val raw = item.getString("kind")) {
                    "MP3", "M4A", "OPUS" -> raw
                    else -> ""
                }
                SealRecord(
                    id = "old-" + key.removePrefix("saved:"), title = item.getString("title"),
                    target = item.getString("target"), kind = kind, detail = detail, time = item.optLong("time"),
                )
            }.getOrNull()
        }
        if (migrated.isNotEmpty()) {
            val merged = (mutableHistory.value + migrated).distinctBy { it.id }.sortedByDescending { it.time }
            mutableHistory.value = merged
            write("history.json", ListSerializer(SealRecord.serializer()), merged)
        }
        SealPrefs.putBoolean(SealKeys.HISTORY_MIGRATED, true)
    }
}
