package com.ghostmikz.ghostly.ui

import androidx.compose.runtime.derivedStateOf
import androidx.compose.foundation.layout.offset
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.FastForward
import kotlinx.coroutines.launch
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.animation.core.Animatable
import androidx.compose.ui.zIndex
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.semantics.disabled
import androidx.compose.animation.core.Spring
import androidx.compose.animation.Crossfade
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import android.content.Context
import android.media.AudioManager
import android.os.Build
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeDown
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.runtime.produceState
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import kotlin.math.roundToInt
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import com.ghostmikz.ghostly.R
import com.ghostmikz.ghostly.data.History
import com.ghostmikz.ghostly.data.Prefs
import android.app.Activity
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.ghostmikz.ghostly.ui.icons.BitChordIcons
import kotlinx.coroutines.delay

private val Dim = Color.White.copy(alpha = 0.55f)

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun NowPlayingScreen(
    state: PlayerState, vm: PlayerViewModel, actions: LibraryActions, onClose: () -> Unit,
    dragModifier: Modifier = Modifier,
    /** 1 fully open, 0 down on the mini player (BitChord's PlayerDock.openFraction). */
    openFraction: () -> Float = { 1f },
    /** The mini player's cover in root coordinates, for the cover to fly to; null = plain slide. */
    miniArt: () -> androidx.compose.ui.geometry.Rect? = { null },
    /** How far below fully open the player sits right now, in pixels. */
    sheetOffsetPx: () -> Float = { 0f },
    /** How far the sheet travels from fully open to closed, in pixels. */
    travelPx: () -> Float = { 1f },
    /** Whether the cover is on screen to fly onto the mini player's (not under the Vinyl or Poster look). */
    onCoverShown: (Boolean) -> Unit = {},
) {
    val song = state.current
    // Read only through derivedStateOf, so the position's ticks don't redraw the player.
    val position = vm.position.collectAsState()
    val pastRestartPoint by remember { derivedStateOf { position.value > RESTART_POINT_MS } }
    var coverCoords by remember { mutableStateOf<androidx.compose.ui.layout.LayoutCoordinates?>(null) }
    // Everything but the cover fades with how open the player is; the cover flies instead.
    val fadeRest = Modifier.graphicsLayer { alpha = if (miniArt() != null) openFraction() else 1f }
    // The sharp cover, with the mini player's small one standing in until it has loaded,
    // so the cover in flight is never the empty placeholder.
    val art = rememberArt(song, 1000) ?: rememberArt(song, 192)
    val reduceAnim by Prefs.reduceAnimation.state.collectAsState()
    val reduceBlur by Prefs.reduceBlur.state.collectAsState()
    val noBlend by Prefs.noBlend.state.collectAsState()
    val fullCover by Prefs.fullCover.state.collectAsState()
    val hideVolume by Prefs.hideVolume.state.collectAsState()
    val hideStatus by Prefs.hideStatusBar.state.collectAsState()
    val hideSongStatus by Prefs.hideSongStatus.state.collectAsState()
    val nerdStats by Prefs.nerdStats.state.collectAsState()
    val visualizer by Prefs.visualizer.state.collectAsState()
    val visualizerBlur by Prefs.visualizerBlur.state.collectAsState()
    /** Where the bottom buttons sit in the player, for the visualizer behind them. */
    var bottomRowBounds by remember { mutableStateOf<androidx.compose.ui.geometry.Rect?>(null) }
    // BitChord's backdrop: the cover's own colours as a still mesh hung from the cover's bottom edge.
    val mesh = rememberArtworkMesh(song?.albumId, art)
    var seamPx by remember { mutableFloatStateOf(0f) }
    var playerCoords by remember { mutableStateOf<androidx.compose.ui.layout.LayoutCoordinates?>(null) }
    val density = LocalDensity.current
    val favs by History.favorites.collectAsState()
    // BitChord's landscapePlayerAvailable: a window wider than tall, and wide enough
    // for two columns, gets the two-column player (a phone on its side, a tablet).
    val config = androidx.compose.ui.platform.LocalConfiguration.current
    val sideways = config.screenWidthDp > config.screenHeightDp && config.screenWidthDp >= 560
    var showQueue by remember { mutableStateOf(false) }
    // Lyrics from the song itself (BitChord's lyrics panel; see LocalLyrics). Null while looking.
    var lyricsOpen by remember { mutableStateOf(false) }
    val lyricsContext = LocalContext.current
    val lyrics by produceState<List<com.ghostmikz.ghostly.lyrics.LyricLine>?>(null, song?.id) {
        value = null
        value = song?.let { com.ghostmikz.ghostly.lyrics.LocalLyrics.forSong(lyricsContext, it) } ?: emptyList()
    }
    var showMenu by remember { mutableStateOf(false) }
    var showSleep by remember { mutableStateOf(false) }
    var showSpeed by remember { mutableStateOf(false) }
    // "Full-screen cover art", as BitChord's full-bleed artwork: a phone idiom, so
    // the portrait player only. See the banner in [cover].
    // Not with the lyrics open: then the cover is the header's thumbnail.
    // ReChord's Vinyl and Poster layouts, in portrait with the lyrics closed; the cover otherwise.
    val skinPref by Prefs.playerSkin.state.collectAsState()
    val skin = if (sideways || lyricsOpen) com.ghostmikz.ghostly.data.PlayerSkin.COVER else skinPref
    val banner = fullCover && !sideways && !lyricsOpen && skin == com.ghostmikz.ghostly.data.PlayerSkin.COVER
    val coverShown = skin == com.ghostmikz.ghostly.data.PlayerSkin.COVER
    SideEffect { onCoverShown(coverShown) }
    // Apple-style: the cover sits a bit smaller while paused.
    // BitChord's artScale: down to 86% on a low, slow spring. A banner has no
    // sleeve to shrink, so it stays put.
    val coverScale by animateFloatAsState(
        if (state.isPlaying || reduceAnim || banner || lyricsOpen) 1f else 0.86f,
        spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessLow), label = "cover",
    )
    // BitChord: a sideways fling anywhere on the player skips tracks, and the cover
    // follows the finger (damped: a hint, not a drag to position) so the gesture
    // has something to hold on to. The song changes when the finger lifts.
    val swipeThreshold = with(density) { 72.dp.toPx() }
    val swipeSettle = remember { Animatable(0f) }
    val swipeScope = rememberCoroutineScope()
    val skipHaptics = LocalHapticFeedback.current
    val setSwipeOffset: (Float) -> Unit = { target ->
        swipeScope.launch { swipeSettle.animateTo(target, spring(stiffness = Spring.StiffnessMediumLow)) }
    }
    val skipSwipe = Modifier.pointerInput(Unit) {
        var total = 0f
        detectHorizontalDragGestures(
            onDragStart = { total = 0f },
            onDragCancel = { setSwipeOffset(0f) },
            onDragEnd = {
                when {
                    total <= -swipeThreshold -> { skipHaptics.performHapticFeedback(HapticFeedbackType.LongPress); vm.next() }
                    total >= swipeThreshold -> { skipHaptics.performHapticFeedback(HapticFeedbackType.LongPress); vm.previous() }
                }
                setSwipeOffset(0f)
            },
            onHorizontalDrag = { _, delta ->
                total += delta
                setSwipeOffset(total * 0.35f)
            },
        )
    }

    // "Hide status bar in player"
    val view = LocalView.current
    DisposableEffect(hideStatus) {
        val window = (view.context as? Activity)?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        if (hideStatus) controller?.hide(WindowInsetsCompat.Type.statusBars())
        onDispose { controller?.show(WindowInsetsCompat.Type.statusBars()) }
    }

    Box(
        // Dragging down anywhere moves the whole player with the finger (handled by the caller).
        Modifier.fillMaxSize()
            .drawBehind { drawRect(GhostlyColors.Player, alpha = if (miniArt() != null) openFraction() else 1f) }
            .onGloballyPositioned { playerCoords = it }.then(dragModifier),
    ) {
        // "Disable blend effects" leaves the plain dark player.
        if (!noBlend) Box(fadeRest) { ArtworkMeshBackdrop(mesh, seam = { if (skin != com.ghostmikz.ghostly.data.PlayerSkin.COVER) 0.dp else with(density) { seamPx.toDp() } }) }

        // The visualizer behind the bottom buttons: edge to edge and down to the bottom
        // of the screen in portrait, just around the buttons in the landscape column.
        if (!reduceAnim) bottomRowBounds?.let { row ->
            AudioVisualizer(
                visualizer, state.isPlaying, blend = !noBlend, blur = visualizerBlur,
                modifier = fadeRest.layout { measurable, constraints ->
                    val rise = 36.dp.roundToPx()
                    val left = if (sideways) (row.left - 16.dp.toPx()).roundToInt() else 0
                    val right = if (sideways) (row.right + 16.dp.toPx()).roundToInt() else constraints.maxWidth
                    val top = (row.top - rise).roundToInt().coerceAtLeast(0)
                    val bottom = if (sideways) (row.bottom + 8.dp.toPx()).roundToInt() else constraints.maxHeight
                    val placeable = measurable.measure(
                        Constraints.fixed((right - left).coerceAtLeast(1), (bottom - top).coerceAtLeast(1)),
                    )
                    layout(constraints.maxWidth, constraints.maxHeight) { placeable.place(left, top) }
                },
            )
        }

        // ---- the pieces, shared by the portrait and landscape players ----
            // The banner has no corners; the card keeps its rounded sleeve.
            val restCorner = if (banner) 0.dp else 10.dp
            val coverShape = remember(restCorner) {
                object : androidx.compose.ui.graphics.Shape {
                    override fun createOutline(size: androidx.compose.ui.geometry.Size, layoutDirection: androidx.compose.ui.unit.LayoutDirection, density: androidx.compose.ui.unit.Density) =
                        RoundedCornerShape(androidx.compose.ui.unit.lerp(8.dp, restCorner, if (miniArt() != null) openFraction() else 1f))
                            .createOutline(size, layoutDirection, density)
                }
            }
        val cover: @Composable (Modifier) -> Unit = { sizing ->
            Box(
                sizing
                    .onGloballyPositioned { coverCoords = it }
                    // BitChord's dock: the cover is *laid out* (not scaled) between the mini player's
                    // cover and this spot, so its corners morph cleanly. It rides only part of the
                    // sheet's travel, so it lands on the mini cover with its speed run down to nothing.
                    .layout { measurable, constraints ->
                        val w = constraints.maxWidth
                        val h = constraints.maxHeight
                        val mini = miniArt()
                        val here = coverCoords?.takeIf { it.isAttached }?.positionInRoot()
                        val t = openFraction()
                        // Where the cover sits with the player open: its own slot, or, as
                        // BitChord's full-bleed banner, the player's whole width from the top
                        // of the screen (behind the status bar) down to just under the slot,
                        // so the credits below don't move when it appears.
                        val playerBox = playerCoords?.takeIf { it.isAttached }
                        val open = if (here == null) null else if (banner && playerBox != null) {
                            val top = playerBox.positionInRoot()
                            Rect(top.x, top.y, top.x + playerBox.size.width, here.y + h + BANNER_TAIL.toPx())
                        } else {
                            Rect(here.x, here.y, here.x + w, here.y + h)
                        }
                        if (mini == null || here == null || open == null || t >= 1f || w <= 0) {
                            if (here == null || open == null || !banner) {
                                val pl = measurable.measure(constraints)
                                return@layout layout(w, h) { pl.place(0, 0) }
                            }
                            val pl = measurable.measure(
                                Constraints.fixed(open.width.roundToInt().coerceAtLeast(1), open.height.roundToInt().coerceAtLeast(1)),
                            )
                            return@layout layout(w, h) { pl.place((open.left - here.x).roundToInt(), (open.top - here.y).roundToInt()) }
                        }
                        val offset = sheetOffsetPx()
                        val travel = travelPx().coerceAtLeast(1f)
                        val sleeveOpen = open.translate(0f, -offset)
                        val ride = ((mini.top - sleeveOpen.top) / travel).coerceIn(0f, 1f)
                        val target = lerp(mini, sleeveOpen.translate(0f, offset * ride), t)
                        val pl = measurable.measure(
                            Constraints.fixed(target.width.roundToInt().coerceAtLeast(1), target.height.roundToInt().coerceAtLeast(1)),
                        )
                        layout(w, h) { pl.place((target.left - here.x).roundToInt(), (target.top - here.y).roundToInt()) }
                    }
                    .scale(coverScale)
                    // Follows a skip swipe; a full-bleed banner stays put (BitChord).
                    .graphicsLayer { translationX = if (banner) 0f else swipeSettle.value }
                    .shadow(if (state.isPlaying && !banner) 30.dp else 0.dp, coverShape)
                    .clip(coverShape)
                    // The banner's lower part dissolves into the backdrop (BitChord), firmed
                    // up into the cover's hard edge as it docks into the mini player. Ahead
                    // of the backing colour below, so that dissolves with the picture.
                    .then(
                        if (!banner) Modifier else Modifier
                            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                            .drawWithContent {
                                drawContent()
                                val shown = if (miniArt() != null) openFraction() else 1f
                                if (shown > 0f) {
                                    drawRect(
                                        brush = Brush.verticalGradient(
                                            colorStops = Array(BANNER_FADE_STOPS + 1) { i ->
                                                val f = i / BANNER_FADE_STOPS.toFloat()
                                                f to Color.Black.copy(alpha = 1f - shown * smootherStep(f))
                                            },
                                            startY = size.height * (1f - BANNER_FADE_FRACTION),
                                            endY = size.height,
                                        ),
                                        blendMode = BlendMode.DstIn,
                                    )
                                }
                            },
                    )
                    .background(Color(0xFF0C0C0C))
                    .onGloballyPositioned { c -> playerCoords?.let { seamPx = it.localBoundingBoxOf(c).bottom } },
                contentAlignment = Alignment.Center,
            ) {
                if (art != null) Image(art.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                else Icon(BitChordIcons.MusicNote, null, tint = Color(0xFF5A5A5E), modifier = Modifier.size(72.dp))
            }
        }
        val credits: @Composable () -> Unit = {
            // title, artist, star, more
            Row(verticalAlignment = Alignment.CenterVertically) {
                // BitChord's playerCredits: the title and artist fade into the next track's.
                Crossfade(
                    targetState = (song?.title ?: "") to (song?.artist ?: ""),
                    animationSpec = tween(durationMillis = 300),
                    modifier = Modifier.weight(1f),
                    label = "playerCredits",
                ) { (title, artist) ->
                    Column {
                        Text(title, color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold,
                            letterSpacing = (-0.4).sp, maxLines = 1, modifier = Modifier.basicMarquee())
                        Text(artist, color = Dim, fontSize = 24.sp, letterSpacing = (-0.4).sp,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.clickable { if (artist.isNotEmpty()) { onClose(); actions.openArtist(artist) } })
                    }
                }
                val fav = song != null && song.id in favs
                RoundGlassButton(if (fav) BitChordIcons.StarFilled else BitChordIcons.Star, if (fav) "Remove from Liked" else "Like", active = fav) {
                    song?.let { History.toggleFavorite(it.id) }
                }
                Spacer(Modifier.width(12.dp))
                Box {
                    RoundGlassButton(Icons.Rounded.MoreHoriz, "More") { showMenu = true }
                    DropdownMenu(showMenu, { showMenu = false }, containerColor = GhostlyColors.Card, shape = RoundedCornerShape(14.dp)) {
                        if (song != null) SongMenuItems(song, actions.copyClosing(onClose)) { showMenu = false }
                        // The player's own (BitChord): about what is playing now.
                        val status = sleepTimerStatus()
                        DropdownMenuItem(
                            text = { Text("Sleep timer", color = GhostlyColors.Text) },
                            leadingIcon = { Icon(Icons.Rounded.Bedtime, null, tint = GhostlyColors.Text, modifier = Modifier.size(20.dp)) },
                            trailingIcon = status?.let { { Text(it, color = GhostlyColors.TextSecondary, fontSize = 14.sp) } },
                            onClick = { showMenu = false; showSleep = true },
                        )
                        val speed by Prefs.playbackSpeed.state.collectAsState()
                        DropdownMenuItem(
                            text = { Text("Playback speed", color = GhostlyColors.Text) },
                            leadingIcon = { Icon(Icons.Rounded.Speed, null, tint = GhostlyColors.Text, modifier = Modifier.size(20.dp)) },
                            trailingIcon = if (speed != 100) { { Text(speedLabel(speed), color = GhostlyColors.TextSecondary, fontSize = 14.sp) } } else null,
                            onClick = { showMenu = false; showSpeed = true },
                        )
                    }
                }
            }

            // album line, like BitChord's "AC/DC - Back In Black >"
            if (song != null && song.album != "Unknown album") {
                Row(
                    Modifier.padding(top = 18.dp).clickable { onClose(); actions.openAlbum(song.albumId) },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(song.album, color = Color.White.copy(alpha = 0.8f), fontSize = 19.sp, maxLines = 1,
                        overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    Icon(BitChordIcons.ChevronRight, null, tint = Dim, modifier = Modifier.padding(start = 6.dp).size(16.dp))
                }
            }

        }
        val transportRow: @Composable (Boolean) -> Unit = { compact ->
            // transport
            Row(
                Modifier.fillMaxWidth().padding(vertical = if (compact) 6.dp else 22.dp),
                horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically,
            ) {
                // BitChord: Previous restarts the track past its first 3 seconds, so it
                // only fades out at the very start of a queue's first track.
                Transport(R.drawable.ic_player_previous, "Previous", if (compact) 44.dp else 54.dp,
                    enabled = state.hasPrevious || pastRestartPoint) { vm.previous() }
                Transport(if (state.isPlaying) R.drawable.ic_player_pause else R.drawable.ic_player_play, "Play or pause", if (compact) 58.dp else 72.dp) { vm.togglePlay() }
                Transport(R.drawable.ic_player_next, "Next", if (compact) 44.dp else 54.dp, enabled = state.hasNext) { vm.next() }
            }

        }
        val bottomRow: @Composable () -> Unit = {
            // bottom row: lyrics, shuffle, repeat, queue
            Row(
                Modifier.fillMaxWidth().padding(top = 22.dp, bottom = 12.dp)
                    .onGloballyPositioned { c -> playerCoords?.takeIf { it.isAttached }?.let { bottomRowBounds = it.localBoundingBoxOf(c) } },
                horizontalArrangement = Arrangement.SpaceAround, verticalAlignment = Alignment.CenterVertically,
            ) {
                BottomIcon(BitChordIcons.Lyrics, "Lyrics", lyricsOpen) { lyricsOpen = !lyricsOpen; if (lyricsOpen && sideways) showQueue = false }
                BottomIcon(BitChordIcons.Shuffle, "Shuffle", state.shuffle) { vm.toggleShuffle() }
                Box(contentAlignment = Alignment.Center) {
                    BottomIcon(BitChordIcons.Repeat, "Repeat", state.repeat != Player.REPEAT_MODE_OFF) { vm.cycleRepeat() }
                    if (state.repeat == Player.REPEAT_MODE_ONE) {
                        Text("1", color = Color.Black, fontSize = 9.sp, fontWeight = FontWeight.Bold,
                            modifier = Modifier.align(Alignment.TopEnd).offset(x = 2.dp, y = 4.dp)
                                .clip(CircleShape).background(Color.White).padding(horizontal = 4.dp))
                    }
                }
                BottomIcon(BitChordIcons.Queue, "Queue", sideways && showQueue) { showQueue = !showQueue; if (sideways) lyricsOpen = false }
            }
        }

        if (sideways) {
            LandscapePlayerLayout(
                // The right column turns to the lyrics as it does to the queue.
                showQueue = showQueue || lyricsOpen,
                onClose = onClose,
                fadeRest = fadeRest,
                // On the cover alone in landscape: the right column is full of sliders
                // that should not be one stray sideways drag from changing the song.
                cover = { sizing -> cover(sizing.then(skipSwipe)) },
                actions = bottomRow,
                mainPane = { compact ->
                    Column(Modifier.fillMaxWidth()) {
                        if (!hideSongStatus) {
                            Text(if (state.from.isNotEmpty()) "Playing from ${state.from}" else "Now Playing",
                                color = Color.White.copy(alpha = 0.85f), fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1)
                            Spacer(Modifier.height(if (compact) 4.dp else 8.dp))
                        }
                        credits()
                        Spacer(Modifier.height(if (compact) 6.dp else 14.dp))
                        SeekBar(state, position, vm, if (nerdStats) song else null)
                        transportRow(compact)
                        if (!hideVolume) VolumeBar()
                    }
                },
                queuePane = {
                    if (lyricsOpen) {
                        LyricsPane(lyrics, song, vm, state.isPlaying, Modifier.fillMaxSize().padding(top = 8.dp))
                    } else {
                        PlayerQueue(state, vm, Modifier.fillMaxSize().padding(top = 8.dp), padding = 0.dp)
                    }
                },
            )
        } else Column(Modifier.fillMaxSize().systemBarsPadding().then(skipSwipe)) {
            // handle + where it is playing from
            // In front of the full-bleed banner, which runs up behind it (BitChord).
            Column(fadeRest.zIndex(1f).fillMaxWidth().padding(horizontal = 28.dp).clickable(remember { MutableInteractionSource() }, null, onClick = onClose),
                horizontalAlignment = Alignment.CenterHorizontally) {
                Spacer(Modifier.height(10.dp))
                Box(Modifier.width(38.dp).height(5.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.35f)))
                Spacer(Modifier.height(10.dp))
                if (!hideSongStatus) {
                    Text(if (state.from.isNotEmpty()) "Playing from ${state.from}" else "Now Playing",
                        color = Color.White.copy(alpha = 0.85f), fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1)
                }
            }

            if (lyricsOpen) {
                // BitChord's lyrics: the cover drawn in as the header's thumbnail beside
                // the credits, the words in between, the controls kept below.
                Row(
                    fadeRest.fillMaxWidth().padding(horizontal = 28.dp).padding(top = 10.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    cover(Modifier.size(52.dp))
                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                        Text(song?.title ?: "", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(song?.artist ?: "", color = Dim, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                LyricsPane(lyrics, song, vm, state.isPlaying, fadeRest.weight(1f).fillMaxWidth().padding(horizontal = 28.dp))
                Column(fadeRest.padding(horizontal = 28.dp)) {
                    SeekBar(state, position, vm, if (nerdStats) song else null)
                    transportRow(true)
                    bottomRow()
                }
            } else {
            if (skin != com.ghostmikz.ghostly.data.PlayerSkin.COVER) {
                // The poster runs up behind the header to the top of the screen, as ReChord's does,
                // with a dark fade under the status bar; the record keeps to its own slot.
                val poster = skin == com.ghostmikz.ghostly.data.PlayerSkin.POSTER
                var skinTopPx by remember { mutableFloatStateOf(0f) }
                SkinPlayer(
                    skin, art, song, state, position, vm, lyrics,
                    fadeRest.weight(1f).fillMaxWidth()
                        .onGloballyPositioned { c ->
                            playerCoords?.takeIf { it.isAttached && c.isAttached }?.let { skinTopPx = it.localPositionOf(c, Offset.Zero).y }
                        }
                        .then(
                            if (!poster) Modifier else Modifier
                                .layout { measurable, constraints ->
                                    val bleed = skinTopPx.roundToInt().coerceAtLeast(0)
                                    val placeable = measurable.measure(
                                        constraints.copy(minHeight = constraints.minHeight + bleed, maxHeight = constraints.maxHeight + bleed),
                                    )
                                    layout(placeable.width, constraints.maxHeight) { placeable.place(0, -bleed) }
                                }
                                .drawWithContent {
                                    drawContent()
                                    drawRect(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.5f), Color.Transparent), endY = 120.dp.toPx()))
                                },
                        ),
                ) { lyricsOpen = true }
                Column(fadeRest.padding(horizontal = 28.dp)) {
                    credits()
                    // The Poster's seek bar is the curve along its cover; the record keeps the plain one too.
                    if (skin == com.ghostmikz.ghostly.data.PlayerSkin.VINYL) {
                        Spacer(Modifier.height(14.dp))
                        SeekBar(state, position, vm, if (nerdStats) song else null)
                    }
                    transportRow(skin == com.ghostmikz.ghostly.data.PlayerSkin.POSTER)
                    if (!hideVolume) VolumeBar()
                    bottomRow()
                }
            } else {
            Spacer(Modifier.weight(0.5f))
            // Everything under the cover (title, seek bar, transport, volume, bottom
            // row) needs about 480dp, more with large text. On a short screen the
            // cover gives way instead of pushing the bottom row off the screen.
            val coverMax = (config.screenHeightDp - 300 - 180 * config.fontScale).coerceAtLeast(140f).dp
            Box(Modifier.align(Alignment.CenterHorizontally)) {
                cover(
                    Modifier.padding(horizontal = 28.dp)
                        .widthIn(max = coverMax)
                        .fillMaxWidth().aspectRatio(1f),
                )
                // BitChord's skip hint: which way the swipe would go, fading in with it,
                // in the gap under the cover.
                val hintShown by remember { derivedStateOf { kotlin.math.abs(swipeSettle.value) > 0.5f } }
                val hintNext by remember { derivedStateOf { swipeSettle.value < 0f } }
                if (hintShown) {
                    Icon(
                        if (hintNext) Icons.Rounded.FastForward else Icons.Rounded.FastRewind, null, tint = Color.White,
                        modifier = Modifier.align(Alignment.BottomCenter).offset(y = 18.dp).size(16.dp)
                            .graphicsLayer {
                                val enabled = if (hintNext) state.hasNext else (state.hasPrevious || pastRestartPoint)
                                alpha = (kotlin.math.abs(swipeSettle.value) / swipeThreshold).coerceIn(0f, 1f) * (if (enabled) 0.85f else 0.3f)
                            },
                    )
                }
            }
            Spacer(Modifier.weight(0.5f))

            Column(fadeRest.padding(horizontal = 28.dp)) {
                credits()
                Spacer(Modifier.height(18.dp))
                SeekBar(state, position, vm, if (nerdStats) song else null)
                transportRow(false)
                if (!hideVolume) VolumeBar()
                bottomRow()
            }
            }
            }
        }
    }

    if (showQueue && !sideways) QueueSheet(state, vm) { showQueue = false }
    if (showSleep) SleepTimerSheet { showSleep = false }
    if (showSpeed) PlaybackSpeedSheet { showSpeed = false }
}

/** How far the full-bleed banner runs past the bottom of the cover's slot: half BitChord's art-to-title gap. */
private val BANNER_TAIL = 10.dp

/**
 * Share of the banner's height given over to its dissolve (BitChord's
 * HERO_FADE_FRACTION). Generous on purpose: with no card edge to stop at, a short
 * fade reads as a picture that was cut off rather than one that ran out.
 */
private const val BANNER_FADE_FRACTION = 0.42f

/** Stops the dissolve is cut into, so it follows the curve rather than a straight ramp (BitChord). */
private const val BANNER_FADE_STOPS = 16

/** BitChord's smootherStep: an ease with no visible start or end to the fade. */
private fun smootherStep(t: Float): Float {
    val x = t.coerceIn(0f, 1f)
    return x * x * x * (x * (x * 6f - 15f) + 10f)
}

/**
 * The Vinyl or Poster skin where the cover would be (ReChord). Both seek by dragging:
 * the record's arm, or the poster's curved edge. The colour comes off the cover.
 */
@Composable
private fun SkinPlayer(
    skin: com.ghostmikz.ghostly.data.PlayerSkin,
    art: android.graphics.Bitmap?,
    song: com.ghostmikz.ghostly.data.Song?,
    state: PlayerState,
    position: State<Long>,
    vm: PlayerViewModel,
    lyrics: List<com.ghostmikz.ghostly.lyrics.LyricLine>?,
    modifier: Modifier,
    onOpenLyrics: () -> Unit,
) {
    val duration = state.durationMs
    var scrub by remember { mutableStateOf<Float?>(null) }
    val seek = remember(duration) {
        com.ghostmikz.ghostly.ui.skins.SkinSeek(
            shown = { scrub ?: if (duration > 0L) position.value.toFloat() / duration else 0f },
            durationMs = duration,
            onScrub = { scrub = it },
            onFinish = { scrub?.let { vm.seekTo((it * duration).toLong()) }; scrub = null },
            onCancel = { scrub = null },
        )
    }
    // The cover's main colour, worked out off the main thread; grey with no cover (ReChord's fallback).
    val accent by produceState(SKIN_GREY, art) {
        val bitmap = art ?: run { value = SKIN_GREY; return@produceState }
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            com.ghostmikz.ghostly.ui.replay.paletteOf(bitmap).firstOrNull()?.let { Color(it) } ?: SKIN_GREY
        }
    }
    val key = song?.id?.toString() ?: ""
    when (skin) {
        com.ghostmikz.ghostly.data.PlayerSkin.VINYL ->
            com.ghostmikz.ghostly.ui.skins.VinylStage(art, accent, state.isPlaying, key, seek, modifier)
        com.ghostmikz.ghostly.data.PlayerSkin.POSTER ->
            com.ghostmikz.ghostly.ui.skins.PosterStage(
                art, accent, state.isPlaying, key, seek, lyrics, vm.playhead, song?.title ?: "", onOpenLyrics, modifier,
            )
        com.ghostmikz.ghostly.data.PlayerSkin.COVER -> Unit
    }
}

