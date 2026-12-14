// Fidelity scoring from ReChord's AudioFidelity (https://github.com/dabestakoh/ReChord),
// itself adapted from Auris by OreoMuncher45. GPLv3.
package com.ghostmikz.ghostly.playback

import java.util.Locale

/**
 * How much of the decoded music reaches the output unchanged, as a score out
 * of 100. It counts only what Ghostly itself knows it changes: the file's own
 * quality never costs points, and what Android does after a normal output
 * (its mixer, the phone's sound effects) can't be seen, so it isn't guessed at.
 */
object Fidelity {
    data class Inputs(
        val route: AudioRoute.Kind = AudioRoute.Kind.PHONE,
        /** Ghostly's own bit-perfect output has the music. */
        val bitPerfect: Boolean = false,
        /** The bit-perfect output's own word that no sample was changed. */
        val transportExact: Boolean = false,
        val dacLimited: Boolean = false,
        val transport: String? = null,
        /** Bits per sample in a lossless file; null for lossy ones. */
        val sourceBits: Int? = null,
        /** Bits per sample that make it through to the output. */
        val keptBits: Int? = null,
        val sourceRateHz: Int? = null,
        val outputRateHz: Int? = null,
        val speedPercent: Int = 100,
        /** Silence skipping is on and this output runs it (float output can't). */
        val skipSilence: Boolean = false,
    )

    data class Deduction(val label: String, val points: Int)

    data class Assessment(
        val score: Int,
        val grade: String,
        /** Short name for the path the music takes. */
        val path: String,
        val detail: String,
        val deductions: List<Deduction>,
        val bitPerfect: Boolean,
    )

    fun assess(i: Inputs): Assessment {
        val deductions = buildList {
            if (i.bitPerfect) {
                if (i.dacLimited) add(Deduction("Converted to a format the DAC takes", 12))
                else if (!i.transportExact) add(Deduction("The output changed some samples", 12))
            } else {
                if (i.route == AudioRoute.Kind.BLUETOOTH) add(Deduction("Bluetooth compresses the music again", 12))
                if (i.speedPercent != 100) add(Deduction("Speed ${speedText(i.speedPercent)} reshapes the sound", 8))
                if (i.skipSilence) add(Deduction("Skip silence cuts quiet parts", 4))
            }
            val src = i.sourceBits
            val kept = i.keptBits
            if (src != null && kept != null && kept < src && !i.dacLimited) {
                add(Deduction("$src-bit cut down to $kept-bit", 12))
            }
            val inRate = i.sourceRateHz?.takeIf { it > 0 }
            val outRate = i.outputRateHz?.takeIf { it > 0 }
            if (inRate != null && outRate != null && inRate != outRate && !i.dacLimited) {
                add(Deduction("Resampled ${rateText(inRate)} to ${rateText(outRate)}", 8))
            }
        }
        val score = (100 - deductions.sumOf { it.points }).coerceIn(0, 100)
        val exact = i.bitPerfect && deductions.isEmpty() && i.transportExact
        val path = when {
            i.bitPerfect -> i.transport ?: "Bit-perfect"
            else -> when (i.route) {
                AudioRoute.Kind.PHONE -> "Phone speaker"
                AudioRoute.Kind.WIRED -> "Wired"
                AudioRoute.Kind.USB -> "USB audio"
                AudioRoute.Kind.BLUETOOTH -> "Bluetooth"
                AudioRoute.Kind.HDMI -> "HDMI"
            }
        }
        val grade = when {
            exact -> "Bit-perfect"
            deductions.isEmpty() -> "Original quality"
            score >= 90 -> "Near original"
            score >= 72 -> "High fidelity"
            score >= 55 -> "Mixed path"
            else -> "Processed"
        }
        val detail = when {
            exact -> "Every sample reaches the DAC unchanged"
            deductions.isEmpty() -> "Plays as decoded · Android handles the rest"
            else -> "Changed on the way out"
        }
        return Assessment(score, grade, path, detail, deductions, exact)
    }

    /** 44100 -> "44.1 kHz", 48000 -> "48 kHz". */
    fun rateText(hz: Int): String =
        "%.1f".format(Locale.ROOT, hz / 1000f).removeSuffix(".0") + " kHz"

    private fun speedText(percent: Int): String =
        (percent / 100.0).toString().trimEnd('0').trimEnd('.') + "x"
}
