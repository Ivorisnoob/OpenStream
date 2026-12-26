package com.ivor.openstream.presentation.player.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Forward30
import androidx.compose.material.icons.filled.Forward5
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.Replay30
import androidx.compose.material.icons.filled.Replay5
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.ivor.openstream.R
import com.ivor.openstream.domain.model.SkipSegment
import com.ivor.openstream.presentation.components.ExpressiveMotion
import com.ivor.openstream.ui.theme.onScrim
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay

/**
 * Shows and hides the touch controls, and keeps them up while they are in use. What they look like
 * is [TouchControls].
 */
@Composable
fun PlayerControls(
    modifier: Modifier = Modifier,
    isVisible: Boolean,
    isPlaying: Boolean,
    isBuffering: Boolean = false,
    isFullscreen: Boolean = false,
    title: String,
    subtitle: String = "",
    sourceLabel: String? = null,
    qualityLabel: String = stringResource(R.string.sheet_auto),
    hasSubtitles: Boolean = false,
    subtitlesEnabled: Boolean = false,
    /** "What did they say?": the last few seconds again with captions; null hides the button. */
    onReplayWithCaptions: (() -> Unit)? = null,
    /** Takes the shader look off the picture and back, to compare; null hides the button. */
    onShaderLookToggle: (() -> Unit)? = null,
    /** Whether the shader look is on the picture, which is the toggle's selected state. */
    shaderLookShown: Boolean = true,
    currentTime: Long,
    totalTime: Long,
    /** The chosen playback speed, so "Ends at" accounts for it. */
    playbackSpeed: Float = 1f,
    /** How much of the video is loaded, 0 to 1. */
    bufferedFraction: Float = 0f,
    /** Intro, recap and credits, marked on the timeline. */
    skipSegments: List<SkipSegment> = emptyList(),
    onPauseToggle: () -> Unit,
    onChromeInteraction: (Boolean) -> Unit = {},
    onHeaderHeight: (Dp) -> Unit = {},
    onFooterHeight: (Dp) -> Unit = {},
    onSeek: (Long) -> Unit,
    onForward: () -> Unit,
    onRewind: () -> Unit,
    /** Opens the strip of episodes; null hides the button. */
    onEpisodesClick: (() -> Unit)? = null,
    onNextClick: (() -> Unit)? = null,
    onSettingsClick: () -> Unit,
    onSourcesClick: () -> Unit = {},
    onQualityClick: () -> Unit = {},
    onSubtitlesClick: () -> Unit = {},
    onFullscreenToggle: () -> Unit = {},
    onLockClick: () -> Unit = {},
    isRotationLocked: Boolean = false,
    onRotationLockToggle: () -> Unit = {},
    seekStepSeconds: Int = 10,
    videoScale: VideoScale = VideoScale.FIT,
    onVideoScaleClick: () -> Unit = {},
    /** Opens the Cast device picker; null hides the button (no Google Play services). */
    onCastClick: (() -> Unit)? = null,
    /** Pops the video out into picture-in-picture; null hides the button. */
    onPictureInPictureClick: (() -> Unit)? = null,
    /** Focus target for the control bar, so a D-pad can move focus from the video onto it. */
    controlsFocusRequester: FocusRequester? = null,
    onBackClick: () -> Unit
) {
    val chromeFade = ExpressiveMotion.finiteEffectsSpec()
    val latestInteraction by rememberUpdatedState(onChromeInteraction)
    var overflowOpen by remember { mutableStateOf(false) }
    var draggingTimeline by remember { mutableStateOf(false) }
    // Fingers currently down on the header, the transport buttons or the footer. Holding the
    // chrome keeps it up, and letting go starts the hide countdown over, so a row of quick taps
    // on rewind never ends with the buttons vanishing under the next one.
    var pressesOnChrome by remember { mutableIntStateOf(0) }
    val trackPress: (Boolean) -> Unit = { down -> pressesOnChrome = (pressesOnChrome + if (down) 1 else -1).coerceAtLeast(0) }
    // Where the timeline is being dragged to, so "Ends at" follows the scrub.
    var scrubTime by remember { mutableStateOf<Long?>(null) }
    LaunchedEffect(overflowOpen, draggingTimeline, pressesOnChrome > 0, isVisible) {
        latestInteraction(isVisible && (overflowOpen || draggingTimeline || pressesOnChrome > 0))
        if (!isVisible) {
            overflowOpen = false
            pressesOnChrome = 0
        }
    }
    DisposableEffect(Unit) { onDispose { latestInteraction(false) } }
    val density = LocalDensity.current

    AnimatedVisibility(
        visible = isVisible,
        enter = fadeIn(chromeFade),
        exit = fadeOut(chromeFade),
        modifier = modifier
    ) {
        val visibility = this
        val scrim = MaterialTheme.colorScheme.scrim
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0f to scrim.copy(alpha = 0.68f),
                        0.33f to Color.Transparent,
                        0.62f to Color.Transparent,
                        1f to scrim.copy(alpha = 0.78f)
                    )
                )
                .then(
                    controlsFocusRequester?.let { Modifier.focusRequester(it).focusGroup() } ?: Modifier
                )
                .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
        ) {
            visibility.TouchControls(
                isFullscreen = isFullscreen,
                width = maxWidth,
                height = maxHeight,
                title = title,
                subtitle = subtitle,
                isPlaying = isPlaying,
                isBuffering = isBuffering,
                timeline = TimelineLook(isPlaying, bufferedFraction, skipSegments),
                currentTime = currentTime,
                totalTime = totalTime,
                scrubTime = scrubTime,
                playbackSpeed = playbackSpeed,
                seekStepSeconds = seekStepSeconds,
                sourceLabel = sourceLabel,
                qualityLabel = qualityLabel,
                hasSubtitles = hasSubtitles,
                subtitlesEnabled = subtitlesEnabled,
                shaderLookShown = shaderLookShown,
                isRotationLocked = isRotationLocked,
                videoScale = videoScale,
                overflowOpen = overflowOpen,
                onOverflowChange = { overflowOpen = it },
                onPress = trackPress,
                onHeaderHeight = onHeaderHeight,
                onFooterHeight = onFooterHeight,
                onTimelineDrag = { draggingTimeline = it },
                onScrub = { scrubTime = it },
                onSeek = onSeek,
                onPauseToggle = onPauseToggle,
                onRewind = onRewind,
                onForward = onForward,
                onBackClick = onBackClick,
                onSettingsClick = onSettingsClick,
                onSourcesClick = onSourcesClick,
                onQualityClick = onQualityClick,
                onSubtitlesClick = onSubtitlesClick,
                onLockClick = onLockClick,
                onRotationLockToggle = onRotationLockToggle,
                onVideoScaleClick = onVideoScaleClick,
                onFullscreenToggle = onFullscreenToggle,
                onReplayWithCaptions = onReplayWithCaptions,
                onShaderLookToggle = onShaderLookToggle,
                onEpisodesClick = onEpisodesClick,
                onNextClick = onNextClick,
                onCastClick = onCastClick,
                onPictureInPictureClick = onPictureInPictureClick
            )
        }
    }
}

