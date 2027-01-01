/* Ported from BitChord's ListeningStats (https://github.com/kushagrasinghx/BitChord, GPLv3). */
package com.ghostmikz.ghostly.data.stats

import android.content.Context
import android.util.Log
import com.ghostmikz.ghostly.data.Library
import com.ghostmikz.ghostly.data.Song
import java.io.File
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/**
 * What this phone has listened to, kept only on this phone. Totals are added up as music plays
 * rather than logged per play, so the data stays small. There is one JSON file per calendar month,
 * and only the open month is held in memory.
 */
object ListeningStats {

    private lateinit var directory: File

    /** For the genre lookups in [ListeningRecorder]. */
    internal lateinit var appContext: Context
        private set

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    /**
     * The month being written to. Guarded by [lock], since a sample touches several maps that must stay
     * in agreement.
     */
    private var open: OpenBucket? = null

    private val lock = Any()

    /** Whether [open] has changes not yet on disk. */
    private var dirty = false

    /**
     * Its own scope, because the playback service's runs on the main thread. [writeLock] serialises the
     * writes.
     */
    private val writer = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val writeLock = Mutex()

    /** Bumped by every write and import, so [summary] knows when its cached answer is out of date. */
    @Volatile
    private var version = 0L

    /** The last summary, and what it was computed from. */
    private var cached: Cached? = null

    private class Cached(val period: ReplayPeriod, val version: Long, val day: LocalDate, val summary: ReplaySummary)

    /** Only the first call does anything. */
    @Synchronized
    fun init(context: Context) {
        if (ready) return
        appContext = context.applicationContext
        directory = File(context.filesDir, DIRECTORY)
        // Reads the month now, or the first playback sample would parse it on the main thread.
        writer.launch { synchronized(lock) { bucketFor(YearMonth.now()) } }
    }

    private val ready: Boolean get() = this::directory.isInitialized

