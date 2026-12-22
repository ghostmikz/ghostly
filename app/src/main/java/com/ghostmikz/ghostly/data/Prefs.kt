package com.ghostmikz.ghostly.data

import android.content.Context
import android.content.SharedPreferences
import com.ghostmikz.ghostly.BuildConfig
import com.ghostmikz.ghostly.lastfm.LastFM
import com.ghostmikz.ghostly.lastfm.ScrobbleQueue
import com.ghostmikz.ghostly.ui.skins.VinylColorMode
import com.ghostmikz.ghostly.ui.skins.VinylFinish
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONObject

/** One on/off setting, readable as a flow by the UI and the playback service. */
class BoolPref internal constructor(
    private val key: String,
    private val default: Boolean,
    internal val onDevice: Boolean = false,
) {
    private val flow = MutableStateFlow(default)
    val state: StateFlow<Boolean> = flow
    val value: Boolean get() = flow.value

    internal fun load(preferences: SharedPreferences) {
        flow.value = runCatching { preferences.getBoolean(key, default) }.getOrDefault(default)
    }

    fun set(enabled: Boolean) {
        flow.value = enabled
        Prefs.edit(onDevice) { putBoolean(key, enabled) }
    }
}

class IntPref internal constructor(private val key: String, private val default: Int) {
    private val flow = MutableStateFlow(default)
    val state: StateFlow<Int> = flow
    val value: Int get() = flow.value

    internal fun load(preferences: SharedPreferences) {
        flow.value = runCatching { preferences.getInt(key, default) }.getOrDefault(default)
    }

    fun set(v: Int) {
        flow.value = v
        Prefs.edit { putInt(key, v) }
    }
}

class FloatPref internal constructor(private val key: String, private val default: Float) {
    private val flow = MutableStateFlow(default)
    val state: StateFlow<Float> = flow
    val value: Float get() = flow.value

    internal fun load(preferences: SharedPreferences) {
        flow.value = runCatching { preferences.getFloat(key, default) }.getOrDefault(default)
    }

    fun set(v: Float) {
        flow.value = v
        Prefs.edit { putFloat(key, v) }
    }
}

/** One choice among an enum's values, saved by name. */
class EnumPref<E : Enum<E>> internal constructor(
    internal val key: String,
    private val default: E,
    private val values: List<E>,
    internal val onDevice: Boolean = false,
) {
    private val flow = MutableStateFlow(default)
    val state: StateFlow<E> = flow
    val value: E get() = flow.value

    internal fun load(preferences: SharedPreferences) {
        // An older import could have stored this key as a Boolean, and getString throwing on it would crash
        // every launch.
        val saved = runCatching { preferences.getString(key, null) }.getOrNull()
        flow.value = values.firstOrNull { it.name == saved } ?: default
    }

    fun set(v: E) {
        flow.value = v
        Prefs.edit(onDevice) { putString(key, v.name) }
    }
}

/**
 * Media3 opens either a 16-bit or a float track. Float carries a 24-bit file's extra depth through,
 * on outputs that take it.
 */
enum class OutputPcmMode(val label: String) {
    PCM_16("16-bit PCM"),
    FLOAT_32("32-bit float"),
}

/**
 * Which exclusive output, if any, a track is sent to unchanged. Bypasses crossfade, speed, skip
 * silence and software volume, all of which would change the samples. See
 * [com.ghostmikz.ghostly.playback.bitperfect.BitPerfectOutput].
 */
enum class BitPerfectMode {
    OFF,

    /** The app's own USB Audio Class driver on libusb: any Android version, volume set on the DAC. */
    USB_DIRECT,

    /** An AAudio exclusive stream to a built-in DAC, for digital audio players. */
    DAP_EXCLUSIVE,

    /** Android 14's bit-perfect mixer for a USB DAC. */
    USB_ANDROID,
}

object Prefs {
    private lateinit var preferences: SharedPreferences
    private lateinit var account: SharedPreferences

    /** Settings that only mean something on this phone, in a file the backup rules leave out. */
    private lateinit var device: SharedPreferences
    private const val ACCOUNT_FILE = "ghostly_account"
    private const val DEVICE_FILE = "ghostly_device"

    private val _lastfmUser = MutableStateFlow("")
    val lastfmUser: StateFlow<String> = _lastfmUser

    private val _localSort = MutableStateFlow(LocalMusicSort.TITLE_ASC)
    val localSort: StateFlow<LocalMusicSort> = _localSort

    fun setLocalSort(order: LocalMusicSort) {
        _localSort.value = order
        edit { putString("local_music_sort", order.name) }
    }

    /** A document tree URI, or blank. */
    private val _lyricsFolder = MutableStateFlow("")
    val lyricsFolder: StateFlow<String> = _lyricsFolder

