package com.ghostmikz.ghostly.lastfm

import android.content.Context
import android.util.Log
import com.ghostmikz.ghostly.data.SafeFiles
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject

/**
 * Scrobbles that haven't reached Last.fm yet. Each one is saved first, then sent; one that can't be
 * sent waits for the next scrobble, the internet coming back, or the app starting.
 */
object ScrobbleQueue {
    data class Pending(
        val artist: String,
        val track: String,
        val album: String?,
        /** Seconds; 0 when unknown. */
        val duration: Int,
        /** In seconds since 1970. */
        val timestamp: Long,
    )

    /** Last.fm ignores scrobbles older than two weeks. */
    private const val MAX_AGE_S = 13L * 24 * 60 * 60

    /** About a week of nonstop listening; past it, the oldest go first. */
    private const val MAX_WAITING = 3_000

    /** Invalid parameters and invalid resource: these scrobbles will never be taken. */
    private val REJECTED = setOf(6, 7)

    private const val TAG = "ScrobbleQueue"

    private var file: File? = null
    private val _waiting = MutableStateFlow<List<Pending>>(emptyList())

    /** For Settings to show. */
    val waiting: StateFlow<List<Pending>> = _waiting
    private val sending = Mutex()

    @Synchronized
    fun init(context: Context) {
        if (file != null) return
        val queueFile = File(context.filesDir, "scrobble_queue.json")
        file = queueFile
        val text = SafeFiles.read(queueFile) ?: return
        val parsed = runCatching { parse(text) }.getOrNull()
        if (parsed == null) SafeFiles.setAside(queueFile) else _waiting.value = parsed
    }

    @Synchronized
    fun add(entry: Pending) {
        _waiting.value = (_waiting.value + entry).takeLast(MAX_WAITING)
        save()
    }

    /** Waiting scrobbles must not go to the next account that signs in. */
    @Synchronized
    fun clear() {
        _waiting.value = emptyList()
        save()
    }

    /**
     * Sends what is waiting, oldest first, until a send fails for a reason that may pass. A batch
     * rejected as invalid is retried one by one, so one bad scrobble can't take the others with it.
     * [nowS] is in seconds.
     */
    suspend fun flush(
        nowS: Long = System.currentTimeMillis() / 1000,
        send: suspend (List<Pending>) -> Result<*> = { LastFM.scrobbleBatch(it) },
    ) = sending.withLock {
        dropStale(nowS)
        // How many more go one at a time, after a refused batch.
        var single = 0
        while (true) {
            val batch = _waiting.value.take(if (single > 0) 1 else LastFM.MAX_BATCH)
            if (batch.isEmpty()) return@withLock
            val result = send(batch)
            val error = result.exceptionOrNull()
            when {
                error == null -> {
                    remove(batch)
                    if (single > 0) single--
                }

                error is CancellationException -> throw error

                error is LastFM.LastFmException && error.code in REJECTED ->
                    if (single == 0 && batch.size > 1) {
                        single = batch.size
                    } else {
                        Log.w(TAG, "Last.fm refused a scrobble of ${batch[0].track}: ${error.message}")
                        remove(batch)
                        if (single > 0) single--
                    }

                else -> {
                    Log.d(TAG, "${_waiting.value.size} scrobbles wait for the next try: ${error.message}")
                    return@withLock
                }
            }
        }
    }

    @Synchronized
    private fun remove(sent: List<Pending>) {
        // Matched by value, since the queue may have changed meanwhile.
        val left = sent.toMutableList()
        _waiting.value = _waiting.value.filter { !left.remove(it) }
        save()
    }

    @Synchronized
    private fun dropStale(nowS: Long) {
        val fresh = _waiting.value.filter { nowS - it.timestamp <= MAX_AGE_S }
        if (fresh.size != _waiting.value.size) {
            _waiting.value = fresh
            save()
        }
    }

    private fun save() {
        val queueFile = file ?: return
        SafeFiles.write(queueFile, toJson(_waiting.value))
    }

    private fun toJson(list: List<Pending>) = JSONArray().apply {
        list.forEach { entry ->
            put(
                JSONObject().put("artist", entry.artist).put("track", entry.track).put("duration", entry.duration).put(
                    "ts",
                    entry.timestamp,
                )
                    .apply { entry.album?.let { put("album", it) } },
            )
        }
    }.toString()

    private fun parse(text: String): List<Pending> {
        val arr = JSONArray(text)
        return (0 until arr.length()).mapNotNull { i ->
            runCatching {
                val json = arr.getJSONObject(i)
                Pending(
                    artist = json.getString("artist"),
                    track = json.getString("track"),
                    album = json.optString("album").takeIf { it.isNotEmpty() },
                    duration = json.optInt("duration"),
                    timestamp = json.getLong("ts"),
                )
            }.getOrNull()
        }
    }
}
