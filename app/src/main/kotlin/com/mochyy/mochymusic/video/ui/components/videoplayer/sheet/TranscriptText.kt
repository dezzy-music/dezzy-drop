// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.ui.components.videoplayer.sheet

import com.mochyy.mochymusic.video.data.transcript.TranscriptCue
import com.mochyy.mochymusic.video.utils.formatDurationMillis

/**
 * The whole transcript as plain text, one line per spoken line, with each chapter's title as a
 * heading after a blank line. Timestamps read the same as on screen, so `[1:02:15]` past an hour.
 */
internal fun transcriptText(
    cues: List<TranscriptCue>,
    chapters: List<TranscriptChapter>,
    withTimestamps: Boolean,
): String =
    buildString {
        transcriptItems(cues, chapters).forEach { item ->
            when (item) {
                is TranscriptItem.Heading -> {
                    if (isNotEmpty()) append('\n')
                    append(item.chapter.title.trim()).append('\n')
                }

                is TranscriptItem.Line -> {
                    if (withTimestamps) append('[').append(formatDurationMillis(item.cue.startMs)).append("] ")
                    append(item.cue.text.trim()).append('\n')
                }
            }
        }
    }.trimEnd()