    /**
     * Adds [playedMs] of [song] to the current month. [countsAsPlay] is decided by [ListeningRecorder],
     * once per listen. [genres] are the file's own tags, when known.
     */
    fun record(song: Song, genres: List<String>, playedMs: Long, countsAsPlay: Boolean) {
        if (!ready) return
        if (playedMs <= 0 && !countsAsPlay) return
        if (song.id < 0) return
        val now = System.currentTimeMillis()
        val dateTime = Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault())
        val dayKey = dateTime.toLocalDate().toString()
        val art = artRef(song)
        val albumName = song.album.takeIf { it.isNotBlank() && it != UNKNOWN_ALBUM }
        val albumId = song.albumId.takeIf { it >= 0 }?.toString()
        synchronized(lock) {
            val bucket = bucketFor(YearMonth.from(dateTime))
            val track = bucket.tracks.getOrPut(song.id.toString()) {
                TrackEntry(
                    id = song.id.toString(),
                    title = song.title,
                    artist = song.artist,
                    album = albumName,
                    albumId = albumId,
                    art = art,
                )
            }
            track.ms += playedMs
            track.last = now
            // The genre lands while the track is already playing.
            if (track.album == null) track.album = albumName
            if (track.albumId == null) track.albumId = albumId
            if (track.art == null) track.art = art
            if (track.genres.isEmpty() && genres.isNotEmpty()) track.genres = genres
            if (countsAsPlay) track.plays++

            val trackDay = bucket.trackDays.computeIfAbsent(dayKey) { DayStats() }
            trackDay.ms += playedMs
            if (countsAsPlay) trackDay.plays++

            // Read by weekRange().
            track.days.computeIfAbsent(dayKey) { DayStats() }.also { day ->
                day.ms += playedMs
                if (countsAsPlay) day.plays++
            }

            // The lead artist, or a collaboration would be charted as a separate artist.
            song.artist.takeIf { it != UNKNOWN_ARTIST }?.let(::primaryArtist)?.let { name ->
                val artist = bucket.artists.getOrPut(name.lowercase(Locale.ROOT)) {
                    NameEntry(name = name, art = art)
                }
                artist.ms += playedMs
                if (countsAsPlay) artist.plays++

                val artistDay = bucket.artistDays.computeIfAbsent(dayKey) { DayStats() }
                artistDay.ms += playedMs
                if (countsAsPlay) artistDay.plays++

                // Read by weekRange().
                artist.days.computeIfAbsent(dayKey) { DayStats() }.also { day ->
                    day.ms += playedMs
                    if (countsAsPlay) day.plays++
                }
            }

            albumName?.trim()?.takeIf { it.isNotEmpty() }?.let { name ->
                // The album id is stable across artist credits; the name and artist are the fallback.
                val key = albumKey(albumId, name, song.artist)
                val album = bucket.albums.getOrPut(key) {
                    NameEntry(name = name, sub = song.artist, art = art)
                }
                album.ms += playedMs
                if (countsAsPlay) album.plays++
                if (album.id == null) album.id = albumId

                val albumDay = bucket.albumDays.computeIfAbsent(dayKey) { DayStats() }
                albumDay.ms += playedMs
                if (countsAsPlay) albumDay.plays++

                // Read by weekRange().
                album.days.computeIfAbsent(dayKey) { DayStats() }.also { day ->
                    day.ms += playedMs
                    if (countsAsPlay) day.plays++
                }
            }

            bucket.hours[dateTime.hour] += playedMs
            val day = dateTime.dayOfMonth
            bucket.days[day] = (bucket.days[day] ?: 0L) + playedMs
            dirty = true
        }
    }

    /** Writes the open month out, if anything has changed. Called every few samples, not on each one. */
    fun flush() {
        pending()?.let { unsaved -> writer.launch { write(unsaved) } }
    }

    /** [flush], for a caller about to read back what it wrote. */
    private suspend fun flushAndAwait() {
        pending()?.let { unsaved -> writer.launch { write(unsaved) }.join() }
    }

    /** A snapshot of the open month, or null when nothing has changed. */
    private fun pending(): Pending? {
        if (!ready) return null
        return synchronized(lock) {
            if (!dirty) return null
            val bucket = open ?: return null
            dirty = false
            Pending(bucket.key, bucket.snapshot(), ++sequence)
        }
    }

    /**
     * Numbered, so the writer can skip a snapshot that is older than the last one written or taken
     * before an import.
     */
    private class Pending(val key: String, val snapshot: StoredBucket, val seq: Long)

    /** Guarded by [lock]. */
    private var sequence = 0L

    /** Guarded by [writeLock]: the newest snapshot written per month. */
    private val writtenSeq = HashMap<String, Long>()
    private var importFloor = 0L

    /** Written aside and renamed, so a kill mid-write leaves the previous month intact. */
    private suspend fun write(pending: Pending) = writeLock.withLock {
        val key = pending.key
        val snapshot = pending.snapshot
        if (pending.seq <= importFloor || pending.seq < (writtenSeq[key] ?: 0L)) return@withLock
        writtenSeq[key] = pending.seq
        runCatching {
            writeFile(key, snapshot)
            version++
        }.onFailure { Log.w(TAG, "Could not write listening bucket $key", it) }
    }

    private fun writeFile(key: String, bucket: StoredBucket) {
        directory.mkdirs()
        val file = File(directory, "$key.json")
        val temporary = File(directory, "$key.json.tmp")
        temporary.writeText(json.encodeToString(StoredBucket.serializer(), bucket))
        if (!temporary.renameTo(file)) {
            // renameTo will not replace a file on some filesystems.
            if (file.delete() && temporary.renameTo(file)) Unit else temporary.delete()
        }
    }

    /** Loads or creates the bucket for [month], retiring the last one. */
    private fun bucketFor(month: YearMonth): OpenBucket {
        val key = month.toString()
        open?.takeIf { it.key == key }?.let { return it }
        // The month rolled over: save the last one before dropping it.
        open?.let { previous ->
            val stale = Pending(previous.key, previous.snapshot(), ++sequence)
            writer.launch { write(stale) }
        }
        val loaded = read(key) ?: StoredBucket(month = key)
        return OpenBucket.of(key, loaded).also {
            open = it
            prune()
        }
    }

    /** The Replay for [period]. Flushes the open month first, so the numbers include what just played. */
    suspend fun summary(period: ReplayPeriod): ReplaySummary = withContext(Dispatchers.IO) {
        flushAndAwait()
        val today = LocalDate.now()
        // The cache is keyed on everything the merge reads, including the day, since periods are relative.
        cached?.takeIf {
            it.period == period && it.version == version && it.day == today
        }?.let { return@withContext it.summary }

        val merged = MergedBucket()
        when {
            period.needsDayFilter() -> {
                // A week may span two months.
                val range = period.range(today)!!
                months().filter { month ->
                    val start = month.atDay(1)
                    val end = month.atEndOfMonth()
                    !(end < range.first || start > range.second)
                }.forEach { month -> read(month.toString())?.let { bucket -> merged.add(bucket, range) } }
            }

            else -> {
                months().filter { period.covers(it, today) }
                    .forEach { month -> read(month.toString())?.let(merged::add) }
            }
        }
        merged.toSummary(period, today).also {
            cached = Cached(period, version, today, it)
        }
    }

    /** The songs played longest in [month], longest first; empty when that month has no record. */
    suspend fun topSongIdsIn(month: YearMonth, limit: Int = 20): List<Long> = withContext(Dispatchers.IO) {
        flushAndAwait()
        read(month.toString())?.tracks.orEmpty()
            .sortedByDescending { it.ms }
            .mapNotNull { it.id.toLongOrNull() }
            .take(limit)
    }

    /** The same month in earlier years that has a record, most recent first. */
    fun earlierYearsOf(month: YearMonth): List<YearMonth> =
        months().filter { it.monthValue == month.monthValue && it.year < month.year }.sortedDescending()

    /** Oldest first. */
    fun months(): List<YearMonth> {
        if (!ready) return emptyList()
        val files = directory.listFiles() ?: return emptyList()
        return files.mapNotNull { file ->
            file.name.removeSuffix(".json").takeIf { it != file.name }
                ?.let { runCatching { YearMonth.parse(it) }.getOrNull() }
        }.sorted()
    }

    private fun read(key: String): StoredBucket? {
        val file = File(directory, "$key.json")
        if (!file.exists()) return null
        return runCatching { json.decodeFromString(StoredBucket.serializer(), file.readText()) }
            .onFailure { Log.w(TAG, "Discarding unreadable listening bucket $key", it) }
            .getOrNull()
    }

    /** Keeps the folder to [KEEP_MONTHS] and each bucket to its caps, dropping the least played first. */
    private fun prune() {
        val existing = months()
        if (existing.size > KEEP_MONTHS) {
            existing.take(existing.size - KEEP_MONTHS).forEach {
                File(directory, "$it.json").delete()
            }
        }
        val bucket = open ?: return
        bucket.tracks.trimTo(MAX_TRACKS) { it.ms }
        bucket.artists.trimTo(MAX_NAMES) { it.ms }
        bucket.albums.trimTo(MAX_NAMES) { it.ms }
    }

    /**
     * Keyed by [key], adding up entries that land on the same key. Keys are recomputed on load, so
     * entries from an older build can collide, and `associateByTo` would drop one.
     */
    private inline fun List<NameEntry>.mergedBy(
        into: LinkedHashMap<String, NameEntry>,
        key: (NameEntry) -> String,
    ): LinkedHashMap<String, NameEntry> {
        forEach { entry ->
            val k = key(entry)
            val existing = into[k]
            if (existing == null) into[k] = entry else existing.absorb(entry)
        }
        return into
    }

    private inline fun <K, V> MutableMap<K, V>.trimTo(limit: Int, crossinline weight: (V) -> Long) {
        if (size <= limit) return
        entries.sortedBy { weight(it.value) }
            .take(size - limit)
            .forEach { remove(it.key) }
    }

    /** Every MediaStore id Replay holds a number for. */
    suspend fun trackIds(): Set<Long> = withContext(Dispatchers.IO) {
        if (!ready) return@withContext emptySet()
        flushAndAwait()
        idsCache?.takeIf { it.first == version }?.let { return@withContext it.second }
        val seen = version
        val ids = months().flatMap { read(it.toString())?.tracks.orEmpty() }.mapNotNull { it.id.toLongOrNull() }.toSet()
        idsCache = seen to ids
        ids
    }

    @Volatile private var idsCache: Pair<Long, Set<Long>>? = null

    /**
     * Moves songs to their new ids ([com.ghostmikz.ghostly.data.SongKeys]). [songs] is the phone's
     * library by id, for the new covers and album ids.
     */
    suspend fun remap(moves: Map<Long, Long>, songs: Map<Long, Song>) {
        if (!ready || moves.isEmpty()) return
        flushAndAwait()
        writeLock.withLock {
            withContext(Dispatchers.IO) {
                // The playback sampler only shares the open month, so only that needs [lock]; the files are covered
                // by [writeLock].
                val openKey = synchronized(lock) {
                    // Snapshots taken before now hold the old ids.
                    importFloor = sequence
                    writtenSeq.clear()
                    val current = open
                    if (current != null) {
                        remapBucket(current.snapshot(), moves, songs)?.let { open = OpenBucket.of(current.key, it) }
                        dirty = true
                    }
                    current?.key
                }
                months().forEach { month ->
                    val key = month.toString()
                    if (key == openKey) return@forEach
                    val bucket = read(key) ?: return@forEach
                    remapBucket(bucket, moves, songs)?.let { moved ->
                        runCatching { writeFile(key, moved) }
                            .onFailure { Log.w(TAG, "Could not move ids in bucket $key", it) }
                    }
                }
                version++
                cached = null
            }
        }
        flush()
    }

    suspend fun exportAll(): List<StoredBucket> {
        if (!ready) return emptyList()
        flushAndAwait()
        return withContext(Dispatchers.IO) { months().mapNotNull { read(it.toString()) } }
    }

    suspend fun exportJson(): String = json.encodeToString(ListSerializer(StoredBucket.serializer()), exportAll())

    /** Reads [text] without changing anything; throws if it is invalid. */
    fun parseImport(text: String): List<StoredBucket> =
        json.decodeFromString(ListSerializer(StoredBucket.serializer()), text)

    /** Replaces everything held with [buckets]. Merging would double the numbers of any month in both. */
    suspend fun importAll(buckets: List<StoredBucket>) = writeLock.withLock {
        if (!ready) return@withLock
        synchronized(lock) {
            // Snapshots taken before now are older than the import.
            importFloor = sequence
            writtenSeq.clear()
            open = null
            dirty = false
            directory.listFiles()?.forEach { it.delete() }
            directory.mkdirs()
            version++
            cached = null
            buckets.forEach { bucket ->
                val key = runCatching { YearMonth.parse(bucket.month).toString() }.getOrNull()
                    ?: return@forEach
                runCatching {
                    File(directory, "$key.json")
                        .writeText(json.encodeToString(StoredBucket.serializer(), bucket))
                }.onFailure { Log.w(TAG, "Could not import bucket $key", it) }
            }
        }
    }

    /** The open month in mutable form; [StoredBucket] is the file format. */
    private class OpenBucket(
        val key: String,
        val tracks: MutableMap<String, TrackEntry>,
        val artists: MutableMap<String, NameEntry>,
        val albums: MutableMap<String, NameEntry>,
        val hours: LongArray,
        val days: MutableMap<Int, Long>,
        /** Keyed by day, "YYYY-MM-DD". */
        val trackDays: MutableMap<String, DayStats> = mutableMapOf(),
        val artistDays: MutableMap<String, DayStats> = mutableMapOf(),
        val albumDays: MutableMap<String, DayStats> = mutableMapOf(),
    ) {
        fun snapshot() = StoredBucket(
            month = key,
            tracks = tracks.values.map { it.copy(days = it.days.deepCopy()) },
            artists = artists.map { (key, entry) -> entry.copy(key = key, days = entry.days.deepCopy()) },
            albums = albums.map { (key, entry) -> entry.copy(key = key, days = entry.days.deepCopy()) },
            hours = hours.toList(),
            days = days.toMap(),
            trackDays = trackDays.deepCopy(),
            artistDays = artistDays.deepCopy(),
            albumDays = albumDays.deepCopy(),
        )

        companion object {
            fun of(key: String, stored: StoredBucket) = OpenBucket(
                key = key,
                tracks = stored.tracks.associateByTo(LinkedHashMap()) { it.id },
                // Re-keyed on the lead artist, to fold in entries an older build filed under a whole credit.
                artists = stored.artists
                    .map { it.copy(name = primaryArtist(it.name) ?: it.name) }
                    .mergedBy(LinkedHashMap()) { it.name.lowercase(Locale.ROOT) },
                albums = stored.albums.mergedBy(LinkedHashMap()) { albumKey(it.id, it.name, it.sub.orEmpty()) },
                hours = LongArray(24) { stored.hours.getOrElse(it) { 0L } },
                days = stored.days.toMutableMap(),
                trackDays = stored.trackDays?.toMutableMap() ?: mutableMapOf(),
                artistDays = stored.artistDays?.toMutableMap() ?: mutableMapOf(),
                albumDays = stored.albumDays?.toMutableMap() ?: mutableMapOf(),
            )
        }
    }

    /** Several months added together, on the way to a [ReplaySummary]. */
    private class MergedBucket {
        val tracks = HashMap<String, TrackEntry>()
        val artists = HashMap<String, NameEntry>()
        val albums = HashMap<String, NameEntry>()
        val hours = LongArray(24)
        val days = HashMap<String, Long>()

        val trackDays = HashMap<String, DayStats>()

        val artistDays = HashMap<String, DayStats>()

        val albumDays = HashMap<String, DayStats>()
        var earliest: String? = null

        private fun addEntries(bucket: StoredBucket) {
            bucket.tracks.forEach { entry ->
                tracks.merge(entry.id, entry.copy(days = entry.days.deepCopy())) { a, b -> a.also { it.absorb(b) } }
            }
            bucket.artists.forEach { entry ->
                val lead = entry.copy(name = primaryArtist(entry.name) ?: entry.name, days = entry.days.deepCopy())
                artists.merge(lead.name.lowercase(Locale.ROOT), lead) { a, b -> a.also { it.absorb(b) } }
            }
            bucket.albums.forEach { entry ->
                val key = albumKey(entry.id, entry.name, entry.sub.orEmpty())
                albums.merge(key, entry.copy(days = entry.days.deepCopy())) { a, b -> a.also { it.absorb(b) } }
            }
        }

        fun add(bucket: StoredBucket) {
            addEntries(bucket)
            repeat(24) { hours[it] += bucket.hours.getOrElse(it) { 0L } }
            bucket.days.forEach { (day, ms) ->
                val date = String.format(Locale.ROOT, "%s-%02d", bucket.month, day)
                days[date] = (days[date] ?: 0L) + ms
            }
            if (earliest == null || bucket.month < earliest!!) earliest = bucket.month
        }

        fun addDaySubs(bucket: StoredBucket) {
            bucket.trackDays?.forEach { (dateStr, stats) ->
                trackDays.merge(dateStr, stats) { a, b -> DayStats(a.ms + b.ms, a.plays + b.plays) }
            }
            bucket.artistDays?.forEach { (dateStr, stats) ->
                artistDays.merge(dateStr, stats) { a, b -> DayStats(a.ms + b.ms, a.plays + b.plays) }
            }
            bucket.albumDays?.forEach { (dateStr, stats) ->
                albumDays.merge(dateStr, stats) { a, b -> DayStats(a.ms + b.ms, a.plays + b.plays) }
            }
        }

        /** Adds only the days that fall within [range]. */
        fun add(bucket: StoredBucket, range: Pair<LocalDate, LocalDate>) {
            addEntries(bucket)
            addDaySubs(bucket)
            bucket.days.forEach { (day, ms) ->
                val candidate = String.format(Locale.ROOT, "%s-%02d", bucket.month, day)
                val date = runCatching { LocalDate.parse(candidate) }.getOrNull() ?: return@forEach
                if (date >= range.first && date <= range.second) {
                    days[candidate] = (days[candidate] ?: 0L) + ms
                }
            }
        }

        fun toSummary(period: ReplayPeriod, today: LocalDate): ReplaySummary {
            // A week's totals come from the day-level data.
            val weekRange = if (period.needsDayFilter()) period.range(today) else null

            val rankedTracks: List<Triple<TrackEntry, Long, Int>> = if (weekRange != null) {
                tracks.values.mapNotNull { entry ->
                    val (ms, plays) = entry.weekRange(weekRange)
                    if (ms > 0) Triple(entry, ms, plays) else null
                }
            } else {
                tracks.values.map { Triple(it, it.ms, it.plays) }
            }.sortedWith(compareByDescending<Triple<TrackEntry, Long, Int>> { it.second }.thenByDescending { it.third })

            val rankedSongs = rankedTracks.map { (entry, ms, plays) ->
                RankedSong(song = entry.toSong(), ms = ms, plays = plays)
            }

            val rankedArtists = if (weekRange != null) {
                artists.values
                    .mapNotNull { entry ->
                        val (ms, plays) = entry.weekRange(weekRange)
                        if (ms > 0) entry to (ms to plays) else null
                    }
                    .sortedWith(
                        compareByDescending<Pair<NameEntry, Pair<Long, Int>>> { it.second.first }
                            .thenByDescending { it.second.second },
                    )
                    .map { (entry, msPlays) ->
                        val (ms, plays) = msPlays
                        RankedEntry(entry.name, entry.sub, entry.art, entry.id, ms, plays)
                    }
            } else {
                artists.values
                    .sortedWith(compareByDescending<NameEntry> { it.ms }.thenByDescending { it.plays })
                    .map { RankedEntry(it.name, it.sub, it.art, it.id, it.ms, it.plays) }
            }

            val rankedAlbums = if (weekRange != null) {
                albums.values
                    .mapNotNull { entry ->
                        val (ms, plays) = entry.weekRange(weekRange)
                        if (ms > 0) entry to (ms to plays) else null
                    }
                    .sortedWith(
                        compareByDescending<Pair<NameEntry, Pair<Long, Int>>> { it.second.first }
                            .thenByDescending { it.second.second },
                    )
                    .map { (entry, msPlays) ->
                        val (ms, plays) = msPlays
                        RankedEntry(entry.name, entry.sub, entry.art, entry.id, ms, plays)
                    }
            } else {
                albums.values
                    .sortedWith(compareByDescending<NameEntry> { it.ms }.thenByDescending { it.plays })
                    .map { RankedEntry(it.name, it.sub, it.art, it.id, it.ms, it.plays) }
            }

            // Each track votes for the genres its own file is tagged with.
            val genreName = LinkedHashMap<String, String>()
            val genreMs = LinkedHashMap<String, Long>()
            val genrePlays = LinkedHashMap<String, Int>()
            val genreArt = LinkedHashMap<String, String?>()
            rankedTracks.forEach { (entry, ms, plays) ->
                entry.genres.forEach { genre ->
                    val key = genre.lowercase(Locale.ROOT)
                    genreName.putIfAbsent(key, genre)
                    genreMs[key] = (genreMs[key] ?: 0L) + ms
                    genrePlays[key] = (genrePlays[key] ?: 0) + plays
                    if (genreArt[key] == null) genreArt[key] = entry.art
                }
            }

            val rankedGenres = genreMs.entries
                .sortedByDescending { it.value }
                .map {
                    RankedEntry(
                        title = genreName[it.key] ?: it.key,
                        subtitle = null,
                        artwork = genreArt[it.key],
                        browseId = null,
                        ms = it.value,
                        plays = genrePlays[it.key] ?: 0,
                    )
                }

            val busiest = days.entries.maxByOrNull { it.value }
            return ReplaySummary(
                period = period,
                label = period.label(today),
                totalMs = rankedSongs.sumOf { it.ms },
                totalPlays = rankedSongs.sumOf { it.plays },
                songs = rankedSongs,
                artists = rankedArtists,
                albums = rankedAlbums,
                genres = rankedGenres,
                hourOfDay = hours.toList(),
                busiestDay = busiest?.key,
                busiestDayMs = busiest?.value ?: 0L,
                distinctSongs = rankedSongs.size,
                distinctArtists = rankedArtists.size,
                distinctAlbums = rankedAlbums.size,
                since = earliest,
            )
        }
    }

    /**
     * The album id where there is one, else the name and artist. Joined on a separator neither can
     * contain, or different albums could share a key.
     */
    private fun albumKey(albumId: String?, name: String, artist: String): String =
        albumId ?: (name.lowercase(Locale.ROOT) + ALBUM_KEY_SEPARATOR + artist.lowercase(Locale.ROOT))

    /** ASCII 0x1F, the unit separator. */
    private val ALBUM_KEY_SEPARATOR = Char(31).toString()

    /**
     * The first artist of a credit. Splits on punctuation and feature markers only: " and " and " with
     * " are often part of a band's name.
     */
    fun primaryArtist(credit: String): String? {
        lastCredit?.let { (raw, name) -> if (raw == credit) return name }
        val name = credit.split(CREDIT_SEPARATORS)
            .firstOrNull { it.isNotBlank() }
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
        // The playback sampler asks about the same credit over and over.
        lastCredit = credit to name
        return name
    }

    @Volatile
    private var lastCredit: Pair<String, String?>? = null

    private val CREDIT_SEPARATORS = Regex(
        """\s*,\s*|\s+&\s+|\s+x\s+|\s+feat\.?\s+|\s+ft\.?\s+|\s+featuring\s+""",
        RegexOption.IGNORE_CASE,
    )

    /** What MusicRepository uses when the tag is missing. */
    private const val UNKNOWN_ARTIST = "Unknown artist"
    private const val UNKNOWN_ALBUM = "Unknown album"

    private const val TAG = "GhostlyListening"
    private const val DIRECTORY = "listening"

    private const val KEEP_MONTHS = 36

    /** Per month. Generous for real listening, and keeps a bucket under a hundred kilobytes. */
    private const val MAX_TRACKS = 600
    private const val MAX_NAMES = 400
}

