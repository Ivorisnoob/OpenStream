package com.ivor.openstream.presentation.player.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.ClosedCaptionDisabled
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Hearing
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.ScreenLockRotation
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.ViewCarousel
import androidx.compose.material.icons.rounded.InvertColors
import androidx.compose.material.icons.rounded.InvertColorsOff
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.ivor.openstream.R
import com.ivor.openstream.domain.model.SkipSegment
import com.ivor.openstream.presentation.components.ExpressiveMotion
import com.ivor.openstream.ui.theme.artworkColorScheme
import com.ivor.openstream.ui.theme.onScrim
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sin
import kotlinx.coroutines.launch

/** What the timeline shows beyond the position. */
internal class TimelineLook(
    val isPlaying: Boolean,
    /** How much of the video is loaded, 0 to 1. */
    val buffered: Float,
    /** Intro, recap and credits, marked on the line. */
    val segments: List<SkipSegment>
)

/**
 * The night version of the current colours, for anything drawn over a video. The light
 * scheme's accents are dark tones made for white pages, and go muddy on a film. The tree is the
 * same either way, so turning it on or off keeps the state of what is inside.
 */
@Composable
internal fun VideoTheme(enabled: Boolean, content: @Composable () -> Unit) {
    val base = MaterialTheme.colorScheme
    val scheme = remember(base, enabled) {
        if (!enabled || base.background.luminance() < 0.5f) base else artworkColorScheme(base.primary, true)
    }
    MaterialTheme(colorScheme = scheme, content = content)
}

/**
 * The controls over the video on a phone or tablet, fullscreen or in the page. Play and the two
 * skips are one group in the middle, the timeline is the one bold line, and what is left are a few
 * buttons with their names where those fit. Everything but the timeline steps aside while it is
 * dragged, so the picture can be seen.
 *
 * A video under 248dp tall (a phone held upright) has no room for the row of buttons: what matters
 * most moves beside Settings and the rest into the menu. In the page the title is left out, since it
 * is written right under the video.
 */
