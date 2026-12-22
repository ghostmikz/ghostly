package com.ghostmikz.ghostly.data

import com.ghostmikz.ghostly.data.TagWriter.Field
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TagWriterTest {
    private val audio = ByteArray(5000) { (it * 7 + 3).toByte() }
    private val cover = ByteArray(300) { (it * 13).toByte() }

    private fun frame(id: String, payload: ByteArray, major: Int): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(id.toByteArray(Charsets.ISO_8859_1))
        val n = payload.size
        if (major == 4) {
            listOf(21, 14, 7, 0).forEach { out.write((n ushr it) and 0x7F) }
        } else {
            listOf(24, 16, 8, 0).forEach { out.write((n ushr it) and 0xFF) }
        }
        out.write(0)
        out.write(0)
        out.write(payload)
        return out.toByteArray()
    }

    private fun latin(text: String) = byteArrayOf(0) + text.toByteArray(Charsets.ISO_8859_1)

    private fun mp3(major: Int, flags: Int, vararg frames: ByteArray, padding: Int = 64): ByteArray {
        val body = frames.fold(ByteArray(0)) { a, b -> a + b } + ByteArray(padding)
        val n = body.size
        val head =
            byteArrayOf('I'.code.toByte(), 'D'.code.toByte(), '3'.code.toByte(), major.toByte(), 0, flags.toByte()) +
                listOf(21, 14, 7, 0).map { ((n ushr it) and 0x7F).toByte() }.toByteArray()
        return head + body + audio
    }

    private fun readMp3(bytes: ByteArray): Pair<Map<String, ByteArray>, ByteArray> {
        val major = bytes[3].toInt()

        fun ss(o: Int) = ((bytes[o].toInt() and 0x7F) shl 21) or ((bytes[o + 1].toInt() and 0x7F) shl 14) or
            ((bytes[o + 2].toInt() and 0x7F) shl 7) or (bytes[o + 3].toInt() and 0x7F)

        fun be(o: Int) = ((bytes[o].toInt() and 0xFF) shl 24) or ((bytes[o + 1].toInt() and 0xFF) shl 16) or
            ((bytes[o + 2].toInt() and 0xFF) shl 8) or (bytes[o + 3].toInt() and 0xFF)
        val end = 10 + ss(6)
        val frames = LinkedHashMap<String, ByteArray>()
        var at = 10
        while (at + 10 <= end && bytes[at] != 0.toByte()) {
            val id = String(bytes, at, 4, Charsets.ISO_8859_1)
            val n = if (major == 4) ss(at + 4) else be(at + 4)
            frames[id] = bytes.copyOfRange(at + 10, at + 10 + n)
            at += 10 + n
        }
        return frames to bytes.copyOfRange(end, bytes.size)
    }

    private fun rewriteMp3(input: ByteArray, changes: Map<Field, String>): ByteArray? {
        val out = ByteArrayOutputStream()
        return if (TagWriter.rewriteMp3(ByteArrayInputStream(input), out, changes)) out.toByteArray() else null
    }

    @Test fun mp3OnlyTheEditedFramesChange() {
        val apic = byteArrayOf(0) + "image/jpeg".toByteArray() + byteArrayOf(0, 3, 0) + cover
        val input = mp3(
            3,
            0,
            frame("TIT2", latin("Old"), 3),
            frame("TPE1", latin("Tron"), 3),
            frame("TRCK", latin("3/12"), 3),
            frame("APIC", apic, 3),
            frame("USLT", latin("words"), 3),
        )
        val out = rewriteMp3(input, mapOf(Field.TITLE to "Nueva canción", Field.TRACK to "5"))!!
        val (frames, rest) = readMp3(out)
        assertEquals(3, out[3].toInt())
        assertEquals("Nueva canción", TagWriter.decodeText(frames.getValue("TIT2")))
        assertEquals("5/12", TagWriter.decodeText(frames.getValue("TRCK")))
        assertArrayEquals(latin("Tron"), frames["TPE1"])
        assertArrayEquals(apic, frames["APIC"])
        assertArrayEquals(latin("words"), frames["USLT"])
        assertArrayEquals(audio, rest)
    }

    @Test fun mp3ClearingAFieldRemovesIt() {
        val input = mp3(3, 0, frame("TIT2", latin("Song"), 3), frame("TCON", latin("Jazz"), 3))
        val (frames, rest) = readMp3(rewriteMp3(input, mapOf(Field.GENRE to ""))!!)
        assertFalse("TCON" in frames)
        assertArrayEquals(latin("Song"), frames["TIT2"])
        assertArrayEquals(audio, rest)
    }

    @Test fun mp3KeepsVersion4AndWritesItsYearFrame() {
        val utf8 = byteArrayOf(3) + "Ünïcode".toByteArray(Charsets.UTF_8)
        val input = mp3(4, 0, frame("TIT2", utf8, 4), frame("TDRC", latin("2001-04-02"), 4))
        val out = rewriteMp3(input, mapOf(Field.YEAR to "1999"))!!
        val (frames, rest) = readMp3(out)
        assertEquals(4, out[3].toInt())
        assertEquals("1999", TagWriter.decodeText(frames.getValue("TDRC")))
        assertArrayEquals(utf8, frames["TIT2"])
        assertArrayEquals(audio, rest)
    }

    @Test fun mp3WithoutATagGetsOne() {
        val out = rewriteMp3(audio, mapOf(Field.TITLE to "Named"))!!
        val (frames, rest) = readMp3(out)
        assertEquals("Named", TagWriter.decodeText(frames.getValue("TIT2")))
        assertArrayEquals(audio, rest)
    }

    @Test fun mp3RefusesWhatItCantRewriteSafely() {
        // Unsynchronised tag, the old 2.2 layout, a frame running past the tag's end.
        assertEquals(null, rewriteMp3(mp3(3, 0x80, frame("TIT2", latin("x"), 3)), mapOf(Field.TITLE to "y")))
        assertEquals(null, rewriteMp3(mp3(2, 0, ByteArray(20)), mapOf(Field.TITLE to "y")))
        val broken = mp3(3, 0, frame("TIT2", latin("x"), 3), padding = 0).also { it[17] = 0x7F }
        assertEquals(null, rewriteMp3(broken, mapOf(Field.TITLE to "y")))
    }

    private fun le(n: Int) = byteArrayOf(n.toByte(), (n ushr 8).toByte(), (n ushr 16).toByte(), (n ushr 24).toByte())

    private fun vorbis(vararg entries: String): ByteArray {
        val vendor = "reference libFLAC".toByteArray()
        return entries.fold(le(vendor.size) + vendor + le(entries.size)) { acc, e ->
            val b = e.toByteArray(Charsets.UTF_8)
            acc + le(b.size) + b
        }
    }

    private fun block(type: Int, payload: ByteArray, last: Boolean) = byteArrayOf(
        ((if (last) 0x80 else 0) or type).toByte(),
        (payload.size ushr 16).toByte(),
        (payload.size ushr 8).toByte(),
        payload.size.toByte(),
    ) +
        payload

    private val streamInfo = ByteArray(34) { it.toByte() }

    private fun flac(vararg blocks: ByteArray) =
        "fLaC".toByteArray() + blocks.fold(ByteArray(0)) { a, b -> a + b } + audio

    private fun readFlac(bytes: ByteArray): Pair<List<Pair<Int, ByteArray>>, ByteArray> {
        val out = ArrayList<Pair<Int, ByteArray>>()
        var at = 4
        while (true) {
            val last = (bytes[at].toInt() and 0x80) != 0
            val type = bytes[at].toInt() and 0x7F
            val n =
                ((bytes[at + 1].toInt() and 0xFF) shl 16) or ((bytes[at + 2].toInt() and 0xFF) shl 8) or
                    (bytes[at + 3].toInt() and 0xFF)
            out += type to bytes.copyOfRange(at + 4, at + 4 + n)
            at += 4 + n
            if (last) break
        }
        return out to bytes.copyOfRange(at, bytes.size)
    }

    private fun comments(payload: ByteArray): List<String> {
        var at = 0

        fun int() = (
            (payload[at].toInt() and 0xFF) or ((payload[at + 1].toInt() and 0xFF) shl 8) or
                ((payload[at + 2].toInt() and 0xFF) shl 16) or ((payload[at + 3].toInt() and 0xFF) shl 24)
            ).also { at += 4 }
        val v = int()
        at += v
        return List(int()) {
            val n = int()
            String(payload, at, n, Charsets.UTF_8).also { at += n }
        }
    }

    private fun rewriteFlac(input: ByteArray, changes: Map<Field, String>): ByteArray? {
        val out = ByteArrayOutputStream()
        return if (TagWriter.rewriteFlac(ByteArrayInputStream(input), out, changes)) out.toByteArray() else null
    }

    @Test fun flacKeepsEveryOtherCommentAndBlock() {
        val input = flac(
            block(0, streamInfo, false),
            block(
                4,
                vorbis("TITLE=Old", "ARTIST=One", "ARTIST=Two", "REPLAYGAIN_TRACK_GAIN=-6 dB", "genre=Jazz"),
                false,
            ),
            block(6, cover, false),
            block(1, ByteArray(100), true),
        )
        val out = rewriteFlac(input, mapOf(Field.TITLE to "Новая", Field.GENRE to ""))!!
        val (blocks, rest) = readFlac(out)
        assertEquals(listOf(0, 4, 6, 1), blocks.map { it.first })
        assertArrayEquals(streamInfo, blocks[0].second)
        assertArrayEquals(cover, blocks[2].second)
        assertEquals(
            listOf("TITLE=Новая", "ARTIST=One", "ARTIST=Two", "REPLAYGAIN_TRACK_GAIN=-6 dB"),
            comments(blocks[1].second),
        )
        assertArrayEquals(audio, rest)
    }

    @Test fun flacWithoutCommentsGetsThemAfterStreamInfo() {
        val input = flac(block(0, streamInfo, false), block(6, cover, true))
        val (blocks, rest) = readFlac(
            rewriteFlac(input, mapOf(Field.ALBUM_ARTIST to "Various", Field.YEAR to "1999"))!!,
        )
        assertEquals(listOf(0, 4, 6), blocks.map { it.first })
        assertEquals(listOf("ALBUMARTIST=Various", "DATE=1999", "YEAR=1999"), comments(blocks[1].second))
        assertArrayEquals(audio, rest)
    }

    @Test fun flacRefusesABrokenCommentBlock() {
        val bad = vorbis("TITLE=x").copyOf(10)
        assertEquals(
            null,
            rewriteFlac(flac(block(0, streamInfo, false), block(4, bad, true)), mapOf(Field.TITLE to "y")),
        )
        assertTrue(rewriteFlac(audio, mapOf(Field.TITLE to "y")) == null)
    }
}
