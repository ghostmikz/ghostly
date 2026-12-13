// What BitChord's lyrics panel reads from the rest of its player, answered for
// Ghostly: its settings and the Android halves of BitChord's platform helpers.
package com.ghostmikz.ghostly.ui.lyrics

import android.os.Build
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ghostmikz.ghostly.data.Prefs
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** The player's side margin (BitChord's PLAYER_GUTTER). */
internal val PLAYER_GUTTER = 28.dp

/** BitChord's PlayerSettings, as far as the lyrics read it. */
internal object PlayerSettings {
    /** A per-device nudge to the lyric timing; Ghostly has no picker for it yet. */
    val lyricsOffsetMs: StateFlow<Int> = MutableStateFlow(0)
    val reduceDynamicBlur: StateFlow<Boolean> get() = Prefs.reduceBlur.state
    /** BitChord blurs the lines away from the sung one; on unless blur is reduced. */
    val lyricsBlur: StateFlow<Boolean> = MutableStateFlow(true)
    val reduceAnimation: StateFlow<Boolean> get() = Prefs.reduceAnimation.state
}

// RenderEffect, API 31+; `Modifier.blur` is a no-op below it.
internal val renderEffectBlurSupported: Boolean
    get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

internal fun DrawScope.clipShiftedDown(left: Float, top: Float, right: Float, bottom: Float, dy: Float, block: DrawScope.() -> Unit) {
    clipRect(left = left, top = top, right = right, bottom = bottom) { translate(top = dy) { block() } }
}

/** Widened past the player's gutters on both sides, so a row can run to the screen's edges (BitChord). */
internal fun Modifier.bleedHorizontally(gutter: Dp): Modifier = layout { measurable, constraints ->
    val extra = gutter.roundToPx() * 2
    val widened = if (constraints.hasBoundedWidth) {
        constraints.copy(minWidth = constraints.minWidth + extra, maxWidth = constraints.maxWidth + extra)
    } else {
        constraints
    }
    val placeable = measurable.measure(widened)
    val width = (placeable.width - extra).coerceAtLeast(0)
    layout(width, placeable.height) { placeable.place(-(placeable.width - width) / 2, 0) }
}

