package com.ghostmikz.ghostly.lyrics

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.util.Log
import com.ghostmikz.ghostly.data.Prefs
import com.ghostmikz.ghostly.data.Song
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * The lyrics for a song on this phone: a `.lrc` file of the same name beside it, or failing that
 * the ones inside the file ([EmbeddedLyrics]). Android 11 and up only lets a music app read music
 * files, so there the `.lrc` comes from the folder granted in Settings ([Prefs.lyricsFolder]).
 */
object LocalLyrics {
    private const val TAG = "GhostlyLyrics"

    /** Anything bigger isn't lyrics. */
    private const val MAX_LRC_BYTES = 1L shl 20

    /** Where a `.lrc` sits under the volume (lower-case, no extension), and how to open it. */
    private class LrcFile(val path: String, val uri: Uri)

    /** By lower-case base name, built once per granted folder. */
    @Volatile private var index: Pair<String, Map<String, List<LrcFile>>>? = null

    /** Bumped by [forget], so a scan that finishes after it doesn't put the old list back. */
    @Volatile private var generation = 0

    /** One scan at a time: songs skipped through quickly wait for it. */
    private val scanning = Mutex()

    /** Null when the song has none. */
    suspend fun forSong(context: Context, song: Song): List<LyricLine>? = withContext(Dispatchers.IO) {
        val raw = runCatching { sidecar(context, song) }
            .onFailure { Log.d(TAG, "no .lrc for ${song.id}: ${it.message}") }
            .getOrNull()
            ?: runCatching { EmbeddedLyrics.read(context, song.uri) }.getOrNull()
            ?: return@withContext null
        linesOf(raw)
    }

    /** Call after a rescan or a new folder. */
    fun forget() {
        generation++
        index = null
    }

    /** Timed LRC where there are timestamps; otherwise plain text, every line at 0:00. */
    internal fun linesOf(raw: String): List<LyricLine>? {
        val synced = LrcParser.parseLrc(raw).takeIf { lines -> lines.any { it.text.isNotBlank() } }
        if (synced != null) return synced.withBackgroundVocals()
        val plain = raw.lineSequence()
            .map { it.trim() }
            // Header tags ([ar:], [ti:], ...) in a file with no timed lines.
            .filterNot { it.startsWith("[") && it.endsWith("]") && ':' in it }
            .toList()
            .dropWhile { it.isEmpty() }
            .dropLastWhile { it.isEmpty() }
        if (plain.none { it.isNotEmpty() }) return null
        return plain.map { LyricLine(0L, it) }
    }

    private suspend fun sidecar(context: Context, song: Song): String? {
        val name = displayName(context, song) ?: return null
        val base = name.substringBeforeLast('.', name)
        // Directly beside the song, where the system allows it.
        filePath(context, song)?.let { path ->
            val lrc = File(File(path).parentFile, "$base.lrc")
            if (lrc.canRead() && lrc.length() in 1..MAX_LRC_BYTES) {
                runCatching { return lrc.readText() }
            }
        }
        val tree = Prefs.lyricsFolder.value.takeIf { it.isNotEmpty() } ?: return null
        val candidates = indexFor(context, tree)[base.lowercase()] ?: return null
        // Matched on the end of the path, since every album can have its own "01 Intro" and the two paths
        // have different roots. A name alone only counts when it is unique.
        val songPath = (song.folder.trimEnd('/') + "/" + base).trimStart('/').lowercase()
        val uri = candidates.firstOrNull { songPath.endsWith(it.path) || it.path.endsWith(songPath) }?.uri
            ?: candidates.singleOrNull()?.uri
            ?: return null
        return context.contentResolver.openInputStream(uri)?.use { input ->
            val bytes = input.readNBytesCompat(MAX_LRC_BYTES.toInt())
            String(bytes, Charsets.UTF_8)
        }
    }

    private fun displayName(context: Context, song: Song): String? {
        val columns = arrayOf(MediaStore.Audio.Media.DISPLAY_NAME)
        return context.contentResolver.query(song.uri, columns, null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }
    }

    @Suppress("DEPRECATION")
    private fun filePath(context: Context, song: Song): String? =
        context.contentResolver.query(song.uri, arrayOf(MediaStore.Audio.Media.DATA), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }

    /** Walked once and kept. */
    private suspend fun indexFor(context: Context, tree: String): Map<String, List<LrcFile>> = scanning.withLock {
        index?.takeIf { it.first == tree }?.let { return@withLock it.second }
        val startedAt = generation
        val treeUri = Uri.parse(tree)
        val found = HashMap<String, MutableList<LrcFile>>()
        val pending = ArrayDeque<String>().apply { add(DocumentsContract.getTreeDocumentId(treeUri)) }
        val columns = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
        )
        var visited = 0
        while (pending.isNotEmpty() && visited < MAX_FOLDERS) {
            // The song changed and nobody wants this answer any more.
            currentCoroutineContext().ensureActive()
            val parent = pending.removeFirst()
            visited++
            val children = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parent)
            runCatching {
                context.contentResolver.query(children, columns, null, null, null)?.use { cursor ->
                    while (cursor.moveToNext()) {
                        val id = cursor.getString(0)
                        val name = cursor.getString(1) ?: continue
                        if (cursor.getString(2) == DocumentsContract.Document.MIME_TYPE_DIR) {
                            pending.add(id)
                        } else if (name.endsWith(".lrc", ignoreCase = true)) {
                            // A storage document's id is volume:path.
                            val path = id.substringAfter(':').dropLast(4).trimStart('/').lowercase()
                            found.getOrPut(name.dropLast(4).lowercase()) { mutableListOf() }
                                .add(LrcFile(path, DocumentsContract.buildDocumentUriUsingTree(treeUri, id)))
                        }
                    }
                }
            }
        }
        if (generation == startedAt) index = tree to found
        found
    }

    /** Keeps a scan of a huge granted folder from running forever. */
    private const val MAX_FOLDERS = 2_000

    private fun InputStream.readNBytesCompat(max: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (out.size() < max) {
            val bytesRead = read(buffer, 0, minOf(buffer.size, max - out.size()))
            if (bytesRead <= 0) break
            out.write(buffer, 0, bytesRead)
        }
        return out.toByteArray()
    }
}
