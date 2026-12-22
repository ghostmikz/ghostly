// Parts adapted from BitChord (https://github.com/kushagrasinghx/BitChord), GPLv3.
package com.ghostmikz.ghostly.ui

import android.app.Activity
import android.content.Intent
import android.media.AudioFormat
import android.media.audiofx.AudioEffect
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Album
import androidx.compose.material.icons.outlined.Animation
import androidx.compose.material.icons.outlined.BlurOn
import androidx.compose.material.icons.outlined.Brightness4
import androidx.compose.material.icons.outlined.Brush
import androidx.compose.material.icons.outlined.BubbleChart
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Equalizer
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material.icons.outlined.FilterAlt
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderOff
import androidx.compose.material.icons.outlined.Fullscreen
import androidx.compose.material.icons.outlined.Gradient
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Headphones
import androidx.compose.material.icons.outlined.HideSource
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.Lyrics
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.outlined.StopCircle
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.SwipeRight
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material.icons.outlined.Usb
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.VolumeDown
import androidx.compose.material.icons.outlined.VolumeMute
import androidx.compose.material.icons.outlined.VolumeOff
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Waves
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.ghostmikz.ghostly.BuildConfig
import com.ghostmikz.ghostly.data.BitPerfectMode
import com.ghostmikz.ghostly.data.BoolPref
import com.ghostmikz.ghostly.data.Duplicates
import com.ghostmikz.ghostly.data.History
import com.ghostmikz.ghostly.data.KeepScreenOn
import com.ghostmikz.ghostly.data.MusicRepository
import com.ghostmikz.ghostly.data.OutputPcmMode
import com.ghostmikz.ghostly.data.PlayerSkin
import com.ghostmikz.ghostly.data.Playlist
import com.ghostmikz.ghostly.data.Playlists
import com.ghostmikz.ghostly.data.Prefs
import com.ghostmikz.ghostly.data.Song
import com.ghostmikz.ghostly.data.SongKeys
import com.ghostmikz.ghostly.data.VisualizerStyle
import com.ghostmikz.ghostly.data.stats.ListeningStats
import com.ghostmikz.ghostly.data.stats.StoredBucket
import com.ghostmikz.ghostly.lastfm.LastFM
import com.ghostmikz.ghostly.lastfm.ScrobbleQueue
import com.ghostmikz.ghostly.lyrics.LocalLyrics
import com.ghostmikz.ghostly.playback.OutputStatus
import com.ghostmikz.ghostly.playback.PlaybackService
import com.ghostmikz.ghostly.playback.bitperfect.BitPerfectOutput
import com.ghostmikz.ghostly.ui.icons.BitChordIcons
import com.ghostmikz.ghostly.ui.skins.VinylAppearance
import com.ghostmikz.ghostly.ui.skins.VinylColorMode
import com.ghostmikz.ghostly.ui.skins.VinylFinish
import com.ghostmikz.ghostly.ui.skins.VinylFinishSwatch
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

private enum class Page(val title: String) {
    Main("Settings"),
    Account("Account & integrations"),
    Playback("Playback"),
    Appearance("Appearance"),
    Local("Local Music"),
    Storage("Storage"),
    Data("Your data"),
    Misc("Miscellaneous"),
    Duplicates("Duplicates"),
    Hidden("Hidden songs"),
    Folders("Folders"),
}

/** Local Music's own pages go back to it. */
private val Page.parent: Page
    get() = when (this) {
        Page.Duplicates, Page.Hidden, Page.Folders -> Page.Local
        else -> Page.Main
    }

@Composable
fun SettingsScreen(
    songCount: Int,
    onRescan: () -> Unit,
    bottomPad: Dp,
    onBack: () -> Unit,
    /** The player or a story is over Settings, so back belongs to that. */
    covered: Boolean = false,
    /** True while the library is being read. */
    scanning: Boolean = false,
    songs: List<Song> = emptyList(),
    onPlay: (Song) -> Unit = {},
) {
    var page by rememberSaveable { mutableStateOf(Page.Main) }
    BackHandler(enabled = page != Page.Main && !covered) { page = page.parent }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = bottomPad)) {
        TopBarSpace()
        Text(
            page.title,
            style = MaterialTheme.typography.displayLarge,
            color = GhostlyColors.Text,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
        )
        when (page) {
            Page.Main -> MainPage(songCount) { page = it }
            Page.Account -> AccountPage()
            Page.Playback -> PlaybackPage()
            Page.Appearance -> AppearancePage()
            Page.Local -> LocalPage(songCount, onRescan, scanning, songs) { page = it }
            Page.Duplicates -> DuplicatesPage(songs, scanning, onRescan, onPlay)
            Page.Hidden -> HiddenPage(onRescan)
            Page.Folders -> FoldersPage(onRescan)
            Page.Storage -> StoragePage()
            Page.Data -> DataPage()
            Page.Misc -> MiscPage()
        }
    }
}

