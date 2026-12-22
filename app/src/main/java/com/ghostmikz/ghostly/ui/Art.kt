package com.ghostmikz.ghostly.ui

import android.app.ActivityManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.util.LruCache
import android.util.Size
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ghostmikz.ghostly.data.Song
import com.ghostmikz.ghostly.ui.icons.BitChordIcons
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async

object ArtCache {
    /** An eighth of the heap Android gives the app, so a low-memory phone isn't asked for a fixed 64 MB. */
    private var maxBytes = 32 * 1024 * 1024
    private val cache by lazy {
        object : LruCache<String, Bitmap>(maxBytes) {
            override fun sizeOf(key: String, value: Bitmap) = value.byteCount
        }
    }

    /** Call before the first cover is read. */
    fun sizeFor(context: Context) {
        val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return
        maxBytes = (activityManager.memoryClass * 1024 * 1024 / 8).coerceIn(8 * 1024 * 1024, 64 * 1024 * 1024)
    }

    private val missing = HashSet<String>()

    /** Covers being read right now, so rows of one album share one read. */
    private val loading = HashMap<String, Pending>()

    /** One cover read and how many rows still want it; the last row to leave cancels it. */
    private class Pending(val job: Deferred<Bitmap?>) {
        var waiters = 0
    }

    /** Limited, so a fast scroll on an old phone doesn't start dozens of reads at once. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private val readers = Dispatchers.IO.limitedParallelism(4)
    private val scope = CoroutineScope(SupervisorJob())

    fun peek(song: Song, px: Int): Bitmap? = cache.get(key(song, px))

    suspend fun load(context: Context, song: Song, px: Int): Bitmap? {
        val key = key(song, px)
        cache.get(key)?.let { return it }
        synchronized(missing) { if (key in missing) return null }
        val pending = synchronized(loading) {
            loading.getOrPut(key) {
                val app = context.applicationContext
                Pending(
                    scope.async(readers) {
                        try {
                            val bmp = decode(app, song, px)
                            // Hands the picture to the GPU now, off the main thread, instead of on its first frame.
                            bmp?.prepareToDraw()
                            if (bmp != null) cache.put(key, bmp) else synchronized(missing) { missing += key }
                            bmp
                        } finally {
                            synchronized(loading) {
                                if (loading[key]?.job === coroutineContext[Job]) loading.remove(key)
                            }
                        }
                    },
                )
            }.also { it.waiters++ }
        }
        try {
            return pending.job.await()
        } catch (e: CancellationException) {
            // The row scrolled away: drop the read unless another row wants it, or a fast scroll queues every
            // cover it passed.
            synchronized(loading) {
                if (--pending.waiters == 0 && !pending.job.isCompleted) {
                    pending.job.cancel()
                    loading.remove(key, pending)
                }
            }
            throw e
        }
    }

    /** A rescan may have found covers that were missing; let them be tried again. */
    fun forgetMissing() = synchronized(missing) { missing.clear() }

    fun clear() {
        cache.evictAll()
        synchronized(missing) { missing.clear() }
        ArtworkColorCache.clear()
    }

    // Songs without an album are keyed by song, or they would all share one picture.
    private fun key(song: Song, px: Int) = if (song.albumId > 0) "${song.albumId}:$px" else "s${song.id}:$px"

    private fun decode(context: Context, song: Song, px: Int): Bitmap? {
        val resolver = context.contentResolver
        // Embedded art from the file itself, falling back to folder art.
        if (Build.VERSION.SDK_INT >= 29) {
            runCatching { return resolver.loadThumbnail(song.uri, Size(px, px), null) }
        }
        return runCatching {
            // Sampled down while decoding, so a 3000px folder cover never takes 36 MB to draw a 192px row.
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(song.albumArtUri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0) return null
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= px && bounds.outHeight / (sample * 2) >= px) sample *= 2
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            resolver.openInputStream(song.albumArtUri)?.use { input ->
                val full = BitmapFactory.decodeStream(input, null, opts) ?: return null
                if (full.width <= px) {
                    full
                } else {
                    Bitmap.createScaledBitmap(full, px, px * full.height / full.width, true).also {
                        if (it !== full) full.recycle()
                    }
                }
            }
        }.getOrNull()
    }
}

@Composable
fun rememberArt(song: Song?, px: Int): Bitmap? {
    val context = LocalContext.current
    var bmp by remember(song?.albumId, px) { mutableStateOf(song?.let { ArtCache.peek(it, px) }) }
    LaunchedEffect(song?.albumId, px) {
        if (song != null && bmp == null) bmp = ArtCache.load(context, song, px)
    }
    return bmp
}

@Composable
fun AlbumArt(song: Song?, modifier: Modifier = Modifier, corner: Dp = 8.dp, px: Int = 192) {
    val bmp = rememberArt(song, px)
    Box(
        modifier.clip(RoundedCornerShape(corner)).background(GhostlyColors.Card),
        contentAlignment = Alignment.Center,
    ) {
        if (bmp != null) {
            Image(bmp.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        } else {
            Icon(
                BitChordIcons.MusicNote,
                null,
                Modifier.fillMaxWidth(0.34f).fillMaxHeight(0.34f),
                tint = GhostlyColors.PlaceholderIcon,
            )
        }
    }
}
