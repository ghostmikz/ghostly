package com.ghostmikz.ghostly.ui.lyrics

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.snap
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ghostmikz.ghostly.lyrics.LyricLine
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

internal fun isRtl(text: String): Boolean {
    var rtlCount = 0
    var ltrCount = 0
    for (char in text) {
        val code = char.code
        if (code in 0xFB1D..0xFB4F) return true
        val dir = Character.getDirectionality(char)
        when (dir) {
            Character.DIRECTIONALITY_RIGHT_TO_LEFT,
            Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC,
            -> rtlCount++

            Character.DIRECTIONALITY_LEFT_TO_RIGHT -> ltrCount++
        }
    }
    return rtlCount > ltrCount
}

/** Whether [text] has Arabic-script letters (Persian, Arabic, Urdu...). */
internal fun usesArabicScript(text: String): Boolean = text.any { char ->
    val code = char.code
    code in 0x0600..0x06FF || code in 0x0750..0x077F ||
        code in 0x08A0..0x08FF || code in 0xFB50..0xFDFF ||
        code in 0xFE70..0xFEFF
}

internal fun alignsRight(text: String, alignEnd: Boolean, laneLocked: Boolean): Boolean =
    if (laneLocked) alignEnd else isRtl(text)

/** The text style for one voice, aligned by its own text direction. */
internal fun voiceStyle(base: TextStyle, text: String, alignEnd: Boolean, laneLocked: Boolean): TextStyle = base.copy(
    textAlign = if (alignsRight(text, alignEnd, laneLocked)) TextAlign.Right else TextAlign.Left,
    textDirection = if (isRtl(text)) TextDirection.Rtl else TextDirection.Ltr,
)

/** How bright the unsung part of the playing line is. */
internal const val UNSUNG_ALPHA = 0.45f

/**
 * The bloom behind a held word at its strongest, scaled by each letter's own bloom; see
 * [LyricLine.growingWords]. Kept low, since at full alpha it reads as a second copy of the words.
 */
internal const val GLOW_ALPHA = 0.62f

/** Tight, because it lights a letter rather than a word. */
internal val GLOW_RADIUS = 6.dp

/**
 * Room inside each copy of a line for the halo, or the blur would end in a hard edge. The list
 * takes it back off its own padding and spacing.
 */
internal val GLOW_ROOM = 10.dp

/** Smaller than the lead, so it reads as a second voice at a glance. */
internal val BACKING_FONT_SIZE = 23.sp
internal val BACKING_LINE_HEIGHT = 29.sp
internal const val BACKING_ALPHA = 0.72f

/** How the answering voice comes and goes; see [revealBacking]. */
internal const val BACKING_OPEN_MS = 400

/** Where a lyric line is in its own animation; see [SweptLyricLine]. */
internal const val PHASE_BEFORE = 0
internal const val PHASE_MOVING = 1
internal const val PHASE_AFTER = 2

/** An instrumental break that is playing, so its fill is read off the clock. */
internal const val GAP_RUNNING = -1f

/**
 * How far ahead of its first word the answering voice opens, so its words have faded in when the
 * sweep arrives.
 */
internal const val BACKING_LEAD_MS = 250L
internal const val BACKING_CLOSE_MS = 450
internal val BACKING_RISE = 6.dp
internal const val BACKING_REST_SCALE = 0.94f

/** The words reach full opacity when the room is this far open (1 / 1.6). */
internal const val BACKING_FADE_LEAD = 1.6f

/** The romanization or translation under each line. */
internal val SUB_LYRIC_FONT_SIZE = 20.sp
internal val SUB_LYRIC_LINE_HEIGHT = 25.sp
internal val SUB_BACKING_FONT_SIZE = 16.sp
internal val SUB_BACKING_LINE_HEIGHT = 21.sp
internal const val SUB_LYRIC_ALPHA = 0.85f
internal val SUB_LYRIC_TUCK = 6.dp
internal const val SUB_LYRIC_OPEN_MS = 460
internal const val SUB_LYRIC_CLOSE_MS = 260

/**
 * A hard boundary reads as a bar travelling across the words, so the sweep's leading edge fades out
 * over about a character and a half.
 */
internal val WIPE_FEATHER = 30.dp

/** How far the word being sung lifts off the line. */
internal val WORD_RISE = 2.dp

/**
 * Extra room above a row for a word animated letter by letter, in multiples of [WORD_RISE]. Covers
 * the lift and the swell, or the tops of the letters would be shaved off.
 */
internal const val GROW_HEADROOM = 3f

