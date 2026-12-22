package com.ghostmikz.ghostly.data

import android.content.Context
import com.ghostmikz.ghostly.data.stats.ListeningStats
import java.io.File
import java.util.Locale
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * What each stored song id actually is: its title, artist, length and file. MediaStore ids only
 * mean something on the phone that made them, so after a restore, an import or a rebuilt media
 * list, [reconcile] finds each song again and moves everything onto its new id.
 */
object SongKeys {
    private const val LENGTH_SLACK_S = 2L
    private lateinit var file: File

    @Volatile private var keys: Map<Long, Known> = emptyMap()
    private val running = Mutex()

    /** A song's [key] ([keyOf]) and, once confirmed, its file ([fileOf]). */
    data class Known(val key: String, val file: String? = null)

    /** [all] is for playlists, history and Replay; [sameFile] for hidden songs. */
    class Moves(val all: Map<Long, Long>, val sameFile: Map<Long, Long>)

    @Synchronized
    fun init(context: Context) {
        if (::file.isInitialized) return
        file = File(context.filesDir, "song_keys.json")
        val text = SafeFiles.read(file) ?: return
        val parsed = runCatching { parse(JSONObject(text)) }.getOrNull()
        if (parsed == null) SafeFiles.setAside(file) else keys = parsed
    }

    /** Title, artist and length in seconds: the same file reads the same on any phone. */
    fun keyOf(song: Song): String = "${loose(song.title)}|${loose(song.artist)}|${song.durationMs / 1000}"

    /** Tells a retagged song from a different one. */
    fun fileOf(song: Song): String? = song.fileName.takeIf { it.isNotEmpty() }?.let { "${song.folder}/$it" }

    private fun titleArtist(key: String): String = key.substringBeforeLast('|')

    private val spaces = Regex("\\s+")

    private fun loose(text: String) = text.trim().lowercase(Locale.ROOT).replace(spaces, " ")

    /**
     * Matches the stored songs against the phone's [songs] (scanned here when not given) and moves
     * everything that points at a song whose id changed. Call whenever the library is read, and after
     * an import.
     */
    suspend fun reconcile(context: Context, songs: List<Song>? = null): Unit = withContext(Dispatchers.Default) {
        if (!::file.isInitialized) return@withContext
        val all = songs ?: runCatching { MusicRepository.scan(context) }.getOrNull() ?: return@withContext
        if (all.isEmpty()) return@withContext
        running.withLock {
            val before = keys
            val moves = movesFor(before, all)
            if (moves.all.isNotEmpty()) {
                withContext(Dispatchers.Main) {
                    Playlists.remap(moves.all)
                    History.remap(moves.all)
                }
                ListeningStats.remap(moves.all, all.associateBy { it.id })
            }
            if (moves.sameFile.isNotEmpty()) withContext(Dispatchers.Main) { Prefs.remapHidden(moves.sameFile) }
            val referenced = Playlists.playlists.value.flatMap { it.songIds }.toSet() +
                History.stats.value.keys + Prefs.hiddenSongs.value + ListeningStats.trackIds()
            val next = nextKeys(before, moves.all, all, referenced)
            // An import that landed meanwhile wins; it reconciles after itself.
            synchronized(this@SongKeys) {
                if (keys === before && next != before) {
                    keys = next
                    save()
                }
            }
        }
    }

    /** Which stored ids now belong to another song id. An id whose file or song is still there is left alone. */
    internal fun movesFor(known: Map<Long, Known>, songs: List<Song>): Moves {
        val byId = songs.associateBy { it.id }
        val songKey = songs.associate { it.id to keyOf(it) }
        val byFile = songs.mapNotNull { song -> fileOf(song)?.let { it to song } }.groupBy({ it.first }, { it.second })
        val byKey = songs.groupBy { songKey.getValue(it.id) }
        val byTitleArtist = songs.groupBy { titleArtist(songKey.getValue(it.id)) }
        val all = HashMap<Long, Long>()
        val sameFile = HashMap<Long, Long>()
        known.forEach { (id, k) ->
            val here = byId[id]
            // Still the same file (retagged, maybe) or the same song.
            if (here != null && (songKey[id] == k.key || (k.file != null && fileOf(here) == k.file))) return@forEach
            // The same file under a new id first, then exactly that song, then the only song with its title and
            // artist within two seconds of its length: a re-encode can differ a little, a live take differs
            // more.
            val seconds = k.key.substringAfterLast('|').toLongOrNull()
            val fileMatch = k.file?.let { byFile[it]?.singleOrNull() }
            val found = fileMatch
                ?: byKey[k.key]?.firstOrNull()
                ?: seconds?.let { length ->
                    byTitleArtist[titleArtist(k.key)]
                        ?.filter { abs(it.durationMs / 1000 - length) <= LENGTH_SLACK_S }
                        ?.singleOrNull()
                }
            if (found != null && found.id != id) {
                all[id] = found.id
                if (found === fileMatch) sameFile[id] = found.id
            }
        }
        return Moves(all, sameFile)
    }

    /**
     * What to remember after [moves]. A stored key follows its song to the new id. One that wasn't
     * found is kept, since the scanner may not have reached the song yet. A song still in its own file
     * takes its current tags.
     */
    internal fun nextKeys(
        known: Map<Long, Known>,
        moves: Map<Long, Long>,
        songs: List<Song>,
        referenced: Set<Long>,
    ): Map<Long, Known> {
        val next = HashMap<Long, Known>()
        known.forEach { (id, k) -> if (id !in moves) next[id] = k }
        known.forEach { (id, k) -> moves[id]?.let { next[it] = k } }
        val byId = songs.associateBy { it.id }
        referenced.forEach { id ->
            val song = byId[id] ?: return@forEach
            val now = Known(keyOf(song), fileOf(song))
            val had = next[id]
            next[id] = when {
                had == null -> now
                had.key == now.key -> had.copy(file = now.file ?: had.file)
                had.file != null && had.file == now.file -> now
                else -> had
            }
        }
        return next.filterKeys { it in referenced }
    }

    fun exportJson(): JSONObject = toJson(keys)

    /** Reads an export's keys without changing anything. */
    fun parseImport(json: JSONObject): Map<Long, Known> = parse(json)

    /** For putting back if an import fails part way. */
    fun snapshot(): Map<Long, Known> = keys

    @Synchronized
    fun applyImport(imported: Map<Long, Known>) {
        keys = imported
        save()
    }

    private fun save() = SafeFiles.write(file, toJson(keys).toString())

    private fun toJson(map: Map<Long, Known>) = JSONObject().apply {
        map.forEach { (id, k) ->
            put(id.toString(), JSONObject().put("k", k.key).apply { k.file?.let { put("f", it) } })
        }
    }

    /** Each id as {"k": key, "f": file}; older exports hold the key alone. */
    private fun parse(json: JSONObject): Map<Long, Known> = json.keys().asSequence().mapNotNull { name ->
        val id = name.toLongOrNull() ?: return@mapNotNull null
        val known = when (val v = json.opt(name)) {
            is JSONObject -> v.optString("k").takeIf { it.isNotEmpty() }
                ?.let { Known(it, v.optString("f").takeIf { fileName -> fileName.isNotEmpty() }) }

            is String -> v.takeIf { it.isNotEmpty() }?.let { Known(it) }

            else -> null
        }
        known?.let { id to it }
    }.toMap()
}
