package com.ghostmikz.ghostly.ui.lyrics

import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalView

/** What a touch meant, not what it should feel like. */
enum class Haptic {
    /** The lightest beat, for something that repeats while a finger is still down. */
    Tick,

    /** A plain button press with no state behind it. */
    Tap,

    Select,

    /** A light lead-in rising into a firm beat. */
    ToggleOn,

    /** [ToggleOn] mirrored, so it falls away. */
    ToggleOff,

    /** An accelerating triplet. */
    SkipNext,

    /** [SkipNext] reversed. */
    SkipPrevious,

    /** Swells into the beat that lands. */
    Resume,

    /** Lands first, then releases. */
    Pause,

    /** Something growing to fill the screen, such as the mini player opening. */
    Expand,
}

/** Plays haptics through the view's own feedback constants. Obtain with [rememberHaptics]. */
class Haptics internal constructor(private val view: View) {
    fun play(haptic: Haptic) {
        val constant = when (haptic) {
            Haptic.Tick -> HapticFeedbackConstants.CLOCK_TICK
            Haptic.ToggleOn, Haptic.ToggleOff, Haptic.Select -> HapticFeedbackConstants.CONTEXT_CLICK
            else -> HapticFeedbackConstants.VIRTUAL_KEY
        }
        view.performHapticFeedback(constant)
    }
}

@Composable
fun rememberHaptics(): Haptics {
    val view = LocalView.current
    return remember(view) { Haptics(view) }
}
