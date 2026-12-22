package com.ghostmikz.ghostly.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.unit.dp
import com.ghostmikz.ghostly.data.VisualizerStyle
import com.ghostmikz.ghostly.playback.Spectrum
import com.ghostmikz.ghostly.playback.SpectrumAnalyzer
import com.ghostmikz.ghostly.ui.lyrics.additiveChrome
import com.ghostmikz.ghostly.ui.lyrics.rememberIsForeground
import kotlin.math.min

/** Bands on each side; the picture is mirrored, bass in the middle. */
private const val BANDS = 24

/** How fast a band rises to a louder level and falls back, per second. */
private const val ATTACK = 28f
private const val RELEASE = 7f

/**
 * The music behind the player's bottom buttons, in [style]. Runs a frame loop
 * only while music plays (and the bars settle after a pause), and only while
 * the app is on screen. [blend] lets the artwork's colours light it up, and
 * [blur] (dp) softens it; blur needs Android 12, older phones draw it sharp.
 */
@Composable
fun AudioVisualizer(
    style: VisualizerStyle,
    isPlaying: Boolean,
    blend: Boolean,
    modifier: Modifier = Modifier,
    blur: Int = 0,
) {
    if (style == VisualizerStyle.OFF) return
    val foreground = rememberIsForeground()
    val analyzer = remember { SpectrumAnalyzer(bands = BANDS) }
    val target = remember { FloatArray(BANDS) }
    val shown = remember { FloatArray(BANDS) }
    var frame by remember { mutableLongStateOf(0L) }

    DisposableEffect(Unit) {
        Spectrum.listen()
        onDispose { Spectrum.stopListening() }
    }
    LaunchedEffect(isPlaying, foreground) {
        if (!foreground) return@LaunchedEffect
        var last = 0L
        while (true) {
            val now = withFrameNanos { it }
            val dt = if (last == 0L) 0.016f else ((now - last) / 1e9f).coerceIn(0f, 0.1f)
            last = now
            var heard = false
            analyzer.begin()
            if (isPlaying) {
                Spectrum.forEachSounding(analyzer.samples) { _, volume, rate ->
                    analyzer.add(volume, rate)
                    heard = true
                }
            }
            if (heard) analyzer.levels(target) else target.fill(0f)
            var moving = false
            for (band in 0 until BANDS) {
                val rate = if (target[band] > shown[band]) ATTACK else RELEASE
                shown[band] += (target[band] - shown[band]) * min(1f, dt * rate)
                if (shown[band] > 0.003f) moving = true
            }
            frame = now
            if (!isPlaying && !moving) break
        }
    }

    val soft = if (blur > 0) Modifier.blur(blur.dp, BlurredEdgeTreatment.Unbounded) else Modifier
    Canvas(modifier.additiveChrome(blend).then(soft)) {
        frame
        when (style) {
            VisualizerStyle.BARS -> drawBars(shown)
            VisualizerStyle.WAVE -> drawWave(shown)
            VisualizerStyle.GLOW -> drawGlow(shown)
            VisualizerStyle.OFF -> Unit
        }
    }
}

/** The band at slot [i] of the mirrored picture (2 x [BANDS] slots, bass at the centre). */
private fun mirrored(levels: FloatArray, i: Int): Float = if (i < BANDS) levels[BANDS - 1 - i] else levels[i - BANDS]

private fun DrawScope.drawBars(levels: FloatArray) {
    val slots = BANDS * 2
    val slot = size.width / slots
    val barWidth = slot * 0.56f
    val tallest = size.height * 0.78f
    val corner = CornerRadius(barWidth / 2, barWidth / 2)
    for (i in 0 until slots) {
        // Nothing at all for a quiet band: no row of stubs along the bottom edge.
        val h = mirrored(levels, i) * tallest
        if (h < 1f) continue
        val top = size.height - h
        drawRoundRect(
            brush = Brush.verticalGradient(
                0f to Color.White.copy(alpha = 0.26f),
                1f to Color.White.copy(alpha = 0.03f),
                startY = top,
                endY = size.height,
            ),
            topLeft = Offset(i * slot + (slot - barWidth) / 2, top),
            size = Size(barWidth, h + barWidth),
            cornerRadius = corner,
        )
    }
}

private fun DrawScope.drawWave(levels: FloatArray) {
    val slots = BANDS * 2
    val tallest = size.height * 0.75f
    val floor = size.height - 4.dp.toPx()

    // Each point leans on its neighbours, so the line rolls instead of jumping band to band.
    fun level(i: Int) = mirrored(levels, i.coerceIn(0, slots - 1))
    val points = Array(slots + 2) { i ->
        when (i) {
            0 -> Offset(0f, floor)

            slots + 1 -> Offset(size.width, floor)

            else -> {
                val k = i - 1
                val smooth = 0.25f * level(k - 1) + 0.5f * level(k) + 0.25f * level(k + 1)
                Offset((i - 0.5f) / slots * size.width, floor - smooth * tallest)
            }
        }
    }
    // Catmull-Rom through every point, drawn as cubic curves.
    val line = Path().apply {
        moveTo(points[0].x, points[0].y)
        for (i in 0 until points.size - 1) {
            val p0 = points[(i - 1).coerceAtLeast(0)]
            val p1 = points[i]
            val p2 = points[i + 1]
            val p3 = points[(i + 2).coerceAtMost(points.size - 1)]
            cubicTo(
                p1.x + (p2.x - p0.x) / 6,
                p1.y + (p2.y - p0.y) / 6,
                p2.x - (p3.x - p1.x) / 6,
                p2.y - (p3.y - p1.y) / 6,
                p2.x,
                p2.y,
            )
        }
    }
    val fill = Path().apply {
        addPath(line)
        lineTo(size.width, size.height)
        lineTo(0f, size.height)
        close()
    }
    val crest = points.minOf { it.y }
    drawPath(
        fill,
        Brush.verticalGradient(
            0f to Color.White.copy(alpha = 0.16f),
            1f to Color.White.copy(alpha = 0.01f),
            startY = crest,
            endY = size.height,
        ),
    )
    // The line fades out toward the bottom, so a quiet stretch leaves no line along the edge.
    drawPath(
        line,
        Brush.verticalGradient(
            0f to Color.White.copy(alpha = 0.45f),
            0.75f to Color.White.copy(alpha = 0.12f),
            1f to Color.Transparent,
            startY = crest,
            endY = floor,
        ),
        style = Stroke(width = 1.5.dp.toPx(), cap = StrokeCap.Round),
    )
}

private fun DrawScope.drawGlow(levels: FloatArray) {
    var bass = 0f
    for (band in 0 until 4) bass += levels[band]
    bass /= 4
    var mids = 0f
    for (band in 6 until BANDS) mids += levels[band]
    mids /= (BANDS - 6)
    val center = Offset(size.width / 2, size.height)

    // Ellipses that end inside the box, so the light fades out instead of being cut off.
    fun pool(widthFraction: Float, heightFraction: Float, alpha: Float) {
        val rx = size.width * widthFraction
        val ry = size.height * heightFraction
        scale(scaleX = 1f, scaleY = ry / rx, pivot = center) {
            drawCircle(
                Brush.radialGradient(
                    0f to Color.White.copy(alpha = alpha),
                    1f to Color.Transparent,
                    center = center,
                    radius = rx,
                ),
                radius = rx,
                center = center,
            )
        }
    }
    pool(0.46f + 0.24f * bass, 0.7f + 0.28f * bass, 0.12f + 0.5f * bass)
    pool(0.2f + 0.12f * mids, 0.45f + 0.2f * mids, 0.06f + 0.4f * mids)
}
