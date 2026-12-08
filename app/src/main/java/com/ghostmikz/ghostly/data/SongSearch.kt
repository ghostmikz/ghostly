package com.ghostmikz.ghostly.data

fun Song.matchesQuery(query: String): Boolean = matchesWords(query, title, artist, album)

/** Every word of [query] is somewhere in [fields], so "daft punk one more time" finds the song. */
fun matchesWords(query: String, vararg fields: String): Boolean =
    query.split(' ').all { word -> word.isEmpty() || fields.any { it.contains(word, ignoreCase = true) } }
