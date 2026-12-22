// Parts adapted from BitChord (https://github.com/kushagrasinghx/BitChord), GPLv3.
package com.ghostmikz.ghostly.ui

import android.app.Application
import android.content.ComponentName
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.ghostmikz.ghostly.data.Library
import com.ghostmikz.ghostly.data.MusicRepository
import com.ghostmikz.ghostly.data.Prefs
import com.ghostmikz.ghostly.data.Song
import com.ghostmikz.ghostly.data.SongKeys
import com.ghostmikz.ghostly.playback.PlaybackService
import com.ghostmikz.ghostly.playback.QueueShuffle
import com.ghostmikz.ghostly.playback.QueueTier
import com.ghostmikz.ghostly.playback.asQueueEntry
import com.ghostmikz.ghostly.playback.queueEntryId
import com.ghostmikz.ghostly.playback.queueTier
import com.ghostmikz.ghostly.ui.lyrics.PlaybackPosition
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

data class PlayerState(
    val current: Song? = null,
    val isPlaying: Boolean = false,
    val durationMs: Long = 0,
    val shuffle: Boolean = false,
    val repeat: Int = Player.REPEAT_MODE_OFF,
    val queue: List<Song> = emptyList(),
    /** Whether each row was queued by hand ("Play next") or came with the list. */
    val queueTiers: List<QueueTier> = emptyList(),
    val queueEntryIds: List<String?> = emptyList(),
    val queueIndex: Int = 0,
    val from: String = "",
    /** Includes repeat-all. */
    val hasNext: Boolean = false,
    val hasPrevious: Boolean = false,
)

class PlayerViewModel(app: Application) : AndroidViewModel(app) {
    private val _library = MutableStateFlow(Library())
    val library: StateFlow<Library> = _library
    private val _loading = MutableStateFlow(true)
    val loading: StateFlow<Boolean> = _loading
    private val _state = MutableStateFlow(PlayerState())
    val state: StateFlow<PlayerState> = _state

    /** Separate from [state], so position ticks redraw only what shows the position. */
    private val _position = MutableStateFlow(0L)
    val position: StateFlow<Long> = _position

    private var controller: MediaController? = null

    /** Kept so [onCleared] can release a controller that is still connecting. */
    private val controllerFuture = MediaController.Builder(
        app,
        SessionToken(app, ComponentName(app, PlaybackService::class.java)),
    ).buildAsync()

    /** Whether the app is on screen; the position is only polled while it is. */
    private val visible = MutableStateFlow(true)

    fun setVisible(isVisible: Boolean) {
        visible.value = isVisible
    }

    /**
     * The position with the moment it was read, and a count of deliberate jumps, so the lyrics can tell
     * a real jump from a late reading.
     */
    val playhead = PlaybackPosition()
    private var playheadItem = -1
    private var byId: Map<String, Song> = emptyMap()
    private var from = ""

    init {
        viewModelScope.launch {
            val connected = controllerFuture.await()
            controller = connected
            connected.addListener(object : Player.Listener {
                override fun onEvents(player: Player, events: Player.Events) = refresh(
                    rebuildQueue = events.containsAny(
                        Player.EVENT_TIMELINE_CHANGED,
                        Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED,
                    ),
                )
            })
            // Shuffle is a queue edit, not the player's mode.
            launch { QueueShuffle.enabled.collect { refresh() } }
            refresh()
            while (isActive) {
                if (!visible.value) {
                    visible.first { it }
                    refresh()
                }
                if (connected.isPlaying) {
                    _position.value = connected.currentPosition
                    playhead.report(connected.currentPosition)
                }
                delay(500)
            }
        }
    }

