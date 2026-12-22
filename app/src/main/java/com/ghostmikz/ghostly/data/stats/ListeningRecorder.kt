/* Ported from BitChord's ListeningRecorder (https://github.com/kushagrasinghx/BitChord, GPLv3). */
package com.ghostmikz.ghostly.data.stats

import android.content.ContentUris
import android.os.Build
import android.provider.MediaStore
import androidx.media3.common.MediaItem
import com.ghostmikz.ghostly.data.History
import com.ghostmikz.ghostly.data.Song
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.min
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Turns the player's ticking into the numbers [ListeningStats] keeps. Each tick adds the wall-clock
 * time since the last one, capped at [MAX_STEP_MS], so neither seeking nor pausing can inflate the
 * listening. The seconds before a track's first tick aren't counted. A play is counted once, by the
 * scrobbler's half-or-four-minutes rule.
 */
object ListeningRecorder {

    private var currentId: Long? = null
    private var lastSampleAt: Long = 0L
    private var playedThisTrack: Long = 0L
    private var playCounted = false
    private var samplesSinceFlush = 0

    /**
     * One tick of the player's sampler. [durationMs] is the decoder's figure; until it has one, the
     * file's stated runtime stands in.
     */
    @Synchronized
    fun onSample(song: Song, durationMs: Long) {
        val now = System.currentTimeMillis()
        if (song.id != currentId) {
            // A new track anchors the clock and contributes nothing yet.
            currentId = song.id
            lastSampleAt = now
            playedThisTrack = 0L
            playCounted = false
            resumeAnchor = false
            return
        }
        if (resumeAnchor) {
            // The time paused is not listening.
            resumeAnchor = false
            lastSampleAt = now
            return
        }
        val step = (now - lastSampleAt).coerceIn(0L, MAX_STEP_MS)
        lastSampleAt = now
        if (step <= 0L) return
        playedThisTrack += step

        val length = durationMs.takeIf { it > 0 } ?: song.durationMs
        val threshold = if (length > 0) {
            min(length / 2, PLAY_CEILING_MS).coerceAtLeast(PLAY_FLOOR_MS)
        } else {
            PLAY_FLOOR_MS
        }
        val counts = !playCounted && playedThisTrack >= threshold
        if (counts) {
            playCounted = true
            History.countPlay(song.id)
        }

        ListeningStats.record(song, genresOf(song), step, counts)

        if (++samplesSinceFlush >= FLUSH_EVERY) {
            samplesSinceFlush = 0
            ListeningStats.flush()
        }
    }

    /** A pause, stall or seek: the gap doesn't count, but the track keeps its progress towards a play. */
    @Synchronized
    fun onPaused() {
        resumeAnchor = true
        ListeningStats.flush()
    }

    private var resumeAnchor = false

    /** Playback stopped or moved on. Forgetting the track makes the next tick anchor rather than contribute. */
    @Synchronized
    fun onStopped() {
        resumeAnchor = false
        currentId = null
        playedThisTrack = 0L
        playCounted = false
        samplesSinceFlush = 0
        ListeningStats.flush()
    }

    /** The queue carries no genres, so each file is asked once and kept for the life of the process. */
    private val genres = ConcurrentHashMap<Long, List<String>>()

    /** So a track on repeat is asked about once. */
    private val asked = ConcurrentHashMap.newKeySet<Long>()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Empty while the query is in flight; a later sample fills the genre in. */
    private fun genresOf(song: Song): List<String> {
        genres[song.id]?.let { return it }
        if (asked.add(song.id)) {
            scope.launch { genres[song.id] = readGenres(song.id) }
        }
        return emptyList()
    }

    /** Split into at most two genres. */
    private fun readGenres(id: Long): List<String> = runCatching {
        val resolver = ListeningStats.appContext.contentResolver
        val raw = if (Build.VERSION.SDK_INT >= 30) {
            resolver.query(
                ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id),
                arrayOf(MediaStore.Audio.Media.GENRE),
                null,
                null,
                null,
            )?.use { if (it.moveToFirst()) it.getString(0) else null }
        } else {
            resolver.query(
                MediaStore.Audio.Genres.getContentUriForAudioId("external", id.toInt()),
                arrayOf(MediaStore.Audio.Genres.NAME),
                null,
                null,
                null,
            )?.use { if (it.moveToFirst()) it.getString(0) else null }
        }
        raw.orEmpty()
            .split(GENRE_SEPARATORS)
            .map { it.trim() }
            .filter { it.isNotEmpty() && it.any(Char::isLetter) && !it.equals("unknown", ignoreCase = true) }
            .distinctBy { it.lowercase() }
            .take(MAX_GENRES_PER_TRACK)
    }.getOrDefault(emptyList())

    /**
     * A shade over the sampler's interval, so a late tick still counts in full while the gap across a
     * pause does not.
     */
    private const val MAX_STEP_MS = 8_000L

    /** Anything shorter is not a listen. */
    private const val PLAY_FLOOR_MS = 30_000L

    /** Past this, a track counts as played even before its halfway point. */
    private const val PLAY_CEILING_MS = 4 * 60 * 1000L

    /** In ticks: about half a minute of listening between disk writes. */
    private const val FLUSH_EVERY = 6

    /** How often the playback service ticks [onSample] while audio is playing. */
    const val SAMPLE_MS = 5_000L

    private const val MAX_GENRES_PER_TRACK = 2

    /** How taggers join several genres in one field. */
    private val GENRE_SEPARATORS = Regex("""\s*[;/,|\u0000]\s*""")
}

/**
 * The album id is only found in the item's artwork URI,
 * `content://media/external/audio/albumart/<albumId>`.
 */
fun MediaItem.toListeningSong(): Song? {
    val id = mediaId.toLongOrNull() ?: return null
    val metadata = mediaMetadata
    return Song(
        id = id,
        title = metadata.title?.toString().orEmpty(),
        artist = metadata.artist?.toString().orEmpty(),
        album = metadata.albumTitle?.toString().orEmpty(),
        albumId = metadata.artworkUri?.lastPathSegment?.toLongOrNull() ?: -1L,
        durationMs = metadata.durationMs ?: 0L,
        track = 0,
        year = 0,
        dateAdded = 0,
        folder = "",
    )
}