    fun setLyricsFolder(uri: String) {
        _lyricsFolder.value = uri
        edit(onDevice = true) { putString("lyrics_folder", uri) }
    }

    /** Kept by MediaStore id. */
    // Folders left out of the library, along with the folders inside them.
    private val _skippedFolders = MutableStateFlow<Set<String>>(emptySet())
    val skippedFolders: StateFlow<Set<String>> = _skippedFolders

    fun setFolderSkipped(folder: String, skipped: Boolean) {
        val now = if (skipped) _skippedFolders.value + folder else _skippedFolders.value - folder
        _skippedFolders.value = now
        edit(onDevice = true) { putString("skipped_folders", now.joinToString("\n")) }
    }

    private val _hiddenSongs = MutableStateFlow<Set<Long>>(emptySet())
    val hiddenSongs: StateFlow<Set<Long>> = _hiddenSongs

    fun hideSongs(ids: Collection<Long>) = setHiddenSongs(_hiddenSongs.value + ids)

    fun unhideSongs(ids: Collection<Long>) = setHiddenSongs(_hiddenSongs.value - ids.toSet())

    /** Keeps songs hidden when their file gets a new id. */
    fun remapHidden(moves: Map<Long, Long>) {
        val now = _hiddenSongs.value
        if (now.none { it in moves }) return
        setHiddenSongs(now.map { moves[it] ?: it }.toSet())
    }

    private fun setHiddenSongs(ids: Set<Long>) {
        _hiddenSongs.value = ids
        edit(onDevice = true) { putString("hidden_songs", ids.joinToString(",")) }
    }

    /** "system", "light" or "dark". */
    private val _theme = MutableStateFlow("system")
    val theme: StateFlow<String> = _theme

    fun setTheme(mode: String) {
        _theme.value = mode
        edit { putString("theme", mode) }
    }

    // Scrobbling and Now playing start off after sign-in.
    val lastfmEnabled = BoolPref("lastfm_enabled", false)
    val scrobbleOn = BoolPref("lastfm_scrobble_enabled", false)
    val nowPlayingOn = BoolPref("lastfm_now_playing", false)
    val lastfmPrimaryArtistOnly = BoolPref("lastfm_primary_artist_only", false)
    val scrobbleMinDuration = IntPref("scrobble_min_duration", 30)
    val scrobbleDelayPercent = FloatPref("scrobble_delay_percent", 0.5f)
    val scrobbleDelaySeconds = IntPref("scrobble_delay_seconds", 180)

    val skipSilenceOn = BoolPref("skip_silence", false)

    /** When the queue runs out, go on with the next album (see KeepPlaying). */
    val keepPlaying = BoolPref("keep_playing", false)

    val crossfadeSeconds = IntPref("crossfade_seconds", 0)

    /** A short volume fade on play, pause and skip, in milliseconds; 0 is off. */
    val fadeMs = IntPref("fade_ms", 0)

    /** In percent, 50 to 200; the pitch stays the same. */
    val playbackSpeed = IntPref("playback_speed", 100)

    /** Play again when headphones connect, if something is paused. */
    val resumeOnHeadphones = BoolPref("resume_on_headphones", false)

    val outputPcmMode = EnumPref("output_pcm_mode", OutputPcmMode.PCM_16, OutputPcmMode.entries)

    /** Prefer an attached USB audio output over the system's normal route. */
    val preferUsbDac = BoolPref("prefer_usb_dac", false)

    /** Unprocessed output to a DAC; see [BitPerfectMode]. */
    val bitPerfectMode = EnumPref("bit_perfect_mode", BitPerfectMode.OFF, BitPerfectMode.entries, onDevice = true)

    /**
     * Lets direct USB play at full scale to a DAC with no volume control Ghostly can set. Off unless
     * the listener accepts a second warning.
     */
    val usbAllowFixedVolume = BoolPref("usb_allow_fixed_volume", false, onDevice = true)

    /**
     * Converts a track the DAC can't take to the DAC's highest format. When off, such a track goes to
     * normal output instead.
     */
    val convertForLimitedDac = BoolPref("convert_for_limited_dac", false)

    val reduceAnimation = BoolPref("reduce_animation", false)
    val reduceBlur = BoolPref("reduce_blur", false)
    val noBlend = BoolPref("no_blend", false)
    val fullCover = BoolPref("full_cover", false)
    val fullAlbumCover = BoolPref("full_album_cover", false)

    /** Album and artist pages stand on their cover's colours. */
    val pageMesh = BoolPref("page_mesh", true)
    val liquidGlass = BoolPref("liquid_glass", false)
    val glassPerformance = BoolPref("glass_performance", false)

    val filterNonMusic = BoolPref("filter_non_music", true)

