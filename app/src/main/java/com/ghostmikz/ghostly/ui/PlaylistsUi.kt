package com.ghostmikz.ghostly.ui

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ghostmikz.ghostly.data.Library
import com.ghostmikz.ghostly.data.Playlist
import com.ghostmikz.ghostly.data.PlaylistFiles
import com.ghostmikz.ghostly.data.Playlists
import com.ghostmikz.ghostly.data.Song
import com.ghostmikz.ghostly.ui.icons.BitChordIcons
import kotlinx.coroutines.launch

// Based on BitChord's local playlists and PlaylistPickerSheet
// (https://github.com/kushagrasinghx/BitChord, GPLv3).

fun Playlist.songsIn(library: Library): List<Song> {
    val byId = library.songs.associateBy { it.id }
    return songIds.mapNotNull { byId[it] }
}

/** The first song with art, or a symbol for Liked and empty playlists. */
@Composable
fun PlaylistCover(playlist: Playlist, library: Library, modifier: Modifier, corner: Dp = 10.dp) {
    val first = remember(playlist, library) { playlist.songsIn(library).firstOrNull() }
    when {
        playlist.isLiked -> SymbolCover(BitChordIcons.StarFilled, modifier, corner)
        first == null -> SymbolCover(BitChordIcons.MusicNote, modifier, corner)
        else -> AlbumArt(first, modifier, corner = corner, px = 400)
    }
}

@Composable
fun PlaylistTile(playlist: Playlist?, library: Library, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().bounceClick(scaleDown = 0.95f, onClick = onClick)) {
        if (playlist == null) {
            Box(
                Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(10.dp)).background(GhostlyColors.Card),
                Alignment.Center,
            ) {
                Icon(BitChordIcons.Plus, null, tint = GhostlyColors.Text, modifier = Modifier.size(44.dp))
            }
            Spacer(Modifier.height(8.dp))
            Text("New playlist", color = GhostlyColors.Text, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            Text("On this phone", color = GhostlyColors.TextSecondary, fontSize = 13.sp)
        } else {
            PlaylistCover(playlist, library, Modifier.fillMaxWidth().aspectRatio(1f))
            Spacer(Modifier.height(8.dp))
            Text(
                playlist.title,
                color = GhostlyColors.Text,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                countText(playlist.songsIn(library).size, "song"),
                color = GhostlyColors.TextSecondary,
                fontSize = 13.sp,
            )
        }
    }
}

@Composable
fun ImportPlaylistTile(onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().bounceClick(scaleDown = 0.95f, onClick = onClick)) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(10.dp)).background(GhostlyColors.Card),
            Alignment.Center,
        ) {
            Icon(BitChordIcons.Download, null, tint = GhostlyColors.Text, modifier = Modifier.size(40.dp))
        }
        Spacer(Modifier.height(8.dp))
        Text("Import playlist", color = GhostlyColors.Text, fontSize = 15.sp, fontWeight = FontWeight.Medium)
        Text(".m3u, .pls and more", color = GhostlyColors.TextSecondary, fontSize = 13.sp)
    }
}

/** Makes a playlist of the songs the picked file lists. */
@Composable
fun rememberPlaylistImport(library: Library, onImported: (String) -> Unit): () -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val launcher = androidx.activity.compose.rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val found = PlaylistFiles.import(context, uri, library.songs)
            when {
                found == null -> QueueNotice.show("Could not read that file")

                found.songs.isEmpty() -> QueueNotice.show("None of its songs are on this phone")

                else -> {
                    val made = Playlists.create(found.title, found.songs.map { it.id })
                    // A song listed twice is in the playlist once, so the count is what was saved.
                    val missing = found.total - found.songs.size
                    QueueNotice.show(
                        "Imported ${countText(made.songIds.size, "song")}" +
                            if (missing > 0) ", $missing not on this phone" else "",
                    )
                    onImported(made.id)
                }
            }
        }
    }
    return { launcher.launch(arrayOf("audio/*", "text/*", "application/*")) }
}

