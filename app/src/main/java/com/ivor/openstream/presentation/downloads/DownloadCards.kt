@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package com.ivor.openstream.presentation.downloads

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.ivor.openstream.R
import com.ivor.openstream.data.images.TmdbImages
import com.ivor.openstream.data.local.entity.DownloadEntity
import com.ivor.openstream.domain.model.DownloadStatus
import com.ivor.openstream.domain.model.WatchProgress
import com.ivor.openstream.presentation.components.ArtworkTheme
import com.ivor.openstream.presentation.components.ExpressiveMotion
import com.ivor.openstream.presentation.components.squish
import com.ivor.openstream.presentation.player.components.PageHeading
import com.ivor.openstream.presentation.player.components.icon
import com.ivor.openstream.presentation.profiles.colors
import com.ivor.openstream.presentation.settings.SpaceBar
import java.util.Locale
import kotlin.math.min

// What the Downloads page is made of: how full the device is, what is on its way, what is ready.

// region Space

/** What downloads take up next to what is left. */
@Composable
internal fun SpaceCard(usedBytes: Long, freeBytes: Long, modifier: Modifier = Modifier) {
    val total = (usedBytes + freeBytes).coerceAtLeast(1).toFloat()
    val scheme = MaterialTheme.colorScheme
    Surface(shape = RoundedCornerShape(32.dp), color = scheme.surfaceContainerHigh, modifier = modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 20.dp, vertical = 18.dp)) {
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(formatBytes(usedBytes), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Black)
                    Text(stringResource(R.string.down_space_used), style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(formatBytes(freeBytes), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(stringResource(R.string.down_space_left), style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
                }
            }
            SpaceBar(
                listOf(usedBytes / total to scheme.primary, freeBytes / total to scheme.surfaceContainerHighest),
                Modifier.padding(top = 14.dp)
            )
        }
    }
}

// endregion

// region On its way

/**
 * Something being downloaded, in its poster's colours. The card itself fills up as it goes; the one
 * that is moving says how far in big numbers.
 */
