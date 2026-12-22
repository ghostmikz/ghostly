package com.ghostmikz.ghostly.widget

// Ported from BitChord's MediaWidgetArt (https://github.com/kushagrasinghx/BitChord, GPLv3).

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ComposeShader
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.os.SystemClock
import android.util.LruCache
import com.ghostmikz.ghostly.data.Song
import com.ghostmikz.ghostly.ui.ArtCache
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * The image a widget draws: the album cover, its bottom dissolving into a blur for the transport to
 * sit on. Baked into one bitmap, because RemoteViews can't blur at runtime. The ramp is four
 * progressively blurrier copies of the cover's bottom ([BLUR_SIGMAS]), each masked by a gradient
 * that starts lower than the last. The blur runs after downscaling: a mip pyramid alone would show
 * as big soft rectangles.
 */
internal object MediaWidgetArt {

    /**
     * Draws the widget's artwork at exactly [widthPx] × [heightPx]. [bandPx] is the height of the
     * transport strip, which sizes the blur; see `@dimen/widget_band_compact`. [key] names the result
     * in the cache; null when there is no track.
     */
    suspend fun render(
        context: Context,
        artworkUrl: String?,
        widthPx: Int,
        heightPx: Int,
        bandPx: Int,
        key: String?,
        cornerRadiusPx: Float,
    ): Bitmap {
        peek(key, widthPx, heightPx, bandPx)?.let { return it }
        val cacheKey = key?.let { cacheKey(it, widthPx, heightPx, bandPx) }

        val cover = if (isCoolingOff(key)) null else loadArtwork(context, artworkUrl, maxOf(widthPx, heightPx))
        // Still drawn, but not cached, or one failure would pin the placeholder to this track.
        val failed = cover == null && !artworkUrl.isNullOrBlank()
        if (failed && key != null) failures[key] = SystemClock.elapsedRealtime()
        val composed = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(composed)
        if (cover != null) canvas.fillCentreCropped(cover) else canvas.fillPlaceholder()

        // Taller than the band, so the ramp can start invisibly above it, but never taller than the widget.
        val blurRegion = (bandPx * BLUR_REGION_SCALE).coerceIn(1, heightPx)
        canvas.blurBottom(composed, blurRegion, bandPx)
        canvas.scrimBottom(bandPx)

        val rounded = composed.withRoundedCorners(cornerRadiusPx)
        // A zero radius hands back the same bitmap, which must not be recycled.
        if (rounded !== composed) composed.recycle()
        if (!failed) cacheKey?.let { composites.put(it, rounded) }
        return rounded
    }

    /**
     * The cached composite, or null. Lets a provider push a finished widget in one go, without the
     * cover blinking on every play or pause.
     */
    fun peek(key: String?, widthPx: Int, heightPx: Int, bandPx: Int): Bitmap? =
        key?.let { composites[cacheKey(it, widthPx, heightPx, bandPx)] }?.takeIf { !it.isRecycled }

    /**
     * The cover cut to a [sizePx] circle, for the 4×1 widget; RemoteViews can only clip to an outline
     * from API 31. Null when there is no picture.
     */
    suspend fun circle(context: Context, artworkUrl: String?, sizePx: Int, key: String): Bitmap? {
        peekCircle(key, sizePx)?.let { return it }
        if (isCoolingOff(key)) return null
        val cover = loadArtwork(context, artworkUrl, sizePx)
        if (cover == null) {
            if (!artworkUrl.isNullOrBlank()) failures[key] = SystemClock.elapsedRealtime()
            return null
        }
        val square = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        Canvas(square).fillCentreCropped(cover)
        val round = square.withRoundedCorners(sizePx / 2f)
        if (round !== square) square.recycle()
        composites.put(circleKey(key, sizePx), round)
        return round
    }

    /** [circle]'s cached result, or null. */
    fun peekCircle(key: String, sizePx: Int): Bitmap? = composites[circleKey(key, sizePx)]?.takeIf { !it.isRecycled }

