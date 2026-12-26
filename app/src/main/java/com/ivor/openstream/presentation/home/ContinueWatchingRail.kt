package com.ivor.openstream.presentation.home

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PageSize
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SportsScore
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import coil3.compose.AsyncImage
import com.ivor.openstream.R
import com.ivor.openstream.data.images.TmdbImages
import com.ivor.openstream.domain.model.WatchProgress
import com.ivor.openstream.presentation.components.ArtworkTheme
import com.ivor.openstream.presentation.components.byWidth
import com.ivor.openstream.presentation.components.glossy
import com.ivor.openstream.presentation.components.isCompactWidth
import com.ivor.openstream.presentation.components.rememberTilt
import com.ivor.openstream.presentation.components.squish
import java.time.LocalTime

/**
 * What the viewer is part way through. A phone shows the latest as one big card with the others
 * stacked behind it, to be swiped off like a pile of tickets; a tablet has room for a row.
 */
@Composable
fun ContinueWatchingRail(
    items: List<WatchProgress>,
    left: Map<String, LeftToWatch>,
    onResume: (WatchProgress) -> Unit,
    onOpenDetails: (WatchProgress) -> Unit,
    onRemove: (WatchProgress) -> Unit
) {
    if (!isCompactWidth) {
        val width = byWidth(compact = 300.dp, medium = 340.dp, expanded = 380.dp)
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(items, key = { "${it.mediaType}:${it.tmdbId}" }) { item ->
                ContinueCard(item, left[item.key]?.finishLine(), left[item.key]?.episodes ?: 0, { onResume(item) }, { onOpenDetails(item) }, { onRemove(item) }, Modifier.width(width).animateItem())
            }
        }
        return
    }
    val pager = rememberPagerState { items.size }
    val tilt = rememberTilt()
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        // Room at the end for the edges of the next cards.
        val peek = if (items.size > 1) 26.dp else 0.dp
        val cardWidth = maxWidth - 32.dp - peek
        HorizontalPager(
            state = pager,
            key = { items.getOrNull(it)?.let { item -> "${item.mediaType}:${item.tmdbId}" } ?: it },
            pageSize = PageSize.Fixed(cardWidth),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp + peek),
            beyondViewportPageCount = 2,
            modifier = Modifier.fillMaxWidth()
        ) { page ->
            val item = items.getOrNull(page) ?: return@HorizontalPager
            ContinueCard(
                item = item,
                finish = left[item.key]?.finishLine(),
                episodesLeft = left[item.key]?.episodes ?: 0,
                onResume = { onResume(item) },
                onOpenDetails = { onOpenDetails(item) },
                onRemove = { onRemove(item) },
                modifier = Modifier
                    .zIndex(-page.toFloat())
                    .graphicsLayer {
                        // How many cards down the pile this one is; negative once it has been swiped off.
                        val depth = page - pager.currentPage - pager.currentPageOffsetFraction
                        if (depth > 0f) {
                            val scale = 1f - 0.07f * depth.coerceAtMost(3f)
                            scaleX = scale
                            scaleY = scale
                            // Back to the top card's place, then out by one edge per card.
                            val shrink = size.width * (1f - scale) / 2f
                            val shift = -depth * size.width + shrink + 13.dp.toPx() * depth.coerceAtMost(2f)
                            translationX = if (rtl) -shift else shift
                            alpha = (3f - depth).coerceIn(0f, 1f)
                        }
                    }
                    // Only the card on top catches the light.
                    .glossy(tilt.takeIf { page == pager.currentPage }, RoundedCornerShape(36.dp))
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ContinueCard(
    item: WatchProgress,
    finish: FinishLine?,
    episodesLeft: Int,
    onResume: () -> Unit,
    onOpenDetails: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier
) {
    var menuOpen by remember { mutableStateOf(false) }
    val haptics = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val image = item.stillPath ?: item.backdropPath ?: item.posterPath
    ArtworkTheme(item.posterPath ?: image) {
        Surface(
            shape = RoundedCornerShape(36.dp),
            color = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = modifier
                .fillMaxWidth()
                .squish(interaction, 0.975f)
                .combinedClickable(
                    interactionSource = interaction,
                    indication = null,
                    onClick = onResume,
                    onClickLabel = stringResource(R.string.cd_resume),
                    onLongClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        menuOpen = true
                    },
                    onLongClickLabel = stringResource(R.string.misc_more_options)
                )
        ) {
            Column {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f)
                        .clip(RoundedCornerShape(36.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                ) {
                    AsyncImage(
                        model = TmdbImages.url("w780", image),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.5f to Color.Transparent, 1f to MaterialTheme.colorScheme.scrim.copy(alpha = 0.45f))))
                    Surface(
                        shape = MaterialShapes.Cookie9Sided.toShape(),
                        color = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.align(Alignment.Center).size(72.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) { Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(38.dp)) }
                    }
                    if (finish != null) FinishBadge(finish, episodesLeft, Modifier.align(Alignment.TopStart).padding(14.dp))
                }
                Row(Modifier.padding(start = 20.dp, top = 14.dp, end = 6.dp, bottom = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            item.title,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(item.whereYouAre(), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (item.fraction > 0f) {
                            LinearWavyProgressIndicator(
                                progress = { item.fraction },
                                trackColor = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.18f),
                                modifier = Modifier.fillMaxWidth().padding(top = 10.dp)
                            )
                        }
                    }
                    Box {
                        IconButton(onClick = { menuOpen = true }) {
                            Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.misc_more_options))
                        }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.hero_about)) },
                                onClick = {
                                    menuOpen = false
                                    onOpenDetails()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.continue_remove)) },
                                onClick = {
                                    menuOpen = false
                                    onRemove()
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

/** The end of a show is in sight, and how near it is. */
@Composable
private fun FinishBadge(finish: FinishLine, episodes: Int, modifier: Modifier) {
    val tonight = remember { LocalTime.now().hour.let { it >= 17 || it < 4 } }
    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.tertiaryContainer, contentColor = MaterialTheme.colorScheme.onTertiaryContainer, modifier = modifier) {
        Row(Modifier.padding(start = 10.dp, end = 14.dp, top = 7.dp, bottom = 7.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.SportsScore, contentDescription = null, modifier = Modifier.size(20.dp))
            Text(
                text = when (finish) {
                    FinishLine.LAST_EPISODE -> stringResource(R.string.finish_last)
                    FinishLine.ONE_SITTING -> stringResource(if (tonight) R.string.finish_tonight else R.string.finish_today, episodes)
                    FinishLine.FEW_LEFT -> stringResource(R.string.finish_left, episodes)
                    FinishLine.CAUGHT_UP -> if (episodes == 1) stringResource(R.string.finish_caught_up_one) else stringResource(R.string.finish_caught_up, episodes)
                },
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 6.dp)
            )
        }
    }
}

/** "Season 2, episode 4 · 18 min left", or "Next: season 2, episode 5" when that one hasn't begun. */
@Composable
internal fun WatchProgress.whereYouAre(): String {
    val left = stringResource(R.string.details_minutes_left, ((durationMs - positionMs) / 60_000L).coerceAtLeast(1L))
    return when {
        isUpNext && !isMovie -> stringResource(R.string.continue_next_episode, season, episode)
        isMovie -> left
        else -> stringResource(R.string.episode_in_words, season, episode) + "  ·  " + left
    }
}
