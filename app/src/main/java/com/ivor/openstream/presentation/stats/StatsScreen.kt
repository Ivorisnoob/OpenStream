package com.ivor.openstream.presentation.stats

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import com.ivor.openstream.presentation.components.CenteredListBox
import com.ivor.openstream.presentation.components.LibraryEmptyState
import com.ivor.openstream.presentation.components.LibraryHeader
import com.ivor.openstream.presentation.components.bottomContentPadding
import com.ivor.openstream.ui.theme.ExpressiveShapes

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun StatsScreen(
    onBackClick: () -> Unit,
    onOpenDetails: (mediaType: String, id: Int) -> Unit,
    viewModel: StatsViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsState()

    CenteredListBox(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) { gutter ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = gutter, end = gutter, bottom = bottomContentPadding)
        ) {
            item(key = "header") {
                LibraryHeader(
                    title = stringResource(R.string.stats_title),
                    subtitle = null,
                    onBackClick = onBackClick
                )
            }

            when {
                state.isLoading -> item(key = "loading") { Loading() }

                state.isEmpty -> item(key = "empty") {
                    LibraryEmptyState(
                        icon = Icons.Default.Insights,
                        title = stringResource(R.string.hi_nothing_watched),
                        body = stringResource(R.string.stats_empty_hint)
                    )
                }

                else -> {
                    item(key = "totals") { Totals(state) }

                    if (state.loadingFacts || state.genres.isNotEmpty()) {
                        item(key = "genres-title") { SectionTitle(stringResource(R.string.stats_genres)) }
                    }
                    if (state.loadingFacts) {
                        item(key = "genres-loading") { Loading() }
                    } else if (state.genres.isNotEmpty()) {
                        item(key = "genres") { GenreBars(state.genres) }
                    }

                    item(key = "titles-title") { SectionTitle(stringResource(R.string.stats_most_watched)) }
                    items(state.topTitles, key = { it.key }) { title ->
                        TitleRow(title, onClick = { onOpenDetails(title.mediaType, title.tmdbId) })
                    }

                    item(key = "note") {
                        Column(
                            modifier = Modifier.padding(horizontal = 24.dp, vertical = 20.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (state.incomplete) Note(stringResource(R.string.stats_incomplete))
                            Note(stringResource(R.string.stats_note))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Totals(state: StatsUiState) {
    Column(
        modifier = Modifier.padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Surface(
            shape = ExpressiveShapes.extraLarge,
            color = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                Modifier
                    .padding(24.dp)
                    .semantics(mergeDescendants = true) {}
            ) {
                Text(stringResource(R.string.stats_time_watched), style = MaterialTheme.typography.titleMedium)
                Text(
                    text = durationText(state.watchedMs),
                    style = MaterialTheme.typography.displayLarge,
                    fontWeight = FontWeight.Black
                )
            }
        }
        Row(
            modifier = Modifier.height(IntrinsicSize.Min),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val tile = Modifier
                .weight(1f)
                .fillMaxHeight()
            StatTile(stringResource(R.string.stats_episodes), state.episodes.toString(), tile)
            StatTile(stringResource(R.string.search_filter_movies), state.movies.toString(), tile)
            StatTile(
                stringResource(R.string.stats_shows_finished),
                if (state.loadingFacts) "…" else state.finishedShows.toString(),
                tile
            )
        }
    }
}

@Composable
private fun StatTile(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(
        shape = ExpressiveShapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .padding(16.dp)
                .semantics(mergeDescendants = true) {},
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(text = value, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        }
    }
}

/** One color throughout: length carries the value, and each row names its genre. */
@Composable
private fun GenreBars(genres: List<GenreTime>) {
    val longest = genres.maxOf { it.watchedMs }.coerceAtLeast(1L)
    Column(
        modifier = Modifier.padding(horizontal = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        genres.forEach { genre ->
            Column(Modifier.semantics(mergeDescendants = true) {}) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = genre.name,
                        style = MaterialTheme.typography.bodyLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = durationText(genre.watchedMs),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 12.dp)
                    )
                }
                Box(
                    Modifier
                        .padding(top = 6.dp)
                        .fillMaxWidth((genre.watchedMs.toFloat() / longest).coerceIn(0.01f, 1f))
                        .height(10.dp)
                        .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(topEnd = 4.dp, bottomEnd = 4.dp))
                )
            }
        }
        Note(stringResource(R.string.stats_genres_hint))
    }
}

@Composable
private fun TitleRow(title: TitleTime, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClickLabel = stringResource(R.string.misc_open_title, title.title), onClick = onClick)
            .padding(horizontal = 24.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        AsyncImage(
            model = TmdbImages.url("w185", title.posterPath),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .width(48.dp)
                .height(72.dp)
                .clip(ExpressiveShapes.small)
                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
        )
        Text(
            text = title.title,
            style = MaterialTheme.typography.titleMedium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = durationText(title.watchedMs),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.headlineSmall,
        fontWeight = FontWeight.Bold,
        modifier = Modifier
            .padding(start = 24.dp, end = 24.dp, top = 28.dp, bottom = 12.dp)
            .semantics { heading() }
    )
}

@Composable
private fun Note(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Loading() {
    Box(
        Modifier
            .fillMaxWidth()
            .padding(32.dp),
        contentAlignment = Alignment.Center
    ) { LoadingIndicator() }
}

@Composable
private fun durationText(ms: Long): String {
    val minutes = ms / 60_000L
    return if (minutes >= 60) {
        stringResource(R.string.misc_duration_hm, minutes / 60, minutes % 60)
    } else {
        stringResource(R.string.misc_duration_m, minutes)
    }
}
