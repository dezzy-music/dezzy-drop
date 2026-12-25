package com.mochyy.mochymusic.extras

/** a piece of the song in the radio edit; the person can flip [removed] */
data class Piece(val startMs: Long, val endMs: Long, val kind: PartKind, val number: Int, val removed: Boolean) {
    val lengthMs: Long get() = endMs - startMs
}

/** The short version of a song: a long intro and the quietest middle parts go, always cutting on a bar. */
object RadioEdit {
    const val TargetMs = 210_000L
    private const val LongIntroMs = 20_000L
    private const val MaxCutShare = 0.4

    /** every piece of the song, with the ones the automatic edit takes out marked; no bars means nothing is cut */
    fun auto(grid: SongGrid, targetMs: Long = TargetMs): List<Piece> {
        val parts = SongParts.split(grid)
        if (parts.isEmpty()) return emptyList()
        var pieces = parts.map { Piece(it.startMs, it.endMs, it.kind, it.number, false) }
        if (!grid.hasBars) return pieces
        val maxEnergy = parts.maxOf { it.energy }

        // a long quiet intro goes, keeping its last two bars as the way in
        val first = parts.first()
        if (parts.size >= 3 && first.endMs - first.startMs > LongIntroMs && first.energy < maxEnergy * 0.7f) {
            val keepFrom = grid.barAtOrBefore(first.endMs - grid.barLengthMs * 2)
            if (keepFrom - first.startMs >= 10_000L) {
                pieces = listOf(
                    Piece(first.startMs, keepFrom, PartKind.Intro, first.number, true),
                    Piece(keepFrom, first.endMs, PartKind.Intro, first.number, false),
                ) + pieces.drop(1)
            }
        }
        // then the quietest middle parts until it is short enough, never more than 40% of the song
        val limit = (grid.durationMs * MaxCutShare).toLong()
        fun keptMs() = pieces.filter { !it.removed }.sumOf { it.lengthMs }
        fun cutMs() = pieces.filter { it.removed }.sumOf { it.lengthMs }
        while (keptMs() > targetMs) {
            val candidate = pieces.withIndex().filter { (i, p) ->
                !p.removed && i > 0 && i < pieces.lastIndex && p.kind != PartKind.Chorus &&
                    p.lengthMs >= 8_000L && cutMs() + p.lengthMs <= limit
            }.minByOrNull { (_, p) -> grid.energyBetween(p.startMs, p.endMs) } ?: break
            pieces = pieces.toMutableList().also { it[candidate.index] = candidate.value.copy(removed = true) }
        }
        return pieces
    }

    /** the pieces left in, with neighbours that touch merged so the engine only jumps where there is a real cut */
    fun keptSegments(pieces: List<Piece>): List<Segment> {
        val out = ArrayList<Segment>()
        for (p in pieces) {
            if (p.removed) continue
            val last = out.lastOrNull()
            if (last != null && last.endMs == p.startMs) out[out.lastIndex] = Segment(last.startMs, p.endMs) else out += Segment(p.startMs, p.endMs)
        }
        return out
    }

    fun keptMs(pieces: List<Piece>): Long = pieces.filter { !it.removed }.sumOf { it.lengthMs }

    fun removedMs(pieces: List<Piece>): Long = pieces.filter { it.removed }.sumOf { it.lengthMs }

    /** the cuts as plain ranges, for saving */
    fun cuts(pieces: List<Piece>): List<Segment> = pieces.filter { it.removed }.map { Segment(it.startMs, it.endMs) }

    /** puts saved cuts back on pieces: a piece is removed when a saved cut covers its middle */
    fun withCuts(pieces: List<Piece>, cuts: List<Segment>): List<Piece> =
        pieces.map { p -> p.copy(removed = cuts.any { it.startMs <= (p.startMs + p.endMs) / 2 && (p.startMs + p.endMs) / 2 < it.endMs }) }
}
