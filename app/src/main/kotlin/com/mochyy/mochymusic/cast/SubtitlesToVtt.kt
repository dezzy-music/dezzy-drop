// SubtitlesToVtt.kt

package com.mochyy.mochymusic.cast

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

/** srt, vtt and ass/ssa (text only) in, WebVTT in UTF-8 out; a broken cue is dropped, never an exception */
object SubtitlesToVtt {
    private const val MaxInputBytes = 4 * 1024 * 1024
    private const val MaxCues = 20_000
    private val timeRe = Regex("""^(?:(\d{1,3}):)?(\d{1,2}):(\d{1,2})(?:[.,:](\d{1,3}))?$""")
    private val braces = Regex("""\{[^}]*\}""")
    private val tagsOrSpecials = Regex("""</?(?:i|b|u)>|<[^>]*>|&(?:[a-zA-Z]+|#\d+|#x[0-9a-fA-F]+);|[&<]""", RegexOption.IGNORE_CASE)
    private val allowedTag = Regex("""</?(?:i|b|u)>""", RegexOption.IGNORE_CASE)

    private class Cue(val startMs: Long, val endMs: Long, val text: String)

    /** @param offsetMs added to every cue (what the person set in the subtitle delay), may be negative */
    fun convert(bytes: ByteArray, offsetMs: Long = 0L): String {
        val text = decode(bytes)
        val cues = try {
            when {
                text.contains("[Events]", ignoreCase = true) || text.contains("[Script Info]", ignoreCase = true) -> parseAss(text)
                else -> parseBlocks(text)
            }
        } catch (e: Exception) {
            emptyList()
        }
        return render(cues, offsetMs)
    }

