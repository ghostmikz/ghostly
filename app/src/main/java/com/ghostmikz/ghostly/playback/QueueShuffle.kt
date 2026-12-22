// Ported from BitChord's QueueShuffle and its queue-entry tags in PlayerConnection
// (https://github.com/kushagrasinghx/BitChord, GPLv3).
package com.ghostmikz.ghostly.playback

import android.os.Bundle
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import java.util.Collections
import java.util.UUID
import java.util.WeakHashMap
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Where a queue entry came from. [USER_QUEUE] was added by hand ("Play next") and is never
 * shuffled, [CONTEXT] is the list it was played from, and [AUTOPLAY] is what "Keep playing" adds at
 * the end.
 */
enum class QueueTier { USER_QUEUE, CONTEXT, AUTOPLAY }

internal val mediaItemTiers = Collections.synchronizedMap(WeakHashMap<MediaItem, QueueTier>())
internal val mediaItemEntryIds = Collections.synchronizedMap(WeakHashMap<MediaItem, String>())
internal val mediaItemCanonicalIndices = Collections.synchronizedMap(WeakHashMap<MediaItem, Int>())

val MediaItem.queueTier: QueueTier
    get() {
        val tierFromExtras = when (mediaMetadata.extras?.getString(EXTRA_QUEUE_TIER)) {
            "USER_QUEUE" -> QueueTier.USER_QUEUE
            "CONTEXT" -> QueueTier.CONTEXT
            "AUTOPLAY" -> QueueTier.AUTOPLAY
            else -> null
        }
        return tierFromExtras ?: mediaItemTiers[this] ?: QueueTier.CONTEXT
    }

val MediaItem.queueEntryId: String?
    get() = mediaMetadata.extras?.getString(EXTRA_QUEUE_ENTRY_ID) ?: mediaItemEntryIds[this]

/** Index within the album or playlist it was played from. */
val MediaItem.canonicalIndex: Int?
    get() {
        val extras = mediaMetadata.extras
        if (extras != null && extras.containsKey(EXTRA_CANONICAL_INDEX)) {
            val idx = extras.getInt(EXTRA_CANONICAL_INDEX, -1)
            if (idx >= 0) return idx
        }
        return mediaItemCanonicalIndices[this]
    }

const val EXTRA_QUEUE_TIER = "ghostly.queueTier"
const val EXTRA_QUEUE_ENTRY_ID = "ghostly.queueEntryId"
const val EXTRA_CANONICAL_INDEX = "ghostly.canonicalIndex"

/** A fresh queue entry of [tier], with an id of its own. */
fun MediaItem.asQueueEntry(tier: QueueTier): MediaItem =
    QueueShuffle.withQueueMetadata(this, newEntryId = UUID.randomUUID().toString(), newTier = tier)

/**
 * Shuffle as an edit to the queue. ExoPlayer's own shuffle mode plays in a hidden random order, so
 * the queue on screen wouldn't match what plays; it is never enabled. Toggling shuffle here
 * rearranges the queue itself, around the playing item so playback isn't interrupted, and keeps the
 * old order so it can be undone.
 */
object QueueShuffle {

    private val _enabled = MutableStateFlow(false)

    val enabled: StateFlow<Boolean> = _enabled.asStateFlow()

    fun setEnabled(enabled: Boolean) {
        _enabled.value = enabled
    }

    /** Entry ids in their pre-shuffle order. Empty while shuffle is off. */
    @Volatile private var original: List<String> = emptyList()

    internal class CanonicalCtx(
        val items: List<MediaItem>,
        val byEntry: Map<String, Int>,
        val byMediaId: Map<String, Int>,
    )

    @Volatile private var ctx: CanonicalCtx? = null

    internal var canonicalContext: List<MediaItem>
        get() = ctx?.items ?: emptyList()
        set(value) {
            if (value.isEmpty()) clearCanonicalContext() else setCanonicalContext(value)
        }

    /** Whether CrossfadeController is currently in a transition. */
    internal var isCrossfadeTransitioning: (() -> Boolean)? = null

