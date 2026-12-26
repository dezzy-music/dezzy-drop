/*
 * Dezzy Project Original (2026)
 * Dezzy (github.com/dezzy-music)
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.mochyy.mochymusic.assistant.ear

import com.mochyy.mochymusic.assistant.AssistantState

/** How the name sounds to a voice pack, which only knows words from its dictionary. */
internal object NameSounds {
    private val Dezzy = mapOf(
        "es" to listOf("desi", "daisy", "deci"),
        "en" to listOf("desi", "daisy", "dizzy", "dizzie"),
    )

    fun of(state: AssistantState, lang: String): List<String> =
        (state.nameHeard + listOf(state.name.lowercase()) + if (state.name.equals("Dezzy", true)) Dezzy[lang] ?: Dezzy.getValue("en") else emptyList())
            .map { it.trim().lowercase() }.filter { it.isNotEmpty() }.distinct().take(8)
}

/** The orders said most, heard at once and without mistakes right after the name. Everything else gets a second listen. */
internal object FixedOrders {
    private val es = listOf(
        "pausa", "pausa la música", "para", "para la música", "detente", "sigue", "continúa", "reproduce", "siguiente", "siguiente canción", "la siguiente",
        "pasa la canción", "cambia la canción", "otra", "anterior", "la anterior", "regresa", "canción anterior", "sube el volumen", "sube", "más fuerte",
        "baja el volumen", "baja", "bájale", "más bajo", "silencio", "cállate", "me gusta", "ya no me gusta", "guárdala", "descárgala", "repite", "repite esta",
        "no repitas", "aleatorio", "qué canción es", "qué canción es esta", "cómo se llama", "quién canta", "quién la canta", "pon mis me gusta",
        "pon mi música", "pon algo parecido", "desde el principio", "deshacer", "cancela",
    )
    private val en = listOf(
        "pause", "pause the music", "stop", "stop the music", "play", "resume", "continue", "next", "next song", "skip", "skip this song", "previous",
        "previous song", "go back", "volume up", "turn it up", "louder", "volume down", "turn it down", "quieter", "mute", "like this song", "i like this",
        "unlike", "save it", "download it", "repeat", "repeat this song", "stop repeating", "shuffle", "what song is this", "who sings this", "who is singing",
        "play my likes", "play my music", "play something similar", "start over", "undo", "cancel",
    )

    fun of(lang: String): List<String> = when (lang) { "es" -> es; "en" -> en; else -> emptyList() }
}
