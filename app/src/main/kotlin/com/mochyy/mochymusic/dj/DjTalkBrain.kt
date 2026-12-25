// DjTalkBrain.kt: when the host speaks. No Android in here, so it can be tested on its own.
package com.mochyy.mochymusic.dj

/**
 * The host doesn't count songs. Each song that is about to start is a chance to speak: silence makes it
 * likelier, a good reason more so, and what the listener is doing can forbid it. The rest is luck.
 */
internal object DjTalkBrain {

    enum class Reason { NEW_BLOCK, LOVED, NEW_TO_YOU, LATER_NOW, AFTER_SKIPS, LONG_SILENCE, JUST_BECAUSE }

    data class Moment(
        /** songs and minutes of music since the last words */
        val songsSince: Int,
        val minutesSince: Double,
        /** the next song opens a part of the session with its own idea */
        val blockStarts: Boolean = false,
        /** the next song is one the listener doesn't know */
        val newToYou: Boolean = false,
        /** the song before was new and was heard whole or liked */
        val lovedPrevious: Boolean = false,
        /** morning became afternoon, afternoon became night */
        val dayPartChanged: Boolean = false,
        /** songs skipped one after another, counting the last */
        val skipsInRow: Int = 0,
    )

    const val START = "start"
    const val OFTEN = "often"

    /** Why to speak now, or null to let the music play. [dice] is 0 to 1; [mood] is how chatty this session came out, around 1. */
    fun decide(m: Moment, mode: String, dice: Double, mood: Double = 1.0): Reason? {
        if (mode == START || m.songsSince <= 0) return null
        val chatty = mode == OFTEN
        // someone hunting for a song doesn't want a speech; at the third skip the host asks what's wrong, once
        if (m.skipsInRow > 0) {
            return Reason.AFTER_SKIPS.takeIf { m.skipsInRow == 3 && m.minutesSince >= 1.0 && dice < 0.8 }
        }
        val rest = if (chatty) 2.0 else 3.5
        if (m.minutesSince < rest) return null
        val limit = if (chatty) 12.0 else 24.0
        if (m.minutesSince >= limit) return Reason.LONG_SILENCE

        val silence = (m.minutesSince - rest) / (limit - rest)
        var chance = (if (chatty) 0.22 else 0.05) + silence * 0.5
        if (m.blockStarts) chance += 0.32
        if (m.lovedPrevious) chance += 0.18
        if (m.newToYou) chance += 0.12
        if (m.dayPartChanged) chance += 0.25
        if (dice >= (chance * mood).coerceIn(0.0, 0.92)) return null
        return when {
            m.dayPartChanged -> Reason.LATER_NOW
            m.blockStarts -> Reason.NEW_BLOCK
            m.lovedPrevious -> Reason.LOVED
            m.newToYou -> Reason.NEW_TO_YOU
            silence > 0.6 -> Reason.LONG_SILENCE
            else -> Reason.JUST_BECAUSE
        }
    }

    /** 0 small hours, 1 morning, 2 afternoon, 3 night */
    fun dayPart(hour: Int): Int = when (hour) {
        in 0..5 -> 0
        in 6..12 -> 1
        in 13..19 -> 2
        else -> 3
    }

    /** What to tell the writer about why the host opens their mouth. */
    fun hint(reason: Reason): String? = when (reason) {
        Reason.NEW_BLOCK -> null // the block already says it
        Reason.LOVED -> "Al oyente le gustó la canción anterior, que no conocía: dale continuidad con naturalidad."
        Reason.NEW_TO_YOU -> "El oyente no conoce esta canción: dale un motivo para quedarse a escucharla."
        Reason.LATER_NOW -> "Acaba de cambiar el momento del día (mañana, tarde o noche): coméntalo de pasada."
        Reason.AFTER_SKIPS -> "El oyente se ha saltado tres canciones seguidas: tómalo con humor, sin regañar, y di que cambias de rumbo."
        Reason.LONG_SILENCE -> "Llevas rato callado dejando sonar la música: vuelve con naturalidad."
        Reason.JUST_BECAUSE -> "Es un comentario espontáneo y breve entre canciones."
    }
}
