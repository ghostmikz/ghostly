// Ported from BitChord (https://github.com/kushagrasinghx/BitChord, GPLv3). Ghostly adds the MP3
// (ID3v2) reader.
package com.ghostmikz.ghostly.lyrics

import android.content.Context
import android.net.Uri
import android.util.Log
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.nio.ByteBuffer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The lyrics inside a music file (MP3, FLAC, Matroska or MP4). BitChord's `BITCHORD_LYRICS` field
 * is preferred, since it keeps word timings; the container's standard lyrics field is the fallback.
 * Never throws: a file without lyrics is a null.
 */
object EmbeddedLyrics {

    private const val TAG = "GhostlyLyrics"

    /** The tag's length is stated by the file, so a corrupt one could claim anything. */
    private const val MAX_TAG_BYTES = 8 * 1024 * 1024

    /** The raw LRC text, preferring the word-timed field. */
    internal fun read(context: Context, uri: Uri): String? {
        val head = open(context, uri)?.use { it.readAtMost(MAX_TAG_BYTES) } ?: return null
        fromBytes(head)?.let { return it }
        // An MP4 may keep its moov after the audio, out of reach of the head read.
        return if (head.isMp4()) trailingMoov(context, uri)?.let(::mp4) else null
    }

    /**
     * The file's `moov` box, found by hopping between top-level box headers without reading the audio.
     * Null when there is none, or it is bigger than [MAX_TAG_BYTES].
     */
    private fun trailingMoov(context: Context, uri: Uri): ByteArray? = runCatching {
        context.contentResolver.openFileDescriptor(uri, "r")?.use { descriptor ->
            FileInputStream(descriptor.fileDescriptor).channel.use { channel ->
                val size = channel.size()
                val header = ByteBuffer.allocate(16)
                var position = 0L
                while (position + 8 <= size) {
                    header.clear()
                    if (channel.read(header, position) < 8) return@use null
                    val bytes = header.array()
                    val small = readU32(bytes, 0)
                    val type = String(bytes, 4, 4, Charsets.ISO_8859_1)
                    val boxSize = when (small) {
                        1L -> if (header.position() >= 16) readU64(bytes, 8) else return@use null
                        0L -> size - position
                        else -> small
                    }
                    if (boxSize < 8) return@use null
                    if (type == "moov") {
                        if (boxSize > MAX_TAG_BYTES) return@use null
                        val box = ByteBuffer.allocate(boxSize.toInt())
                        while (box.hasRemaining() && channel.read(box, position + box.position()) > 0) Unit
                        return@use box.array()
                    }
                    position += boxSize
                }
                null
            }
        }
    }.getOrNull()

    /** Split from [read] so the parsing can be tested without a device. */
    internal fun fromBytes(head: ByteArray): String? {
        val found = when {
            head.startsWith(ID3_MAGIC) -> id3(head)
            head.startsWith(FLAC_MAGIC) -> flac(head)
            head.startsWith(MATROSKA_MAGIC) -> matroska(head)
            head.isMp4() -> mp4(head)
            else -> null
        }
        return found?.takeIf { it.isNotBlank() }
    }

    private fun open(context: Context, uri: Uri): InputStream? = if (uri.scheme == "file") {
        uri.path?.let { File(it).takeIf(File::exists)?.inputStream() }
    } else {
        context.contentResolver.openInputStream(uri)
    }

    /**
     * A synced SYLT frame first, since it keeps the timing, then the plain USLT frame, then a TXXX
     * frame named LYRICS.
     */
    private fun id3(bytes: ByteArray): String? {
        if (bytes.size < 10) return null
        val major = bytes[3].toInt()
        if (major !in 2..4) return null
        val flags = bytes[5].toInt()
        val tagSize = syncsafe(bytes, 6)
        val end = minOf(bytes.size, 10 + tagSize)
        var pos = 10
        // Skip the extended header.
        if (flags and 0x40 != 0 && major >= 3) {
            val ext = if (major == 4) syncsafe(bytes, pos) else readU32(bytes, pos).toInt() + 4
            pos += ext.coerceAtLeast(0)
        }
        var synced: String? = null
        var plain: String? = null
        var custom: String? = null
        val idLen = if (major == 2) 3 else 4
        val headLen = if (major == 2) 6 else 10
        while (pos + headLen <= end) {
            val id = String(bytes, pos, idLen, Charsets.ISO_8859_1)
            if (id[0] == '\u0000') break
            val size = when (major) {
                2 -> ((bytes[pos + 3].toInt() and 0xFF) shl 16) or ((bytes[pos + 4].toInt() and 0xFF) shl 8) or
                    (bytes[pos + 5].toInt() and 0xFF)

                4 -> syncsafe(bytes, pos + 4)

                else -> readU32(bytes, pos + 4).toInt()
            }
            val bodyStart = pos + headLen
            val bodyEnd = bodyStart + size
            if (size <= 0 || bodyEnd > end) break
            when (id) {
                "SYLT", "SLT" -> if (synced == null) synced = sylt(bytes, bodyStart, bodyEnd)
                "USLT", "ULT" -> if (plain == null) plain = uslt(bytes, bodyStart, bodyEnd)
                "TXXX", "TXX" -> if (custom == null) custom = txxxLyrics(bytes, bodyStart, bodyEnd)
            }
            pos = bodyEnd
        }
        return synced ?: plain ?: custom
    }

