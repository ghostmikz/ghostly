// Based on ReChord's Audio Pipeline (https://github.com/dabestakoh/ReChord, GPLv3).
package com.ghostmikz.ghostly.ui

import android.content.Context
import android.media.AudioFormat
import android.media.MediaMetadataRetriever
import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ghostmikz.ghostly.data.Prefs
import com.ghostmikz.ghostly.data.Song
import com.ghostmikz.ghostly.data.likelyKbps
import com.ghostmikz.ghostly.playback.AudioRoute
import com.ghostmikz.ghostly.playback.Fidelity
import com.ghostmikz.ghostly.playback.OutputStatus
import com.ghostmikz.ghostly.playback.PipelineStatus
import com.ghostmikz.ghostly.playback.bitperfect.BitPerfectOutput
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

private val Dim = Color.White.copy(alpha = 0.55f)

/** What the file says about itself, read once per song. */
internal data class FileFacts(
    val format: String,
    val container: String?,
    val lossless: Boolean,
    val kbps: Long?,
    val sampleRateHz: Int?,
    val bits: Int?,
    val bytes: Long,
)

internal fun readFileFacts(context: Context, song: Song): FileFacts? = runCatching {
    val retriever = MediaMetadataRetriever()
    try {
        retriever.setDataSource(context, song.uri)
        val mime = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_MIMETYPE).orEmpty()
        val tagged =
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toLongOrNull()?.div(1000) ?: 0L
        val bytes = runCatching {
            context.contentResolver.openAssetFileDescriptor(song.uri, "r")?.use { it.length }
        }.getOrNull() ?: 0L
        val kbps = likelyKbps(tagged, bytes, song.durationMs).takeIf { it > 0 }
        val sampleRateHz = if (Build.VERSION.SDK_INT >= 31) {
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_SAMPLERATE)?.toIntOrNull()
        } else {
            null
        }
        val bits = if (Build.VERSION.SDK_INT >= 31) {
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITS_PER_SAMPLE)?.toIntOrNull()
        } else {
            null
        }
        val format = when {
            "mpeg" in mime -> "MP3";
            "flac" in mime -> "FLAC";
            "mp4" in mime || "aac" in mime -> "AAC"
            "ogg" in mime || "vorbis" in mime -> "OGG";
            "opus" in mime -> "OPUS";
            "wav" in mime -> "WAV"
            else -> mime.substringAfter('/').uppercase()
        }
        val container = when {
            "ogg" in mime -> "Ogg";
            "mp4" in mime || "m4a" in mime -> "MP4";
            "wav" in mime -> "WAV"
            "matroska" in mime || "webm" in mime -> "Matroska"
            else -> null
        }
        val lossless = "flac" in mime || "wav" in mime
        FileFacts(format, container, lossless, kbps, sampleRateHz, bits?.takeIf { lossless && it > 0 }, bytes)
    } finally {
        retriever.release()
    }
}.getOrNull()

@Composable
internal fun rememberFileFacts(song: Song): FileFacts? {
    val context = LocalContext.current
    val facts by produceState<FileFacts?>(null, song.id) {
        value = withContext(Dispatchers.IO) { readFileFacts(context, song) }
    }
    return facts
}

private data class Stage(val icon: ImageVector, val title: String, val rows: List<Pair<String, String>>)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AudioPipelineSheet(song: Song, playing: Boolean, onDismiss: () -> Unit) {
    val file = rememberFileFacts(song)
    val decoded by PipelineStatus.songs.collectAsState()
    val live = decoded[song.id.toString()]
    val out by OutputStatus.current.collectAsState()
    val bitPerfectStatus by BitPerfectOutput.status.collectAsState()
    val speed by Prefs.playbackSpeed.state.collectAsState()
    val skipSilence by Prefs.skipSilenceOn.state.collectAsState()
    val crossfade by Prefs.crossfadeSeconds.state.collectAsState()
    val fadeMs by Prefs.fadeMs.state.collectAsState()
    val reduceAnimation by Prefs.reduceAnimation.state.collectAsState()