    /** The library is read again once the media scanner has settled, and only while the app is on screen. */
    private var watchingMedia = false
    private var mediaReload: Job? = null
    private val mediaObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            mediaReload?.cancel()
            mediaReload = viewModelScope.launch {
                delay(MEDIA_SETTLE_MS)
                visible.first { it }
                loadLibrary()
            }
        }
    }

    /** Counts library loads, so only the newest one is shown. */
    private var loadCount = 0

    fun loadLibrary() {
        if (!watchingMedia) {
            watchingMedia = runCatching {
                getApplication<Application>().contentResolver.registerContentObserver(
                    MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                    true,
                    mediaObserver,
                )
            }.isSuccess
        }
        val load = ++loadCount
        viewModelScope.launch {
            _loading.value = true
            ArtCache.forgetMissing()
            // One read of the phone's files serves the library and the song matching.
            val all = runCatching { MusicRepository.scan(getApplication()) }.getOrNull()
            // Too long a job for a frame with thousands of songs.
            val (lib, ids) = withContext(Dispatchers.Default) {
                val lib = all?.let {
                    MusicRepository.libraryFrom(
                        it,
                        Prefs.filterNonMusic.value,
                        Prefs.hiddenSongs.value,
                        Prefs.skippedFolders.value,
                    )
                } ?: Library()
                lib to lib.songs.associateBy { it.id.toString() }
            }
            // A newer load started meanwhile.
            if (load != loadCount) return@launch
            _library.value = lib
            byId = ids
            _loading.value = false
            refresh()
            // Playlists, history, Replay and hidden songs follow songs whose ids changed.
            if (all != null) SongKeys.reconcile(getApplication<Application>(), all)
            // Folded now, off the main thread, so the first letter typed isn't slow.
            launch(Dispatchers.Default) { lib.songs.forEach { it.searchText } }
        }
    }

    /** Reused while the player's list hasn't changed. */
    private var lastQueue = PlayerState()

    private fun refresh(rebuildQueue: Boolean = true) {
        val player = controller ?: return
        // A new track (repeat-one starting over included) is a jump for the lyrics.
        if (player.currentMediaItemIndex != playheadItem || player.currentPosition < playhead.positionMs - 1_500) {
            playheadItem = player.currentMediaItemIndex
            playhead.seeks++
        }
        playhead.report(player.currentPosition)
        _position.value = player.currentPosition
        val ids = byId
        // In play order, with every item kept: one the library doesn't list is drawn from its own tags, so
        // a row's position always maps back to the right player index.
        if (rebuildQueue || queueOrder.size != player.mediaItemCount) {
            val order = playOrder(player)
            queueOrder = order
            val items = order.map { player.getMediaItemAt(it) }
            lastQueue = PlayerState(
                queue = items.map { item -> ids[item.mediaId] ?: item.asSong() },
                queueTiers = items.map { it.queueTier },
                queueEntryIds = items.map { it.queueEntryId },
            )
        }
        val order = queueOrder
        _state.value = PlayerState(
            current = player.currentMediaItem?.let { ids[it.mediaId] ?: it.asSong() },
            isPlaying = player.isPlaying,
            durationMs = player.duration.takeIf { it > 0 } ?: 0,
            shuffle = QueueShuffle.enabled.value,
            repeat = player.repeatMode,
            queue = lastQueue.queue,
            queueTiers = lastQueue.queueTiers,
            queueEntryIds = lastQueue.queueEntryIds,
            queueIndex = order.indexOf(player.currentMediaItemIndex),
            from = from,
            hasNext = player.hasNextMediaItem(),
            hasPrevious = player.hasPreviousMediaItem(),
        )
    }

    fun play(songs: List<Song>, start: Int = 0, shuffle: Boolean = false, from: String = "") {
        val player = controller ?: return
        if (songs.isEmpty()) return
        this.from = from
        // The player's own shuffle is never used: the queue itself is rearranged, so what it shows is what
        // plays.
        val items = songs.map { it.toMediaItem().asQueueEntry(QueueTier.CONTEXT) }
        QueueShuffle.clearCanonicalContext()
        if (shuffle) {
            QueueShuffle.enableForNextQueue()
            player.setMediaItems(QueueShuffle.startingOrder(items, songs.indices.random()), 0, 0)
        } else {
            QueueShuffle.setEnabled(false)
            QueueShuffle.setCanonicalContext(items)
            player.setMediaItems(items, start, 0)
        }
        player.prepare()
        player.play()
    }

    /**
     * "Play <something> on Ghostly" from the Assistant or a car. Shuffles the whole library when
     * nothing matches. Waits for the player and library on a cold start.
     */
    fun playFromSearch(query: String?) {
        viewModelScope.launch {
            val songs = withTimeoutOrNull(SEARCH_WAIT_MS) {
                controllerFuture.await()
                while (controller == null) delay(50)
                _library.first { it.songs.isNotEmpty() }.songs
            } ?: return@launch
            val words = query.orEmpty().lowercase(Locale.ROOT).split(Regex("\\s+")).filter { it.isNotEmpty() }
            val found = if (words.isEmpty()) {
                emptyList()
            } else {
                songs.filter { song ->
                    val text = "${song.title} ${song.artist} ${song.album}".lowercase(Locale.ROOT)
                    words.all { it in text }
                }
            }
            if (found.isNotEmpty()) play(found, from = "Search") else play(songs, shuffle = true)
        }
    }

    fun togglePlay() {
        val player = controller ?: return
        if (player.isPlaying) {
            player.pause()
        } else {
            if (player.playbackState == Player.STATE_IDLE) player.prepare()
            player.play()
        }
    }

    fun next() = controller?.seekToNext()

    fun previous() = controller?.seekToPrevious()

    fun seekTo(ms: Long) {
        controller?.seekTo(ms)
        _position.value = ms
        playhead.seeks++
        playhead.report(ms)
    }

    /** [index] is a row of [PlayerState.queue]. */
    fun playQueueItem(index: Int) = controller?.let { player ->
        queueOrder.getOrNull(index)?.takeIf { it < player.mediaItemCount }?.let { player.seekTo(it, 0) }
    }

    private var queueOrder: List<Int> = emptyList()

    // Clear takes only the songs queued by hand.
    fun removeQueueItem(index: Int) = controller?.let { player ->
        queueOrder.getOrNull(index)?.takeIf { it < player.mediaItemCount }?.let { player.removeMediaItem(it) }
    }

    fun moveQueueItem(from: Int, to: Int) = controller?.let { player ->
        val moved = queueOrder.getOrNull(from) ?: return@let
        val target = queueOrder.getOrNull(to) ?: return@let
        if (moved < player.mediaItemCount && target < player.mediaItemCount) player.moveMediaItem(moved, target)
    }

    fun clearUserQueue() = controller?.let { player ->
        val user = ((player.currentMediaItemIndex + 1) until player.mediaItemCount)
            .filter { player.getMediaItemAt(it).queueTier == QueueTier.USER_QUEUE }
        // Removed from the end, so earlier indices stay valid.
        var end = user.size
        while (end > 0) {
            var start = end - 1
            while (start > 0 && user[start - 1] == user[start] - 1) start--
            player.removeMediaItems(user[start], user[end - 1] + 1)
            end = start
        }
    }

    private fun playOrder(player: Player): List<Int> {
        val timeline = player.currentTimeline
        if (timeline.isEmpty) return emptyList()
        if (!player.shuffleModeEnabled) return (0 until timeline.windowCount).toList()
        val out = ArrayList<Int>(timeline.windowCount)
        var i = timeline.getFirstWindowIndex(true)
        while (i != C.INDEX_UNSET && out.size < timeline.windowCount) {
            out += i
            i = timeline.getNextWindowIndex(i, Player.REPEAT_MODE_OFF, true)
        }
        return out
    }

    fun toggleShuffle() = controller?.let { QueueShuffle.toggle(it) }

    fun cycleRepeat() = controller?.let {
        it.repeatMode = when (it.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
    }

    /** Queued straight after the current track, and tagged so a later shuffle leaves it there. */
    fun playNext(songs: List<Song>) = controller?.let { player ->
        if (songs.isEmpty()) return@let
        if (player.mediaItemCount == 0) {
            play(songs, from = songs.first().title)
        } else {
            player.addMediaItems(
                player.currentMediaItemIndex + 1,
                songs.map { it.toMediaItem().asQueueEntry(QueueTier.USER_QUEUE) },
            )
        }
    }

    override fun onCleared() {
        MediaController.releaseFuture(controllerFuture)
        if (watchingMedia) getApplication<Application>().contentResolver.unregisterContentObserver(mediaObserver)
        super.onCleared()
    }
}