/**
 * BitChord's synced lyrics panel for the playing song; a tap on a line seeks to it.
 * Holding a line starts ReChord's pick mode: tap more lines, then Share makes a card.
 */
@Composable
private fun LyricsPane(lines: List<com.ghostmikz.ghostly.lyrics.LyricLine>?, song: com.ghostmikz.ghostly.data.Song?, vm: PlayerViewModel, isPlaying: Boolean, modifier: Modifier) {
    // The song is kept with its lines: the next track can start while the sheet is open.
    var card by remember { mutableStateOf<Pair<com.ghostmikz.ghostly.data.Song, List<com.ghostmikz.ghostly.ui.lyrics.ShareLine>>?>(null) }
    val picker = com.ghostmikz.ghostly.ui.lyrics.rememberLyricsPicker(song?.id, lines) { picked -> song?.let { card = it to picked } }
    androidx.activity.compose.BackHandler(enabled = picker.picking) { picker.cancel() }
    Box(modifier) {
        com.ghostmikz.ghostly.ui.lyrics.SyncedLyricsPanel(
            lines = lines.orEmpty(),
            trackKey = song?.id?.toString() ?: "",
            position = vm.playhead,
            looking = lines == null,
            isPlaying = isPlaying,
            onSeekToLine = { vm.seekTo(it) },
            picker = picker.takeIf { song != null },
            modifier = Modifier.fillMaxSize(),
        )
        if (picker.picking) {
            com.ghostmikz.ghostly.ui.lyrics.LyricsPickBar(picker, Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp))
        }
    }
    card?.let { (cardSong, picked) ->
        com.ghostmikz.ghostly.ui.lyrics.LyricsShareSheet(cardSong, picked) { card = null }
    }
}

