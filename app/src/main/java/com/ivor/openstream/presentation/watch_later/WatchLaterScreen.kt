package com.ivor.openstream.presentation.watch_later

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.ivor.openstream.R
import com.ivor.openstream.data.local.entity.WatchLaterEntity
import com.ivor.openstream.presentation.components.ChoiceChips
import com.ivor.openstream.presentation.components.LibraryEmptyState
import com.ivor.openstream.presentation.components.LibraryHeader
import com.ivor.openstream.presentation.components.LocalSearchField
import com.ivor.openstream.presentation.components.PosterCard
import com.ivor.openstream.presentation.components.SkeletonBox
import com.ivor.openstream.presentation.components.bottomContentPadding
import com.ivor.openstream.presentation.components.byWidth
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun WatchLaterScreen(
    onBackClick: () -> Unit,
    onAnimeClick: (Int, String) -> Unit,
    viewModel: WatchLaterViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsState()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val undoLabel = stringResource(R.string.action_undo)
    var sortMenuOpen by remember { mutableStateOf(false) }
    val fullWidth: androidx.compose.foundation.lazy.grid.LazyGridItemSpanScope.() -> GridItemSpan = { GridItemSpan(maxLineSpan) }

    val remove: (WatchLaterEntity) -> Unit = { entry ->
        viewModel.remove(entry)
        scope.launch {
            val result = snackbar.showSnackbar(context.getString(R.string.li_removed_title, entry.title), actionLabel = undoLabel)
            if (result == SnackbarResult.ActionPerformed) viewModel.restore(entry)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = byWidth(compact = 120.dp, medium = 128.dp, expanded = 140.dp)),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = bottomContentPadding),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            item(key = "header", span = fullWidth) {
                LibraryHeader(
                    modifier = Modifier.bleed(16.dp),
                    title = stringResource(R.string.library_saved_for_later),
                    subtitle = when (state.totalCount) {
                        0 -> null
                        1 -> stringResource(R.string.count_title_one)
                        else -> stringResource(R.string.count_titles, state.totalCount)
                    },
                    onBackClick = onBackClick,
                    trailing = {
                        if (state.totalCount > 1) {
                            Box {
                                IconButton(onClick = { sortMenuOpen = true }) {
                                    Icon(Icons.AutoMirrored.Filled.Sort, contentDescription = stringResource(R.string.cd_sort_by, stringResource(state.sort.labelRes)))
                                }
                                DropdownMenu(expanded = sortMenuOpen, onDismissRequest = { sortMenuOpen = false }) {
                                    SavedSort.entries.forEach { option ->
                                        DropdownMenuItem(
                                            text = { Text(stringResource(option.labelRes)) },
                                            trailingIcon = if (option == state.sort) {
                                                { Icon(Icons.Default.Check, contentDescription = stringResource(R.string.cd_selected)) }
                                            } else {
                                                null
                                            },
                                            onClick = {
                                                sortMenuOpen = false
                                                viewModel.onSortChange(option)
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                )
            }

            if (state.totalCount > 0) {
                item(key = "search", span = fullWidth) {
                    Column(modifier = Modifier.bleed(16.dp)) {
                        LocalSearchField(
                            value = state.query,
                            onValueChange = viewModel::onQueryChange,
                            placeholder = stringResource(R.string.li_search_saved)
                        )
                        ChoiceChips(
                            options = SavedFilter.entries,
                            selected = state.filter,
                            label = { stringResource(it.labelRes) },
                            onSelect = viewModel::onFilterChange,
                            modifier = Modifier.padding(top = 12.dp)
                        )
                    }
                }
            }

            when {
                state.isLoading -> items(9, key = { "skeleton:$it" }) { SkeletonBox(Modifier.fillMaxWidth().aspectRatio(0.68f), shape = RoundedCornerShape(22.dp)) }
                state.totalCount == 0 -> item(key = "empty", span = fullWidth) {
                    LibraryEmptyState(
                        icon = Icons.Default.BookmarkBorder,
                        title = stringResource(R.string.li_nothing_saved),
                        body = stringResource(R.string.saved_none_body)
                    )
                }
                state.items.isEmpty() -> item(key = "no-matches", span = fullWidth) {
                    LibraryEmptyState(
                        icon = Icons.Default.SearchOff,
                        title = stringResource(R.string.nothing_found_title),
                        body = stringResource(R.string.saved_no_match_body),
                        action = {
                            TextButton(onClick = {
                                viewModel.onQueryChange("")
                                viewModel.onFilterChange(SavedFilter.ALL)
                            }) { Text(stringResource(R.string.search_clear_search_filters)) }
                        }
                    )
                }
            }

            items(state.items, key = { "saved:${it.entry.mediaType}:${it.entry.id}" }) { item ->
                SavedCard(
                    item = item,
                    onOpen = { onAnimeClick(item.entry.id, item.entry.mediaType) },
                    onRemove = { remove(item.entry) },
                    modifier = Modifier.animateItem()
                )
            }
        }

        SnackbarHost(
            hostState = snackbar,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = bottomContentPadding)
        )
    }

}

@Composable
private fun SavedCard(item: SavedItem, onOpen: () -> Unit, onRemove: () -> Unit, modifier: Modifier = Modifier) {
    var menuOpen by remember { mutableStateOf(false) }
    val entry = item.entry
    val latest = item.latest
    Box(modifier = modifier) {
        Column {
            PosterCard(
                mediaType = entry.mediaType,
                id = entry.id,
                title = entry.title,
                posterPath = entry.posterPath,
                row = "saved",
                onOpen = onOpen,
                onLongPress = { menuOpen = true },
                modifier = Modifier.fillMaxWidth(),
                overlay = {
                    if (latest != null && !latest.completed && latest.fraction > 0f) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surface,
                            modifier = Modifier.align(Alignment.BottomCenter).padding(8.dp)
                        ) {
                            LinearWavyProgressIndicator(progress = { latest.fraction }, modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp))
                        }
                    }
                }
            )
            latest?.let {
                Text(
                    text = when {
                        it.completed && it.isMovie -> stringResource(R.string.details_watched)
                        it.isMovie -> stringResource(R.string.details_minutes_left, ((it.durationMs - it.positionMs) / 60_000L).coerceAtLeast(1L))
                        it.completed -> stringResource(R.string.saved_last_watched, it.season, it.episode)
                        else -> stringResource(R.string.saved_you_are_on, it.season, it.episode)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
        }
        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
            DropdownMenuItem(text = { Text(stringResource(R.string.action_open)) }, onClick = { menuOpen = false; onOpen() })
            DropdownMenuItem(text = { Text(stringResource(R.string.action_remove_from_saved)) }, onClick = { menuOpen = false; onRemove() })
        }
    }
}

/** Lets a full-width grid row reach the screen edges past the grid's side padding. */
private fun Modifier.bleed(horizontal: Dp): Modifier = layout { measurable, constraints ->
    val extra = horizontal.roundToPx() * 2
    val placeable = measurable.measure(
        constraints.copy(minWidth = constraints.minWidth + extra, maxWidth = constraints.maxWidth + extra)
    )
    layout(placeable.width - extra, placeable.height) { placeable.place(-horizontal.roundToPx(), 0) }
}