@Composable
internal fun AnimatedVisibilityScope.TouchControls(
    isFullscreen: Boolean,
    width: Dp,
    height: Dp,
    title: String,
    subtitle: String,
    isPlaying: Boolean,
    isBuffering: Boolean,
    timeline: TimelineLook,
    currentTime: Long,
    totalTime: Long,
    scrubTime: Long?,
    playbackSpeed: Float,
    seekStepSeconds: Int,
    sourceLabel: String?,
    qualityLabel: String,
    hasSubtitles: Boolean,
    subtitlesEnabled: Boolean,
    shaderLookShown: Boolean,
    isRotationLocked: Boolean,
    videoScale: VideoScale,
    overflowOpen: Boolean,
    onOverflowChange: (Boolean) -> Unit,
    onPress: (Boolean) -> Unit,
    onHeaderHeight: (Dp) -> Unit,
    onFooterHeight: (Dp) -> Unit,
    onTimelineDrag: (Boolean) -> Unit,
    onScrub: (Long?) -> Unit,
    onSeek: (Long) -> Unit,
    onPauseToggle: () -> Unit,
    onRewind: () -> Unit,
    onForward: () -> Unit,
    onBackClick: () -> Unit,
    onSettingsClick: () -> Unit,
    onSourcesClick: () -> Unit,
    onQualityClick: () -> Unit,
    onSubtitlesClick: () -> Unit,
    onLockClick: () -> Unit,
    onRotationLockToggle: () -> Unit,
    onVideoScaleClick: () -> Unit,
    onFullscreenToggle: () -> Unit,
    onReplayWithCaptions: (() -> Unit)?,
    onShaderLookToggle: (() -> Unit)?,
    onEpisodesClick: (() -> Unit)?,
    onNextClick: (() -> Unit)?,
    onCastClick: (() -> Unit)?,
    onPictureInPictureClick: (() -> Unit)?
) {
    val density = LocalDensity.current
    val slide = ExpressiveMotion.finiteSpatialSpec()
    val grow = ExpressiveMotion.finiteEffectsSpec()
    val aside by animateFloatAsState(if (scrubTime != null) 0f else 1f, ExpressiveMotion.effectsSpec(), label = "Step aside")
    val stepAside = Modifier.graphicsLayer { alpha = aside }
    // A portrait phone in fullscreen has room for the icons but not for their words.
    val roomy = width >= 640.dp
    val replayInWords = width >= 880.dp
    val castUp = width >= 440.dp
    val big = isFullscreen && height >= 320.dp
    val hasRow = height >= 248.dp
    val edge = if (big) 20.dp else 10.dp
    val transport = when {
        big && height >= 380.dp && width >= 480.dp -> 88.dp
        hasRow -> 72.dp
        height >= 200.dp -> 56.dp
        else -> 48.dp
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .onSizeChanged { onHeaderHeight(with(density) { it.height.toDp() }) }
                .animateEnterExit(enter = slideInVertically(slide) { -it / 2 }, exit = ExitTransition.None)
                .then(stepAside)
                .observePresses(onPress)
                .padding(start = edge, end = edge, top = if (big) 12.dp else if (hasRow) 8.dp else 4.dp, bottom = 4.dp)
        ) {
            HudGroup(listOf(HudAction(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.cd_back), onClick = onBackClick)), small = !hasRow)
            if (!isFullscreen) Spacer(Modifier.weight(1f))
            else Column(Modifier.weight(1f).padding(start = 14.dp, end = 12.dp)) {
                Text(
                    text = title,
                    style = if (big) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Black,
                    color = MaterialTheme.colorScheme.onScrim,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (subtitle.isNotBlank()) Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onScrim.copy(alpha = 0.82f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Box {
                val lockLabel = stringResource(R.string.player_lock_screen)
                val castLabel = stringResource(R.string.player_cast_to_tv)
                val subtitlesLabel = stringResource(R.string.player_subtitles)
                val lockUp = isFullscreen && roomy
                val settings = HudAction(Icons.Default.Settings, stringResource(R.string.player_playback_settings), onClick = onSettingsClick)
                val more = HudAction(Icons.Default.MoreVert, stringResource(R.string.misc_more_options)) { onOverflowChange(true) }
                HudGroup(
                    buildList {
                        if (!hasRow && hasSubtitles) add(
                            HudAction(
                                if (subtitlesEnabled) Icons.Default.ClosedCaption else Icons.Default.ClosedCaptionDisabled,
                                subtitlesLabel,
                                lit = subtitlesEnabled,
                                onClick = onSubtitlesClick
                            )
                        )
                        if (castUp) onCastClick?.let { add(HudAction(Icons.Default.Cast, castLabel, onClick = it)) }
                        if (lockUp) add(HudAction(Icons.Default.Lock, lockLabel, onClick = onLockClick))
                        add(settings)
                        add(more)
                    },
                    small = !hasRow
                )
                DropdownMenu(expanded = overflowOpen, onDismissRequest = { onOverflowChange(false) }) {
                    val close = { onOverflowChange(false) }
                    if (!roomy || !hasRow) onReplayWithCaptions?.let { PlayerMenuItem(Icons.Default.Hearing, stringResource(R.string.replay_title), close, it) }
                    if (!hasRow) {
                        onEpisodesClick?.let { PlayerMenuItem(Icons.Default.ViewCarousel, stringResource(R.string.details_episodes), close, it) }
                        onNextClick?.let { PlayerMenuItem(Icons.Default.SkipNext, stringResource(R.string.action_next_episode), close, it) }
                    }
                    if (!castUp) onCastClick?.let { PlayerMenuItem(Icons.Default.Cast, castLabel, close, it) }
                    if (isFullscreen && !lockUp) PlayerMenuItem(Icons.Default.Lock, lockLabel, close, onLockClick)
                    PlayerMenuItem(Icons.Default.HighQuality, stringResource(R.string.player_quality_action, qualityLabel), close, onQualityClick)
                    sourceLabel?.let { PlayerMenuItem(Icons.Default.Dns, stringResource(R.string.player_change_source, it), close, onSourcesClick) }
                    onPictureInPictureClick?.let { PlayerMenuItem(Icons.Default.PictureInPictureAlt, stringResource(R.string.player_pip), close, it) }
                    if (isFullscreen && !hasRow) PlayerMenuItem(
                        videoScale.icon,
                        stringResource(R.string.cd_video_size, stringResource(videoScale.labelRes)),
                        close,
                        onVideoScaleClick
                    )
                    if (isFullscreen) PlayerMenuItem(
                        if (isRotationLocked) Icons.Default.ScreenLockRotation else Icons.Default.ScreenRotation,
                        stringResource(if (isRotationLocked) R.string.player_unlock_rotation else R.string.player_lock_rotation),
                        close,
                        onRotationLockToggle
                    )
                    onShaderLookToggle?.let {
                        PlayerMenuItem(
                            if (shaderLookShown) Icons.Rounded.InvertColors else Icons.Rounded.InvertColorsOff,
                            stringResource(if (shaderLookShown) R.string.player_hide_shader_look else R.string.player_show_shader_look),
                            close,
                            it
                        )
                    }
                }
            }
        }

        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            TransportGroup(
                tall = transport,
                seekStepSeconds = seekStepSeconds,
                isPlaying = isPlaying,
                isBuffering = isBuffering,
                onRewind = onRewind,
                onPauseToggle = onPauseToggle,
                onForward = onForward,
                modifier = Modifier
                    .animateEnterExit(enter = scaleIn(grow, initialScale = 0.86f), exit = ExitTransition.None)
                    .then(stepAside)
                    .observePresses(onPress)
            )
        }

        Column(
            Modifier
                .fillMaxWidth()
                .onSizeChanged { onFooterHeight(with(density) { it.height.toDp() }) }
                .animateEnterExit(enter = slideInVertically(slide) { it / 2 }, exit = ExitTransition.None)
                .observePresses(onPress)
                .padding(start = edge, end = edge, bottom = if (big) 16.dp else if (hasRow) 8.dp else 0.dp)
        ) {
            val fullscreen = HudAction(
                if (isFullscreen) Icons.Default.FullscreenExit else Icons.Default.Fullscreen,
                stringResource(if (isFullscreen) R.string.player_exit_fullscreen else R.string.player_enter_fullscreen),
                onClick = onFullscreenToggle
            )
            Timeline(
                roomy = hasRow,
                currentTime = currentTime,
                totalTime = totalTime,
                onSeek = onSeek,
                onTimelineDrag = onTimelineDrag,
                onScrub = onScrub,
                look = timeline
            ) {
                if (!hasRow) HudGroup(listOf(fullscreen), small = true)
            }
            if (hasRow) Row(Modifier.fillMaxWidth().then(stepAside), verticalAlignment = Alignment.CenterVertically) {
                val subtitles = stringResource(R.string.player_subtitles)
                val replay = stringResource(R.string.replay_title)
                HudGroup(
                    buildList {
                        if (hasSubtitles) add(
                            HudAction(
                                if (subtitlesEnabled) Icons.Default.ClosedCaption else Icons.Default.ClosedCaptionDisabled,
                                subtitles,
                                inWords = roomy,
                                lit = subtitlesEnabled,
                                onClick = onSubtitlesClick
                            )
                        )
                        if (roomy) onReplayWithCaptions?.let { add(HudAction(Icons.Default.Hearing, replay, inWords = replayInWords, onClick = it)) }
                    }
                )
                Spacer(Modifier.weight(1f))
                if (width >= 700.dp) EndsAtLabel(positionMs = scrubTime ?: currentTime, durationMs = totalTime, speed = playbackSpeed)
                val episodes = stringResource(R.string.details_episodes)
                val next = stringResource(R.string.action_next_episode)
                HudGroup(
                    buildList {
                        onEpisodesClick?.let { add(HudAction(Icons.Default.ViewCarousel, episodes, inWords = roomy, onClick = it)) }
                        onNextClick?.let { add(HudAction(Icons.Default.SkipNext, next, onClick = it)) }
                    },
                    Modifier.padding(start = 4.dp)
                )
                HudGroup(
                    listOfNotNull(
                        if (isFullscreen) HudAction(videoScale.icon, stringResource(R.string.cd_video_size, stringResource(videoScale.labelRes)), onClick = onVideoScaleClick) else null,
                        fullscreen
                    ),
                    Modifier.padding(start = 8.dp)
                )
            }
        }
    }
}

