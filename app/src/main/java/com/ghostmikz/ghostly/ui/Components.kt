// Parts adapted from BitChord (https://github.com/kushagrasinghx/BitChord), GPLv3.
package com.ghostmikz.ghostly.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.EaseInCubic
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ghostmikz.ghostly.R
import com.ghostmikz.ghostly.data.History
import com.ghostmikz.ghostly.data.Prefs
import com.ghostmikz.ghostly.data.Song
import com.ghostmikz.ghostly.data.TagWriter
import com.ghostmikz.ghostly.ui.backdrop.backdrops.layerBackdrop
import com.ghostmikz.ghostly.ui.backdrop.backdrops.rememberLayerBackdrop
import com.ghostmikz.ghostly.ui.icons.BitChordIcons
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

private fun Modifier.plainClick(onClick: () -> Unit) =
    clickable(interactionSource = null, indication = null, onClick = onClick)

@Composable
fun PlayShuffleButtons(onPlay: () -> Unit, onShuffle: () -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().padding(horizontal = 24.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(
            Modifier.weight(1f).height(50.dp).bounceClick(onClick = onPlay).clip(CircleShape).background(
                GhostlyColors.Text,
            ),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                painterResource(R.drawable.ic_player_play),
                null,
                tint = GhostlyColors.Background,
                modifier = Modifier.size(26.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text("Play", color = GhostlyColors.Background, fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
        }
        Row(
            Modifier.weight(1f).height(50.dp).bounceClick(onClick = onShuffle).clip(CircleShape).background(
                GhostlyColors.Surface,
            )
                .border(1.dp, GhostlyColors.Outline, CircleShape),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(BitChordIcons.Shuffle, null, tint = GhostlyColors.Text, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(8.dp))
            Text("Shuffle", color = GhostlyColors.Text, fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

/** Segmented tabs whose selected pill slides between the segments. */
@Composable
fun SegmentedTabs(
    labels: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    container: Color = GhostlyColors.Card,
    /**
     * The pill's position from [rememberSegmentSlide]. Hoist it for tabs that are rebuilt when the
     * selection changes, so the slide survives the rebuild.
     */
    slide: State<Float>? = null,
) {
    if (labels.isEmpty()) return
    val haptics = LocalHapticFeedback.current
    val own = rememberSegmentSlide(selected)
    val pill = slide ?: own
    BoxWithConstraints(
        modifier.fillMaxWidth().padding(horizontal = 16.dp).height(42.dp).clip(CircleShape)
            .background(container).padding(4.dp),
    ) {
        val segment = constraints.maxWidth.toFloat() / labels.size
        Box(
            Modifier
                .matchParentSize()
                // Read in the layout phase, so the slide recomposes nothing.
                .layout { measurable, constraints ->
                    val placeable = measurable.measure(Constraints.fixed(segment.roundToInt(), constraints.maxHeight))
                    layout(constraints.maxWidth, constraints.maxHeight) {
                        placeable.place((pill.value * segment).roundToInt(), 0)
                    }
                }
                .clip(CircleShape)
                .background(GhostlyColors.Selected),
        )
        Row(Modifier.fillMaxSize()) {
            labels.forEachIndexed { i, label ->
                Box(
                    Modifier.weight(1f).fillMaxHeight().clip(CircleShape).plainClick {
                        if (i != selected) {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSelect(i)
                        }
                    },
                    contentAlignment = Alignment.Center,
                ) {
                    // Shrinks to fit: five labels share a narrow phone's width.
                    BasicText(
                        label,
                        style = TextStyle(color = GhostlyColors.Text, fontWeight = FontWeight.SemiBold),
                        maxLines = 1,
                        autoSize = TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = 14.sp),
                        modifier = Modifier.padding(horizontal = 2.dp),
                    )
                }
            }
        }
    }
}

/** The position of the selected pill in [SegmentedTabs]; snaps when "Reduce animation" is on. */
@Composable
fun rememberSegmentSlide(selected: Int): State<Float> {
    val reduceAnimation by Prefs.reduceAnimation.state.collectAsState()
    val motion: AnimationSpec<Float> =
        if (reduceAnimation) {
            snap()
        } else {
            spring(PILL_DAMPING, Spring.StiffnessMediumLow)
        }
    return animateFloatAsState(selected.coerceAtLeast(0).toFloat(), motion, label = "segmentStart")
}

private const val PILL_DAMPING = 0.8f

@Composable
fun BigTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.displayLarge,
        color = GhostlyColors.Text,
        modifier = modifier.padding(horizontal = 16.dp, vertical = 8.dp),
    )
}

@Composable
fun ShelfTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        color = GhostlyColors.Text,
        fontSize = 21.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.3).sp,
        modifier = modifier.padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 12.dp),
    )
}

