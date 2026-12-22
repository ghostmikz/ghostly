package com.ghostmikz.ghostly.playback

import com.ghostmikz.ghostly.data.Library
import com.ghostmikz.ghostly.data.Song

/**
 * "Keep playing": what comes after the queue's last song. The next album by the
 * same artist, oldest first; after their last one, the next album in the library's
 * A to Z order, as if taking the next record off the shelf.
 */
object KeepPlaying {
    fun nextAlbum(songId: Long, library: Library): List<Song> {
        val song = library.songs.firstOrNull { it.id == songId } ?: return emptyList()
        val albums = library.albums
        val current = library.album(song.albumId)
        val artist = current?.artist ?: song.artist
        val own = albums.filter { it.artist == artist }.sortedWith(compareBy({ it.year }, { it.title.lowercase() }))
        val at = own.indexOfFirst { it.id == current?.id }
        if (at >= 0) own.getOrNull(at + 1)?.let { return it.songs }
        if (albums.size < 2) return emptyList()
        val here = albums.indexOfFirst { it.id == current?.id }
        val next = albums[if (here < 0) 0 else (here + 1) % albums.size]
        return if (next.id == current?.id) emptyList() else next.songs
    }
}
