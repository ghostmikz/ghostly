package com.ghostmikz.ghostly.lyrics

/** Shorter instrumental breaks aren't worth showing. */
internal const val MIN_GAP_MS = 4_000L

/**
 * Marks the instrumental stretches with blank lines, but only where the line before says when its
 * singing stopped ([LyricLine.hasKnownEnd]). Otherwise every line of a line-synced source would get
 * a break after it.
 */
internal fun List<LyricLine>.withInstrumentalGaps(): List<LyricLine> {
    if (isEmpty()) return this
    val out = ArrayList<LyricLine>(size + 4)
    // Give a long intro its own break.
    if (first().timeMs >= MIN_GAP_MS) out += LyricLine(0L, "")
    forEachIndexed { index, line ->
        out += line
        val next = getOrNull(index + 1) ?: return@forEachIndexed
        if (!line.hasKnownEnd) return@forEachIndexed
        val silence = next.timeMs - line.endMs
        // A marker sharing its line's stamp would hide the line, since the cursor takes the last stamp that
        // has passed.
        if (silence >= MIN_GAP_MS && line.endMs > line.timeMs) out += LyricLine(line.endMs, "")
    }
    return out
}
