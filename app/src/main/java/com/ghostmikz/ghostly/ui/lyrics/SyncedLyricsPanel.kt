package com.ghostmikz.ghostly.ui.lyrics

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.ghostmikz.ghostly.lyrics.LyricLine

/** [LyricsPanel] for a caller that only holds a [PlaybackPosition]. */
@Composable
fun SyncedLyricsPanel(
    lines: List<LyricLine>,
    trackKey: String,
    position: PlaybackPosition,
    looking: Boolean,
    isPlaying: Boolean,
    onSeekToLine: (Long) -> Unit,
    /** See [LyricsPanel]. */
    centerFocus: Boolean = false,
    /** Lines chosen for a share card; null turns picking off. */
    picker: LyricsPicker? = null,
    modifier: Modifier = Modifier,
) {
    LyricsPanel(
        lines = lines,
        trackKey = trackKey,
        playhead = rememberLyricPlayhead(position),
        looking = looking,
        isPlaying = isPlaying,
        onSeekToLine = onSeekToLine,
        controlsOpen = true,
        onRevealControls = {},
        onHideControls = {},
        centerFocus = centerFocus,
        canPick = picker != null,
        picking = picker?.picking == true,
        picked = picker?.picks.orEmpty(),
        onPickLine = { picker?.pick(it) },
        onTogglePick = { picker?.toggle(it) },
        modifier = modifier,
    )
}