fun Song.toMediaItem(): MediaItem = MediaItem.Builder()
    .setMediaId(id.toString())
    .setUri(uri)
    .setMediaMetadata(
        MediaMetadata.Builder()
            .setTitle(title)
            .setArtist(artist)
            .setAlbumTitle(album)
            .setArtworkUri(albumArtUri)
            .setTrackNumber(track % 1000)
            .setDurationMs(durationMs)
            .setIsPlayable(true)
            .setIsBrowsable(false)
            .build(),
    )
    .build()

/** A queue item the library doesn't list, drawn from its own tags. */
private fun MediaItem.asSong(): Song {
    val metadata = mediaMetadata
    return Song(
        id = mediaId.toLongOrNull() ?: -1L,
        title = metadata.title?.toString().orEmpty(),
        artist = metadata.artist?.toString() ?: "Unknown artist",
        album = metadata.albumTitle?.toString() ?: "Unknown album",
        albumId = metadata.artworkUri?.lastPathSegment?.toLongOrNull() ?: -1L,
        durationMs = metadata.durationMs ?: 0L,
        track = 0, year = 0, dateAdded = 0, folder = "",
    )
}

/** The scanner reports a copied album file by file; wait for it to finish. */
private const val MEDIA_SETTLE_MS = 3_000L

/** How long a voice request waits for the player and library before giving up. */
private const val SEARCH_WAIT_MS = 15_000L
