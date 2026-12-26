package com.ivor.openstream.presentation.player.components

import android.content.Intent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.ivor.openstream.R
import com.ivor.openstream.data.images.TmdbImages
import com.ivor.openstream.data.local.entity.DownloadEntity
import com.ivor.openstream.data.remote.model.AnimeDetailsDto
import com.ivor.openstream.data.remote.model.AnimeDto
import com.ivor.openstream.data.remote.model.EpisodeDto
import com.ivor.openstream.data.remote.model.distinctTitles
import com.ivor.openstream.data.remote.model.listKey
import com.ivor.openstream.domain.model.DownloadStatus
import com.ivor.openstream.domain.model.WatchProgress
import com.ivor.openstream.presentation.components.ExpressiveMotion
import com.ivor.openstream.presentation.components.ListSkeleton
import com.ivor.openstream.presentation.components.PosterCard
import com.ivor.openstream.presentation.components.squish
import com.ivor.openstream.presentation.details.ActionButton
import com.ivor.openstream.presentation.player.NextEpisodeTarget
import com.ivor.openstream.ui.theme.ExpressiveShapes
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Which parts of [PlayerInfoPanel] to show; wide layouts split them between two columns. */
enum class PlayerInfoSections {
    /** Everything, for the panel under the video on phones and portrait tablets. */
    All,

    /** What's playing, the actions and the overview: under the video on wide windows. */
    About,

    /** The season's episodes, or titles like this movie: the column beside the video. */
    Queue
}