internal class HudAction(
    val icon: ImageVector,
    val label: String,
    /** Whether the label is on screen; otherwise it is only spoken. */
    val inWords: Boolean = false,
    /** On, and worth seeing at a glance. */
    val lit: Boolean = false,
    val onClick: () -> Unit
)

/** Buttons that belong together: round on the outside, nearly square where they meet. */
@Composable
internal fun HudGroup(actions: List<HudAction>, modifier: Modifier = Modifier, small: Boolean = false) {
    if (actions.isEmpty()) return
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        actions.forEachIndexed { index, action -> HudButton(action, first = index == 0, last = index == actions.lastIndex, small = small) }
    }
}

@Composable
private fun HudButton(action: HudAction, first: Boolean, last: Boolean, small: Boolean) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    // The meeting corners round off under the finger, so the pressed one lifts out of its group.
    val inner by animateDpAsState(if (pressed) 24.dp else 8.dp, ExpressiveMotion.spatialSpec(), label = "Inner corner")
    val outer by animateDpAsState(if (pressed && first && last) 14.dp else 24.dp, ExpressiveMotion.spatialSpec(), label = "Outer corner")
    val start = (if (first) outer else inner).coerceAtLeast(0.dp)
    val end = (if (last) outer else inner).coerceAtLeast(0.dp)
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = action.onClick,
        interactionSource = interaction,
        shape = RoundedCornerShape(topStart = start, bottomStart = start, topEnd = end, bottomEnd = end),
        color = if (action.lit) colors.primaryContainer else colors.scrim.copy(alpha = 0.5f),
        contentColor = if (action.lit) colors.onPrimaryContainer else colors.onScrim,
        // The small one only looks shorter: it still takes touches 48dp tall.
        modifier = Modifier.height(if (small) 40.dp else 48.dp).widthIn(min = 48.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            modifier = Modifier.padding(horizontal = if (action.inWords) 16.dp else 12.dp)
        ) {
            Icon(action.icon, contentDescription = if (action.inWords) null else action.label, modifier = Modifier.size(if (action.inWords) 20.dp else 24.dp))
            if (action.inWords) Text(
                action.label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 180.dp)
            )
        }
    }
}