    private fun circleKey(key: String, sizePx: Int) = "circle|$key|$sizePx"

    /**
     * The 4×1 widget's body: the cover filling a [widthPx] × [heightPx] capsule, blurred to its colours
     * and darkened for white text. A null key or a failed cover gives the placeholder gradient,
     * uncached.
     */
    suspend fun pill(context: Context, artworkUrl: String?, widthPx: Int, heightPx: Int, key: String?): Bitmap {
        key?.let { peekPill(it, widthPx, heightPx) }?.let { return it }
        val cover = if (key == null || isCoolingOff(key)) null else loadArtwork(context, artworkUrl, ROW_ART_PX)
        val failed = cover == null && !artworkUrl.isNullOrBlank()
        if (failed && key != null) failures[key] = SystemClock.elapsedRealtime()

        val composed = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(composed)
        if (cover == null) {
            canvas.fillPlaceholder()
        } else {
            val workW = PILL_WORKING_WIDTH_PX
            val workH = (workW * heightPx / widthPx.coerceAtLeast(1)).coerceAtLeast(4)
            // Cropped at 4× the working size and halved down, so the whole cover is averaged.
            val crop = Bitmap.createBitmap(workW * 4, workH * 4, Bitmap.Config.ARGB_8888)
            Canvas(crop).fillCentreCropped(cover)
            val small = crop.halvedTo(workH.toFloat())
            if (small !== crop) crop.recycle()
            val w = small.width
            val h = small.height
            val pixels = IntArray(w * h)
            small.getPixels(pixels, 0, w, 0, 0, w, h)
            blurInPlace(pixels, IntArray(pixels.size), w, h, (w * PILL_BLUR_FRACTION).roundToInt().coerceAtLeast(1))
            small.setPixels(pixels, 0, w, 0, 0, w, h)
            canvas.drawBitmap(
                small,
                Rect(0, 0, w, h),
                Rect(0, 0, widthPx, heightPx),
                Paint().apply { isFilterBitmap = true },
            )
            small.recycle()
        }
        // Heavier than the player's scrim, for smaller type.
        canvas.drawRect(
            0f,
            0f,
            widthPx.toFloat(),
            heightPx.toFloat(),
            Paint().apply {
                shader = LinearGradient(
                    0f,
                    0f,
                    0f,
                    heightPx.toFloat(),
                    0x40000000,
                    0x70000000,
                    Shader.TileMode.CLAMP,
                )
            },
        )

        // Lets a little of the wallpaper through.
        val rounded = composed.withRoundedCorners(heightPx / 2f, PILL_ALPHA)
        if (rounded !== composed) composed.recycle()
        if (!failed && key != null) composites.put(pillKey(key, widthPx, heightPx), rounded)
        return rounded
    }

    /** [pill]'s cached result, or null. */
    fun peekPill(key: String, widthPx: Int, heightPx: Int): Bitmap? =
        composites[pillKey(key, widthPx, heightPx)]?.takeIf { !it.isRecycled }

    private fun pillKey(key: String, widthPx: Int, heightPx: Int) = "pill|$key|$widthPx|$heightPx"

    /** Call when the last widget has been removed. */
    fun clear() {
        composites.evictAll()
        failures.clear()
    }

    /**
     * Whether this cover failed too recently to ask for again. Widgets redraw on every play and pause,
     * so a missing cover would otherwise be re-read each time.
     */
    private fun isCoolingOff(key: String?): Boolean {
        val failedAt = key?.let { failures[it] } ?: return false
        val since = SystemClock.elapsedRealtime() - failedAt
        // A time in the future must not cool off forever.
        if (since in 0 until FAILURE_COOLDOWN_MS) return true
        failures.remove(key)
        return false
    }

    private fun cacheKey(key: String, widthPx: Int, heightPx: Int, bandPx: Int) = "$key|$widthPx|$heightPx|$bandPx"

