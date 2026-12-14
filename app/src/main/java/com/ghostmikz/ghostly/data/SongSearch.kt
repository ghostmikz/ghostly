package com.ghostmikz.ghostly.data

import java.text.Normalizer

fun Song.matchesQuery(query: String): Boolean =
    matchesWords(query, title, artist, album, fileName.substringBeforeLast('.'))

/**
 * Every word of [query] is somewhere in [fields], so "daft punk one more time" finds the song.
 * Accents don't count: "beyonce" finds "Beyoncé".
 */
fun matchesWords(query: String, vararg fields: String): Boolean {
    val words = query.split(' ').filter { it.isNotEmpty() }.map(::foldForSearch)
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

/** The letter a name is filed under in the A–Z strip: its first letter without accents, or "#". */
fun indexLetter(name: String): String {
    val first = name.trimStart().firstOrNull() ?: return "#"
    val folded = foldForSearch(first.toString()).firstOrNull() ?: first
    return if (folded.isLetter()) folded.uppercaseChar().toString() else "#"
}

/**
 * A to Z the way the A–Z strip files names ([indexLetter]): accents and case don't
 * count, so "Émile" sits with the E's, and names filed under "#" come first.
 * Each name is folded once, not on every comparison.
 */
fun <T> List<T>.sortedByName(descending: Boolean = false, name: (T) -> String): List<T> {
    val keyed = map { item -> val n = name(item); Triple(item, indexLetter(n) != "#", foldForSearch(n.trimStart())) }
    val order = compareBy<Triple<T, Boolean, String>>({ it.second }, { it.third })
    return keyed.sortedWith(if (descending) order.reversed() else order).map { it.first }
}
