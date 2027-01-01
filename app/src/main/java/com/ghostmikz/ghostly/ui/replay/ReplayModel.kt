/* Ported from BitChord's ReplayModel (https://github.com/kushagrasinghx/BitChord, GPLv3). */
package com.ghostmikz.ghostly.ui.replay

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.ghostmikz.ghostly.data.Library
import com.ghostmikz.ghostly.data.stats.ListeningStats
import com.ghostmikz.ghostly.data.stats.ReplayPeriod
import com.ghostmikz.ghostly.data.stats.ReplaySummary
import com.ghostmikz.ghostly.data.stats.artRef
import com.ghostmikz.ghostly.data.stats.withAlbumsJoined
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The Replay's state: the period being shown, and the numbers for it. Only the period survives
 * leaving the page.
 */
class ReplayState(
    val period: ReplayPeriod,
    val summary: ReplaySummary?,
    val loading: Boolean,
    /** `MM/YY` of the first month this phone recorded anything, whatever period is shown. */
    val memberSince: String?,
)

/**
 * @param active whether the Replay is open in any of its forms. Stops the hoisted state from
 * merging files for a page that isn't on screen, and makes reopening it re-read.
 */
@Composable
fun rememberReplayState(active: Boolean, library: Library): Pair<ReplayState, (ReplayPeriod) -> Unit> {
    var period by rememberSaveable { mutableStateOf(ReplayPeriod.THIS_YEAR) }
    var summary by remember { mutableStateOf<ReplaySummary?>(null) }
    var loading by remember { mutableStateOf(true) }
    var memberSince by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(active) {
        if (!active) return@LaunchedEffect
        // Lists a directory, so not on the composition's thread.
        memberSince = withContext(Dispatchers.IO) {
            ListeningStats.months().firstOrNull()?.let {
                "%02d/%02d".format(Locale.ROOT, it.monthValue, it.year % 100)
            }
        }
    }
    LaunchedEffect(period, active) {
        if (!active) return@LaunchedEffect
        // Only the first read shows a spinner: switching period must not blank the charts.
        loading = summary == null
        summary = ListeningStats.summary(period)
        loading = false
    }
    val shown = remember(summary, library) { summary?.withAlbumsJoined(library) }
    return ReplayState(period, shown, loading, memberSince) to
        { next: ReplayPeriod -> period = next }
}

/**
 * One run of a card's headline, and whether it is emphasised. Shared by the card on screen and the
 * picture that is shared.
 */
data class HeadlineRun(val text: String, val bold: Boolean)

private fun runs(vararg parts: Pair<String, Boolean>): List<HeadlineRun> =
    parts.map { HeadlineRun(it.first, it.second) }

fun ReplaySummary.storyHeadline(page: ReplayStoryPage): List<HeadlineRun> = when (page) {
    ReplayStoryPage.INTRO -> runs(
        "Your" to false,
        " " to false,
        "Replay" to true,
        " " to false,
        "is ready." to false,
    )

    ReplayStoryPage.MINUTES -> runs(
        "You spent" to false,
        " " to false,
        replayCount(
            formatMinutes(totalMs).replace(",", "").toIntOrNull() ?: 0,
            ReplayNoun.MINUTE,
            formatMinutes(totalMs),
        ) to
            true,
        " " to false,
        "with music." to false,
    )

    ReplayStoryPage.SONGS -> runs(
        "In total," to false,
        " " to false,
        replayCount(totalPlays, ReplayNoun.SONG) to true,
        " " to false,
        (if (period == ReplayPeriod.THIS_WEEK) "filled your week." else "filled your month.") to false,
    )

    ReplayStoryPage.ARTISTS -> runs(
        (if (period == ReplayPeriod.THIS_WEEK) "This week," else "All month,") to false,
        " " to false,
        "One artist" to true,
        " " to false,
        "kept coming back." to false,
    )

    ReplayStoryPage.ALBUMS -> runs(
        "This time," to false,
        " " to false,
        "One album" to true,
        " " to false,
        "held your attention." to false,
    )

    ReplayStoryPage.GENRES -> runs(
        "Together," to false,
        " " to false,
        "Your genres" to true,
        " " to false,
        "shaped your sound." to false,
    )

    ReplayStoryPage.HABITS -> runs(
        "You explored" to false,
        " " to false,
        replayCount(distinctSongs, ReplayNoun.SONG) to true,
        " " to false,
        "from" to false,
        " " to false,
        replayCount(distinctArtists, ReplayNoun.ARTIST) to true,
        "." to false,
    )

    ReplayStoryPage.SUMMARY -> runs(
        "Your" to false,
        " " to false,
        if (period == ReplayPeriod.THIS_WEEK) "week" to true else label to true,
        " in music." to false,
    )
}