/** Skip back, play and skip forward as one shape. Whichever is pressed takes room from the others. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun TransportGroup(
    tall: Dp,
    seekStepSeconds: Int,
    isPlaying: Boolean,
    isBuffering: Boolean,
    onRewind: () -> Unit,
    onPauseToggle: () -> Unit,
    onForward: () -> Unit,
    modifier: Modifier = Modifier,
    playLabel: String = stringResource(R.string.details_play),
    pauseLabel: String = stringResource(R.string.cd_pause)
) {
    val haptics = LocalHapticFeedback.current
    val back = remember { MutableInteractionSource() }
    val play = remember { MutableInteractionSource() }
    val ahead = remember { MutableInteractionSource() }
    val backPressed by back.collectIsPressedAsState()
    val playPressed by play.collectIsPressedAsState()
    val aheadPressed by ahead.collectIsPressedAsState()

    val side = tall * 1.05f
    val middle = tall * 1.5f
    val give = tall * 0.22f
    val spec = ExpressiveMotion.spatialSpec<Dp>()
    fun sideWidth(self: Boolean) = side + (if (self) give else 0.dp) - (if (playPressed) give / 2 else 0.dp)
    val backWidth by animateDpAsState(sideWidth(backPressed), spec, label = "Back width")
    val aheadWidth by animateDpAsState(sideWidth(aheadPressed), spec, label = "Ahead width")
    val playWidth by animateDpAsState(
        middle + (if (playPressed) give else 0.dp) - (if (backPressed) give else 0.dp) - (if (aheadPressed) give else 0.dp),
        spec,
        label = "Play width"
    )
    // Fully round while paused, squarer while playing, tighter still under the finger.
    val playCorner by animateDpAsState(if (playPressed) tall * 0.2f else if (isPlaying) tall * 0.3f else tall / 2, spec, label = "Play corner")
    val morph = ExpressiveMotion.finiteEffectsSpec()

    Row(modifier, horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        SkipSide(false, backWidth, tall, backPressed, back, rewindIcon(seekStepSeconds), stringResource(R.string.player_rewind_seconds, seekStepSeconds), onRewind)
        Surface(
            onClick = {
                haptics.performHapticFeedback(if (isPlaying) HapticFeedbackType.ToggleOff else HapticFeedbackType.ToggleOn)
                onPauseToggle()
            },
            interactionSource = play,
            shape = RoundedCornerShape(playCorner.coerceAtLeast(0.dp)),
            color = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier.size(playWidth, tall)
        ) {
            Box(contentAlignment = Alignment.Center) {
                val size = tall * 0.55f
                if (isBuffering) LoadingIndicator(color = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(size))
                else AnimatedContent(
                    targetState = isPlaying,
                    transitionSpec = { (scaleIn(morph) + fadeIn(morph)) togetherWith (scaleOut(morph) + fadeOut(morph)) },
                    label = "Play or pause"
                ) { playing ->
                    Icon(
                        if (playing) Icons.Default.Pause else Icons.Default.PlayArrow,
                        contentDescription = if (playing) pauseLabel else playLabel,
                        modifier = Modifier.size(size)
                    )
                }
            }
        }
        SkipSide(true, aheadWidth, tall, aheadPressed, ahead, forwardIcon(seekStepSeconds), stringResource(R.string.cd_forward_seconds, seekStepSeconds), onForward)
    }
}

@Composable
private fun SkipSide(
    forward: Boolean,
    width: Dp,
    height: Dp,
    pressed: Boolean,
    interaction: MutableInteractionSource,
    icon: ImageVector,
    label: String,
    onClick: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val still = ExpressiveMotion.reducedMotion()
    val turn = remember { Animatable(0f) }
    val settle = ExpressiveMotion.spatialSpec<Float>()
    val inner by animateDpAsState(if (pressed) height / 2 else height * 0.16f, ExpressiveMotion.spatialSpec(), label = "Skip corner")
    val meeting = inner.coerceAtLeast(0.dp)
    val outer = height / 2
    Surface(
        onClick = {
            onClick()
            // The arrow winds the way it goes, then springs back.
            if (!still) scope.launch {
                turn.snapTo(if (forward) 50f else -50f)
                turn.animateTo(0f, settle)
            }
        },
        interactionSource = interaction,
        shape = if (forward) RoundedCornerShape(topStart = meeting, bottomStart = meeting, topEnd = outer, bottomEnd = outer)
        else RoundedCornerShape(topStart = outer, bottomStart = outer, topEnd = meeting, bottomEnd = meeting),
        color = MaterialTheme.colorScheme.scrim.copy(alpha = 0.5f),
        contentColor = MaterialTheme.colorScheme.onScrim,
        modifier = Modifier.size(width, height)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = label, modifier = Modifier.size((height * 0.39f).coerceAtLeast(24.dp)).graphicsLayer { rotationZ = turn.value })
        }
    }
}

/**
 * The timeline's line. What has played ripples while the film runs and settles flat when
 * it is paused or dragged. Drawn here because Material's wavy indicator can't show how much is
 * loaded, mark the intro, or leave a gap on both sides of the handle.
 */