/**
 * [bucket] with its tracks, covers and album ids moved to their new ids, adding up entries that
 * land on the same one. Null when nothing moved.
 */
internal fun remapBucket(bucket: StoredBucket, moves: Map<Long, Long>, songs: Map<Long, Song>): StoredBucket? {
    if (bucket.tracks.none { it.id.toLongOrNull() in moves }) return null
    val albumMoves = HashMap<String, String>()

    fun newArt(ref: String?): String? {
        val old = ref?.substringBefore(':')?.toLongOrNull() ?: return ref
        val to = moves[old] ?: return ref
        return songs[to]?.let(::artRef) ?: ref
    }
    val tracks = LinkedHashMap<String, TrackEntry>()
    bucket.tracks.forEach { entry ->
        val to = entry.id.toLongOrNull()?.let { moves[it] }
        val moved = if (to == null) {
            entry.copy(days = entry.days.toMutableMap())
        } else {
            val song = songs[to]
            val albumId = song?.albumId?.takeIf { it >= 0 }?.toString() ?: entry.albumId
            if (entry.albumId != null && albumId != null &&
                albumId != entry.albumId
            ) {
                albumMoves[entry.albumId!!] = albumId
            }
            entry.copy(
                id = to.toString(),
                albumId = albumId,
                art = song?.let(::artRef) ?: entry.art,
                days = entry.days.toMutableMap(),
            )
        }
        val had = tracks[moved.id]
        if (had == null) tracks[moved.id] = moved else had.absorb(moved)
    }

    fun names(list: List<NameEntry>, album: Boolean) = list.map { e ->
        e.copy(
            art = newArt(e.art),
            id = if (album) e.id?.let { albumMoves[it] ?: it } else e.id,
            // Recomputed on load, and the old key would name an album id that has moved.
            key = if (album && e.id in albumMoves) null else e.key,
        )
    }
    return bucket.copy(
        tracks = tracks.values.toList(),
        artists = names(bucket.artists, album = false),
        albums = names(bucket.albums, album = true),
    )
}

