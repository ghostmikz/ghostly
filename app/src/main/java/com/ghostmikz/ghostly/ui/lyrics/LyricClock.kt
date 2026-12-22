package com.ghostmikz.ghostly.ui.lyrics

import kotlin.math.abs

/**
 * The lyric playhead: a clock that runs on its own frames and is steered by the player's readings
 * rather than set by them. A reading is dated by when it was taken, not when it was seen, since a
 * busy main thread delays it. Only an announced jump moves the words backwards; an unannounced
 * disagreement is held until the next reading confirms it. Otherwise the words close the gap by
 * running up to [MAX_SLEW] faster or [MAX_SLOW] slower. All times are milliseconds on the
 * [System.nanoTime] clock. No Compose in here, so it can be tested frame by frame;
 * `rememberLyricClock` drives it.
 */
internal class LyricClock(startMs: Long) {
    var displayedMs: Double = startMs.toDouble()
        private set

    private var lastNowMs = Double.NaN

    // To tell a new reading from the same one again.
    private var lastReportMs = Long.MIN_VALUE
    private var lastSampledAtMs = Double.NaN

    /** A reading taken before playback stopped was taken standing still. */
    private var heldAtMs = Double.NEGATIVE_INFINITY

    private var lastDiscontinuity: Long? = null
    private var jumpPending = false

    // The newest reading believed: where the song was, and when.
    private var anchorAtMs = Double.NaN
    private var anchorMs = 0.0

    /** Learned from how far the song moves between readings. */
    private var rate = 1.0

    // Readings believed since the last jump, oldest first; see [learnRate].
    private val historyAt = DoubleArray(HISTORY)
    private val historyMs = DoubleArray(HISTORY)
    private var historySize = 0

    /** Whether the rate has been measured across a long enough stretch. */
    private var rateSettled = false

    // A reading that disagreed with the anchor, kept until the next one says which was wrong.
    private var suspectAtMs = Double.NaN
    private var suspectMs = 0L
    private var rejections = 0

    private var glideStartMs = Double.NaN
    private var glideOffsetMs = 0.0

    /** Forgets the run so far. Call when frames stopped arriving. */
    fun restart() {
        lastNowMs = Double.NaN
        jumpPending = false
        glideStartMs = Double.NaN
        clearSuspect()
    }

    /**
     * Playback is not moving: settles on [positionMs] outright, as of [nowMs]. Call for every reading
     * while stopped, so a seek made while paused still moves the words.
     */
    fun hold(positionMs: Long, nowMs: Double) {
        restart()
        displayedMs = positionMs.toDouble()
        heldAtMs = nowMs
    }

    /**
     * Advances to the frame at [nowMs] and returns where the lyrics should be drawn. [sampledAtMs] is
     * when [reportedMs] was taken, or NaN if unknown. [discontinuity] is any value that changes when
     * the playhead jumps on purpose.
     */
    fun frame(nowMs: Double, reportedMs: Long, sampledAtMs: Double, discontinuity: Long): Long {
        val firstOfRun = lastNowMs.isNaN()
        if (discontinuity != lastDiscontinuity) {
            if (lastDiscontinuity != null && !firstOfRun) jumpPending = true
            lastDiscontinuity = discontinuity
        }
        val isNew = reportedMs != lastReportMs ||
            (!sampledAtMs.isNaN() && sampledAtMs != lastSampledAtMs)
        lastReportMs = reportedMs
        lastSampledAtMs = sampledAtMs

        if (firstOfRun) {
            lastNowMs = nowMs
            // A reading taken while stopped is where the song still is; one taken while playing has moved on
            // since.
            val takenAt = when {
                sampledAtMs.isNaN() || sampledAtMs <= heldAtMs -> nowMs
                else -> minOf(sampledAtMs, nowMs)
            }
            anchor(takenAt, reportedMs)
            displayedMs = targetAt(nowMs)
            return displayedMs.toLong()
        }

        // Advance on what was known first: a jump folded in earlier would be advanced by this frame twice.
        val dt = (nowMs - lastNowMs).coerceAtLeast(0.0)
        lastNowMs = nowMs
        advance(nowMs, dt)

        if (isNew) {
            // A stamp from the future is a frame clock running a hair behind the reading.
            val takenAt = if (sampledAtMs.isNaN()) nowMs else minOf(sampledAtMs, nowMs)
            if (takenAt >= anchorAtMs || jumpPending) take(nowMs, takenAt, reportedMs)
        }
        return displayedMs.toLong()
    }