    /** BOM, UTF-16 without BOM, strict UTF-8, then Windows-1252 as the last resort */
    fun decode(raw: ByteArray): String {
        val bytes = if (raw.size > MaxInputBytes) raw.copyOf(MaxInputBytes) else raw
        if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()) {
            return String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
        }
        if (bytes.size >= 2) {
            val b0 = bytes[0].toInt() and 0xFF
            val b1 = bytes[1].toInt() and 0xFF
            if (b0 == 0xFF && b1 == 0xFE) return String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
            if (b0 == 0xFE && b1 == 0xFF) return String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
            // no BOM but every other byte is zero: ascii written as utf-16
            if (bytes.size >= 8) {
                var evenZero = 0
                var oddZero = 0
                val n = minOf(bytes.size, 400) / 2
                for (i in 0 until n) {
                    if (bytes[2 * i].toInt() == 0) evenZero++
                    if (bytes[2 * i + 1].toInt() == 0) oddZero++
                }
                if (oddZero > n * 0.8) return String(bytes, Charsets.UTF_16LE)
                if (evenZero > n * 0.8) return String(bytes, Charsets.UTF_16BE)
            }
        }
        try {
            val dec = Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
            return dec.decode(ByteBuffer.wrap(bytes)).toString()
        } catch (e: CharacterCodingException) {
            val w1252 = try { Charset.forName("windows-1252") } catch (e2: Exception) { Charsets.ISO_8859_1 }
            return String(bytes, w1252)
        }
    }

    /** "00:01:02,500", "1:02.5", "0:01:02.50" (ass centiseconds read the same way) to milliseconds */
    internal fun parseTime(s: String): Long? {
        val m = timeRe.matchEntire(s.trim()) ?: return null
        val h = m.groupValues[1].ifEmpty { "0" }.toLongOrNull() ?: return null
        val mi = m.groupValues[2].toLongOrNull() ?: return null
        val se = m.groupValues[3].toLongOrNull() ?: return null
        if (mi > 59 || se > 59) return null
        val frac = m.groupValues[4]
        val ms = if (frac.isEmpty()) 0L else frac.padEnd(3, '0').take(3).toLongOrNull() ?: return null
        return ((h * 60 + mi) * 60 + se) * 1000 + ms
    }

    private fun parseBlocks(text: String): List<Cue> {
        val cues = ArrayList<Cue>()
        val lines = text.replace("\r\n", "\n").replace('\r', '\n').split('\n')
        var i = 0
        while (i < lines.size && cues.size < MaxCues) {
            val arrow = lines[i].indexOf("-->")
            if (arrow < 0) { i++; continue }
            val start = parseTime(lines[i].substring(0, arrow))
            val afterArrow = lines[i].substring(arrow + 3).trim()
            // vtt cue settings follow the end time after a space
            val end = parseTime(afterArrow.substringBefore(' ').substringBefore('\t'))
            i++
            val body = StringBuilder()
            while (i < lines.size && lines[i].isNotBlank()) {
                if (isTimeLine(lines[i])) break
                if (body.isNotEmpty()) body.append('\n')
                body.append(lines[i])
                i++
            }
            if (start != null && end != null) {
                val clean = cleanText(body.toString())
                if (clean.isNotBlank()) cues.add(Cue(start, end, clean))
            }
        }
        return cues
    }

    private fun isTimeLine(l: String): Boolean {
        val a = l.indexOf("-->")
        return a >= 0 && parseTime(l.substring(0, a)) != null
    }

    private fun parseAss(text: String): List<Cue> {
        val cues = ArrayList<Cue>()
        var inEvents = false
        var startIdx = 1
        var endIdx = 2
        var textIdx = 9
        var fields = 10
        for (raw in text.replace("\r\n", "\n").replace('\r', '\n').split('\n')) {
            val line = raw.trim()
            if (line.startsWith("[")) { inEvents = line.equals("[Events]", ignoreCase = true); continue }
            if (!inEvents) continue
            if (line.startsWith("Format:", ignoreCase = true)) {
                val names = line.substringAfter(':').split(',').map { it.trim().lowercase() }
                val s = names.indexOf("start")
                val e = names.indexOf("end")
                val t = names.indexOf("text")
                if (s >= 0 && e >= 0 && t >= 0) { startIdx = s; endIdx = e; textIdx = t; fields = names.size }
            } else if (line.startsWith("Dialogue:", ignoreCase = true) && cues.size < MaxCues) {
                val parts = line.substringAfter(':').trimStart().split(',', limit = fields)
                if (parts.size <= maxOf(startIdx, endIdx, textIdx)) continue
                val start = parseTime(parts[startIdx]) ?: continue
                val end = parseTime(parts[endIdx]) ?: continue
                val body = parts[textIdx].replace("\\N", "\n").replace("\\n", "\n").replace("\\h", " ")
                val clean = cleanText(body)
                if (clean.isNotBlank()) cues.add(Cue(start, end, clean))
            }
        }
        return cues.sortedBy { it.startMs }
    }

    /** keeps <i> <b> <u>, drops other markup and {\an8} style overrides, escapes what WebVTT does not allow */
    private fun cleanText(s: String): String {
        val noBraces = braces.replace(s, "").replace("-->", "->")
        val out = StringBuilder(noBraces.length)
        var last = 0
        for (m in tagsOrSpecials.findAll(noBraces)) {
            out.append(noBraces, last, m.range.first)
            val t = m.value
            when {
                allowedTag.matches(t) -> out.append(t.lowercase())
                t == "&" -> out.append("&amp;")
                t == "<" -> out.append("&lt;")
                t.startsWith("&") -> out.append(t) // an entity that is already fine
                else -> Unit // any other tag is dropped
            }
            last = m.range.last + 1
        }
        out.append(noBraces, last, noBraces.length)
        return out.toString().lines().joinToString("\n") { it.trim() }.trim()
    }

    private fun render(cues: List<Cue>, offsetMs: Long): String {
        val sb = StringBuilder("WEBVTT\n\n")
        for (c in cues) {
            val start = (c.startMs + offsetMs).coerceAtLeast(0L)
            val end = c.endMs + offsetMs
            if (end <= 0L || end <= start) continue
            sb.append(stamp(start)).append(" --> ").append(stamp(end)).append('\n').append(c.text).append("\n\n")
        }
        return sb.toString()
    }

    private fun stamp(ms: Long): String {
        val h = ms / 3_600_000
        val m = (ms / 60_000) % 60
        val s = (ms / 1000) % 60
        val f = ms % 1000
        return String.format(java.util.Locale.US, "%02d:%02d:%02d.%03d", h, m, s, f)
    }
}
