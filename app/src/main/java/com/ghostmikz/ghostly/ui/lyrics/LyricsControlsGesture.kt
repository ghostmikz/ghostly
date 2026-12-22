package com.ghostmikz.ghostly.ui.lyrics

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange

/**
 * How far a finger may wander and still be tapping, as a multiple of the platform's slop. The list
 * starts scrolling at exactly one slop, and would take many of those taps.
 */
private const val TAP_SLOP_FACTOR = 2.5f

/**
 * Intercepts a lower-half tap before a lyric row can seek. Runs on [PointerEventPass.Initial] and
 * consumes movement within [TAP_SLOP_FACTOR], so the list never takes the gesture; past that, it
 * scrolls as usual. A mouse click goes to the line instead, and only one no row claimed brings the
 * controls back.
 */
@Composable
internal fun Modifier.revealLyricsControlsOnTap(enabled: Boolean, onReveal: () -> Unit): Modifier {
    val currentOnReveal = rememberUpdatedState(onReveal)
    return pointerInput(enabled) {
        if (!enabled) return@pointerInput
        val tapSlop = viewConfiguration.touchSlop * TAP_SLOP_FACTOR
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            if (down.position.y < size.height / 2f) return@awaitEachGesture
            if (down.type == PointerType.Mouse) {
                var claimed = down.isConsumed
                do {
                    val event = awaitPointerEvent(PointerEventPass.Final)
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    claimed = claimed || change.isConsumed
                    if (!change.pressed) {
                        if (!claimed) currentOnReveal.value()
                        break
                    }
                } while (true)
                return@awaitEachGesture
            }
            var dragged = false
            do {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                if ((change.position - down.position).getDistance() > tapSlop ||
                    event.changes.size > 1
                ) {
                    dragged = true
                } else if (change.positionChange() != Offset.Zero) {
                    // Still a tap, so keep the list from reading the wobble as a scroll.
                    change.consume()
                }
                if (!change.pressed) {
                    if (!dragged) {
                        change.consume()
                        currentOnReveal.value()
                    }
                    break
                }
            } while (true)
        }
    }
}
