package com.ivor.openstream.presentation.stats

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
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
import com.ivor.openstream.presentation.components.ListSkeleton
import com.ivor.openstream.presentation.components.SkeletonBox
import com.ivor.openstream.presentation.components.bottomContentPadding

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
                state.isLoading -> item(key = "loading") { SkeletonBox(Modifier.padding(horizontal = 28.dp).fillMaxWidth().height(420.dp), shape = RoundedCornerShape(48.dp)) }

                state.isEmpty -> item(key = "empty") {
                    LibraryEmptyState(
                        icon = Icons.Default.BarChart,
                        title = stringResource(R.string.stats_none_title),
                        body = stringResource(R.string.stats_none_body)
                    )
                }

                else -> {
                    item(key = "recap") { RecapCards(state) }

                    if (state.loadingFacts || state.genres.isNotEmpty()) {
                        item(key = "genres-title") { SectionTitle(stringResource(R.string.stats_kinds)) }
                    }
                    if (state.loadingFacts) {
                        item(key = "genres-loading") { ListSkeleton(rows = 3) }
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
                            if (state.incomplete) Note(stringResource(R.string.stats_missing_some))
                            Note(stringResource(R.string.stats_how_counted))
                        }
                    }
                }
            }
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
                        text = watchedFor(genre.watchedMs),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 12.dp)
                    )
                }
                Box(
                    Modifier
                        .padding(top = 6.dp)
                        .fillMaxWidth((genre.watchedMs.toFloat() / longest).coerceIn(0.01f, 1f))
                        .height(18.dp)
                        .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(9.dp))
                )
            }
        }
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
                .clip(RoundedCornerShape(16.dp))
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
            text = watchedFor(title.watchedMs),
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
