package com.ivor.openstream.presentation.details

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.ivor.openstream.R
import com.ivor.openstream.data.images.TmdbImages
import com.ivor.openstream.data.local.entity.DownloadEntity
import com.ivor.openstream.data.remote.model.AiringEpisodeDto
import com.ivor.openstream.data.remote.model.AnimeDetailsDto
import com.ivor.openstream.data.remote.model.EpisodeDto
import com.ivor.openstream.domain.model.DownloadStatus
import com.ivor.openstream.domain.model.WatchProgress
import com.ivor.openstream.presentation.components.ExpressiveMotion
import com.ivor.openstream.presentation.components.squish

/** The seasons as buttons that change shape when picked. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun SeasonPicker(
    details: AnimeDetailsDto,
    selected: Int?,
    onSelect: (Int) -> Unit
) {
    val seasons = details.orderedSeasons()
    if (seasons.size <= 1) return
    val rowState = rememberLazyListState()
    val haptics = LocalHapticFeedback.current
    // Keep the picked season in view, e.g. after swiping to it from the episode list.
    LaunchedEffect(selected) {
        val index = seasons.indexOfFirst { it.seasonNumber == selected }
        if (index > 0) rowState.animateScrollToItem(index)
    }
    LazyRow(
        state = rowState,
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.padding(bottom = 8.dp)
    ) {
        items(seasons, key = { it.seasonNumber }) { season ->
            ToggleButton(
                checked = season.seasonNumber == selected,
                onCheckedChange = {
                    haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                    onSelect(season.seasonNumber)
                },
                modifier = Modifier.heightIn(min = 48.dp).semantics { role = Role.Tab }
            ) {
                Text(season.name, maxLines = 1)
            }
        }
    }
}

/** The newest episode of a show, ready to play from the top of the list instead of somewhere inside it. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun NewestEpisodeCard(episode: AiringEpisodeDto, onPlay: () -> Unit, modifier: Modifier = Modifier) {
    val interaction = remember { MutableInteractionSource() }
    Surface(
        onClick = onPlay,
        interactionSource = interaction,
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.tertiaryContainer,
        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
        modifier = modifier.fillMaxWidth().squish(interaction, 0.98f)
    ) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Surface(
                shape = MaterialShapes.Cookie7Sided.toShape(),
                color = MaterialTheme.colorScheme.tertiary,
                contentColor = MaterialTheme.colorScheme.onTertiary,
                modifier = Modifier.size(56.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.PlayArrow, contentDescription = stringResource(R.string.play_episode, episode.episodeNumber.toString()), modifier = Modifier.size(30.dp))
                }
            }
            Column(Modifier.weight(1f).padding(start = 14.dp, end = 4.dp)) {
                val plainName = stringResource(R.string.misc_episode_number, episode.episodeNumber.toString())
                val name = episode.name?.takeIf { it.isNotBlank() && it != "Episode ${episode.episodeNumber}" }
                val date = episode.airDate?.takeIf { it.isNotBlank() }?.let { friendlyDate(it) }
                Text(
                    listOfNotNull(stringResource(R.string.details_newest_episode), date).joinToString("  ·  "),
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    if (name == null) plainName else "${episode.episodeNumber}. $name",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/** How far through the season the viewer is, and the way to mark all of it. */
@Composable
internal fun SeasonProgress(watched: Int, total: Int, onToggleAll: () -> Unit, modifier: Modifier = Modifier) {
    val done = watched >= total
    val fraction by animateFloatAsState(watched / total.coerceAtLeast(1).toFloat(), ExpressiveMotion.effectsSpec(), label = "Season progress")
    Row(modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(
                text = when {
                    done -> stringResource(R.string.season_all_watched)
                    watched == 0 && total == 1 -> stringResource(R.string.season_one_episode)
                    watched == 0 -> stringResource(R.string.season_episodes, total)
                    else -> stringResource(R.string.season_some_watched, watched, total)
                },
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (watched in 1 until total) LinearWavyProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
        }
        TextButton(onClick = onToggleAll, modifier = Modifier.padding(start = 8.dp)) {
            Text(stringResource(if (done) R.string.season_mark_none else R.string.season_mark_all))
        }
    }
}

