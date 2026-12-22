// Adapted from ReChord's LocalTagWriter (https://github.com/dabestakoh/ReChord, GPLv3):
// its FLAC Vorbis-comment and MP3 ID3v2 rewriters, made to touch only the fields
// that were edited and to refuse any file they can't rewrite safely.
package com.ghostmikz.ghostly.data

import android.content.Context
import android.media.MediaMetadataRetriever
import android.media.MediaScannerConnection
import android.os.Build
import android.provider.MediaStore
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Edits the tags inside MP3 and FLAC files. Only the changed fields are rewritten; every other
 * frame is copied byte for byte, and the audio is never touched. A file the rewriter doesn't fully
 * understand is left alone.
 */
object TagWriter {

    enum class Field { TITLE, ARTIST, ALBUM, ALBUM_ARTIST, TRACK, DISC, GENRE, YEAR }

    /** Asking Android for leave to change a file needs Android 11. */
    fun canEdit(song: Song): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && extension(song) in setOf("mp3", "flac")

    private fun extension(song: Song): String = song.fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)

    /** Falls back to what Ghostly already knows. */
    suspend fun read(context: Context, song: Song): Map<Field, String> = withContext(Dispatchers.IO) {
        val retriever = MediaMetadataRetriever()

        fun get(key: Int) = runCatching { retriever.extractMetadata(key) }.getOrNull()?.trim().orEmpty()
        try {
            runCatching { retriever.setDataSource(context, song.uri) }
            mapOf(
                Field.TITLE to get(MediaMetadataRetriever.METADATA_KEY_TITLE).ifEmpty { song.title },
                Field.ARTIST to get(MediaMetadataRetriever.METADATA_KEY_ARTIST),
                Field.ALBUM to get(MediaMetadataRetriever.METADATA_KEY_ALBUM),
                Field.ALBUM_ARTIST to get(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST),
                Field.TRACK to get(MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER).substringBefore('/')
                    .ifEmpty { (song.track % 1000).takeIf { it > 0 }?.toString().orEmpty() },
                Field.DISC to get(MediaMetadataRetriever.METADATA_KEY_DISC_NUMBER).substringBefore('/'),
                Field.GENRE to get(MediaMetadataRetriever.METADATA_KEY_GENRE),
                Field.YEAR to get(MediaMetadataRetriever.METADATA_KEY_YEAR)
                    .ifEmpty {
                        get(MediaMetadataRetriever.METADATA_KEY_DATE).take(4).takeIf { y ->
                            y.length == 4 && y.all(Char::isDigit)
                        }.orEmpty()
                    }
                    .ifEmpty { song.year.takeIf { it > 0 }?.toString().orEmpty() },
            )
        } finally {
            runCatching { retriever.release() }
        }
    }

    /**
     * Writes [changes] (a field set to "" is removed). Call once Android has granted the write
     * (MediaStore.createWriteRequest). If writing back fails part way, the original bytes are restored.
     */
    suspend fun save(context: Context, song: Song, changes: Map<Field, String>): Boolean = withContext(Dispatchers.IO) {
        if (changes.isEmpty()) return@withContext true
        val ext = extension(song)
        val resolver = context.contentResolver
        val original = File.createTempFile("tags-in-", ".$ext", context.cacheDir)
        val rewritten = File.createTempFile("tags-out-", ".$ext", context.cacheDir)
        try {
            resolver.openInputStream(song.uri)?.use { input -> original.outputStream().use { input.copyTo(it) } }
                ?: return@withContext false
            val ok = BufferedInputStream(original.inputStream()).use { input ->
                BufferedOutputStream(rewritten.outputStream()).use { output ->
                    when (ext) {
                        "mp3" -> rewriteMp3(input, output, changes)
                        "flac" -> rewriteFlac(input, output, changes)
                        else -> false
                    }
                }
            }
            if (!ok || rewritten.length() == 0L) return@withContext false
            val written = runCatching {
                val copied = resolver.openOutputStream(song.uri, "wt")?.use { out ->
                    rewritten.inputStream().use { it.copyTo(out) }
                }
                copied != null
            }.getOrDefault(false)
            if (!written) {
                runCatching {
                    resolver.openOutputStream(song.uri, "wt")?.use { out ->
                        original.inputStream().use { it.copyTo(out) }
                    }
                }
                return@withContext false
            }
            path(context, song)?.let { MediaScannerConnection.scanFile(context, arrayOf(it), null, null) }
            true
        } finally {
            original.delete()
            rewritten.delete()
        }
    }

    private fun path(context: Context, song: Song): String? = runCatching {
        @Suppress("DEPRECATION")
        context.contentResolver.query(song.uri, arrayOf(MediaStore.Audio.Media.DATA), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        }
    }.getOrNull()

    private const val MAX_TAG_BYTES = 24 * 1024 * 1024

    private val VORBIS_KEYS = mapOf(
        Field.TITLE to listOf("TITLE"),
        Field.ARTIST to listOf("ARTIST"),
        Field.ALBUM to listOf("ALBUM"),
        Field.ALBUM_ARTIST to listOf("ALBUMARTIST", "ALBUM ARTIST"),
        Field.TRACK to listOf("TRACKNUMBER"),
        Field.DISC to listOf("DISCNUMBER"),
        Field.GENRE to listOf("GENRE"),
        Field.YEAR to listOf("DATE", "YEAR"),
    )

    internal fun rewriteFlac(input: InputStream, output: OutputStream, changes: Map<Field, String>): Boolean {
        val magic = readExact(input, 4) ?: return false
        if (String(magic, Charsets.ISO_8859_1) != "fLaC") return false
        val blocks = ArrayList<Pair<Int, ByteArray>>()
        var vendor = "Ghostly"
        // In file order; a key can appear more than once (two ARTISTs).
        var comments: MutableList<String> = ArrayList()
        var commentsAt = -1
        var total = 0
        while (true) {
            val header = readExact(input, 4) ?: return false
            val last = (header[0].toInt() and 0x80) != 0
            val type = header[0].toInt() and 0x7F
            if (type == 127) return false
            val length =
                ((header[1].toInt() and 0xFF) shl 16) or ((header[2].toInt() and 0xFF) shl 8) or
                    (header[3].toInt() and 0xFF)
            total += length
            if (total > MAX_TAG_BYTES) return false
            val payload = readExact(input, length) ?: return false
            if (type == 4) {
                if (commentsAt >= 0) return false
                val parsed = parseVorbis(payload) ?: return false
                vendor = parsed.first
                comments = parsed.second.toMutableList()
                commentsAt = blocks.size
            } else {
                blocks += type to payload
            }
            if (last) break
        }
        for ((field, value) in changes) {
            val keys = VORBIS_KEYS.getValue(field)
            val at =
                comments.indexOfFirst { comment ->
                    keys.any { comment.substringBefore('=').equals(it, ignoreCase = true) }
                }
            comments.removeAll { comment -> keys.any { comment.substringBefore('=').equals(it, ignoreCase = true) } }
            if (value.isNotBlank()) {
                // DATE is the standard name; Android only takes a FLAC's year from YEAR.
                val entries = (if (field == Field.YEAR) keys else keys.take(1)).map { it + "=" + value.trim() }
                if (at in 0..comments.size) comments.addAll(at, entries) else comments += entries
            }
        }
        // Where the old block was, else straight after STREAMINFO.
        val insert = if (commentsAt >= 0) {
            commentsAt
        } else if (blocks.firstOrNull()?.first == 0) {
            1
        } else {
            0
        }
        blocks.add(insert, 4 to encodeVorbis(vendor, comments))
        output.write(magic)
        blocks.forEachIndexed { i, (type, payload) ->
            if (payload.size > 0xFFFFFF) return false
            output.write((if (i == blocks.lastIndex) 0x80 else 0) or type)
            output.write((payload.size ushr 16) and 0xFF)
            output.write((payload.size ushr 8) and 0xFF)
            output.write(payload.size and 0xFF)
            output.write(payload)
        }
        input.copyTo(output, 64 * 1024)
        output.flush()
        return true
    }

    private fun parseVorbis(data: ByteArray): Pair<String, List<String>>? {
        if (data.size < 8) return null
        var offset = 0
        val vendorLength = le32(data, offset)
        offset += 4
        if (vendorLength < 0 || offset + vendorLength + 4 > data.size) return null
        val vendor = String(data, offset, vendorLength, Charsets.UTF_8)
        offset += vendorLength
        val count = le32(data, offset)
        offset += 4
        if (count < 0) return null
        val out = ArrayList<String>()
        repeat(count) {
            if (offset + 4 > data.size) return null
            val length = le32(data, offset)
            offset += 4
            if (length < 0 || offset + length > data.size) return null
            out += String(data, offset, length, Charsets.UTF_8)
            offset += length
        }
        return vendor to out
    }

    private fun encodeVorbis(vendor: String, comments: List<String>): ByteArray {
        val out = ByteArrayOutputStream()
        val v = vendor.toByteArray(Charsets.UTF_8)
        writeLe32(out, v.size)
        out.write(v)
        writeLe32(out, comments.size)
        for (comment in comments) {
            val encoded = comment.toByteArray(Charsets.UTF_8)
            writeLe32(out, encoded.size)
            out.write(encoded)
        }
        return out.toByteArray()
    }

    private val ID3_FRAMES = mapOf(
        Field.TITLE to listOf("TIT2"),
        Field.ARTIST to listOf("TPE1"),
        Field.ALBUM to listOf("TALB"),
        Field.ALBUM_ARTIST to listOf("TPE2"),
        Field.TRACK to listOf("TRCK"),
        Field.DISC to listOf("TPOS"),
        Field.GENRE to listOf("TCON"),
        Field.YEAR to listOf("TYER", "TDRC", "TDAT"),
    )

    private class Frame(val id: String, val flags: ByteArray, val payload: ByteArray)

    /**
     * Keeps the tag's version (2.3 or 2.4). Refuses unsynchronised tags, the old 2.2 layout and frames
     * that run past the tag's end, rather than risk writing a broken file.
     */
    internal fun rewriteMp3(input: InputStream, output: OutputStream, changes: Map<Field, String>): Boolean {
        val head = ByteArray(10)
        val got = readUpTo(input, head)
        var major = 3
        val frames = ArrayList<Frame>()
        var leftover: ByteArray? = null
        if (got == 10 && head[0] == 'I'.code.toByte() && head[1] == 'D'.code.toByte() && head[2] == '3'.code.toByte()) {
            major = head[3].toInt() and 0xFF
            val flags = head[5].toInt() and 0xFF
            if (major != 3 && major != 4) return false
            if ((flags and 0x80) != 0) return false
            val size = syncsafe(head, 6)
            if (size > MAX_TAG_BYTES) return false
            val body = readExact(input, size) ?: return false
            if (major == 4 && (flags and 0x10) != 0) readExact(input, 10) ?: return false
            var offset = 0
            if ((flags and 0x40) != 0) {
                if (body.size < 4) return false
                offset = if (major == 4) syncsafe(body, 0) else 4 + be32(body, 0)
                if (offset < 0 || offset > body.size) return false
            }
            while (offset + 10 <= body.size) {
                if (body[offset] == 0.toByte()) break
                val id = String(body, offset, 4, Charsets.ISO_8859_1)
                if (!id.all { it in 'A'..'Z' || it in '0'..'9' }) return false
                val length = if (major == 4) syncsafe(body, offset + 4) else be32(body, offset + 4)
                val frameFlags = body.copyOfRange(offset + 8, offset + 10)
                offset += 10
                if (length < 0 || offset + length > body.size) return false
                frames += Frame(id, frameFlags, body.copyOfRange(offset, offset + length))
                offset += length
            }
        } else if (got > 0) {
            leftover = head.copyOf(got)
        }

        val changedIds = changes.keys.flatMap { ID3_FRAMES.getValue(it) }.toSet()

        // "3/12": a changed track or disc number keeps the total it had.
        fun total(id: String) = frames.firstOrNull { it.id == id }?.let { decodeText(it.payload) }
            ?.substringAfter('/', "")?.trim()?.takeIf { it.isNotEmpty() }
        val written = ArrayList<Frame>()
        for ((field, value) in changes) {
            if (value.isBlank()) continue
            val v = value.trim()
            val (id, text) = when (field) {
                Field.TRACK -> "TRCK" to (total("TRCK")?.let { "$v/$it" } ?: v)
                Field.DISC -> "TPOS" to (total("TPOS")?.let { "$v/$it" } ?: v)
                Field.YEAR -> (if (major == 4) "TDRC" else "TYER") to v
                else -> ID3_FRAMES.getValue(field).first() to v
            }
            written += Frame(id, byteArrayOf(0, 0), encodeText(text, major))
        }
        val kept = frames.filter { it.id !in changedIds }

        val body = ByteArrayOutputStream()
        for (frame in written + kept) {
            body.write(frame.id.toByteArray(Charsets.ISO_8859_1))
            val payloadSize = frame.payload.size
            if (major == 4) writeSyncsafe(body, payloadSize) else writeBe32(body, payloadSize)
            body.write(frame.flags)
            body.write(frame.payload)
        }
        val bytes = body.toByteArray()
        output.write(byteArrayOf('I'.code.toByte(), 'D'.code.toByte(), '3'.code.toByte(), major.toByte(), 0, 0))
        writeSyncsafe(output, bytes.size)
        output.write(bytes)
        leftover?.let { output.write(it) }
        input.copyTo(output, 64 * 1024)
        output.flush()
        return true
    }

    /** 2.3 takes UTF-16 with a byte order mark; 2.4 takes UTF-8. */
    private fun encodeText(text: String, major: Int): ByteArray {
        val (encoding, bytes) = if (major ==
            4
        ) {
            3 to text.toByteArray(Charsets.UTF_8)
        } else {
            1 to text.toByteArray(Charsets.UTF_16)
        }
        return byteArrayOf(encoding.toByte()) + bytes
    }

    internal fun decodeText(payload: ByteArray): String {
        if (payload.isEmpty()) return ""
        val data = payload.copyOfRange(1, payload.size)
        val text = when (payload[0].toInt()) {
            0 -> String(data, Charsets.ISO_8859_1)
            1 -> String(data, Charsets.UTF_16)
            2 -> String(data, Charsets.UTF_16BE)
            3 -> String(data, Charsets.UTF_8)
            else -> ""
        }
        return text.trimEnd('\u0000')
    }

    private fun readExact(input: InputStream, count: Int): ByteArray? {
        if (count < 0) return null
        val buf = ByteArray(count)
        var offset = 0
        while (offset < count) {
            val bytesRead = input.read(buf, offset, count - offset)
            if (bytesRead <= 0) return null
            offset += bytesRead
        }
        return buf
    }

    private fun readUpTo(input: InputStream, buf: ByteArray): Int {
        var offset = 0
        while (offset < buf.size) {
            val bytesRead = input.read(buf, offset, buf.size - offset)
            if (bytesRead <= 0) break
            offset += bytesRead
        }
        return offset
    }

    private fun syncsafe(bytes: ByteArray, offset: Int): Int =
        ((bytes[offset].toInt() and 0x7F) shl 21) or ((bytes[offset + 1].toInt() and 0x7F) shl 14) or
            ((bytes[offset + 2].toInt() and 0x7F) shl 7) or (bytes[offset + 3].toInt() and 0x7F)

    private fun be32(bytes: ByteArray, offset: Int): Int =
        ((bytes[offset].toInt() and 0xFF) shl 24) or ((bytes[offset + 1].toInt() and 0xFF) shl 16) or
            ((bytes[offset + 2].toInt() and 0xFF) shl 8) or (bytes[offset + 3].toInt() and 0xFF)

    private fun le32(bytes: ByteArray, offset: Int): Int =
        (bytes[offset].toInt() and 0xFF) or ((bytes[offset + 1].toInt() and 0xFF) shl 8) or
            ((bytes[offset + 2].toInt() and 0xFF) shl 16) or ((bytes[offset + 3].toInt() and 0xFF) shl 24)

    private fun writeSyncsafe(out: OutputStream, v: Int) {
        out.write((v ushr 21) and 0x7F)
        out.write((v ushr 14) and 0x7F)
        out.write((v ushr 7) and 0x7F)
        out.write(v and 0x7F)
    }

    private fun writeBe32(out: OutputStream, v: Int) {
        out.write((v ushr 24) and 0xFF)
        out.write((v ushr 16) and 0xFF)
        out.write((v ushr 8) and 0xFF)
        out.write(v and 0xFF)
    }

    private fun writeLe32(out: OutputStream, v: Int) {
        out.write(v and 0xFF)
        out.write((v ushr 8) and 0xFF)
        out.write((v ushr 16) and 0xFF)
        out.write((v ushr 24) and 0xFF)
    }
}