@Composable
private fun MainPage(songCount: Int, open: (Page) -> Unit) {
    val user by Prefs.lastfmUser.collectAsState()
    var query by rememberSaveable { mutableStateOf("") }
    val context = LocalContext.current

    SearchField(query) { query = it }

    // Every row the search can find, with the page it lives on.
    data class Entry(val icon: ImageVector, val title: String, val words: String, val page: Page)
    val entries = listOf(
        Entry(
            Icons.Outlined.Person,
            "Account & integrations",
            "last.fm lastfm scrobble scrobbling now playing sign in account",
            Page.Account,
        ),
        Entry(
            Icons.Outlined.PlayCircle,
            "Playback",
            "keep playing autoplay continue next album end of queue skip silence equalizer eq bass audio crossfade fade pause play output precision pcm bit depth float 16-bit 32-bit sample rate usb dac bit-perfect bitperfect exclusive hi-res volume convert",
            Page.Playback,
        ),
        Entry(
            Icons.Outlined.Brush,
            "Appearance",
            "liquid glass glass performance theme keep screen on awake visualizer spectrum bars wave glow dark mode light mode system reduce animation blur blend colors full-screen cover art album page background mesh player look skin vinyl record poster",
            Page.Appearance,
        ),
        Entry(
            Icons.Outlined.LibraryMusic,
            "Local Music",
            "rescan scan library songs folders filter non-music recordings wav lyrics lrc duplicates copies hidden hide",
            Page.Local,
        ),
        Entry(Icons.Outlined.Storage, "Storage", "clear image cache artwork space", Page.Storage),
        Entry(
            Icons.Outlined.Inventory2,
            "Your data",
            "clear history liked favorites export import backup json",
            Page.Data,
        ),
        Entry(
            Icons.Outlined.MoreHoriz,
            "Miscellaneous",
            "swipe play next stop close recents hide volume status bar queue history playing from stats for nerds bitrate",
            Page.Misc,
        ),
    )
    val trimmedQuery = query.trim()
    if (trimmedQuery.isNotEmpty()) {
        val hits = entries.filter { it.title.contains(trimmedQuery, true) || it.words.contains(trimmedQuery, true) }
        Spacer(Modifier.height(20.dp))
        if (hits.isEmpty()) {
            Text(
                "No settings match \"$trimmedQuery\".",
                color = GhostlyColors.TextSecondary,
                fontSize = 16.sp,
                modifier = Modifier.padding(horizontal = 28.dp),
            )
        } else {
            Card {
                hits.forEachIndexed { i, e ->
                    NavRow(e.icon, e.title, null, last = i == hits.lastIndex) { open(e.page) }
                }
            }
        }
        return
    }

    Spacer(Modifier.height(20.dp))
    Card {
        NavRow(
            Icons.Outlined.Person,
            "Account & integrations",
            if (user.isBlank()) "Last.fm: not signed in" else "Last.fm: $user",
            last = true,
        ) { open(Page.Account) }
    }
    Spacer(Modifier.height(28.dp))
    Card {
        NavRow(Icons.Outlined.PlayCircle, "Playback", null) { open(Page.Playback) }
        NavRow(Icons.Outlined.Brush, "Appearance", null) { open(Page.Appearance) }
        NavRow(Icons.Outlined.LibraryMusic, "Local Music", null, value = "$songCount") { open(Page.Local) }
        NavRow(Icons.Outlined.Storage, "Storage", null) { open(Page.Storage) }
        NavRow(Icons.Outlined.Inventory2, "Your data", null) { open(Page.Data) }
        NavRow(Icons.Outlined.MoreHoriz, "Miscellaneous", null, last = true) { open(Page.Misc) }
    }
    Spacer(Modifier.height(28.dp))
    var reporting by rememberSaveable { mutableStateOf(false) }
    Card {
        NavRow(Icons.Outlined.BugReport, "Report a problem", "Something broken? Tell us", last = true) {
            reporting = true
        }
    }
    if (reporting) ReportDialog(songCount) { reporting = false }

    Row(
        Modifier.fillMaxWidth().padding(top = 32.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("ghostly ${BuildConfig.VERSION_NAME}", color = GhostlyColors.TextSecondary, fontSize = 14.sp)
        Spacer(Modifier.width(10.dp))
        Text(
            "GitHub",
            color = GhostlyColors.Text,
            fontSize = 14.sp,
            textDecoration = TextDecoration.Underline,
            modifier = Modifier.clickable {
                runCatching {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/ghostmikz/ghostly")))
                }
            },
        )
    }
    Text(
        "Design and Last.fm code adapted from BitChord (GPLv3)",
        color = GhostlyColors.TextSecondary,
        fontSize = 13.sp,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().padding(top = 4.dp, start = 24.dp, end = 24.dp),
    )
}

private fun reportText(songCount: Int): String = """
What happened:


What did you expect:


Steps to make it happen again:


---
Ghostly ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})
Phone: ${Build.MANUFACTURER} ${Build.MODEL}
Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})
Songs in library: $songCount
""".trimStart()

@Composable
private fun ReportDialog(songCount: Int, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val text = remember(songCount) { reportText(songCount) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = GhostlyColors.Card,
        title = { Text("Report a problem", color = GhostlyColors.Text) },
        text = {
            Text(
                "Your phone model, Android version and Ghostly version are filled in for you. " +
                    "Write what happened and send it on GitHub, or as a message to the developer.",
                color = GhostlyColors.TextSecondary,
            )
        },
        confirmButton = {
            Column(horizontalAlignment = Alignment.End) {
                TextButton(onClick = {
                    val url = "https://github.com/ghostmikz/ghostly/issues/new?body=" + Uri.encode(text)
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                    onDismiss()
                }) { Text("Open on GitHub", color = GhostlyColors.Accent, fontWeight = FontWeight.SemiBold) }
                TextButton(onClick = {
                    val send = Intent(Intent.ACTION_SEND).setType("text/plain")
                        .putExtra(Intent.EXTRA_SUBJECT, "Ghostly problem")
                        .putExtra(Intent.EXTRA_TEXT, text)
                    runCatching { context.startActivity(Intent.createChooser(send, "Send report")) }
                    onDismiss()
                }) { Text("Send as a message", color = GhostlyColors.Accent, fontWeight = FontWeight.SemiBold) }
                TextButton(onClick = onDismiss) { Text("Cancel", color = GhostlyColors.Text) }
            }
        },
    )
}

@Composable
private fun AccountPage() {
    val lastfmEnabled by Prefs.lastfmEnabled.state.collectAsState()
    val lastfmUsername by Prefs.lastfmUser.collectAsState()
    val lastfmScrobbleEnabled by Prefs.scrobbleOn.state.collectAsState()
    val lastfmNowPlayingEnabled by Prefs.nowPlayingOn.state.collectAsState()
    val lastfmPrimaryArtistOnly by Prefs.lastfmPrimaryArtistOnly.state.collectAsState()
    val scrobbleMinDuration by Prefs.scrobbleMinDuration.state.collectAsState()
    val scrobbleDelayPercent by Prefs.scrobbleDelayPercent.state.collectAsState()
    val scrobbleDelaySeconds by Prefs.scrobbleDelaySeconds.state.collectAsState()
    var showLogin by remember { mutableStateOf(false) }
    val signedIn = lastfmUsername.isNotBlank()
    val waitingScrobbles by ScrobbleQueue.waiting.collectAsState()

    Label("Scrobbling")
    Card {
        SwitchRow(
            Icons.Rounded.History,
            "Last.fm",
            when {
                !Prefs.lastfmAvailable -> "Add LASTFM_API_KEY and LASTFM_SECRET to local.properties"
                signedIn -> "Signed in as $lastfmUsername"
                else -> "Tap to sign in"
            },
            checked = lastfmEnabled,
            enabled = Prefs.lastfmAvailable,
            last = !(lastfmEnabled && signedIn),
            onClick = { if (signedIn) Prefs.unlinkLastfm() else showLogin = true },
        ) { checked -> if (checked && !signedIn) showLogin = true else Prefs.lastfmEnabled.set(checked) }
        if (lastfmEnabled && signedIn) {
            SwitchRow(
                Icons.Rounded.GraphicEq,
                "Scrobble tracks",
                "Log plays to your Last.fm timeline",
                checked = lastfmScrobbleEnabled,
            ) { Prefs.setScrobble(it) }
            SwitchRow(
                Icons.Rounded.GraphicEq,
                "Only scrobble primary artist",
                "Use the first artist when a track credits multiple artists",
                checked = lastfmPrimaryArtistOnly,
            ) { Prefs.lastfmPrimaryArtistOnly.set(it) }
            SwitchRow(
                Icons.Rounded.GraphicEq,
                "Now playing",
                "Update Last.fm with what you are listening to",
                checked = lastfmNowPlayingEnabled,
                last = true,
            ) { Prefs.setNowPlaying(it) }
        }
    }
    Note("Scrobble your listens to Last.fm.")
    if (signedIn && waitingScrobbles.isNotEmpty()) {
        val waiting = waitingScrobbles.size
        Note(
            "${if (waiting == 1) "1 scrobble is" else "$waiting scrobbles are"} waiting to be sent to Last.fm. Signing out drops them.",
        )
    }

    if (lastfmEnabled && signedIn) {
        Label("Scrobble timing")
        Card {
            SliderRow(
                Icons.Rounded.Tune,
                "Minimum song duration",
                "Shorter songs will not scrobble",
                "${scrobbleMinDuration}s",
                scrobbleMinDuration.toFloat(),
                { Prefs.scrobbleMinDuration.set(it.roundToInt()) },
                15f..120f,
                20,
            )
            SliderRow(
                Icons.Rounded.Tune,
                "Scrobble delay",
                "How far into a song to scrobble it",
                "${(scrobbleDelayPercent * 100).roundToInt()}%",
                scrobbleDelayPercent,
                { Prefs.scrobbleDelayPercent.set(it) },
                0.1f..1.0f,
                8,
            )
            SliderRow(
                Icons.Rounded.Tune, "Maximum delay", "Maximum scrobble delay in seconds",
                "${scrobbleDelaySeconds}s", scrobbleDelaySeconds.toFloat(), {
                    Prefs.scrobbleDelaySeconds.set(it.roundToInt())
                },
                30f..300f, 26, last = true,
            )
        }
    }
    Spacer(Modifier.height(24.dp))

    if (showLogin) LastfmLoginAlert { showLogin = false }
}

@Composable
private fun PlaybackPage() {
    val context = LocalContext.current
    // What would change the samples is faded and bypassed while bit-perfect output is ready.
    val bitPerfectReady by BitPerfectOutput.ready.collectAsState()
    val output by OutputStatus.current.collectAsState()
    Spacer(Modifier.height(12.dp))
    OutputCard()
    if (bitPerfectReady) Note(BIT_PERFECT_BYPASSED)
    Spacer(Modifier.height(20.dp))
    Card {
        Bypassed(bitPerfectReady) {
            // Media3's float path drops the silence skipper.
            val onFloat = output.encoding == AudioFormat.ENCODING_PCM_FLOAT
            PrefRow(
                Icons.Outlined.VolumeOff,
                "Skip silence",
                if (onFloat) "Unavailable on 32-bit float output" else "Trim gaps longer than a second",
                Prefs.skipSilenceOn,
            )
        }
        val crossfade by Prefs.crossfadeSeconds.state.collectAsState()
        Bypassed(bitPerfectReady) {
            SliderRow(
                Icons.Rounded.Waves,
                "Crossfade",
                "Blends one track into the next",
                if (crossfade == 0) "Off" else "${crossfade}s",
                crossfade.toFloat(),
                { Prefs.crossfadeSeconds.set(it.roundToInt()) },
                0f..12f,
                11,
            )
        }
        val fade by Prefs.fadeMs.state.collectAsState()
        Bypassed(bitPerfectReady) {
            SliderRow(
                Icons.Outlined.VolumeDown,
                "Fade on play, pause and skip",
                "Eases the sound in and out",
                if (fade == 0) "Off" else "%.1fs".format(Locale.ROOT, fade / 1000f),
                fade.toFloat(),
                { Prefs.fadeMs.set((it / 100f).roundToInt() * 100) },
                0f..1000f,
                9,
            )
        }
        PrefRow(
            Icons.Outlined.Album,
            "Keep playing",
            "When the queue ends, go on to the next album",
            Prefs.keepPlaying,
        )
        PrefRow(
            Icons.Outlined.Headphones,
            "Resume on headphones",
            "Play again when Bluetooth or wired headphones connect",
            Prefs.resumeOnHeadphones,
        )
        NavRow(Icons.Outlined.Equalizer, "Equalizer", "Tone and bands, from your phone's equalizer", last = true) {
            val opened = runCatching {
                context.startActivity(
                    Intent(AudioEffect.ACTION_DISPLAY_AUDIO_EFFECT_CONTROL_PANEL)
                        .putExtra(AudioEffect.EXTRA_AUDIO_SESSION, PlaybackService.audioSessionId)
                        .putExtra(AudioEffect.EXTRA_PACKAGE_NAME, context.packageName)
                        .putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC),
                )
            }.isSuccess
            if (!opened) Toast.makeText(context, "This phone has no equalizer app", Toast.LENGTH_SHORT).show()
        }
    }
    Note("Ghostly always pauses when headphones are unplugged.")
}

