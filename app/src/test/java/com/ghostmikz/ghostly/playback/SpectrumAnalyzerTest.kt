package com.ghostmikz.ghostly.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

class SpectrumAnalyzerTest {
    private val rate = 44_100

    private fun levelsFor(hz: Double, amplitude: Float = 0.5f, volume: Float = 1f): FloatArray {
        val a = SpectrumAnalyzer()
        for (i in a.samples.indices) a.samples[i] = amplitude * sin(2 * PI * hz * i / rate).toFloat()
        a.begin()
        a.add(volume, rate)
        return FloatArray(a.bands).also(a::levels)
    }

    private fun FloatArray.loudest() = indices.maxBy { this[it] }

    @Test fun silenceIsFlat() {
        val a = SpectrumAnalyzer()
        a.begin()
        a.add(1f, rate)
        val out = FloatArray(a.bands).also(a::levels)
        assertTrue(out.all { it == 0f })
    }

    @Test fun bassLandsLowAndTrebleHigh() {
        val bass = levelsFor(60.0).loudest()
        val mid = levelsFor(1_000.0).loudest()
        val treble = levelsFor(8_000.0).loudest()
        assertTrue("bass $bass mid $mid", bass < mid)
        assertTrue("mid $mid treble $treble", mid < treble)
        assertTrue("bass $bass", bass < 8)
    }

    @Test fun aLoudToneShowsStrongly() {
        assertTrue(levelsFor(1_000.0).max() > 0.8f)
    }

    @Test fun mutedOutputShowsNothing() {
        assertEquals(0f, levelsFor(1_000.0, volume = 0f).max(), 0f)
    }
}
