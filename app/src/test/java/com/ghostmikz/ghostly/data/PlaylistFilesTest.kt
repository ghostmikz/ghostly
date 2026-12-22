package com.ghostmikz.ghostly.data

import org.junit.Assert.assertEquals
import org.junit.Test

class PlaylistFilesTest {
    private val a = song(1, "Alpha", artist = "One", file = "01 Alpha.mp3").copy(folder = "Music/One/First")
    private val b = song(2, "Beta", artist = "Two", file = "02 Beta.flac").copy(folder = "Music/Two/Second")

    // Same file name as [a] in another album: a bare file name can't tell them apart.
    private val c = song(3, "Alpha", artist = "Three", file = "01 Alpha.mp3").copy(folder = "Music/Three/Third")
    private val library = listOf(a, b, c)

    @Test fun m3uFromAPcFindsSongsByTheEndOfTheirPath() {
        val text = """
            #EXTM3U
            #PLAYLIST:Road trip
            #EXTINF:200,One - Alpha
            D:\Music\One\First\01 Alpha.mp3
            #EXTINF:180,Two - Beta
            ../Two/Second/02 Beta.flac
            #EXTINF:100,Nobody - Missing
            C:\Elsewhere\missing.mp3
        """.trimIndent()
        val matched = PlaylistFiles.match(PlaylistFiles.parse(text, "trip.m3u"), library, "trip.m3u")
        assertEquals("Road trip", matched.title)
        assertEquals(listOf(1L, 2L), matched.songs.map { it.id })
        assertEquals(3, matched.total)
    }

    @Test fun sharedFileNameFallsBackToTitleAndArtist() {
        val text = "#EXTINF:200,Three - Alpha\n01 Alpha.mp3\n"
        val matched = PlaylistFiles.match(PlaylistFiles.parse(text, "x.m3u8"), library, "x.m3u8")
        assertEquals(listOf(3L), matched.songs.map { it.id })
    }

    @Test fun plsXspfAndWplAreRead() {
        val pls = "[playlist]\nFile1=/sdcard/Music/Two/Second/02 Beta.flac\nTitle1=Two - Beta\nNumberOfEntries=1\n"
        assertEquals(
            listOf(2L),
            PlaylistFiles.match(PlaylistFiles.parse(pls, "p.pls"), library, "p.pls").songs.map { it.id },
        )
        val xspf = """<?xml version="1.0"?><playlist><title>X</title><trackList>
            <track><location>file:///sdcard/Music/One/First/01%20Alpha.mp3</location><title>Alpha</title></track>
            </trackList></playlist>"""
        val matchedXspf = PlaylistFiles.match(PlaylistFiles.parse(xspf, "p.xspf"), library, "p.xspf")
        assertEquals("X", matchedXspf.title)
        assertEquals(listOf(1L), matchedXspf.songs.map { it.id })
        val wpl = """<smil><head><title>W</title></head><body><seq>
            <media src="..\Two\Second\02 Beta.flac"/></seq></body></smil>"""
        assertEquals(
            listOf(2L),
            PlaylistFiles.match(PlaylistFiles.parse(wpl, "p.wpl"), library, "p.wpl").songs.map { it.id },
        )
    }

    @Test fun cueListsEachFileOnce() {
        val cue = """
            PERFORMER "One"
            TITLE "Album"
            FILE "01 Alpha.mp3" MP3
              TRACK 01 AUDIO
                TITLE "Alpha"
                INDEX 01 00:00:00
              TRACK 02 AUDIO
                TITLE "Alpha part two"
                INDEX 01 03:00:00
        """.trimIndent()
        val parsed = PlaylistFiles.parse(cue, "a.cue")
        assertEquals("Album", parsed.title)
        assertEquals(1, parsed.entries.size)
    }

    @Test fun exportWritesExtinfAndPaths() {
        val text =
            PlaylistFiles.formatM3u8(listOf(a, b), mapOf(1L to "/storage/emulated/0/Music/One/First/01 Alpha.mp3"))
        assertEquals("#EXTM3U\n#EXTINF:200,One - Alpha\n/storage/emulated/0/Music/One/First/01 Alpha.mp3\n", text)
    }
}