fun ReplayPeriod.localizedChip(): String = when (this) {
    ReplayPeriod.THIS_WEEK -> "This week"
    ReplayPeriod.THIS_MONTH -> "This month"
    ReplayPeriod.THIS_YEAR -> "This year"
    ReplayPeriod.ALL_TIME -> "All time"
}

/** The period picker's short name. */
fun ReplayPeriod.localizedTab(): String = when (this) {
    ReplayPeriod.THIS_WEEK -> "Weekly"
    ReplayPeriod.THIS_MONTH -> "Monthly"
    ReplayPeriod.THIS_YEAR -> "Yearly"
    ReplayPeriod.ALL_TIME -> "Lifetime"
}

fun ReplaySummary.localizedLabel(): String = when (period) {
    ReplayPeriod.THIS_WEEK -> "This week"

    ReplayPeriod.THIS_MONTH -> DateTimeFormatter.ofPattern("MMMM yyyy", Locale.getDefault())
        .format(LocalDate.now())
        .replaceFirstChar { it.titlecase(Locale.getDefault()) }

    ReplayPeriod.THIS_YEAR -> LocalDate.now().year.toString()

    ReplayPeriod.ALL_TIME -> "All time"
}

/**
 * The cover a card takes its colours from. Cards about something use that thing's artwork; the rest
 * walk a pool, so they don't all look alike.
 */
fun ReplaySummary.storyArtwork(page: ReplayStoryPage): String? {
    val pool = (
        songs.map { artRef(it.song) } +
            artists.map { it.artwork } +
            albums.map { it.artwork }
        ).filterNotNull().distinct()
    val pinned = when (page) {
        ReplayStoryPage.SONGS -> songs.firstOrNull()?.song?.let(::artRef)
        ReplayStoryPage.ARTISTS -> artists.firstOrNull()?.artwork
        ReplayStoryPage.ALBUMS -> albums.firstOrNull()?.artwork
        else -> null
    }
    if (pinned != null) return pinned
    if (pool.isEmpty()) return null
    return pool[page.ordinal % pool.size]
}

/**
 * How far a card's colours are turned around the wheel, so a run of similar covers doesn't give
 * eight cards in one shade. The steps are irregular so neighbours are clearly different.
 */
fun storyHue(page: ReplayStoryPage): Float = when (page) {
    ReplayStoryPage.INTRO -> 0f
    ReplayStoryPage.MINUTES -> 40f
    ReplayStoryPage.SONGS -> 95f
    ReplayStoryPage.ARTISTS -> 145f
    ReplayStoryPage.ALBUMS -> 195f
    ReplayStoryPage.GENRES -> 240f
    ReplayStoryPage.HABITS -> 285f
    ReplayStoryPage.SUMMARY -> 325f
}

enum class ReplayStoryPage {
    INTRO,
    MINUTES,
    ARTISTS,
    SONGS,
    ALBUMS,
    GENRES,
    HABITS,
    SUMMARY,
    ;

    companion object {
        val ordered: List<ReplayStoryPage> = entries
    }
}

/** The nouns Replay counts. */
enum class ReplayNoun(val one: String, val other: String) {
    MINUTE("minute", "minutes"),
    ARTIST("artist", "artists"),
    PLAY("play", "plays"),
    SONG("song", "songs"),
}

/** "1 play", "1,284 plays". [shown] is the figure, when it is already formatted. */
fun replayCount(count: Int, noun: ReplayNoun, shown: String = grouped(count.toLong())): String =
    "$shown ${if (count == 1) noun.one else noun.other}"

/** Minutes up to an hour, then hours and minutes up to a day, then grouped minutes again. */
fun formatListening(ms: Long): String {
    val minutes = ms / 60_000
    return when {
        minutes < 60 -> "$minutes min"
        minutes < 1_440 -> "${minutes / 60}h ${minutes % 60}m"
        else -> "${grouped(minutes)} min"
    }
}

/** Always minutes, always grouped. */
fun formatMinutes(ms: Long): String = grouped(ms / 60_000)

fun grouped(value: Long): String = String.format(Locale.US, "%,d", value)

