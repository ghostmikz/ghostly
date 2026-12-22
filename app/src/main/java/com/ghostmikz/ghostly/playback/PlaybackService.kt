// Parts adapted from BitChord (https://github.com/kushagrasinghx/BitChord), GPLv3.
package com.ghostmikz.ghostly.playback

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.audiofx.AudioEffect
import android.net.ConnectivityManager
import android.net.Network
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.DeviceInfo
import androidx.media3.common.FlagSet
import androidx.media3.common.Format
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.exoplayer.DecoderReuseEvaluation
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.SilenceSkippingAudioProcessor
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaLibraryService.LibraryParams
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import com.ghostmikz.ghostly.BuildConfig
import com.ghostmikz.ghostly.MainActivity
import com.ghostmikz.ghostly.data.BitPerfectMode
import com.ghostmikz.ghostly.data.History
import com.ghostmikz.ghostly.data.MusicRepository
import com.ghostmikz.ghostly.data.OutputPcmMode
import com.ghostmikz.ghostly.data.Playlists
import com.ghostmikz.ghostly.data.Prefs
import com.ghostmikz.ghostly.data.SongKeys
import com.ghostmikz.ghostly.data.stats.ListeningRecorder
import com.ghostmikz.ghostly.data.stats.ListeningStats
import com.ghostmikz.ghostly.data.stats.toListeningSong
import com.ghostmikz.ghostly.lastfm.LastFM
import com.ghostmikz.ghostly.lastfm.ScrobbleManager
import com.ghostmikz.ghostly.lastfm.ScrobbleQueue
import com.ghostmikz.ghostly.lastfm.ScrobbleTrack
import com.ghostmikz.ghostly.playback.bitperfect.BitPerfectAudioSink
import com.ghostmikz.ghostly.playback.bitperfect.BitPerfectOutput
import com.ghostmikz.ghostly.playback.bitperfect.BitPerfectRoutingSink
import com.ghostmikz.ghostly.playback.bitperfect.DacVolume
import com.ghostmikz.ghostly.playback.bitperfect.usb.UsbDirectDevices
import com.ghostmikz.ghostly.ui.ArtCache
import com.ghostmikz.ghostly.ui.toMediaItem
import com.ghostmikz.ghostly.widget.MediaWidget
import com.ghostmikz.ghostly.widget.MediaWidgetSnapshot
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import java.util.WeakHashMap
import java.util.concurrent.CopyOnWriteArraySet
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.guava.future
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Sent by the 4x1 widget's star. */
const val ACTION_TOGGLE_FAVORITE = "com.ghostmikz.ghostly.action.TOGGLE_FAVORITE"

/** Sent by the 4x1 widget's Shuffle. */
const val ACTION_TOGGLE_SHUFFLE = "com.ghostmikz.ghostly.action.TOGGLE_SHUFFLE"

@SuppressLint("UnsafeOptInUsageError")
class PlaybackService : MediaLibraryService() {
    private var session: MediaLibrarySession? = null

    private val autoLibrary by lazy { AutoLibrary(this) }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    /** Null unless Last.fm scrobbling is set up and on. */
    private var scrobbler: ScrobbleManager? = null
    private var recorded = false

    /** The player the session is on; changes at every crossfade handoff. */
    private lateinit var player: ExoPlayer

    /** The standby the next track fades in on. */
    private lateinit var spare: ExoPlayer
    private var crossfade: CrossfadeController? = null
    private val softFade = SoftFade(scope) { crossfade?.isTransitioning() == true }
    private lateinit var playbackListener: Player.Listener

    private val audioManager by lazy { getSystemService(AudioManager::class.java) }

    /** Media3 fixes the sink's encoding when a player is built, so a change rebuilds both. */
    private var configuredFloatOutput = false
    private var outputReconfigureJob: Job? = null

    /** For the Output precision row. */
    private val trackConfigs = WeakHashMap<ExoPlayer, AudioSink.AudioTrackConfig>()

    /** The song each player's decoder is on, for the Audio Pipeline sheet. */
    private val decoding = WeakHashMap<ExoPlayer, String>()

