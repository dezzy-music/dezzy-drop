// Dezzy Project Original (2026)
// Dezzy (github.com/dezzy-music)
// Licensed Under GPL-3.0 | see git history for contributors

package com.mochyy.mochymusic.assistant.phrases

/**
 * Turns what was said into an action, or null when it isn't sure: it never guesses.
 * [books] go in order of trust, the first one that knows the phrase answers.
 * [exactOnly] are the actions that need every word right, the ones that delete things.
 */
class PhraseMatcher(
    books: List<Phrasebook>,
    private val exactOnly: Set<String> = emptySet(),
    private val isGenre: (String) -> Boolean = { false },
) {
    private sealed interface Part {
        /** one of these, each a run of plain words */
        class Fixed(val options: List<List<String>>) : Part
        class Slot(val name: String) : Part
    }

    private class Template(val action: String, val parts: List<Part>)

    private class Hit(val action: String, val fixed: Int, val fuzzy: Int, val slots: Map<String, String>) {
        val score get() = fixed * 10 - fuzzy * 6
    }

    private val shelves: List<List<Template>> = books.map { book ->
        book.phrases.flatMap { (action, lines) -> lines.mapNotNull { template(action, it, book.groups) } }
    }
    private val vocabulary: Set<String> = shelves.flatten().flatMap { t ->
        t.parts.filterIsInstance<Part.Fixed>().flatMap { it.options.flatten() }
    }.toSet()

    /**
     * Several orders in one breath: "pon cumbia y súbele". Split only where both sides are orders on their own,
     * so a song with an "y" in its name stays whole.
     */
    fun matchAll(text: String): List<Heard> {
        val said = words(text)
        for (at in 1 until said.size - 1) {
            if (said[at].plain !in Links) continue
            val tail = said.drop(at + 1).dropWhile { it.plain in Links }
            // a lone short word after the "y" is far more likely the end of a name
            if (tail.isEmpty() || (tail.size == 1 && tail[0].plain.length < 6)) continue
            val first = match(said.take(at).joinToString(" ") { it.said }) ?: continue
            val rest = matchAll(tail.joinToString(" ") { it.said })
            if (rest.isNotEmpty() && rest.none { it.action in Answers }) return (listOf(first) + rest).take(MaxOrders)
        }
        return listOfNotNull(match(text))
    }

    fun match(text: String): Heard? {
        val said = words(text)
        if (said.isEmpty() || said.size > MaxWords) return null
        // the small voice packs write "agrega la" for "agrégala", so both ways of reading it are tried
        val readings = listOf(said, joined(said)).distinctBy { reading -> reading.map { it.plain } }
        for (shelf in shelves) {
            val hits = shelf.flatMap { template -> readings.flatMap { hits(template, it) } }
            if (hits.isNotEmpty()) return choose(hits)
        }
        return null
    }

    private fun choose(hits: List<Hit>): Heard? {
        val best = hits.maxOf { it.score }
        val top = hits.filter { it.score == best }
        // "pon algo de rock" and "pon algo de Juanes" are said the same way, only the name tells them apart
        val genre = top.firstOrNull { it.action == PlayGenre }
        val pick = when {
            genre != null && isGenre(genre.slots[GenreSlot].orEmpty()) -> genre
            else -> {
                val others = top.filter { it.action != PlayGenre }
                if (others.isEmpty()) genre else others.first().takeIf { first -> others.all { it.action == first.action } }
            }
        } ?: return null
        return Heard(pick.action, pick.slots)
    }

    private fun hits(template: Template, said: List<Word>): List<Hit> {
        val found = mutableListOf<Hit>()
        val slots = LinkedHashMap<String, String>()
        val allowed = if (template.action in exactOnly || said.size < 2) 0 else 1

        fun walk(part: Int, at: Int, fixed: Int, fuzzy: Int) {
            if (part == template.parts.size) {
                if (at == said.size) found += Hit(template.action, fixed, fuzzy, slots.toMap())
                return
            }
            when (val piece = template.parts[part]) {
                is Part.Fixed -> for (option in piece.options) {
                    if (at + option.size > said.size) continue
                    var wrong = 0
                    for (i in option.indices) {
                        val heard = said[at + i].plain
                        if (heard == option[i]) continue
                        // a real word of the book isn't a mishearing of another one: "sube" is never "nube"
                        if (heard !in vocabulary && misheard(heard, option[i])) wrong++ else wrong = Int.MAX_VALUE / 2
                        if (fuzzy + wrong > allowed) break
                    }
                    if (fuzzy + wrong <= allowed) walk(part + 1, at + option.size, fixed + option.size, fuzzy + wrong)
                }
                is Part.Slot -> {
                    val left = template.parts.size - part - 1
                    // the longest name first: "Flor de Loto de Héroes" is the song "Flor de Loto"
                    for (end in (said.size - left) downTo (at + 1)) {
                        val value = said.subList(at, end).joinToString(" ") { it.said }
                        if (!fits(piece.name, value)) continue
                        slots[piece.name] = value
                        walk(part + 1, end, fixed, fuzzy)
                        slots.remove(piece.name)
                    }
                }
            }
        }
        walk(0, 0, 0, 0)
        return found
    }

    private fun fits(slot: String, value: String): Boolean = when (slot) {
        "numero" -> Numbers.parse(value) != null
        "minutos" -> Numbers.minutes(value) != null
        else -> true
    }

    private fun joined(said: List<Word>): List<Word> {
        val out = mutableListOf<Word>()
        var i = 0
        while (i < said.size) {
            val next = said.getOrNull(i + 1)
            val both = if (next == null) null else said[i].plain + next.plain
            when {
                both == "dejota" -> { out += Word("dj"); i += 2 }
                next != null && next.plain in Clitics && both in vocabulary -> { out += Word(said[i].said + next.said); i += 2 }
                else -> { out += said[i]; i++ }
            }
        }
        return out
    }

    private companion object {
        const val MaxWords = 40
        const val MaxOrders = 4
        val Links = setOf("y", "luego", "despues", "and", "then")

        /** these answer a question on screen, they are never a second order */
        val Answers = setOf("pick", "cancel", "undo")
        const val PlayGenre = "play_genre"
        const val GenreSlot = "genero"
        val Clitics = setOf("la", "lo", "le", "las", "los", "te", "me")
        val Pieces = Regex("<([a-z]+)>|\\{([a-z]+)\\}|[^<{]+")

        fun template(action: String, line: String, groups: Map<String, List<String>>): Template? {
            val parts = mutableListOf<Part>()
            for (piece in Pieces.findAll(line)) {
                val group = piece.groupValues[1]
                val slot = piece.groupValues[2]
                when {
                    group.isNotEmpty() -> {
                        val options = groups[group]?.map { option -> words(option).map { it.plain } }?.filter { it.isNotEmpty() }
                        if (options.isNullOrEmpty()) return null
                        parts += Part.Fixed(options)
                    }
                    slot.isNotEmpty() -> parts += Part.Slot(slot)
                    else -> words(piece.value).map { it.plain }.takeIf { it.isNotEmpty() }?.let { parts += Part.Fixed(listOf(it)) }
                }
            }
            // a phrase that is only a slot would answer to everything
            return Template(action, parts).takeIf { t -> t.parts.any { it is Part.Fixed } }
        }

        /** one letter off in a word long enough for that to be an accident */
        fun misheard(heard: String, meant: String): Boolean {
            if (meant.length < 5 || kotlin.math.abs(heard.length - meant.length) > 1) return false
            var i = 0
            while (i < heard.length && i < meant.length && heard[i] == meant[i]) i++
            var a = heard.length
            var b = meant.length
            while (a > i && b > i && heard[a - 1] == meant[b - 1]) { a--; b-- }
            return a - i <= 1 && b - i <= 1
        }
    }
}
