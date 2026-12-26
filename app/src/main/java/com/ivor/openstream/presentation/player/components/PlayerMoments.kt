package com.ivor.openstream.presentation.player.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.ivor.openstream.R
import com.ivor.openstream.data.images.TmdbImages
import com.ivor.openstream.data.remote.model.EpisodeDto
import com.ivor.openstream.domain.model.WatchProgress
import com.ivor.openstream.presentation.components.ExpressiveMotion
import com.ivor.openstream.presentation.details.isReleased
import com.ivor.openstream.presentation.player.NextEpisodeTarget
import kotlin.math.ceil
import kotlinx.coroutines.delay

private const val COUNTDOWN_MS = 8_000

/**
 * What a double tap on one side looks like: that side lights up and a ripple stretches out of the
 * finger. It only draws, so the next tap still reaches the video or the button under it.
 *
 * @param from where the finger was, or null when a button or key did the skipping.
 */
@Composable
internal fun SeekRipple(forward: Boolean, sequence: Int, from: Offset?, seconds: Int, modifier: Modifier = Modifier) {
    val spread = remember { Animatable(1f) }
    val still = ExpressiveMotion.reducedMotion()
    LaunchedEffect(sequence) {
        if (still) return@LaunchedEffect
        spread.snapTo(0f)
        spread.animateTo(1f, tween(520, easing = FastOutSlowInEasing))
    }
    val side = remember { Path() }
    BoxWithConstraints(
        modifier
            .fillMaxSize()
            .drawBehind {
                side.rewind()
                val inner = size.width * 0.34f
                side.addOval(
                    if (forward) Rect(size.width - inner, -size.height * 0.35f, size.width + inner, size.height * 1.35f)
                    else Rect(-inner, -size.height * 0.35f, inner, size.height * 1.35f)
                )
                val center = from ?: Offset(if (forward) size.width - inner / 2 else inner / 2, size.height / 2)
                clipPath(side) {
                    drawRect(Color.Black.copy(alpha = 0.28f))
                    drawCircle(Color.White.copy(alpha = 0.30f - 0.14f * spread.value), radius = size.width * 0.5f * spread.value, center = center)
                }
            }
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier
                .align(if (forward) AbsoluteAlignment.CenterRight else AbsoluteAlignment.CenterLeft)
                .width(maxWidth * 0.3f)
        ) {
            Icon(if (forward) Icons.Default.FastForward else Icons.Default.FastRewind, contentDescription = null, tint = Color.White, modifier = Modifier.size(32.dp))
            Text(
                stringResource(if (forward) R.string.sheet_forward_seconds else R.string.sheet_back_seconds, seconds),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = Color.White
            )
        }
    }
}

