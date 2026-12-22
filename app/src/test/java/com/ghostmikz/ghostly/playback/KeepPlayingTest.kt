package com.ghostmikz.ghostly.playback

import com.ghostmikz.ghostly.data.MusicRepository
import com.ghostmikz.ghostly.data.song
import org.junit.Assert.assertEquals
import org.junit.Test

class KeepPlayingTest {
    // Tron's albums from 2001 and 1999, and one by someone else.
    private val late = listOf(song(1, "L1", album = "Late", albumId = 10), song(2, "L2", album = "Late", albumId = 10))
    private val early = listOf(song(3, "E1", album = "Early", albumId = 20))
    private val other = listOf(song(4, "O1", artist = "Zed", album = "Other", albumId = 30))
    private val library = MusicRepository.libraryFrom(
        (late.map { it.copy(year = 2001) } + early.map { it.copy(year = 1999) } + other),
        filterNonMusic = false,
        hidden = emptySet(),
    )

    @Test fun nextAlbumBySameArtistByYear() {
        assertEquals(listOf(1L, 2L), KeepPlaying.nextAlbum(3, library).map { it.id })
    }

    @Test fun afterTheArtistsLastAlbumTheShelfGoesOn() {
        // Albums A to Z: Early, Late, Other. After Late comes Other.
        assertEquals(listOf(4L), KeepPlaying.nextAlbum(2, library).map { it.id })
        // And after the last album on the shelf, back to the first.
        assertEquals(listOf(3L), KeepPlaying.nextAlbum(4, library).map { it.id })
    }

    @Test fun aLibraryOfOneAlbumHasNothingNext() {
        val one = MusicRepository.libraryFrom(early, filterNonMusic = false, hidden = emptySet())
        assertEquals(emptyList<Long>(), KeepPlaying.nextAlbum(3, one).map { it.id })
    }
}