    fun setCanonicalContext(items: List<MediaItem>) {
        val byEntry = HashMap<String, Int>(items.size)
        val byMediaId = HashMap<String, Int>(items.size)
        val stamped = items.mapIndexed { idx, item ->
            val entryId = item.queueEntryId ?: UUID.randomUUID().toString()
            val stampedItem = withQueueMetadata(item, newEntryId = entryId, newCanonicalIndex = idx)
            byEntry[entryId] = idx
            byMediaId.putIfAbsent(item.mediaId, idx)
            stampedItem
        }
        ctx = CanonicalCtx(stamped, byEntry, byMediaId)
    }

    fun clearCanonicalContext() {
        ctx = null
    }

    /**
     * Whether [canonicalContext] matches the player's queue. Only checked when the current item is
     * [QueueTier.CONTEXT]; otherwise the context is left alone.
     */
    internal fun isCanonicalContextValid(player: Player, canonical: CanonicalCtx? = ctx): Boolean {
        val currentCtx = canonical ?: return false
        if (currentCtx.items.isEmpty()) return false
        val count = player.mediaItemCount
        val cur = player.currentMediaItemIndex
        if (cur !in 0 until count) return true

        val currentItem = player.getMediaItemAt(cur)
        if (currentItem.queueTier != QueueTier.CONTEXT) {
            return true
        }

        val entryId = currentItem.queueEntryId
        return if (entryId != null) {
            currentCtx.byEntry.containsKey(entryId)
        } else {
            currentCtx.byMediaId.containsKey(currentItem.mediaId)
        }
    }

    fun getCanonicalIndex(item: MediaItem): Int? = getCanonicalIndex(item, ctx)

    internal fun getCanonicalIndex(item: MediaItem, canonical: CanonicalCtx?): Int? {
        val extraIndex = item.canonicalIndex
        if (extraIndex != null && extraIndex >= 0) return extraIndex
        val currentCtx = canonical ?: return null
        val entryId = item.queueEntryId
        if (entryId != null) {
            val fromProv = currentCtx.byEntry[entryId]
            if (fromProv != null) return fromProv
        }
        return currentCtx.byMediaId[item.mediaId]
    }

    fun withQueueMetadata(
        item: MediaItem,
        newEntryId: String? = item.queueEntryId,
        newCanonicalIndex: Int? = item.canonicalIndex,
        newTier: QueueTier = item.queueTier,
        newContextCycleId: Long? = item.contextCycleId,
    ): MediaItem {
        val currentExtras = item.mediaMetadata.extras ?: Bundle()
        val newExtras = Bundle(currentExtras).apply {
            if (newEntryId != null) putString(EXTRA_QUEUE_ENTRY_ID, newEntryId)
            if (newCanonicalIndex != null) putInt(EXTRA_CANONICAL_INDEX, newCanonicalIndex)
            if (newContextCycleId != null) putLong(EXTRA_CONTEXT_CYCLE_ID, newContextCycleId)
            putString(EXTRA_QUEUE_TIER, newTier.name)
        }
        val newMetadata = item.mediaMetadata.buildUpon().setExtras(newExtras).build()
        val newItem = item.buildUpon().setMediaMetadata(newMetadata).build()
        if (newEntryId != null) mediaItemEntryIds[newItem] = newEntryId
        if (newCanonicalIndex != null) mediaItemCanonicalIndices[newItem] = newCanonicalIndex
        mediaItemTiers[newItem] = newTier
        return newItem
    }

    /** True while a crossfade is under way, or within 5 seconds of the track's end. */
    internal fun isNextItemImminent(player: Player): Boolean {
        if (isCrossfadeTransitioning?.invoke() == true) return true
        val duration = runCatching { player.duration }.getOrDefault(0L)
        val position = runCatching { player.currentPosition }.getOrDefault(0L)
        if (duration > 0 && duration != C.TIME_UNSET && position >= 0) {
            val remaining = duration - position
            if (remaining <= 5000L) return true
        }
        return false
    }

    fun toggle(player: Player) {
        val canonical = ctx
        if (canonical != null && !isCanonicalContextValid(player, canonical)) {
            clearCanonicalContext()
        }
        if (_enabled.value) restore(player) else shuffle(player)
    }

    /**
     * Turns shuffle on without touching the current queue, for the Shuffle button on a page whose songs
     * are about to replace it.
     */
    fun enableForNextQueue() {
        original = emptyList()
        clearCanonicalContext()
        _enabled.value = true
    }

