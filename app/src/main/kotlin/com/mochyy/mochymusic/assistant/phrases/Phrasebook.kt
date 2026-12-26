// Dezzy Project Original (2026)
// Dezzy (github.com/dezzy-music)
// Licensed Under GPL-3.0 | see git history for contributors

package com.mochyy.mochymusic.assistant.phrases

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** The phrases of one language: `<group>` stands for any of its words, `{slot}` for the part that changes. */
@Serializable
data class Phrasebook(
    val format: Int = 1,
    val lang: String = "",
    val version: Int = 0,
    val groups: Map<String, List<String>> = emptyMap(),
    val phrases: Map<String, List<String>> = emptyMap(),
) {
    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        /** null when the text isn't a book this version can read */
        fun parse(text: String): Phrasebook? =
            runCatching { json.decodeFromString(serializer(), text) }.getOrNull()?.takeIf { it.format == 1 && it.phrases.isNotEmpty() }
    }
}

/** What was understood: the action's stable id and the words said in its slots, as they were said. */
data class Heard(val action: String, val slots: Map<String, String>) {
    operator fun get(slot: String): String? = slots[slot]
}

internal class Word(val said: String) {
    val plain: String = plain(said)
}

private val Marks = Regex("[\\u0300-\\u036f]")
private val Punctuation = Regex("[^\\p{L}\\p{M}\\p{N}' ]")

/** lower case and without accents, so a dictation and a typed phrase meet */
internal fun plain(text: String): String =
    java.text.Normalizer.normalize(text.lowercase(), java.text.Normalizer.Form.NFD).replace(Marks, "").replace("'", "")

internal fun words(text: String): List<Word> =
    text.replace('’', '\'').replace(Punctuation, " ").split(' ').filter { it.isNotBlank() }.map(::Word).filter { it.plain.isNotEmpty() }
