// From BitChord (https://github.com/kushagrasinghx/BitChord, GPLv3).
package com.ghostmikz.ghostly.playback

import android.os.SystemClock
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Holds a deadline that [PlaybackService] watches. A deadline rather than a countdown, so nothing
 * has to tick; elapsedRealtime, so changing the system time can't cut a timer short.
 */
object SleepTimer {

    /** On [SystemClock.elapsedRealtime], or null when no timer is set. */
    val deadline = MutableStateFlow<Long?>(null)

    /** The preset that was chosen, so the picker can tick it. */
    val minutes = MutableStateFlow<Int?>(null)

    /** Not expressed as a deadline: seeking, crossfade and queue edits would all make that wrong. */
    val afterTrack = MutableStateFlow(false)

    val PRESETS = listOf(15, 30, 45, 60)

    /** The custom picker's step size, and its shortest duration. */
    const val STEP_MINUTES = 5

    const val MAX_MINUTES = 720

    /** The duration for a slider at [fraction] (0..1) of its travel. */
    fun minutesAt(fraction: Float): Int {
        val raw = STEP_MINUTES + fraction.coerceIn(0f, 1f) * (MAX_MINUTES - STEP_MINUTES)
        return (raw / STEP_MINUTES).roundToInt() * STEP_MINUTES
    }

    /** The inverse of [minutesAt]. */
    fun fractionOf(minutes: Int): Float = (minutes - STEP_MINUTES).toFloat() / (MAX_MINUTES - STEP_MINUTES)

    val isRunning: Boolean get() = deadline.value != null || afterTrack.value

    fun start(minutes: Int) {
        afterTrack.value = false
        this.minutes.value = minutes
        deadline.value = SystemClock.elapsedRealtime() + minutes * 60_000L
    }

    fun startAfterTrack() {
        minutes.value = null
        deadline.value = null
        afterTrack.value = true
    }

    fun cancel() {
        minutes.value = null
        deadline.value = null
        afterTrack.value = false
    }

    /** Null when no timer is running. */
    fun remainingMs(): Long? = deadline.value?.let { (it - SystemClock.elapsedRealtime()).coerceAtLeast(0L) }
}