/**
 * One episode. The card itself fills with colour as the episode is watched. The one to watch next is
 * [featured]: a big still with a play button, so it is found without reading.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun EpisodeCard(
    episode: EpisodeDto,
    progress: WatchProgress?,
    download: DownloadEntity?,
    featured: Boolean,
    onPlay: () -> Unit,
    onDownload: () -> Unit,
    onDownloadLongPress: () -> Unit,
    onSetWatched: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    showOverview: Boolean = true
) {
    val released = episode.isReleased()
    val watched = progress?.completed == true
    var menuOpen by remember { mutableStateOf(false) }
    val haptics = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val markWatchedLabel = stringResource(if (watched) R.string.episode_not_seen else R.string.episode_seen)
    val downloadLabel = stringResource(R.string.action_download)
    val chooseSourceLabel = stringResource(R.string.dl_choose_source)
    val fill by animateFloatAsState(if (watched) 1f else progress?.fraction ?: 0f, ExpressiveMotion.effectsSpec(), label = "Watched")
    val fillColor = MaterialTheme.colorScheme.secondaryContainer
    val shape = RoundedCornerShape(if (featured) 36.dp else 28.dp)

    Surface(
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier
            .fillMaxWidth()
            .squish(interaction, 0.98f)
            .combinedClickable(
                interactionSource = interaction,
                indication = null,
                enabled = released,
                onClick = onPlay,
                onLongClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    menuOpen = true
                },
                onClickLabel = stringResource(R.string.play_episode, episode.episodeNumber),
                onLongClickLabel = stringResource(R.string.misc_more_options)
            )
            .semantics(mergeDescendants = true) {
                customActions = listOf(
                    CustomAccessibilityAction(markWatchedLabel) { onSetWatched(!watched); true },
                    CustomAccessibilityAction(downloadLabel) { onDownload(); true },
                    CustomAccessibilityAction(chooseSourceLabel) { onDownloadLongPress(); true }
                )
            }
    ) {
        Column(
            Modifier
                .drawBehind {
                    val width = size.width * fill.coerceIn(0f, 1f)
                    if (width > 0f) drawRect(fillColor, topLeft = Offset(if (rtl) size.width - width else 0f, 0f), size = Size(width, size.height))
                }
                .graphicsLayer { alpha = if (released) 1f else 0.6f }
                .padding(10.dp)
        ) {
            if (featured) {
                EpisodeStill(episode, watched, big = true, Modifier.fillMaxWidth())
                Row(Modifier.padding(start = 10.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    EpisodeWords(episode, progress, released, Modifier.weight(1f), big = true)
                    if (released) EpisodeDownloadAction(download, onDownload, onDownloadLongPress)
                }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    EpisodeStill(episode, watched, big = false, Modifier.width(136.dp))
                    EpisodeWords(episode, progress, released, Modifier.weight(1f).padding(start = 14.dp), big = false)
                    if (released) EpisodeDownloadAction(download, onDownload, onDownloadLongPress)
                }
            }
            if (showOverview && episode.overview.isNotBlank()) {
                Text(
                    text = episode.overview,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = if (featured) 3 else 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 10.dp, start = 8.dp, end = 8.dp, bottom = 4.dp)
                )
            }
        }
        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
            DropdownMenuItem(
                text = { Text(markWatchedLabel) },
                leadingIcon = { Icon(Icons.Default.CheckCircle, contentDescription = null) },
                onClick = {
                    menuOpen = false
                    onSetWatched(!watched)
                }
            )
            DropdownMenuItem(
                text = { Text(downloadLabel) },
                leadingIcon = { Icon(Icons.Default.Download, contentDescription = null) },
                onClick = {
                    menuOpen = false
                    onDownload()
                }
            )
            DropdownMenuItem(
                text = { Text(chooseSourceLabel) },
                leadingIcon = { Icon(Icons.Default.Tune, contentDescription = null) },
                onClick = {
                    menuOpen = false
                    onDownloadLongPress()
                }
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun EpisodeStill(episode: EpisodeDto, watched: Boolean, big: Boolean, modifier: Modifier) {
    Box(
        modifier
            .aspectRatio(16f / 9f)
            .clip(RoundedCornerShape(if (big) 28.dp else 20.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
        contentAlignment = Alignment.Center
    ) {
        if (episode.stillPath == null) {
            Text(
                "${episode.episodeNumber}",
                style = if (big) MaterialTheme.typography.displayLarge else MaterialTheme.typography.headlineLarge,
                fontWeight = FontWeight.Black,
                color = MaterialTheme.colorScheme.primary
            )
        } else {
            AsyncImage(
                model = TmdbImages.url(if (big) "w780" else "w300", episode.stillPath),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
        when {
            watched -> Surface(
                shape = MaterialShapes.Cookie9Sided.toShape(),
                color = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp).size(28.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.Check, contentDescription = stringResource(R.string.cd_watched), modifier = Modifier.size(18.dp))
                }
            }
            big && episode.isReleased() -> Surface(
                shape = MaterialShapes.Cookie9Sided.toShape(),
                color = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.size(68.dp)
            ) {
                Box(contentAlignment = Alignment.Center) { Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(36.dp)) }
            }
        }
    }
}

@Composable
private fun EpisodeWords(episode: EpisodeDto, progress: WatchProgress?, released: Boolean, modifier: Modifier, big: Boolean) {
    val plainName = stringResource(R.string.misc_episode_number, episode.episodeNumber.toString())
    val name = episode.name.ifBlank { plainName }
    // TMDB calls unnamed episodes "Episode 5"; the number in front would say it twice.
    val title = if (name == plainName || name == "Episode ${episode.episodeNumber}") plainName else "${episode.episodeNumber}. $name"
    val started = progress != null && !progress.completed && progress.fraction > 0f
    val facts = when {
        !released -> episode.airDate?.takeIf { it.isNotBlank() }?.let { stringResource(R.string.coming_date, formatDate(it, "d MMMM")) } ?: stringResource(R.string.coming_soon)
        started && progress != null -> stringResource(R.string.details_minutes_left, ((progress.durationMs - progress.positionMs) / 60_000L).coerceAtLeast(1L))
        else -> listOfNotNull(
            episode.runtime?.takeIf { it > 0 }?.let { formatRuntime(it) },
            episode.airDate?.takeIf { it.isNotBlank() }?.let { formatDate(it, "d MMM yyyy") }
        ).joinToString("  ·  ")
    }
    Column(modifier) {
        Text(
            title,
            style = if (big) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        if (facts.isNotEmpty()) {
            Text(
                facts,
                style = MaterialTheme.typography.bodyMedium,
                color = if (started) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = if (started) FontWeight.SemiBold else null,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp)
            )
        }
    }
}

/** Download state for one episode: start, progress, or done. Failed downloads can be retried here. */
@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun EpisodeDownloadAction(download: DownloadEntity?, onDownload: () -> Unit, onDownloadLongPress: () -> Unit) {
    val downloadingDescription = stringResource(R.string.cd_downloading_percent, download?.progress ?: 0)
    val haptics = LocalHapticFeedback.current
    when (download?.status) {
        DownloadStatus.COMPLETED -> Icon(
            Icons.Default.DownloadDone,
            contentDescription = stringResource(R.string.cd_downloaded),
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(12.dp)
        )
        DownloadStatus.RESOLVING, DownloadStatus.QUEUED -> LoadingIndicator(Modifier.padding(8.dp).size(32.dp))
        DownloadStatus.RUNNING -> CircularWavyProgressIndicator(
            progress = { download.progress / 100f },
            modifier = Modifier.padding(8.dp).size(32.dp).semantics { contentDescription = downloadingDescription }
        )
        else -> {
            val isRetry = download?.status == DownloadStatus.FAILED
            val isPaused = download?.status == DownloadStatus.PAUSED
            val label = stringResource(if (isRetry) R.string.action_try_again else if (isPaused) R.string.cd_resume else R.string.action_download)
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .combinedClickable(
                        onClick = onDownload,
                        onLongClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            onDownloadLongPress()
                        },
                        onClickLabel = label,
                        onLongClickLabel = stringResource(R.string.dl_choose_source),
                        role = Role.Button
                    )
            ) {
                Icon(if (isRetry) Icons.Default.Refresh else if (isPaused) Icons.Default.PlayArrow else Icons.Default.Download, contentDescription = label)
            }
        }
    }
}