@Composable
private fun AppearancePage() {
    val modes = listOf("system", "light", "dark")
    val mode by Prefs.theme.collectAsState()
    Spacer(Modifier.height(12.dp))
    Card {
        Row(
            Modifier.fillMaxWidth().padding(start = 20.dp, top = 16.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Outlined.Brightness4, null, tint = GhostlyColors.Text, modifier = Modifier.size(26.dp))
            Text("Theme", color = GhostlyColors.Text, fontSize = 18.sp, modifier = Modifier.padding(start = 18.dp))
        }
        SegmentedTabs(
            listOf("System", "Light", "Dark"),
            modes.indexOf(mode).coerceAtLeast(0),
            { Prefs.setTheme(modes[it]) },
            Modifier.padding(bottom = 16.dp),
            container = GhostlyColors.CardHigh,
        )
    }
    Spacer(Modifier.height(20.dp))
    val visualizer by Prefs.visualizer.state.collectAsState()
    Card {
        Row(
            Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Outlined.GraphicEq, null, tint = GhostlyColors.Text, modifier = Modifier.size(26.dp))
            Column(Modifier.padding(start = 18.dp)) {
                Text("Visualizer", color = GhostlyColors.Text, fontSize = 18.sp)
                Text(
                    "Moves with the music behind the player's bottom buttons",
                    color = GhostlyColors.TextSecondary,
                    fontSize = 14.sp,
                )
            }
        }
        SegmentedTabs(
            VisualizerStyle.entries.map { it.label },
            visualizer.ordinal,
            { Prefs.visualizer.set(VisualizerStyle.entries[it]) },
            Modifier.padding(bottom = 16.dp),
            container = GhostlyColors.CardHigh,
        )
        if (visualizer != VisualizerStyle.OFF) {
            val blur by Prefs.visualizerBlur.state.collectAsState()
            SliderRow(
                Icons.Outlined.BlurOn, "Blur", "Softens the visualizer", if (blur == 0) "Off" else "$blur",
                blur.toFloat(), { Prefs.visualizerBlur.set(it.roundToInt()) },
                valueRange = 0f..24f, steps = 23, last = true,
            )
        }
    }
    Spacer(Modifier.height(20.dp))
    PlayerLookCard()
    Spacer(Modifier.height(20.dp))
    val keepOn by Prefs.keepScreenOn.state.collectAsState()
    Card {
        Row(
            Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Outlined.LightMode, null, tint = GhostlyColors.Text, modifier = Modifier.size(26.dp))
            Column(Modifier.padding(start = 18.dp)) {
                Text("Keep screen on", color = GhostlyColors.Text, fontSize = 18.sp)
                Text(
                    when (keepOn) {
                        KeepScreenOn.OFF -> "The screen turns off as usual"
                        KeepScreenOn.PLAYER -> "While the player is open"
                        KeepScreenOn.ALWAYS -> "While Ghostly is on screen"
                    },
                    color = GhostlyColors.TextSecondary,
                    fontSize = 14.sp,
                )
            }
        }
        SegmentedTabs(
            KeepScreenOn.entries.map { it.label },
            keepOn.ordinal,
            { Prefs.keepScreenOn.set(KeepScreenOn.entries[it]) },
            Modifier.padding(bottom = 16.dp),
            container = GhostlyColors.CardHigh,
        )
    }
    Spacer(Modifier.height(20.dp))
    Card {
        PrefRow(
            Icons.Outlined.Animation,
            "Reduce animation",
            "Keeps the cover still when paused, opens the player instantly and hides the visualizer",
            Prefs.reduceAnimation,
        )
        PrefRow(
            Icons.Outlined.BlurOn,
            "Reduce dynamic blur",
            "Swaps frosted glass for solid fills across the app",
            Prefs.reduceBlur,
        )
        PrefRow(
            Icons.Outlined.Gradient,
            "Disable blend effects",
            "Plain dark player instead of tinting it with the artwork",
            Prefs.noBlend,
        )
        val liquidOn by Prefs.liquidGlass.state.collectAsState()
        val supported = isGlassSupported()
        SwitchRow(
            Icons.Outlined.BubbleChart,
            "Liquid Glass",
            if (supported) {
                "Real refracting glass on the floating nav bar. Android 12+ only; uses more GPU."
            } else {
                "Requires Android 12 or newer"
            },
            checked = liquidOn && supported,
            enabled = supported,
            last = !(liquidOn && supported),
        ) { Prefs.liquidGlass.set(it) }
        if (liquidOn && supported) {
            PrefRow(
                Icons.Outlined.Speed,
                "Better Performance for Glass",
                "Frosted glass without the lens, for slower phones",
                Prefs.glassPerformance,
                last = true,
            )
        }
    }
    Label("Covers")
    Card {
        PrefRow(
            Icons.Outlined.Fullscreen,
            "Full-screen cover art",
            "Runs the cover to the edges of the player instead of a square sleeve",
            Prefs.fullCover,
        )
        PrefRow(
            Icons.Outlined.Album,
            "Full-screen album cover",
            "Runs album covers to the edges of the page instead of a framed sleeve",
            Prefs.fullAlbumCover,
        )
        PrefRow(
            Icons.Outlined.Gradient,
            "Cover colours on pages",
            "Album and artist pages take their colours from the cover (dark theme)",
            Prefs.pageMesh,
            last = true,
        )
    }
}

/** The record gets a colour and one of sixteen finishes; the poster, its bars. */
@Composable
private fun PlayerLookCard() {
    val skin by Prefs.playerSkin.state.collectAsState()
    Card {
        Row(
            Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Outlined.Album, null, tint = GhostlyColors.Text, modifier = Modifier.size(26.dp))
            Column(Modifier.padding(start = 18.dp)) {
                Text("Player look", color = GhostlyColors.Text, fontSize = 18.sp)
                Text(
                    when (skin) {
                        PlayerSkin.COVER -> "The cover, as a square sleeve"
                        PlayerSkin.VINYL -> "A spinning record; drag the arm to seek"
                        PlayerSkin.POSTER -> "A big cover with the sung line under it; drag its edge to seek"
                    },
                    color = GhostlyColors.TextSecondary,
                    fontSize = 14.sp,
                )
            }
        }
        SegmentedTabs(
            PlayerSkin.entries.map { it.label },
            skin.ordinal,
            { Prefs.playerSkin.set(PlayerSkin.entries[it]) },
            Modifier.padding(bottom = 16.dp),
            container = GhostlyColors.CardHigh,
        )
        when (skin) {
            PlayerSkin.VINYL -> VinylLook()

            PlayerSkin.POSTER ->
                PrefRow(
                    Icons.Outlined.GraphicEq,
                    "Visualizer on the edge",
                    "Bars along the cover's curved edge",
                    Prefs.posterVisualizer,
                    last = true,
                )

            PlayerSkin.COVER -> Unit
        }
    }
}

@Composable
private fun VinylLook() {
    val colorMode by Prefs.vinylColor.state.collectAsState()
    val finish by Prefs.vinylFinish.state.collectAsState()
    // A custom colour needs a colour picker Ghostly doesn't have.
    val modes = listOf(VinylColorMode.BLACK, VinylColorMode.ALBUM)
    Text(
        "Record colour",
        color = GhostlyColors.TextSecondary,
        fontSize = 14.sp,
        modifier = Modifier.padding(start = 20.dp, bottom = 8.dp),
    )
    SegmentedTabs(
        modes.map { it.label },
        modes.indexOf(colorMode).coerceAtLeast(0),
        { Prefs.vinylColor.set(modes[it]) },
        Modifier.padding(bottom = 16.dp),
        container = GhostlyColors.CardHigh,
    )
    Text(
        "Finish: ${finish.label}",
        color = GhostlyColors.TextSecondary,
        fontSize = 14.sp,
        modifier = Modifier.padding(start = 20.dp, bottom = 10.dp),
    )
    // A warm grey stands in for a cover.
    LazyRow(
        contentPadding = PaddingValues(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.padding(bottom = 18.dp),
    ) {
        items(VinylFinish.entries.size) { i ->
            val option = VinylFinish.entries[i]
            val picked = option == finish
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(64.dp)) {
                VinylFinishSwatch(
                    VinylAppearance(colorMode, option),
                    Color(0xFF8A6E5A),
                    null,
                    Modifier.size(56.dp)
                        .then(
                            Modifier.border(
                                if (picked) 2.dp else 0.dp,
                                if (picked) Color.White else Color.Transparent,
                                CircleShape,
                            ),
                        )
                        .clip(CircleShape)
                        .clickable { Prefs.vinylFinish.set(option) },
                )
            }
        }
    }
}