@Composable
fun PlaylistPage(playlist: Playlist, library: Library, currentId: Long?, actions: LibraryActions, bottomPad: Dp) {
    val songs = remember(playlist, library) { playlist.songsIn(library) }
    var renaming by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var reordering by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val export = androidx.activity.compose.rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("audio/x-mpegurl"),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val ok = PlaylistFiles.export(context, uri, songs)
            QueueNotice.show(if (ok) "Playlist saved" else "Could not save the playlist")
        }
    }
    val fileName = playlist.title.replace(Regex("[\\\\/:*?\"<>|]"), " ").trim().ifEmpty { "playlist" } + ".m3u8"
    if (reordering) {
        ReorderPlaylistPage(
            playlist = playlist,
            songs = songs,
            onSave = {
                Playlists.setOrder(playlist.id, it.map { song -> song.id })
                reordering = false
            },
            onClose = { reordering = false },
            contentPadding = PaddingValues(bottom = bottomPad),
        )
        return
    }
    CollectionScreen(
        playlist.title,
        if (playlist.isLiked) "Songs you liked" else "Playlist",
        { modifier, corner -> PlaylistCover(playlist, library, modifier, corner) },
        songs,
        currentId,
        actions.copy(removeFromPlaylist = { song -> Playlists.remove(playlist.id, song.id) }),
        bottomPad,
        emptyText = if (playlist.isLiked) {
            "Tap the star on the player to like a song."
        } else {
            "Add songs from any song's menu."
        },
        extra = if (playlist.isLiked) {
            (
                {
                    if (songs.isNotEmpty()) {
                        Row(Modifier.padding(top = 14.dp)) {
                            SmallPill("Export") { export.launch(fileName) }
                        }
                    }
                }
                )
        } else {
            (
                {
                    // Four pills don't fit a phone's width.
                    FlowRow(
                        Modifier.padding(top = 14.dp, start = 16.dp, end = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        SmallPill("Rename") { renaming = true }
                        if (songs.size > 1) SmallPill("Reorder songs") { reordering = true }
                        if (songs.isNotEmpty()) SmallPill("Export") { export.launch(fileName) }
                        SmallPill("Delete") { deleting = true }
                    }
                }
                )
        },
    )
    if (renaming) {
        NameDialog("Rename playlist", playlist.title, "Save", {
            renaming = false
        }) { Playlists.rename(playlist.id, it) }
    }
    if (deleting) {
        AlertDialog(
            onDismissRequest = { deleting = false },
            containerColor = GhostlyColors.Card,
            title = { Text("Delete \"${playlist.title}\"?", color = GhostlyColors.Text) },
            text = { Text("The songs stay on your phone.", color = GhostlyColors.TextSecondary) },
            confirmButton = {
                TextButton(onClick = {
                    deleting = false
                    actions.back()
                    Playlists.delete(playlist.id)
                }) { Text("Delete", color = GhostlyColors.Accent) }
            },
            dismissButton = {
                TextButton(onClick = { deleting = false }) { Text("Cancel", color = GhostlyColors.Text) }
            },
        )
    }
}

@Composable
private fun SmallPill(text: String, onClick: () -> Unit) {
    Box(
        Modifier.clip(CircleShape).background(GhostlyColors.Card).bounceClick(onClick = onClick).padding(
            horizontal = 18.dp,
            vertical = 9.dp,
        ),
    ) {
        Text(text, color = GhostlyColors.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun NameDialog(title: String, initial: String, confirm: String, onDismiss: () -> Unit, onDone: (String) -> Unit) {
    var name by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = GhostlyColors.Card,
        title = { Text(title, color = GhostlyColors.Text) },
        text = {
            OutlinedTextField(
                name,
                { name = it },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = GhostlyColors.Text,
                    cursorColor = GhostlyColors.Text,
                ),
            )
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank(), onClick = {
                onDone(name)
                onDismiss()
            }) { Text(confirm, color = GhostlyColors.Text) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = GhostlyColors.TextSecondary) } },
    )
}

