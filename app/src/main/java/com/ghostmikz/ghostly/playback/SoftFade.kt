package com.ghostmikz.ghostly.playback

import android.os.SystemClock
import androidx.media3.common.Player
import com.ghostmikz.ghostly.data.Prefs
import com.ghostmikz.ghostly.playback.bitperfect.BitPerfectOutput
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * A short volume fade on play, pause and skip. Stands aside while a crossfade or the sleep timer
 * owns the volume, and on bit-perfect output, where the volume isn't Ghostly's to change.
 */
class SoftFade(private val scope: CoroutineScope, private val crossfadeBusy: () -> Boolean) {
    private var job: Job? = null
    private var target: Player? = null

    /** Pause or skip, once the running fade reaches silence. */
    private var atSilence: (() -> Unit)? = null
    private var pausing = false

    private fun fadeMs(): Long =
        if (BitPerfectOutput.ready.value || crossfadeBusy()) 0L else Prefs.fadeMs.value.toLong()

    fun pause(player: Player, pause: () -> Unit) {
        val ms = fadeMs()
        if (ms == 0L || !player.isPlaying) return now(player, pause)
        fadeOut(player, ms, pause, thenRise = false, isPause = true)
    }

    fun play(player: Player, play: () -> Unit) {
        val ms = fadeMs()
        if (ms == 0L) return now(player, play)
        if (atSilence != null && pausing && target === player) {
            // Play pressed while a pause was fading calls the pause off.
            atSilence = null
            stop()
            rise(player, player.volume, ms)
            return
        }
        if (player.playWhenReady) return now(player, play)
        stop()
        player.volume = 0f
        play()
        rise(player, 0f, ms)
    }

    fun skip(player: Player, skip: () -> Unit) {
        val ms = fadeMs()
        if (ms == 0L || !player.isPlaying) return now(player, skip)
        fadeOut(player, ms / 2, skip, thenRise = true, isPause = false)
    }

    /** Runs [action] at once, first finishing whatever a running fade was going to do. */
    private fun now(player: Player, action: () -> Unit) {
        val pending = atSilence
        atSilence = null
        stop()
        target?.takeIf { !crossfadeBusy() }?.volume = 1f
        target = null
        pending?.invoke()
        player.volume.takeIf { it < 1f && !crossfadeBusy() }?.let { player.volume = 1f }
        action()
    }

    private fun fadeOut(player: Player, ms: Long, action: () -> Unit, thenRise: Boolean, isPause: Boolean) {
        val pending = atSilence
        atSilence = null
        stop()
        pending?.invoke()
        target = player
        atSilence = action
        pausing = isPause
        val from = player.volume
        job = scope.launch {
            val reachedSilence = ramp(player, from, 0f, ms)
            // Even when a crossfade took over partway, the pause or skip still happens.
            val run = atSilence ?: return@launch
            atSilence = null
            run()
            if (!reachedSilence) return@launch
            if (thenRise && player.playWhenReady) {
                rise(player, 0f, ms)
            } else {
                player.volume = 1f
                target = null
            }
        }
    }

    private fun rise(player: Player, from: Float, ms: Long) {
        target = player
        job = scope.launch {
            if (ramp(player, from, 1f, ms)) target = null
        }
    }

    /** False when a crossfade took over partway: the volume goes back to full, as the crossfade expects. */
    private suspend fun ramp(player: Player, from: Float, to: Float, ms: Long): Boolean {
        val start = SystemClock.uptimeMillis()
        val span = (ms * abs(to - from)).toLong().coerceAtLeast(1L)
        while (scope.isActive) {
            if (crossfadeBusy()) {
                player.volume = 1f
                target = null
                return false
            }
            val t = ((SystemClock.uptimeMillis() - start).toFloat() / span).coerceIn(0f, 1f)
            player.volume = from + (to - from) * t
            if (t >= 1f) return true
            delay(STEP_MS)
        }
        return false
    }

    private fun stop() {
        job?.cancel()
        job = null
    }

    /** Call when the service is closing or the player is being replaced. */
    fun release() {
        val pending = atSilence
        atSilence = null
        stop()
        pending?.invoke()
        target?.volume = 1f
        target = null
    }

    private companion object {
        const val STEP_MS = 16L
    }
}
