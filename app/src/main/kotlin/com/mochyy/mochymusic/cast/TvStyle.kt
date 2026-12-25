package com.mochyy.mochymusic.cast

/** The screens Dezzy's own receiver draws on the tv; [wire] is the number its page understands. */
enum class TvStyle(val wire: Int) {
    LYRICS(1),
    COVER(2),
    POLAROID(3),
    VIDEO(4),
    RING(5),
    PULSE(6),
    ;

    companion object {
        /** The 4 top-level cards a person chooses from for songs; LYRICS is toggled under COVER ("With lyrics"). */
        val choices = listOf(COVER, POLAROID, RING, PULSE)

        /** All song styles that may be saved in [CastTvStyleKey], keeping full backward compatibility. */
        val storedChoices = listOf(COVER, LYRICS, POLAROID, RING, PULSE)

        /** Maps any previously saved name to its TvStyle, defaulting to COVER. */
        fun of(name: String?): TvStyle = storedChoices.firstOrNull { it.name == name } ?: COVER
    }
}

/** What the tv is playing, for the phone's control card. */
data class CastNow(
    val title: String,
    val subtitle: String,
    val artworkUrl: String?,
    val live: Boolean = false,
    val canSkip: Boolean = true,
)