@Composable
internal fun WavyTrack(
    fraction: () -> Float,
    timeline: TimelineLook,
    durationMs: Long,
    /** Where a drag began, 0 to 1; null when nothing is being dragged. */
    dragOrigin: Float?,
    /** False on a small video, which gets a finer line. */
    bold: Boolean,
    modifier: Modifier = Modifier
) {
    val dragging = dragOrigin != null
    val waving = timeline.isPlaying && !dragging && !ExpressiveMotion.reducedMotion()
    val swell by animateFloatAsState(if (waving) 1f else 0f, ExpressiveMotion.effectsSpec(), label = "Wave")
    val thickness by animateDpAsState(if (dragging) (if (bold) 12.dp else 9.dp) else if (bold) 6.dp else 5.dp, ExpressiveMotion.spatialSpec(), label = "Line")
    var phase by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(waving) {
        if (!waving) return@LaunchedEffect
        var last = withFrameNanos { it }
        while (true) withFrameNanos { now ->
            phase = (phase + (now - last) / 1_000_000_000f * 0.7f) % 1f
            last = now
        }
    }
    val wave = remember { Path() }
    val played = MaterialTheme.colorScheme.primary
    val rest = MaterialTheme.colorScheme.onScrim
    val marked = MaterialTheme.colorScheme.tertiary
    Spacer(
        modifier.fillMaxWidth().height(28.dp).drawBehind {
            val stroke = thickness.toPx().coerceAtLeast(1f)
            val cap = stroke / 2
            val gap = 7.dp.toPx()
            val middle = size.height / 2
            val handle = size.width * fraction().coerceIn(0f, 1f)
            fun line(color: Color, from: Float, to: Float) {
                if (to > from) drawLine(color, Offset(from, middle), Offset(to, middle), stroke, StrokeCap.Round)
            }
            scale(if (layoutDirection == LayoutDirection.Rtl) -1f else 1f, 1f) {
                val ahead = handle + gap + cap
                val finish = size.width - cap
                line(rest.copy(alpha = 0.26f), ahead, finish)
                line(rest.copy(alpha = 0.3f), ahead, min(finish, size.width * timeline.buffered))
                if (durationMs > 0) timeline.segments.forEach { part ->
                    val from = size.width * part.startMs / durationMs + cap
                    val to = size.width * part.endMs / durationMs - cap
                    line(marked.copy(alpha = 0.85f), from.coerceAtLeast(ahead), to.coerceAtMost(finish))
                }

                val stop = handle - gap - cap
                if (stop > cap) {
                    if (swell < 0.01f) line(played, cap, stop)
                    else {
                        val height = (if (bold) 4.dp else 3.dp).toPx() * swell
                        val length = (if (bold) 38.dp else 28.dp).toPx()
                        val ease = 14.dp.toPx()
                        val step = 3.dp.toPx()
                        wave.rewind()
                        wave.moveTo(cap, middle)
                        var x = cap
                        while (x < stop) {
                            x = min(x + step, stop)
                            // Both ends come to rest on the line, so the wave meets the handle.
                            val calm = min(1f, min(x - cap, stop - x) / ease)
                            wave.lineTo(x, middle + sin((x / length - phase) * 2f * PI.toFloat()) * height * calm)
                        }
                        drawPath(wave, played, style = Stroke(stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
                    }
                }
                dragOrigin?.let { drawCircle(rest, 3.dp.toPx(), Offset(size.width * it, middle)) }
            }
        }
    )
}

/** The time under the finger, riding above the handle, with how far that is from where it started. */
@Composable
internal fun ScrubBubble(targetMs: Long, originMs: Long, fraction: Float, large: Boolean, modifier: Modifier = Modifier) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        // Takes no room of its own. The slider already speaks the time.
        modifier = modifier
            .layout { measurable, constraints ->
                val bubble = measurable.measure(Constraints())
                layout(constraints.maxWidth, 0) {
                    val limit = (constraints.maxWidth - bubble.width).coerceAtLeast(0)
                    val x = (constraints.maxWidth * fraction - bubble.width / 2f).toInt().coerceIn(0, limit)
                    bubble.placeRelative(x, -bubble.height - 6.dp.roundToPx())
                }
            }
            .clearAndSetSemantics { }
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(horizontal = if (large) 22.dp else 16.dp, vertical = if (large) 8.dp else 5.dp)
        ) {
            Text(
                formatTime(targetMs),
                style = (if (large) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.titleLarge).copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.Black
            )
            Text(
                scrubDelta(targetMs - originMs),
                style = (if (large) MaterialTheme.typography.titleMedium else MaterialTheme.typography.labelLarge).copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.Bold
            )
        }
    }
}