    private fun syncsafe(bytes: ByteArray, offset: Int): Int =
        ((bytes[offset].toInt() and 0x7F) shl 21) or ((bytes[offset + 1].toInt() and 0x7F) shl 14) or
            ((bytes[offset + 2].toInt() and 0x7F) shl 7) or (bytes[offset + 3].toInt() and 0x7F)

    private fun charsetOf(encoding: Int) = when (encoding) {
        1 -> Charsets.UTF_16
        2 -> Charsets.UTF_16BE
        3 -> Charsets.UTF_8
        else -> Charsets.ISO_8859_1
    }

    /** Where a string in [encoding] that starts at [from] ends (exclusive), and where the next one starts. */
    private fun terminated(bytes: ByteArray, from: Int, end: Int, encoding: Int): Pair<Int, Int> {
        val wide = encoding == 1 || encoding == 2
        var i = from
        while (i < end) {
            if (!wide && bytes[i].toInt() == 0) return i to i + 1
            if (wide && i + 1 < end && bytes[i].toInt() == 0 && bytes[i + 1].toInt() == 0) return i to i + 2
            i += if (wide) 2 else 1
        }
        return end to end
    }

    private fun uslt(bytes: ByteArray, start: Int, end: Int): String? {
        if (end - start < 5) return null
        val encoding = bytes[start].toInt()
        // Encoding, three-letter language, a content descriptor, then the text.
        val (_, textStart) = terminated(bytes, start + 4, end, encoding)
        return String(bytes, textStart, end - textStart, charsetOf(encoding)).trimEnd('\u0000').takeIf {
            it.isNotBlank()
        }
    }

    private fun txxxLyrics(bytes: ByteArray, start: Int, end: Int): String? {
        if (end - start < 2) return null
        val encoding = bytes[start].toInt()
        val (descEnd, valueStart) = terminated(bytes, start + 1, end, encoding)
        val description = String(bytes, start + 1, descEnd - start - 1, charsetOf(encoding)).trim()
        // Taggers name this frame LYRICS or UNSYNCEDLYRICS; ffmpeg uses "USLT".
        val named = description.startsWith("LYRICS", ignoreCase = true) ||
            description.equals("UNSYNCEDLYRICS", ignoreCase = true) || description.equals("USLT", ignoreCase = true)
        if (!named) return null
        return String(bytes, valueStart, end - valueStart, charsetOf(encoding)).trimEnd('\u0000').takeIf {
            it.isNotBlank()
        }
    }

    /** A synced lyrics frame, written out as LRC for the shared parser. */
    private fun sylt(bytes: ByteArray, start: Int, end: Int): String? {
        if (end - start < 7) return null
        val encoding = bytes[start].toInt()
        val stampFormat = bytes[start + 4].toInt()
        if (stampFormat != 2) return null // MPEG frames, not milliseconds.
        val (_, firstEntry) = terminated(bytes, start + 6, end, encoding)
        val out = StringBuilder()
        var pos = firstEntry
        while (pos < end) {
            val (textEnd, stampAt) = terminated(bytes, pos, end, encoding)
            if (stampAt + 4 > end) break
            val text = String(bytes, pos, textEnd - pos, charsetOf(encoding)).replace("\n", " ").trim()
            val ms = readU32(bytes, stampAt)
            out.append('[').append("%02d:%02d.%02d".format(ms / 60_000, (ms / 1000) % 60, (ms % 1000) / 10)).append(']')
                .append(text).append('\n')
            pos = stampAt + 4
        }
        return out.toString().takeIf { it.isNotBlank() }
    }

    /**
     * The `©lyr` atom's text, or BitChord's freeform one where present. Scoped to `moov`, since a
     * four-byte pattern turns up in audio data by chance.
     */
    private fun mp4(bytes: ByteArray): String? {
        val moov = topLevelBox(bytes, "moov") ?: return null
        // Exclusive: the lyrics are often the last item, ending exactly on `moov`'s own end.
        val end = moov.last + 1
        return ilstText(bytes, moov.first, end, freeform = true)
            ?: ilstText(bytes, moov.first, end, freeform = false)
    }

