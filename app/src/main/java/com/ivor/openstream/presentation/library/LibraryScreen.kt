package com.ivor.openstream.presentation.library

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Weekend
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import coil3.compose.AsyncImage
import com.ivor.openstream.R
import com.ivor.openstream.data.images.TmdbImages
import com.ivor.openstream.data.local.entity.DownloadEntity
import com.ivor.openstream.data.repository.UpcomingItem
import com.ivor.openstream.domain.model.DownloadStatus
import com.ivor.openstream.domain.model.WatchProgress
import com.ivor.openstream.presentation.calendar.CalendarViewModel
import com.ivor.openstream.presentation.components.CenteredListBox
import com.ivor.openstream.presentation.components.ExpressiveMotion
import com.ivor.openstream.presentation.components.LibraryEmptyState
import com.ivor.openstream.presentation.components.OnReselect
import com.ivor.openstream.presentation.components.PosterCard
import com.ivor.openstream.presentation.components.ShelfHeader
import com.ivor.openstream.presentation.components.SkeletonBox
import com.ivor.openstream.presentation.components.bottomContentPadding
import com.ivor.openstream.presentation.components.byWidth
import com.ivor.openstream.presentation.components.squish
import com.ivor.openstream.presentation.downloads.DownloadViewModel
import com.ivor.openstream.presentation.lists.ListCard
import com.ivor.openstream.presentation.lists.ListNameDialog
import com.ivor.openstream.presentation.lists.NewListCard
import com.ivor.openstream.presentation.watch_history.WatchHistoryViewModel
import com.ivor.openstream.presentation.watch_later.WatchLaterViewModel
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/**
 * Your stuff: everything the viewer has kept, downloaded or watched, a shelf of each. The shelves
 * open the full Saved, Downloads, History, Upcoming and Stats screens.
 */
