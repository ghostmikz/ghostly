package com.ghostmikz.ghostly.lyrics

/**
 * One stamped run of text: a word, or one syllable of one. [raw] keeps its whitespace, the only
 * thing that says where a word stops.
 */
internal class TimedRun(val startMs: Long, val endMs: Long, val raw: String)

/**
 * Glues [runs] into words, keeping the runs as [LyricSyllable]s. A run with no whitespace after it
 * is the front of a word that carries on. Exceptions: Han, kana and Thai have no spaces, and a line
 * with no whitespace at all just omits them, so there each run stays a word. [spacingIsExplicit]
 * says the caller knows the spacing is right even then.
 */
internal fun wordsFromRuns(runs: List<TimedRun>, spacingIsExplicit: Boolean = false): List<LyricWord> {
    val glue = spacingIsExplicit || runs.any { run -> run.raw.any(Char::isWhitespace) }

    val words = ArrayList<LyricWord>()
    val current = StringBuilder()
    val parts = ArrayList<LyricSyllable>()
    var start = 0L
    var end = 0L

    fun flush() {
        if (current.isNotEmpty()) {
            val text = current.toString()
            words += LyricWord(start, maxOf(start, end), text, LyricSyllable.normalized(parts, text.length))
        }
        current.setLength(0)
        parts.clear()
    }

    for (run in runs) {
        val content = run.raw.trim()
        if (content.isEmpty()) {
            flush()
            continue
        }
        val joins = glue && current.isNotEmpty() && !run.raw.first().isWhitespace() &&
            !current.last().isUnspacedScript() && !content.first().isUnspacedScript()
        if (!joins) flush()
        if (current.isEmpty()) {
            start = run.startMs
            end = run.startMs
        }
        val from = current.length
        current.append(content)
        val runEnd = maxOf(run.startMs, run.endMs)
        parts += LyricSyllable(run.startMs, runEnd, from, current.length)
        end = maxOf(end, runEnd)
        if (!glue || run.raw.last().isWhitespace()) flush()
    }
    flush()
    return words
}

/** Scripts written without spaces between words. */
private fun Char.isUnspacedScript(): Boolean = this in '\u3400'..'\u9FFF' || // Han
    this in '\u3040'..'\u30FF' || // hiragana and katakana
    this in '\u3000'..'\u303F' || // CJK punctuation
    this in '\uFF00'..'\uFFEF' || // full-width forms
    this in '\u0E00'..'\u0E7F' // Thai