    /** Steps box to box, since `moov` may come after the audio. */
    private fun topLevelBox(bytes: ByteArray, type: String): IntRange? {
        var pos = 0
        while (pos + 8 <= bytes.size) {
            val declared = readU32(bytes, pos)
            var headerLen = 8
            var size = declared
            if (declared == 1L) {
                if (pos + 16 > bytes.size) return null
                size = readU64(bytes, pos + 8)
                headerLen = 16
            } else if (declared == 0L) {
                size = (bytes.size - pos).toLong()
            }
            if (size < headerLen || size > Int.MAX_VALUE) return null
            val end = (pos + size).toInt().coerceAtMost(bytes.size)
            if (String(bytes, pos + 4, 4, Charsets.ISO_8859_1) == type) return pos until end
            pos += size.toInt()
        }
        return null
    }

    /**
     * The lyrics item inside the range. [freeform] looks for the `----` item, whose name is in a `name`
     * box beside the value; otherwise the standard `©lyr`.
     */
    private fun ilstText(bytes: ByteArray, from: Int, endExclusive: Int, freeform: Boolean): String? {
        val marker = if (freeform) WORD_LYRICS_FIELD.toByteArray(Charsets.UTF_8) else LYR_ATOM
        var offset = from
        while (true) {
            val found = bytes.indexOf(marker, offset, endExclusive) ?: return null
            // The value is the first `data` box after the name, in both layouts.
            val data = bytes.indexOf(DATA_ATOM, found, endExclusive) ?: return null
            dataText(bytes, data, endExclusive)?.let { return it }
            offset = found + marker.size
        }
    }

    /** An iTunes `data` box's payload as text: version/flags(4) + locale(4) + the value. */
    private fun dataText(bytes: ByteArray, dataAt: Int, endExclusive: Int): String? {
        val start = dataAt - 4
        if (start < 0 || dataAt + 12 > endExclusive) return null
        val size = readU32(bytes, start).toInt()
        if (size <= 16 || start + size > endExclusive) return null
        // Type 1 is UTF-8 text; a cover is 13 or 14.
        if (readU32(bytes, dataAt + 4).toInt() != 1) return null
        return String(bytes, dataAt + 12, start + size - (dataAt + 12), Charsets.UTF_8)
    }

    /**
     * The `LYRICS` (or [WORD_LYRICS_FIELD]) comment in the `VORBIS_COMMENT` block, whose lengths are
     * little-endian, unlike the rest of FLAC.
     */
    private fun flac(bytes: ByteArray): String? {
        var pos = FLAC_MAGIC.size
        while (pos + 4 <= bytes.size) {
            val flags = bytes[pos].toInt() and 0xFF
            val length = ((bytes[pos + 1].toInt() and 0xFF) shl 16) or
                ((bytes[pos + 2].toInt() and 0xFF) shl 8) or
                (bytes[pos + 3].toInt() and 0xFF)
            val start = pos + 4
            if (start + length > bytes.size) return null
            if (flags and 0x7F == FLAC_VORBIS_COMMENT) {
                return vorbisComment(bytes, start, start + length)
            }
            if (flags and 0x80 != 0) return null
            pos = start + length
        }
        return null
    }

    private fun vorbisComment(bytes: ByteArray, start: Int, end: Int): String? {
        var pos = start

        fun u32(): Int? {
            if (pos + 4 > end) return null
            val v = (bytes[pos].toInt() and 0xFF) or ((bytes[pos + 1].toInt() and 0xFF) shl 8) or
                ((bytes[pos + 2].toInt() and 0xFF) shl 16) or ((bytes[pos + 3].toInt() and 0xFF) shl 24)
            pos += 4
            return v
        }
        val vendor = u32() ?: return null
        pos += vendor
        val count = u32() ?: return null
        var plain: String? = null
        repeat(count.coerceAtMost(4_096)) {
            val length = u32() ?: return plain
            if (length < 0 || pos + length > end) return plain
            val entry = String(bytes, pos, length, Charsets.UTF_8)
            pos += length
            val name = entry.substringBefore('=').uppercase()
            val value = entry.substringAfter('=', "")
            // The word-timed field wins outright.
            if (name == WORD_LYRICS_FIELD && value.isNotBlank()) return value
            if (name == "LYRICS" && plain == null && value.isNotBlank()) plain = value
        }
        return plain
    }