@Composable
fun LibraryScreen(
    onOpenTitle: (mediaType: String, id: Int) -> Unit,
    onPlayDownload: (DownloadEntity) -> Unit,
    onResume: (WatchProgress) -> Unit,
    onOpenSaved: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenCalendar: () -> Unit,
    onOpenStats: () -> Unit,
    onOpenList: (Long) -> Unit,
    onBrowse: () -> Unit,
    scrollToTop: Long = 0L,
    savedViewModel: WatchLaterViewModel = hiltViewModel(),
    downloadsViewModel: DownloadViewModel = hiltViewModel(),
    historyViewModel: WatchHistoryViewModel = hiltViewModel(),
    calendarViewModel: CalendarViewModel = hiltViewModel()
) {
    val saved by savedViewModel.uiState.collectAsState()
    val lists by savedViewModel.lists.collectAsState()
    val downloads by downloadsViewModel.uiState.collectAsState()
    val history by historyViewModel.uiState.collectAsState()
    val calendar by calendarViewModel.state.collectAsState()
    var creatingList by rememberSaveable { mutableStateOf(false) }
    val listState = rememberLazyListState()
    OnReselect(scrollToTop) { listState.animateScrollToItem(0) }

    if (creatingList) {
        ListNameDialog(
            title = stringResource(R.string.li_new_list),
            confirmLabel = stringResource(R.string.create_label),
            onConfirm = { name ->
                creatingList = false
                savedViewModel.createList(name, onOpenList)
            },
            onDismiss = { creatingList = false }
        )
    }

    val loading = saved.isLoading || downloads.isLoading || history.isLoading
    val upcoming = calendar.items.filter { !it.airDate.isBefore(calendar.today) }.take(10)
    val recent = history.groups.flatMap { it.items }.distinctBy { it.mediaType to it.tmdbId }.take(4)
    val nothingYet = !loading && saved.totalCount == 0 && downloads.isEmpty && history.totalCount == 0 && lists.isEmpty()
    val posterWidth = byWidth(compact = 124.dp, medium = 144.dp, expanded = 156.dp)

    CenteredListBox(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background), maxContentWidth = 1100.dp) { gutter ->
        val edge = gutter + 16.dp
        val shelfPadding = PaddingValues(horizontal = edge)
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = bottomContentPadding)
        ) {
            item(key = "header") {
                Column(Modifier.statusBarsPadding().padding(start = edge + 4.dp, end = edge, top = 24.dp, bottom = 20.dp)) {
                    Text(
                        text = stringResource(R.string.nav_your_stuff),
                        style = MaterialTheme.typography.displayMedium,
                        fontWeight = FontWeight.Black,
                        modifier = Modifier.semantics { heading() }
                    )
                    val minutes = history.watchedThisWeekMs / 60_000L
                    Text(
                        text = when {
                            minutes >= 60 -> stringResource(R.string.library_week_hours, minutes / 60, minutes % 60)
                            minutes > 0 -> stringResource(R.string.library_week_minutes, minutes)
                            else -> stringResource(R.string.library_subtitle)
                        },
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
            }

            if (loading) {
                item(key = "loading") { LibrarySkeleton(Modifier.padding(horizontal = edge)) }
                return@LazyColumn
            }

            if (nothingYet) {
                item(key = "empty") {
                    LibraryEmptyState(
                        icon = Icons.Default.Weekend,
                        title = stringResource(R.string.library_empty_title),
                        body = stringResource(R.string.library_empty_body),
                        action = {
                            Button(onClick = onBrowse, shapes = ButtonDefaults.shapes(), modifier = Modifier.heightIn(min = 56.dp)) {
                                Text(stringResource(R.string.library_empty_action), style = MaterialTheme.typography.titleMedium)
                            }
                        }
                    )
                }
                return@LazyColumn
            }

            item(key = "places") {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(horizontal = edge)
                ) {
                    val active = downloads.inProgress.count { DownloadStatus.isActive(it.status) }
                    PlaceTile(
                        icon = Icons.Default.Bookmark,
                        name = stringResource(R.string.nav_saved),
                        count = saved.totalCount,
                        shape = RoundedCornerShape(topStart = 36.dp, bottomStart = 36.dp, topEnd = 14.dp, bottomEnd = 14.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        content = MaterialTheme.colorScheme.onPrimaryContainer,
                        onClick = onOpenSaved,
                        modifier = Modifier.weight(1f)
                    )
                    PlaceTile(
                        icon = Icons.Default.Download,
                        name = stringResource(R.string.nav_downloads),
                        count = downloads.completedCount + downloads.localFiles.size,
                        busy = active > 0,
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        content = MaterialTheme.colorScheme.onSecondaryContainer,
                        onClick = onOpenDownloads,
                        modifier = Modifier.weight(1f)
                    )
                    PlaceTile(
                        icon = Icons.Default.History,
                        name = stringResource(R.string.nav_history),
                        count = history.totalCount,
                        shape = RoundedCornerShape(topStart = 14.dp, bottomStart = 14.dp, topEnd = 36.dp, bottomEnd = 36.dp),
                        color = MaterialTheme.colorScheme.tertiaryContainer,
                        content = MaterialTheme.colorScheme.onTertiaryContainer,
                        onClick = onOpenHistory,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            downloads.inProgress.firstOrNull { DownloadStatus.isActive(it.status) }?.let { current ->
                item(key = "downloading") {
                    DownloadingNow(
                        current = current,
                        others = downloads.inProgress.size - 1,
                        onClick = onOpenDownloads,
                        modifier = Modifier.padding(start = edge, end = edge, top = 12.dp)
                    )
                }
            }

            if (upcoming.isNotEmpty()) {
                item(key = "upcoming") {
                    ShelfHeader(stringResource(R.string.library_coming_up), horizontal = edge + 4.dp, onMore = onOpenCalendar)
                    LazyRow(contentPadding = shelfPadding, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(upcoming, key = { "${it.mediaType}:${it.tmdbId}:${it.season}:${it.episode}" }) { item ->
                            UpcomingCard(item, calendar.today, onClick = { onOpenTitle(item.mediaType, item.tmdbId) })
                        }
                    }
                }
            }

            if (saved.items.isNotEmpty()) {
                item(key = "saved") {
                    ShelfHeader(stringResource(R.string.library_saved_for_later), horizontal = edge + 4.dp, onMore = onOpenSaved)
                    LazyRow(contentPadding = shelfPadding, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(saved.items.take(15), key = { "${it.entry.mediaType}:${it.entry.id}" }) { item ->
                            PosterCard(
                                mediaType = item.entry.mediaType,
                                id = item.entry.id,
                                title = item.entry.title,
                                posterPath = item.entry.posterPath,
                                row = "library-saved",
                                onOpen = { onOpenTitle(item.entry.mediaType, item.entry.id) },
                                modifier = Modifier.width(posterWidth).animateItem()
                            )
                        }
                    }
                }
            }

            if (downloads.library.isNotEmpty()) {
                item(key = "offline") {
                    ShelfHeader(stringResource(R.string.library_ready_offline), horizontal = edge + 4.dp, onMore = onOpenDownloads)
                    LazyRow(contentPadding = shelfPadding, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(downloads.library.take(15), key = { it.key }) { group ->
                            val first = group.items.first()
                            PosterCard(
                                mediaType = first.mediaType,
                                id = first.tmdbId,
                                title = group.title,
                                posterPath = group.posterPath,
                                row = "library-offline",
                                // One film or episode plays straight away; a show opens its list of episodes.
                                onOpen = { if (group.items.size == 1) onPlayDownload(first) else onOpenDownloads() },
                                modifier = Modifier.width(posterWidth).animateItem(),
                                overlay = {
                                    if (group.items.size > 1) CountBadge(group.items.size, Modifier.align(Alignment.TopEnd))
                                }
                            )
                        }
                    }
                }
            }

            item(key = "lists") {
                ShelfHeader(stringResource(R.string.li_your_lists), horizontal = edge + 4.dp)
                if (lists.isEmpty()) {
                    FirstListCard(onClick = { creatingList = true }, modifier = Modifier.padding(horizontal = edge))
                } else LazyRow(contentPadding = shelfPadding, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(lists, key = { it.id }) { list -> ListCard(list, onClick = { onOpenList(list.id) }, modifier = Modifier.animateItem()) }
                    item(key = "new") { NewListCard(onClick = { creatingList = true }) }
                }
            }

            if (recent.isNotEmpty()) {
                item(key = "recent") {
                    ShelfHeader(stringResource(R.string.library_watched_lately), horizontal = edge + 4.dp, onMore = onOpenHistory)
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp), modifier = Modifier.padding(horizontal = edge)) {
                        recent.forEachIndexed { index, entry ->
                            RecentRow(entry, index, recent.size, onClick = { if (entry.completed) onOpenTitle(entry.mediaType, entry.tmdbId) else onResume(entry) })
                        }
                    }
                }
                item(key = "stats") {
                    StatsCard(onClick = onOpenStats, modifier = Modifier.padding(start = edge, end = edge, top = 28.dp))
                }
            }
        }
    }
}

/** One of the three places at the top. The number is the picture; the name says what it counts. */
@Composable
private fun PlaceTile(
    icon: ImageVector,
    name: String,
    count: Int,
    shape: Shape,
    color: Color,
    content: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    busy: Boolean = false
) {
    val interaction = remember { MutableInteractionSource() }
    Surface(
        onClick = onClick,
        interactionSource = interaction,
        shape = shape,
        color = color,
        contentColor = content,
        modifier = modifier.squish(interaction, 0.94f)
    ) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 16.dp)) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(24.dp))
            Box(Modifier.padding(top = 18.dp).heightIn(min = 40.dp), contentAlignment = Alignment.BottomStart) {
                if (count > 0) {
                    Text(
                        text = if (count > 999) "999+" else "$count",
                        style = MaterialTheme.typography.headlineLarge,
                        fontWeight = FontWeight.Black,
                        maxLines = 1
                    )
                } else {
                    // A big zero says less than the name does.
                    Text(name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Text(
                text = if (count > 0) name else stringResource(R.string.library_place_empty),
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.graphicsLayer { alpha = if (count > 0) 1f else 0.8f }
            )
            // Always takes its room, so the three tiles stay the same height when a download starts.
            Box(Modifier.height(10.dp).padding(top = 6.dp)) {
                if (busy) LinearWavyProgressIndicator(color = content, trackColor = content.copy(alpha = 0.2f), modifier = Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun DownloadingNow(current: DownloadEntity, others: Int, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val progress by animateFloatAsState(current.progress / 100f, ExpressiveMotion.effectsSpec(), label = "Download progress")
    Surface(onClick = onClick, shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = modifier.fillMaxWidth()) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            AsyncImage(
                model = TmdbImages.url("w154", current.posterPath),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(width = 48.dp, height = 68.dp).clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest)
            )
            Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                Text(
                    stringResource(R.string.library_downloading, current.displayTitle),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = when {
                        others == 1 -> stringResource(R.string.library_downloading_one_more, current.progress)
                        others > 1 -> stringResource(R.string.library_downloading_more, current.progress, others)
                        else -> stringResource(R.string.library_downloading_percent, current.progress)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                LinearWavyProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
            }
        }
    }
}

@Composable
private fun UpcomingCard(item: UpcomingItem, today: LocalDate, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val days = ChronoUnit.DAYS.between(today, item.airDate).toInt()
    val soon = days <= 1
    Surface(
        onClick = onClick,
        interactionSource = interaction,
        shape = RoundedCornerShape(28.dp),
        color = if (soon) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = if (soon) MaterialTheme.colorScheme.onTertiaryContainer else MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.width(248.dp).squish(interaction)
    ) {
        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            AsyncImage(
                model = TmdbImages.url("w185", item.posterPath),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(width = 60.dp, height = 88.dp).clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest)
            )
            Column(Modifier.padding(start = 12.dp, end = 6.dp)) {
                Text(
                    text = when (days) {
                        0 -> stringResource(R.string.hi_today)
                        1 -> stringResource(R.string.day_tomorrow)
                        in 2..6 -> item.airDate.format(DateTimeFormatter.ofPattern("EEEE", Locale.getDefault()))
                        else -> item.airDate.format(DateTimeFormatter.ofPattern("d MMMM", Locale.getDefault()))
                    },
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(item.title, style = MaterialTheme.typography.labelLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val season = item.season
                val episode = item.episode
                if (season != null && episode != null) {
                    Text(
                        stringResource(R.string.episode_in_words, season, episode),
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun CountBadge(count: Int, modifier: Modifier = Modifier) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.primary,
        contentColor = MaterialTheme.colorScheme.onPrimary,
        modifier = modifier.padding(8.dp)
    ) {
        Text("$count", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp))
    }
}

/** Shared by the first and last row of a group: round outside, nearly square where rows meet. */
internal fun groupedShape(index: Int, count: Int): Shape {
    val top = if (index == 0) 28.dp else 8.dp
    val bottom = if (index == count - 1) 28.dp else 8.dp
    return RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom)
}

@Composable
private fun RecentRow(entry: WatchProgress, index: Int, count: Int, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    Surface(
        onClick = onClick,
        interactionSource = interaction,
        shape = groupedShape(index, count),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth().squish(interaction, 0.98f)
    ) {
        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(116.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest)) {
                AsyncImage(
                    model = TmdbImages.url("w300", entry.stillPath ?: entry.backdropPath ?: entry.posterPath),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
            Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                Text(entry.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val left = ((entry.durationMs - entry.positionMs) / 60_000L).coerceAtLeast(1L)
                val state = if (entry.completed) stringResource(R.string.cd_watched) else stringResource(R.string.details_minutes_left, left)
                Text(
                    text = if (entry.isMovie) state else stringResource(R.string.episode_in_words, entry.season, entry.episode) + " · " + state,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!entry.completed && entry.fraction > 0f) {
                    LinearWavyProgressIndicator(progress = { entry.fraction }, modifier = Modifier.padding(top = 6.dp).widthIn(max = 320.dp).fillMaxWidth())
                }
            }
            if (entry.completed) {
                Icon(Icons.Default.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(end = 6.dp))
            }
        }
    }
}

/** Stands in for the row of lists until there is one. */
@Composable
private fun FirstListCard(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val interaction = remember { MutableInteractionSource() }
    Surface(
        onClick = onClick,
        interactionSource = interaction,
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier.fillMaxWidth().squish(interaction, 0.98f)
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Surface(shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.secondaryContainer, contentColor = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.size(56.dp)) {
                Box(contentAlignment = Alignment.Center) { Icon(Icons.Default.Add, contentDescription = null) }
            }
            Column(Modifier.weight(1f).padding(start = 16.dp)) {
                Text(stringResource(R.string.library_first_list), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(stringResource(R.string.library_first_list_body), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun StatsCard(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val interaction = remember { MutableInteractionSource() }
    Surface(
        onClick = onClick,
        interactionSource = interaction,
        shape = RoundedCornerShape(36.dp),
        color = MaterialTheme.colorScheme.primary,
        contentColor = MaterialTheme.colorScheme.onPrimary,
        modifier = modifier.fillMaxWidth().squish(interaction, 0.98f)
    ) {
        Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
            Surface(shape = MaterialShapes.Cookie9Sided.toShape(), color = MaterialTheme.colorScheme.primaryContainer, contentColor = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(64.dp)) {
                Box(contentAlignment = Alignment.Center) { Icon(Icons.Default.BarChart, contentDescription = null, modifier = Modifier.size(30.dp)) }
            }
            Column(Modifier.weight(1f).padding(horizontal = 16.dp)) {
                Text(stringResource(R.string.stats_title), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold)
                Text(stringResource(R.string.library_stats_body), style = MaterialTheme.typography.bodyMedium)
            }
            Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null)
        }
    }
}

@Composable
private fun LibrarySkeleton(modifier: Modifier = Modifier) {
    Column(modifier) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            repeat(3) { SkeletonBox(Modifier.weight(1f).height(144.dp), shape = RoundedCornerShape(28.dp)) }
        }
        repeat(2) {
            SkeletonBox(Modifier.padding(top = 36.dp, bottom = 16.dp).size(width = 170.dp, height = 24.dp), shape = RoundedCornerShape(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                repeat(3) { SkeletonBox(Modifier.weight(1f).aspectRatio(0.68f), shape = RoundedCornerShape(22.dp)) }
            }
        }
    }
}
