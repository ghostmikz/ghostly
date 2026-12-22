package com.ghostmikz.ghostly.data

import android.content.Context
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject

/**
 * [LIKED_ID] is always there and always first. Ported from BitChord's OfflinePlaylist
 * (https://github.com/kushagrasinghx/BitChord, GPLv3).
 */
data class Playlist(
    val id: String,
    val title: String,
    /** In the order they were added; Liked has the newest first. */
    val songIds: List<Long>,
) {
    val isLiked: Boolean get() = id == Playlists.LIKED_ID
}

/**
 * In memory as a StateFlow, on disk as one JSON file. A like lives in the Liked playlist;
 * [History.favorites] mirrors it for the rest of the app.
 */
object Playlists {
    const val LIKED_ID = "liked"
    private lateinit var file: File
    private val lock = Any()
    private val _playlists = MutableStateFlow<List<Playlist>>(emptyList())
    val playlists: StateFlow<List<Playlist>> = _playlists

    @Synchronized
    fun init(context: Context) {
        if (::file.isInitialized) return
        file = File(context.filesDir, "playlists.json")
        History.init(context)
        val text = SafeFiles.read(file)
        val loaded = text?.let { runCatching { parse(JSONObject(it)) }.getOrNull() }
        // A file that exists but can't be read is set aside, never overwritten.
        if (text != null && loaded == null) SafeFiles.setAside(file)
        // First run after playlists arrived: the old favourites become Liked.
        publish(loaded ?: listOf(Playlist(LIKED_ID, "Liked", History.favorites.value.toList())))
        if (loaded == null) save()
    }

    fun get(id: String): Playlist? = _playlists.value.firstOrNull { it.id == id }

    fun isLiked(songId: Long): Boolean = songId in History.favorites.value

    /** Returns whether the song is liked now. */
    fun toggleLike(songId: Long): Boolean {
        var now = false
        mutate { list ->
            now = songId !in History.favorites.value
            list.map { playlist ->
                if (!playlist.isLiked) {
                    playlist
                } else {
                    playlist.copy(
                        songIds = if (now) {
                            listOf(songId) + playlist.songIds.filterNot { it == songId }
                        } else {
                            playlist.songIds.filterNot {
                                it == songId
                            }
                        },
                    )
                }
            }
        }
        return now
    }

    fun create(title: String, songIds: List<Long> = emptyList()): Playlist {
        val playlist = Playlist("p" + System.currentTimeMillis().toString(36), title.trim(), songIds.distinct())
        mutate { it + playlist }
        return playlist
    }

    class AddResult(val added: Int, val alreadyThere: Int)

    /** Adds each song at most once per playlist. */
    fun add(ids: Collection<String>, songIds: List<Long>): AddResult {
        val incoming = songIds.distinct()
        var added = 0
        var already = 0
        mutate { list ->
            list.map { playlist ->
                if (playlist.id !in ids) return@map playlist
                val known = playlist.songIds.toHashSet()
                val fresh = incoming.filter { known.add(it) }
                if (fresh.isEmpty()) {
                    already++
                    return@map playlist
                }
                added++
                // Liked keeps its newest first.
                playlist.copy(songIds = if (playlist.isLiked) fresh + playlist.songIds else playlist.songIds + fresh)
            }
        }
        return AddResult(added, already)
    }

    /**
     * Reorders a playlist by the [songIds] the reorder page showed. Songs that aren't on the phone keep
     * their own places.
     */
    fun setOrder(id: String, songIds: List<Long>) = mutate { list ->
        list.map { playlist ->
            if (playlist.id != id) {
                playlist
            } else {
                val shown = songIds.toHashSet()
                val inPlaylist = playlist.songIds.toHashSet()
                val next = songIds.filter { it in inPlaylist }.iterator()
                playlist.copy(
                    songIds = playlist.songIds.map { id ->
                        if (id in shown &&
                            next.hasNext()
                        ) {
                            next.next()
                        } else {
                            id
                        }
                    }.distinct(),
                )
            }
        }
    }

    fun remove(id: String, songId: Long) = mutate { list ->
        list.map { if (it.id == id) it.copy(songIds = it.songIds.filterNot { existing -> existing == songId }) else it }
    }

    /** Liked can't be renamed or deleted. */
    fun rename(id: String, title: String) {
        if (id == LIKED_ID || title.isBlank()) return
        mutate { list -> list.map { if (it.id == id) it.copy(title = title.trim()) else it } }
    }

    fun delete(id: String) {
        if (id == LIKED_ID) return
        mutate { list -> list.filterNot { it.id == id } }
    }

    /** For an import of likes without playlists. */
    fun replaceLiked(songIds: List<Long>) =
        mutate { list -> list.map { if (it.isLiked) it.copy(songIds = songIds.distinct()) else it } }

    fun clearLiked() = mutate { list -> list.map { if (it.isLiked) it.copy(songIds = emptyList()) else it } }

    fun exportJson(): JSONObject = toJson(_playlists.value)

    /** Moves songs to their new ids ([SongKeys]). */
    fun remap(moves: Map<Long, Long>) = mutate { list ->
        list.map { playlist -> playlist.copy(songIds = playlist.songIds.map { moves[it] ?: it }.distinct()) }
    }

    /** Reads an export's playlists without changing anything. */
    fun parseImport(json: JSONObject): List<Playlist> = parse(json)

    fun applyImport(list: List<Playlist>) {
        synchronized(lock) {
            publish(list)
            save()
        }
    }

    private inline fun mutate(change: (List<Playlist>) -> List<Playlist>) {
        synchronized(lock) {
            publish(change(_playlists.value))
            save()
        }
    }

    /** Sets the list and the liked set together, Liked pinned first. */
    private fun publish(list: List<Playlist>) {
        val liked = list.firstOrNull { it.isLiked } ?: Playlist(LIKED_ID, "Liked", emptyList())
        _playlists.value = listOf(liked) + list.filterNot { it.isLiked }
        History.setFavorites(liked.songIds.toSet())
    }

    private fun save() = SafeFiles.write(file, toJson(_playlists.value).toString())

    private fun toJson(list: List<Playlist>) = JSONObject().put(
        "playlists",
        JSONArray().apply {
            list.forEach { playlist ->
                put(
                    JSONObject().put("id", playlist.id).put("title", playlist.title).put(
                        "songs",
                        JSONArray(playlist.songIds),
                    ),
                )
            }
        },
    )

    private fun parse(json: JSONObject): List<Playlist> {
        val arr = json.optJSONArray("playlists") ?: JSONArray()
        // One bad entry is skipped rather than losing every playlist. A song listed twice is kept once,
        // since the pages key their rows by song id.
        return (0 until arr.length()).mapNotNull { i ->
            runCatching {
                val entry = arr.getJSONObject(i)
                val songs = entry.optJSONArray("songs") ?: JSONArray()
                Playlist(
                    entry.getString("id"),
                    entry.optString("title", "Playlist"),
                    (0 until songs.length()).mapNotNull { songs.optLong(it, -1).takeIf { id -> id >= 0 } }.distinct(),
                )
            }.getOrNull()
        }.distinctBy { it.id }
    }
}