/** "3 PM", "midnight". */
fun formatHour(hour: Int): String = when (hour) {
    0 -> "midnight"
    12 -> "midday"
    in 1..11 -> "$hour AM"
    else -> "${hour - 12} PM"
}

/** `2026-08-14` as "14 August". */
fun formatDay(context: Context, iso: String): String = runCatching {
    LocalDate.parse(iso).format(
        DateTimeFormatter.ofPattern("d MMMM", context.resources.configuration.locales[0]),
    )
}.getOrDefault(iso)

/** One line of one chart. [rank] is carried on the row because not every place that draws it has an index. */
data class ReplayRow(
    val key: String,
    val rank: Int,
    val title: String,
    val subtitle: String?,
    /** A local cover reference; see [artRef]. */
    val artwork: String?,
    val ms: Long,
    val plays: Int,
)

fun ReplaySummary.songRows(limit: Int): List<ReplayRow> = songs.take(limit).mapIndexed { index, entry ->
    ReplayRow(
        key = entry.song.id.toString(),
        rank = index + 1,
        title = entry.song.title,
        subtitle = entry.song.artist.takeIf { it.isNotBlank() },
        artwork = artRef(entry.song),
        ms = entry.ms,
        plays = entry.plays,
    )
}

fun ReplaySummary.artistRows(limit: Int): List<ReplayRow> = artists.take(limit).mapIndexed { index, entry ->
    ReplayRow(
        key = entry.title,
        rank = index + 1,
        title = entry.title,
        subtitle = null,
        artwork = entry.artwork,
        ms = entry.ms,
        plays = entry.plays,
    )
}

fun ReplaySummary.albumRows(limit: Int): List<ReplayRow> = albums.take(limit).mapIndexed { index, entry ->
    ReplayRow(
        key = entry.title + "|" + entry.subtitle.orEmpty(),
        rank = index + 1,
        title = entry.title,
        subtitle = entry.subtitle,
        artwork = entry.artwork,
        ms = entry.ms,
        plays = entry.plays,
    )
}

/** No artwork: the cover of a genre's top track would make the row look like an album. */
fun ReplaySummary.genreRows(limit: Int): List<ReplayRow> = genres.take(limit).mapIndexed { index, entry ->
    ReplayRow(
        key = entry.title,
        rank = index + 1,
        title = entry.title,
        subtitle = null,
        artwork = null,
        ms = entry.ms,
        plays = entry.plays,
    )
}

/** One of the Replay's headline cards. */
data class ReplayHeroCard(
    val label: String,
    val value: String,
    val detail: String?,
    val artwork: String?,
    val page: ReplayStoryPage,
)

/** The headline cards: overview, songs, artists and albums. A category with nothing in it is left out. */
fun ReplaySummary.cards(): List<ReplayHeroCard> = buildList {
    add(
        ReplayHeroCard(
            label = "Minutes listened",
            value = formatMinutes(totalMs),
            detail = "${replayCount(totalPlays, ReplayNoun.PLAY)} · " + localizedLabel(),
            artwork = songs.firstOrNull()?.song?.let(::artRef),
            page = ReplayStoryPage.MINUTES,
        ),
    )
    songs.firstOrNull()?.let {
        add(
            ReplayHeroCard(
                label = "Top song",
                value = it.song.title,
                detail = "${it.song.artist} · ${replayCount(it.plays, ReplayNoun.PLAY)}",
                artwork = artRef(it.song),
                page = ReplayStoryPage.SONGS,
            ),
        )
    }
    artists.firstOrNull()?.let {
        add(
            ReplayHeroCard(
                label = "Top artist",
                value = it.title,
                detail = "${formatListening(it.ms)} · " + replayCount(it.plays, ReplayNoun.PLAY),
                artwork = it.artwork,
                page = ReplayStoryPage.ARTISTS,
            ),
        )
    }
    albums.firstOrNull()?.let {
        add(
            ReplayHeroCard(
                label = "Top album",
                value = it.title,
                detail = listOfNotNull(it.subtitle, formatListening(it.ms)).joinToString(" · "),
                artwork = it.artwork,
                page = ReplayStoryPage.ALBUMS,
            ),
        )
    }
}

/** The Last.fm account when signed in. */
fun replayHolder(lastfmUser: String): String = lastfmUser.ifBlank { DEFAULT_REPLAY_HOLDER }

/** When there is no signed-in account to name. */
const val DEFAULT_REPLAY_HOLDER = "Ghostly listener"
