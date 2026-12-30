@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.ivor.openstream.presentation.marketplace

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridItemScope
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.ToggleButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.hilt.navigation.compose.hiltViewModel
import com.ivor.openstream.R
import com.ivor.openstream.domain.model.ExtensionRepo
import com.ivor.openstream.domain.model.MarketplaceExtension
import com.ivor.openstream.domain.model.MarketplaceSort
import com.ivor.openstream.presentation.components.ConnectedChoiceGroup
import com.ivor.openstream.presentation.components.ExpressiveBackButton
import com.ivor.openstream.presentation.components.ExpressiveMotion
import com.ivor.openstream.presentation.components.LibraryEmptyState
import com.ivor.openstream.presentation.components.LocalRowDrag
import com.ivor.openstream.presentation.components.RowDrag
import com.ivor.openstream.presentation.components.SkeletonBox
import kotlinx.coroutines.launch

/** The parts of the Sources screen, and where a link into it can land. */
enum class SourcesPage(@StringRes val labelRes: Int) {
    MINE(R.string.store_page_mine),
    FIND(R.string.store_page_find),
    COLLECTIONS(R.string.sources_tab_collections)
}

private val PAGE_MAX_WIDTH = 760.dp
private val TWO_COLUMN_WIDTH = 640.dp

/**
 * Where the app finds things to play: the sources in use and the order they are asked in, more to
 * add, and the collections they come from.
 *
 * @param startPage where to open; null picks yours, or the store while there are none.
 */
@Composable
fun MarketplaceScreen(
    onBackClick: () -> Unit,
    startPage: SourcesPage? = null,
    viewModel: MarketplaceViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsState()
    val loaded = state.catalog.extensions.isNotEmpty()
    var picked by rememberSaveable { mutableStateOf(startPage) }
    val page = picked ?: if (loaded && state.installed.isEmpty()) SourcesPage.FIND else SourcesPage.MINE
    var openKey by rememberSaveable { mutableStateOf<String?>(null) }
    var removing by remember { mutableStateOf<ExtensionRepo?>(null) }
    val snackbar = remember { SnackbarHostState() }

    val scope = rememberCoroutineScope()
    LaunchedEffect(state.message) {
        val message = state.message ?: return@LaunchedEffect
        // Shown from outside this effect, which starts over as soon as the message is taken.
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            snackbar.showSnackbar(message)
        }
        viewModel.consumeMessage()
    }
    BackHandler(enabled = page == SourcesPage.FIND && state.query.isNotEmpty()) { viewModel.setQuery("") }

    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
        BoxWithConstraints(Modifier.imePadding()) {
            val gutter = ((maxWidth - PAGE_MAX_WIDTH) / 2).coerceAtLeast(16.dp)
            val columns = if (page == SourcesPage.FIND && maxWidth >= TWO_COLUMN_WIDTH) 2 else 1
            val grid = rememberLazyGridState()
            val drag = remember { RowDrag { grid.requestScrollToItem(grid.firstVisibleItemIndex, grid.firstVisibleItemScrollOffset) } }
            CompositionLocalProvider(LocalRowDrag provides drag) {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(columns),
                    state = grid,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(start = gutter, end = gutter, bottom = 96.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    wide("header") {
                        SourcesHeader(page, state.catalog.isSyncing, onBackClick, onRefresh = viewModel::refresh, onPick = { picked = it })
                    }
                    when (page) {
                        SourcesPage.MINE -> mine(state, viewModel, drag, onOpen = { openKey = it.key }, onFind = { picked = SourcesPage.FIND })
                        SourcesPage.FIND -> find(state, viewModel, onOpen = { openKey = it.key }, onCollections = { picked = SourcesPage.COLLECTIONS })
                        SourcesPage.COLLECTIONS -> collections(state, viewModel, onRemove = { removing = it })
                    }
                }
            }
            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 8.dp))
        }
    }

    state.catalog.extensions.firstOrNull { it.key == openKey }?.let { source ->
        SourceSheet(
            extension = source,
            collection = state.catalog.repos.firstOrNull { it.id == source.manifest.repoId }?.name ?: stringResource(R.string.st_unknown_repo),
            onDismiss = { openKey = null },
            onAdd = { viewModel.install(source); openKey = null },
            onRemove = { viewModel.uninstall(source); openKey = null },
            onUpdate = { viewModel.update(source) },
            onEnabledChange = { viewModel.setEnabled(source, it) }
        )
    }
    removing?.let { repo ->
        val yours = state.installed.count { it.manifest.repoId == repo.id }
        AlertDialog(
            onDismissRequest = { removing = null },
            title = { Text(stringResource(R.string.store_remove_title, repo.name)) },
            text = { Text(if (yours == 0) stringResource(R.string.store_remove_none) else pluralStringResource(R.plurals.store_remove_body, yours, yours)) },
            confirmButton = {
                Button(onClick = { viewModel.removeRepo(repo.id); removing = null }, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.action_remove)) }
            },
            dismissButton = { TextButton(onClick = { removing = null }, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.action_cancel)) } }
        )
    }
}