internal fun scrubDelta(deltaMs: Long): String = (if (deltaMs < 0) "−" else "+") + formatTime(abs(deltaMs))

/** Brightness or volume while a swipe changes it: a thick bar that fills from the bottom. */
@Composable
internal fun LevelBar(icon: ImageVector, value: Float, label: String, modifier: Modifier = Modifier) {
    val percent = (value * 100).toInt()
    val fill = MaterialTheme.colorScheme.primary
    val empty = MaterialTheme.colorScheme.scrim.copy(alpha = 0.55f)
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier.semantics(mergeDescendants = true) { contentDescription = label }
    ) {
        Box(
            contentAlignment = Alignment.BottomCenter,
            modifier = Modifier
                .width(60.dp)
                .height(176.dp)
                .clip(RoundedCornerShape(24.dp))
                .drawBehind {
                    drawRect(empty)
                    val filled = size.height * value.coerceIn(0f, 1f)
                    drawRect(fill, Offset(0f, size.height - filled), Size(size.width, filled))
                }
        ) {
            Icon(
                icon,
                contentDescription = null,
                // The icon sits in the bottom of the bar, so it changes once the fill is behind it.
                tint = if (value > 0.2f) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onScrim,
                modifier = Modifier.padding(bottom = 16.dp).size(26.dp)
            )
        }
        Text(
            "$percent%",
            style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
            fontWeight = FontWeight.Black,
            color = MaterialTheme.colorScheme.onScrim,
            modifier = Modifier
                .background(empty, CircleShape)
                .padding(horizontal = 12.dp, vertical = 4.dp)
        )
    }
}
