package com.ivor.openstream.presentation.player

import android.app.Activity
import android.content.pm.ActivityInfo
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DataUsage
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.media3.common.util.UnstableApi
import coil3.compose.AsyncImage
import com.ivor.openstream.R
import com.ivor.openstream.data.remote.model.SubtitleDto
import com.ivor.openstream.data.settings.PipAction
import com.ivor.openstream.domain.model.forDuration
import com.ivor.openstream.presentation.components.ArtworkTheme
import com.ivor.openstream.presentation.components.ExpressiveBackButton
import com.ivor.openstream.presentation.components.ExpressiveMotion
import com.ivor.openstream.presentation.components.LocalIgnoreSafeAreas
import com.ivor.openstream.presentation.components.LocalWindowWidthClass
import com.ivor.openstream.presentation.components.TitlePreviews
import com.ivor.openstream.presentation.components.applyAppWindowChrome
import com.ivor.openstream.presentation.components.applyImmersiveWindowChrome
import com.ivor.openstream.presentation.lists.AddToListSheet
import com.ivor.openstream.presentation.player.components.CastDeviceSheet
import com.ivor.openstream.presentation.player.components.CastPlaybackView
import com.ivor.openstream.presentation.player.components.ExoPlayerView
import com.ivor.openstream.presentation.player.components.MANUAL_SKIP_MS
import com.ivor.openstream.presentation.player.components.PlayerInfoPanel
import com.ivor.openstream.presentation.player.components.PlayerInfoSections
import com.ivor.openstream.presentation.player.components.SourcesPageActions
import com.ivor.openstream.presentation.player.components.SourcesPanel
import com.ivor.openstream.presentation.player.components.UpNextOverlay
import com.ivor.openstream.presentation.player.components.UpNextTakeover
import com.ivor.openstream.presentation.player.session.LocalVideoFlight
import com.ivor.openstream.presentation.player.session.carriedVideo
import com.ivor.openstream.presentation.player.session.leavingPlayer
import com.ivor.openstream.presentation.tv.TV_BACKDROP_BASE
import com.ivor.openstream.presentation.tv.TvButton
import com.ivor.openstream.presentation.tv.TvOutlinedButton
import com.ivor.openstream.presentation.tv.TvPlayerLoading
import com.ivor.openstream.presentation.tv.TvPlayerLoadingStatus
import com.ivor.openstream.ui.theme.onScrim
import kotlinx.coroutines.flow.collect

/**
 * How far into a title a resume has to be before the chip offers to start over. A few seconds in is
 * not a decision the viewer made, and a chip for it would only be in the way.
 */
private const val RESUME_CHIP_MIN_MS = 15_000L

