@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.ivor.openstream.presentation.search

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridItemSpanScope
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Animation
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FamilyRestroom
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FilterAltOff
import androidx.compose.material.icons.filled.FilterVintage
import androidx.compose.material.icons.filled.Gavel
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Nightlight
import androidx.compose.material.icons.filled.RocketLaunch
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material.icons.filled.SentimentVerySatisfied
import androidx.compose.material.icons.filled.TheaterComedy
import androidx.compose.material.icons.filled.TravelExplore
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import coil3.compose.AsyncImage
import com.ivor.openstream.R
import com.ivor.openstream.data.remote.model.AnimeDto
import com.ivor.openstream.domain.model.BrowseGenre
import com.ivor.openstream.presentation.components.ChoiceChips
import com.ivor.openstream.presentation.components.ConnectedChoiceGroup
import com.ivor.openstream.presentation.components.ExpressiveBackButton
import com.ivor.openstream.presentation.components.LibraryEmptyState
import com.ivor.openstream.presentation.components.OnReselect
import com.ivor.openstream.presentation.components.PosterCard
import com.ivor.openstream.presentation.components.SkeletonBox
import com.ivor.openstream.presentation.components.TitlePreview
import com.ivor.openstream.presentation.components.TitlePreviews
import com.ivor.openstream.presentation.components.bottomContentPadding
import com.ivor.openstream.presentation.components.byWidth
import com.ivor.openstream.presentation.components.isCompactWidth
import com.ivor.openstream.presentation.components.squish
import com.ivor.openstream.ui.theme.ExpressiveShapes
import com.ivor.openstream.ui.theme.onScrim
import java.util.Locale

private val FullWidth: LazyGridItemSpanScope.() -> GridItemSpan = { GridItemSpan(maxLineSpan) }