    val bitPerfect = bitPerfectStatus.active
    val floatOut = out.encoding == AudioFormat.ENCODING_PCM_FLOAT
    val lossless = PipelineStatus.isLossless(live?.inputMime) || file?.lossless == true
    val sourceBits = (live?.sourceBits ?: file?.bits).takeIf { lossless }
    val sourceRate = live?.sourceRateHz ?: file?.sampleRateHz
    val decodedRate = live?.decodedRateHz ?: sourceRate
    val keptBits = listOfNotNull(
        live?.decodedEncoding?.let(PipelineStatus::keptBits),
        out.encoding?.let(PipelineStatus::keptBits),
    ).minOrNull()
    val skipping = skipSilence && !floatOut

    val fidelity = Fidelity.assess(
        Fidelity.Inputs(
            route = out.route,
            bitPerfect = bitPerfect,
            transportExact = bitPerfectStatus.exact,
            dacLimited = bitPerfectStatus.dacLimited,
            transport = bitPerfectStatus.driver,
            sourceBits = if (bitPerfect) null else sourceBits,
            keptBits = if (bitPerfect) null else keptBits,
            sourceRateHz = if (bitPerfect) bitPerfectStatus.sourceRateHz else decodedRate,
            outputRateHz = if (bitPerfect) bitPerfectStatus.sampleRateHz else out.sampleRateHz,
            speedPercent = speed,
            skipSilence = skipping,
        ),
    )

    val codec = PipelineStatus.codecLabel(live?.inputMime)?.takeUnless { it == "PCM" && file?.format == "WAV" }
    val format = when {
        codec == null -> file?.format ?: "—"
        file?.container != null && file.container != codec -> "$codec (${file.container})"
        else -> codec
    }
    val channels = when (live?.channels) {
        null -> "—"
        1 -> "Mono"
        2 -> "Stereo"
        else -> "${live.channels} channels"
    }
    val stages = listOf(
        Stage(
            Icons.Rounded.AudioFile,
            "File",
            listOf(
                "Format" to format,
                "Bit depth" to (sourceBits?.let { "$it-bit" } ?: if (lossless) "—" else "Lossy"),
                "Sample rate" to (sourceRate?.let(Fidelity::rateText) ?: "—"),
                "Bitrate" to (file?.kbps?.let { "$it kbps" } ?: "—"),
                "Channels" to channels,
                "Size" to (file?.bytes?.takeIf { it > 0 }?.let(::sizeText) ?: "—"),
            ),
        ),
        Stage(
            Icons.Rounded.Memory,
            "Decoder",
            listOf(
                "Decoder" to (live?.decoderName ?: "—"),
                "Hands on" to listOfNotNull(
                    PipelineStatus.encodingLabel(live?.decodedEncoding),
                    live?.decodedRateHz?.let(Fidelity::rateText),
                ).joinToString(" · ").ifEmpty { "—" },
            ),
        ),
        Stage(
            Icons.Rounded.Tune,
            "Processing",
            if (bitPerfect) {
                listOf("Everything" to "Skipped for bit-perfect output")
            } else {
                listOf(
                    "Speed" to if (speed == 100) "1x" else speedLabel(speed),
                    "Skip silence" to when {
                        !skipSilence -> "Off"
                        floatOut -> "On, but float output skips it"
                        else -> "On"
                    },
                    "Crossfade" to if (crossfade == 0) "Off" else "$crossfade s, only between songs",
                    "Fades" to if (fadeMs == 0) "Off" else "$fadeMs ms, only on play and pause",
                )
            },
        ),
        Stage(
            when (out.route) {
                AudioRoute.Kind.BLUETOOTH -> Icons.Rounded.Bluetooth
                AudioRoute.Kind.USB -> Icons.Rounded.Usb
                AudioRoute.Kind.WIRED -> Icons.Rounded.Headphones
                else -> Icons.Rounded.Speaker
            },
            "Output",
            if (bitPerfect) {
                listOfNotNull(
                    "Device" to (bitPerfectStatus.deviceName ?: out.deviceName),
                    "Path" to (bitPerfectStatus.driver ?: "Bit-perfect"),
                    "Sends" to
                        "${bitPerfectStatus.outputBits}-bit · ${Fidelity.rateText(bitPerfectStatus.sampleRateHz)}",
                    "Samples" to when {
                        bitPerfectStatus.dacLimited -> "Converted to the DAC's best format"
                        bitPerfectStatus.exact -> "Unchanged"
                        else -> "Some rounded"
                    },
                )
            } else {
                listOf(
                    "Device" to out.deviceName,
                    "Path" to "Android's mixer",
                    "Sends" to listOfNotNull(
                        out.encoding?.let { OutputStatus.encodingLabel(out) },
                        out.sampleRateHz?.let(Fidelity::rateText),
                    ).joinToString(" · ").ifEmpty { "—" },
                )
            },
        ),
    )

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = GhostlyColors.Card,
        contentColor = Color.White,
    ) {
        SleepHeader("Audio pipeline", "From the file to your ears", onDismiss)
        HorizontalDivider(thickness = 0.5.dp, color = GhostlyColors.CardHigh)
        Column(Modifier.verticalScroll(rememberScrollState())) {
            ScoreCard(fidelity, reduceAnimation)
            SignalPath(stages, animate = playing && !reduceAnimation)
            if (!bitPerfect) {
                Text(
                    "Only counts what Ghostly changes. Android's volume, mixer and the phone's own sound effects come after this.",
                    color = Dim,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    modifier = Modifier.padding(start = 22.dp, end = 22.dp, top = 4.dp),
                )
            }
            Spacer(Modifier.height(28.dp))
        }
    }
}

