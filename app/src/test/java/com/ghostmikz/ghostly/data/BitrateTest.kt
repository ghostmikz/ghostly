package com.ghostmikz.ghostly.data

import org.junit.Assert.assertEquals
import org.junit.Test

class BitrateTest {
    @Test fun vbrMp3ReadAsOneFrameUsesSizeOverLength() {
        // 13 393 268 bytes over 6:54, tagged 32 kbps by the scanner.
        assertEquals(258L, likelyKbps(32, 13_393_268, 414_000))
    }

    @Test fun aRightTagIsKept() {
        assertEquals(320L, likelyKbps(320, 8_000_000, 200_000))
    }

    @Test fun noTagFallsBackToTheEstimate() {
        assertEquals(256L, likelyKbps(0, 6_400_000, 200_000))
    }

    @Test fun nothingKnownIsZero() {
        assertEquals(0L, likelyKbps(0, 0, 0))
    }
}
