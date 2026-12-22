package com.ghostmikz.ghostly.ui.lyrics

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.structuralEqualityPolicy
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ghostmikz.ghostly.lyrics.LyricAlignment
import com.ghostmikz.ghostly.lyrics.LyricLine
import com.ghostmikz.ghostly.lyrics.isGeniusSectionHeader
import com.ghostmikz.ghostly.ui.fadingEdges
import com.ghostmikz.ghostly.ui.keepScrollInList
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

internal fun adjustedLyricsPosition(positionMs: Long, offsetMs: Int): Long =
    (positionMs - offsetMs.toLong()).coerceAtLeast(0L)

/** Shown while the lookup is still out, so it doesn't claim there are no lyrics before it knows. */
@Composable
internal fun LyricsSkeleton(modifier: Modifier = Modifier) {
    val sweep = rememberInfiniteTransition(label = "lyricsSkeleton").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            tween(SKELETON_PERIOD_MS, easing = LinearEasing),
        ),
        label = "sweep",
    )
    BoxWithConstraints(
        // The list this stands in for puts the gutter back as content padding, so this has none.
        modifier.padding(top = 40.dp),
    ) {
        // Every bar sweeps against the width of the column, so one band crosses the whole page.
        val column = maxWidth
        Column(verticalArrangement = Arrangement.spacedBy(SKELETON_BLOCK_GAP)) {
            SKELETON_BLOCKS.forEach { rows ->
                Column(verticalArrangement = Arrangement.spacedBy(SKELETON_LEADING)) {
                    rows.forEach { fraction ->
                        Box(
                            Modifier
                                .fillMaxWidth(fraction)
                                .height(SKELETON_BAR)
                                .clip(RoundedCornerShape(4.dp))
                                // Read in the draw phase, or a pageful of these would recompose on every frame.
                                .drawWithCache {
                                    val full = column.toPx()
                                    val band = full * 0.45f
                                    val startX = -band + sweep.value * (full + band * 2)
                                    val brush = Brush.horizontalGradient(
                                        colors = listOf(
                                            Color.White.copy(alpha = 0.10f),
                                            Color.White.copy(alpha = 0.26f),
                                            Color.White.copy(alpha = 0.10f),
                                        ),
                                        startX = startX,
                                        endX = startX + band,
                                    )
                                    onDrawBehind { drawRect(brush) }
                                },
                        )
                    }
                }
            }
        }
    }
}

/**
 * Scrolling forward hides the player's controls, scrolling back shows them. Only direct finger
 * input counts, so auto-follow can't move them.
 */
@Composable
internal fun rememberPlayerControlsOnScroll(
    enabled: Boolean = true,
    onReveal: () -> Unit,
    onHide: () -> Unit,
): NestedScrollConnection {
    val controlsSlopPx = with(LocalDensity.current) { CONTROLS_SCROLL_SLOP.toPx() }
    val revealControls by rememberUpdatedState(onReveal)
    val hideControls by rememberUpdatedState(onHide)
    return remember(enabled, controlsSlopPx) {
        object : NestedScrollConnection {
            private var travel = 0f

            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (enabled && source == NestedScrollSource.UserInput && available.y != 0f) {
                    if (travel != 0f && (travel > 0f) != (available.y > 0f)) travel = 0f
                    travel += available.y
                    // Finger travelling up is the list going forward.
                    if (travel <= -controlsSlopPx) {
                        travel = 0f
                        hideControls()
                    } else if (travel >= controlsSlopPx) {
                        travel = 0f
                        revealControls()
                    }
                }
                return Offset.Zero
            }
        }
    }
}