@Composable
private fun ScoreCard(fidelity: Fidelity.Assessment, still: Boolean) {
    val shown by animateFloatAsState(
        fidelity.score.toFloat(),
        if (still) tween(0) else tween(650, easing = FastOutSlowInEasing),
        label = "fidelityScore",
    )
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 16.dp)
            .background(Color.White.copy(alpha = 0.06f), RoundedCornerShape(20.dp))
            .padding(18.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(84.dp), Alignment.Center) {
                Canvas(Modifier.size(84.dp)) {
                    val stroke = 6.dp.toPx()
                    val arc = Size(size.width - stroke, size.height - stroke)
                    val at = Offset(stroke / 2, stroke / 2)
                    drawArc(
                        Color.White.copy(alpha = 0.12f),
                        135f,
                        270f,
                        false,
                        at,
                        arc,
                        style = Stroke(stroke, cap = StrokeCap.Round),
                    )
                    val sweep = 270f * (shown / 100f).coerceIn(0f, 1f)
                    if (sweep >
                        0f
                    ) {
                        drawArc(
                            Color.White,
                            135f,
                            sweep,
                            false,
                            at,
                            arc,
                            style = Stroke(stroke, cap = StrokeCap.Round),
                        )
                    }
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        shown.roundToInt().toString(),
                        color = Color.White,
                        fontSize = 28.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.5).sp,
                    )
                    Text("/ 100", color = Dim, fontSize = 11.sp)
                }
            }
            Spacer(Modifier.width(18.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    "FIDELITY",
                    color = Dim,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 1.2.sp,
                )
                Text(
                    fidelity.grade,
                    color = Color.White,
                    fontSize = 21.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.4).sp,
                )
                Box(
                    Modifier.padding(top = 6.dp).clip(CircleShape)
                        .background(if (fidelity.bitPerfect) Color.White else Color.White.copy(alpha = 0.1f))
                        .padding(horizontal = 10.dp, vertical = 3.dp),
                ) {
                    Text(
                        fidelity.path,
                        color = if (fidelity.bitPerfect) Color.Black else Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
        if (fidelity.deductions.isEmpty()) {
            Text(fidelity.detail, color = Dim, fontSize = 14.sp, modifier = Modifier.padding(top = 14.dp))
        } else {
            HorizontalDivider(
                Modifier.padding(top = 14.dp, bottom = 6.dp),
                thickness = 0.5.dp,
                color = Color.White.copy(alpha = 0.12f),
            )
            fidelity.deductions.sortedByDescending { it.points }.forEach { deduction ->
                Row(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
                    Text(
                        deduction.label,
                        color = Color.White.copy(alpha = 0.8f),
                        fontSize = 14.sp,
                        modifier = Modifier.weight(1f),
                    )
                    Text("−${deduction.points}", color = Dim, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

/** The stages hung on one line, with a pulse running down it while music plays. */
@Composable
private fun SignalPath(stages: List<Stage>, animate: Boolean) {
    val card = GhostlyColors.Card
    val tops = remember(stages.size) { mutableStateListOf<Float>().apply { repeat(stages.size) { add(-1f) } } }
    val pulse = remember { Animatable(-1f) }
    val strength by animateFloatAsState(if (animate) 1f else 0f, tween(400), label = "pulseStrength")
    LaunchedEffect(animate) {
        if (!animate) return@LaunchedEffect
        while (isActive) {
            pulse.snapTo(0f)
            pulse.animateTo(1.15f, tween(2600, easing = LinearEasing))
        }
    }
    Column(
        Modifier.fillMaxWidth().drawWithContent {
            if (tops.any { it < 0f }) {
                drawContent()
                return@drawWithContent
            }
            val x = 22.dp.toPx() + 16.dp.toPx()
            val nodeOffset = 14.dp.toPx() + 16.dp.toPx()
            val ys = tops.map { it + nodeOffset }
            val first = ys.first()
            val last = ys.last()
            drawLine(Color.White.copy(alpha = 0.16f), Offset(x, first), Offset(x, last), 2.dp.toPx())
            val progress = pulse.value
            val glow = strength
            val y = first + progress.coerceIn(0f, 1f) * (last - first)
            if (glow > 0f && progress in 0f..1f) {
                val tail = 44.dp.toPx()
                drawLine(
                    Brush.verticalGradient(
                        0f to Color.Transparent,
                        1f to Color.White.copy(alpha = 0.9f * glow),
                        startY = y - tail,
                        endY = y,
                    ),
                    Offset(x, (y - tail).coerceAtLeast(first)),
                    Offset(x, y),
                    2.5.dp.toPx(),
                    StrokeCap.Round,
                )
                drawCircle(Color.White.copy(alpha = 0.25f * glow), 7.dp.toPx(), Offset(x, y))
                drawCircle(Color.White.copy(alpha = glow), 2.5.dp.toPx(), Offset(x, y))
            }
            val reach = 28.dp.toPx()
            val r = 16.dp.toPx()
            ys.forEach { nodeY ->
                val lit = if (glow > 0f &&
                    progress in 0f..1f
                ) {
                    (1f - abs(y - nodeY) / reach).coerceIn(0f, 1f) * glow
                } else {
                    0f
                }
                drawCircle(card, r, Offset(x, nodeY))
                drawCircle(Color.White.copy(alpha = 0.08f + 0.12f * lit), r, Offset(x, nodeY))
                drawCircle(
                    Color.White.copy(alpha = 0.3f + 0.6f * lit),
                    r,
                    Offset(x, nodeY),
                    style = Stroke(1.dp.toPx()),
                )
            }
            drawContent()
        },
    ) {
        stages.forEachIndexed { i, stage ->
            Row(
                Modifier.fillMaxWidth()
                    .onGloballyPositioned { tops[i] = it.positionInParent().y }
                    .padding(start = 22.dp, end = 22.dp, top = 14.dp, bottom = 10.dp),
            ) {
                Box(Modifier.size(32.dp), Alignment.Center) {
                    Icon(stage.icon, null, tint = Color.White, modifier = Modifier.size(17.dp))
                }
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        stage.title.uppercase(Locale.ROOT),
                        color = Dim,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 1.sp,
                        modifier = Modifier.padding(top = 8.dp, bottom = 6.dp),
                    )
                    stage.rows.forEach { (label, value) ->
                        Row(Modifier.padding(vertical = 3.dp)) {
                            Text(label, color = Dim, fontSize = 14.sp, modifier = Modifier.width(96.dp))
                            Text(value, color = Color.White, fontSize = 14.sp, modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

private fun sizeText(bytes: Long): String = when {
    bytes >= 1_000_000_000 -> "%.2f GB".format(Locale.ROOT, bytes / 1e9)
    bytes >= 1_000_000 -> "%.1f MB".format(Locale.ROOT, bytes / 1e6)
    else -> "${(bytes / 1000).coerceAtLeast(1)} KB"
}
