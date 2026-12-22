package com.ghostmikz.ghostly.ui.lyrics

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.isSupported
import androidx.compose.ui.graphics.layer.drawLayer

/** How far below full strength blended content is drawn. */
private const val CHROME_ALPHA_DROP = 0.15f

/**
 * A neutral ink, so the hue is all the backdrop's. Its grey sets the dodge's gain, 1 / (1 - grey),
 * about 2.5x here; at 3.4x bright artwork clipped to a flat colour.
 */
internal val VibrantChromeInk = Color(0xFF999999).copy(alpha = 1f - CHROME_ALPHA_DROP)

/** Dodge multiplies, so on pure black a glyph would vanish without this under it. */
private const val VIBRANT_CHROME_FLOOR = 0.12f

/**
 * Adds the content onto the backdrop, so the artwork's colour comes through as a tinted white. The
 * blend only reaches what is drawn in the same layer, so this goes outside anything that fades or
 * masks in a layer of its own.
 */
fun Modifier.additiveChrome(enabled: Boolean): Modifier = if (!enabled) {
    this
} else {
    drawWithCache {
        val layer = obtainGraphicsLayer().apply { blendMode = BlendMode.Plus }
        onDrawWithContent {
            layer.record { this@onDrawWithContent.drawContent() }
            drawLayer(layer)
        }
    }
}

/**
 * Colour-dodges content drawn in [VibrantChromeInk]. Where the platform has no dodge, falls back to
 * [additiveChrome].
 */
internal fun Modifier.vibrantChrome(enabled: Boolean): Modifier = if (!enabled || !BlendMode.ColorDodge.isSupported()) {
    additiveChrome(enabled)
} else {
    drawWithCache {
        val floor = obtainGraphicsLayer().apply {
            blendMode = BlendMode.Plus
            alpha = VIBRANT_CHROME_FLOOR
        }
        val dodge = obtainGraphicsLayer().apply { blendMode = BlendMode.ColorDodge }
        onDrawWithContent {
            floor.record { this@onDrawWithContent.drawContent() }
            dodge.record { this@onDrawWithContent.drawContent() }
            drawLayer(floor)
            drawLayer(dodge)
        }
    }
}