/**
 * Everything under the video in portrait: what is playing, what to do next, and the rest of the
 * season. Playback stays the hero; this panel only answers "where am I and what's next".
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PlayerInfoPanel(
    mediaType: String,
    season: Int,
    episode: Int,
    details: AnimeDetailsDto?,
    currentEpisode: EpisodeDto?,
    seasonEpisodes: List<EpisodeDto>,
    isLoadingEpisodes: Boolean,
    episodeProgress: Map<Pair<Int, Int>, WatchProgress>,
    nextEpisode: NextEpisodeTarget?,
    download: DownloadEntity?,
    canDownload: Boolean,
    isSaved: Boolean,
    onPlayEpisode: (season: Int, episode: Int) -> Unit,
    onDownload: () -> Unit,
    onRemoveDownload: () -> Unit,
    /** Opens the "Save to" sheet: Watch later, the user's lists, or a new list. */
    onSave: () -> Unit,
    onOpenDetails: () -> Unit,
    onOpenTitle: (id: Int, mediaType: String) -> Unit,
    modifier: Modifier = Modifier,
    sections: PlayerInfoSections = PlayerInfoSections.All
) {
    val isMovie = mediaType == "movie"
    val showAbout = sections != PlayerInfoSections.Queue
    val showQueue = sections != PlayerInfoSections.About
    // In its own column the queue starts at the top instead of after the overview.
    val queueTopPadding = if (sections == PlayerInfoSections.Queue) 8.dp else 28.dp
    val context = LocalContext.current

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 40.dp)
    ) {
        if (showAbout) item(key = "header") {
            Column(modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp)) {
                if (!isMovie && details != null) {
                    Row(
                        modifier = Modifier
                            .clip(ExpressiveShapes.small)
                            .clickable(onClickLabel = stringResource(R.string.misc_open_title, details.name), onClick = onOpenDetails)
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = details.name,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Icon(
                            Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                Text(
                    text = if (isMovie) details?.name.orEmpty() else currentEpisode?.name ?: stringResource(R.string.misc_episode_number, episode),
                    style = MaterialTheme.typography.headlineLarge,
                    fontWeight = FontWeight.Black,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .padding(top = 4.dp)
                        .semantics { heading() }
                )
                val runtime = if (isMovie) details?.runtime else currentEpisode?.runtime ?: details?.typicalRuntime
                val runtimeText = runtime?.takeIf { it > 0 }?.let { formatMinutes(it) }
                MetaRow(
                    parts = buildList {
                        if (!isMovie) add(stringResource(R.string.episode_in_words, season, episode))
                        runtimeText?.let { add(it) }
                        (if (isMovie) details?.date else currentEpisode?.airDate)
                            ?.takeIf { it.isNotBlank() }
                            ?.let { add(formatDay(it)) }
                    },
                    rating = (if (isMovie) details?.voteAverage else currentEpisode?.voteAverage)?.takeIf { it > 0 }
                )
            }
        }

        if (showAbout) item(key = "actions") {
            Column(modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp)) {
                if (nextEpisode != null) {
                    NextEpisodeCard(
                        target = nextEpisode,
                        sameSeason = nextEpisode.season == season,
                        fallbackArt = details?.backdropPath,
                        onClick = { onPlayEpisode(nextEpisode.season, nextEpisode.episode) }
                    )
                    Spacer(Modifier.height(20.dp))
                }
                // Close together on a wide window rather than spread across it.
                Row(Modifier.widthIn(max = 480.dp).fillMaxWidth()) {
                    val (downloadIcon, downloadLabel, busy) = when (download?.status) {
                        DownloadStatus.COMPLETED -> Triple(Icons.Default.DownloadDone, stringResource(R.string.cd_downloaded), false)
                        DownloadStatus.RUNNING -> Triple(Icons.Default.Download, "${download.progress}%", true)
                        DownloadStatus.RESOLVING, DownloadStatus.QUEUED -> Triple(Icons.Default.Download, stringResource(R.string.download_waiting), true)
                        else -> Triple(Icons.Default.Download, stringResource(R.string.action_download), false)
                    }
                    ActionButton(
                        icon = downloadIcon,
                        label = downloadLabel,
                        busy = busy,
                        on = download?.status == DownloadStatus.COMPLETED,
                        enabled = canDownload || download != null,
                        onClick = if (download?.status == DownloadStatus.COMPLETED) onRemoveDownload else onDownload,
                        clickLabel = if (download?.status == DownloadStatus.COMPLETED) stringResource(R.string.cd_delete_download) else stringResource(R.string.action_download)
                    )
                    ActionButton(
                        icon = if (isSaved) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                        label = if (isSaved) stringResource(R.string.nav_saved) else stringResource(R.string.action_save),
                        on = isSaved,
                        onClick = onSave
                    )
                    ActionButton(
                        icon = Icons.Default.Share,
                        label = stringResource(R.string.action_share),
                        on = false,
                        onClick = {
                            val name = details?.name ?: return@ActionButton
                            val link = "https://www.themoviedb.org/$mediaType/${details.id}"
                            val text = if (isMovie) "$name\n$link" else "$name, ${context.getString(R.string.episode_in_words, season, episode)}\n$link"
                            context.startActivity(
                                Intent.createChooser(
                                    Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text),
                                    context.getString(R.string.share_title, name)
                                )
                            )
                        }
                    )
                    ActionButton(
                        icon = Icons.Default.Info,
                        label = stringResource(R.string.st_details),
                        on = false,
                        onClick = onOpenDetails
                    )
                }
            }
        }

        val overview = if (isMovie) details?.overview else currentEpisode?.overview?.ifBlank { details?.overview }
        if (showAbout && !overview.isNullOrBlank()) {
            item(key = "overview") { ExpandableText(overview) }
        }

        if (!showQueue) return@LazyColumn

        if (!isMovie) {
            item(key = "episodes-title") {
                Row(
                    modifier = Modifier.padding(start = 20.dp, end = 8.dp, top = queueTopPadding, bottom = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.details_season, season),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Black,
                        modifier = Modifier
                            .weight(1f)
                            .semantics { heading() }
                    )
                    TextButton(onClick = onOpenDetails) { Text(stringResource(R.string.details_all_seasons)) }
                }
            }
            if (isLoadingEpisodes && seasonEpisodes.isEmpty()) {
                item(key = "episodes-loading") {
                    ListSkeleton(rows = 4)
                }
            }
            itemsIndexed(seasonEpisodes, key = { _, ep -> "ep:${ep.id}" }) { index, ep ->
                val isCurrent = ep.episodeNumber == episode
                val progress = episodeProgress[ep.seasonNumber to ep.episodeNumber]
                SegmentedListItem(
                    selected = isCurrent,
                    onClick = { if (!isCurrent) onPlayEpisode(ep.seasonNumber, ep.episodeNumber) },
                    shapes = ListItemDefaults.segmentedShapes(index = index, count = seasonEpisodes.size),
                    colors = ListItemDefaults.segmentedColors(),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 1.dp),
                    leadingContent = { EpisodeThumb(ep, progress) },
                    supportingContent = {
                        val epRuntimeText = ep.runtime?.takeIf { it > 0 }?.let { formatMinutes(it) }
                        Text(
                            text = if (isCurrent) stringResource(R.string.er_now_playing) else listOfNotNull(
                                epRuntimeText,
                                if (progress?.completed == true) stringResource(R.string.details_watched) else null
                            ).joinToString(" · ").ifEmpty { stringResource(R.string.misc_episode_number, ep.episodeNumber) },
                            color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal
                        )
                    },
                    trailingContent = if (isCurrent) {
                        { Icon(Icons.Default.GraphicEq, contentDescription = null, tint = MaterialTheme.colorScheme.primary) }
                    } else {
                        null
                    }
                ) {
                    Text(
                        text = "${ep.episodeNumber}. ${ep.name}",
                        fontWeight = if (isCurrent) FontWeight.Black else FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        } else {
            val recommendations = details?.recommendations?.results.orEmpty().filter { it.posterPath != null }
            if (recommendations.isNotEmpty()) {
                item(key = "more-like-this") {
                    Text(
                        text = stringResource(R.string.details_more_like_this),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Black,
                        modifier = Modifier
                            .padding(start = 20.dp, top = queueTopPadding, bottom = 12.dp)
                            .semantics { heading() }
                    )
                    if (sections != PlayerInfoSections.Queue) RecommendationRow(recommendations, onOpenTitle)
                }
                // A column of its own lists them vertically, like an up-next queue.
                if (sections == PlayerInfoSections.Queue) {
                    items(recommendations.distinctTitles(), key = { "rec:${it.listKey()}" }) { anime ->
                        RecommendationListItem(anime, onOpenTitle)
                    }
                }
            }
        }
    }
}