    val swipePlayNext = BoolPref("swipe_play_next", true)
    val stopOnClose = BoolPref("stop_on_close", false)
    val hideVolume = BoolPref("hide_volume", false)
    val hideStatusBar = BoolPref("hide_status_bar", false)
    val queueHistory = BoolPref("queue_history", true)
    val hideSongStatus = BoolPref("hide_song_status", false)

    /** The full player's visualizer behind its bottom buttons. */
    val visualizer = EnumPref("visualizer", VisualizerStyle.BARS, VisualizerStyle.entries)

    val visualizerBlur = IntPref("visualizer_blur", 0)
    val nerdStats = BoolPref("nerd_stats", false)
    val keepScreenOn = EnumPref("keep_screen_on", KeepScreenOn.OFF, KeepScreenOn.entries)

    val playerSkin = EnumPref("player_skin", PlayerSkin.COVER, PlayerSkin.entries)
    val vinylColor = EnumPref("vinyl_color", VinylColorMode.BLACK, VinylColorMode.entries)
    val vinylFinish = EnumPref("vinyl_finish", VinylFinish.PLAIN, VinylFinish.entries)

    /** The bars along the cover's curved edge. */
    val posterVisualizer = BoolPref("poster_visualizer", true)

    private val all = listOf(
        lastfmEnabled,
        scrobbleOn,
        nowPlayingOn,
        lastfmPrimaryArtistOnly,
        skipSilenceOn,
        keepPlaying,
        resumeOnHeadphones,
        reduceAnimation,
        reduceBlur,
        noBlend,
        fullCover,
        fullAlbumCover,
        pageMesh,
        posterVisualizer,
        liquidGlass,
        glassPerformance,
        filterNonMusic,
        swipePlayNext,
        stopOnClose,
        hideVolume,
        hideStatusBar,
        queueHistory,
        hideSongStatus,
        nerdStats,
        preferUsbDac,
        usbAllowFixedVolume,
        convertForLimitedDac,
    )
    private val choices =
        listOf(outputPcmMode, bitPerfectMode, visualizer, keepScreenOn, playerSkin, vinylColor, vinylFinish)
    private val choiceKeys get() = choices.map { it.key }.toSet()

    private val numbers =
        listOf(scrobbleMinDuration, scrobbleDelaySeconds, crossfadeSeconds, visualizerBlur, fadeMs, playbackSpeed)
    private val floats = listOf(scrobbleDelayPercent)

    val scrobble: StateFlow<Boolean> get() = scrobbleOn.state
    val nowPlaying: StateFlow<Boolean> get() = nowPlayingOn.state
    val skipSilence: StateFlow<Boolean> get() = skipSilenceOn.state

    /** Turning scrobbling off turns Now playing off with it. */
    fun setScrobble(enabled: Boolean) {
        scrobbleOn.set(enabled)
        if (!enabled) nowPlayingOn.set(false)
    }

    /** Now playing needs scrobbling on. */
    fun setNowPlaying(enabled: Boolean) {
        if (enabled && !scrobbleOn.value) return
        nowPlayingOn.set(enabled)
    }

    /** True when this build has a Last.fm API key and secret. */
    val lastfmAvailable: Boolean
        get() = BuildConfig.LASTFM_API_KEY.isNotBlank() && BuildConfig.LASTFM_SECRET.isNotBlank()

    @Synchronized
    fun init(context: Context) {
        if (::preferences.isInitialized) return
        preferences = context.applicationContext.getSharedPreferences("ghostly", Context.MODE_PRIVATE)
        // The Last.fm sign-in lives in its own file, which res/xml/backup_rules.xml leaves out of cloud
        // backup. Older installs had it in the main file.
        account = context.applicationContext.getSharedPreferences(ACCOUNT_FILE, Context.MODE_PRIVATE)
        if (preferences.contains("lastfm_session")) {
            account.edit()
                .putString("lastfm_user", preferences.getString("lastfm_user", ""))
                .putString("lastfm_session", preferences.getString("lastfm_session", ""))
                .apply()
            preferences.edit().remove("lastfm_user").remove("lastfm_session").apply()
        }
        device = context.applicationContext.getSharedPreferences(DEVICE_FILE, Context.MODE_PRIVATE)
        moveDeviceSettings(context)
        reload()
        if (lastfmAvailable) LastFM.initialize(BuildConfig.LASTFM_API_KEY, BuildConfig.LASTFM_SECRET)
    }