@Composable
private fun StoragePage() {
    val context = LocalContext.current
    Spacer(Modifier.height(12.dp))
    Card {
        NavRow(
            Icons.Outlined.Image,
            "Clear image cache",
            "Frees memory used by album artwork",
            last = true,
            chevron = false,
        ) {
            ArtCache.clear()
            Toast.makeText(context, "Image cache cleared", Toast.LENGTH_SHORT).show()
        }
    }
    Note("Ghostly keeps no copies of your music. Covers are read from the files and kept in memory while the app runs.")
}

@Composable
private fun MiscPage() {
    Spacer(Modifier.height(12.dp))
    Card {
        PrefRow(
            Icons.Outlined.SwipeRight,
            "Play next on swipe",
            "Swiping a song to the right plays it next",
            Prefs.swipePlayNext,
        )
        PrefRow(
            Icons.Outlined.StopCircle,
            "Stop music on close from recents",
            "Stops playback when swiped away from recent apps",
            Prefs.stopOnClose,
            last = true,
        )
    }
    Label("Player")
    Card {
        PrefRow(
            Icons.Outlined.VolumeMute,
            "Hide volume bar",
            "Removes the volume slider from the main player",
            Prefs.hideVolume,
        )
        PrefRow(
            Icons.Outlined.HideSource,
            "Hide status bar in player",
            "Hides the clock, battery and notification icons while the player is open",
            Prefs.hideStatusBar,
        )
        PrefRow(
            Icons.Rounded.History,
            "Show queue history",
            "Shows already played songs above the current one in the queue",
            Prefs.queueHistory,
        )
        PrefRow(
            Icons.Outlined.TextFields,
            "Hide song status",
            "Hides the \"Playing from\" text in the main player",
            Prefs.hideSongStatus,
        )
        PrefRow(
            Icons.Outlined.Insights,
            "Show stats for nerds",
            "Format, bitrate and sample rate on the player",
            Prefs.nerdStats,
            last = true,
        )
    }
}

@Composable
private fun LocalPage(
    songCount: Int,
    onRescan: () -> Unit,
    scanning: Boolean,
    songs: List<Song>,
    open: (Page) -> Unit,
) {
    val duplicates = remember(songs) { Duplicates.find(songs).size }
    val hidden by Prefs.hiddenSongs.collectAsState()
    val skippedFolders by Prefs.skippedFolders.collectAsState()
    var scanned by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val lyricsFolder by Prefs.lyricsFolder.collectAsState()
    // A .lrc file isn't a music file, so Android only allows reading it from a folder the listener
    // picks.
    val pickLyricsFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching {
            context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        Prefs.setLyricsFolder(uri.toString())
        LocalLyrics.forget()
    }
    Spacer(Modifier.height(12.dp))
    Card {
        PrefRow(
            Icons.Outlined.FilterAlt,
            "Filter non-music audio",
            "Hides clips under 30 seconds, WAV files, voice notes, recordings and system sounds",
            Prefs.filterNonMusic,
        ) { onRescan() }
    }
    Spacer(Modifier.height(20.dp))
    Card {
        NavRow(Icons.Outlined.LibraryMusic, "Songs on this phone", null, value = "$songCount", chevron = false) {}
        NavRow(
            Icons.Outlined.Lyrics,
            "Lyrics folder",
            if (lyricsFolder.isEmpty()) {
                "Pick the folder with your music to show its .lrc files"
            } else {
                lyricsFolderName(lyricsFolder)
            },
            chevron = false,
        ) {
            pickLyricsFolder.launch(null)
        }
        NavRow(
            Icons.Outlined.Refresh,
            "Rescan music",
            when {
                scanned && scanning -> "Scanning…"
                scanned -> "Done"
                else -> "Look for new or removed files"
            },
            last = true,
            chevron = false,
        ) {
            onRescan()
            scanned = true
            LocalLyrics.forget()
        }
    }
    Spacer(Modifier.height(20.dp))
    Card {
        NavRow(
            Icons.Outlined.ContentCopy,
            "Duplicates",
            "Songs stored more than once",
            value = if (duplicates > 0) "$duplicates" else null,
        ) { open(Page.Duplicates) }
        NavRow(
            Icons.Outlined.VisibilityOff,
            "Hidden songs",
            "Songs you hid from the library",
            value = if (hidden.isNotEmpty()) "${hidden.size}" else null,
        ) { open(Page.Hidden) }
        NavRow(
            Icons.Outlined.Folder,
            "Folders",
            "Choose which folders are in your library",
            value = if (skippedFolders.isNotEmpty()) "${skippedFolders.size} off" else null,
            last = true,
        ) { open(Page.Folders) }
    }
    Note("Ghostly plays the audio files Android knows about, from every folder you leave on.")
}

/** An export file, fully read and checked. */
private class ParsedImport(
    val settings: JSONObject?,
    val history: History.Import?,
    val playlists: List<Playlist>?,
    val listening: List<StoredBucket>?,
    val songKeys: Map<Long, SongKeys.Known>?,
)

/** This phone's current data, to put back if an import fails. */
private suspend fun currentData() = ParsedImport(
    settings = Prefs.exportJson(),
    history = History.parseImport(History.exportJson()),
    playlists = Playlists.parseImport(Playlists.exportJson()),
    listening = ListeningStats.exportAll(),
    songKeys = SongKeys.snapshot(),
)

private suspend fun applyData(data: ParsedImport) {
    data.settings?.let(Prefs::importJson)
    data.history?.let { History.applyImport(it, likesFromHere = data.playlists == null) }
    data.playlists?.let(Playlists::applyImport)
    data.listening?.let { buckets ->
        withContext(Dispatchers.IO) { ListeningStats.importAll(buckets) }
    }
    data.songKeys?.let(SongKeys::applyImport)
}

@Composable
private fun DataPage() {
    val stats by History.stats.collectAsState()
    val favs by History.favorites.collectAsState()
    var ask by remember { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val exporter =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
            if (uri == null) return@rememberLauncherForActivityResult
            scope.launch {
                val ok = runCatching {
                    val json = JSONObject().put("app", "ghostly").put("version", 1)
                        .put("settings", Prefs.exportJson()).put("history", History.exportJson())
                        .put("playlists", Playlists.exportJson())
                        .put("songKeys", SongKeys.exportJson())
                        // Replay's monthly numbers.
                        .put("listening", JSONArray(ListeningStats.exportJson()))
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openOutputStream(uri)!!.use { it.write(json.toString(2).toByteArray()) }
                    }
                }.isSuccess
                Toast.makeText(context, if (ok) "Data exported" else "Could not export", Toast.LENGTH_SHORT).show()
            }
        }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            // Everything is checked before anything is changed, so a bad file leaves this phone's data as it
            // was.
            val parsed = withContext(Dispatchers.IO) {
                runCatching {
                    val json =
                        JSONObject(
                            context.contentResolver.openInputStream(uri)!!.use { it.readBytes().decodeToString() },
                        )
                    require(json.optString("app") == "ghostly")
                    ParsedImport(
                        settings = json.optJSONObject("settings"),
                        history = json.optJSONObject("history")?.let(History::parseImport),
                        playlists = json.optJSONObject("playlists")?.let(Playlists::parseImport),
                        listening = json.optJSONArray("listening")?.let { ListeningStats.parseImport(it.toString()) },
                        songKeys = json.optJSONObject("songKeys")?.let(SongKeys::parseImport),
                    )
                }.getOrNull()
            }
            if (parsed == null) {
                Toast.makeText(context, "That file is not a Ghostly export", Toast.LENGTH_SHORT).show()
                return@launch
            }
            // All or nothing: if any part fails, the parts already applied are put back.
            val before = runCatching { currentData() }.getOrNull()
            val ok = runCatching { applyData(parsed) }.isSuccess
            if (!ok) before?.let { runCatching { applyData(it) } }
            // Find an export from another phone's songs on this one.
            SongKeys.reconcile(context)
            Toast.makeText(
                context,
                when {
                    ok -> "Data imported";
                    before != null -> "Could not import, nothing was changed";
                    else -> "Could not import that file"
                },
                Toast.LENGTH_SHORT,
            ).show()
        }
    }
    Spacer(Modifier.height(12.dp))
    Card {
        NavRow(
            Icons.Outlined.FileUpload,
            "Export data",
            "Settings, listening history, playlists and Replay, as one JSON file",
            chevron = false,
        ) {
            exporter.launch("ghostly-backup.json")
        }
        NavRow(
            Icons.Outlined.FileDownload,
            "Import data",
            "Replaces the settings and history on this device",
            last = true,
            chevron = false,
        ) {
            importer.launch(arrayOf("application/json", "text/plain", "*/*"))
        }
    }
    Spacer(Modifier.height(20.dp))
    Card {
        NavRow(
            Icons.Rounded.History,
            "Clear listening history",
            countText(stats.size, "song") + " in history",
            chevron = false,
        ) { ask = "history" }
        NavRow(
            Icons.Outlined.StarOutline,
            "Clear liked songs",
            countText(favs.size, "song") + " liked",
            last = true,
            chevron = false,
        ) { ask = "favorites" }
    }
    Note(
        "Your history and liked songs only live on this phone. They are used for Home (Recently Played, Most Played). Exports leave out your Last.fm sign-in.",
    )

    when (ask) {
        "history" -> Confirm(
            "Clear listening history?",
            "Recently Played and Most Played start over.",
            "Clear",
            onConfirm = {
                History.clearHistory()
                ask = null
            },
            onDismiss = { ask = null },
        )

        "favorites" -> Confirm(
            "Clear liked songs?",
            "Liked is emptied. Your other playlists stay.",
            "Clear",
            onConfirm = {
                History.clearFavorites()
                ask = null
            },
            onDismiss = { ask = null },
        )
    }
}

