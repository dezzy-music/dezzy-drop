// TimeMachineEpochs.kt: the eras of the "one device for every era" picker, from the clay tablet (about 1400 BC) to today. Plain data, no Android
// code, so it can be tested alone. TimeMachineRules.Era (the device of the home card) is a different, shorter list and stays as it was.

package com.mochyy.mochymusic.timemachine

import com.mochyy.mochymusic.R

object TimeMachineEpochs {
    /** Marks "the year we are in": the hits of the last era follow the calendar. */
    const val CURRENT_YEAR = -1

    /**
     * @param startYear first year of the era (negative = before Christ); [endYear] is the last one (inclusive)
     * @param scene the scene of assets/viaje3d/epocas.js that draws its device
     * @param dateRes the written date when it is not just the year (null: show [startYear]); texts are all string resources
     * @param hitsYear the year whose hits can be played ([CURRENT_YEAR] for today), or null when the era has no catalogue music
     * @param workQuery name of a public-domain work to search when there is no catalogue music of the era
     * @param tint two colours (0xRRGGBB) for the 3D before a real cover arrives
     */
    class Epoch(
        val startYear: Int,
        val endYear: Int,
        val scene: String,
        val dateRes: Int?,
        val deviceRes: Int,
        val titleRes: Int,
        val lineRes: Int,
        val hitsYear: Int?,
        val workQuery: String?,
        val tint: Int,
        val tint2: Int,
    )

    val all: List<Epoch> = listOf(
        Epoch(-1400, -1301, "tablilla", R.string.epocas_date_bc1400, R.string.epocas_dev_0, R.string.epocas_title_0, R.string.epocas_line_0, null, "Hurrian Hymn to Nikkal", 0xD2432B, 0xF0A44B),
        Epoch(101, 200, "estela", R.string.epocas_date_century2, R.string.epocas_dev_1, R.string.epocas_title_1, R.string.epocas_line_1, null, "Seikilos epitaph", 0xB86F78, 0xE8A3A0),
        Epoch(1860, 1876, "fonauto", null, R.string.epocas_dev_2, R.string.epocas_title_2, R.string.epocas_line_2, null, "Au clair de la lune", 0x1C79B8, 0x4FC3D9),
        Epoch(1877, 1899, "fonografo", null, R.string.epocas_dev_3, R.string.epocas_title_3, R.string.epocas_line_3, null, "Stars and Stripes Forever", 0xB8575F, 0xE6A06A),
        Epoch(1900, 1929, "gramofono", null, R.string.epocas_dev_4, R.string.epocas_title_4, R.string.epocas_line_4, null, "Maple Leaf Rag", 0x2E9A55, 0x8CCB6B),
        Epoch(1930, 1949, "capilla", null, R.string.epocas_dev_5, R.string.epocas_title_5, R.string.epocas_line_5, null, "La Cumparsita", 0xD23A1F, 0xF08A3C),
        Epoch(1950, 1959, "rocola", null, R.string.epocas_dev_6, R.string.epocas_title_6, R.string.epocas_line_6, 1950, null, 0x2F8F4E, 0xE5A93C),
        Epoch(1960, 1969, "maleta", null, R.string.epocas_dev_7, R.string.epocas_title_7, R.string.epocas_line_7, 1960, null, 0x2A9AA8, 0xE87E5A),
        Epoch(1970, 1979, "carretes", null, R.string.epocas_dev_8, R.string.epocas_title_8, R.string.epocas_line_8, 1970, null, 0xC98B3A, 0x6E9BD1),
        Epoch(1980, 1989, "decada", null, R.string.epocas_dev_9, R.string.epocas_title_9, R.string.epocas_line_9, 1980, null, 0x8E4A3A, 0xE05A9A),
        Epoch(1990, 1999, "cd", null, R.string.epocas_dev_10, R.string.epocas_title_10, R.string.epocas_line_10, 1990, null, 0x6A6FD6, 0xE0A0C8),
        Epoch(2000, 2009, "mp3", null, R.string.epocas_dev_11, R.string.epocas_title_11, R.string.epocas_line_11, 2000, null, 0x3A7DD8, 0x9BC9F0),
        Epoch(2010, 2019, "tactil", null, R.string.epocas_dev_12, R.string.epocas_title_12, R.string.epocas_line_12, 2010, null, 0x7A5AD8, 0x4FB8D9),
        Epoch(2020, Int.MAX_VALUE, "hoy", R.string.epocas_date_today, R.string.epocas_dev_13, R.string.epocas_title_13, R.string.epocas_line_13, CURRENT_YEAR, null, 0xE0508C, 0x7A8AF0),
    )

    /** The era that holds [year]; years before the first one belong to the first, years after the last to the last. */
    fun indexOf(year: Int): Int = all.indexOfLast { year >= it.startYear }.coerceAtLeast(0)

    /** The year whose hits [epoch] plays when [today] is the current year; null without catalogue music. */
    fun hitsYear(epoch: Epoch, today: Int): Int? = epoch.hitsYear?.let { if (it == CURRENT_YEAR) today else it }

    /** What is searched to hear something of the era: the hits of its year, or else the public-domain work. Null when neither exists. */
    fun searchFor(epoch: Epoch, today: Int): String? =
        hitsYear(epoch, today)?.let { TimeMachineRules.hitsQuery(it) } ?: epoch.workQuery
}
