/* Based on BitChord's Replay artwork (https://github.com/kushagrasinghx/BitChord, GPLv3). */
package com.ghostmikz.ghostly.ui.replay

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.core.graphics.ColorUtils
import com.ghostmikz.ghostly.data.stats.artSong
import com.ghostmikz.ghostly.ui.ArtCache
import com.ghostmikz.ghostly.ui.ArtworkMesh
import com.ghostmikz.ghostly.ui.rememberArtworkMesh

/** The bitmap once there is one, and whether the read has finished. */
@Immutable
internal class Cover(val bitmap: Bitmap?, val settled: Boolean)

/** The local cover behind [ref] (see [com.ghostmikz.ghostly.data.stats.artRef]). */
@Composable
internal fun rememberCover(ref: String?, px: Int): Cover {
    val context = LocalContext.current
    val song = remember(ref) { artSong(ref) }
    val initial = remember(ref, px) {
        val cached = song?.let { ArtCache.peek(it, px) }
        Cover(cached, song == null || cached != null)
    }
    val cover by produceState(initial, ref, px) {
        // produceState keeps its last value across key changes, so a reused row would show the old cover.
        value = initial
        if (song == null || value.bitmap != null) return@produceState
        value = Cover(ArtCache.load(context, song, px), true)
    }
    return cover
}

/**
 * A cover cropped to [shape], or a lettered tile where the file has none. Empty while the cover is
 * still being read.
 */
@Composable
internal fun ReplayCover(
    ref: String?,
    fallbackText: String,
    size: Dp,
    shape: Shape,
    px: Int,
    modifier: Modifier = Modifier,
) {
    val cover = rememberCover(ref, px)
    val image = cover.bitmap
    when {
        image != null -> Image(
            bitmap = image.asImageBitmap(),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = modifier.size(size).clip(shape),
        )

        !cover.settled -> Box(modifier.size(size))

        fallbackText.isNotBlank() -> Box(modifier) { InitialTile(fallbackText, size, shape) }

        else -> Box(modifier.size(size).clip(shape).background(Color.White.copy(alpha = 0.10f)))
    }
}

internal const val ROW_ART_PX = 192
internal const val CARD_ART_PX = 400
internal const val HEADER_ART_PX = 600