// region Layout

/** An item across the whole page, with room under it. */
private fun LazyGridScope.wide(key: String, content: @Composable LazyGridItemScope.() -> Unit) =
    item(key = key, span = { GridItemSpan(maxLineSpan) }) { Box(Modifier.padding(bottom = 12.dp)) { this@item.content() } }

@Composable
private fun SourcesHeader(page: SourcesPage, busy: Boolean, onBack: () -> Unit, onRefresh: () -> Unit, onPick: (SourcesPage) -> Unit) {
    val labels = SourcesPage.entries.associateWith { stringResource(it.labelRes) }
    Column(Modifier.statusBarsPadding().padding(top = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ExpressiveBackButton(onClick = onBack)
            Box(Modifier.weight(1f))
            FilledTonalIconButton(onClick = onRefresh, enabled = !busy, shapes = IconButtonDefaults.shapes(), modifier = Modifier.size(48.dp)) {
                if (busy) LoadingIndicator(Modifier.size(28.dp), color = LocalContentColor.current)
                else Icon(Icons.Default.Refresh, contentDescription = stringResource(R.string.sources_refresh))
            }
        }
        Text(
            stringResource(R.string.sources_title),
            style = MaterialTheme.typography.displayMedium,
            fontWeight = FontWeight.Black,
            modifier = Modifier.padding(top = 20.dp).semantics { heading() }
        )
        Text(
            stringResource(R.string.store_subtitle),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp, bottom = 16.dp)
        )
        ConnectedChoiceGroup(options = SourcesPage.entries, selected = page, label = { labels.getValue(it) }, onSelect = onPick)
    }
}

@Composable
private fun Heading(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Black, modifier = modifier.padding(start = 4.dp, top = 8.dp).semantics { heading() })
}

// endregion

// region Yours