/**
 * Playlists are ticked rather than picked; the tick at the top adds to all of them at once. [song]
 * is null when opened from the Library to make a playlist.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaylistPickerSheet(songs: List<Song>, library: Library, onDismiss: () -> Unit) {
    val song = songs.singleOrNull()
    val ids = remember(songs) { songs.map { it.id } }
    val context = LocalContext.current
    val all by Playlists.playlists.collectAsState()
    val startCreating = songs.isEmpty()
    var creating by remember { mutableStateOf(startCreating) }
    var selected by remember { mutableStateOf(emptySet<String>()) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    var closing by remember { mutableStateOf(false) }
    val closeAfter: (() -> Unit) -> Unit = { action ->
        if (!closing) {
            closing = true
            action()
            scope.launch { sheetState.hide() }.invokeOnCompletion { onDismiss() }
        }
    }

    fun notice(text: String) = QueueNotice.show(text)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RectangleShape,
        containerColor = GhostlyColors.Background,
        dragHandle = null,
        contentWindowInsets = { WindowInsets(0, 0, 0, 0) },
        properties = ModalBottomSheetProperties(shouldDismissOnBackPress = false),
    ) {
        BackHandler { if (creating && !startCreating) creating = false else closeAfter {} }
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            if (creating) {
                var name by remember { mutableStateOf("") }
                val focus = remember { FocusRequester() }
                LaunchedEffect(Unit) { focus.requestFocus() }
                val create = {
                    closeAfter {
                        Playlists.create(name, ids)
                        if (ids.isNotEmpty()) notice("Added to playlist")
                    }
                }
                SheetTopBar(
                    if (startCreating) Icons.Rounded.Close else Icons.Rounded.ChevronLeft,
                    { if (startCreating) closeAfter {} else creating = false },
                    confirmEnabled = name.isNotBlank(),
                    onConfirm = create,
                ) {
                    Text(
                        "New playlist",
                        color = GhostlyColors.Text,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f),
                    )
                }
                Box(Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 18.dp)) {
                    if (name.isEmpty()) {
                        Text(
                            "Playlist name",
                            color = GhostlyColors.TextSecondary,
                            fontSize = 26.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    BasicTextField(
                        name,
                        { name = it },
                        singleLine = true,
                        textStyle = TextStyle(
                            color = GhostlyColors.Text,
                            fontSize = 26.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = Inter,
                        ),
                        cursorBrush = SolidColor(GhostlyColors.Text),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { if (name.isNotBlank()) create() }),
                        modifier = Modifier.fillMaxWidth().focusRequester(focus),
                    )
                }
                Text(
                    "Saved on this phone.",
                    color = GhostlyColors.TextSecondary,
                    fontSize = 14.sp,
                    modifier = Modifier.padding(horizontal = 22.dp),
                )
            } else {
                SheetTopBar(
                    Icons.Rounded.Close,
                    { closeAfter {} },
                    confirmEnabled = selected.isNotEmpty(),
                    onConfirm = {
                        closeAfter {
                            val result = Playlists.add(selected, ids)
                            notice(
                                when {
                                    result.added > 1 -> "Added to ${result.added} playlists"
                                    result.added == 1 -> "Added to playlist"
                                    result.alreadyThere > 0 -> "Already in that playlist"
                                    else -> "Couldn't add"
                                },
                            )
                        }
                    },
                ) { Spacer(Modifier.weight(1f)) }
                if (song != null) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        AlbumArt(song, Modifier.size(52.dp), corner = 7.dp)
                        Column(Modifier.padding(start = 14.dp)) {
                            Text(
                                song.title,
                                color = GhostlyColors.Text,
                                fontSize = 17.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                song.artist,
                                color = GhostlyColors.TextSecondary,
                                fontSize = 15.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    HorizontalDivider(thickness = 0.5.dp, color = GhostlyColors.Outline)
                } else if (songs.size > 1) {
                    Text(
                        countText(songs.size, "song"),
                        color = GhostlyColors.Text,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 22.dp, vertical = 12.dp),
                    )
                    HorizontalDivider(thickness = 0.5.dp, color = GhostlyColors.Outline)
                }
                Text(
                    "ADD TO PLAYLIST",
                    color = GhostlyColors.TextSecondary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(start = 22.dp, top = 18.dp, bottom = 6.dp),
                )
                Row(
                    Modifier.fillMaxWidth().clickable { creating = true }.padding(horizontal = 22.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier.size(44.dp).clip(RoundedCornerShape(7.dp)).background(GhostlyColors.Card),
                        Alignment.Center,
                    ) {
                        Icon(BitChordIcons.Plus, null, tint = GhostlyColors.Text, modifier = Modifier.size(22.dp))
                    }
                    Text(
                        "New playlist",
                        color = GhostlyColors.Text,
                        fontSize = 17.sp,
                        modifier = Modifier.padding(start = 16.dp),
                    )
                }
                HorizontalDivider(Modifier.padding(vertical = 6.dp), thickness = 0.5.dp, color = GhostlyColors.Outline)
                LazyColumn(Modifier.weight(1f), contentPadding = WindowInsets.navigationBars.asPaddingValues()) {
                    items(all, key = { it.id }) { playlist ->
                        val ticked = playlist.id in selected
                        Row(
                            Modifier.fillMaxWidth().clickable {
                                selected = if (ticked) selected - playlist.id else selected + playlist.id
                            }
                                .padding(horizontal = 22.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            PlaylistCover(playlist, library, Modifier.size(44.dp), corner = 7.dp)
                            Column(Modifier.weight(1f).padding(start = 16.dp)) {
                                Text(
                                    playlist.title,
                                    color = GhostlyColors.Text,
                                    fontSize = 17.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    countText(playlist.songIds.size, "song"),
                                    color = GhostlyColors.TextSecondary,
                                    fontSize = 14.sp,
                                )
                            }
                            Icon(
                                if (ticked) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                                null,
                                tint = if (ticked) GhostlyColors.Text else GhostlyColors.TextSecondary,
                                modifier = Modifier.size(24.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SheetTopBar(
    leading: ImageVector,
    onLeading: () -> Unit,
    confirmEnabled: Boolean,
    onConfirm: () -> Unit,
    title: @Composable RowScope.() -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onLeading) { Icon(leading, null, tint = GhostlyColors.Text) }
        title()
        IconButton(onClick = onConfirm, enabled = confirmEnabled) {
            Icon(
                Icons.Rounded.Check,
                "Done",
                tint = if (confirmEnabled) GhostlyColors.Text else GhostlyColors.TextSecondary.copy(alpha = 0.4f),
            )
        }
    }
}
