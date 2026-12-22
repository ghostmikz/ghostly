// From BitChord (https://github.com/kushagrasinghx/BitChord), GPLv3.
package com.ghostmikz.ghostly.lastfm

/**
 * The first credited artist, for services that don't handle joint credits. Unchanged without a
 * separator, so "AC/DC" stays intact.
 */
internal fun String.primaryArtist(): String = split(PRIMARY_ARTIST_SEPARATOR, limit = 2).first().trim().ifBlank { this }

private val PRIMARY_ARTIST_SEPARATOR = Regex("""\s*,\s*|\s+&\s+|\s+＆\s+""")
