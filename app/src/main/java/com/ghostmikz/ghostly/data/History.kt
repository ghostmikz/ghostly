package com.ghostmikz.ghostly.data

import android.content.Context
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject

/** What was played and when, plus starred songs. */
object History {
    data class Stats(val count: Int, val lastPlayed: Long)

    private lateinit var file: File
    private val _stats = MutableStateFlow<Map<Long, Stats>>(emptyMap())
    val stats: StateFlow<Map<Long, Stats>> = _stats
    private val _favorites = MutableStateFlow<Set<Long>>(emptySet())
    val favorites: StateFlow<Set<Long>> = _favorites

    @Synchronized
    fun init(context: Context) {
        if (::file.isInitialized) return
        file = File(context.filesDir, "history.json")
        val text = SafeFiles.read(file) ?: return
        val ok = runCatching {
            val root = JSONObject(text)
            val plays = root.getJSONObject("plays")
            _stats.value = plays.keys().asSequence().associate { k ->
                val json = plays.getJSONObject(k)
                k.toLong() to Stats(json.getInt("c"), json.getLong("t"))
            }
            val fav = root.getJSONArray("favorites")
            _favorites.value = (0 until fav.length()).map { fav.getLong(it) }.toSet()
        }.isSuccess
        if (!ok) SafeFiles.setAside(file)
    }

    /** Marks a song as the most recent, though it isn't a play yet ([countPlay]). */
    fun touch(songId: Long) {
        val old = _stats.value[songId]
        _stats.value = _stats.value + (songId to Stats(old?.count ?: 0, System.currentTimeMillis()))
        save()
    }

    /** Uses the same rule as Replay and the scrobbler, so a quick skip never counts. */
    fun countPlay(songId: Long) {
        val old = _stats.value[songId]
        _stats.value =
            _stats.value + (songId to Stats((old?.count ?: 0) + 1, old?.lastPlayed ?: System.currentTimeMillis()))
        save()
    }

    /** Most played first, leaving out songs without a play. */
    fun mostPlayed(stats: Map<Long, Stats> = _stats.value): List<Long> =
        stats.entries.filter { it.value.count > 0 }.sortedByDescending { it.value.count }.map { it.key }

    /** Likes live in the Liked playlist. */
    fun toggleFavorite(songId: Long) {
        Playlists.toggleLike(songId)
    }

    /** Set by [Playlists] whenever Liked changes. */
    internal fun setFavorites(ids: Set<Long>) {
        _favorites.value = ids
        save()
    }

    fun clearHistory() {
        _stats.value = emptyMap()
        save()
    }

    fun clearFavorites() = Playlists.clearLiked()

    /** History and favorites, for "Export data". */
    fun exportJson(): JSONObject {
        val plays = JSONObject()
        _stats.value.forEach { (id, s) ->
            plays.put(id.toString(), JSONObject().put("c", s.count).put("t", s.lastPlayed))
        }
        return JSONObject().put("plays", plays).put("favorites", JSONArray(_favorites.value.toList()))
    }

    /** Moves songs to their new ids ([SongKeys]). Two old ids landing on one song add their plays together. */
    fun remap(moves: Map<Long, Long>) {
        val merged = HashMap<Long, Stats>()
        _stats.value.forEach { (id, s) ->
            val to = moves[id] ?: id
            val had = merged[to]
            merged[to] = if (had == null) s else Stats(had.count + s.count, maxOf(had.lastPlayed, s.lastPlayed))
        }
        _stats.value = merged
        save()
    }

    /** An export's history, read and checked but not applied yet. */
    class Import internal constructor(internal val plays: Map<Long, Stats>, internal val favorites: List<Long>)

    /** Reads [root] without changing anything; throws if it isn't a valid history. */
    fun parseImport(root: JSONObject): Import {
        val plays = root.optJSONObject("plays") ?: JSONObject()
        val stats = plays.keys().asSequence().associate { k ->
            val json = plays.getJSONObject(k)
            k.toLong() to Stats(json.getInt("c"), json.getLong("t"))
        }
        val fav = root.optJSONArray("favorites") ?: JSONArray()
        return Import(stats, (0 until fav.length()).map { fav.getLong(it) })
    }

    /** Likes are only taken from here when the backup has no playlists of its own. */
    fun applyImport(data: Import, likesFromHere: Boolean = true) {
        _stats.value = data.plays
        save()
        if (likesFromHere) Playlists.replaceLiked(data.favorites)
    }

    @Synchronized
    private fun save() {
        if (!::file.isInitialized) return
        SafeFiles.write(file, exportJson().toString())
    }
}
