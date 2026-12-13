package com.ghostmikz.ghostly.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ghostmikz.ghostly.data.indexLetter
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** Where each letter's run starts in a list: the first item filed under it. */
data class LetterSection(val letter: String, val index: Int)

/** The letters of [names] in list order, each at its first item. */
fun letterSections(names: List<String>): List<LetterSection> {
    val seen = HashSet<String>()
    val out = ArrayList<LetterSection>()
    names.forEachIndexed { i, name ->
        val letter = indexLetter(name)
        if (seen.add(letter)) out += LetterSection(letter, i)
    }
    return out
}

/**
 * The A–Z strip down the right edge of a long list: touch or drag it to jump to a
 * letter. Only shown with enough items to need it, while the list is scrolling
 * past its header ([scrolling]) and a moment after, or while a finger is on it,
 * so it doesn't sit over the rows' own buttons.
 */
@Composable
fun BoxScope.FastScrollLetters(
    sections: List<LetterSection>,
    itemCount: Int,
    scrolling: Boolean,
    bottomPad: Dp,
    jumpTo: suspend (Int) -> Unit,
) {
    if (sections.size < 2 || itemCount < MIN_ITEMS) return
    val scope = rememberCoroutineScope()
    val tick = rememberTick()
    var heightPx by remember { androidx.compose.runtime.mutableIntStateOf(1) }
    var active by remember { mutableStateOf<Int?>(null) }
    var fingerY by remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    var lingering by remember { mutableStateOf(false) }
    LaunchedEffect(scrolling, active) {
        if (scrolling || active != null) lingering = true
        else {
            delay(LINGER_MS)
            lingering = false
        }
    }

    fun pick(y: Float) {
        fingerY = y.coerceIn(0f, heightPx.toFloat())
        val i = (fingerY / heightPx * sections.size).toInt().coerceIn(0, sections.lastIndex)
        if (i != active) {
            active = i
            tick()
            scope.launch { jumpTo(sections[i].index) }
        }
    }

    Box(
        Modifier.align(Alignment.CenterEnd).statusBarsPadding()
            .padding(top = 76.dp, bottom = bottomPad + 56.dp, end = 2.dp)
            .fillMaxHeight(),
        // Both at the right edge, so the big letter's width never pushes the strip.
        contentAlignment = Alignment.TopEnd,
    ) {
        AnimatedVisibility(scrolling || lingering || active != null, enter = fadeIn(), exit = fadeOut()) {
            // Every other letter becomes a dot when they would be squeezed too close.
            val density = LocalDensity.current
            val roomy = with(density) { heightPx.toDp() } / sections.size >= 14.dp
            Column(
                Modifier.width(STRIP_WIDTH).fillMaxHeight()
                    .onSizeChanged { heightPx = it.height.coerceAtLeast(1) }
                    .semantics { contentDescription = "Jump to letter" }
                    .pointerInput(sections) {
                        awaitEachGesture {
                            val down = awaitFirstDown()
                            down.consume()
                            pick(down.position.y)
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) break
                                change.consume()
                                pick(change.position.y)
                            }
                            active = null
                        }
                    },
                verticalArrangement = Arrangement.SpaceEvenly,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                sections.forEachIndexed { i, s ->
                    Text(
                        if (roomy || i % 2 == 0) s.letter else "•",
                        color = if (i == active) GhostlyColors.Accent else GhostlyColors.TextSecondary,
                        fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
                    )
                }
            }
        }
        // The letter under the finger, big, beside the strip.
        active?.let { i ->
            val size = 64.dp
            val half = with(LocalDensity.current) { (size / 2).roundToPx() }
            val clear = with(LocalDensity.current) { (STRIP_WIDTH + 16.dp).roundToPx() }
            Box(
                Modifier.offset { IntOffset(-clear, (fingerY - half).roundToInt()) }
                    .size(size).clip(RoundedCornerShape(16.dp)).background(GhostlyColors.Card),
                Alignment.Center,
            ) {
                Text(sections[i].letter, color = GhostlyColors.Text, fontSize = 32.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

private const val MIN_ITEMS = 30
private val STRIP_WIDTH = 22.dp
private const val LINGER_MS = 1_500L
