// Dezzy Project Original (2026)
// Dezzy (github.com/dezzy-music)
// Licensed Under GPL-3.0 | see git history for contributors

package com.mochyy.mochymusic.assistant.phrases

/** Numbers the way people say them, in the languages the assistant listens to. */
object Numbers {
    private val Units = mapOf(
        "cero" to 0, "un" to 1, "uno" to 1, "una" to 1, "dos" to 2, "tres" to 3, "cuatro" to 4, "cinco" to 5, "seis" to 6,
        "siete" to 7, "ocho" to 8, "nueve" to 9, "diez" to 10, "once" to 11, "doce" to 12, "trece" to 13, "catorce" to 14,
        "quince" to 15, "dieciseis" to 16, "diecisiete" to 17, "dieciocho" to 18, "diecinueve" to 19, "veinte" to 20,
        "veintiun" to 21, "veintiuno" to 21, "veintidos" to 22, "veintitres" to 23, "veinticuatro" to 24, "veinticinco" to 25,
        "veintiseis" to 26, "veintisiete" to 27, "veintiocho" to 28, "veintinueve" to 29, "treinta" to 30, "cuarenta" to 40,
        "cincuenta" to 50, "sesenta" to 60, "setenta" to 70, "ochenta" to 80, "noventa" to 90, "cien" to 100,
        "zero" to 0, "one" to 1, "a" to 1, "an" to 1, "two" to 2, "three" to 3, "four" to 4, "five" to 5, "six" to 6, "seven" to 7,
        "eight" to 8, "nine" to 9, "ten" to 10, "eleven" to 11, "twelve" to 12, "thirteen" to 13, "fourteen" to 14,
        "fifteen" to 15, "sixteen" to 16, "seventeen" to 17, "eighteen" to 18, "nineteen" to 19, "twenty" to 20, "thirty" to 30,
        "forty" to 40, "fifty" to 50, "sixty" to 60, "seventy" to 70, "eighty" to 80, "ninety" to 90, "hundred" to 100,
    )
    private val Ordinals = mapOf(
        "primera" to 1, "primero" to 1, "primer" to 1, "segunda" to 2, "segundo" to 2, "tercera" to 3, "tercero" to 3, "tercer" to 3,
        "first" to 1, "second" to 2, "third" to 3,
    )
    private val Hours = setOf("hora", "horas", "hour", "hours")
    private val Minutes = setOf("minuto", "minutos", "minute", "minutes")
    private val Half = setOf("media", "half")
    private val Joints = setOf("y", "and", "por", "ciento", "percent")

    /** "treinta y cinco", "35", "la segunda" → a number, or null when any word isn't one */
    fun parse(text: String): Int? = number(words(text).map { it.plain }, ordinals = true)

    private fun number(said: List<String>, ordinals: Boolean): Int? {
        val parts = said.filter { it !in Joints }
        if (parts.isEmpty()) return null
        if (ordinals && parts.size == 1) Ordinals[parts[0]]?.let { return it }
        var total = 0
        var last = Int.MAX_VALUE
        for (part in parts) {
            val value = part.toIntOrNull() ?: Units[part] ?: return null
            // only tens followed by units make one number: "treinta cinco", never "cinco treinta"
            if (total > 0 && !(last in 20..90 && last % 10 == 0 && value in 1..9)) {
                if (part == "hundred" && total in 1..9) { total *= 100; last = 100; continue }
                return null
            }
            total += value
            last = value
        }
        return total
    }

    /** "media hora", "una hora y media", "hora y cuarto" not included, "20 minutos" → minutes */
    fun minutes(text: String): Int? {
        val said = words(text).map { it.plain }.filter { it !in Minutes }
        val hour = said.indexOfFirst { it in Hours }
        if (hour < 0) return number(said, ordinals = false)?.takeIf { it > 0 }
        val before = said.take(hour)
        val after = said.drop(hour + 1).filter { it !in Joints && it != "a" }
        val hours = before.filter { it !in Half && !(it in setOf("a", "an") && before.any { w -> w in Half }) }
        val whole = when {
            hours.isNotEmpty() -> (number(hours, ordinals = false) ?: return null) * 60
            before.any { it in Half } -> 0
            else -> return null
        }
        val half = if (before.any { it in Half }) 30 else 0
        val rest = when {
            after.isEmpty() -> 0
            after.all { it in Half } -> 30
            else -> number(after, ordinals = false) ?: return null
        }
        return (whole + half + rest).takeIf { it > 0 }
    }
}
