// Joining albums kept in several folders follows Shift (https://github.com/isaiahscape/shift), GPLv3.
package com.ghostmikz.ghostly.data

/**
 * Android gives an album one id per folder when its files have no "album artist" tag,
 * so a double album in CD1 and CD2 comes out as two. This finds the ids that are one album.
 *
 * Joined: disc folders side by side, and songs of one album that each have a folder of
 * their own. Any other two folders with the same album title are left apart: they may be
 * two copies, or two albums that share a name.
 */
internal object AlbumParts {
    private val DISC_FOLDER = Regex("""(?:cd|dis[ck])[\s._-]*(\d{1,2})(?:\D.*)?""", RegexOption.IGNORE_CASE)

    /** The disc number in the name of [folder]'s last part ("Album/CD2", "Album/Disc 2 - Live"), or 0. */
    fun discOf(folder: String): Int =
        DISC_FOLDER.matchEntire(folder.substringAfterLast('/').trim())?.groupValues?.get(1)?.toInt() ?: 0

    /** The songs of each album, given the songs of each album id. [artistsOf] names a song's artists, lead first. */
    fun join(byId: Map<Long, List<Song>>, artistsOf: (Song) -> List<String>): List<List<Song>> {
        val out = ArrayList<List<Song>>(byId.size)
        val sameTitle = byId.values.groupBy { it.first().album.trim().lowercase() }
        for ((title, parts) in sameTitle) {
            if (parts.size == 1 || title == "unknown album") { out += parts; continue }
            val (discs, rest) = parts.partition { part -> part.all { discOf(it.folder) > 0 } }
            discs.groupBy { it.first().folder.substringBeforeLast('/', "") }.values.forEach { out += joinDiscs(it, artistsOf) }
            val (single, whole) = rest.partition { it.size == 1 }
            out += whole
            single.groupBy { artistsOf(it.first()).first().lowercase() }.forEach { (artist, songs) ->
                // The same song twice is a second copy, not another part of the album.
                val copies = songs.map { it.first().title.trim().lowercase() }.toSet().size < songs.size
                if (artist == "unknown artist" || copies || songs.map { it.first().folder }.toSet().size < songs.size) out += songs
                else out += songs.flatten()
            }
        }
        return out
    }

    /** Discs with an artist in common, or all with several artists (a compilation), are one album. */
    private fun joinDiscs(discs: List<List<Song>>, artistsOf: (Song) -> List<String>): List<List<Song>> {
        if (discs.size == 1) return discs
        val artists = discs.map { disc -> disc.flatMapTo(HashSet()) { s -> artistsOf(s).map { it.lowercase() } } }
        val shared = artists.reduce { a, b -> HashSet(a).apply { retainAll(b) } }
        val compilation = discs.all { disc -> disc.map { it.artist.lowercase() }.toSet().size > 1 }
        return if (shared.isNotEmpty() || compilation) listOf(discs.flatten()) else discs
    }
}