@Composable
fun SongRow(
    song: Song,
    playing: Boolean,
    onClick: () -> Unit,
    menu: @Composable (onDismiss: () -> Unit) -> Unit,
    trackNumber: Int? = null,
    onPlayNext: (() -> Unit)? = null,
    /** Long-press picks songs; while any are picked, taps pick too. */
    selection: SongSelection? = null,
) {
    val selecting = selection != null && selection.active
    val tick = rememberTick()
    val picked = selecting && selection!!.contains(song.id)
    val tap = if (selecting) ({ selection!!.toggle(song.id) }) else onClick
    val longPress: (() -> Unit)? = selection?.let { sel ->
        {
            tick()
            sel.toggle(song.id)
        }
    }
    val swipe by Prefs.swipePlayNext.state.collectAsState()
    if (onPlayNext == null || !swipe || selecting) {
        SongRowContent(song, playing, tap, menu, trackNumber, longPress, if (selecting) picked else null)
        return
    }
    // "Play next on swipe": dragging the row right queues it next.
    val context = LocalContext.current
    val state = rememberSwipeToDismissBoxState(confirmValueChange = { v ->
        if (v == SwipeToDismissBoxValue.StartToEnd) {
            onPlayNext()
            QueueNotice.show("Song will play next")
        }
        false
    })
    // Only opaque while dragged, so a page's colour backdrop shows through a still row.
    val dragging = state.dismissDirection != SwipeToDismissBoxValue.Settled
    SwipeToDismissBox(
        state,
        enableDismissFromEndToStart = false,
        backgroundContent = {
            if (dragging) {
                Row(
                    Modifier.fillMaxSize().background(GhostlyColors.CardHigh).padding(start = 24.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(BitChordIcons.Queue, null, tint = GhostlyColors.Text, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(10.dp))
                    Text("Play Next", color = GhostlyColors.Text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        },
    ) {
        Box(if (dragging) Modifier.background(GhostlyColors.Background) else Modifier) {
            SongRowContent(song, playing, tap, menu, trackNumber, longPress, null)
        }
    }
}

@Composable
private fun SongRowContent(
    song: Song,
    playing: Boolean,
    onClick: () -> Unit,
    menu: @Composable (onDismiss: () -> Unit) -> Unit,
    trackNumber: Int?,
    onLongClick: (() -> Unit)?,
    /** Null when not selecting. */
    picked: Boolean?,
) {
    var open by remember { mutableStateOf(false) }
    // Only album rows tint the playing track; library lists leave it plain.
    val tinted = trackNumber != null && playing
    val titleColor by animateColorAsState(
        if (tinted) GhostlyColors.Accent else GhostlyColors.Text,
        label = "song row title",
    )
    val rowBackground by animateColorAsState(
        when {
            picked == true -> GhostlyColors.Text.copy(alpha = 0.10f)
            tinted -> GhostlyColors.Accent.copy(alpha = 0.14f)
            else -> Color.Transparent
        },
        label = "song row background",
    )
    Row(
        Modifier.fillMaxWidth().drawBehind { drawRect(rowBackground) }
            .combinedClickable(onClick = onClick, onLongClick = onLongClick).padding(start = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (trackNumber != null) {
            Box(Modifier.width(28.dp), contentAlignment = Alignment.CenterStart) {
                if (playing) {
                    EqBars(Modifier.size(16.dp))
                } else {
                    Text(
                        if (trackNumber > 0) "$trackNumber" else "-",
                        color = GhostlyColors.TextSecondary,
                        fontSize = 16.sp,
                    )
                }
            }
        } else {
            Box(Modifier.size(52.dp)) {
                AlbumArt(song, Modifier.fillMaxSize(), corner = 6.dp)
                if (playing) {
                    Box(
                        Modifier.fillMaxSize().clip(RoundedCornerShape(6.dp)).background(Color(0x99000000)),
                        Alignment.Center,
                    ) {
                        EqBars(Modifier.size(20.dp), Color.White)
                    }
                }
            }
        }
        Column(Modifier.weight(1f).padding(start = 14.dp)) {
            Row(Modifier.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        song.title,
                        color = titleColor,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        song.artist,
                        color = GhostlyColors.TextSecondary,
                        fontSize = 15.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    formatTime(song.durationMs),
                    color = GhostlyColors.TextSecondary,
                    fontSize = 15.sp,
                    modifier = Modifier.padding(start = 8.dp),
                )
                if (picked != null) {
                    Box(Modifier.size(48.dp), Alignment.Center) { PickedMark(picked) }
                } else {
                    Box {
                        IconButton(onClick = { open = true }) {
                            Icon(Icons.Rounded.MoreVert, "More", tint = GhostlyColors.Text)
                        }
                        DropdownMenu(
                            expanded = open,
                            onDismissRequest = { open = false },
                            containerColor = GhostlyColors.Card,
                            shape = RoundedCornerShape(14.dp),
                        ) { menu { open = false } }
                    }
                }
            }
            HorizontalDivider(thickness = 0.5.dp, color = GhostlyColors.Divider)
        }
    }
}

@Composable
fun SquareCard(
    song: Song?,
    title: String,
    subtitle: String,
    width: Dp = 160.dp,
    round: Boolean = false,
    onClick: () -> Unit,
) {
    Column(Modifier.width(width).bounceClick(scaleDown = 0.95f, onClick = onClick)) {
        AlbumArt(song, Modifier.size(width), corner = if (round) width / 2 else 10.dp, px = 400)
        Spacer(Modifier.height(8.dp))
        Text(
            title,
            color = GhostlyColors.Text,
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = if (round) Modifier.align(Alignment.CenterHorizontally) else Modifier,
        )
        if (subtitle.isNotEmpty()) {
            Text(
                subtitle,
                color = GhostlyColors.TextSecondary,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = if (round) Modifier.align(Alignment.CenterHorizontally) else Modifier,
            )
        }
    }
}

@Composable
fun <T> Shelf(title: String, items: List<T>, key: (T) -> Any, card: @Composable (T) -> Unit) {
    if (items.isEmpty()) return
    ShelfTitle(title)
    // A keyed row stays on the card it showed first, so a song that just moved to the front would land
    // off screen: scroll back to it.
    val state = rememberLazyListState()
    val first = key(items.first())
    LaunchedEffect(first) { state.scrollToItem(0) }
    LazyRow(
        state = state,
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        items(items, key = key) { card(it) }
    }
}

@Composable
fun NavRow(icon: ImageVector, label: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(start = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = GhostlyColors.Text, modifier = Modifier.size(26.dp))
        Column(Modifier.weight(1f).padding(start = 22.dp)) {
            Row(Modifier.padding(vertical = 16.dp, horizontal = 0.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(label, color = GhostlyColors.Text, fontSize = 19.sp, modifier = Modifier.weight(1f))
                Icon(
                    BitChordIcons.ChevronRight,
                    null,
                    tint = GhostlyColors.TextSecondary,
                    modifier = Modifier.padding(end = 16.dp).size(18.dp),
                )
            }
            HorizontalDivider(thickness = 0.5.dp, color = GhostlyColors.Divider)
        }
    }
}

data class TabItem(val label: String, val icon: ImageVector)

/** The default floating tab bar. Its pill rides a spring and stretches while it lags behind its target. */
@Composable
fun FloatingTabBar(tabs: List<TabItem>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val motion = motionOn()
    val tick = rememberTick()
    val density = LocalDensity.current
    val spec: AnimationSpec<Float> = if (motion) spring(dampingRatio = 0.72f, stiffness = 320f) else snap()
    var dragOffset by remember { mutableFloatStateOf(0f) }
    var rowSize by remember { mutableStateOf(IntSize.Zero) }
    val gapPx = with(density) { 6.dp.toPx() }
    val tabCount = tabs.size
    val tabWidthPx = if (rowSize.width > 0) (rowSize.width - gapPx * (tabCount - 1)) / tabCount else 0f
    val stepPx = if (rowSize.width > 0) (rowSize.width + gapPx) / tabCount else 0f
    val target = if (stepPx > 0f) selected * stepPx + dragOffset else 0f
    val offset by animateFloatAsState(target, spec, label = "pillOffset")
    // How much of a tab's stride the pill is still behind.
    val lag = if (stepPx > 0f) (abs(target - offset) / stepPx).coerceIn(0f, 1f) else 0f
    LaunchedEffect(selected) { dragOffset = 0f }
    val currentStep by rememberUpdatedState(stepPx)
    val currentSelected by rememberUpdatedState(selected)
    val choose by rememberUpdatedState(onSelect)

    Box(
        modifier.fillMaxWidth().clip(CircleShape).frosted(CircleShape, GhostlyColors.Surface)
            .border(
                GLASS_EDGE_WIDTH,
                if (LocalPalette.current.isDark) GLASS_EDGE_COLOR else GhostlyColors.BarBorder,
                CircleShape,
            )
            .padding(4.dp),
    ) {
        if (tabWidthPx > 0f) {
            Box(
                Modifier.width(with(density) { tabWidthPx.toDp() }).height(with(density) { rowSize.height.toDp() })
                    .graphicsLayer {
                        translationX = offset
                        scaleX = 1f + lag * 0.16f
                        scaleY = 1f - lag * 0.16f * 0.5f
                    }
                    .clip(CircleShape).background(GhostlyColors.Text.copy(alpha = 0.14f)),
            )
        }
        Row(
            Modifier.fillMaxWidth().onSizeChanged { rowSize = it }
                .pointerInput(Unit) {
                    var total = 0f
                    var start = currentSelected
                    var lastTab = currentSelected
                    detectHorizontalDragGestures(
                        onDragStart = {
                            total = 0f
                            start = currentSelected
                            lastTab = start
                        },
                        onDragCancel = { dragOffset = 0f },
                        onDragEnd = {
                            val step = currentStep
                            if (step > 0f) {
                                val i = (start + total / step).coerceIn(0f, (tabCount - 1).toFloat()).roundToInt()
                                if (i != currentSelected) choose(i)
                            }
                            dragOffset = 0f
                        },
                    ) { _, delta ->
                        val step = currentStep
                        if (step <= 0f) return@detectHorizontalDragGestures
                        total += delta
                        val position = (start + total / step).coerceIn(0f, (tabCount - 1).toFloat())
                        dragOffset = position * step - currentSelected * step
                        if (position.roundToInt() != lastTab) {
                            lastTab = position.roundToInt()
                            tick()
                        }
                    }
                },
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            tabs.forEachIndexed { i, tab ->
                val isSelected = i == selected
                val scale by animateFloatAsState(if (isSelected) 1.08f else 1f, spec, label = "tabScale")
                val tint by animateColorAsState(
                    if (isSelected) GhostlyColors.Text else GhostlyColors.TextSecondary,
                    tween(200),
                    label = "tabTint",
                )
                Column(
                    Modifier.weight(1f).clip(CircleShape).plainClick {
                        if (!isSelected) tick()
                        onSelect(i)
                    }.padding(vertical = 6.5.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(
                        tab.icon,
                        tab.label,
                        tint = tint,
                        modifier = Modifier.size(28.dp).graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                        },
                    )
                    Spacer(Modifier.height(1.dp))
                    Text(
                        tab.label,
                        color = tint,
                        fontSize = 10.sp,
                        letterSpacing = 0.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

/**
 * The Liquid Glass tab bar. The selection pill (PillMotion.kt) lifts into a lens while it travels,
 * then lands flat.
 */
@Composable
fun GlassTabBar(tabs: List<TabItem>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val motion = motionOn()
    val tick = rememberTick()
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val pill = remember { GlassPillMotion(scope, selected) }
    pill.reduceMotion = !motion
    LaunchedEffect(selected) { pill.animateTo(selected) }
    val choose by rememberUpdatedState(onSelect)
    val reduceBlur by Prefs.reduceBlur.state.collectAsState()
    // The lens samples the recorded page, so without one only the flat pill is drawn.
    val glassPill = isGlassSupported() && !reduceBlur && LocalAppBackdrop.current != null
    val barGlass = rememberLayerBackdrop()
    val tabRow = rememberLayerBackdrop()
    val content = glassContentColor()
    val spec: AnimationSpec<Float> = if (motion) spring(dampingRatio = 0.72f, stiffness = 320f) else snap()

    var rowSize by remember { mutableStateOf(IntSize.Zero) }
    val stepPx = if (rowSize.width > 0) rowSize.width.toFloat() / tabs.size else 0f
    pill.stepDp = stepPx / density.density
    val padPx = with(density) { 4.dp.toPx() }
    val rowH = rowSize.height.toFloat()
    val restSize = Size(stepPx, rowH)
    // As tall as the whole bar plus the growth, keeping the tab's proportions.
    val liftedH = rowH + padPx * 2 + with(density) { PILL_GROW_HEIGHT.toPx() }
    val liftedSize = if (rowH > 0f) Size(liftedH * stepPx / rowH, liftedH) else restSize

    // Unclipped, because the lifted lens reaches past the bar's edges.
    Box(modifier.fillMaxWidth()) {
        CompositionLocalProvider(LocalGlassExport provides barGlass) {
            Box(Modifier.fillMaxWidth().height(64.dp).clip(CircleShape).liquidGlass(CircleShape).padding(4.dp)) {
                if (stepPx > 0f && (!glassPill || pill.isFlat)) {
                    FlatSelectionPill(
                        glassIndicatorColor(),
                        Modifier.matchParentSize().pillPlacement(
                            center = { Offset(pill.position * stepPx + stepPx / 2f, rowH / 2f) },
                            size = { pill.liveSize(restSize, liftedSize) },
                        ),
                    )
                }
                Row(
                    Modifier.fillMaxSize().onSizeChanged { rowSize = it }.layerBackdrop(tabRow)
                        .pointerInput(tabs.size) {
                            var last = -1
                            detectHorizontalDragGestures(
                                onDragStart = { offset ->
                                    pill.startDrag()
                                    last = (offset.x / (size.width / tabs.size)).toInt()
                                },
                                onDragEnd = {
                                    val i = pill.position.roundToInt().coerceIn(0, tabs.lastIndex)
                                    pill.release(i)
                                    choose(i)
                                },
                                onDragCancel = { pill.release(pill.index) },
                            ) { change, _ ->
                                val step = size.width.toFloat() / tabs.size
                                pill.dragTo((change.position.x / step - 0.5f).coerceIn(0f, tabs.lastIndex.toFloat()))
                                val over = (change.position.x / step).toInt().coerceIn(0, tabs.lastIndex)
                                if (over != last) {
                                    last = over
                                    tick()
                                }
                            }
                        },
                ) {
                    tabs.forEachIndexed { i, tab ->
                        val isSelected = i == selected
                        val scale by animateFloatAsState(if (isSelected) 1.08f else 1f, spec, label = "glassTabScale")
                        val contentColor by animateColorAsState(
                            if (isSelected) content else content.copy(alpha = 0.65f),
                            tween(200),
                            label = "glassTabFg",
                        )
                        Column(
                            Modifier.weight(1f).fillMaxHeight().clip(CircleShape)
                                .plainClick {
                                    if (i != selected) tick()
                                    onSelect(i)
                                },
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Icon(
                                tab.icon,
                                tab.label,
                                tint = contentColor,
                                modifier = Modifier.size(26.dp).graphicsLayer {
                                    scaleX = scale
                                    scaleY = scale
                                },
                            )
                            Spacer(Modifier.height(1.dp))
                            Text(
                                tab.label,
                                color = contentColor,
                                fontSize = 10.sp,
                                letterSpacing = 0.5.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            }
        }
        if (glassPill && stepPx > 0f && !pill.isFlat) {
            GlassSelectionPill(
                motion = pill,
                fillColor = glassIndicatorColor(),
                barGlass = barGlass,
                tabRow = tabRow,
                modifier = Modifier.matchParentSize().pillPlacement(
                    center = { Offset(pill.position * stepPx + stepPx / 2f + padPx, rowH / 2f + padPx) },
                    size = { pill.liveSize(restSize, liftedSize) },
                ),
            )
        }
    }
}

/** The tab bar shrunk to one round button while scrolling down; a tap brings it back. */
@Composable
fun TabBubble(tab: TabItem, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier.size(64.dp).clip(CircleShape).liquidGlass(CircleShape).bounceClick(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(tab.icon, tab.label, tint = glassContentColor(), modifier = Modifier.size(26.dp)) }
}

/** Floating mini player that sits above the tab bar. */
@Composable
fun MiniPlayer(
    state: PlayerState,
    vm: PlayerViewModel,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
    sidePadding: Dp = 18.dp,
    dragModifier: Modifier = Modifier,
    /** Where the cover is, so the player's cover can fly to and from it. */
    onArtPlaced: (LayoutCoordinates) -> Unit = {},
    /** True while the player's own cover is in flight over this one. */
    hideArt: () -> Boolean = { false },
) {
    val song = state.current ?: return
    Row(
        modifier.fillMaxWidth().padding(horizontal = sidePadding).height(64.dp).clip(CircleShape)
            .background(GhostlyColors.MiniBar).border(1.dp, GhostlyColors.BarBorder, CircleShape)
            .miniTrackSwipe(onNext = { vm.next() }, onPrevious = { vm.previous() })
            .then(dragModifier)
            .bounceClick(scaleDown = 0.97f, haptic = false, onClick = onOpen)
            .padding(start = 10.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AlbumArt(
            song,
            Modifier.size(46.dp).onGloballyPositioned(onArtPlaced).graphicsLayer { alpha = if (hideArt()) 0f else 1f },
            corner = 8.dp,
        )
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(
                song.title,
                color = GhostlyColors.Text,
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                song.artist,
                color = GhostlyColors.TextSecondary,
                fontSize = 15.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(
            painterResource(if (state.isPlaying) R.drawable.ic_player_pause else R.drawable.ic_player_play),
            "Play or pause",
            tint = GhostlyColors.Text,
            modifier = Modifier.size(44.dp).bounceClick(scaleDown = 0.8f) { vm.togglePlay() }.padding(4.dp),
        )
        Spacer(Modifier.width(8.dp))
        Icon(
            painterResource(R.drawable.ic_player_next),
            "Next",
            tint = GhostlyColors.Text,
            modifier = Modifier.size(44.dp).bounceClick(scaleDown = 0.8f) { vm.next() }.padding(4.dp),
        )
    }
}

@Composable
fun SongMenuItems(song: Song, actions: LibraryActions, onDismiss: () -> Unit) {
    val favs by History.favorites.collectAsState()
    val fav = song.id in favs

    @Composable
    fun item(text: String, icon: ImageVector, run: () -> Unit) = DropdownMenuItem(
        text = { Text(text, color = GhostlyColors.Text) },
        leadingIcon = { Icon(icon, null, tint = GhostlyColors.Text, modifier = Modifier.size(20.dp)) },
        onClick = {
            onDismiss()
            run()
        },
    )
    item("Play next", BitChordIcons.Queue) {
        actions.playNext(song)
        QueueNotice.show("Song will play next")
    }
    item("Add to playlist", BitChordIcons.Plus) { actions.addToPlaylist(listOf(song)) }
    actions.removeFromPlaylist?.let { remove -> item("Remove from playlist", BitChordIcons.Library) { remove(song) } }
    item(if (fav) "Remove from Liked" else "Like", if (fav) BitChordIcons.StarFilled else BitChordIcons.Star) {
        History.toggleFavorite(song.id)
    }
    item("Go to album", BitChordIcons.Library) { actions.openAlbum(song.albumId) }
    item("Go to artist", BitChordIcons.MusicNote) { actions.openArtist(song.artist) }
    if (TagWriter.canEdit(song)) {
        item("Edit tags", Icons.Outlined.Edit) { TagEditing.open(song) }
    }
}

/** Lets the equalizer bars stand still while paused. */
val LocalIsPlaying = compositionLocalOf { true }

/** Three bouncing bars that mark the current song; they freeze while paused. */
@Composable
fun EqBars(modifier: Modifier = Modifier, color: Color = GhostlyColors.Text) {
    val moving = LocalIsPlaying.current
    // Only ticks while playing, and is read in the draw phase, so paused bars cost no frames.
    val phase = remember { Animatable(0f) }
    LaunchedEffect(moving) {
        while (moving) {
            phase.snapTo(0f)
            phase.animateTo(1f, tween(900, easing = LinearEasing))
        }
    }
    Canvas(modifier) {
        val bar = size.width / 5
        listOf(0f, 0.33f, 0.66f).forEachIndexed { i, offset ->
            val wave = if (moving) abs(sin((phase.value + offset) * Math.PI)).toFloat() else 0.25f + 0.25f * i
            val h = size.height * (0.35f + 0.65f * wave)
            drawRoundRect(
                color,
                Offset(bar * (i * 2), size.height - h),
                Size(bar, h),
                CornerRadius(bar / 2, bar / 2),
            )
        }
    }
}

/** The strip the tab bar alone needs, above the gesture inset. */
private val FADE_HEIGHT = 180.dp

/** Taller once the mini player is stacked on top of the tab bar. */
private val FADE_HEIGHT_WITH_MINI_PLAYER = 254.dp

/** A two-stop gradient bands visibly across a strip this tall on an 8-bit display. */
private const val FADE_STOPS = 16

/** The page's own colour, fading in from the top to solid at the bottom, under the floating bars. */
@Composable
fun BottomFadeScrim(modifier: Modifier = Modifier, withMiniPlayer: Boolean, inset: Dp) {
    val height by animateDpAsState(
        inset + if (withMiniPlayer) FADE_HEIGHT_WITH_MINI_PLAYER else FADE_HEIGHT,
        tween(220),
        label = "bottomScrimHeight",
    )
    val pageColor = GhostlyColors.Background
    val brush = remember(pageColor) {
        // Cubic ease-in, so the eye can't find where the layer starts.
        Brush.verticalGradient(
            colorStops = Array(FADE_STOPS) { i ->
                val t = i / (FADE_STOPS - 1f)
                t to pageColor.copy(alpha = EaseInCubic.transform(t))
            },
        )
    }
    Box(modifier.fillMaxWidth().height(height).background(brush))
}

/**
 * A brief confirmation shown above the mini player. Each notice has its own id, so repeating an
 * action restarts its lifetime.
 */
object QueueNotice {
    data class Notice(val id: Int, val message: String)

    private val _current = MutableStateFlow<Notice?>(null)
    val current: StateFlow<Notice?> = _current
    private var nextId = 0

    fun show(message: String) {
        nextId += 1
        _current.value = Notice(nextId, message)
    }

    internal fun dismiss(id: Int) {
        if (_current.value?.id == id) _current.value = null
    }
}

/** Where [QueueNotice]s appear. */
@Composable
fun QueueNoticeHost(modifier: Modifier = Modifier) {
    val notice by QueueNotice.current.collectAsState()
    val reduceAnimation by Prefs.reduceAnimation.state.collectAsState()
    LaunchedEffect(notice?.id) {
        val shown = notice ?: return@LaunchedEffect
        delay(3_000)
        QueueNotice.dismiss(shown.id)
    }
    AnimatedContent(
        targetState = notice,
        transitionSpec = {
            if (reduceAnimation) {
                EnterTransition.None togetherWith ExitTransition.None
            } else {
                (fadeIn() + slideInVertically { it / 2 }) togetherWith
                    (fadeOut() + slideOutVertically { it / 2 })
            }
        },
        contentKey = { it?.id },
        label = "queueActionNotice",
        modifier = modifier.fillMaxWidth(),
    ) { current ->
        if (current != null) {
            Surface(
                color = Color(0xFF282828),
                contentColor = Color.White,
                shape = RoundedCornerShape(5.dp),
                shadowElevation = 4.dp,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 8.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite },
            ) {
                Text(
                    current.message,
                    fontSize = 16.sp,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
                )
            }
        }
    }
}

private val SwitchTrackWidth = 64.dp
private val SwitchTrackHeight = 28.dp
private val SwitchThumbWidth = 40.dp
private val SwitchThumbHeight = 24.dp
private val SwitchThumbPadding = 2.dp

/**
 * An iOS-style switch. Buzzes when [checked] flips rather than on tap, since the row around it
 * toggles too. A null [onCheckedChange] makes it read-only.
 */
@Composable
fun IosSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val dark = GhostlyColors.Background.luminance() < 0.5f
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val position by animateFloatAsState(
        if (checked) 1f else 0f,
        spring(dampingRatio = 0.78f, stiffness = 700f),
        label = "iosSwitchThumb",
    )
    val stretch by animateFloatAsState(
        if (pressed) 1.18f else 1f,
        spring(dampingRatio = 0.7f, stiffness = 900f),
        label = "iosSwitchStretch",
    )
    val track by animateColorAsState(
        when {
            checked && dark -> Color(0xFF30D158)
            checked -> Color(0xFF34C759)
            else -> Color(0xFF8E8E93).copy(alpha = if (dark) 0.36f else 0.22f)
        },
        label = "iosSwitchTrack",
    )
    val ltr = LocalLayoutDirection.current == LayoutDirection.Ltr
    val haptics = LocalHapticFeedback.current
    var settled by remember { mutableStateOf(false) }
    LaunchedEffect(checked) {
        if (settled) {
            haptics.performHapticFeedback(
                if (checked) {
                    HapticFeedbackType.ToggleOn
                } else {
                    HapticFeedbackType.ToggleOff
                },
            )
        }
        settled = true
    }
    Box(
        modifier
            .graphicsLayer { alpha = if (enabled) 1f else 0.45f }
            .then(
                if (onCheckedChange != null) {
                    Modifier.minimumInteractiveComponentSize().toggleable(
                        value = checked,
                        enabled = enabled,
                        interactionSource = interaction,
                        indication = null,
                        role = Role.Switch,
                        onValueChange = onCheckedChange,
                    )
                } else {
                    Modifier
                },
            )
            .size(SwitchTrackWidth, SwitchTrackHeight)
            .clip(CircleShape)
            .background(track),
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            Modifier
                .graphicsLayer {
                    val travel = (SwitchTrackWidth - SwitchThumbWidth - SwitchThumbPadding * 2).toPx()
                    val x = SwitchThumbPadding.toPx() + travel * position
                    translationX = if (ltr) x else -x
                    // Grows from the edge it is leaving, so the stretch reaches toward the other side.
                    transformOrigin = TransformOrigin(if (checked == ltr) 1f else 0f, 0.5f)
                    scaleX = stretch
                }
                .size(SwitchThumbWidth, SwitchThumbHeight)
                .shadow(2.dp, CircleShape)
                .background(Color.White, CircleShape),
        )
    }
}

/** The song list on screen, and its row that is playing, for [LocatePlayingButton]. */
object LocateTarget {
    class Target(val listState: LazyListState, val row: Int?)

    internal var current by mutableStateOf<Target?>(null)
}

/**
 * Registers this song list with [LocatePlayingButton] while it is on screen. The button is drawn
 * over the page, not in it, because glass can't sample itself.
 */
@Composable
fun LocateTargetFor(listState: LazyListState, playingRow: Int?) {
    val target = remember(listState, playingRow) { LocateTarget.Target(listState, playingRow) }
    DisposableEffect(target) {
        LocateTarget.current = target
        onDispose { if (LocateTarget.current === target) LocateTarget.current = null }
    }
}

/**
 * Scrolls the song list on screen to the playing song. Only shown while that song is in the list
 * but out of sight.
 */
@Composable
fun LocatePlayingButton(modifier: Modifier = Modifier) {
    val target = LocateTarget.current
    val listState = target?.listState
    val targetIndex = target?.row
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val reduceAnimation by Prefs.reduceAnimation.state.collectAsState()
    val offScreen by remember(listState, targetIndex) {
        derivedStateOf {
            val state = listState ?: return@derivedStateOf false
            val index = targetIndex ?: return@derivedStateOf false
            val info = state.layoutInfo
            val row = info.visibleItemsInfo.firstOrNull { it.index == index }
            // Out of sight until the whole row clears the bars below.
            row == null || row.offset < info.viewportStartOffset ||
                row.offset + row.size > info.viewportEndOffset - info.afterContentPadding
        }
    }
    val glass = LocalLiquidGlassEnabled.current
    AnimatedVisibility(
        visible = offScreen,
        modifier = modifier,
        enter = if (reduceAnimation) {
            EnterTransition.None
        } else {
            fadeIn() + scaleIn(initialScale = 0.6f)
        },
        exit = if (reduceAnimation) {
            ExitTransition.None
        } else {
            fadeOut() + scaleOut(targetScale = 0.6f)
        },
    ) {
        Box(
            Modifier.size(48.dp)
                .bounceClick(scaleDown = 0.88f) {
                    val state = listState ?: return@bounceClick
                    val index = targetIndex ?: return@bounceClick
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    scope.launch {
                        // Lands the row about a third of the way down, clear of the floating buttons.
                        val lead = -state.layoutInfo.viewportSize.height / 3
                        if (reduceAnimation) state.scrollToItem(index, lead) else state.animateScrollToItem(index, lead)
                    }
                }
                .clip(CircleShape)
                .then(
                    if (glass) {
                        Modifier.liquidGlass(CircleShape)
                    } else {
                        Modifier.frosted(
                            CircleShape,
                            GhostlyColors.Surface,
                        )
                    },
                )
                .border(1.dp, GhostlyColors.Card, CircleShape)
                .semantics { contentDescription = "Show the playing song" },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Rounded.MyLocation,
                null,
                tint = if (glass) glassContentColor() else GhostlyColors.Text,
                modifier = Modifier.size(24.dp),
            )
        }
    }
}

/** How far a sideways swipe on the mini player has to go to change the song. */
private val TRACK_SWIPE_THRESHOLD = 72.dp

/**
 * Swipe left for the next song, right for the previous one. The direction is decided once, at the
 * touch slop, so upward drags still open the player. The song changes when the finger lifts, so one
 * swipe never skips twice.
 */
@Composable
private fun Modifier.miniTrackSwipe(onNext: () -> Unit, onPrevious: () -> Unit): Modifier {
    val currentNext by rememberUpdatedState(onNext)
    val currentPrevious by rememberUpdatedState(onPrevious)
    val haptics = LocalHapticFeedback.current
    return pointerInput(Unit) {
        val threshold = TRACK_SWIPE_THRESHOLD.toPx()
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val pointer = down.id
            var sideways: PointerInputChange? = null
            while (sideways == null) {
                val change = awaitPointerEvent().changes.firstOrNull { it.id == pointer } ?: return@awaitEachGesture
                if (!change.pressed || change.isConsumed) return@awaitEachGesture
                val moved = change.position - down.position
                if (moved.getDistance() < viewConfiguration.touchSlop) continue
                if (abs(moved.x) < abs(moved.y)) return@awaitEachGesture
                change.consume()
                sideways = change
            }
            var dragged = sideways.position.x - down.position.x
            val finished = drag(pointer) { change ->
                dragged += change.position.x - change.previousPosition.x
                change.consume()
            }
            if (!finished) return@awaitEachGesture
            when {
                dragged <= -threshold -> {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    currentNext()
                }

                dragged >= threshold -> {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    currentPrevious()
                }
            }
        }
    }
}

/**
 * The round buttons a page asks for in the top bar. Drawn over the page by the app, so they share
 * the top bar's glass.
 */
object PageActions {
    class Action(val icon: ImageVector, val description: String, val onClick: () -> Unit)

    internal var current by mutableStateOf<List<Action>>(emptyList())
}

/** Puts [actions] in the top bar while this page is on screen. */
@Composable
fun PageActionsFor(actions: List<PageActions.Action>) {
    DisposableEffect(actions) {
        PageActions.current = actions
        onDispose { if (PageActions.current === actions) PageActions.current = emptyList() }
    }
}

/**
 * Narrows the list under a page's header. The cross clears the text, or closes the field when it is
 * already empty.
 */
@Composable
fun ListSearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    Row(
        modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 10.dp).height(46.dp)
            .clip(CircleShape).background(GhostlyColors.Card.copy(alpha = 0.6f))
            .border(0.5.dp, Color.White.copy(alpha = 0.10f), CircleShape).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(BitChordIcons.Search, null, tint = GhostlyColors.TextSecondary, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(10.dp))
        Box(Modifier.weight(1f)) {
            if (query.isEmpty()) {
                Text(
                    "Search this list",
                    color = GhostlyColors.TextSecondary,
                    fontSize = 17.sp,
                    maxLines = 1,
                )
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = TextStyle(color = GhostlyColors.Text, fontSize = 17.sp, fontFamily = Inter),
                cursorBrush = SolidColor(GhostlyColors.Accent),
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
            )
        }
        Box(
            Modifier.size(30.dp).clip(CircleShape).clickable { if (query.isEmpty()) onClose() else onQueryChange("") },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Rounded.Close,
                if (query.isEmpty()) "Close search" else "Clear search",
                tint = GhostlyColors.TextSecondary,
                modifier = Modifier.size(17.dp),
            )
        }
    }
}

enum class SongSort(val label: String) {
    DEFAULT("Default"),
    TITLE_ASC("Title (A to Z)"),
    TITLE_DESC("Title (Z to A)"),
    DATE_ADDED_ASC("Date added"),
    DATE_ADDED_DESC("Date added"),
}

fun List<Song>.sortedForDetail(sort: SongSort): List<Song> = when (sort) {
    SongSort.DEFAULT -> this

    SongSort.TITLE_ASC -> sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.title })

    SongSort.TITLE_DESC -> sortedWith(compareByDescending(String.CASE_INSENSITIVE_ORDER) { it.title })

    SongSort.DATE_ADDED_ASC -> withIndex().sortedWith(
        compareBy<IndexedValue<Song>> { it.value.dateAdded }.thenBy { it.index },
    ).map { it.value }

    SongSort.DATE_ADDED_DESC -> withIndex().sortedWith(
        compareByDescending<IndexedValue<Song>> { it.value.dateAdded }.thenBy { it.index },
    ).map { it.value }
}

/** The sort menu. "Date added" is one row whose arrow flips direction on a second tap. */
@Composable
fun SongSortMenu(expanded: Boolean, selected: SongSort, onSelect: (SongSort) -> Unit, onDismiss: () -> Unit) {
    DropdownMenu(expanded, onDismiss, containerColor = GhostlyColors.Card, shape = RoundedCornerShape(14.dp)) {
        val dateActive = selected == SongSort.DATE_ADDED_ASC || selected == SongSort.DATE_ADDED_DESC
        val arrowRotation by animateFloatAsState(
            if (selected == SongSort.DATE_ADDED_ASC) 180f else 0f,
            tween(200),
            label = "dateAddedArrow",
        )
        DropdownMenuItem(
            text = { Text("Date added", color = GhostlyColors.Text) },
            trailingIcon = if (dateActive) {
                {
                    Icon(
                        Icons.Rounded.ArrowUpward,
                        null,
                        tint = GhostlyColors.Accent,
                        modifier = Modifier.rotate(arrowRotation),
                    )
                }
            } else {
                null
            },
            onClick = {
                onSelect(
                    if (selected == SongSort.DATE_ADDED_DESC) SongSort.DATE_ADDED_ASC else SongSort.DATE_ADDED_DESC,
                )
            },
        )
        SongSort.entries.filter { it != SongSort.DATE_ADDED_ASC && it != SongSort.DATE_ADDED_DESC }.forEach { option ->
            DropdownMenuItem(
                text = { Text(option.label, color = GhostlyColors.Text) },
                trailingIcon = if (option == selected) {
                    { Icon(Icons.Rounded.Check, null, tint = GhostlyColors.Accent) }
                } else {
                    null
                },
                onClick = {
                    onSelect(option)
                    onDismiss()
                },
            )
        }
    }
}