private fun LazyGridScope.mine(
    state: MarketplaceUiState,
    viewModel: MarketplaceViewModel,
    drag: RowDrag,
    onOpen: (MarketplaceExtension) -> Unit,
    onFind: () -> Unit
) {
    val sources = state.installed
    if (sources.isEmpty()) {
        if (state.catalog.extensions.isNotEmpty()) wide("none") {
            LibraryEmptyState(Icons.Default.Storefront, stringResource(R.string.sources_none), stringResource(R.string.st_source_install_note)) {
                Button(onClick = onFind, shapes = ButtonDefaults.shapes(), modifier = Modifier.heightIn(min = 56.dp)) { Text(stringResource(R.string.action_browse_marketplace), fontWeight = FontWeight.Bold) }
            }
        } else skeleton()
        return
    }
    wide("lineup") {
        val mode by viewModel.searchMode.collectAsState()
        // Subtitle add-ons are never asked for something to play.
        val players = sources.filter { it.manifest.engine.servesStreams }
        LineupCard(ready = players.filter { it.isActive && !it.isGone }, choice = players.size > 1, mode = mode, onModeChange = viewModel::setSearchMode)
    }
    if (state.updatable.isNotEmpty()) wide("updates") {
        val waiting = state.updatable
        FixCard(
            title = pluralStringResource(R.plurals.store_updates, waiting.size, waiting.size),
            body = waiting.joinToString { it.manifest.name },
            action = stringResource(R.string.action_update_all),
            attention = true,
            onAction = viewModel::updateAll
        )
    }
    val gone = sources.filter { it.isGone }
    if (gone.isNotEmpty()) wide("gone") {
        FixCard(
            title = pluralStringResource(R.plurals.store_stopped, gone.size, gone.size),
            body = stringResource(R.string.store_stopped_body, gone.joinToString { it.manifest.name }),
            action = stringResource(if (gone.size == 1) R.string.store_clear_one else R.string.store_clear_all),
            attention = false,
            onAction = { viewModel.removeAll(gone) }
        )
    }
    wide("order") {
        Column {
            Heading(stringResource(R.string.sheet_your_lineup))
            if (sources.size > 1) Text(
                stringResource(R.string.store_drag),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 4.dp)
            )
        }
    }
    itemsIndexed(sources, key = { _, source -> source.key }, span = { _, _ -> GridItemSpan(maxLineSpan) }) { index, source ->
        val carried = drag.key == source.key
        val fade = ExpressiveMotion.finiteEffectsSpec()
        val glide = ExpressiveMotion.finiteSpatialSpec()
        val still = ExpressiveMotion.reducedMotion()
        Box(
            Modifier
                .zIndex(if (carried) 1f else 0f)
                .then(if (still) Modifier else Modifier.animateItem(fadeInSpec = fade, placementSpec = if (carried) null else glide, fadeOutSpec = fade))
                .padding(top = if (index > 0) ListItemDefaults.SegmentedGap else 0.dp)
        ) {
            SourceRow(
                extension = source,
                index = index,
                count = sources.size,
                onOpen = { onOpen(source) },
                onEnabledChange = { viewModel.setEnabled(source, it) },
                onMove = { viewModel.moveSource(source, it) }
            )
        }
    }
}

private fun LazyGridScope.skeleton() = items(4, key = { "waiting-$it" }, span = { GridItemSpan(maxLineSpan) }) {
    SkeletonBox(Modifier.fillMaxWidth().padding(bottom = 10.dp).height(112.dp), RoundedCornerShape(28.dp))
}

// endregion

// region Find more

private fun LazyGridScope.find(
    state: MarketplaceUiState,
    viewModel: MarketplaceViewModel,
    onOpen: (MarketplaceExtension) -> Unit,
    onCollections: () -> Unit
) {
    if (state.catalog.extensions.isEmpty()) {
        if (state.catalog.isSyncing) skeleton() else wide("no-list") {
            LibraryEmptyState(Icons.Default.Storefront, stringResource(R.string.st_no_catalog), stringResource(R.string.store_no_list_body)) {
                Button(onClick = viewModel::refresh, shapes = ButtonDefaults.shapes(), modifier = Modifier.heightIn(min = 56.dp)) { Text(stringResource(R.string.action_try_again), fontWeight = FontWeight.Bold) }
            }
        }
        return
    }
    wide("tools") { FindTools(state, viewModel) }
    // What is already yours only comes up when it is looked for.
    val (gone, working) = state.results.filter { !it.isInstalled || state.query.isNotBlank() }.partition { it.isGone }
    if (working.isEmpty()) wide("nothing") {
        when {
            state.isFiltered -> LibraryEmptyState(Icons.Default.Search, stringResource(R.string.er_nothing_matches), stringResource(R.string.store_nothing_body)) {
                FilledTonalButton(onClick = { viewModel.setQuery(""); viewModel.clearTag() }, shapes = ButtonDefaults.shapes(), modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.store_show_all), fontWeight = FontWeight.Bold) }
            }
            else -> LibraryEmptyState(Icons.Default.DoneAll, stringResource(R.string.store_have_all), stringResource(R.string.store_have_all_body)) {
                Button(onClick = onCollections, shapes = ButtonDefaults.shapes(), modifier = Modifier.heightIn(min = 56.dp)) { Text(stringResource(R.string.sources_add), fontWeight = FontWeight.Bold) }
            }
        }
    }
    items(working, key = { it.key }) { Card(it, viewModel, onOpen) }
    if (gone.isNotEmpty()) {
        wide("gone-toggle") { GoneToggle(gone.size, state.showGone, onToggle = viewModel::toggleGone) }
        if (state.showGone) items(gone, key = { it.key }) { Card(it, viewModel, onOpen) }
    }
}