private val SKIN_GREY = Color(0xFF3E4147)

/** Same actions, but anything that leaves the player first closes it. */
private fun LibraryActions.copyClosing(close: () -> Unit) = copy(
    openAlbum = { close(); openAlbum(it) }, openArtist = { close(); openArtist(it) }, openFolder = { close(); openFolder(it) },
    removeFromPlaylist = null,
)

/** Media3's default: Previous restarts the track rather than going back once past this. */
private const val RESTART_POINT_MS = 3_000L

/**
 * BitChord's CircleGlyph: [active] brightens the disc rather than only the glyph,
 * since a white icon on a white-ish cover has no tint change left to make, and
 * the glyph crossfades when it changes (an empty star to a filled one).
 */
@Composable
private fun RoundGlassButton(icon: ImageVector, description: String, active: Boolean = false, onClick: () -> Unit) {
    val discAlpha by animateFloatAsState(if (active) 0.34f else 0.18f, label = "glyphDisc")
    Box(
        Modifier.size(46.dp).bounceClick(scaleDown = 0.88f, onClick = onClick).clip(CircleShape)
            .drawBehind { drawRect(Color.White.copy(alpha = discAlpha)) },
        contentAlignment = Alignment.Center,
    ) {
        Crossfade(targetState = icon, animationSpec = tween(durationMillis = 180), label = "playerMenuGlyph") { glyph ->
            Icon(glyph, description, tint = Color.White, modifier = Modifier.size(22.dp))
        }
    }
}

