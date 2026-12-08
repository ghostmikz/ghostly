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

    @Test fun everyWordMustBeFound() {
        assertFalse(oneMoreTime.matchesQuery("daft punk harder"))
        assertFalse(matchesWords("tron", "Daft Punk"))
    }
}