@Composable
private fun LazyGridItemScope.Card(source: MarketplaceExtension, viewModel: MarketplaceViewModel, onOpen: (MarketplaceExtension) -> Unit) {
    val moving = if (ExpressiveMotion.reducedMotion()) Modifier else Modifier.animateItem(
        fadeInSpec = ExpressiveMotion.finiteEffectsSpec(),
        placementSpec = ExpressiveMotion.finiteSpatialSpec(),
        fadeOutSpec = ExpressiveMotion.finiteEffectsSpec()
    )
    SourceCard(source, onOpen = { onOpen(source) }, onAdd = { viewModel.install(source) }, modifier = moving.padding(bottom = 10.dp))
}

@Composable
private fun FindTools(state: MarketplaceUiState, viewModel: MarketplaceViewModel) {
    var sorting by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    // Only kinds there is something of, in the words people use for them.
    val tags = remember(state.catalog.extensions) {
        SourceKind.entries.mapNotNull { kind ->
            val sources = state.catalog.extensions.filter { !it.isGone && kind.of(it.manifest) }
            kind.tags.firstOrNull { tag -> sources.any { tag in it.manifest.tags } }?.let { it to kind }
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextField(
                value = state.query,
                onValueChange = viewModel::setQuery,
                placeholder = { Text(stringResource(R.string.st_search_sources_tags), maxLines = 1) },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                trailingIcon = if (state.query.isEmpty()) null else {
                    {
                        IconButton(onClick = { viewModel.setQuery("") }, shapes = IconButtonDefaults.shapes()) {
                            Icon(Icons.Default.Close, contentDescription = stringResource(R.string.cd_clear_search))
                        }
                    }
                },
                singleLine = true,
                shape = CircleShape,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
                colors = fieldColors(),
                modifier = Modifier.weight(1f)
            )
            Box {
                FilledTonalIconButton(onClick = { sorting = true }, shapes = IconButtonDefaults.shapes(), modifier = Modifier.size(56.dp)) {
                    Icon(Icons.AutoMirrored.Filled.Sort, contentDescription = stringResource(R.string.cd_sort_by, stringResource(state.sort.labelRes)))
                }
                DropdownMenu(expanded = sorting, onDismissRequest = { sorting = false }, shape = RoundedCornerShape(24.dp)) {
                    MarketplaceSort.entries.forEach { sort ->
                        DropdownMenuItem(
                            text = { Text(stringResource(sort.labelRes), fontWeight = if (sort == state.sort) FontWeight.Black else null) },
                            onClick = {
                                viewModel.setSort(sort)
                                sorting = false
                            },
                            trailingIcon = if (sort == state.sort) {
                                { Icon(Icons.Default.Check, contentDescription = null) }
                            } else null
                        )
                    }
                }
            }
        }
        if (tags.size > 1) LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(tags, key = { it.first }) { (tag, kind) ->
                ToggleButton(
                    checked = state.tag == tag,
                    onCheckedChange = { viewModel.toggleTag(tag) },
                    contentPadding = PaddingValues(horizontal = 18.dp),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) { Text(stringResource(kind.labelRes), maxLines = 1) }
            }
        }
    }
}

