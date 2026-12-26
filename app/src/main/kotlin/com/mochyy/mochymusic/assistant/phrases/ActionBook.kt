/*
 * Dezzy Project Original (2026)
 * Dezzy (github.com/dezzy-music)
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.mochyy.mochymusic.assistant.phrases

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class ActionRule(val huecos: List<String> = emptyList(), val confirma: Boolean = false, val personal: Boolean = false)

@Serializable
private data class ActionFile(val format: Int = 1, val acciones: Map<String, ActionRule> = emptyMap())

/** Every action the assistant knows, the same list the server checks against. */
object ActionBook {
    @Volatile private var loaded: Map<String, ActionRule>? = null

    fun rules(context: Context): Map<String, ActionRule> = loaded ?: runCatching {
        val text = context.assets.open("assistant/acciones.json").use { it.readBytes().decodeToString() }
        Json { ignoreUnknownKeys = true }.decodeFromString(ActionFile.serializer(), text).acciones
    }.getOrDefault(emptyMap()).also { loaded = it }
}

/** Whether a taught phrase may be shared: the same checks as the server, so what can't go is never sent. */
object ShareRules {
    val Languages = listOf("en", "es", "ru", "de", "az", "fr", "pt", "zh-CN", "hi", "ar", "ja", "ko", "id", "vi", "tr")
    private val Slot = Regex("\\{([a-z]+)\\}")
    private val Letters = Regex("\\p{L}{2}|[\\u3040-\\u30ff\\u3400-\\u9fff\\uac00-\\ud7af]")
    private val Allowed = Regex("^[\\p{L}\\p{M}\\p{N} '’¿?¡!,.\\-\\u200c\\u200d]+$")
    private val Link = Regex("www|https?|\\p{L}\\.\\p{L}")

    fun clean(text: String): String =
        java.text.Normalizer.normalize(text.lowercase(), java.text.Normalizer.Form.NFC).trim().replace(Regex("\\s+"), " ")

    fun canShare(text: String, rule: ActionRule?, fixed: Map<String, String>): Boolean {
        if (rule == null || rule.confirma || rule.personal || fixed.isNotEmpty() || text.length > 80) return false
        val slots = Slot.findAll(text).map { it.groupValues[1] }.toList()
        if (slots.size != slots.toSet().size || slots.any { it !in rule.huecos }) return false
        if (rule.huecos.isNotEmpty() && slots.isEmpty()) return false
        val words = text.replace(Slot, " ")
        if ('{' in words || '}' in words) return false
        if (!Letters.containsMatchIn(words) || !Allowed.matches(words)) return false
        if (Regex("\\p{N}{4,}").containsMatchIn(words.replace(Regex("[\\s.\\-]"), ""))) return false
        return !Link.containsMatchIn(words)
    }
}
