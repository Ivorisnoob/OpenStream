package com.ivor.openstream.presentation.player.session

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.ivor.openstream.R
import android.net.Uri
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import android.os.Bundle
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.cast.CastPlayer
import androidx.media3.cast.SessionAvailabilityListener
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.Tracks
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.DecoderReuseEvaluation
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.ivor.openstream.data.streaming.StreamCache
import com.ivor.openstream.data.streaming.isRemoteMediaUrl
import com.ivor.openstream.data.playback.requiresHdrOutput
import com.ivor.openstream.data.playback.selectedVideoRanges
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.exoplayer.util.EventLogger
import androidx.media3.session.MediaSession
import androidx.mediarouter.media.MediaRouteSelector
import com.google.android.gms.cast.TextTrackStyle
import com.google.android.gms.cast.framework.CastContext
import com.google.android.gms.cast.framework.CastSession
import com.google.android.gms.cast.framework.CastState
import com.ivor.openstream.BuildConfig
import com.ivor.openstream.MainActivity
import com.ivor.openstream.data.cast.CastMediaItemConverter
import com.ivor.openstream.data.cast.CastMediaProxy
import com.ivor.openstream.data.cast.HlsAudioRendition
import com.ivor.openstream.data.cast.HlsRenditionSelector
import com.ivor.openstream.data.cast.HlsSelection
import com.ivor.openstream.data.playback.DeviceDecoders
import com.ivor.openstream.data.playback.StreamDataGuard
import com.ivor.openstream.data.playback.VideoShaderControl
import com.ivor.openstream.data.playback.VideoShaderEffect
import com.ivor.openstream.data.settings.VideoShaderCustomization
import com.ivor.openstream.data.local.entity.LOCAL_MEDIA_TYPE
import com.ivor.openstream.data.playback.VolumeBooster
import com.ivor.openstream.data.remote.model.SubtitleDto
import com.ivor.openstream.data.settings.AppSettingsStore
import com.ivor.openstream.data.streaming.DownloadRequestHeaderStore
import com.ivor.openstream.data.streaming.BROWSER_USER_AGENT
import com.ivor.openstream.data.streaming.ImagePrefixStrippingDataSource
import com.ivor.openstream.data.streaming.MatroskaSeekExtractorsFactory
import com.ivor.openstream.domain.model.VideoServer
import com.ivor.openstream.domain.model.StreamQuality
import com.ivor.openstream.domain.model.WatchProgress
import com.ivor.openstream.domain.repository.WatchProgressRepository
import com.ivor.openstream.presentation.player.NextEpisodeTarget
import com.ivor.openstream.presentation.player.components.SUBTITLES_OFF
import com.ivor.openstream.presentation.player.components.sameLanguage
import com.ivor.openstream.presentation.player.PlaybackService
import io.github.ivorisnoob.smoothmotion.media3.SmoothMotion
import io.github.ivorisnoob.smoothmotion.media3.SmoothMotionConfig
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.InetAddress
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs

/** What is loaded in the shared player, with everything needed to reopen it and save progress. */
data class NowPlaying(
    val mediaType: String,
    val tmdbId: Int,
    val season: Int,
    val episode: Int,
    val downloadId: String?,
    val mediaUri: String,
    val title: String,
    val episodeTitle: String?,
    val posterPath: String?,
    val backdropPath: String?,
    val stillPath: String?,
    val next: NextEpisodeTarget?,
    val server: VideoServer?,
    /** Where playback of this item starts when it is (re)loaded on a new player, such as a TV. */
    val startPositionMs: Long = 0L
) {
    val isMovie: Boolean get() = mediaType == "movie"

    /** Identifies the title and episode, whichever stream or player is showing it. */
    val key: String get() = "$mediaType:$tmdbId:$season:$episode"

    val subtitle: String
        get() = if (isMovie) "" else "S$season · E$episode" + (episodeTitle?.let { " · $it" } ?: "")

    fun matches(mediaType: String, tmdbId: Int, season: Int, episode: Int): Boolean =
        this.mediaType == mediaType && this.tmdbId == tmdbId && this.season == season && this.episode == episode
}

/** What the Cast button and the casting screen show. */
data class CastStatus(
    /** Google Play services Cast works on this device. */
    val supported: Boolean = false,
    /** A receiver was seen on the network. */
    val devicesAvailable: Boolean = false,
    val connecting: Boolean = false,
    /** Name of the receiver while a session is up; null when not casting. */
    val deviceName: String? = null
) {
    val isCasting: Boolean get() = deviceName != null
}

/** Something that went wrong while casting. [fromStream] errors mean the receiver couldn't play it. */
data class CastError(val message: String, val fromStream: Boolean)

/** A subtitle the TV can show; [id] matches the [SubtitleDto] it came from. */
data class CastSubtitleOption(val id: String, val label: String, val language: String?)

data class CastSubtitles(val options: List<CastSubtitleOption> = emptyList(), val activeId: String? = null)

/** An audio rendition of the stream on the TV, by its playlist NAME and LANGUAGE. */
data class CastAudioOption(val id: String, val label: String, val name: String?, val language: String?)

/**
 * The renditions the stream on the TV offers and the ones it plays: [qualities] are heights,
 * tallest first, and a [selectedHeight] of 0 means automatic.
 */
data class CastStreamOptions(
    val qualities: List<Int> = emptyList(),
    val selectedHeight: Int = 0,
    val audios: List<CastAudioOption> = emptyList(),
    val selectedAudioId: String? = null
)

/** A pending stop: after a set time, or when the current episode or movie ends. */
sealed interface SleepTimer {
    data class After(val minutes: Int, val endsAtMs: Long) : SleepTimer
    data object EndOfEpisode : SleepTimer
}

/**
 * One player for the whole app. The player screen attaches to it; leaving that screen keeps
 * playback going in the mini player instead of tearing the stream down. Watch progress is saved
 * here, so it keeps being recorded whichever surface is showing the video.
 *
 * Casting: while a Cast session is up, [castPlayer] plays instead of the local [player]. Connecting
 * moves the current item to the TV at the phone's position; disconnecting brings it back to the
 * phone, paused where the TV was. Media reaches the receiver through [CastMediaProxy].
 *
 * The player is wrapped in a [MediaSession] ([mediaSession]) that [PlaybackService] shows as a
 * media notification, so playback keeps going when the app leaves the foreground and the lock
 * screen, headset buttons and Android Auto can control it.
 */