    /** A decoder kept for the next song announces nothing. */
    private val decoders = WeakHashMap<ExoPlayer, String>()
    private val outputDeviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<AudioDeviceInfo>) {
            resumeOnHeadphones(addedDevices)
            onOutputsChanged()
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<AudioDeviceInfo>) {
            removedDevices.forEach { knownOutputs.remove(it.id) }
            onOutputsChanged()
        }

        private fun onOutputsChanged() {
            // Ghostly's USB driver takes the DAC from Android while it plays, so Android sees it go and come
            // back. Re-deciding float on that would rebuild the player that just opened the DAC, over and over.
            if (BitPerfectOutput.holdsDirectUsb(this@PlaybackService)) return
            requestOutputReconfiguration()
        }
    }

    private var knownOutputs = mutableSetOf<Int>()
    private var resumeJob: Job? = null

    /**
     * Not for USB: a paused DAC handed back to Android looks like it being plugged in. Not for the call
     * line (SCO) either, which some earbuds open by themselves.
     */
    private fun resumeOnHeadphones(added: Array<AudioDeviceInfo>) {
        val fresh = added.filter { it.isSink && knownOutputs.add(it.id) }
        if (!Prefs.resumeOnHeadphones.value || fresh.none { it.type in HEADPHONE_TYPES }) return
        resumeJob?.cancel()
        resumeJob = scope.launch {
            // Give Android a moment to move the sound over, so it never starts on the speaker.
            delay(800)
            val sessionPlayer = session?.player ?: return@launch
            if (!sessionPlayer.isPlaying && sessionPlayer.mediaItemCount > 0 &&
                sessionPlayer.playbackState != Player.STATE_ENDED
            ) {
                if (sessionPlayer.playbackState == Player.STATE_IDLE) sessionPlayer.prepare()
                sessionPlayer.play()
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        Prefs.init(this)
        History.init(this)
        Playlists.init(this)
        SongKeys.init(this)
        ListeningStats.init(this)
        ScrobbleQueue.init(this)
        ArtCache.sizeFor(this)

        // The session's player, and a standby the next track fades in on (see CrossfadeController). They
        // share one audio session, so the system equalizer doesn't jump at a handoff.
        configuredFloatOutput = shouldEnableFloatOutput()
        player = buildPlayer(owns = true)
        spare = buildPlayer(owns = false)
        spare.setAudioSessionId(player.audioSessionId)

        playbackListener = object : Player.Listener {
            override fun onMediaItemTransition(item: MediaItem?, reason: Int) {
                // The queue moving on by itself is the moment the song finished. REPEAT counts too, or the timer
                // never fires with repeat-one on.
                val ended =
                    reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO ||
                        reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT
                // Needed even when the id doesn't change: repeat-one plays the same song again, and that is a
                // second play.
                ListeningRecorder.onStopped()
                if (ended && SleepTimer.afterTrack.value) {
                    player.pause()
                    SleepTimer.cancel()
                }
                scrobbler?.onSongStop()
                if (player.isPlaying) {
                    scrobbler?.onSongStart(item?.toScrobbleTrack(), player.duration.takeIf { it > 0 })
                }
                recorded = false
                if (player.isPlaying) record(item)
                publishWidgetState()
                QueueStore.save(this@PlaybackService, player)
                keepPlaying()
            }

            override fun onPlaybackStateChanged(state: Int) {
                // The queue just ends on the last song, with no transition to catch.
                if (state == Player.STATE_ENDED && SleepTimer.afterTrack.value) SleepTimer.cancel()
            }

            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                // The crossfade holds the outgoing track at its end; that is not a pause.
                if (!playWhenReady && reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM &&
                    crossfade?.isTransitioning() == true
                ) {
                    return
                }
                publishWidgetState(playing = playWhenReady)
                if (!playWhenReady) QueueStore.save(this@PlaybackService, player)
            }

            override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) = publishWidgetState()

            override fun onRepeatModeChanged(repeatMode: Int) = keepPlaying()

            override fun onTimelineChanged(timeline: Timeline, reason: Int) {
                if (reason == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) {
                    publishWidgetState()
                    QueueStore.save(this@PlaybackService, player)
                }
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (!isPlaying) ListeningRecorder.onPaused()
                scrobbler?.onPlayerStateChanged(
                    isPlaying,
                    player.currentMediaItem?.toScrobbleTrack(),
                    player.duration.takeIf { it > 0 },
                )
                if (isPlaying) record(player.currentMediaItem)
            }

            private fun record(item: MediaItem?) {
                if (recorded) return
                item?.mediaId?.toLongOrNull()?.let {
                    History.touch(it)
                    recorded = true
                }
            }
        }
        player.addListener(playbackListener)
        scope.launch { Prefs.keepPlaying.state.collect { if (it) keepPlaying() } }

        scope.launch {
            SleepTimer.deadline.collectLatest { deadline ->
                if (deadline == null) return@collectLatest
                val remaining = deadline - SystemClock.elapsedRealtime()
                if (remaining > 0) delay(remaining)
                player.pause()
                SleepTimer.cancel()
            }
        }

        // The recorder counts wall-clock time between ticks, so only tick while audio is coming out.
        scope.launch {
            while (true) {
                delay(ListeningRecorder.SAMPLE_MS)
                if (player.isPlaying) {
                    player.currentMediaItem?.toListeningSong()?.let { ListeningRecorder.onSample(it, player.duration) }
                }
            }
        }

        // Last.fm is set up and torn down as the settings change.
        scope.launch {
            combine(
                listOf<Flow<Any>>(
                    Prefs.lastfmEnabled.state,
                    Prefs.scrobbleOn.state,
                    Prefs.nowPlayingOn.state,
                    Prefs.lastfmPrimaryArtistOnly.state,
                    Prefs.lastfmUser,
                    Prefs.scrobbleMinDuration.state,
                    Prefs.scrobbleDelayPercent.state,
                    Prefs.scrobbleDelaySeconds.state,
                ),
            ) { it.toList() }.collectLatest {
                val sessionKey = LastFM.sessionKey
                val shouldEnable = Prefs.lastfmEnabled.value && Prefs.scrobbleOn.value &&
                    !sessionKey.isNullOrBlank() && Prefs.lastfmAvailable
                if (!shouldEnable) {
                    scrobbler?.destroy()
                    scrobbler = null
                    return@collectLatest
                }
                LastFM.configure(
                    endpoint = LastFM.DEFAULT_API_ENDPOINT,
                    apiKey = BuildConfig.LASTFM_API_KEY,
                    secret = BuildConfig.LASTFM_SECRET,
                    sessionKey = sessionKey,
                )
                val fresh = scrobbler == null
                val manager = scrobbler ?: ScrobbleManager(scope).also { scrobbler = it }
                manager.minSongDuration = Prefs.scrobbleMinDuration.value
                manager.scrobbleDelayPercent = Prefs.scrobbleDelayPercent.value
                manager.scrobbleDelaySeconds = Prefs.scrobbleDelaySeconds.value
                manager.useNowPlaying = Prefs.nowPlayingOn.value
                manager.usePrimaryArtistOnly = Prefs.lastfmPrimaryArtistOnly.value
                // An existing scrobbler is already timing this song, and restarting it would delay or repeat the
                // scrobble.
                if (fresh && player.isPlaying) {
                    manager.onPlayerStateChanged(
                        true,
                        player.currentMediaItem?.toScrobbleTrack(),
                        player.duration.takeIf { it > 0 },
                    )
                }
                // Scrobbles saved while offline or signed out go now.
                if (fresh) flushScrobbles()
            }
        }

        runCatching {
            getSystemService(ConnectivityManager::class.java)?.registerDefaultNetworkCallback(networkCallback)
        }

        scope.launch {
            Prefs.skipSilence.collect {
                player.skipSilenceEnabled = it
                spare.skipSilenceEnabled = it
            }
        }
        scope.launch {
            Prefs.playbackSpeed.state.collect {
                val speed = it / 100f
                player.setPlaybackSpeed(speed)
                spare.setPlaybackSpeed(speed)
            }
        }
        observeOutputSettings()

        // Lets the phone's equalizer attach to our audio.
        audioSessionId = player.audioSessionId
        sendBroadcast(
            Intent(AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION)
                .putExtra(AudioEffect.EXTRA_AUDIO_SESSION, player.audioSessionId)
                .putExtra(AudioEffect.EXTRA_PACKAGE_NAME, packageName)
                .putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC),
        )

        val openApp = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val fader = newCrossfade()
        session = MediaLibrarySession.Builder(this, SessionPlayer(player, fader, softFade), LibraryCallback())
            .setSessionActivity(openApp)
            .build()

        applyOutputRoute()

        // A widget tap after the process died binds a fresh service, which needs the last queue.
        scope.launch {
            QueueStore.restore(this@PlaybackService, player)
            publishWidgetState()
        }
        scope.launch {
            QueueShuffle.enabled.collect {
                publishWidgetState()
                QueueStore.save(this@PlaybackService, player)
            }
        }
        scope.launch { History.favorites.collect { publishWidgetState() } }
    }

    private var keepPlayingJob: Job? = null

    /**
     * Once the queue's last song is on, the next album goes on the end, so it follows gapless or
     * crossfaded like any other. Added as AUTOPLAY, which shuffle and "Play next" leave at the tail.
     */
    private fun keepPlaying() {
        if (!Prefs.keepPlaying.value) return
        val activePlayer = player
        if (activePlayer.repeatMode != Player.REPEAT_MODE_OFF || activePlayer.mediaItemCount == 0 ||
            activePlayer.currentMediaItemIndex < activePlayer.mediaItemCount - 1
        ) {
            return
        }
        val id = activePlayer.currentMediaItem?.mediaId ?: return
        val songId = id.toLongOrNull() ?: return
        // A newer call wins; the older one would find the queue moved on anyway.
        keepPlayingJob?.cancel()
        keepPlayingJob = scope.launch {
            val library = runCatching {
                withContext(Dispatchers.IO) {
                    MusicRepository.load(this@PlaybackService, Prefs.filterNonMusic.value)
                }
            }.getOrNull() ?: return@launch
            val next = KeepPlaying.nextAlbum(songId, library)
            val now = player
            // The listener may have moved on, or added songs, while the library was read.
            if (next.isEmpty() || !Prefs.keepPlaying.value || now.repeatMode != Player.REPEAT_MODE_OFF ||
                now.currentMediaItem?.mediaId != id ||
                now.currentMediaItemIndex < now.mediaItemCount - 1
            ) {
                return@launch
            }
            now.addMediaItems(next.map { it.toMediaItem().asQueueEntry(QueueTier.AUTOPLAY) })
        }
    }

    /** Sends the scrobbles waiting in [com.ghostmikz.ghostly.lastfm.ScrobbleQueue]. */
    private fun flushScrobbles() {
        if (scrobbler == null || ScrobbleQueue.waiting.value.isEmpty()) return
        scope.launch { ScrobbleQueue.flush() }
    }

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            scope.launch { flushScrobbles() }
        }
    }

    private fun buildPlayer(owns: Boolean): ExoPlayer {
        var self: ExoPlayer? = null
        // The sink is configured on the playback thread; the facts are kept on the main one.
        val onDecoded: (Format) -> Unit = { format ->
            scope.launch {
                val id = self?.let { decoding[it] } ?: return@launch
                val pcm = format.sampleMimeType == MimeTypes.AUDIO_RAW
                PipelineStatus.update(id) {
                    it.copy(
                        decodedEncoding = format.pcmEncoding.takeIf { pcm },
                        decodedRateHz = format.sampleRate.takeIf { pcm && it > 0 },
                    )
                }
            }
        }
        return ExoPlayer.Builder(this, renderers(onDecoded))
            .setAudioAttributes(AUDIO_ATTRIBUTES, owns)
            .setHandleAudioBecomingNoisy(owns)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()
            .also { built ->
                self = built
                built.addAnalyticsListener(object : AnalyticsListener {
                    override fun onAudioTrackInitialized(
                        eventTime: AnalyticsListener.EventTime,
                        audioTrackConfig: AudioSink.AudioTrackConfig,
                    ) {
                        trackConfigs[built] = audioTrackConfig
                        if (built === player) publishOutputStatus()
                    }

                    override fun onAudioInputFormatChanged(
                        eventTime: AnalyticsListener.EventTime,
                        format: Format,
                        decoderReuseEvaluation: DecoderReuseEvaluation?,
                    ) {
                        val id = mediaIdOf(eventTime) ?: return
                        decoding[built] = id
                        val decoder = decoders[built]
                        with(PipelineStatus) {
                            update(id) { it.withInput(format).copy(decoderName = it.decoderName ?: decoder) }
                        }
                    }

                    override fun onAudioDecoderInitialized(
                        eventTime: AnalyticsListener.EventTime,
                        decoderName: String,
                        initializedTimestampMs: Long,
                        initializationDurationMs: Long,
                    ) {
                        decoders[built] = decoderName
                        val id = mediaIdOf(eventTime) ?: return
                        PipelineStatus.update(id) { it.copy(decoderName = decoderName) }
                    }
                })
            }
    }

    /**
     * With gapless playback the next track is opened while this one still plays, so an event names its
     * own item.
     */
    private fun mediaIdOf(eventTime: AnalyticsListener.EventTime): String? =
        eventTime.timeline.takeUnless { it.isEmpty || eventTime.windowIndex >= it.windowCount }
            ?.getWindow(eventTime.windowIndex, Timeline.Window())?.mediaItem?.mediaId

    private fun newCrossfade(): CrossfadeController {
        val fader = CrossfadeController(scope, { player }, { spare }, ::adoptPlayer).also { it.start() }
        // A shuffle toggled as the next track becomes imminent keeps that track in place.
        QueueShuffle.isCrossfadeTransitioning = fader::isTransitioning
        crossfade = fader
        return fader
    }

    /**
     * Float output only where [shouldEnableFloatOutput] allows it, and in front of it the bit-perfect
     * sink, which takes the tracks the exclusive output can carry unchanged.
     */
    private fun renderers(onDecoded: (Format) -> Unit) = object : DefaultRenderersFactory(this) {
        init {
            // Float is the only encoding Media3 will open that carries a 24-bit sample intact.
            setEnableAudioFloatOutput(configuredFloatOutput)
            // Samsung's FLAC decoder breaks timestamps with float; see
            // [AudioOutputPolicy.isUnsafeFloatFlacDecoder].
            setMediaCodecSelector { mimeType, requiresSecureDecoder, requiresTunnelingDecoder ->
                val selector = if (mimeType ==
                    MimeTypes.AUDIO_FLAC
                ) {
                    MediaCodecSelector.PREFER_SOFTWARE
                } else {
                    MediaCodecSelector.DEFAULT
                }
                val candidates = selector.getDecoderInfos(mimeType, requiresSecureDecoder, requiresTunnelingDecoder)
                if (mimeType == MimeTypes.AUDIO_FLAC) {
                    candidates.filterNot { AudioOutputPolicy.isUnsafeFloatFlacDecoder(it.name) }
                } else {
                    candidates
                }
            }
        }

        override fun buildAudioSink(
            context: Context,
            enableFloatOutput: Boolean,
            enableAudioTrackPlaybackParams: Boolean,
        ): AudioSink {
            val normal = DefaultAudioSink.Builder(context)
                .setEnableFloatOutput(enableFloatOutput)
                // Media3's float branch drops Sonic, so the AudioTrack changes the speed itself. Silence skipping
                // is dropped too, and has no such way around it.
                .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams || enableFloatOutput)
                .setAudioProcessorChain(
                    DefaultAudioSink.DefaultAudioProcessorChain(
                        emptyArray<AudioProcessor>(),
                        SilenceSkippingAudioProcessor(
                            MIN_SILENCE_US,
                            SilenceSkippingAudioProcessor.DEFAULT_SILENCE_RETENTION_RATIO,
                            SilenceSkippingAudioProcessor.DEFAULT_MAX_SILENCE_TO_KEEP_DURATION_US,
                            SilenceSkippingAudioProcessor.DEFAULT_MIN_VOLUME_TO_KEEP_PERCENTAGE,
                            SilenceSkippingAudioProcessor.DEFAULT_SILENCE_THRESHOLD_LEVEL,
                        ),
                        SonicAudioProcessor(),
                    ),
                )
                .build()
            return SpectrumTapSink(
                BitPerfectRoutingSink(normal, BitPerfectAudioSink(BitPerfectOutput.forContext(context))),
                onDecoded,
            )
        }
    }

    /** A USB DAC when preferred and attached, else Android's choice. */
    private fun activeOutputDevice(): AudioDeviceInfo? {
        val manager = audioManager ?: return null
        return AudioRoute.usbOutput(manager).takeIf { Prefs.preferUsbDac.value } ?: AudioRoute.systemDefault(manager)
    }

    private fun shouldEnableFloatOutput(): Boolean {
        val device = activeOutputDevice()
        val kind = device?.let { AudioRoute.kindOf(it.type) } ?: AudioRoute.Kind.PHONE
        return AudioOutputPolicy.shouldUseFloatOutput(Prefs.outputPcmMode.value, kind, AudioRoute.takesFloat(device))
    }

    /** Uses Android's public routing API, so Android still opens only the formats the DAC advertises. */
    private fun applyOutputRoute() {
        val manager = audioManager ?: return
        val preferred = AudioRoute.usbOutput(manager).takeIf { Prefs.preferUsbDac.value }
        player.setPreferredAudioDevice(preferred)
        spare.setPreferredAudioDevice(preferred)
        publishOutputStatus()
    }

    private fun publishOutputStatus() {
        val device = activeOutputDevice()
        val config = trackConfigs[player]
        val requested = Prefs.outputPcmMode.value
        OutputStatus.update {
            OutputStatus.Snapshot(
                deviceName = AudioRoute.label(device),
                isUsb = device?.let { output -> AudioRoute.kindOf(output.type) } == AudioRoute.Kind.USB,
                sampleRateHz = config?.sampleRate,
                encoding = config?.encoding,
                requested = requested,
                floatFallback = requested == OutputPcmMode.FLOAT_32 && !configuredFloatOutput,
                route = device?.let { output -> AudioRoute.kindOf(output.type) } ?: AudioRoute.Kind.PHONE,
            )
        }
    }

    private fun requestOutputReconfiguration(rebuild: Boolean = false) {
        outputReconfigureJob?.cancel()
        outputReconfigureJob = scope.launch {
            // Replacing the players during a blend would cut one half of it.
            while (crossfade?.isTransitioning() == true) delay(50)
            val requestedFloat = shouldEnableFloatOutput()
            if (requestedFloat == configuredFloatOutput && !rebuild) {
                applyOutputRoute()
            } else {
                rebuildPlayersForOutput(requestedFloat)
            }
        }
    }

    /**
     * Rebuilds the players without restarting the service. The old AudioTrack is released only after
     * the session points at the new player.
     */
    private fun rebuildPlayersForOutput(enableFloat: Boolean) {
        softFade.release()
        val oldActive = player
        val oldSpare = spare
        val items = List(oldActive.mediaItemCount) { oldActive.getMediaItemAt(it) }
        val index = oldActive.currentMediaItemIndex.takeIf { it != C.INDEX_UNSET } ?: 0
        val position = oldActive.currentPosition.coerceAtLeast(0L)
        val playWhenReady = oldActive.playWhenReady
        val repeatMode = oldActive.repeatMode
        val oldSessionId = oldActive.audioSessionId

        oldActive.playWhenReady = false
        crossfade?.release()
        oldActive.removeListener(playbackListener)

        configuredFloatOutput = enableFloat
        val newActive = buildPlayer(owns = true)
        val newSpare = buildPlayer(owns = false)
        newSpare.setAudioSessionId(newActive.audioSessionId)
        player = newActive
        spare = newSpare
        newActive.skipSilenceEnabled = Prefs.skipSilence.value
        newSpare.skipSilenceEnabled = Prefs.skipSilence.value
        newActive.setPlaybackSpeed(Prefs.playbackSpeed.value / 100f)
        newSpare.setPlaybackSpeed(Prefs.playbackSpeed.value / 100f)
        newActive.repeatMode = repeatMode
        if (items.isNotEmpty()) newActive.setMediaItems(items, index.coerceIn(items.indices), position)
        newActive.addListener(playbackListener)

        val fader = newCrossfade()
        session?.player = SessionPlayer(newActive, fader, softFade)
        applyOutputRoute()
        if (items.isNotEmpty()) newActive.prepare()
        newActive.playWhenReady = playWhenReady

        oldActive.release()
        oldSpare.release()
        // Moves the phone's equalizer to the new audio session.
        sendBroadcast(
            Intent(AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION)
                .putExtra(AudioEffect.EXTRA_AUDIO_SESSION, oldSessionId)
                .putExtra(AudioEffect.EXTRA_PACKAGE_NAME, packageName),
        )
        audioSessionId = newActive.audioSessionId
        sendBroadcast(
            Intent(AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION)
                .putExtra(AudioEffect.EXTRA_AUDIO_SESSION, newActive.audioSessionId)
                .putExtra(AudioEffect.EXTRA_PACKAGE_NAME, packageName)
                .putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC),
        )
    }

    private fun observeOutputSettings() {
        // Registering reports every existing output as "added"; only later ones are new.
        knownOutputs =
            audioManager?.getDevices(AudioManager.GET_DEVICES_OUTPUTS)?.map { it.id }?.toMutableSet() ?: mutableSetOf()
        audioManager?.registerAudioDeviceCallback(outputDeviceCallback, null)
        scope.launch { Prefs.preferUsbDac.state.drop(1).collect { requestOutputReconfiguration() } }
        scope.launch { Prefs.outputPcmMode.state.drop(1).collect { requestOutputReconfiguration() } }
        // Direct USB needs Android's permission to the DAC. An answer, an attach or a detach all send the
        // playing track back to be re-routed.
        UsbDirectDevices.init(this)
        BitPerfectOutput.watch(this)
        // Android can't say "becoming noisy" for a DAC it wasn't driving, so unplugging one pauses here.
        BitPerfectOutput.onDirectDacLost = { scope.launch { player.pause() } }
        scope.launch {
            var available = false
            DacVolume.level.collect { level ->
                val now = level != null
                (session?.player as? SessionPlayer)?.onDacVolumeChanged(routeChanged = now != available)
                available = now
            }
        }
        UsbDirectDevices.onChanged = {
            BitPerfectOutput.refreshReady(this)
            scope.launch {
                if (Prefs.bitPerfectMode.value == BitPerfectMode.USB_DIRECT) {
                    UsbDirectDevices.requestPermission(this@PlaybackService)
                    requestOutputReconfiguration(rebuild = true)
                }
            }
        }
        scope.launch {
            // The sinks decide per format, so the playing track only moves on or off the exclusive output when
            // its sink is configured again.
            Prefs.bitPerfectMode.state.collect { mode ->
                BitPerfectOutput.refreshReady(this@PlaybackService)
                if (mode == BitPerfectMode.USB_DIRECT) UsbDirectDevices.requestPermission(this@PlaybackService)
            }
        }
        scope.launch { Prefs.bitPerfectMode.state.drop(1).collect { requestOutputReconfiguration(rebuild = true) } }
        scope.launch {
            Prefs.usbAllowFixedVolume.state.drop(1).collect {
                if (Prefs.bitPerfectMode.value ==
                    BitPerfectMode.USB_DIRECT
                ) {
                    requestOutputReconfiguration(rebuild = true)
                }
            }
        }
        scope.launch {
            Prefs.convertForLimitedDac.state.drop(1).collect {
                if (Prefs.bitPerfectMode.value != BitPerfectMode.OFF) requestOutputReconfiguration(rebuild = true)
            }
        }
    }

    private fun setSessionOwner(target: ExoPlayer, owns: Boolean) {
        target.setAudioAttributes(AUDIO_ATTRIBUTES, owns)
        target.setHandleAudioBecomingNoisy(owns)
    }

    /**
     * Halfway through a crossfade the session moves to the player the new track is on. That player
     * started the track as its own first item, so no transition is reported; the listener is told by
     * hand, or history, scrobbling, Replay and the sleep timer would all miss it.
     */
    private fun adoptPlayer(outgoing: ExoPlayer, incoming: ExoPlayer) {
        setSessionOwner(outgoing, owns = false)
        setSessionOwner(incoming, owns = true)
        outgoing.removeListener(playbackListener)
        player = incoming
        spare = outgoing
        incoming.addListener(playbackListener)
        crossfade?.let { session?.player = SessionPlayer(incoming, it, softFade) }
        publishOutputStatus()
        playbackListener.onMediaItemTransition(incoming.currentMediaItem, Player.MEDIA_ITEM_TRANSITION_REASON_AUTO)
        playbackListener.onIsPlayingChanged(incoming.isPlaying)
    }

    /**
     * What controllers talk to: the session's player, with every user skip first ending any crossfade
     * in progress.
     */
    private class SessionPlayer(
        player: Player,
        private val crossfade: CrossfadeController,
        private val fade: SoftFade,
    ) : ForwardingPlayer(player) {
        private val listeners = CopyOnWriteArraySet<Player.Listener>()

        override fun addListener(listener: Player.Listener) {
            listeners += listener
            super.addListener(listener)
        }

        override fun removeListener(listener: Player.Listener) {
            listeners -= listener
            super.removeListener(listener)
        }

        // A DAC on direct USB is a remote device as far as Android's volume keys are concerned, since the
        // music stream no longer reaches it.
        private val dac: Boolean get() = DacVolume.level.value != null

        private fun dacVolume(): Int = ((DacVolume.level.value ?: 0f) * 100).roundToInt()

        override fun getAvailableCommands(): Player.Commands = if (dac) {
            super.getAvailableCommands().buildUpon().addAll(*DEVICE_VOLUME_COMMANDS).build()
        } else {
            super.getAvailableCommands()
        }

        override fun isCommandAvailable(command: Int): Boolean =
            (dac && command in DEVICE_VOLUME_COMMANDS) || super.isCommandAvailable(command)

        /** [routeChanged] is true when the DAC volume came or went, rather than moved. */
        fun onDacVolumeChanged(routeChanged: Boolean) {
            if (routeChanged) {
                val commands = availableCommands
                listeners.forEach { it.onAvailableCommandsChanged(commands) }
                announce(Player.EVENT_AVAILABLE_COMMANDS_CHANGED)
                val info = deviceInfo
                listeners.forEach { it.onDeviceInfoChanged(info) }
                announce(Player.EVENT_DEVICE_INFO_CHANGED)
            }
            val volume = deviceVolume
            val muted = isDeviceMuted
            listeners.forEach { it.onDeviceVolumeChanged(volume, muted) }
            announce(Player.EVENT_DEVICE_VOLUME_CHANGED)
        }

        private fun announce(event: Int) {
            val events = Player.Events(FlagSet.Builder().add(event).build())
            listeners.forEach { it.onEvents(this, events) }
        }

        override fun getDeviceInfo(): DeviceInfo = if (dac) DAC_DEVICE else super.getDeviceInfo()

        override fun getDeviceVolume(): Int = if (dac) dacVolume() else super.getDeviceVolume()

        override fun isDeviceMuted(): Boolean = if (dac) false else super.isDeviceMuted()

        override fun setDeviceVolume(volume: Int, flags: Int) {
            if (dac) DacVolume.set(volume / 100f) else super.setDeviceVolume(volume, flags)
        }

        @Deprecated("Deprecated in Java")
        @Suppress("DEPRECATION")
        override fun setDeviceVolume(volume: Int) {
            if (dac) DacVolume.set(volume / 100f) else super.setDeviceVolume(volume)
        }

        override fun increaseDeviceVolume(flags: Int) {
            if (dac) DacVolume.step(+1) else super.increaseDeviceVolume(flags)
        }

        @Deprecated("Deprecated in Java")
        @Suppress("DEPRECATION")
        override fun increaseDeviceVolume() {
            if (dac) DacVolume.step(+1) else super.increaseDeviceVolume()
        }

        override fun decreaseDeviceVolume(flags: Int) {
            if (dac) DacVolume.step(-1) else super.decreaseDeviceVolume(flags)
        }

        @Deprecated("Deprecated in Java")
        @Suppress("DEPRECATION")
        override fun decreaseDeviceVolume() {
            if (dac) DacVolume.step(-1) else super.decreaseDeviceVolume()
        }

        override fun setDeviceMuted(muted: Boolean, flags: Int) {
            if (!dac) super.setDeviceMuted(muted, flags)
        }

        // Shuffle is a queue edit, so a car, Bluetooth or the notification gets the same toggle as the
        // app's button.
        override fun setShuffleModeEnabled(shuffleModeEnabled: Boolean) {
            if (shuffleModeEnabled != QueueShuffle.enabled.value) QueueShuffle.toggle(this)
        }

        override fun getShuffleModeEnabled(): Boolean = QueueShuffle.enabled.value

        override fun play() {
            fade.play(wrappedPlayer) { super.play() }
        }

        override fun pause() {
            fade.pause(wrappedPlayer) { super.pause() }
        }

        override fun setPlayWhenReady(playWhenReady: Boolean) {
            if (playWhenReady) play() else pause()
        }

        override fun seekTo(mediaItemIndex: Int, positionMs: Long) {
            crossfade.onSkipRequested()
            // A seek inside the song is no skip: no fade.
            if (mediaItemIndex == currentMediaItemIndex) return super.seekTo(mediaItemIndex, positionMs)
            fade.skip(wrappedPlayer) { super.seekTo(mediaItemIndex, positionMs) }
        }

        override fun seekToPreviousMediaItem() {
            crossfade.onSkipRequested()
            fade.skip(wrappedPlayer) { super.seekToPreviousMediaItem() }
        }

        override fun seekToPrevious() {
            crossfade.onSkipRequested()
            fade.skip(wrappedPlayer) { super.seekToPrevious() }
        }

        override fun seekToNextMediaItem() {
            crossfade.onSkipRequested()
            fade.skip(wrappedPlayer) { super.seekToNextMediaItem() }
        }

        override fun seekToNext() {
            crossfade.onSkipRequested()
            fade.skip(wrappedPlayer) { super.seekToNext() }
        }
    }

    /** The widget's commands, and the browse, search and play requests Android Auto sends. */
    private inner class LibraryCallback : MediaLibrarySession.Callback {
        override fun onConnect(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
        ): MediaSession.ConnectionResult {
            // Like and Shuffle are the app's own; other apps get the standard commands only.
            val own = controller.packageName == packageName
            // See [BrowseAccess].
            val base = if (BrowseAccess.mayBrowse(this@PlaybackService, controller)) {
                MediaSession.ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS
            } else {
                MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS
            }
            val commands = base.buildUpon().apply {
                if (own) {
                    add(SessionCommand(ACTION_TOGGLE_FAVORITE, Bundle.EMPTY))
                    add(SessionCommand(ACTION_TOGGLE_SHUFFLE, Bundle.EMPTY))
                }
            }.build()
            return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                .setAvailableSessionCommands(commands)
                .build()
        }

        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle,
        ): ListenableFuture<SessionResult> {
            val player = session.player
            when (customCommand.customAction) {
                ACTION_TOGGLE_FAVORITE -> player.currentMediaItem?.mediaId?.toLongOrNull()?.let {
                    Playlists.toggleLike(it)
                }

                ACTION_TOGGLE_SHUFFLE -> QueueShuffle.toggle(player)

                else -> return Futures.immediateFuture(SessionResult(SessionError.ERROR_NOT_SUPPORTED))
            }
            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
        }

        /** Play pressed on headphones, a car or the system's media card after the app was closed. */
        override fun onPlaybackResumption(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            isForPlayback: Boolean,
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> = scope.future {
            val player = mediaSession.player
            if (player.mediaItemCount > 0) {
                // The service's own restore got there first.
                return@future MediaSession.MediaItemsWithStartPosition(
                    List(player.mediaItemCount) { player.getMediaItemAt(it) },
                    player.currentMediaItemIndex.coerceAtLeast(0),
                    player.currentPosition.coerceAtLeast(0),
                )
            }
            val saved = QueueStore.load(this@PlaybackService)
                ?: throw UnsupportedOperationException("Nothing to resume")
            if (isForPlayback) {
                QueueShuffle.setEnabled(saved.shuffle)
                player.repeatMode = saved.repeat
            }
            MediaSession.MediaItemsWithStartPosition(saved.items, saved.index, saved.positionMs)
        }

        override fun onGetLibraryRoot(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<MediaItem>> {
            val (root, rootParams) = autoLibrary.rootItem(params)
            return Futures.immediateFuture(LibraryResult.ofItem(root, rootParams))
        }

        override fun onGetChildren(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            parentId: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = scope.future(Dispatchers.IO) {
            val (items, returnParams) = autoLibrary.children(parentId, page, pageSize)
            LibraryResult.ofItemList(ImmutableList.copyOf(items), returnParams)
        }

        override fun onGetItem(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            mediaId: String,
        ): ListenableFuture<LibraryResult<MediaItem>> = scope.future(Dispatchers.IO) {
            autoLibrary.item(mediaId)?.let { LibraryResult.ofItem(it, null) }
                ?: LibraryResult.ofError(SessionError.ERROR_BAD_VALUE)
        }

        override fun onSearch(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            query: String,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<Void>> = scope.future(Dispatchers.IO) {
            val count = autoLibrary.search(query).size
            session.notifySearchResultChanged(browser, query, count, params)
            LibraryResult.ofVoid(params)
        }

        override fun onGetSearchResult(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            query: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = scope.future(Dispatchers.IO) {
            val all = autoLibrary.search(query)
            val from = (page.coerceAtLeast(0) * pageSize.coerceAtLeast(1)).coerceAtMost(all.size)
            val to = (from + pageSize.coerceAtLeast(1)).coerceAtMost(all.size)
            LibraryResult.ofItemList(ImmutableList.copyOf(all.subList(from, to)), params)
        }

        override fun onSetMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: List<MediaItem>,
            startIndex: Int,
            startPositionMs: Long,
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> = scope.future(Dispatchers.IO) {
            val (resolved, start) = autoLibrary.resolve(mediaItems, startIndex)
            // Played from a car or a voice command: a fresh list, so shuffle starts off.
            if (resolved !== mediaItems) QueueShuffle.setEnabled(false)
            MediaSession.MediaItemsWithStartPosition(
                ImmutableList.copyOf(resolved),
                start,
                if (resolved === mediaItems) startPositionMs.coerceAtLeast(0L) else 0L,
            )
        }

        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: List<MediaItem>,
        ): ListenableFuture<List<MediaItem>> = scope.future(Dispatchers.IO) {
            // Items that already carry their file and queue tag stay as they are.
            mediaItems.mapNotNull { autoLibrary.resolveOne(it) }
        }
    }

    private fun publishWidgetState(playing: Boolean? = null) {
        val player = session?.player ?: return
        val item = player.currentMediaItem
        if (item == null) {
            if (player.mediaItemCount == 0 && MediaWidgetSnapshot.load(this).hasTrack) return
            MediaWidgetSnapshot.save(this, MediaWidgetSnapshot.EMPTY)
            MediaWidget.refresh(this)
            return
        }
        val id = item.mediaId
        val albumId = item.mediaMetadata.artworkUri?.lastPathSegment
        val snapshot = MediaWidgetSnapshot(
            mediaId = id,
            title = item.mediaMetadata.title?.toString().orEmpty(),
            artist = item.mediaMetadata.artist?.toString().orEmpty(),
            artworkUrl = albumId?.let { "$id:$it" },
            // playWhenReady, not isPlaying; see MediaWidgetSnapshot.isPlaying.
            isPlaying = playing ?: player.playWhenReady,
            hasPrevious = player.hasPreviousMediaItem(),
            hasNext = player.hasNextMediaItem(),
            isLiked = id.toLongOrNull()?.let { it in History.favorites.value } ?: false,
            canLike = id.toLongOrNull() != null,
            shuffleEnabled = QueueShuffle.enabled.value,
        )
        MediaWidgetSnapshot.save(this, snapshot)
        MediaWidget.refresh(this)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = session?.player
        player?.let { QueueStore.save(this, it) }
        // "Stop music on close from recents", or nothing is playing anyway.
        if (player == null || Prefs.stopOnClose.value || !player.playWhenReady || player.mediaItemCount == 0) {
            // Straight to the player: closing doesn't wait for a fade.
            softFade.release()
            if (this::player.isInitialized) this.player.pause()
            stopSelf()
        }
    }

    companion object {
        /** For opening the system equalizer from Settings. */
        @Volatile var audioSessionId: Int = 0

        /** Media3's default of 100ms eats the breaths and rests inside a song. */
        private const val MIN_SILENCE_US = 1_000_000L

        private val HEADPHONE_TYPES = buildSet {
            add(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP)
            add(AudioDeviceInfo.TYPE_WIRED_HEADPHONES)
            add(AudioDeviceInfo.TYPE_WIRED_HEADSET)
            if (Build.VERSION.SDK_INT >= 31) {
                add(AudioDeviceInfo.TYPE_BLE_HEADSET)
                add(AudioDeviceInfo.TYPE_BLE_SPEAKER)
            }
        }

        private val DAC_DEVICE: DeviceInfo = DeviceInfo.Builder(DeviceInfo.PLAYBACK_TYPE_REMOTE)
            .setMinVolume(0)
            .setMaxVolume(100)
            .build()

        private val DEVICE_VOLUME_COMMANDS = intArrayOf(
            Player.COMMAND_GET_DEVICE_VOLUME,
            Player.COMMAND_SET_DEVICE_VOLUME,
            Player.COMMAND_SET_DEVICE_VOLUME_WITH_FLAGS,
            Player.COMMAND_ADJUST_DEVICE_VOLUME,
            Player.COMMAND_ADJUST_DEVICE_VOLUME_WITH_FLAGS,
        )

        private val AUDIO_ATTRIBUTES = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()
    }

    override fun onDestroy() {
        runCatching { getSystemService(ConnectivityManager::class.java)?.unregisterNetworkCallback(networkCallback) }
        outputReconfigureJob?.cancel()
        audioManager?.unregisterAudioDeviceCallback(outputDeviceCallback)
        UsbDirectDevices.onChanged = null
        BitPerfectOutput.onDirectDacLost = null
        softFade.release()
        crossfade?.release()
        crossfade = null
        scrobbler?.destroy()
        scrobbler = null
        scope.cancel()
        ListeningRecorder.onStopped()
        session?.player?.let { QueueStore.save(this, it) }
        publishWidgetState(playing = false)
        // Tells the system equalizer this audio session is gone.
        sendBroadcast(
            Intent(AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION)
                .putExtra(AudioEffect.EXTRA_AUDIO_SESSION, audioSessionId)
                .putExtra(AudioEffect.EXTRA_PACKAGE_NAME, packageName),
        )
        session?.run {
            player.release()
            release()
        }
        spare.release()
        session = null
        super.onDestroy()
    }

    private fun MediaItem.toScrobbleTrack(): ScrobbleTrack? {
        val metadata = mediaMetadata
        val title = metadata.title?.toString() ?: return null
        val artist = metadata.artist?.toString()?.takeIf { it != "Unknown artist" } ?: return null
        return ScrobbleTrack(
            id = mediaId,
            title = title,
            artist = artist,
            album = metadata.albumTitle?.toString()?.takeIf { it != "Unknown album" },
            durationMs = metadata.durationMs ?: 0L,
        )
    }
}