    /**
     * The order a queue starts in when shuffle is already on: the chosen track, then user-queued tracks
     * in order, then the context shuffled. Records the old order so the toggle can restore it.
     */
    fun startingOrder(items: List<MediaItem>, startIndex: Int): List<MediaItem> {
        original = items.map { it.key() }
        val contextItems = items.filter { it.queueTier == QueueTier.CONTEXT }
        if (contextItems.isNotEmpty()) setCanonicalContext(contextItems)
        val rest = items.filterIndexed { i, _ -> i != startIndex }
        val userQueue = rest.filter { it.queueTier == QueueTier.USER_QUEUE }
        val context = rest.filter { it.queueTier == QueueTier.CONTEXT }
        val shuffledContext = if (context.size >
            1
        ) {
            avoidIdentityShuffleMediaItems(context, context.shuffled())
        } else {
            context
        }
        val autoplay = rest.filter { it.queueTier == QueueTier.AUTOPLAY }.shuffled()
        return listOf(items[startIndex]) + userQueue + shuffledContext + autoplay
    }

    /**
     * Shuffles the upcoming context tracks only. The playing track, history and user-queued tracks stay
     * put, and AUTOPLAY stays at the tail. If the next item is imminent, it stays too.
     */
    private fun shuffle(player: Player) {
        val canonical = ctx
        if (canonical != null && !isCanonicalContextValid(player, canonical)) {
            clearCanonicalContext()
        }
        val items = player.queueItems()
        val currentIndex = player.currentMediaItemIndex
        val imminent = isNextItemImminent(player)
        val from = if (imminent) currentIndex + 2 else currentIndex + 1
        original = items.map { it.key() }

        if (currentIndex !in items.indices || from >= items.size) {
            _enabled.value = true
            return
        }

        if (ctx == null) {
            val contextItems = items.filter { it.queueTier == QueueTier.CONTEXT }
            if (contextItems.isNotEmpty()) {
                setCanonicalContext(contextItems)
            }
        }

        val upcoming = items.drop(from)
        val userQueueIndices = upcoming.indices.filter { upcoming[it].queueTier == QueueTier.USER_QUEUE }
        val contextIndices = upcoming.indices.filter { upcoming[it].queueTier == QueueTier.CONTEXT }
        val autoplayIndices = upcoming.indices.filter { upcoming[it].queueTier == QueueTier.AUTOPLAY }

        val shuffledContext = if (contextIndices.size > 1) {
            avoidIdentityShuffle(contextIndices, contextIndices.shuffled())
        } else {
            contextIndices
        }

        val order = userQueueIndices + shuffledContext + autoplayIndices
        val ok = reorder(player, from, order.toIntArray())
        if (ok) {
            _enabled.value = true
        }
    }

    /** Never returns the unchanged order when at least two tracks can move. */
    internal fun avoidIdentityShuffleMediaItems(
        original: List<MediaItem>,
        shuffled: List<MediaItem>,
    ): List<MediaItem> {
        if (original.size <= 1 || shuffled != original) return shuffled
        return shuffled.drop(1) + shuffled.first()
    }

    internal fun avoidIdentityShuffle(original: List<Int>, shuffled: List<Int>): List<Int> {
        if (original.size <= 1 || shuffled != original) return shuffled
        return shuffled.drop(1) + shuffled.first()
    }