@Composable
private fun Transport(icon: Int, description: String, size: Dp, enabled: Boolean = true, onClick: () -> Unit) {
    var pressed by remember { mutableStateOf(false) }
    val motion = motionOn()
    val tick = rememberTick()
    val scale by animateFloatAsState(if (pressed && motion) 0.82f else 1f, spring(dampingRatio = 0.5f, stiffness = 600f), label = "press")
    // BitChord's transportAlpha: faded rather than hidden, so the row keeps its
    // shape at the ends of a queue.
    val alpha by animateFloatAsState(if (enabled) 1f else 0.3f, label = "transportAlpha")
    Icon(
        painterResource(icon), description, tint = Color.White.copy(alpha = alpha),
        modifier = Modifier.size(size).scale(scale)
            .semantics { role = Role.Button; if (!enabled) disabled(); onClick { onClick(); true } }
            .pointerInput(onClick, enabled) {
                if (!enabled) return@pointerInput
                detectTapGestures(onPress = { pressed = true; tryAwaitRelease(); pressed = false }, onTap = { tick(); onClick() })
            },
    )
}

@Composable
private fun BottomIcon(icon: ImageVector, description: String, active: Boolean, onClick: () -> Unit) {
    Icon(
        icon, description, tint = if (active) Color.White else Dim,
        modifier = Modifier.size(44.dp).clip(CircleShape).clickable(onClick = onClick).padding(9.dp),
    )
}

