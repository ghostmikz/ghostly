package com.ghostmikz.ghostly.data

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Immutable: the lazy [searchText] would otherwise make Compose treat a song as
 * changeable and compare rows by instance instead of by their fields.
 */
@Immutable
data class Song(
    val id: Long,
    val title: String,
    val artist: String,
    val album: String,
    val albumId: Long,
    val durationMs: Long,
    val track: Int,
    val year: Int,
    val dateAdded: Long,
    val folder: String,
    val isWav: Boolean = false,
    /** When the file last changed, in seconds (MediaStore DATE_MODIFIED), for BitChord's sort. */
    val dateModified: Long = 0,
    /** MediaStore's IS_MUSIC: false for recordings, ringtones and the like. */
    val isMusic: Boolean = true,
    /** The file's name on the phone (DISPLAY_NAME). */
    val fileName: String = "",
) {
    val uri: Uri get() = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)
    val albumArtUri: Uri get() = ContentUris.withAppendedId(ALBUM_ART, albumId)

    /** What a search looks in, folded once rather than on every letter typed. */
    internal val searchText: String by lazy(LazyThreadSafetyMode.PUBLICATION) {
        searchTextOf(title, artist, album, fileName.substringBeforeLast('.'))
    }

    companion object {
        val ALBUM_ART: Uri by lazy { Uri.parse("content://media/external/audio/albumart") }
    }
}

data class Album(val id: Long, val title: String, val artist: String, val year: Int, val songs: List<Song>)

data class Artist(val name: String, val songs: List<Song>, val albums: List<Album>)

data class Library(
    val songs: List<Song> = emptyList(),
    val albums: List<Album> = emptyList(),
    val artists: List<Artist> = emptyList(),
    /** The lead artist's name for each credit that names several. */
    private val leads: Map<String, String> = emptyMap(),
) {
    /** By every id Android gave its songs: an album in several folders has more than one. */
    private val albumsById: Map<Long, Album> by lazy {
        HashMap<Long, Album>().apply { albums.forEach { a -> a.songs.forEach { put(it.albumId, a) } } }
    }
    private val artistsByName: Map<String, Artist> by lazy { artists.associateBy { it.name.lowercase() } }

    /** The album a song with this [Song.albumId] is in. */
    fun album(albumId: Long): Album? = albumsById[albumId]

    /** The artist called [name], or for a song's whole credit ("A feat. B") the lead one. */
    fun artist(name: String): Artist? = artistsByName[(leads[name] ?: name).lowercase()]
}

/** Reads every music file Android's media scanner knows about. Nothing online. */
object MusicRepository {
    private const val UNKNOWN = "<unknown>"

    /**
     * Words in a folder's name that mean it holds sounds rather than music (used by
     * "Filter non-music audio"). Whole words, so "Call recordings" is filtered but
     * "Callum" or "Voices" is not.
     */
    private val NON_MUSIC_WORDS = setOf(
        "recordings", "recording", "recorder", "call", "calls", "voice", "notifications", "ringtones",
        "alarms", "audiobooks", "audiobook", "podcasts", "podcast",
        // Names phones write as one word.
        "voicenotes", "voicerecorder", "callrecordings", "callrecorder", "soundrecorder",
    )
    private val WORD_SPLIT = Regex("[^\\p{L}\\p{N}]+")

    internal fun isNonMusicFolder(folder: String): Boolean =
        folder.lowercase().split(WORD_SPLIT).any { it in NON_MUSIC_WORDS }

    /** Whether [folder] is one of [skipped] or inside one. */
    internal fun isSkippedFolder(folder: String, skipped: Set<String>): Boolean =
        skipped.isNotEmpty() && skipped.any { folder == it || folder.startsWith("$it/") }

    /** [includeHidden] also lists the songs hidden in Settings (the saved queue, the Hidden songs page). */
    suspend fun load(context: Context, filterNonMusic: Boolean = true, includeHidden: Boolean = false): Library {
        val all = scan(context)
        return withContext(Dispatchers.Default) {
            libraryFrom(
                all, filterNonMusic,
                if (includeHidden) emptySet() else Prefs.hiddenSongs.value,
                if (includeHidden) emptySet() else Prefs.skippedFolders.value,
            )
        }
    }

    /** Every audio file on the phone, hidden ones and non-music included. */
    suspend fun scan(context: Context): List<Song> = withContext(Dispatchers.IO) { querySongs(context) }

