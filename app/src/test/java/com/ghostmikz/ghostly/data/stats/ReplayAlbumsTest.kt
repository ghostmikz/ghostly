package com.ghostmikz.ghostly.data.stats

import android.content.Context
import android.content.ContextWrapper
import com.ghostmikz.ghostly.data.MusicRepository
import com.ghostmikz.ghostly.data.song
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ReplayAlbumsTest {
    @get:Rule val folder = TemporaryFolder()

    private val context = object : ContextWrapper(null) {
        override fun getApplicationContext(): Context = this

        override fun getFilesDir(): File = folder.root
    }

    private fun disc(id: Long, albumId: Long, folder: String, album: String = "Double") =
        song(id, "S$id", album = album, albumId = albumId).copy(folder = folder)

    @Test fun discsInTheirOwnFoldersAreOneAlbum() = runBlocking {
        val first = disc(1, 9, "Music/D/CD1")
        val second = disc(2, 5, "Music/D/CD2")
        val other = disc(3, 7, "Music/O", album = "Other")
        // Same title, but not a disc folder: another album, or a copy.
        val sameTitle = disc(4, 8, "Music/Copy")
        val songs = listOf(first, second, other, sameTitle)
        val library = MusicRepository.libraryFrom(songs, filterNonMusic = false, hidden = emptySet())
        ListeningStats.init(context)
        ListeningStats.record(first, emptyList(), 60_000, countsAsPlay = true)
        ListeningStats.record(second, emptyList(), 50_000, countsAsPlay = true)
        ListeningStats.record(other, emptyList(), 90_000, countsAsPlay = true)
        ListeningStats.record(sameTitle, emptyList(), 10_000, countsAsPlay = true)
        // Deleted from the phone since.
        ListeningStats.record(disc(5, 99, "Music/Gone", album = "Gone"), emptyList(), 5_000, countsAsPlay = true)

        for (period in listOf(ReplayPeriod.ALL_TIME, ReplayPeriod.THIS_WEEK)) {
            val replay = ListeningStats.summary(period).withAlbumsJoined(library)
            val rows = replay.albums.map { Triple(it.title, it.ms, it.plays) }
            assertEquals(
                listOf(
                    Triple("Double", 110_000L, 2),
                    Triple("Other", 90_000L, 1),
                    Triple("Double", 10_000L, 1),
                    Triple("Gone", 5_000L, 1),
                ),
                rows,
            )
            assertEquals(4, replay.distinctAlbums)
            assertEquals("1:9", replay.albums.first().artwork)
        }
    }
}
