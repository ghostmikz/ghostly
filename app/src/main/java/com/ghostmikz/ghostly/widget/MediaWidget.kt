package com.ghostmikz.ghostly.widget

// Ported from BitChord's MediaWidget (https://github.com/kushagrasinghx/BitChord, GPLv3).

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.os.Bundle
import android.os.SystemClock
import android.view.View
import android.widget.RemoteViews
import com.ghostmikz.ghostly.MainActivity
import com.ghostmikz.ghostly.R
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The home-screen widget: the playing song's cover with a transport across its foot.
 * [MediaWidgetSquare] and [MediaWidgetWide] are the same widget at two starting sizes; the layout
 * follows the measured width ([WIDE_LAYOUT_MIN_DP]). Everything but the transport is one bitmap,
 * drawn by [MediaWidgetArt].
 */
abstract class MediaWidget : AppWidgetProvider() {

    /** The width to assume when the launcher hasn't said. */
    protected abstract val fallbackWidthDp: Int

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        renderAsync(context, ids)
    }

    /** Fires on every resize; the bitmap is size-specific. */
    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, newOptions: Bundle?) {
        renderAsync(context, intArrayOf(id))
    }

    override fun onDeleted(context: Context, ids: IntArray) {
        for (id in ids) lastArt.remove(id)
    }

    /** The caches are shared with the other sizes, so they are only dropped once no widget is left. */
    override fun onDisabled(context: Context) {
        val manager = runCatching { AppWidgetManager.getInstance(context) }.getOrNull() ?: return
        val left = listOf(MediaWidgetSquare::class.java, MediaWidgetWide::class.java, MediaWidgetPill::class.java)
            .sumOf { runCatching { manager.getAppWidgetIds(ComponentName(context, it)).size }.getOrDefault(0) }
        if (left > 0) return
        MediaWidgetArt.clear()
        lastArt.clear()
    }

    /**
     * Renders off the broadcast thread. [goAsync] keeps the process alive meanwhile; past the deadline
     * the widget keeps what it last drew.
     */
    private fun renderAsync(context: Context, ids: IntArray) {
        val pending = goAsync()
        val app = context.applicationContext
        val fallback = fallbackWidthDp
        scope.launch {
            try {
                render(app, ids, fallback, SystemClock.elapsedRealtime() + BROADCAST_BUDGET_MS)
            } finally {
                runCatching { pending.finish() }
            }
        }
    }

    companion object {

        /**
         * The width from which the title goes beside the transport rather than above it. Midway between a
         * three-cell span (180dp) and a four-cell one (250dp), since launchers' cells vary.
         */
        const val WIDE_LAYOUT_MIN_DP = 215

        /**
         * Redraws every placed widget. Called on every play, pause and track change from ExoPlayer's
         * thread, so it only hands off.
         */
        fun refresh(context: Context) {
            val app = context.applicationContext
            MediaWidgetPill.refresh(app)
            scope.launch {
                val manager = runCatching { AppWidgetManager.getInstance(app) }.getOrNull() ?: return@launch
                for ((provider, fallbackWidthDp) in PROVIDERS) {
                    val ids = runCatching {
                        manager.getAppWidgetIds(ComponentName(app, provider))
                    }.getOrNull()
                    if (ids == null || ids.isEmpty()) continue
                    // No deadline: no broadcast is being held open here.
                    render(app, ids, fallbackWidthDp, deadline = null)
                }
            }
        }

        /**
         * Redraws [ids], each within its own [RENDER_TIMEOUT_MS], so one slow cover can't use up the
         * others' time. [deadline] caps the total for the [goAsync] path.
         */
        private suspend fun render(context: Context, ids: IntArray, fallbackWidthDp: Int, deadline: Long?) {
            val manager = runCatching { AppWidgetManager.getInstance(context) }.getOrNull() ?: return
            val snapshot = MediaWidgetSnapshot.load(context)
            // Keyed on the artwork, so moving through an album redraws nothing.
            val key = snapshot.artworkUrl ?: KEY_NO_ARTWORK
            for (id in ids) {
                val budget = when (deadline) {
                    null -> RENDER_TIMEOUT_MS
                    else -> minOf(RENDER_TIMEOUT_MS, deadline - SystemClock.elapsedRealtime())
                }
                // Out of time: the widgets left keep what they are showing.
                if (budget <= 0L) return
                withTimeoutOrNull(budget) { render(context, manager, id, snapshot, key, fallbackWidthDp) }
            }
        }

        private suspend fun render(
            context: Context,
            manager: AppWidgetManager,
            id: Int,
            snapshot: MediaWidgetSnapshot,
            key: String,
            fallbackWidthDp: Int,
        ) {
            val size = measure(context, manager, id, fallbackWidthDp)
            val cached = MediaWidgetArt.peek(key, size.widthPx, size.heightPx, size.bandPx)
            if (cached == null) {
                // Pushes the transport now, so a tap is answered at once; the artwork follows. Sent with the last
                // cover, because a RemoteViews replaces the whole tree and would otherwise clear it.
                manager.push(id, views(context, snapshot, size, lastArt[id]))
            }
            val art = cached ?: MediaWidgetArt.render(
                context = context,
                artworkUrl = snapshot.artworkUrl,
                widthPx = size.widthPx,
                heightPx = size.heightPx,
                bandPx = size.bandPx,
                key = key,
                cornerRadiusPx = size.cornerRadiusPx,
            )
            lastArt[id] = art
            // Renders overlap, so an older one must not land last and show the old state.
            if (MediaWidgetSnapshot.load(context) != snapshot) return
            manager.push(id, views(context, snapshot, size, art))
        }

        private fun views(
            context: Context,
            snapshot: MediaWidgetSnapshot,
            size: WidgetSize,
            art: Bitmap?,
        ): RemoteViews {
            val layout =
                if (size.wide) R.layout.widget_media_wide else R.layout.widget_media_compact
            val views = RemoteViews(context.packageName, layout)
            art?.let { views.setImageViewBitmap(R.id.widget_art, it) }

            // Only the wide layout has room for the artist.
            views.setTextViewText(
                R.id.widget_title,
                if (snapshot.hasTrack) {
                    snapshot.title
                } else {
                    context.getString(R.string.widget_nothing_played)
                },
            )
            if (size.wide) {
                views.setTextViewText(R.id.widget_artist, snapshot.artist)
                views.setViewVisibility(
                    R.id.widget_artist,
                    if (snapshot.artist.isBlank()) View.GONE else View.VISIBLE,
                )
            }

            views.setImageViewResource(
                R.id.widget_toggle,
                if (snapshot.isPlaying) R.drawable.ic_widget_pause else R.drawable.ic_widget_play,
            )
            views.setContentDescription(
                R.id.widget_toggle,
                context.getString(
                    if (snapshot.isPlaying) R.string.widget_pause else R.string.widget_play,
                ),
            )

            // On the root, so it catches every touch that isn't on a button.
            val open = openPlayer(context, snapshot.hasTrack)
            views.setOnClickPendingIntent(R.id.widget_root, open)

            if (snapshot.hasTrack) {
                views.setImageAlpha(R.id.widget_toggle, ALPHA_ENABLED)
                // Dimmed at the ends of the queue, as in the media notification.
                views.setImageAlpha(
                    R.id.widget_previous,
                    if (snapshot.hasPrevious) ALPHA_ENABLED else ALPHA_DISABLED,
                )
                views.setImageAlpha(
                    R.id.widget_next,
                    if (snapshot.hasNext) ALPHA_ENABLED else ALPHA_DISABLED,
                )
                views.setOnClickPendingIntent(
                    R.id.widget_toggle,
                    MediaWidgetActions.pendingIntent(context, MediaWidgetActions.ACTION_TOGGLE),
                )
                views.setOnClickPendingIntent(
                    R.id.widget_previous,
                    MediaWidgetActions.pendingIntent(context, MediaWidgetActions.ACTION_PREVIOUS),
                )
                views.setOnClickPendingIntent(
                    R.id.widget_next,
                    MediaWidgetActions.pendingIntent(context, MediaWidgetActions.ACTION_NEXT),
                )
            } else {
                // Nothing has ever played, so every button opens the app.
                for (button in TRANSPORT) {
                    views.setImageAlpha(button, ALPHA_DISABLED)
                    views.setOnClickPendingIntent(button, open)
                }
            }
            return views
        }

        /** `RemoteViews` has no helper for this, but `ImageView` marks it remotable. */
        private fun RemoteViews.setImageAlpha(viewId: Int, alpha: Int) = setInt(viewId, "setImageAlpha", alpha)

        /**
         * Opens the app on the full player. Deliberately has no action or launcher category: Android could
         * treat it as a launcher tap and skip `onNewIntent`.
         */
        private fun openPlayer(context: Context, hasTrack: Boolean): PendingIntent {
            val intent = Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .putExtra(MainActivity.EXTRA_OPEN_PLAYER, hasTrack)
            return PendingIntent.getActivity(
                context,
                REQUEST_OPEN_PLAYER,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }

        /** A host that is gone or rejects the bitmap must not crash the process. */
        private fun AppWidgetManager.push(id: Int, views: RemoteViews) {
            runCatching { updateAppWidget(id, views) }
        }

        private class WidgetSize(
            val wide: Boolean,
            val widthPx: Int,
            val heightPx: Int,
            val bandPx: Int,
            val cornerRadiusPx: Float,
        )

        /**
         * The size to draw at, in bitmap pixels. The options give a range: portrait uses min-width and
         * max-height, landscape the reverse. The wrong one would be stretched, which misaligns the blur and
         * the band.
         */
        private fun measure(context: Context, manager: AppWidgetManager, id: Int, fallbackWidthDp: Int): WidgetSize {
            val options = runCatching { manager.getAppWidgetOptions(id) }.getOrNull()
            val landscape =
                context.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
            val widthDp = options?.getInt(
                if (landscape) {
                    AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH
                } else {
                    AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH
                },
            )?.takeIf { it > 0 } ?: fallbackWidthDp
            val heightDp = options?.getInt(
                if (landscape) {
                    AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT
                } else {
                    AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT
                },
            )?.takeIf { it > 0 } ?: FALLBACK_HEIGHT_DP

            val wide = widthDp >= WIDE_LAYOUT_MIN_DP
            val resources = context.resources
            val density = resources.displayMetrics.density
            val rawWidth = widthDp * density
            val rawHeight = heightDp * density
            // Every update parcels this bitmap to the launcher, so a tablet-sized one is capped.
            val longest = maxOf(rawWidth, rawHeight)
            val scale = if (longest > MAX_BITMAP_PX) MAX_BITMAP_PX / longest else 1f
            val band = resources.getDimensionPixelSize(
                if (wide) R.dimen.widget_band_wide else R.dimen.widget_band_compact,
            )
            return WidgetSize(
                wide = wide,
                widthPx = (rawWidth * scale).roundToInt().coerceAtLeast(1),
                heightPx = (rawHeight * scale).roundToInt().coerceAtLeast(1),
                // Scaled with the bitmap, so the blur still lines up with the band.
                bandPx = (band * scale).roundToInt().coerceAtLeast(1),
                cornerRadiusPx = resources.getDimension(R.dimen.widget_corner_radius) * scale,
            )
        }

        private val PROVIDERS = listOf(
            MediaWidgetSquare::class.java to SQUARE_WIDTH_DP,
            MediaWidgetWide::class.java to WIDE_WIDTH_DP,
        )

        private val TRANSPORT =
            intArrayOf(R.id.widget_previous, R.id.widget_toggle, R.id.widget_next)

        /** Process-wide, because a provider instance only lives for one `onReceive`. */
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

        /** For any one widget's artwork. */
        private const val RENDER_TIMEOUT_MS = 8_000L

        /** For all of a broadcast's widgets together, inside the time a broadcast may stay open. */
        private const val BROADCAST_BUDGET_MS = 8_000L

        /** The cover each widget is showing, to fall back on when a render fails. */
        private val lastArt = ConcurrentHashMap<Int, Bitmap>()

        private const val MAX_BITMAP_PX = 1_200f

        private const val ALPHA_ENABLED = 255
        private const val ALPHA_DISABLED = 90

        private const val KEY_NO_ARTWORK = "no-artwork"

        // Not 0: the service's notification uses request code 0, and PendingIntents that differ only in
        // extras are the same one.
        private const val REQUEST_OPEN_PLAYER = 1
    }
}

/** A span of n cells is 70n − 30 dp. */
private const val SQUARE_WIDTH_DP = 110

private const val WIDE_WIDTH_DP = 250

private const val FALLBACK_HEIGHT_DP = 110

/** The 2×2 entry in the picker; see `res/xml/widget_media_square.xml`. */
class MediaWidgetSquare : MediaWidget() {
    override val fallbackWidthDp = SQUARE_WIDTH_DP
}

/** The 4×2 entry in the picker; see `res/xml/widget_media_wide.xml`. */
class MediaWidgetWide : MediaWidget() {
    override val fallbackWidthDp = WIDE_WIDTH_DP
}