/** The reference the art cache needs to find a song's cover: "songId:albumId". */
fun artRef(song: Song): String = "${song.id}:${song.albumId}"

/** The [Song] that [artRef] points at, with only its ids filled in. */
fun artSong(ref: String?): Song? {
    ref ?: return null
    val id = ref.substringBefore(':').toLongOrNull() ?: return null
    val albumId = ref.substringAfter(':', "").toLongOrNull() ?: -1L
    return Song(id, "", "", "", albumId, 0, 0, 0, 0, "")
}

private fun MutableMap<String, DayStats>.deepCopy(): MutableMap<String, DayStats> =
    mapValuesTo(LinkedHashMap()) { it.value.copy() }

@Serializable
data class DayStats(var ms: Long = 0L, var plays: Int = 0)

@Serializable
data class TrackEntry(
    /** The file's MediaStore id. */
    val id: String,
    val title: String = "",
    val artist: String = "",
    var album: String? = null,
    var albumId: String? = null,
    var art: String? = null,
    /** At most two. */
    var genres: List<String> = emptyList(),
    var ms: Long = 0L,
    var plays: Int = 0,
    var last: Long = 0L,
    /** Keyed by day, "YYYY-MM-DD". */
    var days: MutableMap<String, DayStats> = mutableMapOf(),
) {
    fun absorb(other: TrackEntry) {
        ms += other.ms
        plays += other.plays
        last = maxOf(last, other.last)
        if (album == null) album = other.album
        if (albumId == null) albumId = other.albumId
        if (art == null) art = other.art
        if (genres.isEmpty()) genres = other.genres
        other.days.forEach { (dateKey, stats) ->
            days.computeIfAbsent(dateKey) { DayStats() }.also { existing ->
                existing.ms += stats.ms
                existing.plays += stats.plays
            }
        }
    }

    /** Falls back to the full totals when there is no per-day data. */
    fun weekRange(range: Pair<LocalDate, LocalDate>): Pair<Long, Int> = days.weekRange(range) ?: (0L to 0)

    /** Only enough of a [Song] to draw it and find it again. */
    fun toSong(): Song = Song(
        id = id.toLongOrNull() ?: -1L,
        title = title,
        artist = artist,
        album = album ?: "Unknown album",
        albumId = albumId?.toLongOrNull() ?: -1L,
        durationMs = 0,
        track = 0,
        year = 0,
        dateAdded = 0,
        folder = "",
    )
}

