// Parts adapted from BitChord (https://github.com/kushagrasinghx/BitChord), GPLv3.
package com.ghostmikz.ghostly

import android.Manifest
import android.app.Activity
import android.app.SearchManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.LocalOverscrollFactory
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ghostmikz.ghostly.data.History
import com.ghostmikz.ghostly.data.KeepScreenOn
import com.ghostmikz.ghostly.data.PlayerSkin
import com.ghostmikz.ghostly.data.Playlists
import com.ghostmikz.ghostly.data.Prefs
import com.ghostmikz.ghostly.data.Song
import com.ghostmikz.ghostly.data.SongKeys
import com.ghostmikz.ghostly.data.stats.ListeningStats
import com.ghostmikz.ghostly.lastfm.ScrobbleQueue
import com.ghostmikz.ghostly.ui.AlbumPage
import com.ghostmikz.ghostly.ui.ArtCache
import com.ghostmikz.ghostly.ui.ArtistPage
import com.ghostmikz.ghostly.ui.BottomFadeScrim
import com.ghostmikz.ghostly.ui.CollectionScreen
import com.ghostmikz.ghostly.ui.DacVolumeHud
import com.ghostmikz.ghostly.ui.FloatingTabBar
import com.ghostmikz.ghostly.ui.FolderPage
import com.ghostmikz.ghostly.ui.GhostlyColors
import com.ghostmikz.ghostly.ui.GhostlyTheme
import com.ghostmikz.ghostly.ui.GlassTabBar
import com.ghostmikz.ghostly.ui.HomeScreen
import com.ghostmikz.ghostly.ui.LibraryActions
import com.ghostmikz.ghostly.ui.LibraryScreen
import com.ghostmikz.ghostly.ui.LocalAppBackdrop
import com.ghostmikz.ghostly.ui.LocalIsPlaying
import com.ghostmikz.ghostly.ui.LocalLiquidGlassEnabled
import com.ghostmikz.ghostly.ui.LocalPageCovered
import com.ghostmikz.ghostly.ui.LocalPalette
import com.ghostmikz.ghostly.ui.LocatePlayingButton
import com.ghostmikz.ghostly.ui.MiniPlayer
import com.ghostmikz.ghostly.ui.NowPlayingScreen
import com.ghostmikz.ghostly.ui.PageActions
import com.ghostmikz.ghostly.ui.PlayerViewModel
import com.ghostmikz.ghostly.ui.PlaylistPage
import com.ghostmikz.ghostly.ui.PlaylistPickerSheet
import com.ghostmikz.ghostly.ui.QueueNoticeHost
import com.ghostmikz.ghostly.ui.SearchScreen
import com.ghostmikz.ghostly.ui.SettingsScreen
import com.ghostmikz.ghostly.ui.SymbolCover
import com.ghostmikz.ghostly.ui.TabBubble
import com.ghostmikz.ghostly.ui.TabItem
import com.ghostmikz.ghostly.ui.TagEditorHost
import com.ghostmikz.ghostly.ui.VolumeHud
import com.ghostmikz.ghostly.ui.backdrop.backdrops.layerBackdrop
import com.ghostmikz.ghostly.ui.backdrop.backdrops.rememberLayerBackdrop
import com.ghostmikz.ghostly.ui.bounceClick
import com.ghostmikz.ghostly.ui.frosted
import com.ghostmikz.ghostly.ui.ghostSpring
import com.ghostmikz.ghostly.ui.glassContentColor
import com.ghostmikz.ghostly.ui.handleDacVolumeKey
import com.ghostmikz.ghostly.ui.icons.BitChordIcons
import com.ghostmikz.ghostly.ui.isGlassSupported
import com.ghostmikz.ghostly.ui.liquidGlass
import com.ghostmikz.ghostly.ui.motionOn
import com.ghostmikz.ghostly.ui.rememberIosOverscrollFactory
import com.ghostmikz.ghostly.ui.replay.LibraryReplayEntry
import com.ghostmikz.ghostly.ui.replay.ReplayScreen
import com.ghostmikz.ghostly.ui.replay.ReplayShareSheet
import com.ghostmikz.ghostly.ui.replay.ReplayStories
import com.ghostmikz.ghostly.ui.replay.ReplayStoryPage
import com.ghostmikz.ghostly.ui.replay.cards
import com.ghostmikz.ghostly.ui.replay.rememberReplayState
import com.ghostmikz.ghostly.ui.replay.replayHolder
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/**
 * The page stack as plain strings ("album:12", "artist:Name"), so it survives the system recreating
 * the activity.
 */
