/*
 * Lyric share cards, after ReChord (https://github.com/dabestakoh/ReChord, GPLv3),
 * LyricsShare.kt and LyricsShareCard.kt: hold a line to start picking, tap more,
 * and the chosen lines become one picture with the cover and the song under them.
 * Ghostly draws a still card only (no share video), on the Replay poster's backdrop.
 */
package com.ghostmikz.ghostly.ui.lyrics

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.createBitmap
import com.ghostmikz.ghostly.data.Song
import com.ghostmikz.ghostly.lyrics.LyricLine
import com.ghostmikz.ghostly.ui.ArtCache
import com.ghostmikz.ghostly.ui.GhostlyColors
import com.ghostmikz.ghostly.ui.QueueNotice
import com.ghostmikz.ghostly.ui.replay.CARD_ART_PX
import com.ghostmikz.ghostly.ui.replay.Fonts
import com.ghostmikz.ghostly.ui.replay.cacheForSharing
import com.ghostmikz.ghostly.ui.replay.drawArtwork
import com.ghostmikz.ghostly.ui.replay.drawBackdrop
import com.ghostmikz.ghostly.ui.replay.drawLogo
import com.ghostmikz.ghostly.ui.replay.ellipsised
import com.ghostmikz.ghostly.ui.replay.saveToGallery
import com.ghostmikz.ghostly.ui.replay.sendIntent
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** One line on the card, or a gap where unpicked lines were skipped. */
data class ShareLine(val text: String, val isGap: Boolean = false)

/** The pick mode: whether lines are being chosen, and which ones. */
class LyricsPicker internal constructor(
    val picking: Boolean,
    val picks: Set<Int>,
    val pick: (Int) -> Unit,
    val toggle: (Int) -> Unit,
    val cancel: () -> Unit,
    val share: () -> Unit,
)

/** Picks are capped at [CARD_CHAR_BUDGET] characters, so a card never has to shrink its type to fit. */
@Composable
fun rememberLyricsPicker(songId: Long?, lines: List<LyricLine>?, onCard: (List<ShareLine>) -> Unit): LyricsPicker {
    val haptic = LocalHapticFeedback.current
    var picking by remember { mutableStateOf(false) }
    var picks by remember { mutableStateOf<Set<Int>>(emptySet()) }
    // Picks are indices into [lines], so another song would leave them stale.
    LaunchedEffect(songId, lines) {
        picking = false
        picks = emptySet()
    }

    val toggle: (Int) -> Unit = { index ->
        val text = lines.orEmpty().getOrNull(index)?.text.orEmpty()
        val used = picks.sumOf { lines.orEmpty().getOrNull(it)?.text?.length ?: 0 }
        when {
            index in picks -> picks = picks - index
            text.isBlank() -> Unit
            used + text.length <= CARD_CHAR_BUDGET -> picks = picks + index
            else -> QueueNotice.show("That's all one card can hold")
        }
    }
    val pick: (Int) -> Unit = { index ->
        if (picking) {
            toggle(index)
        } else {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            picking = true
            picks = emptySet()
            toggle(index)
        }
    }
    val cancel: () -> Unit = {
        picking = false
        picks = emptySet()
    }
    val share: () -> Unit = {
        val source = lines.orEmpty()
        val chosen = picks.sorted()
        val card = buildList {
            chosen.forEachIndexed { at, index ->
                // Marked, so two distant halves don't read as one.
                if (at > 0 && index > chosen[at - 1] + 1) add(ShareLine("", isGap = true))
                source.getOrNull(index)?.text?.takeIf { it.isNotBlank() }?.let { add(ShareLine(it.trim())) }
            }
        }
        if (card.any { !it.isGap }) onCard(card)
        cancel()
    }
    return LyricsPicker(picking, picks, pick, toggle, cancel, share)
}

/** The floating bar while lines are being picked. */
@Composable
fun LyricsPickBar(picker: LyricsPicker, modifier: Modifier = Modifier) {
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Color(0xF0202022))
            .padding(10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        PickButton("Cancel", Icons.Rounded.Close, accent = false, enabled = true, Modifier.weight(1f), picker.cancel)
        PickButton(
            "Share",
            Icons.Rounded.IosShare,
            accent = true,
            enabled = picker.picks.isNotEmpty(),
            Modifier.weight(1f),
            picker.share,
        )
    }
}

