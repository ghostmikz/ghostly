package com.ghostmikz.ghostly.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FidelityTest {
    @Test
    fun untouchedNormalOutputIsOriginalQuality() {
        val a = Fidelity.assess(Fidelity.Inputs(sourceRateHz = 44_100, outputRateHz = 44_100))
        assertEquals(100, a.score)
        assertEquals("Original quality", a.grade)
        assertEquals("Phone speaker", a.path)
        assertFalse(a.bitPerfect)
    }

    @Test
    fun exactBitPerfectOutputSaysSo() {
        val a = Fidelity.assess(
            Fidelity.Inputs(route = AudioRoute.Kind.USB, bitPerfect = true, transportExact = true, transport = "Direct USB",
                sourceRateHz = 96_000, outputRateHz = 96_000),
        )
        assertEquals(100, a.score)
        assertEquals("Bit-perfect", a.grade)
        assertEquals("Direct USB", a.path)
        assertTrue(a.bitPerfect)
    }

    @Test
    fun bitPerfectIgnoresSpeedAndSkipSilence() {
        val a = Fidelity.assess(Fidelity.Inputs(bitPerfect = true, transportExact = true, speedPercent = 150, skipSilence = true))
        assertEquals(100, a.score)
    }

    @Test
    fun eachChangeCostsPoints() {
        val a = Fidelity.assess(
            Fidelity.Inputs(route = AudioRoute.Kind.BLUETOOTH, sourceBits = 24, keptBits = 16, sourceRateHz = 44_100,
                outputRateHz = 48_000, speedPercent = 125, skipSilence = true),
        )
        assertEquals(100 - 12 - 12 - 8 - 8 - 4, a.score)
        assertTrue(a.deductions.any { it.label == "24-bit cut down to 16-bit" })
        assertTrue(a.deductions.any { it.label == "Resampled 44.1 kHz to 48 kHz" })
        assertTrue(a.deductions.any { it.label == "Speed 1.25x reshapes the sound" })
    }

    @Test
    fun floatKeepsTwentyFourBits() {
        assertEquals(24, PipelineStatus.keptBits(androidx.media3.common.C.ENCODING_PCM_FLOAT))
        val a = Fidelity.assess(Fidelity.Inputs(sourceBits = 24, keptBits = 24))
        assertEquals(100, a.score)
    }

    @Test
    fun dacLimitedIsOneDeductionNotThree() {
        val a = Fidelity.assess(
            Fidelity.Inputs(bitPerfect = true, transportExact = false, dacLimited = true, sourceRateHz = 192_000, outputRateHz = 96_000),
        )
        assertEquals(88, a.score)
        assertEquals(1, a.deductions.size)
    }

    @Test
    fun rateText() {
        assertEquals("44.1 kHz", Fidelity.rateText(44_100))
        assertEquals("48 kHz", Fidelity.rateText(48_000))
        assertEquals("176.4 kHz", Fidelity.rateText(176_400))
    }
}
