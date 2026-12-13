package com.ghostmikz.ghostly.data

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

    @Test fun fileNameIsSearchedWithoutExtension() {
        val untagged = song(6, "track01", artist = "<unknown>", file = "Tron - Veranda.mp3")
        assertTrue(untagged.matchesQuery("tron veranda"))
        assertFalse(untagged.matchesQuery("mp3"))
    }

    @Test fun indexLetters() {
        org.junit.Assert.assertEquals("E", indexLetter("Étude"))
        org.junit.Assert.assertEquals("B", indexLetter("  boogie"))
        org.junit.Assert.assertEquals("Х", indexLetter("хайр"))
        org.junit.Assert.assertEquals("#", indexLetter("99 Luftballons"))
        org.junit.Assert.assertEquals("#", indexLetter(""))
    }

    @Test fun everyWordMustBeFound() {
        assertFalse(oneMoreTime.matchesQuery("daft punk harder"))
        assertFalse(matchesWords("tron", "Daft Punk"))
    }
}