/**
 * The lane kept clear on the far side of a duet line, so each voice keeps its own column. Only used
 * when a song has two voices.
 */
internal val DUET_LANE = 44.dp

/**
 * How tall a break stands while it is playing. It closes the rest of the time, so it leaves no hole
 * in the list.
 */
internal val GAP_ROW_HEIGHT = 40.dp
internal val GAP_ROW_SPACING = 16.dp

/** Alpha by distance from the line being sung; the last entry covers everything further out. */
internal val LINE_FALLOFF_ALPHA = floatArrayOf(1f, 0.8f, 0.7f, 0.58f, 0.46f)
internal val LINE_FALLOFF_BLUR = arrayOf(0.dp, 1.dp, 1.dp, 1.7.dp, 2.4.dp)

/**
 * [LINE_FALLOFF_ALPHA] for a phone, where the whole stack lies below the sung line, so it goes on
 * for longer and steeper.
 */
internal val LINE_FALLOFF_ALPHA_PHONE = floatArrayOf(1f, 0.74f, 0.6f, 0.48f, 0.4f, 0.34f)

/** The placeholder page: one entry per line of the song, one number per row that line wraps to. */
internal val SKELETON_BLOCKS = listOf(
    floatArrayOf(0.97f, 0.54f),
    floatArrayOf(0.92f, 0.99f, 0.41f),
    floatArrayOf(0.68f),
    floatArrayOf(0.95f, 0.73f),
    floatArrayOf(0.89f, 0.96f, 0.37f),
)

/** Matches the metrics of the 34sp lyric lines. */
internal val SKELETON_BAR = 26.dp
internal val SKELETON_LEADING = 15.dp
internal val SKELETON_BLOCK_GAP = 35.dp
internal const val SKELETON_PERIOD_MS = 1_400

/** What a line reads at while the list is being scrolled by hand. */
internal const val BROWSING_ALPHA = 0.8f

/** The playing line sits at 1. */
internal const val INACTIVE_SCALE = 0.98f

internal const val PRESSED_SCALE = 0.96f

/** Sized off the 34sp the lines are set in. [GAP_DOT_REST] is how bright an unlit dot is. */
internal const val GAP_DOTS = 3
internal val GAP_DOT_SIZE = 13.dp
internal val GAP_DOT_GAP = 5.dp
internal const val GAP_DOT_REST = 0.25f
internal const val GAP_REST_SCALE = 0.76f

/** How long the panel takes to settle on a new line, and how far ahead it starts. */
internal const val SCROLL_LEAD_MIN_MS = 350L
internal const val SCROLL_LEAD_MAX_MS = 500L

/**
 * One curve for dimming, blurring, scaling and scrolling, so a line handing over reads as a single
 * movement.
 */
internal val LYRIC_EASING = CubicBezierEasing(0.41f, 0f, 0.12f, 0.99f)
internal const val LYRIC_SETTLE_MS = 400

/**
 * Each row sets off slightly later than the one before it as the panel moves between lines, up to
 * this many rows back.
 */
internal const val STAGGER_STEPS = 3
internal const val STAGGER_FRACTION = 0.06f

/** How far the panel is going, and how long it takes. */
internal class ScrollRun(val id: Int, val delta: Float, val durationMs: Int) {
    /** The last row arrives this long after the panel sets off. */
    val spanMs: Float get() = durationMs * (1f + STAGGER_FRACTION * STAGGER_STEPS)
}

/**
 * How long before a line lands the panel starts moving to it, and how long the move takes: the
 * silence between the two lines, within bounds.
 */
internal fun scrollLead(lines: List<LyricLine>, positionMs: Long): Long {
    val current = lines.indexOfLast { it.timeMs <= positionMs }
    // Before the first line there is no current line, and `lines[-1]` would throw.
    if (current < 0) return SCROLL_LEAD_MIN_MS
    val next = lines.getOrNull(current + 1) ?: return SCROLL_LEAD_MIN_MS
    val gap = next.timeMs - lines[current].endMs
    return gap.coerceIn(SCROLL_LEAD_MIN_MS, SCROLL_LEAD_MAX_MS)
}

/**
 * How far a finger has to scroll the lyrics before the player's controls hide or return. Roughly a
 * line of body text, so a nudge doesn't count.
 */
internal val CONTROLS_SCROLL_SLOP = 20.dp

internal const val PARTICLES_PER_VOICE = 18

internal data class TranslationParticle(val anchor: Offset, val drift: Offset, val radius: Float, val delay: Float)