/**
 * One artist's or album's totals. [key] is written for readers of an export; it is recomputed on
 * load, not read back.
 */
@Serializable
data class NameEntry(
    val name: String = "",
    val sub: String? = null,
    var art: String? = null,
    /** The MediaStore album id, for an album. */
    var id: String? = null,
    var ms: Long = 0L,
    var plays: Int = 0,
    val key: String? = null,
    /** Keyed by day, "YYYY-MM-DD". */
    var days: MutableMap<String, DayStats> = mutableMapOf(),
) {
    fun absorb(other: NameEntry) {
        ms += other.ms
        plays += other.plays
        if (art == null) art = other.art
        if (id == null) id = other.id
        other.days.forEach { (dateKey, stats) ->
            days.computeIfAbsent(dateKey) { DayStats() }.also { existing ->
                existing.ms += stats.ms
                existing.plays += stats.plays
            }
        }
    }

    /** Falls back to the full totals when there is no per-day data. */
    fun weekRange(range: Pair<LocalDate, LocalDate>): Pair<Long, Int> = days.weekRange(range) ?: (0L to 0)
}

/** Null when there is no per-day data at all. */
private fun Map<String, DayStats>.weekRange(range: Pair<LocalDate, LocalDate>): Pair<Long, Int>? {
    if (isEmpty()) return null
    var totalMs = 0L
    var totalPlays = 0
    for ((dateStr, stats) in this) {
        val date = runCatching { LocalDate.parse(dateStr) }.getOrNull() ?: continue
        if (date >= range.first && date <= range.second) {
            totalMs += stats.ms
            totalPlays += stats.plays
        }
    }
    return totalMs to totalPlays
}

