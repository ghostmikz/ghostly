package com.ghostmikz.ghostly.ui.lyrics

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.ghostmikz.ghostly.lyrics.LyricLine

/**
 * [LyricsPanel] for a screen in another module — the Android TV app's — that
 * only holds a [PlaybackPosition]: builds the lyric playhead from it, so the
 * internal playhead type never has to leave this module.
 */
@Composable
fun SyncedLyricsPanel(
    lines: List<LyricLine>,
    trackKey: String,
    position: PlaybackPosition,
    looking: Boolean,
    isPlaying: Boolean,
    onSeekToLine: (Long) -> Unit,
    /** See [LyricsPanel]'s own: the sung line held mid-panel, not at its top. */
    centerFocus: Boolean = false,
    /** Lines chosen for a share card (ReChord's pick mode); null turns picking off. */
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
