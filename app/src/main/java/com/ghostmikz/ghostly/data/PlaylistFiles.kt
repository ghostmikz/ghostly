// Adapted from ReChord's PlaylistFileParser (https://github.com/dabestakoh/ReChord, GPLv3).
package com.ghostmikz.ghostly.data

import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.provider.OpenableColumns
import java.io.ByteArrayOutputStream
import java.net.URLDecoder
import java.nio.ByteBuffer
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Playlist files in and out: `.m3u`, `.m3u8`, `.pls`, `.xspf`, `.wpl`/`.zpl` and `.cue` in, `.m3u8` out. */
object PlaylistFiles {

    data class Entry(val location: String, val title: String? = null, val artist: String? = null)

    data class Parsed(val title: String?, val entries: List<Entry>)

    /** [total] is how many songs the file listed. */
    data class Match(val title: String, val songs: List<Song>, val total: Int)

    private const val MAX_BYTES = 4 * 1024 * 1024

    /** Parses [content], by [fileName]'s extension or else by the look of it. */
    fun parse(content: String, fileName: String? = null): Parsed {
        val cleaned = content.removePrefix("\uFEFF")
        val ext = fileName?.substringAfterLast('.', "")?.lowercase(Locale.ROOT).orEmpty()
        val trimmed = cleaned.trimStart()
        return when {
            ext == "cue" || looksLikeCue(trimmed) -> parseCue(cleaned)
            ext == "pls" || trimmed.startsWith("[playlist]", ignoreCase = true) -> parsePls(cleaned)
            ext == "xspf" || trimmed.contains("<playlist", ignoreCase = true) -> parseXspf(cleaned)
            ext == "wpl" || ext == "zpl" || trimmed.contains("<smil", ignoreCase = true) -> parseWpl(cleaned)
            else -> parseM3u(cleaned)
        }
    }

    private fun looksLikeCue(trimmed: String): Boolean {
        val head = trimmed.take(512)
        return Regex("""(?mi)^\s*FILE\s+.+\s+(WAVE|MP3|AIFF|FLAC|BINARY|MOTOROLA)\s*$""").containsMatchIn(head) &&
            Regex("""(?mi)^\s*TRACK\s+\d+\s+AUDIO\b""").containsMatchIn(trimmed)
    }