/** One calendar month on disk. */
@Serializable
data class StoredBucket(
    val version: Int = 1,
    val month: String,
    val tracks: List<TrackEntry> = emptyList(),
    val artists: List<NameEntry> = emptyList(),
    val albums: List<NameEntry> = emptyList(),
    /** Milliseconds played per hour of the day, 0..23. */
    val hours: List<Long> = List(24) { 0L },
    /** Milliseconds played per day of the month. */
    val days: Map<Int, Long> = emptyMap(),
    /** Keyed by day, "YYYY-MM-DD". */
    val trackDays: Map<String, DayStats>? = null,
    val artistDays: Map<String, DayStats>? = null,
    val albumDays: Map<String, DayStats>? = null,
)

/** A row on one of the charts. [artwork] is an [artRef]. */
data class RankedEntry(
    val title: String,
    val subtitle: String?,
    val artwork: String?,
    /** The MediaStore album id for an album; null otherwise. */
    val browseId: String?,
    val ms: Long,
    val plays: Int,
)

/** Keeps the whole [Song], so tapping the row can play it. */
data class RankedSong(val song: Song, val ms: Long, val plays: Int)

enum class ReplayPeriod(val chip: String) {
    THIS_WEEK("This week"),
    THIS_MONTH("This month"),
    THIS_YEAR("This year"),
    ALL_TIME("All time"),
    ;

