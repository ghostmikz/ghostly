package com.ghostmikz.ghostly.widget

// Ported from BitChord's MediaWidgetActions (https://github.com/kushagrasinghx/BitChord, GPLv3).

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionToken
import com.ghostmikz.ghostly.playback.ACTION_TOGGLE_FAVORITE
import com.ghostmikz.ghostly.playback.ACTION_TOGGLE_SHUFFLE
import com.ghostmikz.ghostly.playback.PlaybackService
import java.util.concurrent.atomic.AtomicBoolean

/**
 * The widget's transport buttons. Playback is reached by binding the session, because starting a
 * service from the background is refused on newer Android versions. Binding also creates
 * [PlaybackService] when needed, which restores its saved queue.
 */
class MediaWidgetActions : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action?.takeIf { it in ACTIONS } ?: return
        val app = context.applicationContext

        // Held open across the connect, or the process may be gone before the controller arrives.
        val pending = goAsync()
        val handler = Handler(Looper.getMainLooper())
        val token = SessionToken(app, ComponentName(app, PlaybackService::class.java))
        val future = MediaController.Builder(app, token).buildAsync()

        val done = AtomicBoolean(false)

        fun release() {
            if (!done.compareAndSet(false, true)) return
            MediaController.releaseFuture(future)
            runCatching { pending.finish() }
        }

        future.addListener(
            {
                // Not released right away: dropping the last binding before the service goes foreground would shut
                // it down again.
                val controller = runCatching { future.get() }.getOrNull()
                when {
                    controller == null -> handler.postDelayed(::release, SETTLE_MS)

                    controller.mediaItemCount > 0 -> {
                        runCatching { controller.execute(action) }
                        handler.postDelayed(::release, SETTLE_MS)
                    }

                    // A service just started is still restoring the queue, so wait for it; GIVE_UP_MS bounds the wait.
                    else -> controller.addListener(object : Player.Listener {
                        override fun onTimelineChanged(timeline: Timeline, reason: Int) {
                            if (controller.mediaItemCount == 0) return
                            controller.removeListener(this)
                            runCatching { controller.execute(action) }
                            handler.postDelayed(::release, SETTLE_MS)
                        }
                    })
                }
            },
            ContextCompat.getMainExecutor(app),
        )
        // A PendingResult that is never finished would be reported as not responding.
        handler.postDelayed(::release, GIVE_UP_MS)
    }

    private fun MediaController.execute(action: String) {
        // There is no queue to control.
        if (mediaItemCount == 0) return
        when (action) {
            ACTION_TOGGLE -> if (playWhenReady) {
                pause()
            } else {
                // At the end of the queue, play() alone would do nothing.
                if (playbackState == Player.STATE_ENDED) seekTo(0L)
                prepareIfIdle()
                play()
            }

            // Skipping while paused stays paused. Preparing loads the new track, so the widget can follow.
            ACTION_NEXT -> {
                seekToNextMediaItem()
                prepareIfIdle()
            }

            ACTION_PREVIOUS -> {
                seekToPreviousMediaItem()
                prepareIfIdle()
            }

            // The service does the work, then republishes the widget state.
            ACTION_LIKE -> sendCustomCommand(
                SessionCommand(ACTION_TOGGLE_FAVORITE, Bundle.EMPTY),
                Bundle.EMPTY,
            )

            ACTION_SHUFFLE -> sendCustomCommand(
                SessionCommand(ACTION_TOGGLE_SHUFFLE, Bundle.EMPTY),
                Bundle.EMPTY,
            )
        }
    }

    /** An idle player ignores transport commands until it is prepared. */
    private fun MediaController.prepareIfIdle() {
        if (playbackState == Player.STATE_IDLE) prepare()
    }

    companion object {

        const val ACTION_TOGGLE = "com.ghostmikz.ghostly.widget.TOGGLE"
        const val ACTION_NEXT = "com.ghostmikz.ghostly.widget.NEXT"
        const val ACTION_PREVIOUS = "com.ghostmikz.ghostly.widget.PREVIOUS"
        const val ACTION_LIKE = "com.ghostmikz.ghostly.widget.LIKE"
        const val ACTION_SHUFFLE = "com.ghostmikz.ghostly.widget.SHUFFLE"

        fun pendingIntent(context: Context, action: String): PendingIntent = PendingIntent.getBroadcast(
            context,
            // Distinct per action, since PendingIntents that differ only in extras are the same one.
            REQUEST_BASE + ACTIONS.indexOf(action),
            Intent(context, MediaWidgetActions::class.java).setAction(action),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        private val ACTIONS =
            listOf(ACTION_TOGGLE, ACTION_NEXT, ACTION_PREVIOUS, ACTION_LIKE, ACTION_SHUFFLE)

        private const val REQUEST_BASE = 100

        /** How long the binding is kept after the command. */
        private const val SETTLE_MS = 2_000L

        /** For a session that never connects. Inside the time a broadcast may stay open. */
        private const val GIVE_UP_MS = 7_000L
    }
}
