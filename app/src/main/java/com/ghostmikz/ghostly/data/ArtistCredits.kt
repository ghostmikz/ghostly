// The list of names to keep whole is from Shift (https://github.com/isaiahscape/shift), GPLv3.
package com.ghostmikz.ghostly.data

/**
 * Splits a song's artist tag, so "A feat. B" is filed under both A and B. "feat." and ";" always
 * join two artists. "&", ",", "/" and "x" are often part of one name ("Simon & Garfunkel"), so
 * those only split when the library has one of the names on its own.
 */
internal class ArtistCredits(credits: Collection<String>) {
    /** Names the library has on their own, lowercase. */
    private val known = HashSet<String>()
    private val split = HashMap<String, List<String>>()

    init {
        val distinct = credits.toSet()
        for (credit in distinct) {
            for (part in certainParts(credit)) {
                if (!SOFT.containsMatchIn(mask(part).first)) known += part.lowercase()
            }
        }
        for (credit in distinct) {
            split[credit] =
                certainParts(credit).flatMap(::softParts).distinctBy { it.lowercase() }.ifEmpty { listOf(credit) }
        }
    }

    /** The artists in [credit], the lead first. Never empty. */
    fun of(credit: String): List<String> = split[credit] ?: listOf(credit)

    private fun certainParts(credit: String): List<String> {
        val guests = FEATURING.split(credit)
        return guests.flatMapIndexed { i, part ->
            // "A (feat. B)": the bracket was opened before the split.
            val text = if (i > 0 && part.count { it == ')' || it == ']' } > part.count { it == '(' || it == '[' }) {
                part.trimEnd().removeSuffix(")").removeSuffix("]")
            } else {
                part
            }
            text.split(';')
        }.map { it.trim() }.filter { it.isNotEmpty() }
    }

    private fun softParts(text: String): List<String> {
        val (masked, kept) = mask(text)

        fun restore(text: String) =
            kept.foldIndexed(text) { i, out, name -> out.replace("\u0000$i\u0000", name) }.trim()
        val joins = SOFT.findAll(masked).toList()
        if (joins.isEmpty()) return listOf(text)
        val parts = ArrayList<String>()
        var from = 0
        var start = 0
        for (i in 0..joins.size) {
            val end = joins.getOrNull(i)?.range?.first ?: masked.length
            // "Tyler, The Creator": a "the" after the join is the rest of the same name, unless the library
            // knows it as an artist.
            val part = restore(masked.substring(from, end))
            if (parts.isNotEmpty() && part.startsWith("the ", ignoreCase = true) && part.lowercase() !in known) {
                parts[parts.lastIndex] = restore(masked.substring(start, end))
            } else {
                parts += part
                start = from
            }
            from = joins.getOrNull(i)?.range?.last?.plus(1) ?: masked.length
        }
        val names = parts.filter { it.isNotEmpty() }
        return if (names.size > 1 && names.any { it.lowercase() in known }) names else listOf(text)
    }

    /** [text] with the names in [WHOLE] swapped for placeholders that nothing splits, and those names. */
    private fun mask(text: String): Pair<String, List<String>> {
        if (!SOFT.containsMatchIn(text)) return text to emptyList()
        val kept = ArrayList<String>()
        val masked = WHOLE.replace(text) {
            kept += it.value
            "\u0000${kept.lastIndex}\u0000"
        }
        return masked to kept
    }

    private companion object {
        val FEATURING = Regex("""\s*(?:\s|[(\[])(?:feat\.?|ft\.?|featuring)\s+""", RegexOption.IGNORE_CASE)
        val SOFT = Regex("""\s*[,，、]\s*|\s+[&＆]\s+|\s+[x×]\s+|\s*/\s*""", RegexOption.IGNORE_CASE)

        /** Names with a joiner in them, for when one of their halves is an artist too. */
        val WHOLE = listOf(
            "Crosby, Stills, Nash & Young", "Crosby, Stills & Nash", "Emerson, Lake & Palmer",
            "Blood, Sweat & Tears", "Peter, Paul & Mary", "Earth, Wind & Fire", "Tyler, The Creator",
            "Daryl Hall & John Oates", "Hall & Oates", "Simon & Garfunkel", "Belle & Sebastian",
            "Angus & Julia Stone", "Above & Beyond", "Mumford & Sons", "Brooks & Dunn", "She & Him",
            "Orange & Lemons", "AC/DC",
        ).joinToString("|", """(?<!\p{L})(?:""", """)(?!\p{L})""") { Regex.escape(it) }.toRegex(RegexOption.IGNORE_CASE)
    }
}