    /**
     * The local cover behind [url], the snapshot's "songId:albumId" ([MediaWidgetSnapshot.artworkUrl]).
     * Copied to software when needed, since the blur reads pixels.
     */
    private suspend fun loadArtwork(context: Context, url: String?, longestSidePx: Int): Bitmap? {
        val (songId, albumId) = url?.split(':')?.mapNotNull { it.toLongOrNull() }
            ?.takeIf { it.size == 2 } ?: return null
        val song = Song(songId, "", "", "", albumId, 0, 0, 0, 0, "")
        val px = artPxFor(longestSidePx)
        val art = ArtCache.load(context, song, px) ?: return null
        return if (art.config == Bitmap.Config.HARDWARE) art.copy(Bitmap.Config.ARGB_8888, false) else art
    }

    /** The sizes the rest of the app decodes covers at, so the cache is shared. */
    private fun artPxFor(longestSidePx: Int): Int = when {
        longestSidePx <= ROW_ART_PX -> ROW_ART_PX
        longestSidePx <= 600 -> 600
        else -> PLAYER_ART_PX
    }

    private const val ROW_ART_PX = 192
    private const val PLAYER_ART_PX = 1000

    /** Cropped from the centre. */
    private fun Canvas.fillCentreCropped(src: Bitmap) {
        val scale = maxOf(width.toFloat() / src.width, height.toFloat() / src.height)
        val sampleW = (width / scale).coerceAtMost(src.width.toFloat())
        val sampleH = (height / scale).coerceAtMost(src.height.toFloat())
        val left = (src.width - sampleW) / 2f
        val top = (src.height - sampleH) / 2f
        drawBitmap(
            src,
            Rect(
                left.toInt(),
                top.toInt(),
                (left + sampleW).toInt(),
                (top + sampleH).toInt(),
            ),
            Rect(0, 0, width, height),
            Paint().apply { isFilterBitmap = true },
        )
    }

    /** Stands in for a missing cover. */
    private fun Canvas.fillPlaceholder() {
        drawRect(
            0f,
            0f,
            width.toFloat(),
            height.toFloat(),
            Paint().apply {
                shader = LinearGradient(
                    0f,
                    0f,
                    0f,
                    height.toFloat(),
                    intArrayOf(0xFF2E3446.toInt(), 0xFF1B2130.toInt(), 0xFF07090E.toInt()),
                    floatArrayOf(0f, 0.45f, 1f),
                    Shader.TileMode.CLAMP,
                )
            },
        )
    }