@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
fun SearchScreen(
    onBackClick: () -> Unit,
    onAnimeClick: (Int, String) -> Unit,
    focusTrigger: Long = 0L,
    /** Opens as the page of this genre, with its name in place of the search box. */
    startGenre: BrowseGenre? = null,
    onOpenGenre: (BrowseGenre) -> Unit = {},
    viewModel: SearchViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsState()
    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val gridState = rememberLazyGridState()
    val open: (AnimeDto) -> Unit = { onAnimeClick(it.id, if (it.isMovie) "movie" else "tv") }
    val results = state.visibleResults
    val genreArt = if (startGenre == null) viewModel.genreArt.collectAsState().value else emptyMap()
    var showFilters by rememberSaveable { mutableStateOf(false) }

    if (showFilters) {
        FiltersSheet(
            filters = state.filters,
            matchCount = results.size,
            onChange = viewModel::onFiltersChange,
            onReset = viewModel::resetFilters,
            onDismiss = { showFilters = false }
        )
    }

    // Tapping the Search tab while already on it focuses the field.
    OnReselect(focusTrigger) {
        gridState.animateScrollToItem(0)
        focusRequester.requestFocus()
    }
    LaunchedEffect(startGenre) { if (startGenre != null && state.genre != startGenre) viewModel.selectGenre(startGenre) }
    // Looking through results means the typing is done, so the keyboard makes room.
    LaunchedEffect(gridState.isScrollInProgress) { if (gridState.isScrollInProgress) focusManager.clearFocus() }

    // Infinite scroll: fetch the next page as the grid nears its end.
    val nearEnd by remember {
        derivedStateOf {
            val last = gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            last >= gridState.layoutInfo.totalItemsCount - 6
        }
    }
    LaunchedEffect(nearEnd, results.size) {
        if (nearEnd && results.isNotEmpty()) viewModel.loadMore()
    }

    LazyVerticalGrid(
        state = gridState,
        columns = GridCells.Adaptive(minSize = byWidth(compact = 112.dp, medium = 128.dp, expanded = 140.dp)),
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = bottomContentPadding),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        item(key = "header", span = FullWidth) {
            if (startGenre != null) {
                Column(Modifier.statusBarsPadding().padding(top = 8.dp)) {
                    ExpressiveBackButton(onClick = onBackClick, modifier = Modifier.size(48.dp))
                    Text(
                        text = stringResource(startGenre.labelRes),
                        style = MaterialTheme.typography.displayMedium,
                        fontWeight = FontWeight.Black,
                        modifier = Modifier.padding(start = 4.dp, top = 20.dp).semantics { heading() }
                    )
                }
                return@item
            }
            Column(modifier = Modifier.statusBarsPadding().padding(top = 24.dp)) {
                Text(
                    text = stringResource(R.string.search_title),
                    style = MaterialTheme.typography.displayMedium,
                    fontWeight = FontWeight.Black,
                    modifier = Modifier
                        .padding(start = 4.dp, bottom = 16.dp)
                        .semantics { heading() }
                )
                TextField(
                    value = state.query,
                    onValueChange = viewModel::onQueryChange,
                    placeholder = { Text(stringResource(R.string.search_field_hint)) },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    trailingIcon = {
                        if (state.query.isNotEmpty() || state.genre != null) {
                            IconButton(onClick = viewModel::clear) {
                                Icon(Icons.Default.Close, contentDescription = stringResource(R.string.cd_clear_search))
                            }
                        }
                    },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.titleMedium,
                    shape = CircleShape,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = {
                        viewModel.submit()
                        focusManager.clearFocus()
                    }),
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 64.dp)
                        .focusRequester(focusRequester)
                )
            }
        }

        if (!state.isBrowsing) {
            item(key = "controls", span = FullWidth) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    state.genre?.takeIf { startGenre == null }?.let { genre ->
                        InputChip(
                            selected = true,
                            onClick = viewModel::clear,
                            label = { Text(stringResource(genre.labelRes)) },
                            trailingIcon = { Icon(Icons.Default.Close, contentDescription = stringResource(R.string.cd_stop_genre, stringResource(genre.labelRes)), modifier = Modifier.size(18.dp)) },
                            shape = ExpressiveShapes.small
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ChoiceChips(
                            options = if (state.genre?.isAnime == true) {
                                listOf(SearchFilter.ALL, SearchFilter.MOVIES, SearchFilter.SERIES)
                            } else {
                                SearchFilter.entries
                            },
                            selected = state.filter,
                            label = { stringResource(it.labelRes) },
                            onSelect = viewModel::onFilterSelected,
                            modifier = Modifier.weight(1f)
                        )
                        SortMenu(state.sort, onSelect = viewModel::onSortSelected)
                    }
                    ActiveFiltersRow(
                        filters = state.filters,
                        onOpen = { showFilters = true },
                        onChange = viewModel::onFiltersChange
                    )
                }
            }
        }

        when {
            // For a moment, before the genre page has asked for its titles.
            state.isBrowsing && startGenre != null -> skeletonCards()

            state.isBrowsing -> browseContent(
                state = state,
                genreArt = genreArt,
                onRecent = { query ->
                    viewModel.submit(query)
                    focusManager.clearFocus()
                },
                onRemoveRecent = viewModel::removeRecent,
                onClearRecent = viewModel::clearRecent,
                onOpen = open,
                onGenre = { genre ->
                    focusManager.clearFocus()
                    onOpenGenre(genre)
                }
            )

            state.isLoading -> skeletonCards()

            state.error != null -> item(key = "error", span = FullWidth) {
                LibraryEmptyState(
                    icon = Icons.Default.SearchOff,
                    title = stringResource(R.string.search_error_title),
                    body = stringResource(R.string.search_error_body),
                    action = { Button(onClick = viewModel::retry, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.action_try_again)) } }
                )
            }

            results.isEmpty() && state.filters.activeCount > 0 && !state.isLoadingMore -> item(key = "no-filtered-results", span = FullWidth) {
                LibraryEmptyState(
                    icon = Icons.Default.FilterAltOff,
                    title = stringResource(R.string.search_filters_hide_title),
                    body = stringResource(R.string.search_filters_hide_body),
                    action = { Button(onClick = viewModel::resetFilters, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.search_clear_filters)) } }
                )
            }

            results.isEmpty() && state.query.trim().length >= 2 -> item(key = "no-results", span = FullWidth) {
                LibraryEmptyState(
                    icon = Icons.Default.TravelExplore,
                    title = stringResource(R.string.search_none_title, state.query.trim()),
                    body = if (state.filter != SearchFilter.ALL) {
                        stringResource(R.string.search_none_filter_body)
                    } else {
                        stringResource(R.string.search_none_body)
                    }
                )
            }

            else -> {
                val showTopResult = state.genre == null && results.firstOrNull()?.backdropPath != null
                if (showTopResult) {
                    item(key = "top-result", span = FullWidth) { TopResultCard(results.first(), onClick = { open(results.first()) }) }
                }
                val grid = if (showTopResult) results.drop(1) else results
                itemsIndexed(grid, key = { _, item -> "result:${item.mediaType}:${item.id}" }) { _, item ->
                    ResultCard(item, onClick = { open(item) }, modifier = Modifier.animateItem())
                }
                if (state.isLoadingMore) {
                    item(key = "loading-more", span = FullWidth) {
                        Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) { LoadingIndicator() }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3ExpressiveApi::class)
private fun LazyGridScope.browseContent(
    state: SearchUiState,
    genreArt: Map<BrowseGenre, AnimeDto>,
    onRecent: (String) -> Unit,
    onRemoveRecent: (String) -> Unit,
    onClearRecent: () -> Unit,
    onOpen: (AnimeDto) -> Unit,
    onGenre: (BrowseGenre) -> Unit
) {
    if (state.recent.isNotEmpty()) {
        item(key = "recent", span = FullWidth) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SectionLabel(stringResource(R.string.search_recent), Modifier.weight(1f))
                    TextButton(onClick = onClearRecent) { Text(stringResource(R.string.action_clear)) }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    state.recent.forEach { query ->
                        InputChip(
                            selected = false,
                            onClick = { onRecent(query) },
                            label = { Text(query) },
                            leadingIcon = { Icon(Icons.Default.History, contentDescription = null, modifier = Modifier.size(18.dp)) },
                            trailingIcon = {
                                Icon(
                                    Icons.Default.Close,
                                    contentDescription = stringResource(R.string.cd_remove_query, query),
                                    modifier = Modifier
                                        .clickable { onRemoveRecent(query) }
                                        .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                                        .padding(15.dp)
                                )
                            },
                            shape = ExpressiveShapes.small
                        )
                    }
                }
            }
        }
    }

    item(key = "genres", span = FullWidth) {
        Column {
            SectionLabel(stringResource(R.string.search_mood))
            GenreWall(genreArt, icon = { it.icon() }, onGenre = onGenre)
        }
    }

    if (state.trending.isNotEmpty()) {
        item(key = "trending", span = FullWidth) {
            Column {
                SectionLabel(stringResource(R.string.search_everyone_watching))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(state.trending, key = { "${it.isMovie}:${it.id}" }) { item ->
                        PosterCard(
                            mediaType = if (item.isMovie) "movie" else "tv",
                            id = item.id,
                            title = item.name,
                            posterPath = item.posterPath,
                            backdropPath = item.backdropPath,
                            row = "search-trending",
                            onOpen = { onOpen(item) },
                            modifier = Modifier.width(132.dp)
                        )
                    }
                }
            }
        }
    }
}