private val StackSaver = listSaver<SnapshotStateList<Screen>, String>(
    save = { stack -> stack.map { it.encode() } },
    restore = { saved -> mutableStateListOf<Screen>().apply { addAll(saved.mapNotNull(::decodeScreen)) } },
)

private fun Screen.encode(): String = when (this) {
    Screen.Settings -> "settings"
    Screen.Recent -> "recent"
    is Screen.AlbumScreen -> "album:$id"
    is Screen.ArtistScreen -> "artist:$name"
    is Screen.FolderScreen -> "folder:$path"
    is Screen.PlaylistScreen -> "playlist:$id"
    is Screen.Replay -> "replay:${landing.name}"
}

private fun decodeScreen(saved: String): Screen? {
    val kind = saved.substringBefore(':')
    val arg = saved.substringAfter(':', "")
    return when (kind) {
        "settings" -> Screen.Settings
        "recent" -> Screen.Recent
        "album" -> arg.toLongOrNull()?.let { Screen.AlbumScreen(it) }
        "artist" -> Screen.ArtistScreen(arg)
        "folder" -> Screen.FolderScreen(arg)
        "playlist" -> Screen.PlaylistScreen(arg)
        "replay" -> runCatching { Screen.Replay(ReplayStoryPage.valueOf(arg)) }.getOrNull()
        else -> null
    }
}

private sealed interface Screen {
    data object Settings : Screen

    data object Recent : Screen

    data class AlbumScreen(val id: Long) : Screen

    data class ArtistScreen(val name: String) : Screen

    data class FolderScreen(val path: String) : Screen

    data class PlaylistScreen(val id: String) : Screen

    data class Replay(val landing: ReplayStoryPage) : Screen
}

private val audioPermission =
    if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE

/** How far a tab scrolls before the top fade is fully in. */
private val TOP_FADE_RAMP = 120.dp

class MainActivity : ComponentActivity() {
    private val vm: PlayerViewModel by viewModels()

    // Volume keys move the DAC's own volume while direct USB output owns it.
    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean =
        handleDacVolumeKey(event) || super.onKeyDown(keyCode, event)

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean =
        handleDacVolumeKey(event) || super.onKeyUp(keyCode, event)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        Prefs.init(this)
        History.init(this)
        Playlists.init(this)
        SongKeys.init(this)
        ListeningStats.init(this)
        ScrobbleQueue.init(this)
        ArtCache.sizeFor(this)
        if (savedInstanceState == null) {
            takeOpenPlayer(intent)
            takeVoiceSearch(intent)
        }
        setContent { GhostlyTheme { App(vm) } }
    }

    override fun onStart() {
        super.onStart()
        vm.setVisible(true)
    }

    override fun onStop() {
        vm.setVisible(false)
        super.onStop()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        takeOpenPlayer(intent)
        takeVoiceSearch(intent)
    }

    /** The Assistant or Android Auto asking to play something (MEDIA_PLAY_FROM_SEARCH). */
    private fun takeVoiceSearch(intent: Intent?) {
        if (intent?.action != MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH) return
        if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
        vm.playFromSearch(intent.getStringExtra(SearchManager.QUERY))
        intent.action = null
    }

    /** A tap on a home-screen widget asks for the full player. */
    private fun takeOpenPlayer(intent: Intent?) {
        if (intent?.getBooleanExtra(EXTRA_OPEN_PLAYER, false) != true) return
        // Reopened from Recents, Android replays the original widget intent; that is not a new tap.
        if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
        intent.removeExtra(EXTRA_OPEN_PLAYER)
        openPlayerPending.value = true
    }

    companion object {
        const val EXTRA_OPEN_PLAYER = "com.ghostmikz.ghostly.OPEN_PLAYER"
        internal val openPlayerPending = MutableStateFlow(false)
    }
}