/** The season as a strip of stills over the video, opened with its button or a swipe up. */
@Composable
internal fun EpisodeStrip(
    visible: Boolean,
    episodes: List<EpisodeDto>,
    currentEpisode: Int,
    progress: Map<Pair<Int, Int>, WatchProgress>,
    onSelect: (EpisodeDto) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(enabled = visible, onBack = onDismiss)
    val fade = ExpressiveMotion.finiteEffectsSpec()
    val slide = ExpressiveMotion.finiteSpatialSpec()
    AnimatedVisibility(visible, modifier.fillMaxSize(), enter = fadeIn(fade), exit = fadeOut(fade)) {
        val scrim = MaterialTheme.colorScheme.scrim
        Box(
            Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(0f to scrim.copy(alpha = 0.35f), 0.45f to scrim.copy(alpha = 0.6f), 1f to scrim.copy(alpha = 0.94f)))
                .clickable(remember { MutableInteractionSource() }, indication = null, onClickLabel = stringResource(R.string.action_close), onClick = onDismiss)
                .pointerInput(Unit) { detectVerticalDragGestures { _, amount -> if (amount > 14f) onDismiss() } }
        ) {
            Column(
                Modifier
                    .align(Alignment.BottomCenter)
                    .animateEnterExit(enter = slideInVertically(slide) { it }, exit = slideOutVertically(slide) { it })
                    .windowInsetsPadding(WindowInsets.displayCutout)
                    .padding(bottom = 20.dp)
            ) {
                Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(R.string.details_episodes),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Black,
                        color = Color.White,
                        modifier = Modifier.weight(1f).semantics { heading() }
                    )
                    IconButton(onClick = onDismiss, colors = IconButtonDefaults.iconButtonColors(contentColor = Color.White)) {
                        Icon(Icons.Default.Close, contentDescription = stringResource(R.string.action_close))
                    }
                }
                val playing = episodes.indexOfFirst { it.episodeNumber == currentEpisode }.coerceAtLeast(0)
                LazyRow(
                    state = rememberLazyListState(playing),
                    contentPadding = PaddingValues(horizontal = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(episodes, key = { it.id }) { episode ->
                        StripEpisode(episode, episode.episodeNumber == currentEpisode, progress[episode.seasonNumber to episode.episodeNumber]) {
                            if (episode.episodeNumber == currentEpisode) onDismiss() else onSelect(episode)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun StripEpisode(episode: EpisodeDto, playing: Boolean, progress: WatchProgress?, onClick: () -> Unit) {
    val out = episode.isReleased()
    val shape = RoundedCornerShape(24.dp)
    Column(Modifier.width(208.dp).clip(shape).clickable(enabled = out, onClick = onClick)) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(shape)
                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                .then(if (playing) Modifier.border(3.dp, MaterialTheme.colorScheme.primary, shape) else Modifier)
        ) {
            AsyncImage(
                model = TmdbImages.url("w300", episode.stillPath),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                alpha = if (out) 1f else 0.4f,
                modifier = Modifier.fillMaxSize()
            )
            when {
                playing -> Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primary, modifier = Modifier.align(Alignment.BottomStart).padding(10.dp)) {
                    Text(stringResource(R.string.er_now_playing), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp))
                }
                progress?.completed == true -> Icon(
                    Icons.Default.CheckCircle,
                    contentDescription = stringResource(R.string.details_watched),
                    tint = Color.White,
                    modifier = Modifier.align(Alignment.TopEnd).padding(10.dp).size(24.dp)
                )
                progress != null && progress.fraction > 0f -> LinearWavyProgressIndicator(
                    progress = { progress.fraction },
                    trackColor = Color.White.copy(alpha = 0.4f),
                    modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(12.dp)
                )
            }
        }
        Text(
            "${episode.episodeNumber}. ${episode.name}",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = if (playing) FontWeight.Black else FontWeight.SemiBold,
            color = Color.White.copy(alpha = if (out) 1f else 0.6f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 8.dp, end = 8.dp, top = 8.dp, bottom = 6.dp)
        )
    }
}

/**
 * The end of an episode on a phone or tablet: the next one's picture takes over, and the play
 * button fills up while it counts down to starting by itself.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun UpNextTakeover(target: NextEpisodeTarget, sameSeason: Boolean, fallbackArt: String?, onPlayNow: () -> Unit, onCancel: () -> Unit, modifier: Modifier = Modifier) {
    val latestPlayNow by rememberUpdatedState(onPlayNow)
    val elapsed = remember(target) { Animatable(0f) }
    val still = ExpressiveMotion.reducedMotion()
    LaunchedEffect(target) {
        if (still) {
            // Same eight seconds, one step a second instead of a sweep.
            repeat(COUNTDOWN_MS / 1_000) {
                delay(1_000)
                elapsed.snapTo((it + 1) * 1_000f / COUNTDOWN_MS)
            }
        } else {
            elapsed.animateTo(1f, tween(COUNTDOWN_MS, easing = LinearEasing))
        }
        latestPlayNow()
    }
    val scrim = MaterialTheme.colorScheme.scrim
    BoxWithConstraints(modifier.fillMaxSize().background(scrim).pointerInput(Unit) { detectTapGestures { } }) {
        val roomy = maxHeight >= 280.dp
        AsyncImage(
            model = TmdbImages.url("w1280", target.stillPath ?: fallbackArt),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to scrim.copy(alpha = 0.25f), 1f to scrim.copy(alpha = 0.92f))))
        Column(
            Modifier
                .align(Alignment.BottomStart)
                .windowInsetsPadding(WindowInsets.displayCutout)
                .padding(if (roomy) 32.dp else 16.dp)
                .widthIn(max = 560.dp)
        ) {
            val seconds = ceil((1f - elapsed.value) * COUNTDOWN_MS / 1_000f).toInt().coerceAtLeast(1)
            Text(
                stringResource(R.string.next_starts_in, seconds),
                style = if (roomy) MaterialTheme.typography.titleMedium else MaterialTheme.typography.labelLarge,
                color = Color.White.copy(alpha = 0.85f)
            )
            Text(
                text = nextLabel(target, sameSeason),
                style = if (roomy) MaterialTheme.typography.displaySmall else MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Black,
                color = Color.White,
                maxLines = if (roomy) 2 else 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.semantics { heading() }
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = if (roomy) 20.dp else 10.dp)) {
                val filled = MaterialTheme.colorScheme.primary
                Surface(
                    onClick = onPlayNow,
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .drawBehind {
                                val width = size.width * elapsed.value
                                val left = if (layoutDirection == LayoutDirection.Rtl) size.width - width else 0f
                                drawRect(filled.copy(alpha = 0.35f), Offset(left, 0f), Size(width, size.height))
                            }
                            .heightIn(min = if (roomy) 60.dp else 48.dp)
                            .padding(horizontal = 24.dp)
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null)
                        Text(stringResource(R.string.next_play_now), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    }
                }
                TextButton(
                    onClick = onCancel,
                    shapes = ButtonDefaults.shapes(),
                    colors = ButtonDefaults.textButtonColors(contentColor = Color.White),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) { Text(stringResource(R.string.next_not_now), style = MaterialTheme.typography.titleMedium) }
            }
        }
    }
}

/** "5. The one with the title", or "Season 2, episode 1" when a new season starts. */
@Composable
internal fun nextLabel(target: NextEpisodeTarget, sameSeason: Boolean): String {
    val title = target.title?.takeIf { it.isNotBlank() }
    return if (sameSeason && title != null) "${target.episode}. $title" else stringResource(R.string.episode_in_words, target.season, target.episode)
}