    /**
     * Blurs the bottom [regionPx] of [source], accelerating downwards. [source] must be the bitmap this
     * canvas draws into. The strengths are measured against [bandPx], a fixed height, so the blur looks
     * the same on every widget size.
     */
    private fun Canvas.blurBottom(source: Bitmap, regionPx: Int, bandPx: Int) {
        val top = source.height - regionPx
        val region = runCatching {
            Bitmap.createBitmap(source, 0, top, source.width, regionPx)
        }.getOrNull() ?: return

        // Halved first to save work, but only as far as the weakest blur allows: a level with detail finer
        // than its pixels shows a blocky grid when sampled back up.
        val floorPx = regionPx * MIN_WORKING_SIGMA / (BLUR_SIGMAS.first() * bandPx)
        val small = region.halvedTo(floorPx)
        val w = small.width
        val h = small.height
        val pixels = IntArray(w * h)
        if (w >= 2 && h >= 2) small.getPixels(pixels, 0, w, 0, 0, w, h)
        if (small !== region) small.recycle()
        // `createBitmap` may return [source] itself, which this canvas draws into.
        if (region !== source) region.recycle()
        if (w < 2 || h < 2) return

        // Real pixels to working ones, the same on both axes.
        val toWorking = h.toFloat() / regionPx

        val scratch = IntArray(pixels.size)
        // One bitmap for all four levels. Safe, because a bitmap canvas has finished reading it when the
        // draw returns.
        val level = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val paint = Paint().apply { isFilterBitmap = true }

        var applied = 0f
        for (index in BLUR_SIGMAS.indices) {
            // Each level carries on from the last: blurs compose, and their sigmas add in quadrature.
            val target = BLUR_SIGMAS[index] * bandPx * toWorking
            val radius = boxRadiusFor(sqrt((target * target - applied * applied).coerceAtLeast(0f)))
            if (radius >= 1) {
                blurInPlace(pixels, scratch, w, h, radius)
                val step = sigmaOf(radius)
                applied = sqrt(applied * applied + step * step)
            }
            level.setPixels(pixels, 0, w, 0, 0, w, h)

            // Sampled up by the shader, which saves four full-size allocations.
            val soft = BitmapShader(level, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
                setLocalMatrix(
                    Matrix().apply {
                        setScale(
                            source.width.toFloat() / w,
                            regionPx.toFloat() / h,
                        )
                        postTranslate(0f, top.toFloat())
                    },
                )
            }
            // Where this level fades in. DST_IN only uses the gradient's alpha.
            val start = top + STOPS[index] * regionPx
            val end = top + (STOPS[index] + STOP_FEATHER).coerceAtMost(1f) * regionPx
            val mask = LinearGradient(
                0f,
                start,
                0f,
                maxOf(end, start + 1f),
                Color.TRANSPARENT,
                Color.WHITE,
                Shader.TileMode.CLAMP,
            )
            paint.shader = ComposeShader(soft, mask, PorterDuff.Mode.DST_IN)
            drawRect(0f, top.toFloat(), source.width.toFloat(), source.height.toFloat(), paint)
        }
        level.recycle()
    }

    /**
     * Halved until another halving would go below [target] pixels tall. Each halving averages every
     * pixel, where one big step would alias.
     */
    private fun Bitmap.halvedTo(target: Float): Bitmap {
        var current = this
        while (current.height / 2 >= target && current.width / 2 >= 2) {
            val next = Bitmap.createScaledBitmap(
                current,
                current.width / 2,
                current.height / 2,
                true,
            )
            if (current !== this) current.recycle()
            current = next
        }
        return current
    }

    /**
     * Blurs [pixels] in place, using [scratch] as the intermediate. A separable box filter run
     * [BLUR_PASSES] times approximates a Gaussian. The source must be opaque; alpha is written back
     * solid.
     */
    private fun blurInPlace(pixels: IntArray, scratch: IntArray, w: Int, h: Int, radius: Int) {
        val r = radius.coerceAtMost(maxOf(1, minOf(w, h) - 1))
        repeat(BLUR_PASSES) {
            boxPass(pixels, scratch, lines = h, lineStride = w, span = w, step = 1, radius = r)
            boxPass(scratch, pixels, lines = w, lineStride = 1, span = h, step = w, radius = r)
        }
    }

    /** One pass from [src] to [dst]. For rows `lineStride = w, step = 1`; for columns the reverse. */
    private fun boxPass(src: IntArray, dst: IntArray, lines: Int, lineStride: Int, span: Int, step: Int, radius: Int) {
        val window = radius * 2 + 1
        for (line in 0 until lines) {
            val base = line * lineStride
            var r = 0
            var g = 0
            var b = 0
            for (i in -radius..radius) {
                val c = src[base + i.coerceIn(0, span - 1) * step]
                r += (c shr 16) and 0xFF
                g += (c shr 8) and 0xFF
                b += c and 0xFF
            }
            for (i in 0 until span) {
                dst[base + i * step] =
                    OPAQUE or ((r / window) shl 16) or ((g / window) shl 8) or (b / window)
                // Slides the window on by one. Both ends clamp, or the edges would darken.
                val gone = src[base + (i - radius).coerceIn(0, span - 1) * step]
                val come = src[base + (i + radius + 1).coerceIn(0, span - 1) * step]
                r += ((come shr 16) and 0xFF) - ((gone shr 16) and 0xFF)
                g += ((come shr 8) and 0xFF) - ((gone shr 8) and 0xFF)
                b += (come and 0xFF) - (gone and 0xFF)
            }
        }
    }

