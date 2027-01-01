package com.ghostmikz.ghostly.data

import org.junit.Assert
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SongSearchTest {
    private val oneMoreTime = song(1, "One More Time", artist = "Daft Punk", album = "Discovery")

    @Test fun wordsCanComeFromDifferentFields() {
        assertTrue(oneMoreTime.matchesQuery("daft punk one more time"))
        assertTrue(oneMoreTime.matchesQuery("discovery punk"))
    }

    @Test fun extraSpacesDontMatter() {
        assertTrue(oneMoreTime.matchesQuery("one more "))
        assertTrue(oneMoreTime.matchesQuery("  daft   punk "))
    }

    @Test fun emptyQueryMatchesEverything() {
        assertTrue(oneMoreTime.matchesQuery(""))
        assertTrue(oneMoreTime.matchesQuery("   "))
    }

    @Test fun accentsDontMatter() {
        assertTrue(song(2, "Halo", artist = "Beyoncé").matchesQuery("beyonce"))
        assertTrue(song(3, "Halo", artist = "Beyonce").matchesQuery("Beyoncé"))
        assertTrue(song(4, "Über", artist = "X").matchesQuery("uber"))
        assertTrue(song(5, "Хайр", artist = "X").matchesQuery("хайр"))
    }

    @Test fun voiceSearchFindsWhatSearchFinds() {
        val halo = song(2, "Halo", artist = "Beyoncé")
        val songs = listOf(oneMoreTime, halo)
        assertEquals(listOf(halo), songs.askedFor("beyonce"))
        assertEquals(listOf(oneMoreTime), songs.askedFor("Discovery punk"))
        // Nothing asked for is not everything: the callers shuffle the library then.
        assertEquals(emptyList<Song>(), songs.askedFor("  "))
        assertEquals(emptyList<Song>(), songs.askedFor(null))
    }

    @Test fun fileNameIsSearchedWithoutExtension() {
        val untagged = song(6, "track01", artist = "<unknown>", file = "Tron - Veranda.mp3")
        assertTrue(untagged.matchesQuery("tron veranda"))
        assertFalse(untagged.matchesQuery("mp3"))
    }

    @Test fun indexLetters() {
        Assert.assertEquals("E", indexLetter("Étude"))
        Assert.assertEquals("B", indexLetter("  boogie"))
        Assert.assertEquals("Х", indexLetter("хайр"))
        Assert.assertEquals("#", indexLetter("99 Luftballons"))
        Assert.assertEquals("#", indexLetter(""))
    }

    @Test fun everyWordMustBeFound() {
        assertFalse(oneMoreTime.matchesQuery("daft punk harder"))
        assertFalse(matchesWords("tron", "Daft Punk"))
    }

    @Test fun accentedNamesSortWithTheirLetter() {
        val names = listOf("zebra", "Émile", "apple", "eagle", "~tilde", "12 Steps", "Ölgii")
        assertEquals(
            listOf("~tilde", "12 Steps", "apple", "eagle", "Émile", "Ölgii", "zebra").map(::indexLetter).distinct(),
            names.sortedByName { it }.map(::indexLetter).distinct(),
        )
        assertEquals(
            listOf("apple", "eagle", "Émile"),
            names.sortedByName { it }.filter { indexLetter(it) in setOf("A", "E") },
        )
    }

    @Test fun descendingIsTheReverse() {
        val names = listOf("b", "A", "c", "#1")
        assertEquals(names.sortedByName { it }.reversed(), names.sortedByName(descending = true) { it })
    }
}
