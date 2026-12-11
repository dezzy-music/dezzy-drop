package com.mochyy.mochymusic.audiobook

/**
 * Pure-Kotlin timing and sync helpers for audiobooks:
 * - Finding the active sentence and active word at a given playback timestamp
 * - Distributing approximate timings by character count for Gutenberg text
 * - Re-anchoring approximate timings when the user taps "La voz va aquí"
 */
object AudiobookSyncEngine {

    /**
     * Returns the index of the sentence active at [positionMs], or -1 if [sentences] is empty.
     * Uses binary search on sentence start/end times, clamping to the nearest sentence if in a gap.
     */
    fun findActiveSentenceIndex(sentences: List<AudiobookSentence>, positionMs: Long): Int {
        if (sentences.isEmpty()) return -1
        val pos = positionMs.coerceAtLeast(0L)
        if (pos <= sentences.first().startMs) return 0
        if (pos >= sentences.last().endMs) return sentences.lastIndex

        var low = 0
        var high = sentences.lastIndex
        while (low <= high) {
            val mid = (low + high) ushr 1
            val s = sentences[mid]
            when {
                pos < s.startMs -> high = mid - 1
                pos >= s.endMs -> low = mid + 1
                else -> return mid
            }
        }
        return high.coerceIn(0, sentences.lastIndex)
    }

    /**
     * Returns the index of the word active at [positionMs] inside [sentence],
     * or -1 if [sentence.words] is empty (e.g. approximate sync or sentence-only SMIL).
     */
    fun findActiveWordIndex(sentence: AudiobookSentence, positionMs: Long): Int {
        val words = sentence.words
        if (words.isEmpty()) return -1
        val pos = positionMs.coerceAtLeast(0L)
        if (pos < words.first().startMs) return 0
        if (pos >= words.last().endMs) return words.lastIndex

        for (i in words.indices) {
            val w = words[i]
            if (pos >= w.startMs && pos < w.endMs) return i
        }
        // Fallback to last word whose startMs <= pos
        for (i in words.indices.reversed()) {
            if (pos >= words[i].startMs) return i
        }
        return 0
    }

    /**
     * Distributes [chapterDurationMs] across [rawSentences] (list of (text, paragraphIndex))
     * proportionally to each sentence's character length.
     *
     * When [anchorSentenceIndex] and [anchorPositionMs] are provided ("La voz va aquí"),
     * sentences before the anchor are distributed over [0, anchorPositionMs] and sentences from
     * the anchor onward are distributed over [anchorPositionMs, chapterDurationMs].
     */
    fun distributeApproximateTimings(
        rawSentences: List<Pair<String, Int>>,
        chapterDurationMs: Long,
        anchorSentenceIndex: Int? = null,
        anchorPositionMs: Long? = null,
    ): List<AudiobookSentence> {
        if (rawSentences.isEmpty()) return emptyList()
        val totalMs = chapterDurationMs.coerceAtLeast(rawSentences.size.toLong() * 500L)

        val validAnchor = anchorSentenceIndex != null &&
            anchorPositionMs != null &&
            anchorSentenceIndex in rawSentences.indices &&
            anchorPositionMs in 0L..totalMs

        if (!validAnchor) {
            return assignRange(rawSentences, 0, rawSentences.size, 0L, totalMs)
        }

        val anchorIdx = anchorSentenceIndex!!
        val anchorMs = anchorPositionMs!!.coerceIn(0L, totalMs)
        val before = if (anchorIdx > 0) {
            assignRange(rawSentences, 0, anchorIdx, 0L, anchorMs)
        } else {
            emptyList()
        }
        val after = assignRange(rawSentences, anchorIdx, rawSentences.size, anchorMs, totalMs)
        return before + after
    }

    private fun assignRange(
        rawSentences: List<Pair<String, Int>>,
        startIdx: Int,
        endIdx: Int,
        rangeStartMs: Long,
        rangeEndMs: Long,
    ): List<AudiobookSentence> {
        val count = endIdx - startIdx
        if (count <= 0) return emptyList()
        val spanMs = (rangeEndMs - rangeStartMs).coerceAtLeast(0L)
        var totalChars = 0L
        for (i in startIdx until endIdx) {
            totalChars += rawSentences[i].first.trim().length.coerceAtLeast(1)
        }
        if (totalChars <= 0L) totalChars = count.toLong()

        val result = ArrayList<AudiobookSentence>(count)
        var cursorMs = rangeStartMs
        var accChars = 0L
        for (i in startIdx until endIdx) {
            val (text, paragraphIndex) = rawSentences[i]
            val weight = text.trim().length.coerceAtLeast(1)
            accChars += weight
            val nextMs = if (i == endIdx - 1) {
                rangeEndMs
            } else {
                rangeStartMs + (spanMs * accChars) / totalChars
            }
            result.add(
                AudiobookSentence(
                    id = "s_$i",
                    text = text,
                    paragraphIndex = paragraphIndex,
                    startMs = cursorMs,
                    endMs = nextMs.coerceAtLeast(cursorMs),
                    words = emptyList(),
                )
            )
            cursorMs = nextMs.coerceAtLeast(cursorMs)
        }
        return result
    }

    /**
     * Splits raw chapter text into (sentence, paragraphIndex) pairs for Gutenberg alignment.
     */
    fun splitTextIntoSentences(rawText: String): List<Pair<String, Int>> {
        val normalized = rawText.replace("\r\n", "\n").replace("\r", "\n").trim()
        if (normalized.isEmpty()) return emptyList()

        val paragraphs = normalized.split(Regex("\n\\s*\n+"))
            .map { it.replace(Regex("\\s+"), " ").trim() }
            .filter { it.isNotEmpty() }

        val out = mutableListOf<Pair<String, Int>>()
        val sentenceBoundary = Regex("(?<=[.!?…»\"])\\s+(?=[A-ZÁÉÍÓÚÑ¡¿\"«—\\d])")
        paragraphs.forEachIndexed { pIdx, para ->
            val parts = para.split(sentenceBoundary)
                .map { it.trim() }
                .filter { it.isNotEmpty() }
            if (parts.isEmpty()) {
                out.add(para to pIdx)
            } else {
                parts.forEach { sentence -> out.add(sentence to pIdx) }
            }
        }
        return out
    }
}