    /** Inclusive; null for ALL_TIME. */
    fun range(today: LocalDate): Pair<LocalDate, LocalDate>? = when (this) {
        THIS_WEEK -> {
            val start = today.with(DayOfWeek.MONDAY)
            start to today
        }

        THIS_MONTH -> {
            val month = YearMonth.from(today)
            month.atDay(1) to month.atEndOfMonth()
        }

        THIS_YEAR -> LocalDate.of(today.year, 1, 1) to LocalDate.of(today.year, 12, 31)

        ALL_TIME -> null
    }

    fun covers(month: YearMonth, today: LocalDate): Boolean = when (this) {
        THIS_WEEK -> {
            val range = month.atDay(1)..month.atEndOfMonth()
            val weekStart = today.with(DayOfWeek.MONDAY)
            val weekEnd = today
            !(weekEnd < range.start || weekStart > range.endInclusive)
        }

        THIS_MONTH -> month == YearMonth.from(today)

        THIS_YEAR -> month.year == today.year

        ALL_TIME -> true
    }

    /** A week can span two months, so it needs per-day data. */
    fun needsDayFilter(): Boolean = this == THIS_WEEK

    fun label(today: LocalDate): String = when (this) {
        THIS_WEEK -> "This week"

        THIS_MONTH -> YearMonth.from(today).month.name.lowercase(Locale.ROOT)
            .replaceFirstChar { it.uppercase(Locale.ROOT) } + " ${today.year}"

        THIS_YEAR -> today.year.toString()

        ALL_TIME -> "All time"
    }
}

