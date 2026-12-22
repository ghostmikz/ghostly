package com.ghostmikz.ghostly.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ArtistAlbumGroupingTest {
    private fun credits(vararg all: String) = ArtistCredits(all.toList())

    private fun library(vararg songs: Song) =
        MusicRepository.libraryFrom(songs.toList(), filterNonMusic = false, hidden = emptySet())

    @Test fun featuredArtistsAlwaysSplit() {
        for (credit in listOf("A feat. B", "A ft B", "A (feat. B)", "A [ft. B]", "A featuring B", "A; B", "A;B")) {
            assertEquals(credit, listOf("A", "B"), credits(credit).of(credit))
        }
        assertEquals(listOf("Daft Punk"), credits("Daft Punk").of("Daft Punk"))
        assertEquals(listOf("Aftermath"), credits("Aftermath").of("Aftermath"))
        assertEquals(listOf("A", "B (UK)"), credits("A feat. B (UK)").of("A feat. B (UK)"))
    }

    @Test fun joinedNamesSplitOnlyWhenOneIsKnown() {
        assertEquals(listOf("Zed & Sons"), credits("Zed & Sons").of("Zed & Sons"))
        assertEquals(listOf("Arthur", "Kiyo"), credits("Arthur & Kiyo", "arthur").of("Arthur & Kiyo"))
        assertEquals(listOf("A", "B", "C"), credits("A, B & C", "B").of("A, B & C"))
        // Known through a feature elsewhere.
        assertEquals(listOf("A", "B"), credits("A x B", "Q feat. B").of("A x B"))
        assertEquals(listOf("A", "B", "C"), credits("A feat. B & C", "C").of("A feat. B & C"))
    }

    @Test fun namesWithJoinersStayWhole() {
        assertEquals(listOf("Tyler, The Creator"), credits("Tyler, The Creator", "Tyler").of("Tyler, The Creator"))
        assertEquals(listOf("Bob & The Band"), credits("Bob & The Band", "Bob").of("Bob & The Band"))
        assertEquals(
            listOf("Drake", "The Weeknd"),
            credits("Drake & The Weeknd", "The Weeknd").of("Drake & The Weeknd"),
        )
        assertEquals(listOf("AC/DC"), credits("AC/DC", "AC").of("AC/DC"))
        assertEquals(
            listOf("Earth, Wind & Fire", "Chicago"),
            credits("Earth, Wind & Fire, Chicago", "Chicago", "Fire").of("Earth, Wind & Fire, Chicago"),
        )
    }

    @Test fun songIsUnderEveryArtist() {
        val lib = library(
            song(1, "Solo", "Arthur"),
            song(2, "Duet", "Arthur feat. kiyo", albumId = 2, album = "Two"),
            song(3, "Own", "Kiyo"),
            song(4, "Own 2", "Kiyo"),
        )
        assertEquals(listOf("Arthur", "Kiyo"), lib.artists.map { it.name })
        assertEquals(listOf(2L, 1L), lib.artist("Arthur")!!.songs.map { it.id })
        assertEquals(listOf(2L, 3L, 4L), lib.artist("KIYO")!!.songs.map { it.id })
        assertEquals("Arthur", lib.artist("Arthur feat. kiyo")!!.name)
        assertEquals(listOf("Album", "Two"), lib.artist("Kiyo")!!.albums.map { it.title })
        assertNull(lib.artist("Nobody"))
    }

    private fun disc(
        id: Long,
        folder: String,
        albumId: Long,
        track: Int,
        artist: String = "A",
        album: String = "Double",
    ) = song(id, "S$id", artist, album = album, albumId = albumId).copy(folder = folder, track = track)

    @Test fun discFoldersAreOneAlbumInDiscOrder() {
        val lib = library(
            disc(1, "Music/D/CD2", 5, 1),
            disc(2, "Music/D/CD2", 5, 2, "A feat. B"),
            disc(3, "Music/D/CD1", 9, 1),
            disc(4, "Music/D/CD1", 9, 2),
        )
        val album = lib.albums.single()
        assertEquals(listOf(3L, 4L, 1L, 2L), album.songs.map { it.id })
        assertEquals(album, lib.album(5))
        assertEquals(album, lib.album(9))
        assertNull(lib.album(7))
    }

    @Test fun compilationDiscsJoinButTwoArtistsDoNot() {
        assertEquals(
            1,
            library(
                disc(1, "M/CD1", 1, 1, "A"),
                disc(2, "M/CD1", 1, 2, "B"),
                disc(3, "M/CD2", 2, 1, "C"),
                disc(4, "M/CD2", 2, 2, "D"),
            ).albums.size,
        )
        assertEquals(2, library(disc(1, "M/CD1", 1, 1, "Queen"), disc(2, "M/CD2", 2, 1, "Bon Jovi")).albums.size)
    }

    @Test fun otherFoldersStayApart() {
        // Two whole copies, two artists with the same title, unknown albums.
        assertEquals(
            2,
            library(disc(1, "X", 1, 1), disc(2, "X", 1, 2), disc(3, "Y", 2, 1), disc(4, "Y", 2, 2)).albums.size,
        )
        assertEquals(2, library(disc(1, "X", 1, 1, "Queen"), disc(2, "Y", 2, 1, "Bon Jovi")).albums.size)
        assertEquals(
            2,
            library(
                disc(1, "X/CD1", 1, 1, album = "Unknown album"),
                disc(2, "X/CD2", 2, 1, album = "Unknown album"),
            ).albums.size,
        )
    }

    @Test fun aFolderForEachSongIsOneAlbum() {
        assertEquals(1, library(disc(1, "X/a", 1, 1), disc(2, "X/b", 2, 2, "A feat. B")).albums.size)
        val copy = library(disc(1, "X/a", 1, 1), disc(2, "X/b", 2, 1).copy(title = "S1"))
        assertEquals(2, copy.albums.size)
    }

    @Test fun discFolderNames() {
        for ((name, n) in listOf(
            "CD1" to 1,
            "cd 2" to 2,
            "Disc 03" to 3,
            "Disk-1" to 1,
            "Disc 2 - Live" to 2,
            "CD" to 0,
            "Discovery" to 0,
            "ABCD1" to 0,
        )) {
            assertEquals(name, n, AlbumParts.discOf("Music/X/$name"))
        }
    }
}