    /**
     * Restores the original order around the playing track, with user-queued tracks still pinned right
     * behind it. Applied tail first, then history, skipping unchanged items ([replaceChanged]), so the
     * playing and preloaded items are untouched. If the next item is imminent, it stays in place.
     */
    private fun restore(player: Player) {
        var canonical = ctx
        if (canonical != null && !isCanonicalContextValid(player, canonical)) {
            clearCanonicalContext()
            canonical = null
        }
        val items = player.queueItems()
        val currentIndex = player.currentMediaItemIndex
        val imminent = isNextItemImminent(player)
        val from = if (imminent) currentIndex + 2 else currentIndex + 1
        if (currentIndex !in items.indices || currentIndex + 1 >= items.size) {
            original = emptyList()
            _enabled.value = false
            return
        }

        val currentItem = items[currentIndex]
        val isCurrentContext = currentItem.queueTier == QueueTier.CONTEXT
        var currentCanonicalIndex: Int? = null

        // A queued copy of an album song must not resolve to the album's index, so for other tiers scan
        // backward for the last CONTEXT item.
        if (isCurrentContext) {
            currentCanonicalIndex = getCanonicalIndex(currentItem, canonical)
        } else {
            for (i in (currentIndex - 1) downTo 0) {
                val itm = items[i]
                if (itm.queueTier == QueueTier.CONTEXT) {
                    val cIdx = getCanonicalIndex(itm, canonical)
                    if (cIdx != null) {
                        currentCanonicalIndex = cIdx
                        break
                    }
                }
            }
            if (currentCanonicalIndex == null) {
                // The session may have begun on USER_QUEUE, before any CONTEXT played.
                for (i in (currentIndex + 1) until items.size) {
                    val itm = items[i]
                    if (itm.queueTier == QueueTier.CONTEXT) {
                        val cIdx = getCanonicalIndex(itm, canonical)
                        if (cIdx != null) {
                            currentCanonicalIndex = cIdx - 1
                            break
                        }
                    }
                }
            }
        }

        val resolvedCurrentIndex = if (isCurrentContext) {
            currentCanonicalIndex ?: getCanonicalIndex(currentItem, canonical)
        } else {
            currentCanonicalIndex
        }

        val canonicalList = canonical?.items ?: emptyList()

        // No canonical context to restore to.
        if (resolvedCurrentIndex == null || canonicalList.isEmpty()) {
            if (from < items.size) {
                val upcoming = items.drop(from)
                val currentId = if (imminent) items[currentIndex + 1].key() else currentItem.key()
                val restored = restoreOrder(
                    upcoming = upcoming.map { it.key() },
                    original = original,
                    currentId = currentId,
                )
                val order = sections(restored, upcoming)
                reorder(player, from, order.toIntArray())
            }
            original = emptyList()
            _enabled.value = false
            return
        }

        // Reuses the existing instances and their metadata.
        val existingByCanonical = HashMap<Int, MediaItem>()
        // Context rows the canonical order can't place stay on the side of the current track they were on.
        val unplacedHistory = ArrayList<MediaItem>()
        val unplacedUpcoming = ArrayList<MediaItem>()
        for (i in items.indices) {
            if (i == currentIndex) continue
            val item = items[i]
            if (item.queueTier == QueueTier.CONTEXT) {
                val idx = getCanonicalIndex(item, canonical)
                if (idx != null && idx in canonicalList.indices && !existingByCanonical.containsKey(idx)) {
                    existingByCanonical[idx] = item
                } else if (i < currentIndex) {
                    unplacedHistory += item
                } else {
                    unplacedUpcoming += item
                }
            }
        }

        val precedingRange = if (isCurrentContext) {
            0 until resolvedCurrentIndex
        } else {
            0 until (resolvedCurrentIndex + 1).coerceAtLeast(0)
        }
        val followingRange = ((resolvedCurrentIndex + 1).coerceAtLeast(0)) until canonicalList.size

        // Only rows still in the queue: filling gaps from the canonical list would bring back tracks the
        // listener removed.
        val precedingContext = unplacedHistory + precedingRange.mapNotNull { existingByCanonical[it] }

        val followingContext = followingRange.mapNotNull { existingByCanonical[it] } + unplacedUpcoming

        val historyUserQueue =
            items.filterIndexed { idx, it -> idx < currentIndex && it.queueTier == QueueTier.USER_QUEUE }

        val userQueue = items.drop(currentIndex + 1).filter { it.queueTier == QueueTier.USER_QUEUE }

        val autoplay = items.drop(currentIndex + 1).filter { it.queueTier == QueueTier.AUTOPLAY }

        val cur = player.currentMediaItemIndex

        if (imminent && currentIndex + 1 < items.size) {
            val nextItem = items[currentIndex + 1]
            val nextKey = nextItem.key()
            // The next item stays in place, so leave it out of the rest or it is duplicated.
            val cleanPreceding = precedingContext.filter { it.key() != nextKey }
            val cleanHistory = historyUserQueue + cleanPreceding

            val rawUpcoming = userQueue.filter { it.key() != nextKey } +
                followingContext.filter { it.key() != nextKey } +
                autoplay.filter { it.key() != nextKey }

            replaceChanged(player, cur + 2, player.mediaItemCount, rawUpcoming)
            if (cur > 0 || cleanHistory.isNotEmpty()) {
                replaceChanged(player, 0, cur, cleanHistory)
            }
        } else {
            val upcoming = userQueue + followingContext + autoplay
            val history = historyUserQueue + precedingContext

            replaceChanged(player, cur + 1, player.mediaItemCount, upcoming)
            if (cur > 0 || history.isNotEmpty()) {
                replaceChanged(player, 0, cur, history)
            }
        }

        original = emptyList()
        _enabled.value = false
    }

