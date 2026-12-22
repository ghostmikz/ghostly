package com.ghostmikz.ghostly.playback

import androidx.media3.common.C
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FidelityTest {
    @Test
    fun untouchedNormalOutputIsOriginalQuality() {
        val assessment = Fidelity.assess(Fidelity.Inputs(sourceRateHz = 44_100, outputRateHz = 44_100))
        assertEquals(100, assessment.score)
        assertEquals("Original quality", assessment.grade)
        assertEquals("Phone speaker", assessment.path)
        assertFalse(assessment.bitPerfect)
    }

    @Test
    fun exactBitPerfectOutputSaysSo() {
        val assessment = Fidelity.assess(
            Fidelity.Inputs(
                route = AudioRoute.Kind.USB,
                bitPerfect = true,
                transportExact = true,
                transport = "Direct USB",
                sourceRateHz = 96_000,
                outputRateHz = 96_000,
            ),
        )
        assertEquals(100, assessment.score)
        assertEquals("Bit-perfect", assessment.grade)
        assertEquals("Direct USB", assessment.path)
        assertTrue(assessment.bitPerfect)
    }

    @Test
    fun bitPerfectIgnoresSpeedAndSkipSilence() {
        val assessment =
            Fidelity.assess(
                Fidelity.Inputs(bitPerfect = true, transportExact = true, speedPercent = 150, skipSilence = true),
            )
        assertEquals(100, assessment.score)
    }

    @Test
    fun eachChangeCostsPoints() {
        val assessment = Fidelity.assess(
            Fidelity.Inputs(
                route = AudioRoute.Kind.BLUETOOTH,
                sourceBits = 24,
                keptBits = 16,
                sourceRateHz = 44_100,
                outputRateHz = 48_000,
                speedPercent = 125,
                skipSilence = true,
            ),
        )
        assertEquals(100 - 12 - 12 - 8 - 8 - 4, assessment.score)
        assertTrue(assessment.deductions.any { it.label == "24-bit cut down to 16-bit" })
        assertTrue(assessment.deductions.any { it.label == "Resampled 44.1 kHz to 48 kHz" })
        assertTrue(assessment.deductions.any { it.label == "Speed 1.25x reshapes the sound" })
    }

    @Test
    fun floatKeepsTwentyFourBits() {
        assertEquals(24, PipelineStatus.keptBits(C.ENCODING_PCM_FLOAT))
        val assessment = Fidelity.assess(Fidelity.Inputs(sourceBits = 24, keptBits = 24))
        assertEquals(100, assessment.score)
    }

    @Test
    fun dacLimitedIsOneDeductionNotThree() {
        val assessment = Fidelity.assess(
            Fidelity.Inputs(
                bitPerfect = true,
                transportExact = false,
                dacLimited = true,
                sourceRateHz = 192_000,
                outputRateHz = 96_000,
            ),
        )
        assertEquals(88, assessment.score)
        assertEquals(1, assessment.deductions.size)
    }

    @Test
    fun rateText() {
        assertEquals("44.1 kHz", Fidelity.rateText(44_100))
        assertEquals("48 kHz", Fidelity.rateText(48_000))
        assertEquals("176.4 kHz", Fidelity.rateText(176_400))
    }
}