/** Thin rounded bar that grows a little while you drag it (BitChord's ThinSlider look). */
@Composable
private fun ThinBar(value: Float, onChange: (Float) -> Unit, onDone: () -> Unit, modifier: Modifier = Modifier) {
    var active by remember { mutableStateOf(false) }
    val height by animateDpAsState(if (active) 12.dp else 7.dp, label = "bar")
    var width by remember { mutableFloatStateOf(1f) }
    val change by rememberUpdatedState(onChange)
    val done by rememberUpdatedState(onDone)
    Box(
        modifier.fillMaxWidth().height(28.dp)
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    active = true
                    change((down.position.x / width).coerceIn(0f, 1f))
                    while (true) {
                        val c = awaitPointerEvent().changes.firstOrNull() ?: break
                        if (!c.pressed) break
                        change((c.position.x / width).coerceIn(0f, 1f))
                        c.consume()
                    }
                    active = false
                    done()
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxWidth().height(height)) {
            width = size.width
            val r = CornerRadius(size.height / 2, size.height / 2)
            drawRoundRect(Color.White.copy(alpha = 0.22f), cornerRadius = r)
            drawRoundRect(Color.White.copy(alpha = if (active) 1f else 0.85f), Offset.Zero,
                Size(size.width * value.coerceIn(0f, 1f), size.height), r)
        }
    }
}