private const val BIT_PERFECT_BYPASSED = "Bit-perfect output is ready, so the faded settings are bypassed. " +
    "They work again when the DAC is disconnected or the mode is off."

@Composable
private fun OutputCard() {
    val status by OutputStatus.current.collectAsState()
    val pcm by Prefs.outputPcmMode.state.collectAsState()
    val preferUsb by Prefs.preferUsbDac.state.collectAsState()
    val mode by Prefs.bitPerfectMode.state.collectAsState()
    val bitPerfect by BitPerfectOutput.status.collectAsState()
    val dacVolume by BitPerfectOutput.hardwareVolume.collectAsState()
    val allowFixed by Prefs.usbAllowFixedVolume.state.collectAsState()
    val convert by Prefs.convertForLimitedDac.state.collectAsState()
    var picking by remember { mutableStateOf(false) }
    var confirmMode by remember { mutableStateOf<BitPerfectMode?>(null) }
    var confirmFixed by remember { mutableStateOf(false) }

    val showVolume = dacVolume?.takeIf { it.available }
    val showFixed = mode == BitPerfectMode.USB_DIRECT
    val showConvert = mode != BitPerfectMode.OFF && mode.isSupported

    Card {
        Row(Modifier.fillMaxWidth().padding(top = 13.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.Rounded.GraphicEq,
                null,
                tint = GhostlyColors.Text,
                modifier = Modifier.padding(start = 20.dp).size(26.dp),
            )
            Column(Modifier.weight(1f).padding(start = 18.dp, end = 18.dp)) {
                Text("Output precision", color = GhostlyColors.Text, fontSize = 18.sp)
                Text(
                    buildString {
                        append(status.sink)
                        append(" · ")
                        append(status.deviceName)
                        status.sampleRateHz?.let { append(" · ${it / 1000.0} kHz") }
                        append(" · ")
                        append(OutputStatus.encodingLabel(status))
                    },
                    color = GhostlyColors.TextSecondary,
                    fontSize = 15.sp,
                )
            }
        }
        SegmentedTabs(
            OutputPcmMode.entries.map(OutputPcmMode::label),
            OutputPcmMode.entries.indexOf(pcm),
            { Prefs.outputPcmMode.set(OutputPcmMode.entries[it]) },
            Modifier.padding(top = 12.dp, bottom = 14.dp),
            container = GhostlyColors.CardHigh,
        )
        HorizontalDivider(
            thickness = 0.5.dp,
            color = GhostlyColors.CardHigh,
            modifier = Modifier.padding(start = 64.dp),
        )
        SwitchRow(Icons.Outlined.Usb, "Prefer USB DAC", if (status.isUsb) "Connected" else null, checked = preferUsb) {
            Prefs.preferUsbDac.set(it)
        }
        // Both the mode and the device name can be long, so they go under the title.
        Row(Modifier.fillMaxWidth().clickable { picking = true }, verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.Outlined.Usb,
                null,
                tint = GhostlyColors.Text,
                modifier = Modifier.padding(start = 20.dp).size(26.dp),
            )
            Column(Modifier.weight(1f).padding(start = 18.dp)) {
                Row(Modifier.padding(vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Bit-perfect output", color = GhostlyColors.Text, fontSize = 18.sp)
                        Text(
                            bitPerfectSubtitle(mode, bitPerfect),
                            color = GhostlyColors.TextSecondary,
                            fontSize = 15.sp,
                        )
                        Text(
                            mode.label,
                            color = GhostlyColors.Accent,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                    Icon(
                        BitChordIcons.ChevronRight,
                        null,
                        tint = GhostlyColors.TextSecondary,
                        modifier = Modifier.padding(start = 10.dp).size(16.dp),
                    )
                    Spacer(Modifier.width(18.dp))
                }
                if (showVolume != null || showFixed ||
                    showConvert
                ) {
                    HorizontalDivider(thickness = 0.5.dp, color = GhostlyColors.CardHigh)
                }
            }
        }
        // The only volume direct USB has, since nothing upstream may scale a sample.
        showVolume?.let { volume ->
            SliderRow(
                Icons.Rounded.VolumeUp, "DAC volume", "Set on the DAC itself; the music is not scaled",
                "%.1f dB".format(volume.currentDb), volume.currentDb.toFloat(),
                { BitPerfectOutput.setHardwareVolume(it.toDouble()) },
                volume.minDb.toFloat()..volume.maxDb.toFloat(), 0, last = !showFixed && !showConvert,
            )
        }
        if (showFixed) {
            SwitchRow(
                Icons.Rounded.VolumeUp,
                "Allow DACs without volume control",
                "Otherwise such a DAC plays through normal output",
                checked = allowFixed,
                last = !showConvert,
            ) { enabled ->
                if (enabled) confirmFixed = true else Prefs.usbAllowFixedVolume.set(false)
            }
        }
        if (showConvert) {
            SwitchRow(
                Icons.Rounded.Tune,
                "Convert for lower-spec DACs",
                "Converts tracks above your DAC's limit to its highest format. Tracks may take longer to start and won't be bit-perfect to the original.",
                checked = convert,
                last = true,
            ) { Prefs.convertForLimitedDac.set(it) }
        }
    }

    if (picking) {
        BitPerfectModePicker(mode, onDismiss = { picking = false }) { chosen ->
            picking = false
            if (chosen == BitPerfectMode.OFF) {
                Prefs.bitPerfectMode.set(chosen)
            } else if (chosen != mode) {
                confirmMode = chosen
            }
        }
    }
    confirmMode?.let { chosen ->
        Confirm(
            "Turn on bit-perfect output?",
            "The DAC gets the music at full scale, and the phone's volume buttons may stop working. Turn the DAC or amplifier down before you play.",
            "Enable",
            onConfirm = {
                Prefs.bitPerfectMode.set(chosen)
                confirmMode = null
            },
            onDismiss = { confirmMode = null },
        )
    }
    if (confirmFixed) {
        Confirm(
            "Play at full scale?",
            "Ghostly can't set this kind of DAC's volume, so it plays at full scale and only the DAC's own knob, if it has one, controls loudness. This can be dangerously loud with sensitive headphones.",
            "Allow",
            onConfirm = {
                Prefs.usbAllowFixedVolume.set(true)
                confirmFixed = false
            },
            onDismiss = { confirmFixed = false },
        )
    }
}

/** Modes this phone can't use are greyed out. */
@Composable
private fun BitPerfectModePicker(current: BitPerfectMode, onDismiss: () -> Unit, onPick: (BitPerfectMode) -> Unit) {
    // In the order Off, USB DAC (direct driver), Built-in DAC, USB DAC.
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = GhostlyColors.Card,
        title = { Text("Bit-perfect output", color = GhostlyColors.Text) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                BitPerfectMode.entries.forEach { option ->
                    val enabled = option.isSupported
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                            .clickable(enabled = enabled) { onPick(option) }
                            .alpha(if (enabled) 1f else 0.4f).padding(vertical = 10.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(option.label, color = GhostlyColors.Text, fontSize = 17.sp)
                            Text(
                                option.description,
                                color = GhostlyColors.TextSecondary,
                                fontSize = 14.sp,
                                lineHeight = 18.sp,
                            )
                        }
                        if (option == current) {
                            Icon(
                                Icons.Rounded.Check,
                                null,
                                tint = GhostlyColors.Accent,
                                modifier = Modifier.padding(start = 12.dp).size(22.dp),
                            )
                        }
                    }
                }
                Text(
                    "Sends the track to the DAC unchanged. Crossfade, skip silence, playback speed and Ghostly's volume are bypassed.",
                    color = GhostlyColors.TextSecondary,
                    fontSize = 13.sp,
                    lineHeight = 17.sp,
                    modifier = Modifier.padding(top = 10.dp),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Done", color = GhostlyColors.Accent, fontWeight = FontWeight.SemiBold)
            }
        },
    )
}