@Composable
internal fun PlayerMenuItem(icon: ImageVector, label: String, close: () -> Unit, action: () -> Unit) {
    DropdownMenuItem(
        text = { Text(label) },
        leadingIcon = { Icon(icon, contentDescription = null) },
        onClick = {
            close()
            action()
        }
    )
}

/** Material has numbered icons for 5, 10 and 30 seconds; other steps use the plain arrows. */
internal fun rewindIcon(seconds: Int): ImageVector = when (seconds) {
    5 -> Icons.Default.Replay5
    10 -> Icons.Default.Replay10
    30 -> Icons.Default.Replay30
    else -> Icons.Default.FastRewind
}

internal fun forwardIcon(seconds: Int): ImageVector = when (seconds) {
    5 -> Icons.Default.Forward5
    10 -> Icons.Default.Forward10
    30 -> Icons.Default.Forward30
    else -> Icons.Default.FastForward
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun Timeline(
    /** Room for the length at the far end; without it, both times share the near one. */
    roomy: Boolean,
    currentTime: Long,
    totalTime: Long,
    onSeek: (Long) -> Unit,
    onTimelineDrag: (Boolean) -> Unit,
    onScrub: (Long?) -> Unit,
    look: TimelineLook,
    actions: @Composable RowScope.() -> Unit
) {
    val duration = totalTime.coerceAtLeast(0L)
    var isDragging by remember { mutableStateOf(false) }
    var dragTarget by remember { mutableLongStateOf(0L) }
    var dragOrigin by remember { mutableLongStateOf(0L) }
    val haptics = LocalHapticFeedback.current
    val dragStateChanged by rememberUpdatedState(onTimelineDrag)
    val scrubChanged by rememberUpdatedState(onScrub)
    DisposableEffect(Unit) {
        onDispose {
            dragStateChanged(false)
            scrubChanged(null)
        }
    }
    val playedProgress = if (duration > 0) (currentTime.toFloat() / duration).coerceIn(0f, 1f) else 0f
    val shownTime = if (isDragging) dragTarget else currentTime

    val colors = SliderDefaults.colors(
        thumbColor = MaterialTheme.colorScheme.primary,
        activeTrackColor = MaterialTheme.colorScheme.primary,
        inactiveTrackColor = MaterialTheme.colorScheme.onScrim.copy(alpha = 0.28f)
    )
    val interactionSource = remember { MutableInteractionSource() }
    val sliderState = rememberSliderState()
    // Playback drives the slider except while the user is scrubbing it.
    LaunchedEffect(playedProgress, isDragging) {
        if (!isDragging) sliderState.value = playedProgress
    }

    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        TimelineTime(if (roomy) formatTime(shownTime) else "${formatTime(shownTime)} / ${formatTime(duration)}", large = roomy)
        Box(Modifier.weight(1f).padding(horizontal = if (roomy) 12.dp else 8.dp)) {
        Slider(
            state = sliderState,
            onValueChange = {
                if (!isDragging) {
                    dragOrigin = currentTime
                    dragTarget = currentTime
                    isDragging = true
                    onTimelineDrag(true)
                }
                val target = snapSeekPosition((it * duration).toLong(), dragOrigin, duration)
                if (duration > 0L) {
                    if (target * 50 / duration != dragTarget * 50 / duration) {
                        haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                    }
                    sliderState.value = target.toFloat() / duration
                }
                dragTarget = target
                onScrub(target)
            },
            onValueChangeFinished = {
                if (isDragging && duration > 0) onSeek(dragTarget)
                isDragging = false
                onTimelineDrag(false)
                onScrub(null)
            },
            enabled = duration > 0,
            colors = colors,
            interactionSource = interactionSource,
            thumb = {
                SliderDefaults.Thumb(
                    interactionSource = interactionSource,
                    colors = colors,
                    thumbSize = if (roomy) DpSize(6.dp, 30.dp) else DpSize(5.dp, 22.dp)
                )
            },
            track = { state ->
                WavyTrack(
                    fraction = { state.value },
                    timeline = look,
                    durationMs = duration,
                    dragOrigin = if (isDragging && duration > 0) dragOrigin.toFloat() / duration else null,
                    bold = roomy
                )
            },
            modifier = Modifier
                .fillMaxWidth()
                // TalkBack announces position as a percentage; the time text beside it
                // carries the exact value, so no new string resource is needed.
                .semantics {
                    contentDescription = "${formatTime(shownTime)} / ${formatTime(duration)}"
                    progressBarRangeInfo = ProgressBarRangeInfo(playedProgress, 0f..1f)
                }
        )
        if (isDragging && duration > 0) ScrubBubble(dragTarget, dragOrigin, dragTarget.toFloat() / duration, large = roomy)
        }
        if (roomy) TimelineTime(formatTime(duration), large = true)
        actions()
    }
}

