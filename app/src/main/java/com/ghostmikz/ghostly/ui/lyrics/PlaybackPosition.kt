package com.ghostmikz.ghostly.ui.lyrics

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * The playhead, deliberately kept out of [PlayerState]: it moves twice a second, and in the same
 * object every tick would invalidate the whole UI. Don't read [positionMs] high in the tree and
 * pass the value down, which does the same.
 */
@Stable
class PlaybackPosition {
    /** Written through [report]. */
    var positionMs by mutableLongStateOf(0L)
        private set

    /**
     * On the [System.nanoTime] clock. The lyrics need to know when a reading was true, and a busy main
     * thread delays when it is seen.
     */
    var sampledAtNanos by mutableLongStateOf(0L)
        private set

    /** Bumped every time the playhead jumps on purpose, so the lyrics can tell a jump from a late reading. */
    var seeks by mutableIntStateOf(0)

    /** False while playback is meant to be running but is still waiting on its audio. */
    var advancing by mutableStateOf(true)

    /** Pass [sampledAtNanos] when the reading was taken earlier or on another thread. */
    fun report(positionMs: Long, sampledAtNanos: Long = System.nanoTime()) {
        this.positionMs = positionMs
        this.sampledAtNanos = sampledAtNanos
    }
}
