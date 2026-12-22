// Ported from BitChord's LandscapePlayer (https://github.com/kushagrasinghx/BitChord, GPLv3).
package com.ghostmikz.ghostly.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** Past this width the extra room is only empty backdrop between the cover and the controls. */
private val LANDSCAPE_PLAYER_MAX_WIDTH = 1100.dp

/** Below this height the right column tightens, so a phone on its side fits all of the controls. */
private val LANDSCAPE_COMPACT_HEIGHT = 440.dp

/** Side margin of the columns. */
private val PLAYER_GUTTER = 28.dp
private val LANDSCAPE_GUTTER_COMPACT = 20.dp

/** A crossfade is the whole transition: the left column never moves. */
private const val LANDSCAPE_PANE_FADE_IN_MS = 220
private const val LANDSCAPE_PANE_FADE_IN_DELAY_MS = 90
private const val LANDSCAPE_PANE_FADE_OUT_MS = 140

private val LANDSCAPE_HANDLE_STRIP = 24.dp

/**
 * The player in a landscape window: the cover and its action row on the left, the controls or the
 * queue on the right. Only the arrangement; NowPlayingScreen builds every slot from the state the
 * portrait player reads, so rotating mid-song carries everything across.
 */
@Composable
internal fun LandscapePlayerLayout(
    showQueue: Boolean,
    onClose: () -> Unit,
    /** Fades the chrome with the sheet while the cover flies to the mini player. */
    fadeRest: Modifier,
    cover: @Composable (Modifier) -> Unit,
    actions: @Composable () -> Unit,
    mainPane: @Composable (compact: Boolean) -> Unit,
    queuePane: @Composable () -> Unit,
) {
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing),
        contentAlignment = Alignment.TopCenter,
    ) {
        val compact = maxHeight < LANDSCAPE_COMPACT_HEIGHT
        val gutter = if (compact) LANDSCAPE_GUTTER_COMPACT else PLAYER_GUTTER

        Row(
            modifier = Modifier
                .widthIn(max = LANDSCAPE_PLAYER_MAX_WIDTH)
                .fillMaxSize()
                .padding(top = LANDSCAPE_HANDLE_STRIP, bottom = if (compact) 8.dp else 20.dp),
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .padding(horizontal = gutter),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                // The cover is square and takes whichever axis runs out first. Measured, so the row under it is
                // never pushed off the bottom.
                BoxWithConstraints(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    cover(Modifier.size(minOf(maxWidth, maxHeight)))
                }
                Spacer(Modifier.height(if (compact) 4.dp else 12.dp))
                Box(fadeRest) { actions() }
            }

            AnimatedContent(
                targetState = showQueue,
                transitionSpec = {
                    fadeIn(tween(LANDSCAPE_PANE_FADE_IN_MS, delayMillis = LANDSCAPE_PANE_FADE_IN_DELAY_MS)) togetherWith
                        fadeOut(tween(LANDSCAPE_PANE_FADE_OUT_MS))
                },
                contentAlignment = Alignment.Center,
                modifier = fadeRest.weight(1f).fillMaxHeight(),
                label = "landscapePane",
            ) { queue ->
                if (queue) {
                    Box(Modifier.fillMaxSize().padding(horizontal = gutter)) { queuePane() }
                } else {
                    Box(Modifier.fillMaxSize().padding(horizontal = gutter), contentAlignment = Alignment.Center) {
                        mainPane(compact)
                    }
                }
            }
        }

        // The sheet closes from a downward drag anywhere; a tap on the handle closes it too.
        Box(
            fadeRest
                .align(Alignment.TopCenter)
                .offset(y = 8.dp)
                .width(38.dp)
                .height(5.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(Color.White.copy(alpha = 0.70f))
                .clickable(remember { MutableInteractionSource() }, null, onClick = onClose),
        )
    }
}