/** Everything the Replay page and the stories draw, already sorted. */
data class ReplaySummary(
    val period: ReplayPeriod,
    val label: String,
    val totalMs: Long,
    val totalPlays: Int,
    val songs: List<RankedSong>,
    val artists: List<RankedEntry>,
    val albums: List<RankedEntry>,
    val genres: List<RankedEntry>,
    val hourOfDay: List<Long>,
    /** `YYYY-MM-DD`, or null. */
    val busiestDay: String?,
    val busiestDayMs: Long,
    val distinctSongs: Int,
    val distinctArtists: Int,
    val distinctAlbums: Int,
    /** The earliest month with any listening, `YYYY-MM`. */
    val since: String?,
) {
    val minutes: Long get() = totalMs / 60_000
    val hours: Long get() = totalMs / 3_600_000

    val isEmpty: Boolean get() = songs.isEmpty()

    /** The hour of the day with the most listening, or null. */
    val peakHour: Int? get() = hourOfDay.withIndex()
        .filter { it.value > 0 }
        .maxByOrNull { it.value }
        ?.index
}

/**
 * Adds up the rows that are one album in [library]. Listening is kept by Android's album id, and an
 * album in several folders has one per folder.
 */
fun ReplaySummary.withAlbumsJoined(library: Library): ReplaySummary {
    val joined = albums
        .groupBy { row -> row.browseId?.toLongOrNull()?.let { library.album(it)?.id } ?: row }
        .values
        // The most played part comes first, so its cover stands for the album.
        .map { parts -> parts.first().copy(ms = parts.sumOf { it.ms }, plays = parts.sumOf { it.plays }) }
        .sortedWith(compareByDescending<RankedEntry> { it.ms }.thenByDescending { it.plays })
    return copy(albums = joined, distinctAlbums = joined.size)
}
