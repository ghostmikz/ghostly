package com.ghostmikz.ghostly.data

import java.text.Normalizer

fun Song.matchesQuery(query: String): Boolean {
    val words = queryWords(query)
    return words.isEmpty() || words.all { searchText.contains(it) }
}

/** What a voice search asks for, or nothing when it names nothing. */
internal fun List<Song>.askedFor(query: String?): List<Song> =
    if (query.isNullOrBlank()) emptyList() else filter { it.matchesQuery(query) }

/** Folded like the names they are looked for in. */
internal fun queryWords(query: String): List<String> = query.split(' ').filter { it.isNotEmpty() }.map(::foldForSearch)

/** Joined by a character no query word holds, so a word never matches across two fields. */
internal fun searchTextOf(vararg fields: String): String = fields.joinToString("\u0000", transform = ::foldForSearch)

/** Every word of [query] is somewhere in [fields]. Accents don't count: "beyonce" finds "Beyoncé". */
fun matchesWords(query: String, vararg fields: String): Boolean {
    val words = queryWords(query)
    if (words.isEmpty()) return true
    val folded = fields.map(::foldForSearch)
    return words.all { word -> folded.any { it.contains(word) } }
}

private val marks = Regex("\\p{Mn}+")

internal fun foldForSearch(text: String): String {
    val lower = text.lowercase()
    if (lower.all { it.code < 128 }) return lower
    return marks.replace(Normalizer.normalize(lower, Normalizer.Form.NFD), "")
}

/** The letter a name is filed under in the A–Z strip: without accents, or "#". */
fun indexLetter(name: String): String {
    val first = name.trimStart().firstOrNull() ?: return "#"
    val folded = foldForSearch(first.toString()).firstOrNull() ?: first
    return if (folded.isLetter()) folded.uppercaseChar().toString() else "#"
}

/**
 * Sorted the way the A–Z strip files names ([indexLetter]): accents and case don't count, and "#"
 * comes first.
 */
fun <T> List<T>.sortedByName(descending: Boolean = false, name: (T) -> String): List<T> {
    val keyed = map { item ->
        val itemName = name(item).trimStart()
        val first = itemName.firstOrNull()
        // A plain first letter needs no folding.
        val isLetter = if (first != null && first.code < 128) first.isLetter() else indexLetter(itemName) != "#"
        Triple(item, isLetter, foldForSearch(itemName))
    }
    val order = compareBy<Triple<T, Boolean, String>>({ it.second }, { it.third })
    return keyed.sortedWith(if (descending) order.reversed() else order).map { it.first }
}