    /** The Gaussian sigma that [BLUR_PASSES] passes of this radius add up to. */
    private fun sigmaOf(radius: Int): Float = sqrt(BLUR_PASSES * (radius.toFloat() * radius + radius) / 3f)

    /** The inverse of [sigmaOf]. */
    private fun boxRadiusFor(sigma: Float): Int =
        ((-1f + sqrt(1f + 12f * sigma * sigma / BLUR_PASSES)) / 2f).roundToInt()

    /** The darkening that keeps the transport's glyphs legible over a pale cover, weighted to the bottom. */
    private fun Canvas.scrimBottom(bandPx: Int) {
        val top = (height - bandPx * SCRIM_SCALE).coerceAtLeast(0f)
        drawRect(
            0f,
            top,
            width.toFloat(),
            height.toFloat(),
            Paint().apply {
                shader = LinearGradient(
                    0f,
                    top,
                    0f,
                    height.toFloat(),
                    intArrayOf(Color.TRANSPARENT, 0x40000000, 0xB8000000.toInt()),
                    floatArrayOf(0f, 0.45f, 1f),
                    Shader.TileMode.CLAMP,
                )
            },
        )
    }

    /** A second bitmap drawn through a shader, since clipping in place leaves a ragged arc. */
    private fun Bitmap.withRoundedCorners(radiusPx: Float, alpha: Int = 255): Bitmap {
        if (radiusPx <= 0f && alpha == 255) return this
        val out = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        Canvas(out).drawRoundRect(
            RectF(0f, 0f, width.toFloat(), height.toFloat()),
            radiusPx,
            radiusPx,
            Paint().apply {
                isAntiAlias = true
                this.alpha = alpha
                shader = BitmapShader(this@withRoundedCorners, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            },
        )
        return out
    }

    /**
     * How much taller than the band the blur runs, in bands. At the band's own height the start of the
     * ramp would show as a line.
     */
    private const val BLUR_REGION_SCALE = 2

    /**
     * As fractions of the band's height, so they hold at any widget size. Any stronger, and the bottom
     * edge turns into flat colour.
     */
    private val BLUR_SIGMAS = floatArrayOf(0.035f, 0.070f, 0.110f, 0.155f)

    /**
     * The least sigma of the mildest level, in working pixels, which limits [halvedTo]. Below about
     * this, sampling back up shows a blocky grid.
     */
    private const val MIN_WORKING_SIGMA = 1.6f

    /** Two passes leave visible straight edges around highlights. */
    private const val BLUR_PASSES = 3

    /** The alpha [boxPass] writes. */
    private const val OPAQUE = 0xFF shl 24

    /**
     * Where each level of [BLUR_SIGMAS] begins, as a fraction of the blur region. The gaps narrow going
     * down, so the blur accelerates.
     */
    private val STOPS = floatArrayOf(0.28f, 0.50f, 0.70f, 0.86f)

    /** How far below its stop a level takes to arrive in full. */
    private const val STOP_FEATHER = 0.26f

    private const val PILL_ALPHA = 210

    /** The height follows the capsule. */
    private const val PILL_WORKING_WIDTH_PX = 64

    /** [pill]'s box radius as a fraction of the working width: enough to leave only the cover's colours. */
    private const val PILL_BLUR_FRACTION = 0.1f

    /** How far above the band the scrim starts, in bands. */
    private const val SCRIM_SCALE = 1.2f

    /** Finished composites, by track and size, since most updates don't change the picture. */
    private val composites = object : LruCache<String, Bitmap>(8 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.allocationByteCount
    }

    /** When each cover last failed to load; see [isCoolingOff]. */
    private val failures = ConcurrentHashMap<String, Long>()

    private const val FAILURE_COOLDOWN_MS = 30_000L
}