@Composable
private fun GoneToggle(count: Int, open: Boolean, onToggle: () -> Unit) {
    val turn by animateFloatAsState(if (open) 180f else 0f, ExpressiveMotion.spatialSpec(), label = "Fold")
    val state = stringResource(if (open) R.string.cd_expanded else R.string.cd_collapsed)
    Surface(onClick = onToggle, shape = CircleShape, color = Color.Transparent, modifier = Modifier.fillMaxWidth().semantics { stateDescription = state }) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.heightIn(min = 56.dp).padding(horizontal = 12.dp)) {
            Text(
                pluralStringResource(R.plurals.store_gone_list, count, count),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
            Icon(Icons.Default.KeyboardArrowDown, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.rotate(turn))
        }
    }
}

@Composable
private fun fieldColors() = TextFieldDefaults.colors(
    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
    disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
    focusedIndicatorColor = Color.Transparent,
    unfocusedIndicatorColor = Color.Transparent,
    disabledIndicatorColor = Color.Transparent
)

// endregion

// region Collections

private fun LazyGridScope.collections(state: MarketplaceUiState, viewModel: MarketplaceViewModel, onRemove: (ExtensionRepo) -> Unit) {
    wide("add") { AddCollection(viewModel) }
    val repos = state.catalog.repos
    if (repos.isNotEmpty()) wide("collections-heading") { Heading(stringResource(R.string.store_your_collections)) }
    itemsIndexed(repos, key = { _, repo -> repo.id }) { index, repo ->
        Box(Modifier.padding(top = if (index > 0) ListItemDefaults.SegmentedGap else 0.dp)) {
            CollectionCard(repo, working = state.catalog.extensions.count { it.manifest.repoId == repo.id && !it.isGone }, index = index, count = repos.size, onRemove = { onRemove(repo) })
        }
    }
    wide("safe") {
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.padding(horizontal = 8.dp, vertical = 20.dp)) {
            Icon(Icons.Default.Shield, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Column {
                Text(stringResource(R.string.st_repo_data_note), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Black)
                Text(stringResource(R.string.st_repo_data_body), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun AddCollection(viewModel: MarketplaceViewModel) {
    var link by rememberSaveable { mutableStateOf("") }
    val adding by viewModel.adding.collectAsState()
    val clipboard = LocalClipboard.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    // The link stays put when it fails, to be put right rather than typed again.
    val add = {
        if (link.isNotBlank() && !adding) {
            focus.clearFocus()
            viewModel.addRepo(link) { link = "" }
        }
    }
    Surface(
        shape = RoundedCornerShape(36.dp),
        color = MaterialTheme.colorScheme.tertiaryContainer,
        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.padding(20.dp)) {
            Column {
                Text(stringResource(R.string.store_add_title), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Black)
                Text(stringResource(R.string.store_add_body), style = MaterialTheme.typography.bodyLarge)
            }
            TextField(
                value = link,
                onValueChange = { link = it },
                enabled = !adding,
                placeholder = { Text(stringResource(R.string.store_paste_hint), maxLines = 1) },
                trailingIcon = {
                    IconButton(
                        onClick = {
                            if (link.isNotEmpty()) link = "" else scope.launch {
                                link = clipboard.getClipEntry()?.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString()?.trim().orEmpty()
                            }
                        },
                        shapes = IconButtonDefaults.shapes()
                    ) {
                        if (link.isNotEmpty()) Icon(Icons.Default.Close, contentDescription = stringResource(R.string.action_clear))
                        else Icon(Icons.Default.ContentPaste, contentDescription = stringResource(R.string.store_paste))
                    }
                },
                singleLine = true,
                shape = CircleShape,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, autoCorrectEnabled = false, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { add() }),
                colors = fieldColors(),
                modifier = Modifier.fillMaxWidth()
            )
            Button(
                onClick = add,
                enabled = link.isNotBlank() && !adding,
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.tertiary, contentColor = MaterialTheme.colorScheme.onTertiary),
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)
            ) {
                if (adding) LoadingIndicator(Modifier.padding(end = 8.dp).size(28.dp), color = LocalContentColor.current)
                Text(stringResource(if (adding) R.string.store_adding else R.string.store_add), fontWeight = FontWeight.Bold)
            }
        }
    }
}

// endregion