private val BitPerfectMode.label: String
    get() = when (this) {
        BitPerfectMode.OFF -> "Off"
        BitPerfectMode.USB_ANDROID -> "USB DAC"
        BitPerfectMode.DAP_EXCLUSIVE -> "Built-in DAC (AAudio exclusive)"
        BitPerfectMode.USB_DIRECT -> "USB DAC (direct driver)"
    }

/** Independent of what is plugged in. */
private val BitPerfectMode.isSupported: Boolean
    get() = when (this) {
        BitPerfectMode.OFF -> true
        BitPerfectMode.USB_ANDROID -> Build.VERSION.SDK_INT >= 34
        BitPerfectMode.DAP_EXCLUSIVE -> Build.VERSION.SDK_INT >= 27
        BitPerfectMode.USB_DIRECT -> true
    }

private val BitPerfectMode.description: String
    get() = when {
        this == BitPerfectMode.USB_ANDROID && !isSupported -> "Requires Android 14 or later"

        this == BitPerfectMode.DAP_EXCLUSIVE && !isSupported -> "Requires Android 8.1 or later"

        this == BitPerfectMode.OFF -> "Audio goes through Android's mixer and Ghostly's effects."

        this == BitPerfectMode.USB_ANDROID ->
            "Android 14 opens the DAC at each track's own rate and bit depth, without mixing or resampling."

        this == BitPerfectMode.USB_DIRECT ->
            "Ghostly drives the DAC itself, on any Android version, and sets its volume on the DAC. " +
                "Asks for USB permission. Can be much louder than normal output."

        else ->
            "For music players with their own DAC. Opens the headphone or line output exclusively " +
                "at each track's own rate. Not every device grants exclusive mode."
    }

/**
 * What the output is doing now, not what was asked of it: a mode can be on while the track still
 * goes through the mixer.
 */
private fun bitPerfectSubtitle(mode: BitPerfectMode, status: BitPerfectOutput.Status): String = when {
    mode == BitPerfectMode.OFF || !mode.isSupported -> mode.description

    status.active && status.dacLimited ->
        "${outputText(status)} · DAC max, converted from this track's format"

    status.active && !status.exact -> "${status.deviceName.orEmpty()} · not exact: this source isn't lossless PCM"

    status.active -> outputText(status)

    status.fallbackReason != null -> "Not available for this track (${status.fallbackReason})"

    else -> "Waiting for a lossless track on a supported output"
}

private fun outputText(status: BitPerfectOutput.Status): String {
    val kiloHertz = "%.1f".format(status.sampleRateHz / 1000.0)
    return "${status.deviceName.orEmpty()} · $kiloHertz kHz · ${status.outputBits}-bit"
}

/**
 * Faded and untouchable while bit-perfect output is ready. Only takes touches that would change
 * something, so the page still scrolls from these rows.
 */
@Composable
private fun Bypassed(isBypassed: Boolean, content: @Composable () -> Unit) {
    val alpha by animateFloatAsState(if (isBypassed) 0.38f else 1f, label = "bypassed")
    Column(
        Modifier.alpha(alpha).then(
            if (isBypassed) {
                Modifier.pointerInput(Unit) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial).consume()
                        var sideways: Boolean? = null
                        var travel = Offset.Zero
                        do {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            event.changes.forEach { change ->
                                when {
                                    change.changedToUpIgnoreConsumed() -> change.consume()

                                    change.positionChanged() -> {
                                        travel += change.positionChange()
                                        if (sideways == null &&
                                            travel.getDistance() > viewConfiguration.touchSlop / 2
                                        ) {
                                            sideways = abs(travel.x) > abs(travel.y)
                                        }
                                        if (sideways == true) change.consume()
                                    }
                                }
                            }
                        } while (event.changes.any { it.pressed })
                    }
                }
            } else {
                Modifier
            },
        ),
    ) { content() }
}

/** "Music" for a granted tree like primary:Music. */
private fun lyricsFolderName(tree: String): String = runCatching {
    DocumentsContract.getTreeDocumentId(Uri.parse(tree)).substringAfter(':').ifEmpty { "Phone storage" }
}.getOrDefault("Chosen folder")

@Composable
private fun SearchField(value: String, onChange: (String) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 18.dp).padding(top = 12.dp).height(52.dp)
            .clip(RoundedCornerShape(16.dp)).background(GhostlyColors.Card).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(BitChordIcons.Search, null, tint = GhostlyColors.TextSecondary, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(14.dp))
        Box(Modifier.weight(1f)) {
            if (value.isEmpty()) Text("Search settings", color = GhostlyColors.TextSecondary, fontSize = 18.sp)
            BasicTextField(
                value,
                onChange,
                singleLine = true,
                textStyle = TextStyle(color = GhostlyColors.Text, fontSize = 18.sp, fontFamily = Inter),
                cursorBrush = SolidColor(GhostlyColors.Text),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (value.isNotEmpty()) {
            Icon(
                Icons.Rounded.Cancel,
                "Clear",
                tint = GhostlyColors.TextSecondary,
                modifier = Modifier.size(22.dp).clickable { onChange("") },
            )
        }
    }
}

@Composable
private fun Card(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp).clip(RoundedCornerShape(20.dp)).background(
            GhostlyColors.Card,
        ),
        content = content,
    )
}

@Composable
private fun Label(text: String) {
    Text(
        text.uppercase(),
        color = GhostlyColors.TextSecondary,
        fontSize = 14.sp,
        fontWeight = FontWeight.Medium,
        modifier = Modifier.padding(start = 30.dp, top = 30.dp, bottom = 10.dp),
    )
}

@Composable
private fun Note(text: String) {
    Text(
        text,
        color = GhostlyColors.TextSecondary,
        fontSize = 15.sp,
        lineHeight = 20.sp,
        modifier = Modifier.padding(start = 30.dp, end = 24.dp, top = 10.dp),
    )
}

@Composable
private fun NavRow(
    icon: ImageVector,
    title: String,
    subtitle: String?,
    value: String? = null,
    last: Boolean = false,
    chevron: Boolean = true,
    onClick: () -> Unit,
) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = GhostlyColors.Text, modifier = Modifier.padding(start = 20.dp).size(26.dp))
        Column(Modifier.weight(1f).padding(start = 18.dp)) {
            Row(
                Modifier.padding(vertical = if (subtitle == null) 18.dp else 13.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(title, color = GhostlyColors.Text, fontSize = 18.sp)
                    if (subtitle != null) Text(subtitle, color = GhostlyColors.TextSecondary, fontSize = 15.sp)
                }
                if (value !=
                    null
                ) {
                    Text(
                        value,
                        color = GhostlyColors.TextSecondary,
                        fontSize = 18.sp,
                        modifier = Modifier.padding(start = 8.dp),
                    )
                }
                if (chevron) {
                    Icon(
                        BitChordIcons.ChevronRight,
                        null,
                        tint = GhostlyColors.TextSecondary,
                        modifier = Modifier.padding(start = 10.dp).size(16.dp),
                    )
                }
                Spacer(Modifier.width(18.dp))
            }
            if (!last) HorizontalDivider(thickness = 0.5.dp, color = GhostlyColors.CardHigh)
        }
    }
}

@Composable
private fun SwitchRow(
    icon: ImageVector,
    title: String,
    subtitle: String?,
    checked: Boolean,
    enabled: Boolean = true,
    last: Boolean = false,
    /** What tapping the row (not the switch) does; flips the switch when null. */
    onClick: (() -> Unit)? = null,
    onChange: (Boolean) -> Unit,
) {
    val fade = if (enabled) 1f else 0.4f
    Row(
        Modifier.fillMaxWidth().clickable(enabled = enabled) { onClick?.invoke() ?: onChange(!checked) },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            icon,
            null,
            tint = GhostlyColors.Text.copy(alpha = fade),
            modifier = Modifier.padding(start = 20.dp).size(26.dp),
        )
        Column(Modifier.weight(1f).padding(start = 18.dp)) {
            Row(Modifier.padding(vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(title, color = GhostlyColors.Text.copy(alpha = fade), fontSize = 18.sp)
                    if (subtitle !=
                        null
                    ) {
                        Text(subtitle, color = GhostlyColors.TextSecondary.copy(alpha = fade), fontSize = 15.sp)
                    }
                }
                IosSwitch(checked, onChange, enabled = enabled)
                Spacer(Modifier.width(16.dp))
            }
            if (!last) HorizontalDivider(thickness = 0.5.dp, color = GhostlyColors.CardHigh)
        }
    }
}