@Composable
private fun SeekBar(state: PlayerState, position: State<Long>, vm: PlayerViewModel, statsFor: com.ghostmikz.ghostly.data.Song?) {
    var dragging by remember { mutableStateOf<Float?>(null) }
    val duration = state.durationMs.coerceAtLeast(1)
    val value = dragging ?: (position.value.toFloat() / duration)
    ThinBar(value, { dragging = it }, { dragging?.let { vm.seekTo((it * duration).toLong()) }; dragging = null })
    Row(Modifier.fillMaxWidth()) {
        val pos = (value * duration).toLong()
        Text(formatTime(pos), color = Dim, fontSize = 13.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.weight(1f))
        if (statsFor != null) {
            Text(rememberStats(statsFor), color = Dim, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1)
            Spacer(Modifier.weight(1f))
        }
        Text("-" + formatTime((state.durationMs - pos).coerceAtLeast(0)), color = Dim, fontSize = 13.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun VolumeBar() {
    val context = LocalContext.current
    val audio = remember { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    val max = remember { audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1) }
    var vol by remember { mutableFloatStateOf(audio.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / max) }
    var touching by remember { mutableStateOf(false) }
    // On direct USB output the DAC's own attenuator is the volume (BitChord):
    // the music stream no longer reaches it, so the phone's volume would do nothing.
    val dac by com.ghostmikz.ghostly.playback.bitperfect.DacVolume.level.collectAsState()
    // Follow the hardware volume buttons too.
    LaunchedEffect(dac) {
        while (true) {
            if (!touching) vol = dac ?: (audio.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / max)
            delay(400)
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.AutoMirrored.Rounded.VolumeDown, null, tint = Dim, modifier = Modifier.size(22.dp))
        ThinBar(
            vol,
            {
                touching = true
                vol = it
                if (dac != null) {
                    com.ghostmikz.ghostly.playback.bitperfect.DacVolume.set(it)
                } else {
                    audio.setStreamVolume(AudioManager.STREAM_MUSIC, Math.round(it * max), 0)
                }
            },
            { touching = false },
            Modifier.weight(1f).padding(horizontal = 12.dp),
        )
        Icon(Icons.AutoMirrored.Rounded.VolumeUp, null, tint = Dim, modifier = Modifier.size(22.dp))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun QueueSheet(state: PlayerState, vm: PlayerViewModel, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = GhostlyColors.Card, contentColor = Color.White) {
        PlayerQueue(state, vm, Modifier.fillMaxHeight(0.75f))
    }
}

/** BitChord's queue, wired to this player: shared by the portrait sheet and the landscape column. */
@Composable
private fun PlayerQueue(state: PlayerState, vm: PlayerViewModel, modifier: Modifier, padding: androidx.compose.ui.unit.Dp = 20.dp) {
    InlineQueue(
        queue = state.queue,
        tiers = state.queueTiers,
        entryIds = state.queueEntryIds,
        currentIndex = state.queueIndex,
        contextTitle = state.from.takeIf { it.isNotBlank() },
        onJumpTo = vm::playQueueItem,
        onRemove = vm::removeQueueItem,
        onMove = vm::moveQueueItem,
        onClear = vm::clearUserQueue,
        modifier = modifier,
        contentPadding = padding,
    )
}

/** "Stats for nerds": format, bitrate and sample rate, read from the file itself. */
@Composable
private fun rememberStats(song: com.ghostmikz.ghostly.data.Song): String {
    val context = LocalContext.current
    var text by remember(song.id) { mutableStateOf("") }
    LaunchedEffect(song.id) {
        text = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching {
                val r = android.media.MediaMetadataRetriever()
                try {
                    r.setDataSource(context, song.uri)
                    val mime = r.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_MIMETYPE).orEmpty()
                    val tagged = r.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toLongOrNull()?.div(1000) ?: 0L
                    val bytes = runCatching { context.contentResolver.openAssetFileDescriptor(song.uri, "r")?.use { it.length } }.getOrNull() ?: 0L
                    val kbps = com.ghostmikz.ghostly.data.likelyKbps(tagged, bytes, song.durationMs).takeIf { it > 0 }
                    val hz = if (Build.VERSION.SDK_INT >= 31) {
                        r.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_SAMPLERATE)?.toIntOrNull()
                    } else null
                    val format = when {
                        "mpeg" in mime -> "MP3"; "flac" in mime -> "FLAC"; "mp4" in mime || "aac" in mime -> "AAC"
                        "ogg" in mime || "vorbis" in mime -> "OGG"; "opus" in mime -> "OPUS"; "wav" in mime -> "WAV"
                        else -> mime.substringAfter('/').uppercase()
                    }
                    listOfNotNull(format, kbps?.let { "$it kbps" }, hz?.let { String.format(java.util.Locale.US, "%.1f kHz", it / 1000f) }).joinToString(" · ")
                } finally { r.release() }
            }.getOrDefault("")
        }
    }
    return text
}

// ---------- Sleep timer (BitChord's SleepTimerPicker, https://github.com/kushagrasinghx/BitChord, GPLv3) ----------

/** Live "m:ss" until the sleep timer fires, or null when none is running. */
@Composable
fun sleepTimerCountdown(): String? {
    val deadline by com.ghostmikz.ghostly.playback.SleepTimer.deadline.collectAsState()
    val remaining by produceState<Long?>(com.ghostmikz.ghostly.playback.SleepTimer.remainingMs(), deadline) {
        while (deadline != null) {
            value = com.ghostmikz.ghostly.playback.SleepTimer.remainingMs()
            delay(1_000)
        }
        value = null
    }
    return remaining?.let { val s = it / 1000; "%d:%02d".format(java.util.Locale.ROOT, s / 60, s % 60) }
}

/** What the menu row shows next to "Sleep timer". */
@Composable
fun sleepTimerStatus(): String? {
    val afterTrack by com.ghostmikz.ghostly.playback.SleepTimer.afterTrack.collectAsState()
    return sleepTimerCountdown() ?: "After this song".takeIf { afterTrack }
}

private fun sleepDuration(minutes: Int): String =
    if (minutes >= 60) "${minutes / 60} h ${minutes % 60} min" else "$minutes min"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SleepTimerSheet(onDismiss: () -> Unit) {
    val timer = com.ghostmikz.ghostly.playback.SleepTimer
    val chosen by timer.minutes.collectAsState()
    val afterTrack by timer.afterTrack.collectAsState()
    val countdown = sleepTimerCountdown()
    // A running timer no preset matches is a custom one: the row ticks and names it.
    val custom = chosen?.takeIf { it !in timer.PRESETS }
    var pickingCustom by remember { mutableStateOf(false) }
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = GhostlyColors.Card, contentColor = Color.White) {
        if (pickingCustom) {
            var minutes by remember { mutableIntStateOf(custom ?: 90) }
            SleepHeader("Custom", "Pause playback after a while") { pickingCustom = false }
            HorizontalDivider(thickness = 0.5.dp, color = GhostlyColors.CardHigh)
            Text(sleepDuration(minutes), color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.SemiBold,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 24.dp, bottom = 8.dp))
            Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { minutes -= timer.STEP_MINUTES }, enabled = minutes > timer.STEP_MINUTES) { Text("−", color = Color.White, fontSize = 24.sp) }
                ThinBar(timer.fractionOf(minutes), { minutes = timer.minutesAt(it) }, {}, Modifier.weight(1f))
                TextButton(onClick = { minutes += timer.STEP_MINUTES }, enabled = minutes < timer.MAX_MINUTES) { Text("+", color = Color.White, fontSize = 24.sp) }
            }
            Box(Modifier.fillMaxWidth().padding(20.dp).height(50.dp).clip(CircleShape).background(Color.White)
                .bounceClick { timer.start(minutes); onDismiss() }, Alignment.Center) {
                Text("Start timer", color = Color.Black, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            }
        } else {
            SleepHeader("Sleep timer", when {
                countdown != null -> "$countdown until playback pauses"
                afterTrack -> "Pausing when this song ends"
                else -> "Pause playback after a while"
            }, onDismiss)
            HorizontalDivider(thickness = 0.5.dp, color = GhostlyColors.CardHigh)
            // Finishing the song is the one people reach for at the end of a listen, so it leads.
            SleepOption("After this song", afterTrack) { timer.startAfterTrack(); onDismiss() }
            timer.PRESETS.forEach { m ->
                SleepOption(if (m == 60) "1 hour" else "$m minutes", m == chosen) { timer.start(m); onDismiss() }
            }
            SleepOption(custom?.let { "Custom · " + sleepDuration(it) } ?: "Custom", custom != null) { pickingCustom = true }
            if (chosen != null || afterTrack) {
                SleepOption("Turn off timer", false, icon = Icons.Rounded.Close) { timer.cancel(); onDismiss() }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

// ---------- Playback speed (ReChord's and Mochy's) ----------

private val SPEED_PRESETS = listOf(75, 100, 125, 150, 200)

/** "1.25x", "0.8x", "2x". */
fun speedLabel(percent: Int): String =
    (percent / 100.0).toString().trimEnd('0').trimEnd('.') + "x"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaybackSpeedSheet(onDismiss: () -> Unit) {
    val speed by Prefs.playbackSpeed.state.collectAsState()
    val bitPerfect by com.ghostmikz.ghostly.playback.bitperfect.BitPerfectOutput.ready.collectAsState()
    fun set(p: Int) = Prefs.playbackSpeed.set(p.coerceIn(50, 200))
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = GhostlyColors.Card, contentColor = Color.White) {
        SleepHeader("Playback speed",
            if (bitPerfect) "Bit-perfect output always plays at 1x" else "Faster or slower, same pitch", onDismiss)
        HorizontalDivider(thickness = 0.5.dp, color = GhostlyColors.CardHigh)
        Text(speedLabel(speed), color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.SemiBold,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 24.dp, bottom = 8.dp))
        Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = { set(speed - 5) }, enabled = speed > 50) { Text("−", color = Color.White, fontSize = 24.sp) }
            ThinBar((speed - 50) / 150f, { set(50 + (it * 30).roundToInt() * 5) }, {}, Modifier.weight(1f))
            TextButton(onClick = { set(speed + 5) }, enabled = speed < 200) { Text("+", color = Color.White, fontSize = 24.sp) }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SPEED_PRESETS.forEach { p ->
                val on = p == speed
                Box(Modifier.weight(1f).height(40.dp).clip(CircleShape)
                    .background(if (on) Color.White else Color.White.copy(alpha = 0.1f))
                    .bounceClick { set(p) }, Alignment.Center) {
                    Text(speedLabel(p), color = if (on) Color.Black else Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun SleepHeader(title: String, subtitle: String, onBack: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 22.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack) { Icon(Icons.Rounded.ChevronLeft, "Back", tint = Color.White) }
        Column(Modifier.weight(1f)) {
            Text(title, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.3).sp)
            Text(subtitle, color = Color.White.copy(alpha = 0.6f), fontSize = 14.sp)
        }
    }
}

/** A choice row; the tick leads, in the icon column, as a menu marks its choice. */
@Composable
private fun SleepOption(label: String, selected: Boolean, icon: ImageVector? = null, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 22.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(32.dp)) {
            val i = icon ?: if (selected) Icons.Rounded.Check else null
            if (i != null) Icon(i, null, tint = Color.White, modifier = Modifier.size(20.dp))
        }
        Text(label, color = Color.White, fontSize = 17.sp)
    }
}