    /** The library made of [all] (from [scan]), with the filter, the hidden songs and the skipped folders taken out. */
    fun libraryFrom(all: List<Song>, filterNonMusic: Boolean, hidden: Set<Long>, skippedFolders: Set<String> = emptySet()): Library {
        val songs = all.filter { s ->
            s.id !in hidden && !isSkippedFolder(s.folder, skippedFolders) && (
                !filterNonMusic || (
                    s.isMusic && s.durationMs >= 30_000 && !s.isWav &&
                        !isNonMusicFolder(s.folder)
                    )
                )
        }
        val credits = ArtistCredits(songs.map { it.artist })
        val albums = AlbumParts.join(songs.groupBy { it.albumId }) { credits.of(it.artist) }.map { list ->
            // The disc from the tag, or else from a folder named "CD2".
            val sorted = list.sortedWith(compareBy(
                { s -> (s.track / 1000).takeIf { it > 0 } ?: AlbumParts.discOf(s.folder) },
                { it.track % 1000 }, { it.title.lowercase() },
            ))
            Album(
                id = list.minOf { it.albumId },
                title = sorted.first().album,
                artist = sorted.groupingBy { it.artist }.eachCount().maxBy { it.value }.key,
                year = sorted.maxOf { it.year },
                songs = sorted,
            )
        }.sortedByName { it.title }
        // Each artist's albums in one pass over the albums (already in name order).
        val albumsByArtist = HashMap<String, MutableList<Album>>()
        for (album in albums) {
            album.songs.flatMapTo(HashSet()) { s -> credits.of(s.artist).map { it.lowercase() } }.forEach { albumsByArtist.getOrPut(it) { ArrayList() } += album }
        }
        // A song is under every artist it names; "Kiyo" and "kiyo" are one, spelled the way most songs do.
        val songsByArtist = LinkedHashMap<String, MutableList<Pair<String, Song>>>()
        for (song in songs) for (name in credits.of(song.artist)) {
            songsByArtist.getOrPut(name.lowercase()) { ArrayList() } += name to song
        }
        val artists = songsByArtist.map { (key, list) ->
            Artist(
                name = list.groupingBy { it.first }.eachCount().maxBy { it.value }.key,
                songs = list.map { it.second }.sortedByName { it.title },
                albums = albumsByArtist[key].orEmpty(),
            )
        }.sortedByName { it.name }
        val leads = songs.mapTo(HashSet()) { it.artist }.associateWith { credits.of(it).first() }.filter { (credit, lead) -> credit != lead }
        return Library(songs.sortedByName { it.title }, albums, artists, leads)
    }

    /** What the duplicate finder shows about each copy: its file name, format, size and bitrate. */
    data class FileInfo(val name: String, val format: String, val bytes: Long, val kbps: Int)

    suspend fun fileInfo(context: Context, songs: List<Song>): Map<Long, FileInfo> = withContext(Dispatchers.IO) {
        if (songs.isEmpty()) return@withContext emptyMap()
        val durations = songs.associate { it.id to it.durationMs }
        val cols = buildList {
            add(MediaStore.Audio.Media._ID); add(MediaStore.Audio.Media.DISPLAY_NAME)
            add(MediaStore.Audio.Media.MIME_TYPE); add(MediaStore.Audio.Media.SIZE)
            if (Build.VERSION.SDK_INT >= 30) add(MediaStore.Audio.Media.BITRATE)
        }.toTypedArray()
        val out = HashMap<Long, FileInfo>()
        songs.map { it.id }.chunked(500).forEach { chunk ->
            runCatching {
                context.contentResolver.query(
                    MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, cols,
                    "${MediaStore.Audio.Media._ID} IN (${chunk.joinToString(",")})", null, null,
                )?.use { c ->
                    while (c.moveToNext()) {
                        val id = c.getLong(0)
                        val name = c.getString(1).orEmpty()
                        val bytes = c.getLong(3)
                        val tagged = if (Build.VERSION.SDK_INT >= 30) c.getLong(4) / 1000 else 0L
                        val kbps = likelyKbps(tagged, bytes, durations[id] ?: 0L)
                        out[id] = FileInfo(name, formatName(c.getString(2).orEmpty(), name), bytes, kbps.toInt())
                    }
                }
            }
        }
        out
    }

    private fun formatName(mime: String, name: String): String = when {
        mime == "audio/mpeg" -> "MP3"
        "flac" in mime -> "FLAC"
        "opus" in mime -> "Opus"
        "ogg" in mime || "vorbis" in mime -> "OGG"
        "wav" in mime -> "WAV"
        "mp4" in mime || "m4a" in mime || "aac" in mime -> name.substringAfterLast('.', "M4A").uppercase()
        else -> name.substringAfterLast('.', "").uppercase().ifEmpty { "Audio" }
    }

