package com.ghostmikz.ghostly.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ghostmikz.ghostly.data.Playlists
import com.ghostmikz.ghostly.data.Song
import com.ghostmikz.ghostly.ui.icons.BitChordIcons

/** True while the player or a Replay story covers the page, so Back belongs to them. */
val LocalPageCovered = compositionLocalOf { false }

/** The songs picked on one list, by id. Empty means the list isn't selecting. */
@Stable
class SongSelection(initial: Set<Long> = emptySet()) {
    var ids by mutableStateOf(initial)
        private set
    val active: Boolean get() = ids.isNotEmpty()

    fun contains(id: Long) = id in ids

    fun toggle(id: Long) {
        ids = if (id in ids) ids - id else ids + id
    }

    fun clear() {
        ids = emptySet()
    }

    fun selectAll(songs: List<Song>) {
        ids = songs.mapTo(HashSet()) { it.id }
    }

    fun invert(songs: List<Song>) {
        ids = songs.mapNotNullTo(HashSet()) { song -> song.id.takeIf { it !in ids } }
    }

    /** Drops picks that left the list. */
    fun keepOnly(songs: List<Song>) {
        val present = songs.mapTo(HashSet()) { it.id }
        if (!present.containsAll(ids)) ids = ids.filterTo(HashSet()) { it in present }
    }

    /** In the list's order. */
    fun picked(songs: List<Song>): List<Song> = songs.filter { it.id in ids }

    companion object {
        val Saver = Saver<SongSelection, LongArray>({ it.ids.toLongArray() }, { SongSelection(it.toSet()) })
    }
}

@Composable
fun rememberSongSelection(): SongSelection = rememberSaveable(saver = SongSelection.Saver) { SongSelection() }

@Composable
fun PickedMark(picked: Boolean) {
    val shape = CircleShape
    val base = Modifier.size(22.dp).clip(shape)
    if (picked) {
        Box(base.background(GhostlyColors.Text), Alignment.Center) {
            Icon(Icons.Rounded.Check, "Selected", tint = GhostlyColors.Background, modifier = Modifier.size(16.dp))
        }
    } else {
        Box(base.border(1.5.dp, GhostlyColors.TextSecondary, shape))
    }
}

/** Floats over a song list while songs are picked. Back clears the selection. */
@Composable
fun BoxScope.SelectionBar(selection: SongSelection, songs: List<Song>, actions: LibraryActions, bottomPad: Dp) {
    BackHandler(enabled = selection.active && !LocalPageCovered.current) { selection.clear() }
    LaunchedEffect(songs) { selection.keepOnly(songs) }
    val count = selection.ids.size

    fun done(run: (List<Song>) -> Unit) {
        val picked = selection.picked(songs)
        selection.clear()
        if (picked.isNotEmpty()) run(picked)
    }
    AnimatedVisibility(
        selection.active,
        Modifier.align(Alignment.BottomCenter).padding(start = 12.dp, end = 12.dp, bottom = bottomPad),
        enter = slideInVertically { it / 2 } + fadeIn(),
        exit = slideOutVertically { it / 2 } + fadeOut(),
    ) {
        Column(
            Modifier.fillMaxWidth().shadow(12.dp, RoundedCornerShape(22.dp)).clip(RoundedCornerShape(22.dp))
                .background(GhostlyColors.Card).padding(bottom = 8.dp),
        ) {
            Row(
                Modifier.fillMaxWidth().padding(start = 4.dp, end = 12.dp, top = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = { selection.clear() }) {
                    Icon(Icons.Rounded.Close, "Cancel", tint = GhostlyColors.Text)
                }
                Text(
                    if (count == 1) "1 song" else "$count songs",
                    color = GhostlyColors.Text,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                SmallTextButton("All") { selection.selectAll(songs) }
                SmallTextButton("Invert") { selection.invert(songs) }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp)) {
                BarAction(BitChordIcons.Queue, "Play next") {
                    done {
                        actions.playNextAll(it)
                        QueueNotice.show(if (it.size == 1) "Song will play next" else "${it.size} songs will play next")
                    }
                }
                BarAction(BitChordIcons.Plus, "Playlist") { done { actions.addToPlaylist(it) } }
                BarAction(BitChordIcons.Star, "Like") {
                    done {
                        val result = Playlists.add(setOf(Playlists.LIKED_ID), it.map { song -> song.id })
                        QueueNotice.show(if (result.added > 0) "Added to Liked" else "Already in Liked")
                    }
                }
                actions.removeFromPlaylist?.let { remove ->
                    BarAction(Icons.Rounded.RemoveCircleOutline, "Remove") {
                        done { picked ->
                            picked.forEach(remove)
                            QueueNotice.show("Removed from playlist")
                        }
                    }
                }
                BarAction(Icons.Rounded.VisibilityOff, "Hide") {
                    done {
                        actions.hide(it)
                        QueueNotice.show(if (it.size == 1) "Song hidden" else "${it.size} songs hidden")
                    }
                }
            }
        }
    }
}

@Composable
private fun SmallTextButton(text: String, onClick: () -> Unit) {
    Text(
        text,
        color = GhostlyColors.Text,
        fontSize = 15.sp,
        fontWeight = FontWeight.Medium,
        modifier = Modifier.clip(RoundedCornerShape(50)).clickable(onClick = onClick).padding(
            horizontal = 12.dp,
            vertical = 8.dp,
        ),
    )
}

@Composable
private fun RowScope.BarAction(icon: ImageVector, label: String, onClick: () -> Unit) {
    Column(
        Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick).padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, null, tint = GhostlyColors.Text, modifier = Modifier.size(22.dp))
        Text(label, color = GhostlyColors.Text, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp), maxLines = 1)
    }
}