@OptIn(UnstableApi::class)
@Singleton
class PlaybackSession @Inject constructor(
    @ApplicationContext private val context: Context,
    private val cache: Cache,
    private val watchProgressRepository: WatchProgressRepository,
    private val castProxy: CastMediaProxy,
    private val streamCache: StreamCache,
    private val downloadHeaders: DownloadRequestHeaderStore,
    private val deviceDecoders: DeviceDecoders,
    private val streamDataGuard: StreamDataGuard,
    private val appSettingsStore: AppSettingsStore
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var streamHasPlayed = false
    private var reconnectAttempts = 0
    private var reconnectJob: Job? = null
    private val _connection = MutableStateFlow(StreamConnection.FINE)
    val connection: StateFlow<StreamConnection> = _connection.asStateFlow()

    /** Headers the current stream needs (Referer, Origin...). Applied to every request it makes. */
    @Volatile
    private var requestHeaders: StreamRequestHeaders = StreamRequestHeaders.NONE

    private val _nowPlaying = MutableStateFlow<NowPlaying?>(null)
    val nowPlaying: StateFlow<NowPlaying?> = _nowPlaying.asStateFlow()

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    /**
     * The key of an item whose stream failed on the phone's player for good: not a dropped
     * connection being ridden out. PlaybackHandoff fails over on it while no player screen is up.
     */
    private val _playbackFailures = kotlinx.coroutines.flow.MutableSharedFlow<String>(extraBufferCapacity = 4)
    val playbackFailures: kotlinx.coroutines.flow.SharedFlow<String> = _playbackFailures

    private val _sleepTimer = MutableStateFlow<SleepTimer?>(null)
    val sleepTimer: StateFlow<SleepTimer?> = _sleepTimer.asStateFlow()
    private var sleepJob: Job? = null
    private var endedBySleepTimer = false

    private var lastSavedPositionMs = -1L
    private var completionRecordedFor: String? = null

    /** The phone's player once built; read it through [player]. */
    private var localPlayer: ExoPlayer? = null
    private var localPlayerCreated = false
    private var shaderStageInstalled = true
    private val supportsInterpolation by lazy { SmoothMotion.isSupported(context) }
    private val _nativeHdr = MutableStateFlow(false)
    val nativeHdr = _nativeHdr.asStateFlow()

    /**
     * Set when shaders were turned on while the player in use has no shader stage. The player is
     * rebuilt with one as soon as nothing is loaded in it ([addShaderStageWhenIdle]), or at once
     * when the change came from the player screen ([addShaderStageNow]).
     */
    private var shaderStageRebuildPending = false

    /**
     * False while the player in use was built without the shader stage: a look turned on outside
     * the player screen then waits until the current playback ends.
     */
    val shadersApplyNow: Boolean get() = !localPlayerCreated || shaderStageInstalled

    private val _playerGeneration = MutableStateFlow(0)

    /**
     * Bumped when [player] is replaced by a new instance. The player screen keys its video view on
     * it, so it attaches to the new player the way it does after a source switch.
     */
    val playerGeneration: StateFlow<Int> = _playerGeneration.asStateFlow()

    var smoothMotion: SmoothMotion? = null
        private set

    /**
     * The live look on the video picture. The stage in the effect graph reads it once per frame, so
     * a change is on screen immediately; the panel's sliders write here while a finger is down and
     * only the release is stored.
     */
    val videoShaderControl = VideoShaderControl().apply {
        settings = appSettingsStore.current.videoShaders
    }

    private val _videoShaders = MutableStateFlow(appSettingsStore.current.videoShaders)

    /** What the shader stage is drawing from: the switch, the preset and the picture sliders. */
    val videoShaders: StateFlow<VideoShaderCustomization> = _videoShaders.asStateFlow()

    private val _videoShaderHidden = MutableStateFlow(false)

    /**
     * Whether the player's quick toggle has taken the look off the picture to compare it with the
     * original. Nothing is stored: the chosen look and its sliders stay as they are, and the look
     * comes back with the next change to it or the next title.
     */
    val videoShaderHidden: StateFlow<Boolean> = _videoShaderHidden.asStateFlow()

    private var shaderRedrawJob: Job? = null

    private val volumeBooster = VolumeBooster()

    init {
        // Follow the network so a cap set for mobile data applies as soon as one is joined.
        scope.launch {
            streamDataGuard.isMetered.collect { applyNetworkConstraints() }
        }
        scope.launch {
            appSettingsStore.settings.collect { settings ->
                smoothMotion?.enabled = settings.smoothMotionEnabled
                smoothMotion?.maxFps = settings.smoothMotionMaxFps
                volumeBooster.setBoostPercentage(settings.volumeBoostPercent)
                applyVideoShaders(settings.videoShaders)
            }
        }
        // Saves progress every few seconds, and remembers where the TV is (its state is gone once
        // the session ends).
        scope.launch {
            while (true) {
                delay(PROGRESS_TICK_MS)
                val remote = castPlayer?.takeIf { castConnected }
                if (remote != null) {
                    if (remote.currentMediaItem?.mediaId == castRequestedKey) {
                        lastCastPositionMs = remote.currentPosition
                        remote.duration.takeIf { it != C.TIME_UNSET && it > 0 }?.let { lastCastDurationMs = it }
                    }
                    if (remote.isPlaying) recordProgress(force = false)
                } else if (localPlayerCreated && player.isPlaying) {
                    recordProgress(force = false)
                }
            }
        }
    }

    /**
     * Puts [settings] on the picture without storing them: a slider mid-drag, which is judged by
     * watching and stored once, when the finger lifts.
     */
    fun previewVideoShaders(settings: VideoShaderCustomization) = applyVideoShaders(settings)

    fun setVideoShaders(settings: VideoShaderCustomization) {
        applyVideoShaders(settings)
        appSettingsStore.setVideoShaders(settings)
    }

    /** Takes the look off the picture, or puts it back, without changing what is chosen. */
    fun setVideoShaderHidden(hidden: Boolean) {
        if (hidden == _videoShaderHidden.value) return
        _videoShaderHidden.value = hidden
        drawVideoShaders()
    }

    private fun applyVideoShaders(settings: VideoShaderCustomization) {
        if (settings == _videoShaders.value) return
        _videoShaders.value = settings
        // A change to the look is made to be seen.
        _videoShaderHidden.value = false
        drawVideoShaders()
        addShaderStageWhenIdle()
    }

    /**
     * Gives a player built without the shader stage one, once shaders are switched on.
     *
     * Media3 settles whether video goes through the effect graph on the renderer's first enable and
     * never revisits it, so adding the stage means a new player. Built here only while nothing is
     * loaded (no title, not casting, an empty playlist): every screen that shows video reads
     * [player] afresh when it opens, and the media session is moved to the new one. With something
     * loaded the rebuild waits for [stop], which ends the session, unless the player screen asks
     * for it at once ([addShaderStageNow]).
     */
    private fun addShaderStageWhenIdle() {
        val current = localPlayer
        if (current == null || _nativeHdr.value || shaderStageInstalled || !_videoShaders.value.masterEnabled) {
            shaderStageRebuildPending = false
            return
        }
        if (_nowPlaying.value != null || castConnected || current.mediaItemCount > 0) {
            shaderStageRebuildPending = true
            return
        }
        shaderStageRebuildPending = false
        shaderRedrawJob?.cancel()
        cancelReconnect()
        // One SmoothMotion per player, released before its player.
        smoothMotion?.release()
        smoothMotion = null
        localPlayer = null
        localPlayerCreated = false
        player // builds the new one and hands it to the media session
        current.release()
        _playerGeneration.value++
    }

    /**
     * Gives the player the shader stage while a title plays, for a look chosen in the player.
     *
     * Only the player screen calls this: it keys its video view on [playerGeneration] and attaches
     * to the new player as it does after a source switch. The new player takes the old one's items,
     * position, play state, track choices and speed, and is prepared before the screen sees it, so
     * the screen finds its stream already loaded and does not reset it. The old player is paused
     * rather than released at once: the screen's video view still holds it and reads its position
     * as it goes, so it and its SmoothMotion are released a moment later. Not while casting, where
     * the phone's player is idle anyway and is rebuilt when the session ends.
     */
    fun addShaderStageNow() {
        if (_nativeHdr.value || shaderStageInstalled || !_videoShaders.value.masterEnabled || castConnected) return
        replacePlayer()
    }

    private fun replacePlayer() {
        val old = localPlayer ?: return
        shaderStageRebuildPending = false
        shaderRedrawJob?.cancel()
        cancelReconnect()

        val items = (0 until old.mediaItemCount).map(old::getMediaItemAt)
        val index = old.currentMediaItemIndex
        val position = old.currentPosition.coerceAtLeast(0L)
        val playWhenReady = old.playWhenReady
        val trackParameters = old.trackSelectionParameters
        val playbackParameters = old.playbackParameters
        val volume = old.volume
        val repeatMode = old.repeatMode
        val seekParameters = old.seekParameters
        // Freeze the outgoing decoder while its view detaches.
        old.pause()
        old.stop()

        val oldSmoothMotion = smoothMotion
        smoothMotion = null
        localPlayer = null
        localPlayerCreated = false
        val fresh = player // builds the new one and hands it to the media session
        fresh.trackSelectionParameters = trackParameters
        fresh.playbackParameters = playbackParameters
        fresh.volume = volume
        fresh.repeatMode = repeatMode
        fresh.setSeekParameters(seekParameters)
        if (items.isNotEmpty()) {
            fresh.setMediaItems(items, index, position)
            fresh.playWhenReady = playWhenReady
            fresh.prepare()
        } else {
            fresh.playWhenReady = playWhenReady
        }
        _playerGeneration.value++

        scope.launch {
            delay(OLD_PLAYER_RELEASE_DELAY_MS)
            // One SmoothMotion per player, released before its player.
            oldSmoothMotion?.release()
            old.release()
        }
    }

    private fun drawVideoShaders() {
        val settings = _videoShaders.value
        videoShaderControl.settings = if (_videoShaderHidden.value) settings.copy(masterEnabled = false) else settings
        // A paused player draws nothing new, so a look changed while it is paused would wait for Play.
        redrawPausedFrame()
    }

    /**
     * Asks a paused player for a fresh frame through the effect graph.
     *
     * With a graph installed Media3 stops drawing once playback pauses, and a new look is not one of
     * the events that makes it draw again: without this, choosing a preset over a paused video shows
     * nothing until Play, and entering fullscreen while paused leaves the frame at the size the last
     * surface had. Media3's own redraw needs a replayable frame cache that playback never builds
     * [verified September 2026 against the 1.11.0 bytecode], so an exact seek to where playback
     * already is renders the frame afresh without moving it. Settled first, because a surface
     * hand-off reports sizes in a burst.
     */
    private fun redrawPausedFrame() {
        if (!localPlayerCreated) return
        shaderRedrawJob?.cancel()
        shaderRedrawJob = scope.launch {
            delay(GRAPH_REDRAW_SETTLE_MS)
            val current = player
            if (current.isPlaying || current.playbackState != Player.STATE_READY ||
                current.isCurrentMediaItemLive
            ) {
                return@launch
            }
            val previousSeekParameters = current.seekParameters
            current.setSeekParameters(SeekParameters.EXACT)
            current.seekTo(current.currentPosition)
            current.setSeekParameters(previousSeekParameters)
        }
    }

    // region Media session (notification, lock screen, headset buttons)

    /**
     * Created on first use, on the main thread, by whichever surface shows video first. Replaced
     * only to add the shader stage, and only while nothing is loaded ([addShaderStageWhenIdle]).
     */
    val player: ExoPlayer
        get() = localPlayer ?: buildPlayer().also { built ->
            localPlayer = built
            localPlayerCreated = true
            mediaSessionInstance?.player = built
        }

    private var mediaSessionInstance: MediaSession? = null

    /**
     * The session [PlaybackService] shows in the notification, and the system UI and headset
     * buttons control. Created on first use and kept for the life of the app: the player it wraps
     * is the app-wide one, so there is nothing to release between playbacks.
     */
    val mediaSession: MediaSession
        get() = mediaSessionInstance ?: synchronized(sessionLock) {
            mediaSessionInstance ?: MediaSession.Builder(context, player)
                .setId(SESSION_ID)
                .setSessionActivity(sessionActivity())
                .build()
                .also { mediaSessionInstance = it }
        }

    private var notificationServiceStarted = false

    /**
     * Brings up the notification service, which plays in the foreground while the app is in the
     * background. Media3 drops it out of the foreground when playback pauses or ends; the service
     * itself stays until the task is swiped away while paused or the system stops it.
     *
     * A plain start, not startForegroundService: that one crashes the app unless startForeground
     * follows within seconds, and Media3 only goes foreground while the player is playing (so a
     * quick pause would miss it). Media3 promotes the service itself. The start is refused when
     * the app is in the background, which leaves the flag clear for the next playback.
     */
    fun startPlaybackService() {
        if (notificationServiceStarted) return
        notificationServiceStarted = true
        val intent = Intent(context, PlaybackService::class.java)
        runCatching { context.startService(intent) }
            .onFailure { notificationServiceStarted = false }
    }

    /** Called by the service as it goes away, so it can be started again for the next playback. */
    fun notificationServiceStopped() {
        notificationServiceStarted = false
    }

    /** Whether leaving the app should leave playback running (Settings). */
    val keepPlayingInBackground: Boolean
        get() = appSettingsStore.current.keepPlayingInBackground

    /** Tapping the notification opens the title that is playing. */
    private fun refreshSessionActivity() {
        if (_nowPlaying.value == null) return
        val session = mediaSessionInstance ?: return
        runCatching { session.setSessionActivity(sessionActivity()) }
    }

    /**
     * Opens the playing title's page, or just the app when nothing is playing. The session is
     * built after the first title is set, so this has to read the title itself.
     */
    private fun sessionActivity(): PendingIntent {
        val item = _nowPlaying.value
        val intent = if (item != null) {
            val kind = if (item.isMovie) "movie" else "tv"
            Intent(Intent.ACTION_VIEW, Uri.parse("https://www.themoviedb.org/$kind/${item.tmdbId}"))
                .setPackage(context.packageName)
        } else {
            Intent(context, MainActivity::class.java)
        }
        return PendingIntent.getActivity(
            context,
            SESSION_REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    // endregion

    // region Track selection: codecs the device can play, and the data budget

    /**
     * Keeps track selection inside what the device and the network allow: H.264 instead of H.265 on
     * hardware without an HEVC decoder, and a lower ceiling while on a metered network.
     */
    fun applyNetworkConstraints() {
        if (!localPlayerCreated) return
        val cap = heightCap()
        player.trackSelectionParameters = player.trackSelectionParameters
            .buildUpon()
            .setMaxVideoSize(Int.MAX_VALUE, if (cap > 0) cap else Int.MAX_VALUE)
            .build()
    }

    /**
     * Tallest rendition allowed right now.
     *
     * The stricter of the two caps wins: [AppSettings.streamMaxHeight] applies on every network,
     * and [AppSettings.meteredMaxHeight] applies on top of it while on mobile data. Either being 0
     * means "no limit".
     */
    fun heightCap(): Int {
        val always = appSettingsStore.current.streamMaxHeight
        val metered = if (streamDataGuard.meteredNow) {
            appSettingsStore.current.meteredMaxHeight
        } else {
            0
        }
        val caps = listOf(always, metered).filter { it > 0 }
        return caps.minOrNull() ?: Int.MAX_VALUE
    }

    /** Applies a one-off cap for this playback, for example after the user chose 480p. */
    fun setSessionHeightCap(height: Int) {
        if (!localPlayerCreated) return
        player.trackSelectionParameters = player.trackSelectionParameters
            .buildUpon()
            .setMaxVideoSize(Int.MAX_VALUE, if (height > 0) height else Int.MAX_VALUE)
            .build()
    }

    private fun codecPreferences() = DefaultTrackSelector.Parameters.Builder()
        .setPreferredTextLanguage("en")
        .setSelectUndeterminedTextLanguage(true)
        // No HEVC decoder: prefer H.264 variants so a source never picks an unplayable track.
        .apply { if (!deviceDecoders.supportsHevc) setPreferredVideoMimeType(MimeTypes.VIDEO_H264) }
        // Start inside the cap straight away, not only after a network or settings change.
        .apply { heightCap().takeIf { it != Int.MAX_VALUE }?.let { setMaxVideoSize(Int.MAX_VALUE, it) } }
        .build()

    // endregion


    // region Cast state

    private var castContext: CastContext? = null
    private var castInitAttempted = false

    /** Plays on the TV while [CastStatus.isCasting]; null when Cast isn't available. */
    var castPlayer: CastPlayer? = null
        private set

    private var castConnected = false
    private val _castStatus = MutableStateFlow(CastStatus())
    val castStatus: StateFlow<CastStatus> = _castStatus.asStateFlow()

    private val _castError = MutableStateFlow<CastError?>(null)
    val castError: StateFlow<CastError?> = _castError.asStateFlow()

    private val _castLoading = MutableStateFlow(false)
    val castLoading: StateFlow<Boolean> = _castLoading.asStateFlow()

    private val _castSubtitles = MutableStateFlow(CastSubtitles())
    val castSubtitles: StateFlow<CastSubtitles> = _castSubtitles.asStateFlow()

    private val _castStreamOptions = MutableStateFlow(CastStreamOptions())
    val castStreamOptions: StateFlow<CastStreamOptions> = _castStreamOptions.asStateFlow()

    /**
     * The quality and audio the TV plays: taken from the phone's player when casting starts, then
     * changed from the casting screen. Kept across episodes and sources for the whole session.
     */
    private var castSelection = HlsSelection()

    /** What was last sent to the receiver (NowPlaying.key and source URL). */
    private var castRequestedKey: String? = null
    private var castRequestedUri: String? = null
    private var castLoadJob: Job? = null
    private var castTextStyleApplied = false
    /** Subtitle id -> receiver track id for what the receiver has loaded. */
    private var castLoadedTracks: Map<String, Long> = emptyMap()
    private var subtitleCandidates: List<SubtitleDto> = emptyList()
    private var preferredSubtitleLanguage: String? = null
    /** Last position/duration read from the receiver; its state is gone once the session ends. */
    private var lastCastPositionMs = 0L
    private var lastCastDurationMs = 0L

    /** Whichever player is showing the current item: the TV while casting, else the phone. */
    val activePlayer: Player
        get() = castPlayer?.takeIf { castConnected } ?: player

    /** The playing position, read from the TV while casting. */
    fun currentPositionMs(): Long = when {
        castConnected -> castPlayer?.currentPosition ?: lastCastPositionMs
        localPlayerCreated -> player.currentPosition
        else -> 0L
    }

    /** Route selector for the Cast device picker; null when Cast isn't available. */
    val castRouteSelector: MediaRouteSelector?
        get() = runCatching { castContext?.mergedSelector }.getOrNull()

    // endregion

    /**
     * The headers the source asked for, for the stream at [streamUrl]. Presentation headers
     * (Referer, Origin, User-Agent and the like) go with every request the stream makes, because
     * a playlist and its segments routinely live on different CDN hosts that check them. Cookie
     * and Authorization go only to the stream's own site, as a browser would send them: they are
     * the source's credentials, and a playlist can name any host. Without [streamUrl] the site is
     * unknown and everything is sent, as before.
     */
    fun setRequestHeaders(headers: Map<String, String>, streamUrl: String? = null) {
        requestHeaders = StreamRequestHeaders.of(headers, streamUrl)
    }

    /**
     * Starts [server] for [item] with no player screen up: a search that outlived the screen
     * (PlaybackHandoff) found it. Loads the shared player the way the screen would (the source's
     * headers, its MIME hint, the resume point, the notification's metadata), so the mini
     * player, the notification and progress saving all carry on as for a normal open.
     * False when the link is not one a source may hand to the player.
     */
    fun playFromSearch(item: NowPlaying, server: VideoServer): Boolean {
        if (!server.url.isRemoteMediaUrl()) return false
        val playing = item.copy(mediaUri = server.url, server = server)
        if (castConnected) {
            update(playing)
            return true
        }
        setRequestHeaders(server.headers, server.url)
        val artwork = (item.stillPath ?: item.backdropPath ?: item.posterPath)?.let { "https://image.tmdb.org/t/p/w780$it" }
        val mediaItem = MediaItem.Builder()
            .setUri(server.url)
            .setMimeType(server.mimeType)
            .setMediaMetadata(
                androidx.media3.common.MediaMetadata.Builder()
                    .setTitle(item.title)
                    .setSubtitle(item.subtitle.takeIf { it.isNotEmpty() })
                    .setArtworkUri(artwork?.let(Uri::parse))
                    .build()
            )
            .build()
        val local = player
        local.setMediaItem(mediaItem, item.startPositionMs.coerceAtLeast(0L))
        local.prepare()
        local.play()
        update(playing)
        return true
    }

    /** Called by the player screen whenever the playing item or its metadata changes. */
    fun update(nowPlaying: NowPlaying) {
        val previous = _nowPlaying.value
        if (previous == null || !previous.matches(nowPlaying.mediaType, nowPlaying.tmdbId, nowPlaying.season, nowPlaying.episode)) {
            lastSavedPositionMs = -1L
            completionRecordedFor = null
            endedBySleepTimer = false
            setVideoShaderHidden(false)
        }
        _nowPlaying.value = nowPlaying
        refreshSessionActivity()
        if (castConnected) syncCast()
    }

    fun togglePlayback() {
        val active = activePlayer
        if (active.isPlaying || (castConnected && active.playWhenReady)) active.pause() else active.play()
    }

    /** Arms, replaces or (with null) cancels the sleep timer. */
    fun setSleepTimer(timer: SleepTimer?) {
        sleepJob?.cancel()
        sleepJob = null
        _sleepTimer.value = timer
        if (timer is SleepTimer.After) {
            sleepJob = scope.launch {
                delay((timer.endsAtMs - System.currentTimeMillis()).coerceAtLeast(0L))
                activePlayer.pause()
                _sleepTimer.value = null
            }
        }
    }

    /**
     * True once after playback ended because of the end-of-episode timer, so the screen skips
     * auto-playing the next episode.
     */
    fun consumeEndedBySleepTimer(): Boolean {
        val ended = endedBySleepTimer
        endedBySleepTimer = false
        return ended
    }

    /**
     * Ends the session: saves where the user stopped and unloads the stream (on the TV too).
     * [keepSleepTimer] is for moving to another title or episode: the old one stops, but a timer
     * the viewer set still applies to what they watch next.
     */
    fun stop(keepSleepTimer: Boolean = false) {
        cancelReconnect()
        if (!keepSleepTimer) setSleepTimer(null)
        recordProgress(force = true)
        if (castConnected) {
            castLoadJob?.cancel()
            castPlayer?.stop()
            castPlayer?.clearMediaItems()
            castRequestedKey = null
            castRequestedUri = null
            castLoadedTracks = emptyMap()
            _castSubtitles.value = CastSubtitles()
            _castStreamOptions.value = CastStreamOptions()
            _castLoading.value = false
            _castError.value = null
        }
        if (localPlayerCreated) {
            player.stop()
            player.clearMediaItems()
        }
        volumeBooster.release()
        _nowPlaying.value = null
        requestHeaders = StreamRequestHeaders.NONE
        if (_nativeHdr.value) {
            _nativeHdr.value = false
            if (supportsInterpolation || _videoShaders.value.masterEnabled) replacePlayer()
        }
        if (shaderStageRebuildPending) addShaderStageWhenIdle()
    }

    // region Casting

    /**
     * Connects to the Cast framework. Call once on the main thread (from the activity); does nothing
     * without Google Play services.
     */
    fun initCast() {
        if (castInitAttempted) return
        castInitAttempted = true
        val cast = runCatching { CastContext.getSharedInstance(context) }
            .onFailure { Log.w(TAG, "Cast unavailable: ${it.message}") }
            .getOrNull() ?: return
        castContext = cast
        val remote = CastPlayer(cast, CastMediaItemConverter(context))
        remote.addListener(castListener)
        remote.setSessionAvailabilityListener(object : SessionAvailabilityListener {
            override fun onCastSessionAvailable() = onCastConnected()
            override fun onCastSessionUnavailable() = onCastDisconnected()
        })
        castPlayer = remote
        cast.addCastStateListener { refreshCastStatus() }
        refreshCastStatus()
        // A session that survived an app restart is already up.
        if (remote.isCastSessionAvailable) onCastConnected()
    }

    /** Disconnects from the TV; playback carries on (paused) on the phone. */
    fun stopCasting() {
        runCatching { castContext?.sessionManager?.endCurrentSession(true) }
    }

    /** Hardware volume keys while casting change the TV's volume. Returns true when handled. */
    fun adjustCastVolume(up: Boolean): Boolean {
        if (!castConnected) return false
        val session = currentCastSession() ?: return false
        return runCatching {
            session.volume = (session.volume + if (up) VOLUME_STEP else -VOLUME_STEP).coerceIn(0.0, 1.0)
        }.isSuccess
    }

    /**
     * Subtitles the screen found for the current item, and the language the user last chose
     * ([SUBTITLES_OFF] for off). The TV gets the preferred language on (re)load.
     */
    fun setSubtitleCandidates(candidates: List<SubtitleDto>, preferredLanguage: String?) {
        val changed = candidates != subtitleCandidates || preferredLanguage != preferredSubtitleLanguage
        subtitleCandidates = candidates
        preferredSubtitleLanguage = preferredLanguage
        if (!changed) return
        updateCastSubtitleOptions()
        if (!castConnected || castRequestedKey == null) return
        // Subtitles in the user's language showed up after the TV started: reload once to add them.
        val wanted = preferredLanguage?.takeUnless { it == SUBTITLES_OFF } ?: return
        if (_castSubtitles.value.activeId != null) return
        val match = candidates.firstOrNull { sameLanguage(it.language, wanted) } ?: return
        if (match.id !in castLoadedTracks) reloadOnCast(forcedSubtitleId = match.id)
    }

    /** Shows [id] on the TV (null turns subtitles off). */
    fun selectCastSubtitle(id: String?) {
        val client = currentCastSession()?.remoteMediaClient ?: return
        if (id == null) {
            client.setActiveMediaTracks(LongArray(0))
            _castSubtitles.value = _castSubtitles.value.copy(activeId = null)
            return
        }
        val trackId = castLoadedTracks[id]
        if (trackId != null) {
            client.setActiveMediaTracks(longArrayOf(trackId))
            _castSubtitles.value = _castSubtitles.value.copy(activeId = id)
        } else {
            // Receivers can't add tracks to loaded media: reload in place with this one on.
            reloadOnCast(forcedSubtitleId = id)
        }
    }

    /** Tries the current stream on the TV again, from where it was. */
    fun retryCast() = reloadOnCast(forcedSubtitleId = _castSubtitles.value.activeId)

    /** Plays [height] on the TV (0 for automatic, inside the data cap). */
    fun selectCastQuality(height: Int) {
        castSelection = castSelection.copy(
            height = height.coerceAtLeast(0),
            maxHeight = heightCap().takeIf { it != Int.MAX_VALUE } ?: 0
        )
        reloadOnCast(forcedSubtitleId = _castSubtitles.value.activeId)
    }

    /** Plays the audio rendition [id] (a [CastAudioOption.id]) on the TV. */
    fun selectCastAudio(id: String) {
        val option = _castStreamOptions.value.audios.firstOrNull { it.id == id } ?: return
        castSelection = castSelection.copy(audioLanguage = option.language, audioName = option.name)
        reloadOnCast(forcedSubtitleId = _castSubtitles.value.activeId)
    }

    private fun currentCastSession(): CastSession? =
        runCatching { castContext?.sessionManager?.currentCastSession }.getOrNull()

    private fun refreshCastStatus() {
        val cast = castContext ?: return
        val state = runCatching { cast.castState }.getOrDefault(CastState.NO_DEVICES_AVAILABLE)
        _castStatus.value = CastStatus(
            supported = true,
            devicesAvailable = state != CastState.NO_DEVICES_AVAILABLE,
            connecting = state == CastState.CONNECTING,
            deviceName = if (castConnected) {
                currentCastSession()?.castDevice?.friendlyName ?: "TV"
            } else {
                null
            }
        )
    }

    private fun onCastConnected() {
        castConnected = true
        cancelReconnect()
        castTextStyleApplied = false
        _castError.value = null
        refreshCastStatus()
        val item = _nowPlaying.value
        if (item == null) {
            adoptRemoteItem()
            return
        }
        val position = if (localPlayerCreated) player.currentPosition else item.startPositionMs
        castSelection = localSelection()
        if (localPlayerCreated) {
            player.pause()
            // Keep the item (to resume locally later) but stop buffering it.
            player.stop()
        }
        val remote = castPlayer
        val remoteItem = remote?.currentMediaItem
        val sameStreamOnTv = remoteItem?.mediaId == item.key &&
            remoteItem?.mediaMetadata?.extras?.getString(EXTRA_SOURCE_URI) == item.mediaUri
        if (sameStreamOnTv) {
            // Rejoined a session already playing this stream: keep going. A different server
            // picked on the phone meanwhile falls through and is loaded instead.
            castRequestedKey = item.key
            castRequestedUri = item.mediaUri
            return
        }
        loadOnCast(item, position, forcedSubtitleId = null)
    }

    private fun onCastDisconnected() {
        recordProgressAt(lastCastPositionMs, lastCastDurationMs)
        castConnected = false
        castLoadJob?.cancel()
        castRequestedKey = null
        castRequestedUri = null
        castLoadedTracks = emptyMap()
        _castSubtitles.value = CastSubtitles(activeId = null)
        _castStreamOptions.value = CastStreamOptions()
        castSelection = HlsSelection()
        _castLoading.value = false
        _castError.value = null
        refreshCastStatus()
        _isPlaying.value = false
        updateCastSubtitleOptions()

        // Carry on on the phone from where the TV was, paused.
        val item = _nowPlaying.value ?: return
        val uri = Uri.parse(item.mediaUri)
        val local = player
        if (local.currentMediaItem?.localConfiguration?.uri != uri) {
            setRequestHeaders(headersFor(item), item.mediaUri)
            local.setMediaItem(MediaItem.fromUri(uri), lastCastPositionMs)
        } else {
            local.seekTo(lastCastPositionMs)
        }
        local.playWhenReady = false
        local.prepare()
    }

    /** The screen changed episode or source while casting: send the new one to the TV. */
    private fun syncCast() {
        val item = _nowPlaying.value ?: return
        if (item.key == castRequestedKey && item.mediaUri == castRequestedUri) return
        val start = if (item.key == castRequestedKey) currentPositionMs() else item.startPositionMs
        loadOnCast(item, start, forcedSubtitleId = null)
    }

    private fun reloadOnCast(forcedSubtitleId: String?) {
        val item = _nowPlaying.value ?: return
        if (!castConnected) return
        loadOnCast(item, currentPositionMs(), forcedSubtitleId)
    }

    private fun loadOnCast(item: NowPlaying, startPositionMs: Long, forcedSubtitleId: String?) {
        val remote = castPlayer ?: return
        castRequestedKey = item.key
        castRequestedUri = item.mediaUri
        castTextStyleApplied = false
        _castError.value = null
        _castLoading.value = true
        val headers = headersFor(item)
        val subtitles = pickCastSubtitles(forcedSubtitleId)
        val receiver = currentCastSession()?.castDevice?.inetAddress
        // A download holds one rendition: let the receiver play what is there.
        val selection = castSelection.takeIf { item.downloadId == null }
        castLoadJob?.cancel()
        castLoadJob = scope.launch {
            val built = withContext(Dispatchers.IO) {
                runCatching { buildCastItem(item, headers, subtitles.first, subtitles.second, receiver, selection) }
            }
            if (!castConnected || castRequestedKey != item.key) return@launch
            built.onSuccess { (mediaItem, tracks, probe) ->
                castLoadedTracks = tracks
                _castSubtitles.value = _castSubtitles.value.copy(activeId = subtitles.second?.takeIf { it in tracks })
                updateCastSubtitleOptions()
                _castStreamOptions.value = if (selection != null) streamOptions(probe, selection) else CastStreamOptions()
                remote.setMediaItem(mediaItem, startPositionMs.coerceAtLeast(0L))
                remote.playWhenReady = true
                remote.prepare()
            }.onFailure { error ->
                Log.w(TAG, "Could not prepare the cast stream", error)
                _castLoading.value = false
                _castError.value = CastError(
                    message = error.message ?: context.getString(R.string.player_could_not_send_tv),
                    fromStream = false
                )
            }
        }
    }

    /** Subtitles to send (the chosen one first) and the id to start with, if any. */
    private fun pickCastSubtitles(forcedId: String?): Pair<List<SubtitleDto>, String?> {
        val preferred = preferredSubtitleLanguage
        val activeId = forcedId ?: preferred
            ?.takeUnless { it == SUBTITLES_OFF }
            ?.let { language -> subtitleCandidates.firstOrNull { sameLanguage(it.language, language) }?.id }
        val active = subtitleCandidates.firstOrNull { it.id == activeId }
        val ordered = (listOfNotNull(active) + subtitleCandidates.filter { it.id != activeId })
            .distinctBy { it.url }
            .take(MAX_CAST_SUBTITLES)
        return ordered to active?.id
    }

    private fun updateCastSubtitleOptions() {
        val options = subtitleCandidates.distinctBy { it.url }.map { subtitle ->
            CastSubtitleOption(
                id = subtitle.id,
                label = subtitle.display ?: subtitle.language?.uppercase() ?: context.getString(R.string.player_subtitles),
                language = subtitle.language
            )
        }
        _castSubtitles.value = _castSubtitles.value.copy(options = options)
    }

    /**
     * The quality and audio the phone's player is on: a quality picked by hand (the player pins
     * its minimum size to it) or automatic under the ceiling it has, and the audio it plays, else
     * the audio language the user prefers. Picking Auto on the phone clears its ceiling; the quality
     * cap from Settings still applies then, as it does when Auto is picked on the casting screen.
     */
    private fun localSelection(): HlsSelection {
        if (!localPlayerCreated) return HlsSelection(maxHeight = heightCap().takeIf { it != Int.MAX_VALUE } ?: 0)
        val parameters = player.trackSelectionParameters
        val pinnedHeight = parameters.minVideoHeight.takeIf { it in 1 until Int.MAX_VALUE } ?: 0
        val ceiling = parameters.maxVideoHeight.takeIf { it in 1 until Int.MAX_VALUE }
            ?: heightCap().takeIf { it != Int.MAX_VALUE }
            ?: 0
        val audio = player.audioFormat
        return HlsSelection(
            height = pinnedHeight,
            maxHeight = ceiling,
            audioLanguage = audio?.language ?: parameters.preferredAudioLanguages.firstOrNull(),
            audioName = audio?.label
        )
    }

    private fun streamOptions(probe: CastMediaProxy.StreamProbe, selection: HlsSelection): CastStreamOptions {
        val audios = probe.audioRenditions.mapIndexed { index, rendition ->
            CastAudioOption(
                id = "${rendition.language.orEmpty()}|${rendition.name.orEmpty()}",
                label = audioLabel(rendition, index),
                name = rendition.name,
                language = rendition.language
            )
        }
        val chosen = HlsRenditionSelector.pickAudio(probe.audioRenditions, selection)
        return CastStreamOptions(
            qualities = probe.heights,
            selectedHeight = HlsRenditionSelector.resolveHeight(probe.heights, selection),
            audios = audios,
            selectedAudioId = chosen?.let { "${it.language.orEmpty()}|${it.name.orEmpty()}" }
                ?: audios.firstOrNull()?.id?.takeIf { audios.size == 1 }
        )
    }

    private fun audioLabel(rendition: HlsAudioRendition, index: Int): String {
        val name = rendition.name?.takeIf { it.any(Char::isLetter) }
        val language = rendition.language
            ?.let { Locale.forLanguageTag(it.replace('_', '-')).getDisplayLanguage(Locale.getDefault()) }
            ?.takeIf { it.isNotBlank() && !it.equals(rendition.language, ignoreCase = true) }
        return name ?: language ?: context.getString(R.string.track_number, index + 1)
    }

    private data class CastBuild(
        val mediaItem: MediaItem,
        val tracks: Map<String, Long>,
        val probe: CastMediaProxy.StreamProbe
    )

    /** Blocking: probes the stream and builds proxied URLs. Runs on the IO dispatcher. */
    private fun buildCastItem(
        item: NowPlaying,
        headers: Map<String, String>,
        subtitles: List<SubtitleDto>,
        activeSubtitleId: String?,
        receiver: InetAddress?,
        selection: HlsSelection?
    ): CastBuild {
        val url = castProxy.mediaUrl(item.mediaUri, headers, receiver, selection)
            ?: throw IOException(context.getString(R.string.player_cast_same_wifi))
        val probe = castProxy.probe(item.mediaUri, headers, selection)
        val tracks = linkedMapOf<String, Long>()
        val configurations = subtitles.mapNotNull { subtitle ->
            val subtitleUrl = castProxy.subtitleUrl(subtitle.url, subtitle.headers.ifEmpty { headers }, receiver, subtitle.language)
                ?: return@mapNotNull null
            tracks[subtitle.id] = tracks.size + 1L
            MediaItem.SubtitleConfiguration.Builder(Uri.parse(subtitleUrl))
                .setMimeType("text/vtt")
                .setId(subtitle.id)
                .setLabel(subtitle.display ?: subtitle.language?.uppercase() ?: context.getString(R.string.player_subtitles))
                .setLanguage(subtitle.language)
                .setSelectionFlags(if (subtitle.id == activeSubtitleId) C.SELECTION_FLAG_DEFAULT else 0)
                .build()
        }
        val extras = Bundle().apply {
            putBoolean(CastMediaItemConverter.EXTRA_IS_EPISODE, !item.isMovie)
            probe.hlsVideoSegmentFormat?.let { putString(CastMediaItemConverter.EXTRA_HLS_VIDEO_FORMAT, it) }
            putString(EXTRA_MEDIA_TYPE, item.mediaType)
            putInt(EXTRA_TMDB_ID, item.tmdbId)
            putInt(EXTRA_SEASON, item.season)
            putInt(EXTRA_EPISODE, item.episode)
            putString(EXTRA_SOURCE_URI, item.mediaUri)
            item.downloadId?.let { putString(EXTRA_DOWNLOAD_ID, it) }
            putString(EXTRA_TITLE, item.title)
            item.episodeTitle?.let { putString(EXTRA_EPISODE_TITLE, it) }
            item.posterPath?.let { putString(EXTRA_POSTER, it) }
            item.backdropPath?.let { putString(EXTRA_BACKDROP, it) }
            item.stillPath?.let { putString(EXTRA_STILL, it) }
            item.server?.let { s ->
                putString(EXTRA_SERVER_ID, s.id)
                putString(EXTRA_PROVIDER_ID, s.providerId)
                putString(EXTRA_PROVIDER_NAME, s.providerName)
                putString(EXTRA_SERVER_NAME, s.name)
                putString(EXTRA_SERVER_QUALITY, s.quality.name)
            }
        }
        val artwork = (item.backdropPath ?: item.stillPath ?: item.posterPath)
            ?.let { Uri.parse("https://image.tmdb.org/t/p/w1280$it") }
        val metadata = MediaMetadata.Builder()
            .setTitle(item.title)
            .setSubtitle(item.subtitle.takeIf { it.isNotEmpty() })
            .setAlbumTitle(item.title.takeUnless { item.isMovie })
            .setArtworkUri(artwork)
            .setExtras(extras)
            .build()
        val mediaItem = MediaItem.Builder()
            .setMediaId(item.key)
            .setUri(url)
            .setMimeType(probe.mimeType)
            .setMediaMetadata(metadata)
            .setSubtitleConfigurations(configurations)
            .build()
        return CastBuild(mediaItem, tracks, probe)
    }

    /** After an app restart the TV may still be playing: rebuild what's playing from its extras. */
    private fun adoptRemoteItem() {
        val remote = castPlayer ?: return
        val mediaItem = remote.currentMediaItem ?: return
        val extras = mediaItem.mediaMetadata.extras ?: return
        val source = extras.getString(EXTRA_SOURCE_URI) ?: return
        val serverId = extras.getString(EXTRA_SERVER_ID)
        val server = if (serverId != null) {
            val qualityName = extras.getString(EXTRA_SERVER_QUALITY)
            val quality = qualityName?.let { runCatching { StreamQuality.valueOf(it) }.getOrNull() } ?: StreamQuality.UNKNOWN
            VideoServer(
                id = serverId,
                name = extras.getString(EXTRA_SERVER_NAME) ?: "Stream",
                url = source,
                providerId = extras.getString(EXTRA_PROVIDER_ID) ?: "",
                providerName = extras.getString(EXTRA_PROVIDER_NAME) ?: "",
                quality = quality
            )
        } else null
        val item = NowPlaying(
            mediaType = extras.getString(EXTRA_MEDIA_TYPE) ?: return,
            tmdbId = extras.getInt(EXTRA_TMDB_ID),
            season = extras.getInt(EXTRA_SEASON, 1),
            episode = extras.getInt(EXTRA_EPISODE, 1),
            downloadId = extras.getString(EXTRA_DOWNLOAD_ID),
            mediaUri = source,
            title = extras.getString(EXTRA_TITLE) ?: mediaItem.mediaMetadata.title?.toString().orEmpty(),
            episodeTitle = extras.getString(EXTRA_EPISODE_TITLE),
            posterPath = extras.getString(EXTRA_POSTER),
            backdropPath = extras.getString(EXTRA_BACKDROP),
            stillPath = extras.getString(EXTRA_STILL),
            next = null,
            server = server
        )
        castRequestedKey = item.key
        castRequestedUri = item.mediaUri
        _nowPlaying.value = item
        // The receiver keeps fetching through the proxy; bring it back up on its saved port.
        scope.launch(Dispatchers.IO) { castProxy.start() }
    }

    private fun headersFor(item: NowPlaying): Map<String, String> =
        item.server?.headers?.takeIf { it.isNotEmpty() }
            ?: if (item.downloadId != null) downloadHeaders.headersFor(Uri.parse(item.mediaUri)) else emptyMap()

    private val castListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (!castConnected) return
            _isPlaying.value = isPlaying
            if (!isPlaying) recordProgress(force = true)
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (!castConnected) return
            when (playbackState) {
                Player.STATE_READY -> {
                    _castLoading.value = false
                    _castError.value = null
                    if (!castTextStyleApplied) {
                        castTextStyleApplied = true
                        runCatching {
                            currentCastSession()?.remoteMediaClient
                                ?.setTextTrackStyle(TextTrackStyle.fromSystemSettings(context))
                        }
                    }
                }
                Player.STATE_ENDED -> {
                    _castLoading.value = false
                    recordProgress(force = true, ended = true)
                    if (_sleepTimer.value == SleepTimer.EndOfEpisode) {
                        endedBySleepTimer = true
                        setSleepTimer(null)
                    }
                }
                else -> Unit
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            if (!castConnected) return
            Log.w(TAG, "Receiver error: ${error.errorCodeName} ${error.message}")
            _castLoading.value = false
            _castError.value = CastError(
                message = context.getString(R.string.player_tv_could_not_play),
                fromStream = true
            )
        }
    }

    // endregion

    /**
     * True while a stream that was playing is being reconnected after its connection dropped. A
     * link that never played is not given this: that is a dead source, and failing over is the cure.
     * The player keeps its position in the error state, so prepare() carries on from the same spot.
     */
    val isRecoveringFromNetworkDrop: Boolean
        get() = reconnectJob?.isActive == true

    private fun cancelReconnect() {
        reconnectJob?.cancel()
        _connection.value = StreamConnection.FINE
    }

    /** With no network at all, whatever went wrong while reading the stream is the network's doing. */
    private fun PlaybackException.isIoError(): Boolean =
        errorCode in PlaybackException.ERROR_CODE_IO_UNSPECIFIED until PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED

    private fun PlaybackException.isConnectionDrop(): Boolean = when (errorCode) {
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
        PlaybackException.ERROR_CODE_TIMEOUT -> true
        else -> false
    }

    private fun updateOutput(player: ExoPlayer, hdr: Boolean) {
        val media = player.currentMediaItem ?: return
        // Let the track event finish before detaching its renderer or changing session ownership.
        scope.launch(Dispatchers.Main) {
            if (player !== localPlayer || player.currentMediaItem !== media || castConnected || _nativeHdr.value == hdr) {
                return@launch
            }
            _nativeHdr.value = hdr
            val needsEffects = !hdr && (supportsInterpolation || _videoShaders.value.masterEnabled)
            if (shaderStageInstalled != needsEffects) replacePlayer()
        }
    }

    private fun buildPlayer(): ExoPlayer {
        val http = DefaultHttpDataSource.Factory()
            .setUserAgent(BROWSER_USER_AGENT)
            .setAllowCrossProtocolRedirects(true)
        val network = DataSource.Factory {
            http.createDataSource().apply {
                addTransferListener(object : TransferListener {
                    override fun onTransferInitializing(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean) = Unit
                    override fun onTransferStart(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean) = Unit
                    override fun onTransferEnd(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean) = Unit

                    override fun onBytesTransferred(
                        source: DataSource, dataSpec: DataSpec, isNetwork: Boolean, bytesTransferred: Int
                    ) {
                        if (isNetwork) streamDataGuard.addBytesLoaded(bytesTransferred.toLong())
                    }
                })
            }
        }
        // Media bytes already fetched are kept on disk (see StreamCache) so seeking back, or
        // reopening while the links still work, reads them from the phone.
        val playbackHttp = streamCache.wrap(network)
        val upstream = ResolvingDataSource.Factory(DefaultDataSource.Factory(context, playbackHttp)) { spec ->
            // One read of the volatile snapshot, so headers and their site always belong together.
            val headers = requestHeaders
            spec.withAdditionalHeaders(headers.forUri(spec.uri))
        }
        // Downloads live in this cache, so offline copies play without a connection.
        val dataSource = CacheDataSource.Factory()
            .setCache(cache)
            .setUpstreamDataSourceFactory(upstream)
            .setCacheWriteDataSinkFactory(null)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
        val strippingFactory = ImagePrefixStrippingDataSource.Factory(dataSource)
        val trackSelector = DefaultTrackSelector(context).apply {
            parameters = codecPreferences()
        }
        val basePlayer = ExoPlayer.Builder(context)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                    .build(),
                // Share the device with other apps: duck or pause when something else asks.
                true
            )
            // Background playback: pause when headphones are unplugged instead of switching to the
            // speaker, and keep the CPU and Wi-Fi awake while playing with the screen off.
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .setMediaSourceFactory(
                DefaultMediaSourceFactory(
                    strippingFactory,
                    MatroskaSeekExtractorsFactory(strippingFactory)
                )
            )
            .setTrackSelector(trackSelector)
            .build()
        // Media3 picks the effect pipeline once, on the first prepare. Where Smooth motion runs the
        // pipeline exists anyway and the shader stage costs one copy pass; elsewhere the pipeline
        // alone makes every video slow to start and stutter, so it is only added while shaders are
        // switched on. That is the switch, not whether a look is chosen: with the switch on the
        // player panel's looks must apply on the spot, including the first one after a restart.
        shaderStageInstalled = !_nativeHdr.value && (supportsInterpolation || _videoShaders.value.masterEnabled)
        smoothMotion = if (!shaderStageInstalled) null else SmoothMotion.install(
            basePlayer,
            context,
            SmoothMotionConfig(
                enabled = appSettingsStore.current.smoothMotionEnabled,
                maxFps = appSettingsStore.current.smoothMotionMaxFps
            ),
            // The shader stage runs before interpolation, so a look is drawn from the frames the
            // source sent and Smooth motion interpolates the result. It stays in the graph when the
            // switch is off and copies each frame, as Smooth motion itself does, which is what lets
            // the switch in Settings and the panel act on a player that is already open - this
            // app's player is built once and kept for the life of the process.
            otherEffects = listOf(VideoShaderEffect(videoShaderControl))
        )
        volumeBooster.setBoostPercentage(appSettingsStore.current.volumeBoostPercent)
        volumeBooster.attachSession(basePlayer.audioSessionId)
        return basePlayer.apply {
                playWhenReady = true
                applyNetworkConstraints()
                // Debug builds log load errors, format switches and dropped frames under "EventLogger".
                if (BuildConfig.DEBUG) addAnalyticsListener(EventLogger())
                addAnalyticsListener(object : AnalyticsListener {
                    override fun onAudioSessionIdChanged(
                        eventTime: AnalyticsListener.EventTime,
                        audioSessionId: Int
                    ) {
                        if (basePlayer === localPlayer) volumeBooster.attachSession(audioSessionId)
                    }

                    override fun onVideoInputFormatChanged(
                        eventTime: AnalyticsListener.EventTime,
                        format: Format,
                        decoderReuseEvaluation: DecoderReuseEvaluation?
                    ) {
                        if (eventTime.mediaPeriodId != eventTime.currentMediaPeriodId) return
                        if (basePlayer.currentTracks.selectedVideoRanges().size > 1) {
                            updateOutput(basePlayer, format.requiresHdrOutput())
                        }
                    }

                })
                addListener(object : Player.Listener {
                    override fun onTracksChanged(tracks: Tracks) {
                        tracks.selectedVideoRanges().singleOrNull()?.let { updateOutput(basePlayer, it) }
                    }

                    override fun onIsPlayingChanged(isPlaying: Boolean) {
                        if (basePlayer !== localPlayer || castConnected) return
                        _isPlaying.value = isPlaying
                        if (!isPlaying) recordProgress(force = true)
                        if (isPlaying) {
                            streamHasPlayed = true
                            reconnectAttempts = 0
                            startPlaybackService()
                        }
                    }

                    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                        if (basePlayer !== localPlayer) return
                        streamCache.onNewItem()
                        streamHasPlayed = false
                        reconnectAttempts = 0
                        cancelReconnect()
                    }

                    // Registered before the screen's listener, so a drop being ridden out is known
                    // by the time the screen decides whether this source has failed.
                    override fun onPlayerError(error: PlaybackException) {
                        if (basePlayer !== localPlayer || castConnected) return
                        val offline = !streamDataGuard.online.value
                        val dropped = error.isConnectionDrop() || (offline && error.isIoError())
                        // A source that failed (not a dropped connection) may have cached what
                        // made it fail; a retry or the next server must not read it back.
                        if (!dropped) streamCache.discardCurrentItem()
                        val failedKey = _nowPlaying.value?.key
                        // A phone that is on a network going nowhere (weak signal, a dead hotspot)
                        // says little about the source, so it is given longer before it is blamed.
                        val attemptLimit = if (streamDataGuard.reachesInternet) {
                            MAX_RECONNECT_ATTEMPTS
                        } else {
                            MAX_WEAK_RECONNECT_ATTEMPTS
                        }
                        if (!streamHasPlayed || !dropped || (!offline && reconnectAttempts >= attemptLimit)) {
                            _connection.value = StreamConnection.FINE
                            failedKey?.let(_playbackFailures::tryEmit)
                            return
                        }
                        reconnectJob = scope.launch {
                            if (!offline) {
                                reconnectAttempts++
                                _connection.value = StreamConnection.RECONNECTING
                                delay((RECONNECT_STEP_MS * reconnectAttempts).coerceAtMost(MAX_RECONNECT_WAIT_MS))
                            }
                            if (!streamDataGuard.online.value) {
                                // Waiting costs nothing and is not the source's fault: no attempts used.
                                _connection.value = StreamConnection.OFFLINE
                                streamDataGuard.online.first { it }
                                reconnectAttempts = 0
                                _connection.value = StreamConnection.RECONNECTING
                                delay(NETWORK_SETTLE_MS)
                            }
                            if (playerError != null) prepare()
                        }
                    }

                    override fun onPlaybackStateChanged(playbackState: Int) {
                        if (basePlayer !== localPlayer || castConnected) return
                        if (playbackState == Player.STATE_READY) {
                            _connection.value = StreamConnection.FINE
                            volumeBooster.attachSession(audioSessionId)
                        }
                        if (playbackState == Player.STATE_ENDED) {
                            recordProgress(force = true, ended = true)
                            // Registered before the screen's listener, so this is set by the time it asks.
                            if (_sleepTimer.value == SleepTimer.EndOfEpisode) {
                                endedBySleepTimer = true
                                setSleepTimer(null)
                            }
                        }
                    }
                })
            }
    }

    private fun recordProgress(force: Boolean, ended: Boolean = false) {
        val item = _nowPlaying.value ?: return
        val active: Player = if (castConnected) {
            val remote = castPlayer ?: return
            // The screen may already describe the next item while the TV still plays the last one.
            if (remote.currentMediaItem?.mediaId != item.key) return
            remote
        } else {
            if (!localPlayerCreated) return
            val playingUri = player.currentMediaItem?.localConfiguration?.uri ?: return
            // The screen may already describe the next item while the player still plays the last one.
            if (playingUri != Uri.parse(item.mediaUri)) return
            player
        }
        val duration = active.duration.takeIf { it != C.TIME_UNSET && it > 0 } ?: return
        val position = if (ended) duration else active.currentPosition.coerceAtLeast(0L)
        saveProgress(item, position, duration, force)
    }

    /** Saves the TV's last known position when the session ends (its player is empty by then). */
    private fun recordProgressAt(position: Long, duration: Long) {
        val item = _nowPlaying.value ?: return
        if (castRequestedKey != item.key || duration <= 0L) return
        saveProgress(item, position, duration, force = true)
    }

    private fun saveProgress(item: NowPlaying, position: Long, duration: Long, force: Boolean) {
        if (position < WatchProgress.MIN_SAVED_POSITION_MS) return
        // An imported file is not a title: it would show up in Continue Watching and History with
        // nothing to open.
        if (item.mediaType == LOCAL_MEDIA_TYPE) return
        // Watch history is paused: nothing is recorded, so nothing is queued next either.
        if (appSettingsStore.current.pauseWatchHistory) return

        val key = item.key
        val completed = position.toFloat() / duration >= WatchProgress.COMPLETION_FRACTION
        if (completed && completionRecordedFor == key) return
        if (!force && !completed && abs(position - lastSavedPositionMs) < PROGRESS_SAVE_INTERVAL_MS) return

        lastSavedPositionMs = position
        watchProgressRepository.record(
            WatchProgress(
                tmdbId = item.tmdbId,
                mediaType = item.mediaType,
                season = item.season,
                episode = item.episode,
                title = item.title,
                episodeTitle = item.episodeTitle,
                posterPath = item.posterPath,
                backdropPath = item.backdropPath,
                stillPath = item.stillPath,
                positionMs = position,
                durationMs = duration,
                completed = completed
            )
        )
        if (completed) {
            completionRecordedFor = key
            queueNext(item)
        }
    }

    /** Surfaces the following episode in Continue Watching once this one is finished. */
    private fun queueNext(item: NowPlaying) {
        val next = item.next ?: return
        scope.launch {
            val existing = watchProgressRepository.get(item.mediaType, item.tmdbId, next.season, next.episode)
            if (existing?.completed == true) return@launch
            val queuedAt = System.currentTimeMillis() + 1
            watchProgressRepository.record(
                existing?.copy(updatedAt = queuedAt) ?: WatchProgress(
                    tmdbId = item.tmdbId,
                    mediaType = item.mediaType,
                    season = next.season,
                    episode = next.episode,
                    title = item.title,
                    episodeTitle = next.title,
                    posterPath = item.posterPath,
                    backdropPath = item.backdropPath,
                    stillPath = next.stillPath,
                    updatedAt = queuedAt
                )
            )
        }
    }

    private companion object {
        val sessionLock = Any()
        const val TAG = "PlaybackSession"
        const val PROGRESS_TICK_MS = 1_000L
        const val MAX_RECONNECT_ATTEMPTS = 3
        const val RECONNECT_STEP_MS = 3_000L
        /** Attempts, at most [MAX_RECONNECT_WAIT_MS] apart, on a network that does not reach the internet. */
        const val MAX_WEAK_RECONNECT_ATTEMPTS = 12
        const val MAX_RECONNECT_WAIT_MS = 10_000L
        /** A network that has only just come back often drops the first request. */
        const val NETWORK_SETTLE_MS = 1_000L
        const val PROGRESS_SAVE_INTERVAL_MS = 10_000L
        /** How long a surface change is given to settle before a paused frame is asked for again. */
        const val GRAPH_REDRAW_SETTLE_MS = 250L

        /** How long a player replaced mid-playback is kept for the views still detaching from it. */
        const val OLD_PLAYER_RELEASE_DELAY_MS = 2_000L
        const val VOLUME_STEP = 0.05
        /** Receivers load every track with the media; keep the list short. */
        const val MAX_CAST_SUBTITLES = 12

        /** MediaSession id: stable, so the system and Android Auto remember the session. */
        const val SESSION_ID = "OpenStream"
        const val SESSION_REQUEST_CODE = 41

        const val EXTRA_MEDIA_TYPE = "openstream.media_type"
        const val EXTRA_TMDB_ID = "openstream.tmdb_id"
        const val EXTRA_SEASON = "openstream.season"
        const val EXTRA_EPISODE = "openstream.episode"
        const val EXTRA_SOURCE_URI = "openstream.source_uri"
        const val EXTRA_DOWNLOAD_ID = "openstream.download_id"
        const val EXTRA_TITLE = "openstream.title"
        const val EXTRA_EPISODE_TITLE = "openstream.episode_title"
        const val EXTRA_POSTER = "openstream.poster"
        const val EXTRA_BACKDROP = "openstream.backdrop"
        const val EXTRA_STILL = "openstream.still"
        const val EXTRA_SERVER_ID = "openstream.server_id"
        const val EXTRA_PROVIDER_ID = "openstream.provider_id"
        const val EXTRA_PROVIDER_NAME = "openstream.provider_name"
        const val EXTRA_SERVER_NAME = "openstream.server_name"
        const val EXTRA_SERVER_QUALITY = "openstream.server_quality"
    }
}

/** A source's request headers and the site they were given for; see setRequestHeaders. */
private class StreamRequestHeaders(
    private val all: Map<String, String>,
    private val site: String?
) {
    /** Without the source's credentials, for hosts outside [site]. */
    private val presentation: Map<String, String> =
        all.filterKeys { name -> name.lowercase() !in CREDENTIAL_HEADERS }

    fun forUri(uri: Uri): Map<String, String> {
        if (site == null || presentation.size == all.size) return all
        return if (siteOf(uri.toString()) == site) all else presentation
    }

    companion object {
        val NONE = StreamRequestHeaders(emptyMap(), null)
        private val CREDENTIAL_HEADERS = setOf("cookie", "authorization")

        fun of(headers: Map<String, String>, streamUrl: String?) =
            if (headers.isEmpty()) NONE else StreamRequestHeaders(headers, streamUrl?.let(::siteOf))

        /** The registrable domain (example.co.uk for cdn.example.co.uk), or the host for an IP. */
        private fun siteOf(url: String): String? {
            val parsed = url.toHttpUrlOrNull() ?: return null
            return parsed.topPrivateDomain() ?: parsed.host
        }
    }
}
