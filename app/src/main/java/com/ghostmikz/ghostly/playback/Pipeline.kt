// The live half of ReChord's Audio Pipeline (https://github.com/dabestakoh/ReChord,
// GPLv3): what the decoder was given and what it handed on, for the track playing now.
package com.ghostmikz.ghostly.playback

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object PipelineStatus {
    data class Snapshot(
        /** The song these facts are about; anything else on screen ignores them. */
        val mediaId: String? = null,
        val inputMime: String? = null,
        /** Bits per sample in the file, known only for lossless formats. */
        val sourceBits: Int? = null,
        val sourceRateHz: Int? = null,
        val channels: Int? = null,
        val decoderName: String? = null,
        /** The PCM encoding the decoder hands on (C.ENCODING_*). */
        val decodedEncoding: Int? = null,
        val decodedRateHz: Int? = null,
    )

    private val _songs = MutableStateFlow<Map<String, Snapshot>>(emptyMap())
    /** By media id, the last few songs decoded: the playing one, and the next one gapless playback opened early. */
    val songs: StateFlow<Map<String, Snapshot>> = _songs.asStateFlow()

    internal fun update(mediaId: String, change: (Snapshot) -> Snapshot) {
        val before = _songs.value
        val next = change(before[mediaId] ?: Snapshot(mediaId = mediaId))
        _songs.value = (before - mediaId).entries.toList().takeLast(KEEP - 1).associate { it.key to it.value } + (mediaId to next)
    }

    /** The file side of a new input format. */
    internal fun Snapshot.withInput(format: Format) = copy(
        inputMime = format.sampleMimeType,
        sourceBits = if (isLossless(format.sampleMimeType)) bitsOf(format.pcmEncoding) else null,
        sourceRateHz = format.sampleRate.takeIf { it != Format.NO_VALUE },
        channels = format.channelCount.takeIf { it != Format.NO_VALUE },
    )

    private const val KEEP = 4

    fun isLossless(mime: String?): Boolean =
        mime == MimeTypes.AUDIO_FLAC || mime == MimeTypes.AUDIO_RAW || mime == MimeTypes.AUDIO_ALAC ||
            mime == MimeTypes.AUDIO_WAV

    /** Bits a sample carries in [encoding], for both C.ENCODING_* and AudioFormat.ENCODING_*. */
    @OptIn(UnstableApi::class)
    fun bitsOf(encoding: Int): Int? = when (encoding) {
        C.ENCODING_PCM_8BIT -> 8
        C.ENCODING_PCM_16BIT, C.ENCODING_PCM_16BIT_BIG_ENDIAN -> 16
        C.ENCODING_PCM_24BIT, C.ENCODING_PCM_24BIT_BIG_ENDIAN -> 24
        C.ENCODING_PCM_32BIT, C.ENCODING_PCM_32BIT_BIG_ENDIAN -> 32
        C.ENCODING_PCM_FLOAT -> 32
        else -> null
    }

    /** How many bits of a whole-number sample survive [encoding]: float keeps 24 exactly. */
    fun keptBits(encoding: Int): Int? = if (encoding == C.ENCODING_PCM_FLOAT) 24 else bitsOf(encoding)

    fun encodingLabel(encoding: Int?): String? = when (encoding) {
        null -> null
        C.ENCODING_PCM_FLOAT -> "32-bit float"
        else -> bitsOf(encoding)?.let { "$it-bit PCM" }
    }

    /** "FLAC", "AAC", "Vorbis". */
    fun codecLabel(mime: String?): String? = when (mime) {
        null -> null
        MimeTypes.AUDIO_MPEG -> "MP3"
        MimeTypes.AUDIO_FLAC -> "FLAC"
        MimeTypes.AUDIO_AAC -> "AAC"
        MimeTypes.AUDIO_VORBIS -> "Vorbis"
        MimeTypes.AUDIO_OPUS -> "Opus"
        MimeTypes.AUDIO_ALAC -> "ALAC"
        MimeTypes.AUDIO_RAW, MimeTypes.AUDIO_WAV -> "PCM"
        MimeTypes.AUDIO_AC3 -> "AC-3"
        MimeTypes.AUDIO_E_AC3 -> "E-AC-3"
        MimeTypes.AUDIO_AMR_NB, MimeTypes.AUDIO_AMR_WB -> "AMR"
        else -> mime.substringAfter('/').uppercase()
    }
}