@Composable
internal fun ActiveDownload(
    download: DownloadEntity,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onRetry: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) = ArtworkTheme(download.posterPath) {
    val scheme = MaterialTheme.colorScheme
    val failed = download.status == DownloadStatus.FAILED
    val moving = download.status == DownloadStatus.RUNNING
    val fill by animateFloatAsState(if (failed) 0f else download.progress / 100f, ExpressiveMotion.effectsSpec(), label = "Download")
    Surface(shape = RoundedCornerShape(28.dp), color = scheme.surfaceContainerHigh, modifier = modifier.fillMaxWidth()) {
        Column(
            Modifier
                .drawBehind { drawRect(scheme.primaryContainer, size = size.copy(width = size.width * fill)) }
                .animateContentSize(ExpressiveMotion.finiteSizeSpec())
                .padding(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Still(download, Modifier.width(104.dp))
                Column(Modifier.weight(1f).padding(start = 14.dp, end = 4.dp)) {
                    Text(download.displayTitle, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Black, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (download.mediaType != "movie") Text(
                        stringResource(R.string.episode_in_words, download.season, download.episode),
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (!moving) Text(
                        text = when (download.status) {
                            DownloadStatus.RESOLVING -> stringResource(R.string.downloads_getting_ready)
                            DownloadStatus.PAUSED -> stringResource(R.string.dl_paused_percent, download.progress)
                            DownloadStatus.FAILED -> download.errorMessage ?: stringResource(R.string.dl_failed)
                            else -> stringResource(R.string.player_waiting_start)
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (failed) scheme.error else scheme.onSurfaceVariant,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (download.isSmart) Text(
                        stringResource(R.string.dl_smart_tag),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = scheme.primary
                    )
                }
                if (!moving) ActiveButtons(download, onPause, onResume, onRetry, onCancel)
            }
            if (moving) Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 6.dp, top = 6.dp)) {
                Text(
                    stringResource(R.string.down_percent, download.progress),
                    style = MaterialTheme.typography.displaySmall.copy(fontFeatureSettings = "tnum"),
                    fontWeight = FontWeight.Black
                )
                Text(
                    text = if (download.totalBytes > 0) {
                        stringResource(R.string.down_size_of, formatBytes(download.downloadedBytes), formatBytes(download.totalBytes))
                    } else formatBytes(download.downloadedBytes),
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 2,
                    modifier = Modifier.weight(1f).padding(horizontal = 14.dp)
                )
                ActiveButtons(download, onPause, onResume, onRetry, onCancel)
            }
        }
    }
}

@Composable
private fun ActiveButtons(download: DownloadEntity, onPause: () -> Unit, onResume: () -> Unit, onRetry: () -> Unit, onCancel: () -> Unit) {
    val button: @Composable (ImageVector, Int, () -> Unit) -> Unit = { icon, label, onClick ->
        FilledIconButton(onClick = onClick, shapes = IconButtonDefaults.shapes(), modifier = Modifier.size(48.dp)) {
            Icon(icon, contentDescription = stringResource(label))
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        when (download.status) {
            DownloadStatus.RUNNING, DownloadStatus.QUEUED -> button(Icons.Default.Pause, R.string.cd_pause, onPause)
            DownloadStatus.PAUSED -> button(Icons.Default.PlayArrow, R.string.cd_resume, onResume)
            DownloadStatus.FAILED -> button(Icons.Default.Refresh, R.string.action_retry, onRetry)
            else -> LoadingIndicator(Modifier.size(48.dp))
        }
        IconButton(onClick = onCancel, shapes = IconButtonDefaults.shapes(), modifier = Modifier.size(48.dp)) {
            Icon(Icons.Default.Close, contentDescription = stringResource(R.string.cd_cancel_download))
        }
    }
}

// endregion

// region Ready

/** A finished title: its poster opens what can be done with it, the button plays it straight away. */
@Composable
internal fun ReadyPoster(group: DownloadGroup, seen: Float, onOpen: () -> Unit, onPlay: () -> Unit, modifier: Modifier = Modifier) {
    val interaction = remember { MutableInteractionSource() }
    Column(
        modifier
            .squish(interaction)
            .clickable(interaction, indication = null, onClickLabel = stringResource(R.string.misc_open_title, group.title), onClick = onOpen)
    ) {
        ArtworkTheme(group.posterPath) { Column {
            Box(Modifier.fillMaxWidth().aspectRatio(0.68f).clip(RoundedCornerShape(24.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest)) {
                AsyncImage(
                    model = TmdbImages.url("w342", group.posterPath),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                FilledIconButton(
                    onClick = onPlay,
                    shape = MaterialShapes.Cookie9Sided.toShape(),
                    modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp).size(48.dp)
                ) { Icon(Icons.Default.PlayArrow, contentDescription = stringResource(R.string.down_play_title, group.title), modifier = Modifier.size(26.dp)) }
            }
            if (seen > 0f) SeenBar(seen, Modifier.padding(start = 6.dp, end = 6.dp, top = 8.dp))
        } }
        Text(
            group.title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 6.dp, end = 6.dp, top = 8.dp)
        )
        Text(
            if (group.isMovie) formatBytes(group.totalBytes) else episodeCount(group.items.size),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 6.dp)
        )
    }
}

/** How much of a video has been seen. */
@Composable
private fun SeenBar(seen: Float, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(6.dp).background(MaterialTheme.colorScheme.surfaceContainerHighest, CircleShape)) {
        Box(Modifier.fillMaxWidth(seen.coerceIn(0.05f, 1f)).height(6.dp).background(MaterialTheme.colorScheme.primary, CircleShape))
    }
}

@Composable
private fun episodeCount(count: Int): String =
    if (count == 1) stringResource(R.string.season_one_episode) else stringResource(R.string.season_episodes, count)

/** Everything about one finished title, in its poster's colours: play it, its subtitles, or let it go. */
@Composable
internal fun ReadySheet(
    group: DownloadGroup,
    next: DownloadEntity,
    progress: (DownloadEntity) -> WatchProgress?,
    subtitleCount: (DownloadEntity) -> Int,
    onPlay: (DownloadEntity) -> Unit,
    onSubtitles: (DownloadEntity) -> Unit,
    onDelete: (DownloadEntity) -> Unit,
    onDeleteAll: () -> Unit,
    onDismiss: () -> Unit
) = ArtworkTheme(group.posterPath) {
    var opened by rememberSaveable(group.key) { mutableStateOf<String?>(null) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
            modifier = Modifier.navigationBarsPadding()
        ) {
            item(key = "title") {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 4.dp, end = 4.dp, bottom = 16.dp)) {
                    AsyncImage(
                        model = TmdbImages.url("w342", group.posterPath),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.width(96.dp).aspectRatio(0.68f).clip(RoundedCornerShape(24.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest)
                    )
                    Column(Modifier.padding(start = 18.dp)) {
                        Text(
                            group.title,
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Black,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.semantics { heading() }
                        )
                        Text(
                            if (group.isMovie) formatBytes(group.totalBytes)
                            else stringResource(R.string.dl_episodes_size, episodeCount(group.items.size), formatBytes(group.totalBytes)),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            item(key = "play") {
                val started = progress(next)?.let { !it.completed && it.positionMs > 0 } == true
                Button(onClick = { onPlay(next) }, shapes = ButtonDefaults.shapes(), modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp)) {
                    Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(28.dp))
                    Text(
                        text = when {
                            started && group.isMovie -> stringResource(R.string.down_carry_on)
                            started -> stringResource(R.string.down_carry_on_episode, next.episode)
                            group.isMovie -> stringResource(R.string.details_play)
                            else -> stringResource(R.string.down_play_episode, next.episode)
                        },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Black,
                        modifier = Modifier.padding(start = 8.dp)
                    )
                }
            }
            if (group.isMovie) item(key = "movie") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                    progress(next)?.let { watchedLine(it) }?.let {
                        Text(it, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                    }
                    FileButtons(subtitleCount(next), onSubtitles = { onSubtitles(next) }, onDelete = { onDelete(next) })
                }
            } else {
                val seasons = group.items.groupBy { it.season }
                seasons.forEach { (season, episodes) ->
                    item(key = "season:$season") {
                        PageHeading(stringResource(R.string.down_season, season), Modifier.padding(top = 8.dp))
                    }
                    itemsIndexed(episodes, key = { _, item -> item.downloadId }) { index, episode ->
                        EpisodeCard(
                            episode = episode,
                            index = index,
                            count = episodes.size,
                            progress = progress(episode),
                            subtitles = subtitleCount(episode),
                            open = opened == episode.downloadId,
                            onOpenChange = { opened = if (it) episode.downloadId else null },
                            onPlay = { onPlay(episode) },
                            onSubtitles = { onSubtitles(episode) },
                            onDelete = { onDelete(episode) },
                            modifier = Modifier.animateItem()
                        )
                    }
                }
                if (group.items.size > 1) item(key = "delete-all") {
                    TextButton(onClick = onDeleteAll, shapes = ButtonDefaults.shapes(), modifier = Modifier.fillMaxWidth().padding(top = 8.dp).heightIn(min = 48.dp)) {
                        Text(stringResource(R.string.down_delete_show), color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

/** One episode. Tapping plays it; the dots open what else can be done, right under it. */
@Composable
private fun EpisodeCard(
    episode: DownloadEntity,
    index: Int,
    count: Int,
    progress: WatchProgress?,
    subtitles: Int,
    open: Boolean,
    onOpenChange: (Boolean) -> Unit,
    onPlay: () -> Unit,
    onSubtitles: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onPlay,
        shape = ListItemDefaults.segmentedShapes(index = index, count = count).shape,
        color = if (open) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest,
        contentColor = if (open) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(Modifier.animateContentSize(ExpressiveMotion.finiteSizeSpec())) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 10.dp, top = 10.dp, bottom = 10.dp, end = 4.dp)) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.width(112.dp)) {
                    Still(episode, Modifier.fillMaxWidth())
                    if (progress?.completed == true) Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary) {
                        Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.padding(6.dp).size(20.dp))
                    } else if (progress != null && progress.fraction > 0f) {
                        SeenBar(progress.fraction, Modifier.align(Alignment.BottomCenter).padding(8.dp))
                    }
                }
                Column(Modifier.weight(1f).padding(start = 14.dp)) {
                    Text(
                        stringResource(R.string.misc_episode_number, episode.episode.toString()),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Black
                    )
                    episode.episodeTitle?.takeIf { it.isNotBlank() }?.let {
                        Text(it, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Text(
                        progress?.let { watchedLine(it) } ?: formatBytes(episode.sizeBytes),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = { onOpenChange(!open) }, shapes = IconButtonDefaults.shapes(), modifier = Modifier.size(48.dp)) {
                    Icon(
                        if (open) Icons.Default.Close else Icons.Default.MoreVert,
                        contentDescription = stringResource(if (open) R.string.dl_collapse else R.string.down_more_episode, episode.episode)
                    )
                }
            }
            if (open) FileButtons(subtitles, onSubtitles, onDelete, Modifier.padding(start = 10.dp, end = 10.dp, bottom = 10.dp))
        }
    }
}

@Composable
private fun FileButtons(subtitles: Int, onSubtitles: () -> Unit, onDelete: () -> Unit, modifier: Modifier = Modifier) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = modifier) {
        FilledTonalButton(
            onClick = onSubtitles,
            shapes = ButtonDefaults.shapes(),
            colors = ButtonDefaults.filledTonalButtonColors(
                containerColor = MaterialTheme.colorScheme.surfaceBright,
                contentColor = MaterialTheme.colorScheme.onSurface
            ),
            modifier = Modifier.weight(1f).heightIn(min = 52.dp)
        ) {
            Text(
                if (subtitles == 0) stringResource(R.string.down_add_subtitles) else stringResource(R.string.down_subtitles_count, subtitles),
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )
        }
        FilledTonalButton(
            onClick = onDelete,
            shapes = ButtonDefaults.shapes(),
            colors = ButtonDefaults.filledTonalButtonColors(
                containerColor = MaterialTheme.colorScheme.surfaceBright,
                contentColor = MaterialTheme.colorScheme.error
            ),
            modifier = Modifier.weight(1f).heightIn(min = 52.dp)
        ) { Text(stringResource(R.string.action_delete), fontWeight = FontWeight.Bold) }
    }
}

/** "Watched" or how long is left; null when it was never started. */
@Composable
private fun watchedLine(progress: WatchProgress): String? = when {
    progress.completed -> stringResource(R.string.details_watched)
    progress.positionMs <= 0 || progress.durationMs <= 0 -> null
    else -> stringResource(R.string.details_minutes_left, ((progress.durationMs - progress.positionMs) / 60_000).toInt().coerceAtLeast(1))
}

/** The episode's own picture, or the poster cut to fit. */
@Composable
private fun Still(download: DownloadEntity, modifier: Modifier = Modifier) {
    AsyncImage(
        model = TmdbImages.url("w300", download.stillPath ?: download.posterPath),
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = modifier.aspectRatio(16f / 9f).clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest)
    )
}

// endregion

internal fun formatBytes(bytes: Long): String {
    if (bytes <= 0) return "0 MB"
    val mb = bytes / (1024.0 * 1024.0)
    return if (mb >= 1024) String.format(Locale.US, "%.1f GB", mb / 1024) else String.format(Locale.US, "%.0f MB", mb)
}