@Composable
private fun App(vm: PlayerViewModel) {
    val context = LocalContext.current

    fun granted() = ContextCompat.checkSelfPermission(context, audioPermission) == PackageManager.PERMISSION_GRANTED
    var hasPermission by remember { mutableStateOf(granted()) }
    val activity = context as? Activity
    var askedOnce by rememberSaveable { mutableStateOf(false) }
    val launcher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            hasPermission = granted()
        }
    // The permission may have been granted in system Settings while away.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) hasPermission = granted()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun ask() {
        // Denied for good: the dialog no longer appears, so the button opens Ghostly's page in system
        // Settings.
        val blocked = askedOnce && activity != null &&
            !ActivityCompat.shouldShowRequestPermissionRationale(activity, audioPermission)
        askedOnce = true
        if (blocked) {
            runCatching {
                context.startActivity(
                    Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                        .setData(Uri.fromParts("package", context.packageName, null)),
                )
            }
            return
        }
        val perms = buildList {
            add(audioPermission)
            if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
        }
        launcher.launch(perms.toTypedArray())
    }
    LaunchedEffect(Unit) { if (!hasPermission) ask() }
    LaunchedEffect(hasPermission) { if (hasPermission) vm.loadLibrary() }

    Box(Modifier.fillMaxSize().background(GhostlyColors.Background)) {
        if (hasPermission) Main(vm) else PermissionScreen(::ask)
    }
}

@Composable
private fun PermissionScreen(onAllow: () -> Unit) {
    Column(Modifier.fillMaxSize().systemBarsPadding().padding(28.dp), verticalArrangement = Arrangement.Bottom) {
        Text(
            "Your music,\nright here.",
            color = GhostlyColors.Text,
            fontSize = 40.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = (-1).sp,
            lineHeight = 44.sp,
        )
        Spacer(Modifier.height(12.dp))
        Text(
            "Ghostly plays the audio files on this phone. Allow access to your music to get started.",
            color = GhostlyColors.TextSecondary,
            fontSize = 17.sp,
        )
        Spacer(Modifier.height(32.dp))
        Box(
            Modifier.fillMaxWidth().height(54.dp).clip(CircleShape).background(GhostlyColors.Text).clickable(
                onClick = onAllow,
            ),
            contentAlignment = Alignment.Center,
        ) { Text("Allow access", color = GhostlyColors.Background, fontSize = 18.sp, fontWeight = FontWeight.SemiBold) }
        Spacer(Modifier.height(16.dp))
    }
}

/** A tab, or a page pushed on top of it. */
private data class Page(val tab: Int, val depth: Int, val screen: Screen?)

private val TABS = listOf(
    TabItem("Home", BitChordIcons.Home),
    TabItem("Library", BitChordIcons.TabLibrary),
    TabItem("Search", BitChordIcons.TabSearch),
)

@OptIn(ExperimentalSharedTransitionApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun Main(vm: PlayerViewModel) {
    val library by vm.library.collectAsStateWithLifecycle()
    val libraryLoading by vm.loading.collectAsStateWithLifecycle()
    val state by vm.state.collectAsStateWithLifecycle()
    val stats by History.stats.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val stack = rememberSaveable(saver = StackSaver) { mutableStateListOf<Screen>() }
    val pageStates = rememberSaveableStateHolder()
    val motion = motionOn()
    val scope = rememberCoroutineScope()

    val back: () -> Unit = { if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex) }
    // Two pages with the same saved-state key on screen during the fade would crash.
    val push: (Screen) -> Unit = { if (stack.lastOrNull() != it) stack += it }
    var pickerForIds by rememberSaveable { mutableStateOf(LongArray(0)) }
    var pickerOpen by rememberSaveable { mutableStateOf(false) }
    val actions = remember(vm) {
        LibraryActions(
            play = { songs, i, shuffle, from -> vm.play(songs, i, shuffle, from) },
            playNext = { vm.playNext(listOf(it)) },
            playNextAll = { vm.playNext(it) },
            hide = { songs ->
                Prefs.hideSongs(songs.map { it.id })
                vm.loadLibrary()
            },
            openAlbum = { push(Screen.AlbumScreen(it)) },
            openArtist = { push(Screen.ArtistScreen(it)) },
            openFolder = { push(Screen.FolderScreen(it)) },
            openFavorites = { push(Screen.PlaylistScreen(Playlists.LIKED_ID)) },
            openRecent = { push(Screen.Recent) },
            openSettings = { push(Screen.Settings) },
            back = back,
            openPlaylist = { push(Screen.PlaylistScreen(it)) },
            addToPlaylist = {
                pickerForIds = it.map { song -> song.id }.toLongArray()
                pickerOpen = true
            },
        )
    }

    // 0 is fully open, 1 is closed. Follows the finger while dragged.
    var playerOpen by rememberSaveable { mutableStateOf(false) }
    val sheet = remember { Animatable(if (playerOpen) 0f else 1f) }
    // Where the player's cover flies to and from.
    var miniArtCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    // The Vinyl and Poster looks have no cover to fly, so the mini cover must stay put for them.
    var playerCoverFlies by remember { mutableStateOf(Prefs.playerSkin.value == PlayerSkin.COVER) }

    fun settle(open: Boolean, velocity: Float = 0f) {
        playerOpen = open
        scope.launch {
            sheet.animateTo(if (open) 0f else 1f, ghostSpring(motion, 1f, 195f), initialVelocity = velocity)
        }
    }

    // One set of numbers for the Library cards, the Replay page and the stories.
    var replayStory by rememberSaveable { mutableStateOf<ReplayStoryPage?>(null) }
    var replayShare by rememberSaveable { mutableStateOf<ReplayStoryPage?>(null) }
    var showReplayShare by rememberSaveable { mutableStateOf(false) }
    val replayOpen = stack.lastOrNull() is Screen.Replay || replayStory != null || showReplayShare ||
        (tab == 1 && stack.isEmpty())
    val (replay, setReplayPeriod) = rememberReplayState(replayOpen, library)
    val replayCards = remember(replay.summary) { replay.summary?.takeUnless { it.isEmpty }?.cards().orEmpty() }
    val lastfmUser by Prefs.lastfmUser.collectAsStateWithLifecycle()
    val replayHolderName = replayHolder(lastfmUser)

    // Open the player once there is a song to show.
    val openPending by MainActivity.openPlayerPending.collectAsStateWithLifecycle()
    LaunchedEffect(openPending, state.current != null) {
        if (openPending && state.current != null) {
            MainActivity.openPlayerPending.value = false
            if (!playerOpen) settle(true)
        }
    }

    BackHandler(enabled = replayStory != null && !showReplayShare) { replayStory = null }
    BackHandler(enabled = playerOpen) { settle(false) }
    // The handler composed last wins, so these stand down while a story is up.
    BackHandler(enabled = !playerOpen && replayStory == null && stack.isNotEmpty()) { back() }
    BackHandler(enabled = !playerOpen && replayStory == null && stack.isEmpty() && tab != 0) { tab = 0 }
    LaunchedEffect(state.current == null) { if (state.current == null && playerOpen) settle(false) }

    val keepScreenOn by Prefs.keepScreenOn.state.collectAsStateWithLifecycle()
    val rootView = LocalView.current
    val screenStaysOn = when (keepScreenOn) {
        KeepScreenOn.OFF -> false
        KeepScreenOn.PLAYER -> playerOpen
        KeepScreenOn.ALWAYS -> true
    }
    DisposableEffect(rootView, screenStaysOn) {
        rootView.keepScreenOn = screenStaysOn
        onDispose { rootView.keepScreenOn = false }
    }

    // Read through derivedStateOf, so the screen recomposes at the threshold and not on every frame of
    // the drag.
    val sheetMostlyClosed by remember { derivedStateOf { sheet.value > 0.5f } }
    val sheetShowing by remember { derivedStateOf { sheet.value < 1f } }
    val lightBars = !LocalPalette.current.isDark && sheetMostlyClosed
    val view = LocalView.current
    SideEffect {
        val window = (view.context as? Activity)?.window ?: return@SideEffect
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = lightBars
            isAppearanceLightNavigationBars = lightBars
        }
    }

    // The tab bar shrinks to a bubble while scrolling down.
    var collapsed by remember { mutableStateOf(false) }
    // How far each page has been scrolled, for the top fade. Kept per page, so coming back to a
    // scrolled list keeps its fade.
    val pageScrolls = remember { mutableStateMapOf<String, Float>() }
    var pageKey by remember { mutableStateOf("") }
    val scrollWatch = remember {
        object : NestedScrollConnection {
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                pageScrolls[pageKey] = ((pageScrolls[pageKey] ?: 0f) - consumed.y).coerceAtLeast(0f)
                return Offset.Zero
            }

            var run = 0f

            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                val dy = available.y
                if (dy * run < 0) run = 0f
                run += dy
                if (run < -60f) collapsed = true
                if (run > 40f) collapsed = false
                return Offset.Zero
            }
        }
    }
    val page = Page(tab, stack.size, stack.lastOrNull())
    LaunchedEffect(page) { collapsed = false }
    val currentPageKey = "${page.tab}/${page.screen}"
    SideEffect { pageKey = currentPageKey }
    // Only the glass bar folds while scrolling; the default bar stays put.
    val liquid = Prefs.liquidGlass.state.collectAsState().value && isGlassSupported()
    val reduceBlur = Prefs.reduceBlur.state.collectAsState().value
    val showCollapsed = liquid && collapsed && state.current != null

    /** How tall the floating bars stand, queue notice included, for the locate button. */
    var barsHeightPx by remember { mutableIntStateOf(0) }
    // The page is recorded into a layer that the glass bars sample. Nothing samples it under "Reduce
    // dynamic blur".
    val record = isGlassSupported() && !reduceBlur
    val pageColor = GhostlyColors.Background
    val appBackdrop = rememberLayerBackdrop(
        onDraw = remember(pageColor) {
            {
                drawRect(pageColor)
                drawContent()
            }
        },
    )

    val navBar = with(LocalDensity.current) { WindowInsets.navigationBars.getBottom(this).toDp() }
    // Keeps the floating bars from covering the last row.
    val bottomPad = navBar + 8.dp + 64.dp + (if (state.current != null) 64.dp + 10.dp else 0.dp) + 24.dp
    val currentId = state.current?.id

    val iosOverscroll = rememberIosOverscrollFactory()
    CompositionLocalProvider(
        LocalOverscrollFactory provides iosOverscroll,
        LocalIsPlaying provides state.isPlaying,
        LocalAppBackdrop provides if (record) appBackdrop else null,
        LocalLiquidGlassEnabled provides liquid,
        LocalPageCovered provides (playerOpen || replayStory != null),
    ) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val screenH = with(LocalDensity.current) { maxHeight.toPx() }
            val drag = Modifier.draggable(
                rememberDraggableState { delta ->
                    scope.launch { sheet.snapTo((sheet.value + delta / screenH).coerceIn(0f, 1f)) }
                },
                Orientation.Vertical,
                onDragStopped = { v ->
                    val speed = v / screenH
                    // A quick flick decides by direction; otherwise moving a fifth of the way is enough.
                    val open = when {
                        abs(speed) > 1.2f -> speed < 0
                        playerOpen -> sheet.value < 0.2f
                        else -> sheet.value < 0.8f
                    }
                    settle(open, velocity = speed)
                },
            )

            AnimatedContent(
                targetState = page,
                modifier = Modifier.fillMaxSize()
                    .then(if (record) Modifier.layerBackdrop(appBackdrop) else Modifier)
                    // Not padded below the status bar: pages run up behind it and make their own room (TopBarSpace).
                    .nestedScroll(scrollWatch),
                transitionSpec = {
                    val tabSwap = targetState.depth == 0 && initialState.depth == 0
                    if (!motion || tabSwap) {
                        EnterTransition.None togetherWith ExitTransition.None
                    } else {
                        fadeIn(tween(180)) togetherWith fadeOut(tween(180))
                    }
                },
                label = "pages",
            ) { page ->
                // Each page keeps its saved state while it is off screen.
                pageStates.SaveableStateProvider("${page.tab}/${page.screen}") {
                    when (val top = page.screen) {
                        null -> when (page.tab) {
                            0 -> HomeScreen(library, actions, bottomPad, libraryLoading)

                            1 -> LibraryScreen(library, currentId, actions, bottomPad) {
                                LibraryReplayEntry(
                                    cards = replayCards,
                                    loading = replay.loading,
                                    holder = replayHolderName,
                                    memberSince = replay.memberSince,
                                    onOpenReplay = { push(Screen.Replay(it)) },
                                )
                            }

                            else -> SearchScreen(library, currentId, actions, bottomPad)
                        }

                        Screen.Settings -> SettingsScreen(
                            library.songs.size,
                            vm::loadLibrary,
                            bottomPad,
                            back,
                            covered = playerOpen || replayStory != null,
                            scanning = libraryLoading,
                            songs = library.songs,
                            onPlay = { vm.play(listOf(it), from = "Duplicates") },
                        )

                        Screen.Recent -> {
                            val songs = remember(stats, library) {
                                val byId = library.songs.associateBy { it.id }
                                stats.entries.sortedByDescending { it.value.lastPlayed }.mapNotNull { byId[it.key] }
                            }
                            CollectionScreen(
                                "Recently Played",
                                "Your listening history",
                                { modifier, corner -> SymbolCover(BitChordIcons.Clock, modifier, corner) },
                                songs,
                                currentId,
                                actions,
                                bottomPad,
                                emptyText = "Songs you play show up here.",
                            )
                        }

                        is Screen.AlbumScreen -> library.album(top.id)
                            ?.let { AlbumPage(it, currentId, actions, bottomPad) } ?: LaunchedEffect(top) { back() }

                        is Screen.ArtistScreen -> library.artist(top.name)
                            ?.let { ArtistPage(it, currentId, actions, bottomPad) } ?: LaunchedEffect(top) { back() }

                        is Screen.PlaylistScreen -> {
                            val all by Playlists.playlists.collectAsState()
                            all.firstOrNull { it.id == top.id }?.let {
                                PlaylistPage(it, library, currentId, actions, bottomPad)
                            }
                                ?: LaunchedEffect(top) { back() }
                        }

                        is Screen.Replay -> ReplayScreen(
                            state = replay,
                            holder = replayHolderName,
                            onPeriodChange = setReplayPeriod,
                            onOpenStory = { replayStory = it },
                            onPlaySong = { i ->
                                val byId = library.songs.associateBy { it.id }
                                val chart = replay.summary?.songs.orEmpty().mapNotNull { byId[it.song.id] }
                                val start = replay.summary?.songs?.getOrNull(i)?.song?.id
                                actions.play(
                                    chart,
                                    chart.indexOfFirst { it.id == start }.coerceAtLeast(0),
                                    false,
                                    "Replay",
                                )
                            },
                            onOpenArtist = { name ->
                                if (library.artist(name) !=
                                    null
                                ) {
                                    push(Screen.ArtistScreen(name))
                                }
                            },
                            onOpenAlbum = { id ->
                                id?.toLongOrNull()?.takeIf { library.album(it) != null }?.let {
                                    push(Screen.AlbumScreen(it))
                                }
                            },
                            onShare = {
                                replayShare = null
                                showReplayShare = true
                            },
                            // The heading makes its own room for the status bar (TopBarSpace).
                            contentPadding = PaddingValues(top = 68.dp, bottom = bottomPad),
                            landingPage = top.landing,
                        )

                        is Screen.FolderScreen -> {
                            val songs = remember(library, top.path) { library.songs.filter { it.folder == top.path } }
                            FolderPage(top.path, songs, currentId, actions, bottomPad)
                        }
                    }
                }
            }

            // The page's own colour behind the status bar and the round buttons. A pushed page always has it;
            // on a tab it comes in with the scroll, or it would wash out the big heading.
            val statusTop = with(LocalDensity.current) { WindowInsets.statusBars.getTop(this).toDp() }
            val fadeRampPx = with(LocalDensity.current) { TOP_FADE_RAMP.toPx() }
            val topFadeAlpha by remember(stack.isEmpty()) {
                derivedStateOf {
                    if (stack.isNotEmpty()) 1f else ((pageScrolls[pageKey] ?: 0f) / fadeRampPx).coerceIn(0f, 1f)
                }
            }
            BottomFadeScrim(
                Modifier.align(Alignment.TopCenter).rotate(180f).graphicsLayer { alpha = topFadeAlpha },
                withMiniPlayer = false,
                inset = statusTop,
            )

            val backDispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
            Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 14.dp, vertical = 8.dp)) {
                if (stack.isNotEmpty()) TopCircle(Icons.Rounded.ChevronLeft, "Back") { backDispatcher?.onBackPressed() }
                Spacer(Modifier.weight(1f))
                if (stack.lastOrNull() != Screen.Settings) {
                    PageActions.current.forEach { action ->
                        TopCircle(action.icon, action.description, action.onClick)
                        Spacer(Modifier.width(10.dp))
                    }
                }
                if (stack.lastOrNull() !=
                    Screen.Settings
                ) {
                    TopCircle(Icons.Rounded.Settings, "Settings") { push(Screen.Settings) }
                }
            }

            BottomFadeScrim(
                Modifier.align(Alignment.BottomCenter),
                withMiniPlayer = state.current != null,
                inset = navBar,
            )

            // Drawn over the page, so it can be glass (see LocateTargetFor). Rides above the queue notice when
            // there is one, and fades out as the player opens.
            val locateShown by remember { derivedStateOf { sheet.value > 0f } }
            if (locateShown) {
                val barsTop = navBar + (if (liquid) 8.dp else 6.dp) + with(LocalDensity.current) { barsHeightPx.toDp() }
                LocatePlayingButton(
                    Modifier.align(Alignment.BottomEnd)
                        .padding(end = 20.dp, bottom = maxOf(bottomPad - 24.dp + 12.dp, barsTop + 12.dp))
                        .graphicsLayer { alpha = sheet.value },
                )
            }

            // Not over the full player, whose own bar already shows the volume.
            LaunchedEffect(Unit) { snapshotFlow { sheet.value < 1f }.collect { VolumeHud.suppressed = it } }
            DacVolumeHud()
            TagEditorHost()

            // The full tab bar with the mini player above it, or while scrolling down a small tab bubble beside
            // it. The two layouts morph into each other.
            if (!liquid) {
                // The mini player stacked over the frosted tab bar.
                Column(
                    Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 6.dp)
                        .graphicsLayer { alpha = sheet.value }.onSizeChanged { barsHeightPx = it.height },
                ) {
                    QueueNoticeHost()
                    MiniPlayer(
                        state,
                        vm,
                        onOpen = { settle(true) },
                        modifier = Modifier.padding(horizontal = 19.dp),
                        sidePadding = 0.dp,
                        dragModifier = drag,
                        onArtPlaced = { miniArtCoords = it },
                        hideArt = { sheet.value < 1f && playerCoverFlies },
                    )
                    if (state.current != null) Spacer(Modifier.height(8.dp))
                    FloatingTabBar(
                        TABS,
                        selected = tab,
                        onSelect = { i ->
                            stack.clear()
                            tab = i
                        },
                        modifier = Modifier.padding(horizontal = 19.dp),
                    )
                }
            } else {
                Column(
                    Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 8.dp)
                        .graphicsLayer { alpha = sheet.value }.onSizeChanged { barsHeightPx = it.height },
                ) {
                    // On the mini player, so it folds down with the bars.
                    QueueNoticeHost()
                    SharedTransitionLayout(Modifier.fillMaxWidth()) {
                        AnimatedContent(
                            targetState = showCollapsed,
                            transitionSpec = {
                                if (motion) {
                                    (fadeIn(tween(220)) togetherWith fadeOut(tween(160))).using(
                                        SizeTransform(clip = false),
                                    )
                                } else {
                                    EnterTransition.None togetherWith ExitTransition.None
                                }
                            },
                            label = "bars",
                        ) { small ->
                            val mini = Modifier.sharedBounds(rememberSharedContentState("mini"), this@AnimatedContent)
                            val bar = Modifier.sharedBounds(rememberSharedContentState("bar"), this@AnimatedContent)
                            if (!small) {
                                Column(Modifier.fillMaxWidth()) {
                                    MiniPlayer(
                                        state,
                                        vm,
                                        onOpen = { settle(true) },
                                        modifier = Modifier.padding(horizontal = 18.dp).then(mini),
                                        sidePadding = 0.dp,
                                        dragModifier = drag,
                                        onArtPlaced = { miniArtCoords = it },
                                        hideArt = { sheet.value < 1f && playerCoverFlies },
                                    )
                                    if (state.current != null) Spacer(Modifier.height(10.dp))
                                    GlassTabBar(
                                        TABS,
                                        selected = tab,
                                        onSelect = { i ->
                                            stack.clear()
                                            tab = i
                                        },
                                        modifier = Modifier.padding(horizontal = 18.dp).then(bar),
                                    )
                                }
                            } else {
                                Row(
                                    Modifier.fillMaxWidth().padding(horizontal = 18.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    TabBubble(TABS[tab], onClick = { collapsed = false }, modifier = bar)
                                    Spacer(Modifier.width(10.dp))
                                    MiniPlayer(
                                        state,
                                        vm,
                                        onOpen = { settle(true) },
                                        modifier = Modifier.weight(1f).then(mini),
                                        sidePadding = 0.dp,
                                        dragModifier = drag,
                                        onArtPlaced = { miniArtCoords = it },
                                        hideArt = { sheet.value < 1f && playerCoverFlies },
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (pickerOpen) {
                val pickerSongs = remember(pickerForIds, library.songs) {
                    val byId = library.songs.associateBy { it.id }
                    pickerForIds.toList().mapNotNull { byId[it] }
                }
                PlaylistPickerSheet(songs = pickerSongs, library = library) { pickerOpen = false }
            }

            if (sheetShowing) {
                // Drawn, not composed, from the sheet's position.
                Box(Modifier.fillMaxSize().drawBehind { drawRect(Color.Black.copy(alpha = (1f - sheet.value) * 0.5f)) })
                Box(Modifier.fillMaxSize().offset { IntOffset(0, (sheet.value * screenH).roundToInt()) }) {
                    GhostlyTheme(dark = true) {
                        NowPlayingScreen(
                            state, vm, actions, onClose = { settle(false) }, dragModifier = drag,
                            openFraction = { 1f - sheet.value },
                            miniArt = { if (motion) miniArtCoords?.takeIf { it.isAttached }?.boundsInRoot() else null },
                            sheetOffsetPx = { sheet.value * screenH },
                            travelPx = { screenH },
                            onCoverShown = { playerCoverFlies = it },
                        )
                    }
                }
            }

            // Over everything, outside the page area.
            replayStory?.let { start ->
                replay.summary?.takeUnless { it.isEmpty }?.let { summary ->
                    ReplayStories(
                        summary = summary,
                        start = start,
                        onClose = { replayStory = null },
                        onShare = { card ->
                            replayShare = card
                            showReplayShare = true
                        },
                        paused = showReplayShare,
                    )
                }
            }

            if (showReplayShare) {
                replay.summary?.takeUnless { it.isEmpty }?.let { summary ->
                    ModalBottomSheet(
                        onDismissRequest = { showReplayShare = false },
                        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
                        containerColor = MaterialTheme.colorScheme.background,
                    ) {
                        ReplayShareSheet(
                            summary = summary,
                            holder = replayHolderName,
                            memberSince = replay.memberSince,
                            page = replayShare,
                            onDismiss = { showReplayShare = false },
                        )
                    }
                }
            }
        }
    }
}

/** Real glass with Liquid Glass on, frosted otherwise. */
@Composable
private fun TopCircle(icon: ImageVector, description: String, onClick: () -> Unit) {
    val glass = LocalLiquidGlassEnabled.current
    Box(
        Modifier.size(52.dp).bounceClick(scaleDown = 0.9f, onClick = onClick).clip(CircleShape)
            .then(
                if (glass) Modifier.liquidGlass(CircleShape) else Modifier.frosted(CircleShape, GhostlyColors.Surface),
            )
            .border(1.dp, GhostlyColors.Card, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon,
            description,
            tint = if (glass) glassContentColor() else GhostlyColors.Text,
            modifier = Modifier.size(26.dp),
        )
    }
}