    /**
     * Older installs kept the phone-only settings in the main file, which a cloud backup carries to a
     * new phone. Full-scale DAC output is reset rather than moved, since it may have come from another
     * phone. A lyrics folder is kept only if this phone still holds the permission to read it.
     */
    private fun moveDeviceSettings(context: Context) {
        val old = DEVICE_KEYS.filter { preferences.contains(it) }
        if (old.isEmpty()) return
        val granted = context.contentResolver.persistedUriPermissions.map { it.uri.toString() }.toSet()
        val moved = device.edit()
        runCatching { preferences.getString("hidden_songs", null) }.getOrNull()?.let {
            moved.putString("hidden_songs", it)
        }
        runCatching { preferences.getString("lyrics_folder", null) }.getOrNull()
            ?.takeIf { it in granted }?.let { moved.putString("lyrics_folder", it) }
        moved.apply()
        preferences.edit().apply { old.forEach { remove(it) } }.apply()
    }

    private fun reload() {
        _lastfmUser.value = account.getString("lastfm_user", "").orEmpty()
        _theme.value = runCatching { preferences.getString("theme", "system") }.getOrNull() ?: "system"
        // As with the enum settings, a stray import must not crash every launch.
        _lyricsFolder.value = runCatching { device.getString("lyrics_folder", "") }.getOrNull() ?: ""
        _skippedFolders.value = (runCatching { device.getString("skipped_folders", "") }.getOrNull() ?: "")
            .split('\n').filter { it.isNotEmpty() }.toSet()
        _hiddenSongs.value = (runCatching { device.getString("hidden_songs", "") }.getOrNull() ?: "")
            .split(',').mapNotNull { it.toLongOrNull() }.toSet()
        _localSort.value = runCatching { preferences.getString("local_music_sort", null) }.getOrNull()
            ?.let { saved -> LocalMusicSort.entries.firstOrNull { it.name == saved } } ?: LocalMusicSort.TITLE_ASC
        all.forEach { it.load(if (it.onDevice) device else preferences) }
        numbers.forEach { it.load(preferences) }
        floats.forEach { it.load(preferences) }
        choices.forEach { it.load(if (it.onDevice) device else preferences) }
        if (!scrobbleOn.value && nowPlayingOn.value) nowPlayingOn.set(false)
        LastFM.sessionKey = account.getString("lastfm_session", null)?.takeIf { it.isNotBlank() }
    }

    internal fun edit(onDevice: Boolean = false, block: SharedPreferences.Editor.() -> Unit) =
        (if (onDevice) device else preferences).edit().apply(block).apply()

    fun linkLastfm(user: String, sessionKey: String) {
        LastFM.sessionKey = sessionKey
        _lastfmUser.value = user
        account.edit().putString("lastfm_user", user).putString("lastfm_session", sessionKey).apply()
        lastfmEnabled.set(true)
    }

    fun unlinkLastfm() {
        ScrobbleQueue.clear()
        LastFM.sessionKey = null
        _lastfmUser.value = ""
        account.edit().remove("lastfm_user").remove("lastfm_session").apply()
        lastfmEnabled.set(false)
        scrobbleOn.set(false)
        nowPlayingOn.set(false)
    }

    /**
     * Never carried by a backup: full-scale DAC output must only be turned on behind its warning, and
     * the rest only mean something on this phone.
     */
    private val DEVICE_KEYS = setOf("bit_perfect_mode", "usb_allow_fixed_volume", "lyrics_folder", "hidden_songs")
    private val NOT_BACKED_UP = DEVICE_KEYS

    /** Settings for "Export data". The Last.fm session is left out on purpose. */
    fun exportJson(): JSONObject {
        val json = JSONObject()
        preferences.all.forEach { (k, v) ->
            val isSetting = v is Boolean || v is Int || v is Float ||
                k == "theme" || k == "local_music_sort" || k in choiceKeys
            val isLastfmAccount = k.startsWith("lastfm_user") || k.startsWith("lastfm_session")
            if (isSetting && !isLastfmAccount && k !in NOT_BACKED_UP) {
                json.put(k, v)
            }
        }
        return json
    }

    fun importJson(json: JSONObject) {
        edit {
            json.keys().forEach { k ->
                when {
                    k.startsWith("lastfm_user") || k.startsWith("lastfm_session") || k in NOT_BACKED_UP -> Unit
                    k == "theme" -> putString(k, json.optString(k, "system"))
                    k == "local_music_sort" || k in choiceKeys -> putString(k, json.optString(k))
                    k == "scrobble_delay_percent" -> putFloat(k, json.optDouble(k, 0.5).toFloat())
                    json.opt(k) is Int -> putInt(k, json.optInt(k))
                    else -> putBoolean(k, json.optBoolean(k))
                }
            }
        }
        reload()
    }
}

enum class VisualizerStyle(val label: String) { OFF("Off"), BARS("Bars"), WAVE("Wave"), GLOW("Glow") }

enum class PlayerSkin(val label: String) { COVER("Cover"), VINYL("Vinyl"), POSTER("Poster") }

enum class KeepScreenOn(val label: String) { OFF("Off"), PLAYER("Player"), ALWAYS("Always") }