    /** Folds one new reading in, or holds it back if it disagrees with the song so far. */
    private fun take(nowMs: Double, takenAt: Double, reportedMs: Long) {
        if (jumpPending) {
            // The reading the jump was announced with.
            jumpPending = false
            clearSuspect()
            anchor(takenAt, reportedMs)
            jumpTo(nowMs)
            return
        }
        val elapsed = takenAt - anchorAtMs
        if (abs(reportedMs - (anchorMs + elapsed * rate)) <= tolerance(elapsed)) {
            clearSuspect()
            anchor(takenAt, reportedMs, continues = true)
            return
        }
        // One reading off with nothing announced is a bad reading; a second agreeing with it means the song
        // moved. After [MAX_REJECTIONS] in a row the next is taken anyway.
        val sinceSuspect = takenAt - suspectAtMs
        val agrees = !suspectAtMs.isNaN() && sinceSuspect >= 0 &&
            abs(reportedMs - (suspectMs + sinceSuspect * rate)) <= tolerance(sinceSuspect)
        rejections++
        if (agrees) {
            // The two agree, so they start the song's new stretch and its first rate measurement.
            val firstAt = suspectAtMs
            val first = suspectMs
            clearSuspect()
            anchor(firstAt, first)
            anchor(takenAt, reportedMs, continues = true)
        } else if (rejections > MAX_REJECTIONS) {
            clearSuspect()
            anchor(takenAt, reportedMs)
            // [advance] closes the gap from here, never backwards.
        } else {
            suspectAtMs = takenAt
            suspectMs = reportedMs
        }
    }

    /** How far a reading [elapsedMs] after the last may stray before it is doubted. */
    private fun tolerance(elapsedMs: Double): Double =
        OUTLIER_MS + abs(elapsedMs) * if (rateSettled) RATE_SLACK else UNSETTLED_RATE_SLACK

    /** [continues] says the song has not jumped since the last reading, so the two can measure the rate. */
    private fun anchor(atMs: Double, positionMs: Long, continues: Boolean = false) {
        anchorAtMs = atMs
        anchorMs = positionMs.toDouble()
        if (!continues) historySize = 0
        if (historySize == HISTORY) {
            historyAt.copyInto(historyAt, 0, 1, HISTORY)
            historyMs.copyInto(historyMs, 0, 1, HISTORY)
            historySize--
        }
        historyAt[historySize] = atMs
        historyMs[historySize] = anchorMs
        historySize++
        learnRate()
    }

    /**
     * Measured from the oldest reading within [RATE_WINDOW_MS] to the newest. Between neighbours half a
     * second apart, the player's jitter would be a few percent of the rate.
     */
    private fun learnRate() {
        val newest = historySize - 1
        if (newest < 1) return
        var oldest = 0
        while (oldest < newest && historyAt[newest] - historyAt[oldest] > RATE_WINDOW_MS) oldest++
        val span = historyAt[newest] - historyAt[oldest]
        if (span >= MIN_RATE_SPAN_MS) {
            rate = ((historyMs[newest] - historyMs[oldest]) / span).coerceIn(MIN_RATE, MAX_RATE)
            rateSettled = true
            return
        }
        // Not enough of a stretch yet: a rough step from the last two.
        val pairSpan = historyAt[newest] - historyAt[newest - 1]
        if (!rateSettled && pairSpan >= MIN_PAIR_SPAN_MS) {
            val measured = ((historyMs[newest] - historyMs[newest - 1]) / pairSpan)
                .coerceIn(MIN_RATE, MAX_RATE)
            rate += (measured - rate) * PAIR_LEARNING
        }
    }