@Composable
private fun MetaRow(parts: List<String>, rating: Double?) {
    Row(
        modifier = Modifier.padding(top = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        rating?.let {
            Icon(Icons.Default.Star, contentDescription = stringResource(R.string.li_sort_rating), tint = MaterialTheme.colorScheme.tertiary, modifier = Modifier.size(16.dp))
            Text(
                text = String.format(Locale.US, " %.1f", it) + if (parts.isNotEmpty()) "  ·  " else "",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold
            )
        }
        Text(
            text = parts.joinToString("  ·  "),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/** The next episode with its own picture. The whole card plays it. */
@Composable
private fun NextEpisodeCard(target: NextEpisodeTarget, sameSeason: Boolean, fallbackArt: String?, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val corner by animateDpAsState(if (pressed) 20.dp else 32.dp, ExpressiveMotion.spatialSpec(), label = "Next corner")
    Surface(
        onClick = onClick,
        interactionSource = interaction,
        shape = RoundedCornerShape(corner.coerceAtLeast(0.dp)),
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        modifier = Modifier.widthIn(max = 640.dp).fillMaxWidth().squish(interaction, 0.98f)
    ) {
        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            AsyncImage(
                model = TmdbImages.url("w300", target.stillPath ?: fallbackArt),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .width(128.dp)
                    .aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(22.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            )
            Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                Text(stringResource(R.string.player_up_next), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                Text(
                    nextLabel(target, sameSeason),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Black,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.padding(end = 4.dp).size(48.dp).background(MaterialTheme.colorScheme.primary, CircleShape)
            ) {
                Icon(Icons.Default.PlayArrow, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(28.dp))
            }
        }
    }
}

@Composable
private fun ExpandableText(text: String) {
    // A new episode's overview starts collapsed again.
    var expanded by rememberSaveable(text) { mutableStateOf(false) }
    // Whether three lines actually cut the text off at this width and font size. A character
    // count guesses wrong both ways: short text wraps past three lines on a narrow phone, and
    // long text fits on a tablet.
    var truncated by remember(text) { mutableStateOf(false) }
    Column(
        modifier = Modifier
            .padding(start = 20.dp, end = 20.dp, top = 20.dp)
            .animateContentSize()
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyLarge,
            maxLines = if (expanded) Int.MAX_VALUE else 3,
            overflow = TextOverflow.Ellipsis,
            onTextLayout = { layout -> if (!expanded) truncated = layout.hasVisualOverflow }
        )
        if (truncated || expanded) {
            TextButton(onClick = { expanded = !expanded }, contentPadding = PaddingValues(0.dp)) {
                Text(if (expanded) stringResource(R.string.action_show_less) else stringResource(R.string.more_short))
            }
        }
    }
}

@Composable
internal fun EpisodeThumb(episode: EpisodeDto, progress: WatchProgress?) {
    Box(
        modifier = Modifier
            .width(112.dp)
            .aspectRatio(16f / 9f)
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
    ) {
        AsyncImage(
            model = episode.stillPath?.let { "https://image.tmdb.org/t/p/w300$it" },
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
        when {
            progress?.completed == true -> Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.45f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.CheckCircle, contentDescription = stringResource(R.string.details_watched), tint = MaterialTheme.colorScheme.primary)
            }
            progress != null && progress.fraction > 0f -> LinearWavyProgressIndicator(
                progress = { progress.fraction },
                trackColor = MaterialTheme.colorScheme.scrim.copy(alpha = 0.45f),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
            )
        }
    }
}

@Composable
private fun RecommendationRow(items: List<AnimeDto>, onOpen: (Int, String) -> Unit) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        items(items.distinctTitles(), key = { it.listKey() }) { anime ->
            PosterCard(
                mediaType = if (anime.mediaType == "tv") "tv" else "movie",
                id = anime.id,
                title = anime.name,
                posterPath = anime.posterPath,
                backdropPath = anime.backdropPath,
                row = "player",
                onOpen = { onOpen(anime.id, if (anime.mediaType == "tv") "tv" else "movie") },
                modifier = Modifier.width(132.dp)
            )
        }
    }
}

@Composable
private fun RecommendationListItem(anime: AnimeDto, onOpen: (Int, String) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 2.dp)
            .clip(ExpressiveShapes.medium)
            .clickable(onClickLabel = stringResource(R.string.misc_open_title, anime.name)) {
                onOpen(anime.id, if (anime.mediaType == "tv") "tv" else "movie")
            }
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AsyncImage(
            model = "https://image.tmdb.org/t/p/w185${anime.posterPath}",
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .width(64.dp)
                .aspectRatio(0.68f)
                .clip(ExpressiveShapes.small)
                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
        )
        Column(modifier = Modifier.padding(start = 14.dp)) {
            Text(
                text = anime.name,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            val meta = listOfNotNull(
                anime.date.take(4).takeIf { it.length == 4 },
                anime.voteAverage?.takeIf { it > 0 }?.let { String.format(Locale.US, "★ %.1f", it) }
            ).joinToString("  ·  ")
            if (meta.isNotEmpty()) {
                Text(
                    text = meta,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun formatMinutes(minutes: Int) =
    if (minutes >= 60) stringResource(R.string.misc_duration_hm, minutes / 60, minutes % 60)
    else stringResource(R.string.misc_duration_m, minutes)

private fun formatDay(isoDate: String): String =
    runCatching { LocalDate.parse(isoDate).format(DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.getDefault())) }
        .getOrDefault(isoDate)