    /**
     * Where each of [upcoming] belongs once [original] is put back, as indices into [upcoming]. Tracks
     * queued after the shuffle keep their place at the end. With [currentId], restoring starts right
     * after that track and never wraps around to the beginning.
     */
    internal fun restoreOrder(upcoming: List<String>, original: List<String>, currentId: String? = null): List<Int> {
        val positions = HashMap<String, ArrayDeque<Int>>(upcoming.size)
        upcoming.forEachIndexed { index, id ->
            positions.getOrPut(id) { ArrayDeque() }.addLast(index)
        }
        val placed = BooleanArray(upcoming.size)
        val out = ArrayList<Int>(upcoming.size)

        val currentIndex = if (currentId != null) original.indexOf(currentId) else -1
        val searchOrder: Iterable<String> = if (currentIndex in 0 until original.size) {
            original.subList(currentIndex + 1, original.size)
        } else {
            original
        }

        for (id in searchOrder) {
            val index = positions[id]?.removeFirstOrNull() ?: continue
            placed[index] = true
            out += index
        }
        for (index in upcoming.indices) if (!placed[index]) out += index
        return out
    }

    /** Keeps the sections in order: USER_QUEUE, CONTEXT, AUTOPLAY. */
    private fun sections(order: List<Int>, upcoming: List<MediaItem>): List<Int> =
        order.filter { upcoming[it].queueTier == QueueTier.USER_QUEUE } +
            order.filter { upcoming[it].queueTier == QueueTier.CONTEXT } +
            order.filter { upcoming[it].queueTier == QueueTier.AUTOPLAY }

    /**
     * Replaces items [from] to [to] with [new], skipping any unchanged prefix and suffix so preloaded
     * buffers survive. Returns whether anything was replaced.
     */
    internal fun replaceChanged(player: Player, from: Int, to: Int, new: List<MediaItem>): Boolean {
        if (from < 0 || to < from || to > player.mediaItemCount) return false
        val old = (from until to).map { player.getMediaItemAt(it).key() }
        val newKeys = new.map { it.key() }
        var prefix = 0
        while (prefix < old.size && prefix < newKeys.size && old[prefix] == newKeys[prefix]) prefix++
        var suffix = 0
        while (suffix < old.size - prefix && suffix < newKeys.size - prefix &&
            old[old.size - 1 - suffix] == newKeys[newKeys.size - 1 - suffix]
        ) {
            suffix++
        }
        if (prefix == old.size && prefix == newKeys.size) return false
        player.replaceMediaItems(from + prefix, to - suffix, new.subList(prefix, newKeys.size - suffix))
        return true
    }

    internal fun MediaItem.key(): String = "${queueEntryId ?: mediaId}_${queueTier.name}"

    internal val originalOrder: List<String> get() = original

    /** Rearranges the queue from [from] onwards; [order] names where each slot's new occupant stands now. */
    internal fun reorder(player: Player, from: Int, order: IntArray): Boolean {
        if (order.isEmpty() || from < 0 || from + order.size > player.mediaItemCount) return false
        val target = List(order.size) { player.getMediaItemAt(from + order[it]) }
        replaceChanged(player, from, from + order.size, target)
        return true
    }

    private fun Player.queueItems(): List<MediaItem> = List(mediaItemCount) { getMediaItemAt(it) }
}

const val EXTRA_CONTEXT_CYCLE_ID = "ghostly.contextCycleId"

val MediaItem.contextCycleId: Long?
    get() = mediaMetadata.extras
        ?.takeIf { it.containsKey(EXTRA_CONTEXT_CYCLE_ID) }
        ?.getLong(EXTRA_CONTEXT_CYCLE_ID)