/** The divider starts at the text. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SliderRow(
    icon: ImageVector,
    title: String,
    subtitle: String?,
    value: String,
    sliderValue: Float,
    onSliderValue: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    steps: Int,
    last: Boolean = false,
) {
    val colors = SliderDefaults.colors(
        thumbColor = GhostlyColors.Text,
        activeTrackColor = GhostlyColors.Text,
        inactiveTrackColor = GhostlyColors.CardHigh,
    )
    Row(Modifier.fillMaxWidth()) {
        Icon(icon, null, tint = GhostlyColors.Text, modifier = Modifier.padding(start = 20.dp, top = 14.dp).size(26.dp))
        Column(Modifier.weight(1f).padding(start = 18.dp)) {
            Row(Modifier.padding(top = 12.dp, end = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(title, color = GhostlyColors.Text, fontSize = 18.sp)
                    if (subtitle != null) Text(subtitle, color = GhostlyColors.TextSecondary, fontSize = 15.sp)
                }
                Spacer(Modifier.width(12.dp))
                Text(value, color = GhostlyColors.TextSecondary, fontSize = 18.sp)
            }
            Slider(
                value = sliderValue,
                onValueChange = onSliderValue,
                valueRange = valueRange,
                steps = steps,
                colors = colors,
                track = { state ->
                    SliderDefaults.Track(
                        sliderState = state,
                        colors = colors,
                        drawStopIndicator = null,
                        drawTick = { _, _ -> },
                    )
                },
                modifier = Modifier.padding(end = 18.dp),
            )
            if (!last) HorizontalDivider(thickness = 0.5.dp, color = GhostlyColors.CardHigh)
        }
    }
}

/** A switch row bound to one saved setting. [after] runs after it changes (e.g. rescan). */
@Composable
private fun PrefRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    pref: BoolPref,
    last: Boolean = false,
    after: () -> Unit = {},
) {
    val enabled by pref.state.collectAsState()
    SwitchRow(icon, title, subtitle, checked = enabled, last = last) {
        pref.set(it)
        after()
    }
}

@Composable
private fun Confirm(title: String, text: String, action: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = GhostlyColors.Card,
        title = { Text(title, color = GhostlyColors.Text) },
        text = { Text(text, color = GhostlyColors.TextSecondary) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(action, color = GhostlyColors.Accent, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = GhostlyColors.Text) } },
    )
}

@Composable
private fun LastfmLoginAlert(onDismiss: () -> Unit) {
    var usernameInput by remember { mutableStateOf("") }
    var passwordInput by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val signIn: () -> Unit = {
        loading = true
        error = null
        scope.launch {
            try {
                LastFM.initialize(apiKey = BuildConfig.LASTFM_API_KEY, secret = BuildConfig.LASTFM_SECRET)
                LastFM.getMobileSession(usernameInput.trim(), passwordInput)
                    .onSuccess { auth ->
                        Prefs.linkLastfm(auth.session.name, auth.session.key)
                        onDismiss()
                    }
                    .onFailure { e -> error = e.message ?: "Login failed" }
            } catch (e: Exception) {
                error = e.message ?: "Login failed"
            } finally {
                loading = false
            }
        }
    }
    Dialog(
        onDismissRequest = { if (!loading) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            Modifier.width(270.dp).clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surface),
        ) {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 19.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    "Last.fm login",
                    style = MaterialTheme.typography.bodyLarge.copy(fontSize = 17.sp, fontWeight = FontWeight.W600),
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                )
                Text(
                    error ?: "Sign in with your Last.fm account to enable scrobbling.",
                    modifier = Modifier.padding(top = 4.dp, bottom = 14.dp),
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp, lineHeight = 17.sp),
                    color = if (error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                )
                PillTextField(
                    usernameInput,
                    { usernameInput = it },
                    "Username",
                    enabled = !loading,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                )
                Spacer(Modifier.height(8.dp))
                PillTextField(
                    passwordInput,
                    { passwordInput = it },
                    "Password",
                    enabled = !loading,
                    isPassword = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(
                        onDone = { if (usernameInput.isNotBlank() && passwordInput.isNotBlank()) signIn() },
                    ),
                )
            }
            AlertRule()
            AlertAction(
                if (loading) "Signing in…" else "Sign in",
                emphasised = true,
                onClick = signIn,
                enabled = !loading && usernameInput.isNotBlank() && passwordInput.isNotBlank(),
            )
            AlertRule()
            AlertAction("Cancel", emphasised = false, onClick = onDismiss, enabled = !loading)
        }
    }
}

@Composable
private fun PillTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    enabled: Boolean = true,
    isPassword: Boolean = false,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
) {
    Box(
        Modifier.fillMaxWidth().height(40.dp)
            .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(11.dp))
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        if (value.isEmpty()) {
            Text(
                placeholder,
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        BasicTextField(
            value = value, onValueChange = onValueChange, enabled = enabled, singleLine = true,
            textStyle = MaterialTheme.typography.bodyMedium.copy(
                fontSize = 15.sp,
                color = MaterialTheme.colorScheme.onBackground,
            ),
            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
            visualTransformation = if (isPassword) PasswordVisualTransformation() else VisualTransformation.None,
            keyboardOptions = keyboardOptions, keyboardActions = keyboardActions,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun AlertAction(label: String, emphasised: Boolean, onClick: () -> Unit, enabled: Boolean = true) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    Box(
        Modifier.fillMaxWidth().height(44.dp)
            .background(if (pressed) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.09f) else Color.Transparent)
            .clickable(enabled = enabled, indication = null, interactionSource = interactionSource, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodyLarge.copy(
                fontSize = 17.sp,
                fontWeight = if (emphasised) FontWeight.W600 else FontWeight.W400,
            ),
            color = MaterialTheme.colorScheme.primary.copy(alpha = if (enabled) 1f else 0.4f),
        )
    }
}

/** [after] runs after the setting changes. */
@Composable
private fun AlertRule() {
    Box(Modifier.fillMaxWidth().height(0.5.dp).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f)))
}

@Composable
private fun DuplicatesPage(songs: List<Song>, scanning: Boolean, onRescan: () -> Unit, onPlay: (Song) -> Unit) {
    val context = LocalContext.current
    val groups = remember(songs) { Duplicates.find(songs) }
    val info by produceState(emptyMap<Long, MusicRepository.FileInfo>(), groups) {
        value = MusicRepository.fileInfo(context, groups.flatten())
    }
    var deleting by remember { mutableStateOf<List<Song>?>(null) }
    // Android 11 and up asks the listener itself before deleting a file.
    val deleter = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            Toast.makeText(context, "Deleted", Toast.LENGTH_SHORT).show()
            onRescan()
        }
    }

    fun delete(copies: List<Song>) {
        if (Build.VERSION.SDK_INT < 30) return
        val request = MediaStore.createDeleteRequest(context.contentResolver, copies.map { it.uri })
        deleter.launch(IntentSenderRequest.Builder(request.intentSender).build())
    }

    fun hide(copies: List<Song>) {
        Prefs.hideSongs(copies.map { it.id })
        onRescan()
        Toast.makeText(
            context,
            if (copies.size == 1) "Song hidden" else "${copies.size} songs hidden",
            Toast.LENGTH_SHORT,
        ).show()
    }

    Note(
        "Songs with the same title and artist and about the same length. Tap a copy to play it. " +
            "Hiding keeps the file and only takes it out of Ghostly.",
    )
    if (groups.isEmpty()) {
        Spacer(Modifier.height(20.dp))
        Card {
            NavRow(
                Icons.Outlined.ContentCopy,
                if (scanning) "Looking…" else "No duplicates found",
                null,
                last = true,
                chevron = false,
            ) {}
        }
        return
    }
    groups.forEach { copies ->
        val best = if (info.isEmpty()) null else Duplicates.best(copies, info)
        val others = copies.filter { it.id != best?.id }
        Text(
            copies.first().title,
            color = GhostlyColors.Text,
            fontSize = 17.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 30.dp, end = 24.dp, top = 26.dp),
        )
        Text(
            copies.first().artist,
            color = GhostlyColors.TextSecondary,
            fontSize = 15.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 30.dp, end = 24.dp, bottom = 10.dp),
        )
        Card {
            copies.forEach { song ->
                CopyRow(
                    song,
                    info[song.id],
                    isBest = song.id == best?.id,
                    onPlay = { onPlay(song) },
                    onHide = { hide(listOf(song)) },
                    onDelete = { deleting = listOf(song) },
                )
            }
            if (best != null) {
                NavRow(
                    Icons.Outlined.VisibilityOff,
                    "Keep the best copy",
                    if (others.size == 1) "Hides the other one" else "Hides the other ${others.size}",
                    last = true,
                    chevron = false,
                ) { hide(others) }
            }
        }
    }

    deleting?.let { copies ->
        val name = info[copies.first().id]?.name ?: copies.first().title
        Confirm(
            "Delete this file?",
            "$name is removed from the phone, not only from Ghostly.",
            "Delete",
            onConfirm = {
                delete(copies)
                deleting = null
            },
            onDismiss = { deleting = null },
        )
    }
}