/**
 * "Ends at 10:42": the wall-clock time the title finishes if watched from here, at the chosen
 * speed. It follows a scrub, keeps moving while paused (the clock does), and uses the device's
 * 12/24-hour setting. Nothing is shown until the duration is known.
 */
@Composable
internal fun EndsAtLabel(positionMs: Long, durationMs: Long, speed: Float) {
    if (durationMs <= 0L) return
    val context = LocalContext.current
    val timeFormat = remember(context) { android.text.format.DateFormat.getTimeFormat(context) }
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            delay(1_000)
            value = System.currentTimeMillis()
        }
    }
    val remainingMs = ((durationMs - positionMs).coerceAtLeast(0L) / speed.coerceAtLeast(0.1f)).toLong()
    // Rounded to the minute shown, and formatted only when that minute changes.
    val endsAtMinute = (now + remainingMs + 30_000L) / 60_000L
    val clock = remember(endsAtMinute, timeFormat) { timeFormat.format(Date(endsAtMinute * 60_000L)) }
    Text(
        text = stringResource(R.string.player_ends_at, clock),
        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
        color = MaterialTheme.colorScheme.onScrim.copy(alpha = 0.82f),
        maxLines = 1,
        modifier = Modifier.padding(horizontal = 8.dp)
    )
}

/**
 * Reports fingers going down on and lifting off this part of the chrome, without taking the
 * touch from the buttons inside it.
 */
internal fun Modifier.observePresses(onPressChange: (Boolean) -> Unit): Modifier = pointerInput(Unit) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        onPressChange(true)
        try {
            do {
                val event = awaitPointerEvent(PointerEventPass.Initial)
            } while (event.changes.any { it.pressed })
        } finally {
            onPressChange(false)
        }
    }
}

@Composable
private fun TimelineTime(time: String, large: Boolean = false) {
    val base: TextStyle = if (large) MaterialTheme.typography.titleSmall else MaterialTheme.typography.labelMedium
    val style = base.copy(fontFeatureSettings = "tnum")
    Text(
        text = time,
        style = style,
        color = MaterialTheme.colorScheme.onScrim,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(horizontal = 4.dp),
        maxLines = 1
    )
}

fun formatTime(millis: Long): String {
    val totalSeconds = millis.coerceAtLeast(0L) / 1_000
    val hours = totalSeconds / 3_600
    val minutes = (totalSeconds % 3_600) / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.US, "%02d:%02d", minutes, seconds)
    }
}
