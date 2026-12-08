package com.ghostmikz.ghostly.playback

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/**
 * Turns a window of samples into [bands] loudness levels from 0 to 1, spaced
 * like hearing is (evenly per octave), from [LOW_HZ] up to [HIGH_HZ].
 * Not thread-safe: one per visualizer, used from its frame loop.
 */
class SpectrumAnalyzer(val size: Int = 2048, val bands: Int = 32) {
    init { require(size >= 2 && size and (size - 1) == 0) { "size must be a power of two" } }

    private val window = FloatArray(size) { i -> (0.5 - 0.5 * cos(2 * PI * i / (size - 1))).toFloat() }
    private val re = FloatArray(size)
    private val im = FloatArray(size)
    private val cosTable = FloatArray(size / 2) { cos(-2 * PI * it / size).toFloat() }
    private val sinTable = FloatArray(size / 2) { sin(-2 * PI * it / size).toFloat() }
    private val reversed = IntArray(size).also { table ->
        val bits = Integer.numberOfTrailingZeros(size)
        for (i in 0 until size) table[i] = Integer.reverse(i) ushr (32 - bits)
    }
    private val power = FloatArray(bands)
    val samples = FloatArray(size)

    /** Clears the summed band power before a frame's outputs are added. */
    fun begin() = power.fill(0f)

    /** Adds [samples] (filled by the caller) at [volume] to this frame's band power. */
    fun add(volume: Float, sampleRate: Int) {
        for (i in 0 until size) {
            val j = reversed[i]
            re[j] = samples[i] * window[i]
            im[j] = 0f
        }
        fft()
        val binHz = sampleRate.toFloat() / size
        val top = min(HIGH_HZ, sampleRate / 2f)
        val ratio = top / LOW_HZ
        // Full-scale sine under a Hann window peaks at size / 4.
        val norm = 4f / size
        val gain = volume * volume
        for (b in 0 until bands) {
            val lo = LOW_HZ * ratio.pow(b.toFloat() / bands)
            val hi = LOW_HZ * ratio.pow((b + 1).toFloat() / bands)
            val first = max(1, (lo / binHz).toInt())
            val last = max(first, min(size / 2 - 1, (hi / binHz).toInt()))
            var peak = 0f
            for (k in first..last) {
                val m = (re[k] * re[k] + im[k] * im[k]) * norm * norm
                if (m > peak) peak = m
            }
            power[b] += peak * gain
        }
    }

    /**
     * This frame's levels into [out]: decibels mapped so a typical song sits
     * around a third of the height and loud moments reach most of it, with a
     * gentle lift for the highs, which music always has less of.
     */
    fun levels(out: FloatArray) {
        for (b in 0 until bands) {
            val tilt = TILT_DB * b / (bands - 1)
            val db = 10f * log10(power[b] + 1e-12f) + tilt
            val x = ((db - FLOOR_DB) / (CEILING_DB - FLOOR_DB)).coerceIn(0f, 1f)
            // A curve, so a loud moment stands out from a merely busy one.
            out[b] = x * kotlin.math.sqrt(x)
        }
    }

    private fun fft() {
        var len = 2
        while (len <= size) {
            val half = len / 2
            val step = size / len
            var start = 0
            while (start < size) {
                var t = 0
                for (k in 0 until half) {
                    val a = start + k
                    val b = a + half
                    val wr = cosTable[t]
                    val wi = sinTable[t]
                    val xr = re[b] * wr - im[b] * wi
                    val xi = re[b] * wi + im[b] * wr
                    re[b] = re[a] - xr
                    im[b] = im[a] - xi
                    re[a] += xr
                    im[a] += xi
                    t += step
                }
                start += len
            }
            len = len shl 1
        }
    }

    companion object {
        const val LOW_HZ = 40f
        const val HIGH_HZ = 16_000f
        private const val FLOOR_DB = -55f
        private const val CEILING_DB = 0f
        private const val TILT_DB = 6f
    }
}
