// The LRC parser from BitChord's LrcLib (https://github.com/kushagrasinghx/BitChord, GPLv3).
package com.ghostmikz.ghostly.lyrics

object LrcParser {
    /**
     * Parses `[mm:ss.xx] words`. A stamp with no words marks an instrumental break, kept only where the
     * silence is long enough to show, or where it closes the final line.
     */
    fun parseLrc(lrc: String): List<LyricLine> {
        val all = lrc.lineSequence().flatMap { line ->
            // A repeated line is often written once with all its times: [00:12.00][01:05.00]text.
            val stamps = ArrayList<Long>(1)
            var at = line.indexOfFirst { !it.isWhitespace() }.coerceAtLeast(0)
            while (true) {
                val match = STAMP.matchAt(line, at) ?: break
                stamps += msOf(match)
                at = match.range.last + 1
                while (at < line.length && line[at] == ' ') at++
            }
            if (stamps.isEmpty()) return@flatMap emptySequence()
            val body = line.substring(at)
            val (text, alignment) = stripAlignmentMarker(body)
            // Stripped rather than rebuilt from the words, which would rewrite the line's own spacing.
            val clean = text.replace(WORD_STAMP, "").trim()
            val words = parseWordRuns(text)
            stamps.asSequence().map { timeMs ->
                LyricLine(timeMs = timeMs, text = clean, words = words, alignment = alignment)
            }
        }.sortedBy { it.timeMs }.toList()

        val kept = all.filterIndexed { index, line ->
            if (!line.isGap) return@filterIndexed true
            // A trailing stamp closes off the last line.
            val next = all.getOrNull(index + 1) ?: return@filterIndexed true
            next.timeMs - line.timeMs >= MIN_GAP_MS
        }

        // LRC files start at the first sung word, so a long intro gets a break of its own.
        val first = kept.firstOrNull() ?: return kept
        return if (!first.isGap && first.timeMs >= MIN_GAP_MS) {
            listOf(LyricLine(0L, "")) + kept
        } else {
            kept
        }
    }

    /** Strips the leading `<R>` that marks a right-hand line, and returns the alignment it stood for. */
    private fun stripAlignmentMarker(body: String): Pair<String, LyricAlignment> {
        if (body.startsWith(ALIGNMENT_MARKER)) {
            return body.substringAfter(ALIGNMENT_MARKER) to LyricAlignment.End
        }
        return body to LyricAlignment.Start
    }

    private const val ALIGNMENT_MARKER = "<R>"

    /** Drops title noise such as "| Official Video" and "(Lyrical)". */
    private fun String.clean(): String = this
        .replace(NOISE, " ")
        .substringBefore(" | ")
        .replace(Regex("\\s+"), " ")
        .trim()
        .ifBlank { this }

    /**
     * The `<mm:ss.xx>` runs of an A2 line, as words. A run with no text only states where the previous
     * word stopped. Empty for a plain line.
     */
    private fun parseWordRuns(body: String): List<LyricWord> {
        val marks = WORD_STAMP.findAll(body).toList()
        if (marks.isEmpty()) return emptyList()
        val runs = marks.mapIndexed { index, mark ->
            val until = marks.getOrNull(index + 1)?.range?.first ?: body.length
            msOf(mark) to body.substring(mark.range.last + 1, until)
        }
        // The next run's stamp is this one's end. A run with no space after it is one syllable of a word
        // that carries on.
        return wordsFromRuns(
            runs.mapIndexed { index, (startMs, text) ->
                TimedRun(startMs, runs.getOrNull(index + 1)?.first ?: startMs, text)
            },
        )
    }

    private fun msOf(mark: MatchResult): Long {
        val (minutes, seconds, fraction) = mark.destructured
        // One digit is tenths, two hundredths, three milliseconds; none is a whole second.
        val fractionMs = when (fraction.length) {
            1 -> fraction.toLong() * 100
            2 -> fraction.toLong() * 10
            3 -> fraction.toLong()
            else -> 0L
        }
        return minutes.toLong() * 60_000 + seconds.toLong() * 1_000 + fractionMs
    }

    private val STAMP = Regex("""\[(\d{1,3}):(\d{2})(?:[.:](\d{1,3}))?]""")
    private val WORD_STAMP = Regex("""<(\d{1,3}):(\d{2})(?:[.:](\d{1,3}))?>""")
    private val NOISE = Regex(
        """\((?:from|feat\.?|official|lyrical|video|audio|remix)[^)]*\)|\[[^]]*]|""" +
            """\b(?:official (?:video|audio|music video)|lyrical|full song|4k video)\b""",
        RegexOption.IGNORE_CASE,
    )
}
