package com.ghostmikz.ghostly.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ghostmikz.ghostly.data.History
import com.ghostmikz.ghostly.data.Library
import com.ghostmikz.ghostly.data.Prefs
import com.ghostmikz.ghostly.data.Song
import com.ghostmikz.ghostly.data.stats.ListeningStats
import com.ghostmikz.ghostly.data.stats.ReplayPeriod
import com.ghostmikz.ghostly.ui.icons.BitChordIcons
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale
import kotlin.random.Random

private data class Mix(
    val label: String,
    val title: String,
    val text: String,
    val color: Color,
    val songs: List<Song>,
    val shuffle: Boolean,
)

@Composable
fun HomeScreen(library: Library, actions: LibraryActions, bottomPad: Dp, loading: Boolean = false) {
    val stats by History.stats.collectAsState()
    val favIds by History.favorites.collectAsState()
    val songs = library.songs
    val byId = remember(songs) { songs.associateBy { it.id } }

    val recent = remember(stats, byId) {
        stats.entries.sortedByDescending { it.value.lastPlayed }.mapNotNull { byId[it.key] }.take(15)
    }
    val most = remember(stats, byId) {
        History.mostPlayed(stats).mapNotNull { byId[it] }.take(25)
    }
    val added = remember(songs) { songs.sortedByDescending { it.dateAdded }.take(25) }
    val favorites = remember(favIds, byId) { favIds.mapNotNull { byId[it] } }
    // Changes once a day, so the shelf doesn't jump around on every visit.
    val dailyAlbums = remember(library.albums) {
        library.albums.shuffled(Random(LocalDate.now().toEpochDay())).take(12)
    }
    val dailyArtists = remember(library.artists) {
        library.artists.shuffled(Random(LocalDate.now().toEpochDay() + 7)).take(12)
    }

    val randomPicks = remember(songs) { songs.shuffled().take(30) }
    val recentAlbums = remember(stats, byId, library.albums) {
        stats.entries.sortedByDescending { it.value.lastPlayed }
            .mapNotNull { e -> byId[e.key]?.let { library.album(it.albumId) } }.distinctBy { it.id }.take(12)
    }
    val recentArtists = remember(stats, byId, library.artists) {
        stats.entries.sortedByDescending { it.value.lastPlayed }
            .mapNotNull { e -> byId[e.key]?.let { library.artist(it.artist) } }.distinctBy { it.name }.take(12)
    }
    val topWeek by produceState(emptyList<Song>(), byId, stats) {
        value = ListeningStats
            .summary(ReplayPeriod.THIS_WEEK).songs
            .mapNotNull { byId[it.song.id] }.take(15)
    }
    // What was played most in this month of an earlier year.
    val lostMemories by produceState<Pair<YearMonth, List<Song>>?>(null, byId) {
        val stats = ListeningStats
        value = stats.earlierYearsOf(YearMonth.now()).firstNotNullOfOrNull { month ->
            stats.topSongIdsIn(month).mapNotNull { byId[it] }.takeIf { it.size >= 3 }?.let { month to it }
        }
    }

    val mixes = buildList {
        add(
            Mix(
                "Mix for You",
                "Shuffle All",
                "Every song on this phone, in a random order.",
                Color(0xFF33AEF0),
                songs,
                true,
            ),
        )
        if (randomPicks.size >=
            3
        ) {
            add(
                Mix(
                    "Something different",
                    "Random Picks",
                    "A new handful of your songs every visit.",
                    Color(0xFFF08A3E),
                    randomPicks,
                    false,
                ),
            )
        }
        if (most.size >=
            3
        ) {
            add(
                Mix(
                    "Made from your plays",
                    "On Repeat",
                    "The songs you keep coming back to.",
                    Color(0xFF8E5BF0),
                    most,
                    false,
                ),
            )
        }
        if (favorites.isNotEmpty()) {
            add(
                Mix(
                    "Liked by you",
                    "Liked",
                    "${countText(favorites.size, "song")} you liked.",
                    GhostlyColors.Accent,
                    favorites,
                    true,
                ),
            )
        }
        add(
            Mix(
                "Fresh on your phone",
                "Recently Added",
                "The newest files in your library.",
                Color(0xFF2FB874),
                added,
                false,
            ),
        )
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = bottomPad)) {
        item {
            TopBarSpace()
            BigTitle("Listen Now")
        }
        // An empty list while loading doesn't mean there is no music.
        if (songs.isEmpty() && !loading) {
            item {
                val skippedFolders by Prefs.skippedFolders.collectAsState()
                Text(
                    if (skippedFolders.isNotEmpty()) {
                        "No music to show. Some folders are turned off in Settings > Local Music > Folders."
                    } else {
                        "No music on this phone yet. Copy some audio files (for example into the Music folder) and they show up here."
                    },
                    color = GhostlyColors.TextSecondary,
                    fontSize = 16.sp,
                    modifier = Modifier.padding(16.dp),
                )
            }
            return@LazyColumn
        }
        item {
            ShelfTitle("Top Picks for You")
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                items(mixes, key = { it.title }) { mix ->
                    MixCard(mix) { actions.play(mix.songs, 0, mix.shuffle, mix.title) }
                }
            }
        }
        item {
            Shelf("Recently Played", recent, { "r" + it.id }) { song ->
                SquareCard(song, song.title, song.artist) {
                    actions.play(recent, recent.indexOf(song), false, "Recently Played")
                }
            }
        }
        item {
            Shelf("Top This Week", topWeek, { "w" + it.id }) { song ->
                SquareCard(song, song.title, song.artist) {
                    actions.play(topWeek, topWeek.indexOf(song), false, "Top This Week")
                }
            }
        }
        lostMemories?.let { (month, memories) ->
            item {
                val name = month.month.getDisplayName(TextStyle.FULL, Locale.getDefault()) + " " + month.year
                Shelf("Lost Memories \u00b7 $name", memories, { "lm" + it.id }) { song ->
                    SquareCard(song, song.title, song.artist) {
                        actions.play(memories, memories.indexOf(song), false, "Lost Memories")
                    }
                }
            }
        }
        item {
            Shelf("Recent Albums", recentAlbums, { "ra" + it.id }) { album ->
                SquareCard(album.songs.first(), album.title, album.artist) { actions.openAlbum(album.id) }
            }
        }
        item {
            Shelf("Albums for You", dailyAlbums, { "a" + it.id }) { album ->
                SquareCard(album.songs.first(), album.title, album.artist) { actions.openAlbum(album.id) }
            }
        }
        item {
            Shelf("Recently Added", added.take(15), { "n" + it.id }) { song ->
                SquareCard(song, song.title, song.artist) {
                    actions.play(added, added.indexOf(song), false, "Recently Added")
                }
            }
        }
        item {
            Shelf("Most Played", most.take(15), { "m" + it.id }) { song ->
                SquareCard(
                    song,
                    song.title,
                    (stats[song.id]?.count ?: 0).let {
                        if (it ==
                            1
                        ) {
                            "1 play"
                        } else {
                            "$it plays"
                        }
                    },
                ) { actions.play(most, most.indexOf(song), false, "Most Played") }
            }
        }
        item {
            Shelf("Recent Artists", recentArtists, { "rar" + it.name }) { artist ->
                SquareCard(artist.songs.first(), artist.name, "", 130.dp, round = true) {
                    actions.openArtist(artist.name)
                }
            }
        }
        item {
            Shelf("Artists", dailyArtists, { "ar" + it.name }) { artist ->
                SquareCard(artist.songs.first(), artist.name, "", 130.dp, round = true) {
                    actions.openArtist(artist.name)
                }
            }
        }
    }
}

@Composable
private fun MixCard(mix: Mix, onClick: () -> Unit) {
    Box(
        Modifier.width(250.dp).height(320.dp).bounceClick(scaleDown = 0.96f, onClick = onClick)
            .clip(RoundedCornerShape(20.dp)).background(mix.color),
    ) {
        // Real cover art from a song in this mix (no drawn decoration); plain color if none has art.
        val context = LocalContext.current
        val cover by produceState<Bitmap?>(null, mix.songs) {
            value = mix.songs.take(12).firstNotNullOfOrNull { ArtCache.load(context, it, 600) }
        }
        cover?.let {
            Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            Box(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(
                        0.35f to Color.Transparent,
                        1f to Color.Black.copy(alpha = 0.75f),
                    ),
                ),
            )
        }
        Column(Modifier.align(Alignment.BottomStart).padding(18.dp)) {
            Text(mix.label, color = Color.White.copy(alpha = 0.85f), fontSize = 14.sp)
            Text(
                mix.title,
                color = Color.White,
                fontSize = 24.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = (-0.4).sp,
            )
            Text(mix.text, color = Color.White.copy(alpha = 0.9f), fontSize = 15.sp, lineHeight = 19.sp)
        }
    }
}
