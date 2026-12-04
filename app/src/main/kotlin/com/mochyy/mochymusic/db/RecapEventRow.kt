package com.mochyy.mochymusic.db

/**
 * One play from the `event` table without its song attached. [timestamp] is the stored column as-is:
 * the local wall-clock time of the play, encoded as epoch millis in UTC (see Converters).
 */
data class RecapEventRow(
    val songId: String,
    val timestamp: Long,
    val playTime: Long,
)

/** All the listening of one day (Time machine's ruler): [epochDay] counts days of the stored wall-clock time, [ms] is the time played. */
data class DayTotalRow(
    val epochDay: Long,
    val ms: Long,
)