    /**
     * The `LYRICS` SimpleTag's string. Scanned for, since tags are often at the end and walking there
     * would mean parsing every cluster of audio.
     */
    private fun matroska(bytes: ByteArray): String? {
        var plain: String? = null
        for (name in listOf(WORD_LYRICS_FIELD, "LYRICS")) {
            val needle = name.toByteArray(Charsets.US_ASCII)
            var from = 0
            while (true) {
                val nameStart = bytes.indexOf(needle, from, bytes.size) ?: break
                from = nameStart + needle.size
                // The name element's header sits right in front of it: id(2) + a one-byte length.
                if (nameStart < 3 || bytes[nameStart - 3] != ID_TAGNAME[0] ||
                    bytes[nameStart - 2] != ID_TAGNAME[1]
                ) {
                    continue
                }
                if ((bytes[nameStart - 1].toInt() and 0x7F) != needle.size) continue
                val string = bytes.indexOf(ID_TAGSTRING, from, bytes.size) ?: continue
                val size = readVint(bytes, string + 2) ?: continue
                val valueAt = string + 2 + size.width
                if (size.value <= 0 || valueAt + size.value > bytes.size) continue
                val value = String(bytes, valueAt, size.value.toInt(), Charsets.UTF_8)
                if (value.isBlank()) continue
                if (name == WORD_LYRICS_FIELD) return value
                if (plain == null) plain = value
            }
        }
        return plain
    }

    private class Vint(val value: Long, val width: Int)

    /** An EBML variable-length integer: the highest set bit of the first byte gives the width. */
    private fun readVint(bytes: ByteArray, offset: Int): Vint? {
        if (offset >= bytes.size) return null
        val first = bytes[offset].toInt() and 0xFF
        if (first == 0) return null
        var width = 1
        var mask = 0x80
        while (first and mask == 0) {
            mask = mask shr 1
            width++
        }
        if (offset + width > bytes.size) return null
        var value = (first and mask.inv() and 0xFF).toLong()
        for (i in 1 until width) value = (value shl 8) or (bytes[offset + i].toLong() and 0xFF)
        return Vint(value, width)
    }

    private fun InputStream.readAtMost(max: Int): ByteArray {
        val out = ByteArrayOutputStream(minOf(max, 1 shl 16))
        val buffer = ByteArray(1 shl 16)
        var total = 0
        while (total < max) {
            val read = read(buffer, 0, minOf(buffer.size, max - total))
            if (read <= 0) break
            out.write(buffer, 0, read)
            total += read
        }
        return out.toByteArray()
    }

    private fun ByteArray.startsWith(prefix: ByteArray): Boolean {
        if (size < prefix.size) return false
        return prefix.indices.all { this[it] == prefix[it] }
    }

    /** `ftyp` at offset 4 marks an MP4; there is no leading magic. */
    private fun ByteArray.isMp4(): Boolean =
        size > 12 && this[4] == 'f'.code.toByte() && this[5] == 't'.code.toByte() &&
            this[6] == 'y'.code.toByte() && this[7] == 'p'.code.toByte()

    private fun ByteArray.indexOf(needle: ByteArray, from: Int, until: Int): Int? {
        if (needle.isEmpty()) return null
        val last = minOf(until, size) - needle.size
        var i = from.coerceAtLeast(0)
        outer@ while (i <= last) {
            for (j in needle.indices) {
                if (this[i + j] != needle[j]) {
                    i++
                    continue@outer
                }
            }
            return i
        }
        return null
    }

    private fun readU32(bytes: ByteArray, offset: Int): Long =
        ((bytes[offset].toLong() and 0xFF) shl 24) or ((bytes[offset + 1].toLong() and 0xFF) shl 16) or
            ((bytes[offset + 2].toLong() and 0xFF) shl 8) or (bytes[offset + 3].toLong() and 0xFF)

    private fun readU64(bytes: ByteArray, offset: Int): Long {
        var v = 0L
        for (i in 0 until 8) v = (v shl 8) or (bytes[offset + i].toLong() and 0xFF)
        return v
    }

    private const val FLAC_VORBIS_COMMENT = 4

    /** BitChord's word-timed lyrics field, so files it tagged keep their timing. */
    private const val WORD_LYRICS_FIELD = "BITCHORD_LYRICS"

    private val ID3_MAGIC = "ID3".toByteArray(Charsets.US_ASCII)
    private val FLAC_MAGIC = "fLaC".toByteArray(Charsets.US_ASCII)
    private val MATROSKA_MAGIC = byteArrayOf(0x1A, 0x45, 0xDF.toByte(), 0xA3.toByte())
    private val DATA_ATOM = "data".toByteArray(Charsets.ISO_8859_1)
    private val LYR_ATOM = byteArrayOf(0xA9.toByte()) + "lyr".toByteArray(Charsets.ISO_8859_1)
    private val ID_TAGNAME = byteArrayOf(0x45, 0xA3.toByte())
    private val ID_TAGSTRING = byteArrayOf(0x44, 0x87.toByte())
}
