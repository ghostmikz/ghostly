/*
 * The Vinyl and Poster player skins, after ReChord (https://github.com/dabestakoh/ReChord,
 * GPLv3), AlternateNowPlaying.kt, which credits Mochy Music
 * (https://github.com/realidkroo/Mochy-Music, GPLv3) for both. Ghostly keeps its own
 * player around them: these stand where the cover does, and the title, transport and
 * bottom row stay as they are.
 */
package com.ghostmikz.ghostly.ui.skins

import android.graphics.Bitmap
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ghostmikz.ghostly.data.Prefs
import com.ghostmikz.ghostly.lyrics.LyricLine
import com.ghostmikz.ghostly.playback.Spectrum
import com.ghostmikz.ghostly.playback.SpectrumAnalyzer
import com.ghostmikz.ghostly.ui.lyrics.PlaybackPosition
import com.ghostmikz.ghostly.ui.lyrics.rememberIsForeground
import com.ghostmikz.ghostly.ui.lyrics.rememberLyricClock
import com.ghostmikz.ghostly.ui.lyrics.rememberLyricPlayhead
import kotlin.math.min

/** Where the song is, for the record's arm and the poster's rim: shown as a fraction, set by a drag. */
class SkinSeek(
    val shown: () -> Float,
    val durationMs: Long,
    val onScrub: (Float) -> Unit,
    val onFinish: () -> Unit,
    val onCancel: () -> Unit,
)

/** The cover as a Compose image, made once per bitmap. */
@Composable
private fun rememberImage(art: Bitmap?): ImageBitmap? = remember(art) { art?.asImageBitmap() }

/**
 * The Vinyl skin: the cover pressed into a spinning record, with a tonearm that
 * rides the grooves as the song plays and can be dragged to seek.
 */
@Composable
fun VinylStage(art: Bitmap?, accent: Color, isPlaying: Boolean, trackKey: String, seek: SkinSeek, modifier: Modifier = Modifier) {
    val colorMode by Prefs.vinylColor.state.collectAsState()
    val finish by Prefs.vinylFinish.state.collectAsState()
    val image = rememberImage(art)
    VinylArtwork(
        artwork = image,
        isPlaying = isPlaying,
        shown = seek.shown,
        modifier = modifier,
        onScrub = seek.onScrub.takeIf { seek.durationMs > 0L },
        onFinish = seek.onFinish,
        onCancel = seek.onCancel,
        trackKey = trackKey,
        palette = accent,
        appearance = VinylAppearance(colorMode, finish),
    )
}

/**
 * The Poster skin: the cover big and cut along a curve, the seek bar riding that
 * curve with the visualizer's bars standing off it, and under it the sung line in
 * big type, lit word by word.
 */
@Composable
fun PosterStage(
    art: Bitmap?,
    accent: Color,
    isPlaying: Boolean,
    trackKey: String,
    seek: SkinSeek,
    lines: List<LyricLine>?,
    position: PlaybackPosition,
    title: String,
    onOpenLyrics: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val reduceMotion by Prefs.reduceAnimation.state.collectAsState()
    val reduceBlur by Prefs.reduceBlur.state.collectAsState()
    val bars by Prefs.posterVisualizer.state.collectAsState()
    val image = rememberImage(art)
    val visualizer = bars && !reduceMotion
    val levels = rememberRimLevels(visualizer, isPlaying)
    BoxWithConstraints(modifier) {
        val coverHeight = minOf(maxHeight * 0.62f, maxWidth * 1.15f)
        val curveHeight = (coverHeight - POSTER_SEEK_FOOTER).coerceAtLeast(1.dp)
        Column(Modifier.fillMaxSize()) {
            PosterArtwork(
                artwork = image,
                accent = accent,
                shown = seek.shown,
                modifier = Modifier.fillMaxWidth().height(coverHeight),
                onScrub = seek.onScrub.takeIf { seek.durationMs > 0L },
                onFinish = seek.onFinish,
                onCancel = seek.onCancel,
                durationMs = seek.durationMs,
                reduced = reduceMotion,
                curveHeight = curveHeight,
                trackKey = trackKey,
                isPlaying = isPlaying,
                visualizer = visualizer,
                visualizerLevels = { levels.values },
                visualizerTick = { levels.tick.longValue },
            )
            PosterLyrics(
                lines.orEmpty(), trackKey, position, isPlaying, title, accent, reduceMotion, reduceBlur, onOpenLyrics,
                Modifier.fillMaxWidth().weight(1f).padding(start = 20.dp, end = 48.dp, top = 6.dp),
            )
        }
    }
}

/**
 * ReChord's PosterLyricSpotlight, cut down: the sung line as the poster's big type
 * when the lyrics are timed, and the song's title in the same type when they are not.
 */
@Composable
private fun PosterLyrics(
    lines: List<LyricLine>,
    trackKey: String,
    position: PlaybackPosition,
    isPlaying: Boolean,
    title: String,
    accent: Color,
    reduceMotion: Boolean,
    reduceBlur: Boolean,
    onOpenLyrics: () -> Unit,
    modifier: Modifier,
) {
    val playhead = rememberLyricPlayhead(position)
    val clock: MutableLongState = rememberLyricClock(trackKey, playhead, isPlaying)
    val entries = remember(lines) { posterPrepareLines(lines, null, 0.56f) }
    val timed = remember(entries) { entries.any { it.line.timeMs > 0L || it.line.isWordSynced } }
    val ink = lerp(accent, Color.White, 0.66f)
    val fontFamily = MaterialTheme.typography.headlineLarge.fontFamily
    BoxWithConstraints(modifier.onTap(onOpenLyrics)) {
        val baseSize = minOf((maxWidth.value * 0.12f).coerceIn(30f, 56f), (maxHeight.value * 0.42f).coerceAtLeast(22f)).sp
        if (timed) {
            PosterExpressiveLyrics(entries, clock, ink, fontFamily, baseSize, reduceMotion, reduceBlur, Modifier.fillMaxSize())
        } else {
            PosterExpressiveTitle(
                text = title, baseSize = baseSize, color = ink, fontFamily = fontFamily,
                reduceMotion = reduceMotion, modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

/** A tap anywhere on the lyrics opens the full lyrics, with no ripple over the big type. */
private fun Modifier.onTap(onClick: () -> Unit): Modifier =
    pointerInput(onClick) { detectTapGestures { onClick() } }

/** The poster rim's bars: the player's own spectrum, 24 bands, eased like the bottom visualizer. */
private class RimLevels {
    val values = FloatArray(RIM_BANDS)
    val tick = mutableLongStateOf(0L)
}

@Composable
private fun rememberRimLevels(active: Boolean, isPlaying: Boolean): RimLevels {
    val levels = remember { RimLevels() }
    val foreground = rememberIsForeground()
    if (!active) return levels
    val analyzer = remember { SpectrumAnalyzer(bands = RIM_BANDS) }
    val target = remember { FloatArray(RIM_BANDS) }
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
            val shown = levels.values
            for (b in 0 until RIM_BANDS) {
                val rate = if (target[b] > shown[b]) 28f else 11f
                shown[b] += (target[b] - shown[b]) * min(1f, dt * rate)
                if (shown[b] < 0.003f) shown[b] = 0f else moving = true
            }
            levels.tick.longValue = now
            if (!isPlaying && !moving) break
        }
    }
    return levels
}

private const val RIM_BANDS = 24
