package com.ghostmikz.ghostly.lyrics

/**
 * Splits a trailing bracket, "I'm foolishly patient (Foolishly patient)", out of a line and into
 * [LyricLine.background]. It is sung over the line that follows, so it needs its own timings. The
 * parentheses are kept, as the provider wrote them.
 */
fun List<LyricLine>.withBackgroundVocals(): List<LyricLine> = map { it.splitTrailingBracket() }

private fun LyricLine.splitTrailingBracket(): LyricLine {
    // The source marked its own backing vocal.
    if (background != null || isGap) return this

    val open = bracketStart(text) ?: return this
    val lead = text.substring(0, open).trimEnd()
    val backing = text.substring(open).trim()
    if (lead.isEmpty() || !backing.any { it.isLetterOrDigit() }) return this

    if (words.isEmpty()) {
        // Line-synced, so there is no timing to divide and both halves keep the line's.
        return copy(
            text = lead,
            background = LyricLine(timeMs, backing, sungUntilMs = sungUntilMs),
        )
    }

    // The words are joined by single spaces, so the bracket is a word boundary unless it opens mid-word
    // ("wait(ing)"), which leaves no timing to hand over.
    val split = words.indexOfFirstStartingAt(open) ?: return this
    if (split <= 0) return this

    val backingWords = words.drop(split)
    return copy(
        text = lead,
        words = words.take(split),
        background = LyricLine(
            timeMs = backingWords.first().startMs,
            text = backing,
            words = backingWords,
        ),
    )
}

/** The word starting at character [offset] in the joined text, or null. */
private fun List<LyricWord>.indexOfFirstStartingAt(offset: Int): Int? {
    var at = 0
    forEachIndexed { index, word ->
        if (at == offset) return index
        if (at > offset) return null
        // The space that joins this word to the next one.
        at += word.text.length + 1
    }
    return null
}

/**
 * Where the bracket that closes the line opens, or null. Counts depth from the end, so nested
 * brackets don't split at the inner pair. A line that is entirely bracketed has no lead to hang
 * under.
 */
private fun bracketStart(text: String): Int? {
    if (!text.endsWith(')')) return null
    var depth = 0
    for (index in text.indices.reversed()) {
        when (text[index]) {
            ')' -> depth++

            '(' -> {
                depth--
                if (depth == 0) return index.takeIf { it > 0 }
            }
        }
    }
    return null
}