    internal fun parseM3u(content: String): Parsed {
        var playlistTitle: String? = null
        var pendingTitle: String? = null
        var pendingArtist: String? = null
        val entries = mutableListOf<Entry>()
        for (rawLine in content.lineSequence()) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue
            if (line.startsWith("#")) {
                when {
                    line.startsWith("#PLAYLIST:", ignoreCase = true) ->
                        playlistTitle = line.substringAfter(':').trim().takeIf { it.isNotEmpty() }

                    line.startsWith("#EXTINF:", ignoreCase = true) -> {
                        val meta = line.substringAfter(',', "").trim()
                        if (meta.isNotEmpty()) {
                            val sep = meta.indexOf(" - ")
                            if (sep > 0) {
                                pendingArtist = meta.substring(0, sep).trim().takeIf { it.isNotEmpty() }
                                pendingTitle = meta.substring(sep + 3).trim().takeIf { it.isNotEmpty() }
                            } else {
                                pendingArtist = null
                                pendingTitle = meta
                            }
                        }
                    }
                }
                continue
            }
            entries += Entry(line, pendingTitle, pendingArtist)
            pendingTitle = null
            pendingArtist = null
        }
        return Parsed(playlistTitle, entries)
    }

    internal fun parsePls(content: String): Parsed {
        var playlistTitle: String? = null
        val files = HashMap<Int, String>()
        val titles = HashMap<Int, String>()
        for (rawLine in content.lineSequence()) {
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith("#") || line.startsWith(";") || line.startsWith("[")) continue
            val separator = line.indexOf('=')
            if (separator <= 0) continue
            val key = line.substring(0, separator).trim()
            val value = line.substring(separator + 1).trim()
            if (value.isEmpty()) continue
            when {
                key.equals("PlaylistName", ignoreCase = true) || key.equals("X-GNOME-Title", ignoreCase = true) ->
                    playlistTitle = value

                key.startsWith("File", ignoreCase = true) -> key.substring(4).toIntOrNull()?.let { files[it] = value }

                key.startsWith("Title", ignoreCase = true) -> key.substring(5).toIntOrNull()?.let { titles[it] = value }
            }
        }
        val entries = files.entries.sortedBy { it.key }.map { (idx, loc) ->
            val rawTitle = titles[idx]
            val sep = rawTitle?.indexOf(" - ") ?: -1
            val artist = if (sep > 0) rawTitle?.substring(0, sep)?.trim()?.takeIf { it.isNotEmpty() } else null
            val title = if (sep > 0) rawTitle?.substring(sep + 3)?.trim()?.takeIf { it.isNotEmpty() } else rawTitle
            Entry(loc, title, artist)
        }
        return Parsed(playlistTitle, entries)
    }

    internal fun parseXspf(content: String): Parsed {
        val playlistTitle = xmlTag(content.substringBefore("<trackList", content), "title")
        val entries = Regex("""(?is)<track\b[^>]*>(.*?)</track>""").findAll(content).mapNotNull { match ->
            val body = match.groupValues[1]
            val location = xmlTag(body, "location") ?: return@mapNotNull null
            Entry(location, xmlTag(body, "title"), xmlTag(body, "creator"))
        }.toList()
        return Parsed(playlistTitle, entries)
    }

    internal fun parseWpl(content: String): Parsed {
        val playlistTitle = xmlTag(content.substringBefore("</head>", ""), "title")
        val mediaTag = Regex("""(?is)<media\b[^>]*\bsrc\s*=\s*(?:"([^"]+)"|'([^']+)')""")
        val entries = mediaTag.findAll(content).mapNotNull { match ->
            val path = xmlEntities(match.groupValues[1].ifEmpty { match.groupValues[2] }).trim()
            path.takeIf { it.isNotEmpty() }?.let { Entry(it) }
        }.toList()
        return Parsed(playlistTitle, entries)
    }

    /** A file that holds several tracks is listed once: Ghostly plays files, not parts of them. */
    internal fun parseCue(content: String): Parsed {
        var albumTitle: String? = null
        var albumPerformer: String? = null
        var inTrack = false
        var trackTitle: String? = null
        var trackPerformer: String? = null
        var file: String? = null
        val entries = mutableListOf<Entry>()
        val seen = HashSet<String>()

        fun flush() {
            val f = file
            if (inTrack && f != null && seen.add(f.lowercase(Locale.ROOT))) {
                entries += Entry(f, trackTitle, trackPerformer ?: albumPerformer)
            }
            inTrack = false
            trackTitle = null
            trackPerformer = null
        }
        for (rawLine in content.lineSequence()) {
            val line = rawLine.trim()
            when {
                line.startsWith("FILE ", ignoreCase = true) -> {
                    flush()
                    file = cueFileTarget(line)
                }

                line.startsWith("TRACK ", ignoreCase = true) -> {
                    flush()
                    inTrack = line.split(Regex("""\s+""")).getOrNull(2).equals("AUDIO", ignoreCase = true)
                }

                line.startsWith("TITLE ", ignoreCase = true) -> {
                    val v = unquote(line.substring(6))
                    if (inTrack) {
                        trackTitle = v
                    } else if (albumTitle == null) {
                        albumTitle = v
                    }
                }

                line.startsWith("PERFORMER ", ignoreCase = true) -> {
                    val v = unquote(line.substring(10))
                    if (inTrack) {
                        trackPerformer = v
                    } else if (albumPerformer == null) {
                        albumPerformer = v
                    }
                }
            }
        }
        flush()
        return Parsed(albumTitle, entries)
    }

    private fun cueFileTarget(line: String): String? {
        val rest = line.substring(5).trim()
        if (rest.startsWith('"')) {
            val end = rest.indexOf('"', 1)
            if (end > 1) return rest.substring(1, end).trim()
        }
        return rest.substringBeforeLast(' ').trim().takeIf { it.isNotEmpty() }
    }

    private fun unquote(raw: String): String? = raw.trim().removeSurrounding("\"").trim().takeIf { it.isNotEmpty() }

    private fun xmlTag(xml: String, tag: String): String? {
        val match = Regex("""(?is)<$tag\b[^>]*>(.*?)</$tag>""").find(xml) ?: return null
        return xmlEntities(match.groupValues[1]).trim().takeIf { it.isNotEmpty() }
    }

    private fun xmlEntities(raw: String): String = raw
        .replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&apos;", "'")
        .replace(Regex("""&#x([0-9a-fA-F]+);""")) { match ->
            match.groupValues[1].toIntOrNull(16)?.takeIf { Character.isValidCodePoint(it) }?.let {
                String(Character.toChars(it))
            }
                ?: match.value
        }
        .replace(Regex("""&#(\d+);""")) { match ->
            match.groupValues[1].toIntOrNull()?.takeIf { Character.isValidCodePoint(it) }?.let {
                String(Character.toChars(it))
            }
                ?: match.value
        }
        .replace("&amp;", "&")

    /** Lower case with forward slashes. */
    private fun normalize(raw: String): String {
        var path = raw.trim()
        if (path.startsWith("file://", ignoreCase = true)) {
            path = path.substring(7)
            path = runCatching { URLDecoder.decode(path.replace("+", "%2B"), "UTF-8") }.getOrDefault(path)
        }
        return path.replace('\\', '/').lowercase(Locale.ROOT)
    }

    private fun segments(path: String): List<String> =
        path.split('/').filter { it.isNotEmpty() && it != "." && it != ".." }

    /**
     * The library's songs for [parsed]'s entries, in order. A song is found by the end of its path,
     * then its file name, then its title and artist; a key two songs share finds neither.
     */
    fun match(parsed: Parsed, library: List<Song>, fileName: String): Match {
        val bySuffix3 = HashMap<String, Song?>()
        val bySuffix2 = HashMap<String, Song?>()
        val byName = HashMap<String, Song?>()
        val byTitleArtist = HashMap<String, Song?>()
        val byTitle = HashMap<String, Song?>()

        fun put(map: HashMap<String, Song?>, key: String, song: Song) {
            if (!map.containsKey(key)) {
                map[key] = song
            } else if (map[key]?.id != song.id) {
                map[key] = null
            }
        }
        for (song in library) {
            val segs = segments(normalize("${song.folder}/${song.fileName}"))
            if (song.fileName.isNotEmpty() && segs.isNotEmpty()) {
                if (segs.size >= 3) put(bySuffix3, segs.takeLast(3).joinToString("/"), song)
                if (segs.size >= 2) put(bySuffix2, segs.takeLast(2).joinToString("/"), song)
                put(byName, segs.last(), song)
            }
            val title = song.title.trim().lowercase(Locale.ROOT)
            val artist = song.artist.trim().lowercase(Locale.ROOT)
            if (title.isNotEmpty()) {
                put(byTitleArtist, "$title|$artist", song)
                put(byTitle, title, song)
            }
        }
        val found = parsed.entries.mapNotNull { entry ->
            val segs = segments(normalize(entry.location))
            (if (segs.size >= 3) bySuffix3[segs.takeLast(3).joinToString("/")] else null)
                ?: (if (segs.size >= 2) bySuffix2[segs.takeLast(2).joinToString("/")] else null)
                ?: segs.lastOrNull()?.let { byName[it] }
                ?: run {
                    val title = entry.title?.trim()?.lowercase(Locale.ROOT).orEmpty()
                    val artist = entry.artist?.trim()?.lowercase(Locale.ROOT).orEmpty()
                    when {
                        title.isEmpty() -> null
                        artist.isNotEmpty() -> byTitleArtist["$title|$artist"] ?: byTitle[title]
                        else -> byTitle[title]
                    }
                }
        }
        val title = parsed.title?.takeIf { it.isNotBlank() }
            ?: fileName.substringBeforeLast('.').takeIf { it.isNotBlank() }
            ?: "Imported playlist"
        return Match(title, found, parsed.entries.size)
    }

    /** Null if the file can't be read. */
    suspend fun import(context: Context, uri: Uri, library: List<Song>): Match? = withContext(Dispatchers.IO) {
        val name = runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/') ?: "playlist"
        val bytes = runCatching {
            context.contentResolver.openInputStream(uri)?.use { input ->
                val out = ByteArrayOutputStream()
                val buf = ByteArray(8192)
                while (true) {
                    val bytesRead = input.read(buf)
                    if (bytesRead < 0) break
                    if (out.size() + bytesRead > MAX_BYTES) return@use null
                    out.write(buf, 0, bytesRead)
                }
                out.toByteArray()
            }
        }.getOrNull() ?: return@withContext null
        match(parse(decode(bytes), name), library, name)
    }

    /** UTF-16 with a byte-order mark, UTF-8, or else the old Windows code page. */
    internal fun decode(bytes: ByteArray): String {
        if (bytes.size >= 2) {
            val b0 = bytes[0].toInt() and 0xFF
            val b1 = bytes[1].toInt() and 0xFF
            if (b0 == 0xFF && b1 == 0xFE) return String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
            if (b0 == 0xFE && b1 == 0xFF) return String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
        }
        val decoder = Charsets.UTF_8.newDecoder()
        return runCatching { decoder.decode(ByteBuffer.wrap(bytes)).toString() }
            .getOrElse { String(bytes, charset("windows-1252")) }
    }

    /** Writes each song's full path after its `#EXTINF` line. */
    fun formatM3u8(songs: List<Song>, paths: Map<Long, String>): String = buildString {
        append("#EXTM3U\n")
        for (song in songs) {
            val location = paths[song.id] ?: continue
            val artist = song.artist.replace('\n', ' ').replace('\r', ' ').trim()
            val title = song.title.replace('\n', ' ').replace('\r', ' ').trim()
            append("#EXTINF:").append(song.durationMs / 1000).append(',')
            append(artist).append(" - ").append(title).append('\n')
            append(location.replace('\n', ' ').replace('\r', ' ')).append('\n')
        }
    }

    suspend fun export(context: Context, uri: Uri, songs: List<Song>): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val text = formatM3u8(songs, paths(context, songs))
            context.contentResolver.openOutputStream(uri, "wt")?.use {
                it.write(text.toByteArray(Charsets.UTF_8))
                true
            }
                ?: false
        }.getOrDefault(false)
    }

    /** MediaStore's full path, or failing that the shared storage's usual root plus the folder and file name. */
    @Suppress("DEPRECATION")
    private fun paths(context: Context, songs: List<Song>): Map<Long, String> {
        val out = HashMap<Long, String>()
        songs.map { it.id }.chunked(500).forEach { chunk ->
            runCatching {
                context.contentResolver.query(
                    MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                    arrayOf(MediaStore.Audio.Media._ID, MediaStore.Audio.Media.DATA),
                    "${MediaStore.Audio.Media._ID} IN (${chunk.joinToString(",")})",
                    null,
                    null,
                )?.use { cursor ->
                    while (cursor.moveToNext()) {
                        cursor.getString(1)?.takeIf { it.isNotBlank() }?.let {
                            out[cursor.getLong(0)] = it
                        }
                    }
                }
            }
        }
        for (song in songs) {
            if (song.id in out || song.fileName.isEmpty()) continue
            out[song.id] = if (Build.VERSION.SDK_INT >= 29) {
                "/storage/emulated/0/${song.folder}/${song.fileName}"
            } else {
                "${song.folder}/${song.fileName}"
            }
        }
        return out
    }
}