    private fun querySongs(context: Context): List<Song> {
        val folderCol = if (Build.VERSION.SDK_INT >= 29) MediaStore.Audio.Media.RELATIVE_PATH else MediaStore.Audio.Media.DATA
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.TRACK,
            MediaStore.Audio.Media.YEAR,
            MediaStore.Audio.Media.DATE_ADDED,
            MediaStore.Audio.Media.DATE_MODIFIED,
            folderCol,
            MediaStore.Audio.Media.MIME_TYPE,
            MediaStore.Audio.Media.IS_MUSIC,
            MediaStore.Audio.Media.DISPLAY_NAME,
        )
        // Every audio file (recordings, notes...), like BitChord with the filter off;
        // the filter is applied afterwards ([libraryFrom]).
        val selection = "${MediaStore.Audio.Media.DURATION} > 0"
        val out = ArrayList<Song>()
        context.contentResolver.query(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, projection, selection, null, null,
        )?.use { c ->
            val iId = c.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val iTitle = c.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
            val iArtist = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
            val iAlbum = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
            val iAlbumId = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
            val iDur = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
            val iTrack = c.getColumnIndexOrThrow(MediaStore.Audio.Media.TRACK)
            val iYear = c.getColumnIndexOrThrow(MediaStore.Audio.Media.YEAR)
            val iAdded = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_ADDED)
            val iModified = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_MODIFIED)
            val iFolder = c.getColumnIndexOrThrow(folderCol)
            val iMime = c.getColumnIndexOrThrow(MediaStore.Audio.Media.MIME_TYPE)
            val iIsMusic = c.getColumnIndexOrThrow(MediaStore.Audio.Media.IS_MUSIC)
            val iName = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)
            while (c.moveToNext()) {
                var folder = c.getString(iFolder).orEmpty()
                if (Build.VERSION.SDK_INT < 29) folder = folder.substringBeforeLast('/', "")
                out += Song(
                    id = c.getLong(iId),
                    title = c.getString(iTitle)?.takeIf { it.isNotBlank() } ?: "Unknown title",
                    artist = c.getString(iArtist)?.takeIf { it.isNotBlank() && it != UNKNOWN } ?: "Unknown artist",
                    album = c.getString(iAlbum)?.takeIf { it.isNotBlank() && it != UNKNOWN } ?: "Unknown album",
                    albumId = c.getLong(iAlbumId),
                    durationMs = c.getLong(iDur),
                    track = c.getInt(iTrack),
                    year = c.getInt(iYear),
                    dateAdded = c.getLong(iAdded),
                    folder = folder.trimEnd('/'),
                    isWav = c.getString(iMime).orEmpty().contains("wav"),
                    dateModified = c.getLong(iModified),
                    isMusic = c.getInt(iIsMusic) != 0,
                    fileName = c.getString(iName).orEmpty(),
                )
            }
        }
        return out
    }
}

/** BitChord's LocalMusicSort: the stable, persisted order of the on-device library. */
enum class LocalMusicSort(val label: String) {
    TITLE_ASC("Alphabetical (A to Z)"),
    TITLE_DESC("Alphabetical (Z to A)"),
    DATE_ADDED("Date added (newest first)"),
    DATE_MODIFIED("Date modified (newest first)"),
}

/** BitChord's sortedForLibrary: a song list in the order the sort menu picked. */
fun List<Song>.sortedForLibrary(order: LocalMusicSort): List<Song> = when (order) {
    LocalMusicSort.TITLE_ASC -> sortedByName { it.title }
    LocalMusicSort.TITLE_DESC -> sortedByName(descending = true) { it.title }
    LocalMusicSort.DATE_ADDED -> sortedWith(
        compareByDescending<Song> { it.dateAdded }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.title },
    )
    LocalMusicSort.DATE_MODIFIED -> sortedWith(
        compareByDescending<Song> { it.dateModified }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.title },
    )
}

/**
 * A file's bitrate in kbps: the tagged one, unless size over length says it is far
 * too low. Size over length is a little high for a file with a big cover, but right
 * for a VBR MP3, where the scanner reads one frame's rate (32 kbps for a 258 kbps file).
 */
internal fun likelyKbps(taggedKbps: Long, bytes: Long, durationMs: Long): Long {
    val estimate = if (durationMs > 0 && bytes > 0) bytes * 8 / durationMs else 0L
    return if (taggedKbps > 0 && taggedKbps * 2 >= estimate) taggedKbps else estimate
}