    private fun clearSuspect() {
        suspectAtMs = Double.NaN
        rejections = 0
    }

    private fun advance(nowMs: Double, dt: Double) {
        val target = targetAt(nowMs)
        val step = dt * rate
        val error = target - (displayedMs + step)
        when {
            !glideStartMs.isNaN() -> {
                val progress = (nowMs - glideStartMs) / GLIDE_MS
                if (progress >= 1.0) {
                    displayedMs = target
                    glideStartMs = Double.NaN
                } else {
                    // The offset eases out while the target keeps moving, so the glide lands on a running playhead.
                    displayedMs = target + glideOffsetMs * (1.0 - smoothstep(progress))
                }
            }

            // Too far for slowing down to get there.
            error <= -LOST_MS || error >= LOST_MS -> displayedMs = target

            error >= GLIDE_FROM_MS -> {
                startGlide(nowMs - dt, displayedMs - (target - step))
                displayedMs = target + glideOffsetMs * (1.0 - smoothstep(dt / GLIDE_MS))
            }

            else -> {
                // Behind runs fast, ahead runs slow but never stops. The share closed grows with the frame but
                // never reaches all of it, so a long frame can't overshoot.
                val closing = error * (dt / (dt + CORRECTION_MS))
                displayedMs += step + closing.coerceIn(-MAX_SLOW * step, MAX_SLEW * step)
            }
        }
    }

    /** An announced jump: glides over [GLIDE_MS] when near, taken at once when not. */
    private fun jumpTo(nowMs: Double) {
        val offset = displayedMs - targetAt(nowMs)
        if (abs(offset) > GLIDE_MAX_MS) {
            displayedMs = targetAt(nowMs)
            glideStartMs = Double.NaN
        } else {
            startGlide(nowMs, offset)
        }
    }

    private fun startGlide(startMs: Double, offsetMs: Double) {
        glideStartMs = startMs
        glideOffsetMs = offsetMs
    }

    /** The newest reading believed, carried forward to [atMs]. */
    private fun targetAt(atMs: Double): Double = anchorMs + (atMs - anchorAtMs) * rate
}

private fun smoothstep(fraction: Double): Double {
    val t = fraction.coerceIn(0.0, 1.0)
    return t * t * (3.0 - 2.0 * t)
}

/** Readings land within a few tens of milliseconds, so this far off is not noise. */
private const val OUTLIER_MS = 250.0

/**
 * Extra allowance per millisecond between readings. Wider until the rate has been measured, or a
 * song at 1.5x looks like a run of jumps.
 */
private const val RATE_SLACK = 0.2
private const val UNSETTLED_RATE_SLACK = 0.75

/** Readings refused in a row before the next is taken whatever it says. */
private const val MAX_REJECTIONS = 2

/** Closer together, jitter dominates the measurement; further apart, a real change is followed too late. */
private const val MIN_RATE_SPAN_MS = 900.0
private const val RATE_WINDOW_MS = 4_000.0
private const val HISTORY = 16

/** For the rough step before then. */
private const val MIN_PAIR_SPAN_MS = 300.0
private const val PAIR_LEARNING = 0.5

/** A measurement outside these is noise. */
private const val MIN_RATE = 0.25
private const val MAX_RATE = 4.0

/**
 * The gap closes with this time constant, capped at [MAX_SLEW] faster and [MAX_SLOW] slower, too
 * little to notice against a sweep.
 */
private const val CORRECTION_MS = 600.0
private const val MAX_SLEW = 0.25
private const val MAX_SLOW = 0.5

/** Behind by this much, the words glide over [GLIDE_MS] rather than running fast. */
private const val GLIDE_FROM_MS = 300.0

private const val GLIDE_MS = 260.0

/** An announced jump further than this is taken at once. */
private const val GLIDE_MAX_MS = 2_000.0

/** A confirmed gap this wide is another part of the song, and is jumped to. */
private const val LOST_MS = 3_000.0