/**
 * The lyrics view: the playing line crisp, the others falling out of focus with distance. Blur
 * needs API 31, so alpha carries the same hierarchy on older devices. Scrolling by hand suspends
 * the auto-follow for a couple of seconds.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun LyricsPanel(
    lines: List<LyricLine>,
    /** Romanized or translated copies of [lines], index for index; null shows the originals alone. */
    subLines: List<LyricLine>? = null,
    trackKey: String,
    playhead: LyricPlayhead,
    /** Whether a lookup for this track is still in flight. */
    looking: Boolean,
    isPlaying: Boolean,
    /** False while the panel is kept offscreen as a warm layout. */
    active: Boolean = true,
    onSeekToLine: (Long) -> Unit,
    controlsOpen: Boolean,
    onRevealControls: () -> Unit,
    onHideControls: () -> Unit,
    translationProgress: State<Float>? = null,
    /** Lets the player stand down its own swipe gestures while the list scrolls. */
    onScrollingChange: (Boolean) -> Unit = {},
    /** Whether picked lines can be turned into a card. */
    canPick: Boolean = false,
    /** Whether the reader is choosing lines for a share card. */
    picking: Boolean = false,
    /** Indices into [lines]. */
    picked: Set<Int> = emptySet(),
    /** Long-press on a line. */
    onPickLine: (Int) -> Unit = {},
    /** Tap on a line while picking. */
    onTogglePick: (Int) -> Unit = {},
    /** Holds the sung line in the middle of the panel rather than at its top, for wide layouts. */
    centerFocus: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val panelPlaying = isPlaying && active
    val clock = rememberLyricClock(trackKey, playhead, panelPlaying)
    val subReveal = rememberSubLyricsReveal(subLines, trackKey)

    val isSynced = remember(lines) { lines.any { it.timeMs > 0L } }
    // A single-voice song would only get a narrower panel from splitting into lanes.
    val duet = remember(lines) { lines.any { it.alignment == LyricAlignment.End } }

    val activeRows by remember(lines, isSynced) {
        derivedStateOf {
            if (!isSynced) emptyList() else activeLyricRows(lines, clock.longValue)
        }
    }
    // The uppermost unfinished vocal keeps the scroll anchor until its end, even as later rows begin.
    val scrollLine = activeRows.firstOrNull() ?: -1
    // A beat ahead of the singing, so the words are in place when they are sung. Separate from
    // [scrollLine], because the sweep must not lead.
    val leadLine by remember(lines, isSynced) {
        derivedStateOf {
            if (!isSynced) {
                -1
            } else {
                val now = clock.longValue
                activeLyricRows(lines, now + scrollLead(lines, now)).firstOrNull() ?: -1
            }
        }
    }
    // The outgoing line dims as the panel leaves it, so the dim, the blur and the movement are one
    // gesture.
    val focusLine = if (leadLine >= 0) leadLine else scrollLine
    val listState = rememberLazyListState()
    LaunchedEffect(listState) {
        snapshotFlow { listState.isScrollInProgress }.collect(onScrollingChange)
    }
    // LayoutInfo changes on every scroll frame, so observe only the height.
    val viewportHeight by remember(listState) {
        derivedStateOf { listState.layoutInfo.viewportSize.height }
    }
    val keepScroll = remember(listState) { keepScrollInList(listState) }
    var browsingByDrag by remember { mutableStateOf(false) }
    // The list must stay put while lines are being picked.
    val browsing = browsingByDrag || picking
    val onBottomHalfTap: () -> Unit = {
        // The player's controls must not surface while lines are being picked.
        if (!picking && !listState.isScrollInProgress) {
            onRevealControls()
        }
    }

    val reduceDynamicBlur by PlayerSettings.reduceDynamicBlur.collectAsStateWithLifecycle()
    val lyricsBlur by PlayerSettings.lyricsBlur.collectAsStateWithLifecycle()
    val reduceAnimation by PlayerSettings.reduceAnimation.collectAsStateWithLifecycle()

    val glowing = !reduceAnimation && !reduceDynamicBlur && lyricsBlur &&
        renderEffectBlurSupported

    LaunchedEffect(listState) {
        listState.interactionSource.interactions.collect { interaction ->
            if (interaction is DragInteraction.Start) {
                // Only suspends following. The drag's direction decides the controls; see [controlsOnScroll].
                browsingByDrag = true
            }
        }
    }

    // Scrolling on hides the player's controls; coming back up shows them.
    val controlsOnScroll = rememberPlayerControlsOnScroll(
        onReveal = { if (!picking) onRevealControls() },
        onHide = onHideControls,
    )

    val currentLine by rememberUpdatedState(focusLine)
    val activeOnScreen by remember(listState) {
        derivedStateOf {
            listState.layoutInfo.visibleItemsInfo.any { it.index == currentLine }
        }
    }
    // Paused, there is no song to follow back to.
    LaunchedEffect(browsingByDrag, activeOnScreen, listState.isScrollInProgress, panelPlaying) {
        if (panelPlaying && browsingByDrag && activeOnScreen && !listState.isScrollInProgress) {
            delay(600)
            browsingByDrag = false
        }
    }

    LaunchedEffect(browsingByDrag, listState.isScrollInProgress, panelPlaying) {
        if (panelPlaying && browsingByDrag && !listState.isScrollInProgress) {
            delay(5_000)
            browsingByDrag = false
        }
    }

    // One value and a frame clock that every row reads, rather than an animation per row.
    var run by remember(lines) { mutableStateOf(ScrollRun(0, 0f, LYRIC_SETTLE_MS)) }
    val since = remember(lines) { mutableFloatStateOf(0f) }
    LaunchedEffect(run.id) {
        if (run.id == 0) return@LaunchedEffect
        animate(
            initialValue = 0f,
            targetValue = run.spanMs,
            animationSpec = tween(run.spanMs.toInt(), easing = LinearEasing),
        ) { value, _ -> since.floatValue = value }
    }
    // Keyed to the track, not to [lines]: toggling the translation replaces every line, and a reset
    // would snap the panel back to the top.
    var placed by remember(trackKey) { mutableStateOf(false) }
    // Centred unsynced text would only open with half a screen of nothing.
    val centered = centerFocus && isSynced
    // Where a row [size] tall has to sit, in the list's own item offsets, to be the line being read.
    val focusOffset: (Int) -> Int = { size ->
        if (!centered) {
            0
        } else {
            val info = listState.layoutInfo
            (info.viewportStartOffset + info.viewportEndOffset) / 2 - size / 2
        }
    }
    // A newer line replaces an unfinished automatic scroll; only the user's own scrolling suspends
    // following.
    LaunchedEffect(focusLine, browsing, controlsOpen, active) {
        if (active && isSynced && !browsing &&
            focusLine >= 0 && focusLine in lines.indices
        ) {
            // The centred top padding only exists a frame after the viewport does.
            snapshotFlow { listState.layoutInfo }.first {
                it.viewportSize.height > 0 && (!centered || it.beforeContentPadding > 0)
            }
            // Keep the same anchor whether the playback controls are visible or hidden.
            val visible = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == focusLine }
            when {
                !placed -> {
                    listState.scrollToItem(focusLine, scrollOffset = -focusOffset(0))
                    // Centring needs the row's height, which is only known once it is laid out.
                    if (centered) {
                        listState.layoutInfo.visibleItemsInfo
                            .firstOrNull { it.index == focusLine }
                            ?.let { listState.scrollBy((it.offset - focusOffset(it.size)).toFloat()) }
                    }
                    placed = true
                }

                // Already on screen, so the distance is known and the move can use the run-up's duration and curve.
                visible != null -> {
                    val span = scrollLead(lines, clock.longValue).toInt()
                    val distance = (visible.offset - focusOffset(visible.size)).toFloat()
                    run = ScrollRun(run.id + 1, distance, span)
                    // The curve the rows catch up on; a different one would leave them trailing the list.
                    listState.animateScrollBy(
                        value = distance,
                        animationSpec = tween(durationMillis = span, easing = LYRIC_EASING),
                    )
                }

                // Off screen, so the distance isn't known: use the list's own staged scroll.
                else -> {
                    listState.animateScrollToItem(focusLine, scrollOffset = -focusOffset(0))
                    // That lands the row's top on the middle; settle the last half line once its height is known.
                    if (centered) {
                        listState.layoutInfo.visibleItemsInfo
                            .firstOrNull { it.index == focusLine }
                            ?.let {
                                listState.animateScrollBy(
                                    value = (it.offset - focusOffset(it.size)).toFloat(),
                                    animationSpec = tween(LYRIC_SETTLE_MS, easing = LYRIC_EASING),
                                )
                            }
                    }
                }
            }
        }
    }

    if (lines.isEmpty()) {
        val empty = modifier.revealLyricsControlsOnTap(!controlsOpen, onBottomHalfTap)
        // Only report "none" once the lookup has come back.
        if (looking) {
            LyricsSkeleton(empty)
        } else {
            Box(empty, contentAlignment = Alignment.Center) {
                Text(
                    text = "No lyrics for this track",
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White.copy(alpha = 0.6f),
                )
            }
        }
        return
    }

    LazyColumn(
        state = listState,
        modifier = modifier
            .bleedHorizontally(PLAYER_GUTTER)
            .nestedScroll(controlsOnScroll)
            .nestedScroll(keepScroll)
            // This gesture takes taps at the initial pass, so it would swallow every choice while picking.
            .revealLyricsControlsOnTap(!controlsOpen && !picking, onBottomHalfTap)
            .fadingEdges(),
        // Each row carries GLOW_ROOM of its own, so the list takes that much back. Centred, half the
        // viewport goes above the first line.
        contentPadding = PaddingValues(
            top = if (centered) {
                with(LocalDensity.current) { viewportHeight.toDp() } * 0.5f
            } else {
                40.dp - GLOW_ROOM
            },
            bottom = with(LocalDensity.current) { viewportHeight.toDp() } * 0.8f,
            start = PLAYER_GUTTER - GLOW_ROOM,
            end = PLAYER_GUTTER - GLOW_ROOM,
        ),
        verticalArrangement = Arrangement.spacedBy(0.dp),
    ) {
        itemsIndexed(lines) { index, line ->
            if (!isSynced && isGeniusSectionHeader(line.text)) {
                val sectionTitle = line.text.removePrefix("[").removeSuffix("]").trim()
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = if (index == 0) 6.dp else 24.dp, bottom = 8.dp)
                        .padding(horizontal = GLOW_ROOM),
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color.White.copy(alpha = 0.14f))
                            .padding(horizontal = 11.dp, vertical = 4.dp),
                    ) {
                        Text(
                            text = sectionTitle.uppercase(),
                            style = MaterialTheme.typography.labelMedium.copy(
                                letterSpacing = 1.3.sp,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.5.sp,
                            ),
                            color = Color.White.copy(alpha = 0.9f),
                        )
                    }
                }
                return@itemsIndexed
            }

            if (!isSynced && line.isGap) {
                Spacer(Modifier.height(14.dp))
                return@itemsIndexed
            }

            // Off the line being sung, not the one the panel is heading for: brightness must not run ahead of
            // the words.
            val offset = if (scrollLine < 0) 0 else index - scrollLine
            val distance = abs(offset)
            val isActive = isSynced && index in activeRows
            // Recedes to a floor rather than to nothing.
            val falloff = if (centerFocus) LINE_FALLOFF_ALPHA else LINE_FALLOFF_ALPHA_PHONE
            val step = distance.coerceAtMost(falloff.lastIndex)
            val blur by animateDpAsState(
                targetValue = when {
                    !isSynced || reduceDynamicBlur || !lyricsBlur || browsing || isActive -> 0.dp
                    else -> LINE_FALLOFF_BLUR[step.coerceAtMost(LINE_FALLOFF_BLUR.lastIndex)]
                },
                animationSpec = tween(LYRIC_SETTLE_MS, easing = LYRIC_EASING),
                label = "lyricBlur",
            )
            val lineAlpha by animateFloatAsState(
                targetValue = when {
                    !isSynced -> 0.95f

                    isActive -> 1f

                    // Scrolling by hand is not following along, so no row is singled out.
                    browsing -> BROWSING_ALPHA

                    else -> falloff[step]
                },
                animationSpec = tween(LYRIC_SETTLE_MS, easing = LYRIC_EASING),
                label = "lyricAlpha",
            )
            if (line.isGap) {
                // Three dots light in turn across the interlude.
                val until = lines.getOrNull(index + 1)?.timeMs ?: line.endMs
                // 0 before the break and 1 after. Only reads the clock while the break is running, so it never
                // redraws otherwise.
                val gapFill = remember(line, until, clock) {
                    derivedStateOf(structuralEqualityPolicy()) {
                        val now = clock.longValue
                        when {
                            now <= line.timeMs -> 0f
                            now >= until -> 1f
                            else -> GAP_RUNNING
                        }
                    }
                }
                // The row opens and closes with the break, so it leaves no dead space between verses.
                val swell by animateFloatAsState(
                    targetValue = if (isActive) 1f else 0f,
                    animationSpec = tween(
                        durationMillis = if (isActive) 400 else 350,
                        easing = LYRIC_EASING,
                    ),
                    label = "gapSwell",
                )
                val instrumental = "Instrumental"
                Box(
                    contentAlignment = Alignment.CenterStart,
                    modifier = Modifier
                        .height((GAP_ROW_HEIGHT + GAP_ROW_SPACING) * swell)
                        .clipToBounds(),
                ) {
                    Box(
                        modifier = Modifier
                            .blur(blur, BlurredEdgeTreatment.Unbounded)
                            .clip(RoundedCornerShape(10.dp))
                            // A gap can't be picked, only seeked to.
                            .clickable(enabled = isSynced && !picking) { onSeekToLine(line.timeMs) }
                            // Matches the inset every sung line carries.
                            .padding(GLOW_ROOM)
                            .size(
                                width = GAP_DOT_SIZE * 3 + GAP_DOT_GAP * 2,
                                height = GAP_DOT_SIZE,
                            )
                            .graphicsLayer {
                                val grow = GAP_REST_SCALE + (1f - GAP_REST_SCALE) * swell
                                scaleX = grow
                                scaleY = grow
                                transformOrigin = TransformOrigin(0f, 0.5f)
                                alpha = lineAlpha * swell
                            }
                            .drawBehind {
                                // Read in the draw phase, since the fill moves every frame.
                                val span = (until - line.timeMs).coerceAtLeast(1L)
                                val through = gapFill.value.takeUnless { it == GAP_RUNNING }
                                    ?: ((clock.longValue - line.timeMs).toFloat() / span).coerceIn(0f, 1f)
                                val radius = GAP_DOT_SIZE.toPx() / 2f
                                val stride = (GAP_DOT_SIZE + GAP_DOT_GAP).toPx()
                                repeat(GAP_DOTS) { dot ->
                                    // Each dot fills across its own share of the break.
                                    val lit = (through * GAP_DOTS - dot).coerceIn(0f, 1f)
                                    drawCircle(
                                        color = Color.White.copy(
                                            alpha = GAP_DOT_REST + (1f - GAP_DOT_REST) * lit,
                                        ),
                                        radius = radius,
                                        center = Offset(radius + dot * stride, size.height / 2f),
                                    )
                                }
                            }
                            .semantics { contentDescription = instrumental },
                    )
                }
            } else {
                val alignEnd = duet && line.alignment == LyricAlignment.End
                val style = if (isSynced) {
                    MaterialTheme.typography.headlineLarge.copy(
                        fontSize = 34.sp,
                        lineHeight = 41.sp,
                        fontWeight = FontWeight.ExtraBold,
                        textAlign = if (alignEnd) TextAlign.End else TextAlign.Start,
                    )
                } else {
                    MaterialTheme.typography.headlineMedium.copy(
                        fontSize = 30.sp,
                        lineHeight = 38.sp,
                        fontWeight = FontWeight.ExtraBold,
                        textAlign = if (alignEnd) TextAlign.End else TextAlign.Start,
                    )
                }
                // The other lines sit back rather than the playing one swelling. Anchored to the edge the words
                // start from, since scaling about the centre would fight the sweep.
                val sung = offset < 0
                // Rows ahead of the move fan out; the ones behind it arrive together.
                val behind = if (run.delta >= 0f) index - focusLine else focusLine - index
                val staggerDelay = behind.coerceIn(0, STAGGER_STEPS) *
                    STAGGER_FRACTION * run.durationMs
                val interaction = remember { MutableInteractionSource() }
                val pressed by interaction.collectIsPressedAsState()
                val scale by animateFloatAsState(
                    targetValue = when {
                        pressed -> PRESSED_SCALE
                        isActive -> 1f
                        else -> INACTIVE_SCALE
                    },
                    animationSpec = tween(
                        durationMillis = if (pressed) 120 else LYRIC_SETTLE_MS,
                        easing = LYRIC_EASING,
                    ),
                    label = "lyricScale",
                )
                // Fades with the line, so a handover is one light going down as the next comes up.
                val glow by animateFloatAsState(
                    targetValue = if (isActive && glowing) GLOW_ALPHA else 0f,
                    animationSpec = tween(durationMillis = 420),
                    label = "lyricGlow",
                )
                val shape = Modifier
                    .fillMaxWidth()
                    // The other voice's lane. Applied before the layer, so the row scales about the edge it is written
                    // from.
                    .padding(
                        start = if (duet && alignEnd) DUET_LANE else 0.dp,
                        end = if (duet && !alignEnd) DUET_LANE else 0.dp,
                    )
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        transformOrigin = TransformOrigin(if (alignEnd) 1f else 0f, 0.5f)
                        alpha = lineAlpha
                        // The list has already moved this row, so this gives back what it hasn't earned yet. Rows with
                        // nothing to catch up on never read the clock.
                        translationY = if (staggerDelay <= 0f) {
                            0f
                        } else {
                            val elapsed = since.floatValue
                            run.delta * (
                                LYRIC_EASING.transform(
                                    (elapsed / run.durationMs).coerceIn(0f, 1f),
                                ) - LYRIC_EASING.transform(
                                    ((elapsed - staggerDelay) / run.durationMs)
                                        .coerceIn(0f, 1f),
                                )
                                )
                        }
                    }
                    .blur(blur, BlurredEdgeTreatment.Unbounded)
                    .clip(RoundedCornerShape(10.dp))
                    // Everything unpicked dims, so no lane has to be reserved for a mark.
                    .background(
                        when {
                            index in picked -> Color.White.copy(alpha = 0.16f)
                            picking -> Color.White.copy(alpha = 0.05f)
                            else -> Color.Transparent
                        },
                    )
                    .then(
                        if (canPick) {
                            Modifier.combinedClickable(
                                interactionSource = interaction,
                                // No ripple where a tap does nothing.
                                indication = if (picking || isSynced) LocalIndication.current else null,
                                onLongClick = { onPickLine(index) },
                                onClick = {
                                    if (picking) {
                                        onTogglePick(index)
                                    } else if (isSynced) {
                                        onSeekToLine(line.timeMs)
                                    }
                                },
                            )
                        } else {
                            // Without cards there is nothing to pick, so the row keeps its plain tap.
                            Modifier.clickable(
                                enabled = isSynced,
                                interactionSource = interaction,
                                indication = LocalIndication.current,
                            ) { onSeekToLine(line.timeMs) }
                        },
                    )
                // Lead and answering vocal scale and dim together, and seek to the same place.
                val sub = subReveal.lines?.getOrNull(index)
                val subStyle = style.copy(
                    fontSize = SUB_LYRIC_FONT_SIZE,
                    lineHeight = SUB_LYRIC_LINE_HEIGHT,
                    fontWeight = FontWeight.Bold,
                )
                // The answering voice opens just ahead of its first word and folds away after its last. Without
                // timings of its own it uses the lead's. A row the panel is leaving closes only once the scroll has
                // landed, or the line being scrolled to overshoots.
                val backingOpen = line.background?.let { backing ->
                    val due by remember(backing, clock) {
                        derivedStateOf {
                            val now = clock.longValue
                            now >= backing.timeMs - BACKING_LEAD_MS && now < backing.endMs
                        }
                    }
                    val wanted = !isSynced || picking || if (backing.isWordSynced) {
                        due
                    } else {
                        isActive || index == focusLine
                    }
                    animateFloatAsState(
                        targetValue = if (wanted) 1f else 0f,
                        animationSpec = when {
                            reduceAnimation -> tween(0)

                            wanted -> tween(BACKING_OPEN_MS, easing = LYRIC_EASING)

                            else -> tween(
                                BACKING_CLOSE_MS,
                                delayMillis = if (index < focusLine) run.durationMs else 0,
                                easing = FastOutSlowInEasing,
                            )
                        },
                        label = "backingOpen",
                    )
                }
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Column(modifier = shape) {
                        PanelVoice(
                            line = line,
                            clock = clock,
                            style = voiceStyle(style, line.text, alignEnd, duet),
                            isActive = isActive,
                            sung = sung,
                            synced = isSynced,
                            browsing = browsing,
                            glowAlpha = glow,
                            room = GLOW_ROOM,
                            alignEnd = alignEnd,
                            laneLocked = duet,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        // A line handed back unchanged gets no second copy of itself.
                        sub?.takeIf { it.text.differsFrom(line.text) }?.let { subLine ->
                            PanelVoice(
                                line = subLine,
                                clock = clock,
                                style = voiceStyle(subStyle, subLine.text, alignEnd, duet),
                                isActive = isActive,
                                sung = sung,
                                synced = isSynced,
                                browsing = browsing,
                                glowAlpha = 0f,
                                room = 0.dp,
                                alignEnd = alignEnd,
                                laneLocked = duet,
                                rise = false,
                                // Only the rows in front of the reader, since each one is a layout walk per frame.
                                translationProgress = translationProgress.takeIf {
                                    if (isSynced) abs(index - focusLine) <= 1 else index < 4
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .revealBelow(subReveal.progress)
                                    // Tucked into the lead's glow inset, so the pair reads as one line.
                                    .padding(start = GLOW_ROOM, end = GLOW_ROOM, bottom = GLOW_ROOM)
                                    .offset(y = -SUB_LYRIC_TUCK)
                                    .graphicsLayer { alpha = SUB_LYRIC_ALPHA },
                            )
                        }
                        line.background?.let { backing ->
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .then(backingOpen?.let { Modifier.revealBacking(it, alignEnd) } ?: Modifier),
                            ) {
                                PanelVoice(
                                    line = backing.withoutBracketPunctuation(),
                                    clock = clock,
                                    style = voiceStyle(
                                        style.copy(
                                            fontSize = BACKING_FONT_SIZE,
                                            lineHeight = BACKING_LINE_HEIGHT,
                                        ),
                                        backing.text,
                                        alignEnd,
                                        duet,
                                    ),
                                    isActive = isActive,
                                    sung = sung,
                                    synced = isSynced,
                                    browsing = browsing,
                                    // No bloom on the second voice, or the row reads as two equal lines.
                                    glowAlpha = 0f,
                                    room = 0.dp,
                                    alignEnd = alignEnd,
                                    laneLocked = duet,
                                    rise = false,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        // No top inset: the lead's own bottom room is the gap.
                                        .padding(start = GLOW_ROOM, end = GLOW_ROOM, bottom = GLOW_ROOM)
                                        .graphicsLayer { alpha = BACKING_ALPHA },
                                )
                                sub?.background
                                    ?.takeIf { it.text.differsFrom(backing.text) }
                                    ?.let { subBacking ->
                                        PanelVoice(
                                            line = subBacking.withoutBracketPunctuation(),
                                            clock = clock,
                                            style = voiceStyle(
                                                subStyle.copy(
                                                    fontSize = SUB_BACKING_FONT_SIZE,
                                                    lineHeight = SUB_BACKING_LINE_HEIGHT,
                                                ),
                                                subBacking.text,
                                                alignEnd,
                                                duet,
                                            ),
                                            isActive = isActive,
                                            sung = sung,
                                            synced = isSynced,
                                            browsing = browsing,
                                            glowAlpha = 0f,
                                            room = 0.dp,
                                            alignEnd = alignEnd,
                                            laneLocked = duet,
                                            rise = false,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .revealBelow(subReveal.progress)
                                                .padding(start = GLOW_ROOM, end = GLOW_ROOM, bottom = GLOW_ROOM)
                                                .offset(y = -SUB_LYRIC_TUCK)
                                                .graphicsLayer { alpha = BACKING_ALPHA * SUB_LYRIC_ALPHA },
                                        )
                                    }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * One voice of a row in [LyricsPanel]: the lead, or the answering line under it, each lit on its
 * own word timings.
 */
@Composable
internal fun PanelVoice(
    line: LyricLine,
    clock: MutableLongState,
    style: TextStyle,
    isActive: Boolean,
    /** Whether the panel has already left this line behind. */
    sung: Boolean,
    synced: Boolean,
    browsing: Boolean,
    glowAlpha: Float,
    room: Dp,
    /** Whether this line is the right-hand voice's; see [LyricAlignment]. */
    alignEnd: Boolean,
    /** When true, alignment follows the duet lane, not the text direction. */
    laneLocked: Boolean = false,
    translationProgress: State<Float>? = null,
    /** Whether words lift as they are sung. Off for the small lines, where it competes with the lead. */
    rise: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val arabicScript = remember(line.text) { usesArabicScript(line.text) }
    val lyricStyle = if (arabicScript) {
        // The system font handles Arabic script.
        style
    } else {
        style
    }
    if (line.isWordSynced && !browsing) {
        // Every word-synced line goes through the sweep: swapping in a plain Text when a line hands over
        // made its brightness jump.
        val tail by animateFloatAsState(
            targetValue = if (sung) 1f else UNSUNG_ALPHA,
            label = "lyricTail",
        )
        SweptLyricLine(
            line = line,
            clock = clock,
            style = lyricStyle,
            dimAlpha = tail,
            modifier = modifier,
            glowAlpha = glowAlpha,
            glowRoom = room,
            feather = isActive,
            rise = rise,
            alignEnd = alignEnd,
            laneLocked = laneLocked,
            translationProgress = translationProgress,
            color = Color.White,
        )
    } else if (line.isWordSynced) {
        // Keep the sweep while browsing, but skip the bloom.
        val tail by animateFloatAsState(
            targetValue = if (sung) 1f else UNSUNG_ALPHA,
            label = "lyricTail",
        )
        SweptLyricLine(
            line = line,
            clock = clock,
            style = lyricStyle,
            dimAlpha = tail,
            modifier = modifier,
            glowAlpha = 0f,
            glowRoom = room,
            rise = rise,
            alignEnd = alignEnd,
            laneLocked = laneLocked,
            translationProgress = translationProgress,
            color = Color.White,
        )
    } else {
        // No word timings, so the line lights whole when it starts, and sits at [UNSUNG_ALPHA] until then,
        // as word-synced lines do. Lyrics with no timing at all stay lit.
        val lit by animateFloatAsState(
            targetValue = if (!synced || sung || isActive) 1f else UNSUNG_ALPHA,
            label = "lyricLit",
        )
        var layout by remember(line.text) { mutableStateOf<TextLayoutResult?>(null) }
        Text(
            text = line.text,
            style = lyricStyle,
            color = Color.White.copy(alpha = lit),
            onTextLayout = { layout = it },
            modifier = modifier.lyricParticles(layout, translationProgress, room).padding(room),
        )
    }
}

/**
 * What [LyricsPanel] draws under each line, and how far it has opened. One clock for the whole
 * panel, with [progress] only read in layout and draw (see [revealBelow]).
 */
internal class SubLyricsReveal(val progress: State<Float>, lines: State<List<LyricLine>?>) {
    /** Held through the collapse, so the words fold away rather than vanish. */
    val lines: List<LyricLine>? by lines
}

@Composable
internal fun rememberSubLyricsReveal(target: List<LyricLine>?, trackKey: String): SubLyricsReveal {
    val reduceAnimation by PlayerSettings.reduceAnimation.collectAsStateWithLifecycle()
    // Keyed to the track: a new song must not fold away the last song's translation.
    val shown = remember(trackKey) { mutableStateOf(target) }
    val progress = remember(trackKey) { Animatable(if (target != null) 1f else 0f) }
    LaunchedEffect(target, trackKey, reduceAnimation) {
        if (reduceAnimation) {
            shown.value = target
            progress.snapTo(if (target != null) 1f else 0f)
            return@LaunchedEffect
        }
        // Closes one before opening the other, so two scripts never share the gap.
        if (shown.value != null && shown.value !== target && progress.value > 0f) {
            progress.animateTo(0f, tween(SUB_LYRIC_CLOSE_MS, easing = FastOutSlowInEasing))
        }
        if (target != null) {
            shown.value = target
            progress.animateTo(1f, tween(SUB_LYRIC_OPEN_MS, easing = LYRIC_EASING))
        } else {
            shown.value = null
        }
    }
    return remember(trackKey) { SubLyricsReveal(progress.asState(), shown) }
}

/**
 * Opens downward out of the line above. Reads [progress] outside composition, so only layout and
 * draw run per frame.
 */
internal fun Modifier.revealBelow(progress: State<Float>): Modifier = this
    .layout { measurable, constraints ->
        val placeable = measurable.measure(constraints)
        val open = progress.value
        val height = (placeable.height * open).roundToInt()
        layout(placeable.width, height) {
            placeable.placeWithLayer(0, 0) {
                translationY = -placeable.height * (1f - open) * 0.6f
                alpha = open * open
            }
        }
    }

/**
 * Opens the answering voice under its lead as [progress] runs from 0 to 1, scaled from the edge the
 * line is written from. Draws nothing once closed.
 */
internal fun Modifier.revealBacking(progress: State<Float>, alignEnd: Boolean): Modifier = this
    .layout { measurable, constraints ->
        val placeable = measurable.measure(constraints)
        val open = progress.value
        val rise = BACKING_RISE.toPx()
        layout(placeable.width, (placeable.height * open).roundToInt()) {
            placeable.placeWithLayer(0, 0) {
                alpha = (open * BACKING_FADE_LEAD).coerceAtMost(1f)
                translationY = rise * (1f - open)
                val grow = BACKING_REST_SCALE + (1f - BACKING_REST_SCALE) * open
                scaleX = grow
                scaleY = grow
                transformOrigin = TransformOrigin(if (alignEnd) 1f else 0f, 0f)
            }
        }
    }

internal fun String.differsFrom(original: String): Boolean =
    trim().lowercase(Locale.ROOT) != original.trim().lowercase(Locale.ROOT)

/**
 * The answering vocal without its parentheses, for display only. Applied to the words too, since
 * [SweptLyricLine] searches for them in the text it draws.
 */
internal fun LyricLine.withoutBracketPunctuation(): LyricLine = copy(
    text = text.stripParens(),
    words = words.mapNotNull { word -> word.withoutChars { it == '(' || it == ')' } },
)

internal fun String.stripParens(): String = replace("(", "").replace(")", "").trim()