@Composable
private fun PickButton(
    label: String,
    icon: ImageVector,
    accent: Boolean,
    enabled: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val background = if (accent) {
        Color.White.copy(alpha = if (enabled) 1f else 0.3f)
    } else {
        Color.White.copy(
            alpha = 0.10f,
        )
    }
    val foreground = if (accent) {
        Color(0xFF121212).copy(alpha = if (enabled) 1f else 0.5f)
    } else {
        Color.White.copy(
            alpha = 0.85f,
        )
    }
    Row(
        modifier.clip(RoundedCornerShape(14.dp)).background(background).clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 13.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = foreground, modifier = Modifier.size(19.dp))
        Spacer(Modifier.width(8.dp))
        Text(label, color = foreground, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LyricsShareSheet(song: Song, lines: List<ShareLine>, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var card by remember { mutableStateOf<Bitmap?>(null) }
    var failed by remember { mutableStateOf(false) }
    var saved by remember { mutableStateOf(false) }
    LaunchedEffect(song.id, lines) {
        card = runCatching { renderLyricsCard(context, song, lines) }.onFailure { failed = true }.getOrNull()
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = GhostlyColors.Card,
        contentColor = Color.White,
    ) {
        // In landscape the preview shrinks so Save and Share stay in reach.
        val previewMax = (LocalConfiguration.current.screenHeightDp * 0.45f).dp.coerceIn(160.dp, 420.dp)
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                .navigationBarsPadding().padding(horizontal = 20.dp).padding(bottom = 20.dp),
        ) {
            Text("Share lyrics", fontSize = 26.sp, fontWeight = FontWeight.ExtraBold, color = Color.White)
            Spacer(Modifier.height(16.dp))
            Box(
                Modifier.fillMaxWidth(0.62f).heightIn(min = 160.dp, max = previewMax).align(
                    Alignment.CenterHorizontally,
                )
                    .clip(RoundedCornerShape(16.dp)),
                contentAlignment = Alignment.Center,
            ) {
                val image = card
                when {
                    image != null -> Image(
                        image.asImageBitmap(),
                        "Lyrics card",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxWidth(),
                    )

                    failed -> Text("Could not create the picture", color = GhostlyColors.TextSecondary)

                    else -> CircularProgressIndicator(color = Color.White)
                }
            }
            Spacer(Modifier.height(20.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                PickButton(
                    if (saved) "Saved" else "Save",
                    Icons.Rounded.Download,
                    accent = false,
                    enabled = card != null && !saved,
                    Modifier.weight(1f),
                ) {
                    val image = card ?: return@PickButton
                    scope.launch {
                        // A title can hold characters a file name can't ("AC/DC").
                        val label = song.title.replace(Regex("[^\\p{L}\\p{N} ._-]"), "").trim().ifEmpty { "song" }
                        saved = saveToGallery(context, image, label, prefix = "ghostly-lyrics")
                        if (!saved) QueueNotice.show("Could not save the picture")
                    }
                }
                PickButton(
                    "Share",
                    Icons.Rounded.IosShare,
                    accent = true,
                    enabled = card != null,
                    Modifier.weight(1f),
                ) {
                    val image = card ?: return@PickButton
                    scope.launch {
                        val uri = cacheForSharing(context, image, fileName = "lyrics.png") ?: return@launch
                        context.startActivity(Intent.createChooser(sendIntent(uri), "Share lyrics"))
                        onDismiss()
                    }
                }
            }
        }
    }
}

/**
 * Draws the card. The type size is the largest in [SIZES] whose lines fit a 9:16 frame, and the
 * card is only as tall as they need.
 */
internal suspend fun renderLyricsCard(context: Context, song: Song, lines: List<ShareLine>): Bitmap =
    withContext(Dispatchers.Default) {
        val type = Fonts(context)
        val cover = ArtCache.load(context, song, CARD_ART_PX)?.let {
            if (it.config == Bitmap.Config.HARDWARE) it.copy(Bitmap.Config.ARGB_8888, false) else it
        }
        val bodyTop = HEADER_BOTTOM + GAP_ABOVE_BODY
        val room = MAX_H - bodyTop - GAP_BELOW_BODY - THUMB - FOOT_PAD
        val plan =
            SIZES.asSequence().map { planAt(type, lines, it) }.firstOrNull { it.height <= room }
                ?: planAt(type, lines, SIZES.last())
        val height = (bodyTop + plan.height + GAP_BELOW_BODY + THUMB + FOOT_PAD).roundToInt()

        val bitmap = createBitmap(CARD_W, height)
        val canvas = Canvas(bitmap)
        drawBackdrop(canvas, cover, 0f, height.toFloat())

        val brand = type.heading(46f, 0xE6FFFFFF.toInt()).apply { textAlign = Paint.Align.RIGHT }
        canvas.drawText(BRAND, CARD_W - MARGIN, HEADER_BASELINE, brand)
        drawLogo(canvas, context, CARD_W - MARGIN - brand.measureText(BRAND) - 20f, HEADER_BASELINE)

        var y = bodyTop
        plan.rows.forEach { row ->
            y += row.gapBefore
            if (row.isGap) {
                val dots = Paint(row.paint).apply { textAlign = Paint.Align.CENTER }
                canvas.drawText(row.text, CARD_W / 2f, y + row.paint.textSize, dots)
            } else {
                canvas.drawText(row.text, MARGIN, y + row.paint.textSize, row.paint)
            }
            y += row.height
        }

        val thumbY = height - FOOT_PAD - THUMB
        drawArtwork(canvas, cover, song.title, MARGIN, thumbY, THUMB, false)
        val textX = MARGIN + THUMB + 34f
        val textRoom = CARD_W - MARGIN - textX
        val title = type.body(50f, android.graphics.Color.WHITE, bold = true)
        canvas.drawText(ellipsised(song.title, title, textRoom), textX, thumbY + 74f, title)
        val artist = type.body(42f, 0x99FFFFFF.toInt())
        canvas.drawText(ellipsised(song.artist, artist, textRoom), textX, thumbY + 132f, artist)
        bitmap
    }

private class CardRow(
    val text: String,
    val paint: Paint,
    val height: Float,
    val gapBefore: Float,
    val isGap: Boolean = false,
)

private class CardPlan(val rows: List<CardRow>) {
    val height: Float get() = rows.fold(0f) { total, row -> total + row.gapBefore + row.height }
}

/** One row per wrapped piece. */
private fun planAt(type: Fonts, lines: List<ShareLine>, size: Float): CardPlan {
    val paint = type.heading(size, android.graphics.Color.WHITE)
    val gapPaint = type.heading(size, 0x80FFFFFF.toInt())
    val leading = size * 1.2f
    val rows = ArrayList<CardRow>()
    lines.forEachIndexed { i, line ->
        val between = if (i == 0) 0f else size * 0.42f
        if (line.isGap) {
            rows += CardRow("...", gapPaint, leading, between, isGap = true)
        } else {
            wrap(line.text, paint, CONTENT_W).forEachIndexed { k, piece ->
                rows += CardRow(piece, paint, leading, if (k == 0) between else 0f)
            }
        }
    }
    return CardPlan(rows)
}

/** Greedy word wrap; a word wider than the card is broken by letters. */
private fun wrap(text: String, paint: Paint, width: Float): List<String> {
    val out = ArrayList<String>()
    var line = ""
    for (word in text.split(' ').filter { it.isNotEmpty() }) {
        val trial = if (line.isEmpty()) word else "$line $word"
        if (paint.measureText(trial) <= width) {
            line = trial
            continue
        }
        if (line.isNotEmpty()) out += line
        var rest = word
        while (paint.measureText(rest) > width && rest.length > 1) {
            var cut = rest.length - 1
            while (cut > 1 && paint.measureText(rest, 0, cut) > width) cut--
            out += rest.substring(0, cut)
            rest = rest.substring(cut)
        }
        line = rest
    }
    if (line.isNotEmpty()) out += line
    return out.ifEmpty { listOf(text) }
}

/** About five short lines. Past it the type would have to shrink. */
private const val CARD_CHAR_BUDGET = 250

private const val BRAND = "Ghostly"
private const val CARD_W = 1080
private const val MAX_H = 1920f
private const val MARGIN = 84f
private const val CONTENT_W = CARD_W - MARGIN * 2
private const val HEADER_BASELINE = 132f
private const val HEADER_BOTTOM = 160f
private const val GAP_ABOVE_BODY = 72f
private const val GAP_BELOW_BODY = 96f
private const val THUMB = 168f
private const val FOOT_PAD = 84f
private val SIZES = floatArrayOf(84f, 76f, 68f, 62f, 56f, 50f)