/** One copy of a duplicated song: where it is, its format and size, and what can be done with it. */
@Composable
private fun CopyRow(
    song: Song,
    info: MusicRepository.FileInfo?,
    isBest: Boolean,
    onPlay: () -> Unit,
    onHide: () -> Unit,
    onDelete: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    val details = buildList {
        info?.format?.let(::add)
        info?.kbps?.takeIf { it > 0 }?.let { add("$it kbps") }
        info?.bytes?.takeIf { it > 0 }?.let { add(String.format(Locale.ROOT, "%.1f MB", it / 1_048_576.0)) }
        add(formatLength(song.durationMs))
    }.joinToString(" · ")
    Row(Modifier.fillMaxWidth().clickable(onClick = onPlay), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(start = 20.dp)) {
            Row(Modifier.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            info?.name ?: song.title,
                            color = GhostlyColors.Text,
                            fontSize = 17.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (isBest) {
                            Text(
                                "Best",
                                color = GhostlyColors.Accent,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(start = 8.dp).clip(CircleShape).background(
                                    GhostlyColors.CardHigh,
                                )
                                    .padding(horizontal = 8.dp, vertical = 2.dp),
                            )
                        }
                    }
                    Text(
                        song.folder.ifEmpty { "/" },
                        color = GhostlyColors.TextSecondary,
                        fontSize = 14.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(details, color = GhostlyColors.TextSecondary, fontSize = 14.sp)
                }
                Box {
                    Icon(
                        Icons.Outlined.MoreHoriz,
                        "More",
                        tint = GhostlyColors.Text,
                        modifier = Modifier.padding(horizontal = 10.dp).size(40.dp).clip(CircleShape)
                            .clickable { menu = true }.padding(8.dp),
                    )
                    DropdownMenu(menu, onDismissRequest = { menu = false }, containerColor = GhostlyColors.Card) {
                        DropdownMenuItem(
                            text = { Text("Hide from Ghostly", color = GhostlyColors.Text) },
                            leadingIcon = { Icon(Icons.Outlined.VisibilityOff, null, tint = GhostlyColors.Text) },
                            onClick = {
                                menu = false
                                onHide()
                            },
                        )
                        if (Build.VERSION.SDK_INT >= 30) {
                            DropdownMenuItem(
                                text = { Text("Delete file", color = GhostlyColors.Text) },
                                leadingIcon = { Icon(Icons.Outlined.Delete, null, tint = GhostlyColors.Text) },
                                onClick = {
                                    menu = false
                                    onDelete()
                                },
                            )
                        }
                    }
                }
            }
            HorizontalDivider(thickness = 0.5.dp, color = GhostlyColors.CardHigh)
        }
    }
}

private fun formatLength(ms: Long): String {
    val seconds = ms / 1000
    return "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}"
}

/** A folder's path, the audio files in and under it, and its subfolders. */
private data class AudioFolder(val path: String, val files: Int, val subfolders: Int)

/** The folders directly inside [parent] ("" for the top), from every audio file's folder. */
private fun foldersIn(parent: String, all: Map<String, Int>): List<AudioFolder> {
    val prefix = if (parent.isEmpty()) "" else "$parent/"
    val children = HashMap<String, Pair<Int, MutableSet<String>>>()
    for ((folder, n) in all) {
        if (!folder.startsWith(prefix) || folder.length == prefix.length) continue
        val rest = folder.substring(prefix.length)
        val name = rest.substringBefore('/')
        val (files, subs) = children[name] ?: (0 to mutableSetOf())
        if ('/' in rest) subs += rest.substringAfter('/').substringBefore('/')
        children[name] = (files + n) to subs
    }
    return children.map { (name, v) -> AudioFolder(prefix + name, v.first, v.second.size) }
        .sortedBy { it.path.lowercase() }
}

/** Every folder with audio, each with a switch. A folder turned off takes the ones inside it along. */
@Composable
private fun FoldersPage(onRescan: () -> Unit) {
    val context = LocalContext.current
    val skipped by Prefs.skippedFolders.collectAsState()
    val counts by produceState<Map<String, Int>?>(null) {
        value =
            runCatching { MusicRepository.scan(context).groupingBy { it.folder }.eachCount() }.getOrDefault(emptyMap())
    }
    // Before Android 10 a song's folder is a full path, so the page walks it without the leading "/"
    // and puts it back when saving.
    val lead = if (counts?.keys?.any { it.startsWith("/") } == true) "/" else ""
    var openPath by rememberSaveable { mutableStateOf("") }
    BackHandler(enabled = openPath.isNotEmpty()) { openPath = openPath.substringBeforeLast('/', "") }
    // The library is read again once, on the way out.
    var changed by remember { mutableStateOf(false) }
    DisposableEffect(Unit) { onDispose { if (changed) onRescan() } }
    if (openPath.isEmpty()) {
        Note(
            "Songs in a folder you turn off stay on the phone but are left out of the library, search, Home and Android Auto. Tap a folder to see the folders inside it.",
        )
    } else {
        Note(openPath.replace("/", " / "))
    }
    Spacer(Modifier.height(20.dp))
    val all = counts
    val list = remember(all, openPath) { all?.let { foldersIn(openPath, it.mapKeys { (k, _) -> k.trimStart('/') }) } }
    val parentOff = openPath.isNotEmpty() && MusicRepository.isSkippedFolder(lead + openPath, skipped)
    Card {
        when {
            list == null -> NavRow(Icons.Outlined.Folder, "Looking…", null, last = true, chevron = false) {}

            list.isEmpty() -> NavRow(Icons.Outlined.Folder, "No music found", null, last = true, chevron = false) {}

            else -> list.forEachIndexed { i, folder ->
                val own = lead + folder.path in skipped
                val off = own || parentOff
                val details = buildList {
                    add("${folder.files} file" + if (folder.files == 1) "" else "s")
                    if (folder.subfolders >
                        0
                    ) {
                        add("${folder.subfolders} folder" + if (folder.subfolders == 1) "" else "s")
                    }
                }.joinToString(" · ")
                SwitchRow(
                    if (off) Icons.Outlined.FolderOff else Icons.Outlined.Folder,
                    folder.path.substringAfterLast('/'),
                    details,
                    checked = !off,
                    enabled = !parentOff,
                    last = i == list.lastIndex,
                    onClick = if (folder.subfolders > 0) ({ openPath = folder.path }) else null,
                ) { enabled ->
                    Prefs.setFolderSkipped(lead + folder.path, !enabled)
                    changed = true
                }
            }
        }
    }
}

@Composable
private fun HiddenPage(onRescan: () -> Unit) {
    val context = LocalContext.current
    val hidden by Prefs.hiddenSongs.collectAsState()
    val songs by produceState<List<Song>?>(null, hidden) {
        value = runCatching {
            MusicRepository.load(context, filterNonMusic = false, includeHidden = true).songs.filter { it.id in hidden }
        }.getOrDefault(emptyList())
    }

    fun unhide(ids: Collection<Long>) {
        Prefs.unhideSongs(ids)
        onRescan()
    }
    // A hidden file that is gone from the phone can't come back as anything.
    LaunchedEffect(songs) {
        val found = songs ?: return@LaunchedEffect
        val gone = hidden - found.map { it.id }.toSet()
        if (gone.isNotEmpty()) Prefs.unhideSongs(gone)
    }
    Note("Hidden songs stay on the phone but are left out of the library, search, Home and Android Auto.")
    Spacer(Modifier.height(20.dp))
    val list = songs
    Card {
        when {
            list == null -> NavRow(Icons.Outlined.VisibilityOff, "Looking…", null, last = true, chevron = false) {}

            list.isEmpty() -> NavRow(
                Icons.Outlined.VisibilityOff,
                "No hidden songs",
                null,
                last = true,
                chevron = false,
            ) {}

            else -> {
                list.forEach { song ->
                    NavRow(
                        Icons.Outlined.Visibility,
                        song.title,
                        "${song.artist} · ${song.folder.ifEmpty { "/" }}",
                        value = "Unhide",
                        chevron = false,
                    ) { unhide(listOf(song.id)) }
                }
                NavRow(Icons.Outlined.Visibility, "Unhide all", null, last = true, chevron = false) {
                    unhide(list.map { it.id })
                }
            }
        }
    }
}