private fun LazyGridScope.skeletonCards() = items(12, key = { "skeleton:$it" }) {
    Column {
        SkeletonBox(modifier = Modifier.fillMaxWidth().aspectRatio(0.68f), shape = RoundedCornerShape(22.dp))
        SkeletonBox(modifier = Modifier.padding(top = 10.dp, start = 6.dp).fillMaxWidth(0.8f).height(12.dp), shape = CircleShape)
    }
}

@Composable
private fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.headlineSmall,
        fontWeight = FontWeight.ExtraBold,
        modifier = modifier
            .padding(start = 4.dp, top = 16.dp, bottom = 12.dp)
            .semantics { heading() }
    )
}

/** "Filters" chip plus one removable chip per active filter. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ActiveFiltersRow(
    filters: ResultFilters,
    onOpen: () -> Unit,
    onChange: (ResultFilters) -> Unit
) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        item(key = "open") {
            FilterChip(
                selected = filters.activeCount > 0,
                onClick = onOpen,
                label = {
                    Text(
                        if (filters.activeCount > 0) stringResource(R.string.search_filters_count, filters.activeCount)
                        else stringResource(R.string.search_filters)
                    )
                },
                leadingIcon = { Icon(Icons.Default.Tune, contentDescription = null, modifier = Modifier.size(18.dp)) },
                shape = ExpressiveShapes.small
            )
        }
        if (filters.year != YearRange.ANY) {
            item(key = "year") {
                RemovableChip(
                    filters.year.labelRes?.let { stringResource(it) } ?: filters.year.label,
                    stringResource(R.string.filter_type_year)
                ) { onChange(filters.copy(year = YearRange.ANY)) }
            }
        }
        if (filters.minRating != MinRating.ANY) {
            item(key = "rating") {
                RemovableChip(
                    stringResource(R.string.search_rated_filter, filters.minRating.label),
                    stringResource(R.string.filter_type_rating)
                ) { onChange(filters.copy(minRating = MinRating.ANY)) }
            }
        }
        filters.language?.let { code ->
            item(key = "language") {
                RemovableChip(languageName(code), stringResource(R.string.filter_type_language)) { onChange(filters.copy(language = null)) }
            }
        }
    }
}

@Composable
private fun RemovableChip(label: String, what: String, onRemove: () -> Unit) {
    InputChip(
        selected = true,
        onClick = onRemove,
        label = { Text(label) },
        trailingIcon = { Icon(Icons.Default.Close, contentDescription = stringResource(R.string.cd_remove_filter, what), modifier = Modifier.size(18.dp)) },
        shape = ExpressiveShapes.small
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun FiltersSheet(
    filters: ResultFilters,
    matchCount: Int,
    onChange: (ResultFilters) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            Text(
                text = stringResource(R.string.search_filters),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.semantics { heading() }
            )
            FilterSection(stringResource(R.string.search_release_year)) {
                YearRange.entries.forEach { range ->
                    SheetChip(range.labelRes?.let { stringResource(it) } ?: range.label, selected = filters.year == range) { onChange(filters.copy(year = range)) }
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stringResource(R.string.search_min_rating),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.semantics { heading() }
                )
                ConnectedChoiceGroup(
                    options = MinRating.entries,
                    selected = filters.minRating,
                    label = { if (it.labelRes != null) stringResource(it.labelRes) else "${it.label} ★" },
                    onSelect = { onChange(filters.copy(minRating = it)) }
                )
            }
            FilterSection(stringResource(R.string.search_original_language)) {
                SheetChip(stringResource(R.string.st_any), selected = filters.language == null) { onChange(filters.copy(language = null)) }
                FILTER_LANGUAGES.forEach { (code, _) ->
                    SheetChip(languageName(code), selected = filters.language == code) { onChange(filters.copy(language = code)) }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                TextButton(onClick = onReset, enabled = filters.activeCount > 0) { Text(stringResource(R.string.action_reset)) }
                Spacer(Modifier.weight(1f))
                Button(onClick = onDismiss, shapes = ButtonDefaults.shapes()) {
                    Text(if (matchCount == 1) stringResource(R.string.action_show_one_result) else stringResource(R.string.search_show_results, matchCount))
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FilterSection(title: String, chips: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.semantics { heading() }
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            chips()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SheetChip(label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label) },
        leadingIcon = if (selected) {
            { Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(18.dp)) }
        } else {
            null
        },
        shape = ExpressiveShapes.small
    )
}

private fun languageName(code: String): String {
    val display = Locale.forLanguageTag(code).getDisplayLanguage(Locale.getDefault())
    if (display.isNotBlank() && !display.equals(code, ignoreCase = true)) return display
    return FILTER_LANGUAGES.firstOrNull { it.first == code }?.second ?: code.uppercase()
}

@Composable
private fun SortMenu(selected: SortOption, onSelect: (SortOption) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        AssistChip(
            onClick = { open = true },
            label = { Text(stringResource(selected.labelRes)) },
            leadingIcon = { Icon(Icons.AutoMirrored.Filled.Sort, contentDescription = null, modifier = Modifier.size(18.dp)) },
            shape = ExpressiveShapes.small,
            modifier = Modifier.padding(start = 8.dp)
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            SortOption.entries.forEach { option ->
                DropdownMenuItem(
                    text = { Text(stringResource(option.labelRes)) },
                    trailingIcon = if (option == selected) {
                        { Icon(Icons.Default.Check, contentDescription = stringResource(R.string.cd_selected)) }
                    } else {
                        null
                    },
                    onClick = {
                        open = false
                        onSelect(option)
                    }
                )
            }
        }
    }
}

@Composable
private fun TopResultCard(item: AnimeDto, onClick: () -> Unit) {
    val compact = isCompactWidth
    val interaction = remember { MutableInteractionSource() }
    Surface(
        onClick = {
            TitlePreviews.remember(if (item.isMovie) "movie" else "tv", item.id, TitlePreview(item.name, item.posterPath, item.backdropPath))
            onClick()
        },
        interactionSource = interaction,
        shape = RoundedCornerShape(36.dp),
        modifier = Modifier
            .fillMaxWidth()
            .squish(interaction, 0.98f)
            // At 16:9 a tablet-wide card would fill the screen and push the results below it.
            .then(if (compact) Modifier.aspectRatio(16f / 9f) else Modifier.height(280.dp))
    ) {
        Box {
            AsyncImage(
                model = "https://image.tmdb.org/t/p/${if (compact) "w780" else "w1280"}${item.backdropPath}",
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        if (compact) {
                            Brush.verticalGradient(0.35f to Color.Transparent, 1f to MaterialTheme.colorScheme.scrim.copy(alpha = 0.85f))
                        } else {
                            // The text sits on the left of a wide banner, so the scrim runs sideways.
                            Brush.horizontalGradient(0f to MaterialTheme.colorScheme.scrim.copy(alpha = 0.85f), 0.6f to Color.Transparent)
                        }
                    )
            )
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(if (compact) 18.dp else 28.dp)
                    .widthIn(max = 520.dp)
            ) {
                Surface(shape = ExpressiveShapes.small, color = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary) {
                    Text(
                        stringResource(R.string.search_top_result),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Black,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
                Text(
                    text = item.name,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Black,
                    color = MaterialTheme.colorScheme.onScrim,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 8.dp)
                )
                Text(metaLine(item), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onScrim.copy(alpha = 0.85f))
                if (!compact && !item.overview.isNullOrBlank()) {
                    Text(
                        text = item.overview,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onScrim.copy(alpha = 0.8f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun ResultCard(item: AnimeDto, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier) {
        PosterCard(
            mediaType = if (item.isMovie) "movie" else "tv",
            id = item.id,
            title = item.name,
            posterPath = item.posterPath,
            backdropPath = item.backdropPath,
            row = "results",
            onOpen = onClick,
            modifier = Modifier.fillMaxWidth()
        )
        Text(
            text = listOfNotNull(
                stringResource(if (item.isMovie) R.string.details_movie else R.string.kind_series),
                item.date.take(4).takeIf { it.length == 4 }
            ).joinToString("  ·  "),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}

@Composable
private fun metaLine(item: AnimeDto): String = listOfNotNull(
    if (item.isMovie) stringResource(R.string.details_movie) else stringResource(R.string.kind_series),
    item.date.take(4).takeIf { it.length == 4 },
    item.voteAverage?.takeIf { it > 0 }?.let { String.format(Locale.US, "★ %.1f", it) }
).joinToString("  ·  ")

private fun BrowseGenre.icon(): ImageVector = when (this) {
    BrowseGenre.ANIME -> Icons.Default.FilterVintage
    BrowseGenre.ACTION -> Icons.Default.LocalFireDepartment
    BrowseGenre.COMEDY -> Icons.Default.SentimentVerySatisfied
    BrowseGenre.DRAMA -> Icons.Default.TheaterComedy
    BrowseGenre.SCI_FI -> Icons.Default.RocketLaunch
    BrowseGenre.ROMANCE -> Icons.Default.Favorite
    BrowseGenre.HORROR -> Icons.Default.Nightlight
    BrowseGenre.MYSTERY -> Icons.Default.Search
    BrowseGenre.CRIME -> Icons.Default.Gavel
    BrowseGenre.THRILLER -> Icons.Default.Bolt
    BrowseGenre.ANIMATION -> Icons.Default.Animation
    BrowseGenre.FAMILY -> Icons.Default.FamilyRestroom
    BrowseGenre.DOCUMENTARY -> Icons.Default.Videocam
}