@androidx.annotation.OptIn(UnstableApi::class)
@kotlin.OptIn(ExperimentalMaterial3ExpressiveApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PlayerScreen(
    mediaType: String,
    tmdbId: Int,
    season: Int,
    episode: Int,
    downloadId: String? = null,
    localMediaId: Long? = null,
    onBackClick: () -> Unit,
    onEpisodeClick: (season: Int, episode: Int) -> Unit,
    onOpenDetails: (mediaType: String, id: Int) -> Unit = { _, _ -> },
    onOpenTitle: (id: Int, mediaType: String) -> Unit = { _, _ -> },
    /** Android TV: the player gets D-pad controls, media notifications and a leanback start. */
    tvControls: Boolean = false,
    viewModel: PlayerViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val activity = context as? Activity
    
    // Collect specific state updates
    val nextEpisodes by viewModel.nextEpisodes.collectAsState()
    val isLoadingEpisodes by viewModel.isLoadingEpisodes.collectAsState()
    val remoteSubtitles by viewModel.remoteSubtitles.collectAsState()
    val mediaDetails by viewModel.mediaDetails.collectAsState()
    val currentEpisode by viewModel.currentEpisode.collectAsState()
    val captionSettings by viewModel.captionSettings.collectAsState()
    val videoShaders by viewModel.videoShaders.collectAsState()
    val videoShaderHidden by viewModel.videoShaderHidden.collectAsState()
    val connection by viewModel.connection.collectAsState()
    val nativeHdr by viewModel.nativeHdr.collectAsState()
    val playerGeneration by viewModel.playerGeneration.collectAsState()
    val serversState by viewModel.serversState.collectAsState()
    val activeServer by viewModel.activeServer.collectAsState()
    val currentDownload by viewModel.currentDownload.collectAsState()
    val startPositionMs by viewModel.startPositionMs.collectAsState()
    val nextEpisode by viewModel.nextEpisode.collectAsState()
    val preferredAudioLanguage by viewModel.preferredAudioLanguage.collectAsState()
    val seasonEpisodes by viewModel.seasonEpisodes.collectAsState()
    val episodeProgress by viewModel.episodeProgress.collectAsState()
    val isSaved by viewModel.isSaved.collectAsState()
    val saveLists by viewModel.lists.collectAsState()
    val memberOf by viewModel.memberOf.collectAsState()
    var showListSheet by remember { mutableStateOf(false) }
    val sleepTimer by viewModel.sleepTimer.collectAsState()
    val appSettings by viewModel.appSettings.collectAsState()
    val preferredSubtitleLanguage by viewModel.preferredSubtitleLanguage.collectAsState()
    val skipSegments by viewModel.skipSegments.collectAsState()
    val castStatus by viewModel.castStatus.collectAsState()
    val castError by viewModel.castError.collectAsState()
    val castLoading by viewModel.castLoading.collectAsState()
    val castSubtitles by viewModel.castSubtitles.collectAsState()
    val castStreamOptions by viewModel.castStreamOptions.collectAsState()
    val isCasting = castStatus.isCasting
    var showCastSheet by remember { mutableStateOf(false) }
    val enterPictureInPicture = rememberEnterPictureInPicture()

    val isLocalOrDownloaded = downloadId != null || localMediaId != null
    var localVideoUrl by rememberSaveable(tmdbId, season, episode, downloadId, localMediaId) {
        mutableStateOf<String?>(null)
    }
    var downloadMimeType by rememberSaveable(tmdbId, season, episode, downloadId, localMediaId) {
        mutableStateOf<String?>(null)
    }
    var isResolvingLocalUri by remember(tmdbId, season, episode, downloadId, localMediaId) {
        mutableStateOf(isLocalOrDownloaded)
    }
    var showServerPicker by rememberSaveable(tmdbId, season, episode, downloadId, localMediaId) {
        mutableStateOf(false)
    }
    var resumePositionMs by rememberSaveable(tmdbId, season, episode, downloadId, localMediaId) {
        mutableLongStateOf(0L)
    }
    // The position this session actually resumed from, for the chip that offers to start over. Not
    // saveable on purpose: after a rotation the chip has had its chance, and the position itself is
    // kept by [resumePositionMs].
    var resumedFromMs by remember(tmdbId, season, episode, downloadId, localMediaId) {
        mutableStateOf<Long?>(null)
    }
    var sessionPlaybackSpeed by rememberSaveable(tmdbId, season, episode, downloadId, localMediaId) {
        mutableFloatStateOf(viewModel.appSettings.value.defaultSpeed)
    }
    val snackbarHostState = remember { SnackbarHostState() }

    val providerSubtitles = remember(activeServer) {
        activeServer?.subtitles.orEmpty().mapIndexed { index, subtitle ->
            SubtitleDto(
                id = "provider_${activeServer?.id}_$index",
                url = subtitle.url,
                display = subtitle.label,
                language = subtitle.language,
                source = activeServer?.providerName,
                headers = subtitle.headers
            )
        }
    }
    val allSubtitles = remember(remoteSubtitles, providerSubtitles) {
        (providerSubtitles + remoteSubtitles).distinctBy { it.url }
    }
    // The TV gets the same subtitles, starting with the remembered language.
    LaunchedEffect(allSubtitles, preferredSubtitleLanguage) {
        viewModel.setCastSubtitleCandidates(allSubtitles, preferredSubtitleLanguage)
    }
    // Hold playback until the saved position is known so a resume never starts from zero.
    val videoUrl = (localVideoUrl ?: activeServer?.url)?.takeIf { startPositionMs != null }
    var showUpNext by remember(tmdbId, season, episode) { mutableStateOf(false) }

    LaunchedEffect(videoUrl) {
        videoUrl?.let { viewModel.onMediaLoaded(it, downloadId) }
    }

    LaunchedEffect(startPositionMs) {
        val saved = startPositionMs ?: return@LaunchedEffect
        if (resumePositionMs == 0L && saved > 0L) {
            resumePositionMs = saved
            if (saved >= RESUME_CHIP_MIN_MS) resumedFromMs = saved
        }
    }

    // Fullscreen state
    var isFullscreen by rememberSaveable { mutableStateOf(false) }
    var isRotationLocked by rememberSaveable { mutableStateOf(false) }
    val isInPictureInPicture = rememberIsInPictureInPicture()
    // Picture-in-picture shows the bare video, exactly like fullscreen minus the chrome.
    // A TV never shows the phone's info panel under the video, not even while a source is found.
    val isImmersive = isFullscreen || isInPictureInPicture || tvControls
    var isVideoPlaying by remember { mutableStateOf(false) }

    PictureInPictureEffect(
        enabled = videoUrl != null && !isCasting,
        isPlaying = isVideoPlaying,
        onTogglePlayback = {
            viewModel.player.playWhenReady = !viewModel.player.playWhenReady
        },
        leftAction = appSettings.pipLeftAction,
        rightAction = appSettings.pipRightAction,
        seekStepSeconds = appSettings.seekStepSeconds,
        canGoNext = nextEpisode != null,
        onAction = { action ->
            val player = viewModel.player
            val position = player.currentPosition.coerceAtLeast(0L)
            val stepMs = appSettings.seekStepSeconds * 1_000L
            when (action) {
                PipAction.REWIND -> player.seekTo((position - stepMs).coerceAtLeast(0L))
                PipAction.FORWARD -> player.seekTo(position + stepMs)
                PipAction.NEXT_EPISODE -> nextEpisode?.let { onEpisodeClick(it.season, it.episode) }
                PipAction.SKIP_INTRO -> {
                    // The segment playing now (AniSkip), else the same jump as the manual skip.
                    val segments = activeServer?.skipSegments?.takeIf { it.isNotEmpty() } ?: skipSegments
                    val segment = segments.forDuration(player.duration.coerceAtLeast(0L))
                        .firstOrNull { position >= it.startMs && position < it.endMs - 1_000 }
                    player.seekTo(segment?.endMs ?: (position + MANUAL_SKIP_MS))
                }
            }
        }
    )

    // Trigger data fetch
    LaunchedEffect(tmdbId, season, episode, downloadId, localMediaId) {
        if (localMediaId != null) {
            isResolvingLocalUri = true
            val item = viewModel.getLocalMedia(localMediaId)
            if (item != null) {
                localVideoUrl = item.uri
            }
            isResolvingLocalUri = false
            viewModel.loadLocalMedia(localMediaId)
        } else {
            if (downloadId != null) {
                isResolvingLocalUri = true
                val uri = viewModel.getPlaybackUri(downloadId)
                downloadMimeType = viewModel.getPlaybackMimeType(downloadId)
                if (uri != null) {
                    localVideoUrl = uri
                }
                isResolvingLocalUri = false
            }
            viewModel.loadSeasonDetails(
                mediaType = mediaType,
                tmdbId = tmdbId,
                seasonNumber = season,
                currentEpisodeNumber = episode,
                resolveStreams = downloadId == null
            )
        }
    }

    // Offered on a connection too slow for the source that is playing.
    val lighterServer = remember(serversState, activeServer, downloadId, localMediaId) {
        if (downloadId == null && localMediaId == null) viewModel.lighterServer() else null
    }

    // Read in composition: the snackbar is shown from a coroutine where stringResource is unavailable.
    val sourcesActionLabel = stringResource(R.string.sheet_sources)
    val noHealthyMessage = stringResource(R.string.player_no_healthy_action)
    LaunchedEffect(Unit) {
        viewModel.playerEvents.collect { message ->
            val needsSourceAction = message == noHealthyMessage
            val result = snackbarHostState.showSnackbar(
                message = message,
                actionLabel = if (needsSourceAction) sourcesActionLabel else null,
                duration = if (needsSourceAction) SnackbarDuration.Long else SnackbarDuration.Short
            )
            if (result == SnackbarResult.ActionPerformed) {
                showServerPicker = true
            }
        }
    }
    
    // Dynamic Title for Player HUD
    val playerTitle = if (localMediaId != null) {
        mediaDetails?.name ?: stringResource(R.string.local_file)
    } else if (mediaType == "movie") {
        mediaDetails?.name ?: stringResource(R.string.details_movie)
    } else {
        mediaDetails?.name ?: stringResource(R.string.player_show_fallback)
    }
    val playerSubtitle = if (localMediaId != null || mediaType == "movie") "" else {
        val epName = currentEpisode?.name ?: stringResource(R.string.misc_episode_number, episode)
        if (tvControls) "S$season:E$episode • $epName"
        else "${stringResource(R.string.episode_in_words, season, episode)} · $epName"
    }

    val ignoreSafeAreas = LocalIgnoreSafeAreas.current
    val latestIgnoreSafeAreas by rememberUpdatedState(ignoreSafeAreas)

    // Fullscreen management
    fun enterFullscreen() {
        activity?.let { act ->
            act.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            applyImmersiveWindowChrome(act.window)
        }
        isFullscreen = true
    }

    // Fullscreen follows the sensor between both landscape sides; locking pins the current side.
    fun toggleRotationLock() {
        val act = activity ?: return
        isRotationLocked = !isRotationLocked
        act.requestedOrientation = if (isRotationLocked) {
            @Suppress("DEPRECATION")
            val rotation = act.windowManager.defaultDisplay.rotation
            if (rotation == android.view.Surface.ROTATION_270) {
                ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE
            } else {
                ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
            }
        } else {
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        }
    }

    fun exitFullscreen() {
        isRotationLocked = false
        activity?.let { act ->
            act.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            // Back to the app's own window: edge-to-edge, and bars hidden if the viewer chose to
            // ignore safe areas. Showing them unconditionally undid that setting on every exit.
            applyAppWindowChrome(act.window, latestIgnoreSafeAreas)
        }
        isFullscreen = false
    }

    // The video is on the TV: the phone shows remote controls inline, not a fullscreen player.
    LaunchedEffect(isCasting) {
        if (isCasting && isFullscreen) exitFullscreen()
    }

    // On a TV the player opens immersive: a 10-foot screen has no use for the surrounding chrome.
    LaunchedEffect(tvControls) {
        if (tvControls && !isFullscreen) enterFullscreen()
    }

    DisposableEffect(activity, nativeHdr, isCasting) {
        val window = activity?.window
        val previous = window?.colorMode
        if (nativeHdr && !isCasting) window?.colorMode = ActivityInfo.COLOR_MODE_HDR
        onDispose {
            if (window != null && previous != null && nativeHdr && !isCasting) window.colorMode = previous
        }
    }

    // Handle back press in fullscreen -- exit fullscreen instead of navigating back
    BackHandler(enabled = !tvControls && isFullscreen) {
        exitFullscreen()
    }
    // Android TV: closing an open source picker leaves the player.
    BackHandler(enabled = tvControls && showServerPicker) {
        showServerPicker = false
    }

    // Clean up on dispose
    DisposableEffect(Unit) {
        onDispose {
            activity?.let { act ->
                act.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                val window = act.window
                applyAppWindowChrome(window, latestIgnoreSafeAreas)
                // Hand brightness back to the system after the player's swipe gesture.
                window.attributes = window.attributes.apply {
                    screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                }
            }
        }
    }

    LaunchedEffect(mediaType, tmdbId, season, episode, nextEpisode?.season, nextEpisode?.episode, isLocalOrDownloaded) {
        if (!isLocalOrDownloaded) nextEpisode?.let { upcoming ->
            viewModel.warmNextEpisode(mediaType, tmdbId, season, episode, upcoming)
        }
    }

    val onNextClick: (() -> Unit)? = nextEpisode?.let { target ->
        { onEpisodeClick(target.season, target.episode) }
    }

    // Ask before a stream runs on mobile data, once per app run, with a way out of the dialog.
    val dataWarningMessage = stringResource(R.string.st_data_mobile_now_hint)
    var showDataWarning by remember { mutableStateOf(false) }
    LaunchedEffect(videoUrl, appSettings.warnBeforeMeteredStream) {
        if (videoUrl != null && appSettings.warnBeforeMeteredStream) {
            if (viewModel.shouldWarnBeforeStreaming()) showDataWarning = true
        }
    }
    if (showDataWarning) {
        if (tvControls) {
            // TV: the same question as an in-place overlay with a focus ring on each
            // answer, instead of an AlertDialog — a remote cannot dismiss a dialog
            // window, and focus would be trapped behind the video surface.
            val dataWarningTitle = stringResource(R.string.st_data_mobile_now)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.65f)),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    shape = MaterialTheme.shapes.extraLarge,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.widthIn(max = 520.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(28.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                Icons.Default.DataUsage,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Text(dataWarningTitle, style = MaterialTheme.typography.headlineSmall)
                        }
                        Text(dataWarningMessage, style = MaterialTheme.typography.bodyMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            TvButton(onClick = {
                                viewModel.markDataWarningAnswered()
                                showDataWarning = false
                            }) {
                                Text(stringResource(R.string.action_continue_anyway))
                            }
                            TvOutlinedButton(onClick = {
                                // Lower the ceiling for this playback and stop asking on this network.
                                viewModel.markDataWarningAnswered()
                                viewModel.setWarnBeforeMeteredStream(false)
                                viewModel.capVideoHeight(480)
                                showDataWarning = false
                            }) {
                                Text(stringResource(R.string.action_play_small, 480))
                            }
                        }
                    }
                }
            }
        } else {
            // Phone only (guarded above by the tvControls branch): an AlertDialog
            // window works under touch, and a TV never reaches this branch.
            AlertDialog(
            onDismissRequest = { viewModel.markDataWarningAnswered(); showDataWarning = false },
            icon = { Icon(Icons.Default.DataUsage, contentDescription = null) },
            title = { Text(stringResource(R.string.st_data_mobile_now)) },
            text = { Text(dataWarningMessage) },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.markDataWarningAnswered()
                    showDataWarning = false
                }) { Text(stringResource(R.string.action_continue_anyway)) }
            },
            dismissButton = {
                TextButton(onClick = {
                    // Lower the ceiling for this playback and stop asking on this network.
                    viewModel.markDataWarningAnswered()
                    viewModel.setWarnBeforeMeteredStream(false)
                    viewModel.capVideoHeight(480)
                    showDataWarning = false
                }) { Text(stringResource(R.string.action_play_small, 480)) }
            }
        )
        }
    }

    val sourceActions = SourcesPageActions(
        onSelect = { server ->
            viewModel.selectServer(server.id)
            showServerPicker = false
        },
        onRetry = viewModel::retryResolution,
        onDownload = { server ->
            viewModel.downloadVideo(server)
        }
    )

    val flight = LocalVideoFlight.current
    val screen: @Composable () -> Unit = {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .leavingPlayer(flight)
            .background(MaterialTheme.colorScheme.background)
    ) {
        // One Box for every layout, so switching between them (rotation, fullscreen) only changes
        // sizes and never recreates the video view.
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(if (isImmersive) PaddingValues(0.dp) else WindowInsets.statusBars.asPaddingValues())
        ) {
            // Wide windows (tablets in landscape, desktop) use YouTube's desktop layout: the video in
            // the top-left corner with what's playing under it, and the queue in a column on the right.
            // Narrower ones stack everything under a full-width 16:9 video.
            // Expanded starts at 840.dp, matching the previous hand-rolled breakpoint exactly.
            // The window class can still say Expanded for a frame while this box is far smaller (the
            // window growing back from picture-in-picture), so the box's own width must fit too;
            // otherwise the queue column is wider than the box and the sizes below go negative.
            val wide = LocalWindowWidthClass.current == WindowWidthSizeClass.Expanded && maxWidth >= 840.dp
            val sideBySide = !isImmersive && wide
            val gutter = if (wide) 16.dp else 0.dp
            val queueWidth = if (wide) (maxWidth * 0.32f).coerceIn(340.dp, 420.dp) else 0.dp
            val columnWidth = (maxWidth - queueWidth - gutter).coerceAtLeast(0.dp)
            val filmHeight = if (wide) {
                // Leaves room under the video for the title and actions.
                min((columnWidth - gutter) * 9f / 16f, maxHeight * 0.66f).coerceAtLeast(0.dp)
            } else {
                // Tall tablets in portrait would otherwise give the video half the screen.
                min(maxWidth * 9f / 16f, maxHeight * 0.45f)
            }
            val videoWidth = if (wide) filmHeight * 16f / 9f else maxWidth
            // There is no video to keep in shape while it plays on a TV, so the remote gets more room.
            val remoteRoom by animateDpAsState(
                if (isCasting && !wide && !isImmersive) (min(maxWidth, maxHeight * 0.52f) - filmHeight).coerceAtLeast(0.dp) else 0.dp,
                ExpressiveMotion.effectsSpec(),
                label = "Remote room"
            )
            val videoHeight = filmHeight + remoteRoom

            // 1. Video Player Area - Always present, size depends on isFullscreen
            // Fades follow the theme (instant with reduced motion).
            val videoFade = ExpressiveMotion.finiteEffectsSpec()
            val videoModifier = if (isImmersive) {
                Modifier.fillMaxSize()
            } else {
                Modifier
                    .align(if (sideBySide) Alignment.TopStart else Alignment.TopCenter)
                    .padding(start = gutter, top = gutter)
                    .size(width = videoWidth, height = videoHeight)
            }

            Box(
                modifier = videoModifier
                    .carriedVideo(flight)
                    .background(MaterialTheme.colorScheme.scrim)
            ) {
            AnimatedContent(
                targetState = videoUrl != null,
                transitionSpec = {
                    fadeIn(videoFade) togetherWith
                    fadeOut(videoFade)
                },
                label = "PlayerState"
            ) { hasUrl ->
                // Capture the live url so the exiting transition frame (where
                // targetState still says "has url" but it was just cleared on an
                // episode switch) can't dereference a null and crash.
                val currentUrl = videoUrl
                if (hasUrl && currentUrl != null && isCasting) {
                    CastPlaybackView(
                        castPlayer = viewModel.castPlayer ?: return@AnimatedContent,
                        deviceName = castStatus.deviceName.orEmpty(),
                        artworkUrl = (currentEpisode?.stillPath ?: mediaDetails?.backdropPath)
                            ?.let { "https://image.tmdb.org/t/p/w1280$it" },
                        isLoading = castLoading,
                        error = castError,
                        subtitles = castSubtitles,
                        streamOptions = castStreamOptions,
                        seekStepSeconds = appSettings.seekStepSeconds,
                        onSelectSubtitle = viewModel::selectCastSubtitle,
                        onSelectQuality = viewModel::selectCastQuality,
                        onSelectAudio = viewModel::selectCastAudio,
                        onRetry = viewModel::retryCast,
                        onChooseSource = { showServerPicker = true }.takeIf { !isLocalOrDownloaded },
                        onNextClick = onNextClick,
                        onBackClick = onBackClick,
                        onCastClick = { showCastSheet = true }.takeIf { !tvControls },
                        onPlaybackEnded = {
                            val stoppedBySleepTimer = viewModel.consumeEndedBySleepTimer()
                            showUpNext = nextEpisode != null && appSettings.autoPlayNext && !stoppedBySleepTimer
                        },
                        onPlaybackReady = viewModel::onPlaybackReady,
                        modifier = Modifier.fillMaxSize()
                    )
                } else if (hasUrl && currentUrl != null) {
                    val localPlayer = remember(viewModel, playerGeneration) { viewModel.player }
                    key(currentUrl) {
                        ExoPlayerView(
                            videoUrl = currentUrl,
                            title = playerTitle,
                            subtitle = playerSubtitle,
                            requestHeaders = activeServer?.headers.orEmpty(),
                            exoPlayer = localPlayer,
                            smoothMotion = viewModel.smoothMotion,
                            applyRequestHeaders = viewModel::applyRequestHeaders,
                            isFullscreen = isFullscreen,
                            onFullscreenToggle = {
                                if (isFullscreen) exitFullscreen() else enterFullscreen()
                            },
                            onBackClick = {
                                if (isFullscreen) exitFullscreen() else onBackClick()
                            },
                            modifier = Modifier.fillMaxSize(),
                            remoteSubtitles = allSubtitles,
                            sourceLabel = when {
                                localMediaId != null -> stringResource(R.string.local_file)
                                downloadId != null -> stringResource(R.string.dl_offline_copy)
                                else -> activeServer?.name
                            },
                            sourceSummary = when {
                                localMediaId != null || downloadId != null -> stringResource(R.string.dl_stored_device)
                                else -> activeServer?.sourceDetails(LocalContext.current)
                            },
                            serversState = serversState,
                            canChangeSource = !isLocalOrDownloaded,
                            initialPositionMs = resumePositionMs,
                            onPositionChanged = { resumePositionMs = it },
                            onPlaybackEnded = {
                                // Always consumed, so a sleep-timer stop never leaks into the next ending.
                                val stoppedBySleepTimer = viewModel.consumeEndedBySleepTimer()
                                showUpNext = nextEpisode != null && appSettings.autoPlayNext && !stoppedBySleepTimer
                            },
                            isRotationLocked = isRotationLocked,
                            onRotationLockToggle = { toggleRotationLock() },
                            sleepTimer = sleepTimer,
                            onSleepTimerChange = viewModel::setSleepTimer,
                            seekStepSeconds = appSettings.seekStepSeconds,
                            preferredSubtitleLanguage = preferredSubtitleLanguage,
                            onSubtitleLanguageChosen = viewModel::setPreferredSubtitleLanguage,
                            // Times from the source itself beat AniSkip's crowd-sourced ones.
                            skipSegments = activeServer?.skipSegments?.takeIf { it.isNotEmpty() } ?: skipSegments,
                            showSkipButton = appSettings.showSkipButton,
                            upNextVisible = showUpNext && nextEpisode != null,
                            episodes = if (mediaType == "movie") emptyList() else seasonEpisodes,
                            currentEpisodeNumber = episode,
                            episodeProgress = episodeProgress,
                            onEpisodeSelected = { picked -> onEpisodeClick(picked.seasonNumber, picked.episodeNumber) },
                            onIsPlayingChanged = { isVideoPlaying = it },
                            isInPictureInPicture = isInPictureInPicture,
                            nativeHdr = nativeHdr,
                            initialPlaybackSpeed = sessionPlaybackSpeed,
                            onPlaybackSpeedChanged = { sessionPlaybackSpeed = it },
                            sourceActions = sourceActions,
                            onNextClick = onNextClick,
                            captionSettings = captionSettings,
                            originalLanguage = mediaDetails?.originalLanguage,
                            preferredAudioLanguage = preferredAudioLanguage,
                            onAudioLanguageChosen = viewModel::setPreferredAudioLanguage,
                            onCaptionSettingsChange = viewModel::updateCaptionSettings,
                            onPlaybackError = { error ->
                                if (!isLocalOrDownloaded) {
                                    viewModel.onPlaybackError(error)
                                    showServerPicker = viewModel.activeServer.value == null
                                }
                            },
                            onPlaybackReady = viewModel::onPlaybackReady,
                            connection = connection,
                            lighterSourceQuality = lighterServer?.quality?.label,
                            onUseLighterSource = { lighterServer?.let { viewModel.selectServer(it.id) } },
                            // TV: no cast sheet (a ModalBottomSheet a remote cannot operate);
                            // casting starts on the phone, and ''play here'' is the TV answer.
                            onCastClick = { showCastSheet = true }.takeIf { castStatus.supported && !tvControls },
                            onPictureInPictureClick = enterPictureInPicture,
                            loadSubtitleText = viewModel::loadSubtitleText,
                            keepPlayingInBackground = appSettings.keepPlayingInBackground,
                            volumeBoostPercent = appSettings.volumeBoostPercent,
                            onVolumeBoostChange = viewModel::setVolumeBoostPercent,
                            videoShaders = videoShaders,
                            onPreviewVideoShaders = viewModel::previewVideoShaders,
                            onVideoShadersChange = viewModel::setVideoShaders,
                            videoShaderHidden = videoShaderHidden,
                            onVideoShaderHiddenChange = viewModel::setVideoShaderHidden,
                            videoGestures = appSettings.videoGestures,
                            resumedFromMs = resumedFromMs,
                            onPlayFromStart = {
                                resumedFromMs = null
                                resumePositionMs = 0L
                                viewModel.player.seekTo(0L)
                                viewModel.player.play()
                            },
                            // Downloads and local files have no stream another app could open.
                            onOpenExternalPlayer = if (activeServer != null) {
                                { viewModel.openInExternalPlayer(context) }
                            } else {
                                null
                            },
                            dpadControls = tvControls,
                            artworkUri = (currentEpisode?.stillPath ?: mediaDetails?.backdropPath)
                                ?.let { "https://image.tmdb.org/t/p/w1280$it" },
                            mimeType = if (isLocalOrDownloaded) downloadMimeType else activeServer?.mimeType
                        )
                    }
                } else if (tvControls) {
                    val isMovie = mediaType == "movie" || localMediaId != null
                    val runtime = if (isMovie) mediaDetails?.runtime else currentEpisode?.runtime
                    val rating = (if (isMovie) mediaDetails?.voteAverage else currentEpisode?.voteAverage)
                        ?.takeIf { it > 0 }
                    TvPlayerLoading(
                        showName = mediaDetails?.name.takeIf { !isMovie },
                        title = if (isMovie) playerTitle else {
                            currentEpisode?.name ?: stringResource(R.string.misc_episode_number, episode)
                        },
                        meta = listOfNotNull(
                            if (isMovie) mediaDetails?.date?.take(4)?.takeIf { it.isNotBlank() }
                            else stringResource(R.string.li_episode_code, season, episode),
                            runtime?.let { stringResource(R.string.misc_runtime_min, it) },
                            rating?.let { "★ %.1f".format(it) }
                        ).joinToString("  ·  "),
                        overview = (if (isMovie) mediaDetails?.overview else currentEpisode?.overview)
                            ?.takeIf { it.isNotBlank() } ?: mediaDetails?.overview,
                        imageUrl = (currentEpisode?.stillPath?.takeIf { !isMovie } ?: mediaDetails?.backdropPath)
                            ?.let { "$TV_BACKDROP_BASE$it" },
                        status = if (isResolvingLocalUri) TvPlayerLoadingStatus.OpeningOffline else when (val state = serversState) {
                            is ServersState.Resolving -> TvPlayerLoadingStatus.Searching(
                                found = state.servers.size,
                                checked = state.completedProviders,
                                total = state.totalProviders
                            )
                            // A picked source is only waiting for the saved position.
                            is ServersState.Ready -> if (activeServer == null) {
                                TvPlayerLoadingStatus.ChooseSource
                            } else {
                                TvPlayerLoadingStatus.Preparing
                            }
                            is ServersState.Empty -> TvPlayerLoadingStatus.NothingFound
                            ServersState.Idle -> TvPlayerLoadingStatus.Preparing
                        },
                        onChooseSource = { showServerPicker = true },
                        onRetry = viewModel::retryResolution
                    )
                } else {
                    Box(Modifier.fillMaxSize()) {
                        // Resolution / Loading Overlay (Cinematic)
                        AnimatedContent(
                            targetState = true,
                            label = "LoadingOverlay"
                        ) { _ ->
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(MaterialTheme.colorScheme.scrim)
                            ) {
                                // Blurred Backdrop
                                val backdropPath = mediaDetails?.backdropPath
                                // Hoisted: draw blocks aren't composable and can't read the theme.
                                val backdropScrim = MaterialTheme.colorScheme.scrim
                                if (backdropPath != null) {
                                    AsyncImage(
                                        model = "https://image.tmdb.org/t/p/w1280$backdropPath",
                                        contentDescription = null,
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .blur(20.dp)
                                            .drawWithContent {
                                                drawContent()
                                                drawRect(
                                                    brush = Brush.verticalGradient(
                                                        colors = listOf(
                                                            backdropScrim.copy(alpha = 0.5f),
                                                            backdropScrim.copy(alpha = 0.8f)
                                                        )
                                                    ),
                                                    blendMode = BlendMode.SrcOver
                                                )
                                            },
                                        contentScale = ContentScale.Crop,
                                        alpha = 0.7f
                                    )
                                }

                                // Centered loading content. Inline it has to fit a 16:9 box about
                                // 200dp tall, so type and spacing stay compact there.
                                Column(
                                    modifier = Modifier
                                        .align(Alignment.Center)
                                        .padding(horizontal = 64.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(if (isFullscreen) 12.dp else 6.dp)
                                ) {
                                    if (serversState !is ServersState.Empty) {
                                        LoadingIndicator(
                                            modifier = Modifier.size(if (isFullscreen) 72.dp else 52.dp),
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    Text(
                                        text = playerTitle,
                                        color = MaterialTheme.colorScheme.onScrim,
                                        style = if (isFullscreen) {
                                            MaterialTheme.typography.headlineSmall
                                        } else {
                                            MaterialTheme.typography.titleMedium
                                        },
                                        fontWeight = FontWeight.Bold,
                                        textAlign = TextAlign.Center,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (playerSubtitle.isNotEmpty()) {
                                        Text(
                                            text = playerSubtitle,
                                            color = MaterialTheme.colorScheme.onScrim.copy(alpha = 0.7f),
                                            style = if (isFullscreen) {
                                                MaterialTheme.typography.titleSmall
                                            } else {
                                                MaterialTheme.typography.bodySmall
                                            },
                                            textAlign = TextAlign.Center,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Text(
                                        text = stringResource(
                                            when (serversState) {
                                                is ServersState.Empty -> R.string.watch_not_found
                                                is ServersState.Ready -> if (activeServer == null) R.string.watch_pick else R.string.watch_starting
                                                is ServersState.Resolving -> R.string.watch_looking
                                                ServersState.Idle -> R.string.watch_starting
                                            }
                                        ),
                                        color = MaterialTheme.colorScheme.onScrim.copy(alpha = 0.8f),
                                        style = if (isFullscreen) MaterialTheme.typography.bodyLarge else MaterialTheme.typography.bodyMedium,
                                        textAlign = TextAlign.Center
                                    )
                                    (serversState as? ServersState.Resolving)?.takeIf { it.totalProviders > 0 }?.let { looking ->
                                        val done by animateFloatAsState(looking.completedProviders.toFloat() / looking.totalProviders, ExpressiveMotion.effectsSpec(), label = "Looking")
                                        LinearWavyProgressIndicator(
                                            progress = { done },
                                            trackColor = MaterialTheme.colorScheme.onScrim.copy(alpha = 0.24f),
                                            modifier = Modifier.padding(top = 4.dp).width(if (isFullscreen) 220.dp else 160.dp)
                                        )
                                    }
                                    if (serversState is ServersState.Empty) {
                                        Button(
                                            onClick = viewModel::retryResolution,
                                            shapes = ButtonDefaults.shapes()
                                        ) {
                                            Text(stringResource(R.string.action_try_again))
                                        }
                                    } else if (serversState is ServersState.Ready && activeServer == null) {
                                        Button(
                                            onClick = { showServerPicker = true },
                                            shapes = ButtonDefaults.shapes()
                                        ) {
                                            Text(stringResource(R.string.watch_choose))
                                        }
                                    }
                                }

                                // Back button
                                Box(modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .padding(if (isFullscreen) 16.dp else 12.dp)
                                ) {
                                    ExpressiveBackButton(
                                        onClick = onBackClick,
                                        containerColor = MaterialTheme.colorScheme.scrim.copy(alpha = 0.1f),
                                        contentColor = MaterialTheme.colorScheme.onScrim
                                    )
                                }
                            }
                        }
                    }
                }
            }
            val target = nextEpisode
            if (showUpNext && target != null && !isInPictureInPicture) {
                // Composed after the player's own handler, so Back dismisses this first.
                BackHandler { showUpNext = false }
                val playNext = {
                    showUpNext = false
                    onEpisodeClick(target.season, target.episode)
                }
                if (tvControls) {
                    UpNextOverlay(
                        target = target,
                        onPlayNow = playNext,
                        onCancel = { showUpNext = false },
                        autoAdvance = false,
                        dpadControls = true,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(if (isFullscreen) 32.dp else 12.dp)
                    )
                } else {
                    UpNextTakeover(
                        target = target,
                        sameSeason = target.season == season,
                        fallbackArt = mediaDetails?.backdropPath,
                        onPlayNow = playNext,
                        onCancel = { showUpNext = false }
                    )
                }
            }

            // Once a stream plays, Sources is a page inside the player's settings panel.
            SourcesPanel(
                // While casting there is no in-player settings panel, so sources open here too.
                visible = showServerPicker && (videoUrl == null || isCasting) && !isLocalOrDownloaded,
                isFullscreen = isFullscreen,
                // TV: the side-panel rendering instead of a ModalBottomSheet.
                tvControls = tvControls,
                state = serversState,
                actions = sourceActions,
                onDismiss = { showServerPicker = false }
            )
        }

            // Under the video: what's playing, what's next, and the rest of the season. Wide windows
            // split it: the "about" part under the video, the queue in the right-hand column.
            val infoPanel: @Composable (Modifier, PlayerInfoSections) -> Unit = { panelModifier, sections ->
                val infoFade = ExpressiveMotion.finiteEffectsSpec()
                val infoSlide = ExpressiveMotion.finiteSpatialSpec()
                AnimatedVisibility(
                    visible = !isImmersive,
                    modifier = panelModifier,
                    enter = fadeIn(infoFade) +
                        slideInVertically(infoSlide) { it / 4 },
                    exit = fadeOut(infoFade) +
                        slideOutVertically(infoSlide) { it / 4 }
                ) {
                    PlayerInfoPanel(
                        mediaType = mediaType,
                        season = season,
                        episode = episode,
                        details = mediaDetails,
                        currentEpisode = currentEpisode,
                        seasonEpisodes = seasonEpisodes,
                        isLoadingEpisodes = isLoadingEpisodes,
                        episodeProgress = episodeProgress,
                        nextEpisode = nextEpisode,
                        download = currentDownload,
                        canDownload = !isLocalOrDownloaded && activeServer?.isDownloadable == true,
                        isSaved = isSaved || memberOf.isNotEmpty(),
                        onPlayEpisode = onEpisodeClick,
                        onDownload = { activeServer?.let(viewModel::downloadVideo) },
                        onRemoveDownload = { currentDownload?.let { viewModel.removeDownload(it.downloadId) } },
                        onSave = {
                            // TV: the tile toggles saved in place; the "Save to" sheet
                            // (a ModalBottomSheet) is a phone affordance.
                            if (tvControls) viewModel.toggleSaved() else showListSheet = true
                        },
                        onOpenDetails = { onOpenDetails(mediaType, tmdbId) },
                        onOpenTitle = onOpenTitle,
                        sections = sections
                    )
                }
            }
            if (wide) {
                infoPanel(
                    Modifier
                        .align(Alignment.TopStart)
                        .padding(top = gutter + videoHeight)
                        .width(columnWidth)
                        .fillMaxHeight(),
                    PlayerInfoSections.About
                )
                infoPanel(
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = gutter)
                        .width(queueWidth)
                        .fillMaxHeight(),
                    PlayerInfoSections.Queue
                )
            } else {
                infoPanel(
                    Modifier
                        .fillMaxSize()
                        .padding(top = videoHeight),
                    PlayerInfoSections.All
                )
            }
        }

        val listTitle = mediaDetails?.name
        if (showListSheet && listTitle != null) {
            AddToListSheet(
                titleName = listTitle,
                lists = saveLists,
                memberOf = memberOf,
                isInWatchLater = isSaved,
                onToggleWatchLater = viewModel::toggleSaved,
                onToggleList = viewModel::setInList,
                onCreateList = viewModel::createListWithTitle,
                onDismiss = { showListSheet = false }
            )
        }

        if (showCastSheet) {
            CastDeviceSheet(
                selector = viewModel.castRouteSelector,
                status = castStatus,
                onStopCasting = viewModel::stopCasting,
                onDismiss = { showCastSheet = false }
            )
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(horizontal = 16.dp, vertical = 16.dp)
        )
    }
    }
    // The page takes the title's colours. The tree is the same whatever the colours are, so
    // finding them never recreates the video. A TV keeps the app's own.
    if (tvControls) screen()
    else ArtworkTheme(mediaDetails?.posterPath ?: TitlePreviews.find(mediaType, tmdbId)?.posterPath, content = screen)
}
