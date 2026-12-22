package com.ghostmikz.ghostly.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ghostmikz.ghostly.data.Library
import com.ghostmikz.ghostly.data.matchesQuery
import com.ghostmikz.ghostly.data.matchesWords
import com.ghostmikz.ghostly.ui.icons.BitChordIcons

@Composable
fun SearchScreen(library: Library, currentId: Long?, actions: LibraryActions, bottomPad: Dp) {
    var query by rememberSaveable { mutableStateOf("") }
    val trimmedQuery = query.trim()
    val songs = remember(library, trimmedQuery) {
        if (trimmedQuery.isEmpty()) {
            emptyList()
        } else {
            library.songs.filter { it.matchesQuery(trimmedQuery) }
        }
    }
    val albums =
        remember(library, trimmedQuery) {
            if (trimmedQuery.isEmpty()) {
                emptyList()
            } else {
                library.albums.filter {
                    matchesWords(trimmedQuery, it.title, it.artist)
                }
            }
        }
    val artists =
        remember(library, trimmedQuery) {
            if (trimmedQuery.isEmpty()) emptyList() else library.artists.filter { matchesWords(trimmedQuery, it.name) }
        }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = bottomPad)) {
        item {
            TopBarSpace()
            BigTitle("Search")
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).height(48.dp)
                    .clip(RoundedCornerShape(14.dp)).background(GhostlyColors.Card).padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(BitChordIcons.Search, null, tint = GhostlyColors.TextSecondary, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                Box(Modifier.weight(1f)) {
                    if (query.isEmpty()) {
                        Text(
                            "Artists, Songs, Albums",
                            color = GhostlyColors.TextSecondary,
                            fontSize = 17.sp,
                        )
                    }
                    BasicTextField(
                        query,
                        { query = it },
                        singleLine = true,
                        textStyle = TextStyle(color = GhostlyColors.Text, fontSize = 17.sp, fontFamily = Inter),
                        cursorBrush = SolidColor(GhostlyColors.Accent),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (query.isNotEmpty()) {
                    Icon(
                        Icons.Rounded.Cancel,
                        "Clear",
                        tint = GhostlyColors.TextSecondary,
                        modifier = Modifier.size(22.dp).clickable { query = "" },
                    )
                }
            }
        }
        if (trimmedQuery.isNotEmpty() && songs.isEmpty() && albums.isEmpty() && artists.isEmpty()) {
            item {
                Text(
                    "No results for \"$trimmedQuery\".",
                    color = GhostlyColors.TextSecondary,
                    fontSize = 16.sp,
                    modifier = Modifier.padding(16.dp),
                )
            }
        }
        if (artists.isNotEmpty()) {
            item { ShelfTitle("Artists") }
            items(artists.take(5), key = { "ar" + it.name }) { artist ->
                ArtistRow(artist) { actions.openArtist(artist.name) }
            }
        }
        if (albums.isNotEmpty()) {
            item {
                Shelf("Albums", albums, {
                    "al" + it.id
                }) { album ->
                    SquareCard(album.songs.first(), album.title, album.artist, 150.dp) { actions.openAlbum(album.id) }
                }
            }
        }
        if (songs.isNotEmpty()) {
            item { ShelfTitle("Songs") }
            itemsIndexed(songs, key = { _, song -> "s" + song.id }) { i, song ->
                SongRow(
                    song,
                    song.id == currentId,
                    { actions.play(songs, i, false, "Search") },
                    { SongMenuItems(song, actions, it) },
                    onPlayNext = { actions.playNext(song) },
                )
            }
        }
    }
}
