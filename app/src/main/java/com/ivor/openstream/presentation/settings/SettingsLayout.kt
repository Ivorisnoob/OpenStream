package com.ivor.openstream.presentation.settings

import com.ivor.openstream.domain.model.Profile
import androidx.compose.ui.zIndex
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material3.Surface
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.ivor.openstream.BuildConfig
import com.ivor.openstream.R
import com.ivor.openstream.presentation.components.LocalRowDrag
import com.ivor.openstream.presentation.components.RowDrag
import com.ivor.openstream.presentation.components.ExpressiveBackButton
import com.ivor.openstream.presentation.components.ExpressiveMotion
import com.ivor.openstream.presentation.components.LibraryEmptyState
import com.ivor.openstream.ui.theme.groupedPageColor

// region Model

/**
 * One setting: what search knows it by ([title], [summary], [value] and [terms], such as the
 * labels of its choices) and how it draws itself as a row.
 */
internal class SettingEntry(
    val key: String,
    val icon: ImageVector,
    val title: String,
    val summary: String?,
    /** The current state in words ("On", "Dark", "1080p"), shown beside a search result. */
    val value: String? = null,
    val terms: List<String> = emptyList(),
    val row: @Composable (index: Int, count: Int, modifier: Modifier, highlight: Float) -> Unit
)

internal class SettingsGroupSpec(
    val key: String,
    val title: String? = null,
    val footer: String? = null,
    val entries: List<SettingEntry>
)

/**
 * A category of the parent page, such as Personalization, opened on its own page. [cluster] puts
 * related categories together in one block on the parent page.
 */
internal class SettingsCategory(
    val key: String,
    val title: String,
    val icon: ImageVector,
    val cluster: Int,
    val groups: List<SettingsGroupSpec>,
    /** How it stands right now, in a few words. */
    val status: String,
    val busy: Boolean = false
) {
    val entries: List<SettingEntry> get() = groups.flatMap { it.entries }
}

/** A category page as list items, so it can scroll straight to any one setting. */
private sealed interface CategoryItem {
    val key: String

    class GroupLabel(val title: String, groupKey: String) : CategoryItem {
        override val key = "group:$groupKey"
    }

    class Row(val entry: SettingEntry, val index: Int, val count: Int) : CategoryItem {
        override val key = "row:${entry.key}"
    }

    class Footer(val text: String, groupKey: String) : CategoryItem {
        override val key = "footer:$groupKey"
    }
}

private fun SettingsCategory.items(): List<CategoryItem> = buildList {
    groups.filter { it.entries.isNotEmpty() }.forEach { group ->
        group.title?.let { add(CategoryItem.GroupLabel(it, group.key)) }
        group.entries.forEachIndexed { index, entry -> add(CategoryItem.Row(entry, index, group.entries.size)) }
        group.footer?.let { add(CategoryItem.Footer(it, group.key)) }
    }
}

// endregion

/**
 * Settings as a parent page of categories and a page for each. In a narrow window a category
 * replaces the list and Back returns to it; once there is room for both (most phones in
 * landscape, tablets) the list stays at the start and the chosen category fills the rest.
 *
 * The decision uses the space Settings actually gets, not the window class: beside the app's
 * navigation rail a landscape phone has far less width than its class suggests. A short window
 * (a phone on its side) swaps the large collapsing bars for small ones so the settings keep most
 * of the height.
 *
 * Search sits on the parent page and covers every setting. Picking a result opens its category,
 * scrolls to the setting, pulses it and moves the focus to it.
 */
@Composable
internal fun SettingsLayout(
    categories: List<SettingsCategory>,
    /** Whose settings these are; null while that is loading. */
    profile: Profile?,
    onOpenProfiles: () -> Unit,
    snackbarHostState: SnackbarHostState,
    onBackClick: () -> Unit
) {
    var selectedKey by rememberSaveable { mutableStateOf<String?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    // A setting picked from the search, waiting to be scrolled to once its category is showing.
    var pendingJump by rememberSaveable { mutableStateOf<String?>(null) }
    val listState = rememberLazyListState()
    val focusManager = LocalFocusManager.current

    BoxWithConstraints(Modifier.fillMaxSize()) {
    val twoPane = maxWidth >= TwoPaneMinWidth
    val short = maxHeight < ShortWindowHeight
    // Wide enough for a category's name and preview, never so wide the page gets squeezed.
    val listPaneWidth = (maxWidth * 0.36f).coerceIn(ListPaneMinWidth, ListPaneMaxWidth)

    // A category that disappears (none should, but options come and go) falls back to the list.
    val selected = categories.firstOrNull { it.key == selectedKey }
    // Side by side there is always a category on the right: the first until one is picked.
    val shown = selected ?: categories.firstOrNull()?.takeIf { twoPane }

    // Back clears a search first, then (on a phone) leaves a category for the list.
    BackHandler(enabled = query.isNotEmpty()) { query = "" }
    BackHandler(enabled = query.isEmpty() && !twoPane && selected != null) { selectedKey = null }

    val openCategory: (String) -> Unit = { key -> selectedKey = key }
    val pickResult: (String) -> Unit = { entryKey ->
        focusManager.clearFocus()
        categories.firstOrNull { category -> category.entries.any { it.key == entryKey } }?.let {
            selectedKey = it.key
            pendingJump = entryKey
        }
        query = ""
    }

    if (twoPane) {
        Row(Modifier.fillMaxSize()) {
            CategoryListPane(
                categories = categories,
                profile = profile,
                onOpenProfiles = onOpenProfiles,
                tiles = false,
                selectedKey = shown?.key,
                query = query,
                onQueryChange = { query = it },
                listState = listState,
                snackbarHostState = null,
                onBackClick = onBackClick,
                onOpen = openCategory,
                onPickResult = pickResult,
                short = short,
                // The page beside it has no subtitle; matching it keeps both bars the same height.
                showVersion = false,
                edges = WindowInsetsSides.Start,
                modifier = Modifier
                    .width(listPaneWidth)
                    .fillMaxHeight()
            )
            VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Box(Modifier.weight(1f).fillMaxHeight()) {
                shown?.let { category ->
                    // A page of its own per category, so each keeps its scroll position.
                    androidx.compose.runtime.key(category.key) {
                        CategoryPane(
                            category = category,
                            showBack = false,
                            snackbarHostState = snackbarHostState,
                            pendingJump = pendingJump,
                            onJumpHandled = { pendingJump = null },
                            onBackClick = {},
                            short = short,
                            edges = WindowInsetsSides.End
                        )
                    }
                }
            }
        }
    } else {
        val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
        val slide = ExpressiveMotion.finiteSpatialSpec()
        val fade = ExpressiveMotion.finiteEffectsSpec()
        AnimatedContent(
            targetState = selected?.key,
            transitionSpec = {
                // Into a category the new page comes in from the end side; back, it leaves that way.
                val forward = targetState != null
                val sign = if (forward != rtl) 1 else -1
                (slideInHorizontally(slide) { sign * it / 3 } + fadeIn(fade)) togetherWith
                    (slideOutHorizontally(slide) { -sign * it / 3 } + fadeOut(fade))
            },
            label = "settings-pages"
        ) { key ->
            val category = categories.firstOrNull { it.key == key }
            if (category == null) {
                CategoryListPane(
                    categories = categories,
                    profile = profile,
                    onOpenProfiles = onOpenProfiles,
                    tiles = true,
                    selectedKey = null,
                    query = query,
                    onQueryChange = { query = it },
                    listState = listState,
                    snackbarHostState = snackbarHostState,
                    onBackClick = onBackClick,
                    onOpen = openCategory,
                    onPickResult = pickResult,
                    short = short,
                    showVersion = !short,
                    edges = WindowInsetsSides.Horizontal,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                CategoryPane(
                    category = category,
                    showBack = true,
                    snackbarHostState = snackbarHostState,
                    pendingJump = pendingJump,
                    onJumpHandled = { pendingJump = null },
                    onBackClick = { selectedKey = null },
                    short = short,
                    edges = WindowInsetsSides.Horizontal
                )
            }
        }
    }
    }
}

/** Below this much width Settings shows one page at a time. */
private val TwoPaneMinWidth = 600.dp
/** Below this much height the bars stay small instead of large and collapsing. */
private val ShortWindowHeight = 480.dp
private val ListPaneMinWidth = 280.dp
private val ListPaneMaxWidth = 380.dp

/**
 * The bar on top of a pane. Large and collapsing when there is height to spare; a small pinned
 * bar on a short window, where a large one would take a third of the screen.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SettingsTopBar(
    title: String,
    subtitle: String?,
    short: Boolean,
    edges: WindowInsetsSides,
    scrollBehavior: TopAppBarScrollBehavior,
    navigationIcon: @Composable () -> Unit,
    actions: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit = {}
) {
    val colors = TopAppBarDefaults.topAppBarColors(
        containerColor = groupedPageColor(),
        scrolledContainerColor = groupedPageColor()
    )
    // Only the window edges this pane touches; the other pane, or the rail, covers the rest.
    val insets = WindowInsets.safeDrawing.only(WindowInsetsSides.Top + edges)
    if (short) {
        TopAppBar(
            title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            navigationIcon = navigationIcon,
            actions = actions,
            windowInsets = insets,
            colors = colors,
            scrollBehavior = scrollBehavior
        )
    } else {
        LargeFlexibleTopAppBar(
            title = { Text(title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
            subtitle = subtitle?.let { { Text(it) } },
            navigationIcon = navigationIcon,
            actions = actions,
            windowInsets = insets,
            colors = colors,
            scrollBehavior = scrollBehavior
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun settingsScrollBehavior(short: Boolean): TopAppBarScrollBehavior =
    if (short) TopAppBarDefaults.pinnedScrollBehavior() else TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

/** What a pane's content keeps clear of: the bottom, and the window edges the pane touches. */
@Composable
private fun paneInsets(edges: WindowInsetsSides): WindowInsets =
    WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + edges)

// region Parent page

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun CategoryListPane(
    categories: List<SettingsCategory>,
    profile: Profile?,
    onOpenProfiles: () -> Unit,
    /** Tiles where this is the whole page; rows where it is the list beside one. */
    tiles: Boolean,
    selectedKey: String?,
    query: String,
    onQueryChange: (String) -> Unit,
    listState: LazyListState,
    snackbarHostState: SnackbarHostState?,
    onBackClick: () -> Unit,
    onOpen: (String) -> Unit,
    onPickResult: (String) -> Unit,
    short: Boolean,
    showVersion: Boolean,
    edges: WindowInsetsSides,
    modifier: Modifier = Modifier
) {
    val scrollBehavior = settingsScrollBehavior(short)
    val focusManager = LocalFocusManager.current
    val title = stringResource(R.string.st_title)
    Scaffold(
        modifier = modifier
            .nestedScroll(scrollBehavior.nestedScrollConnection)
            .semantics { paneTitle = title },
        containerColor = groupedPageColor(),
        contentWindowInsets = paneInsets(edges),
        snackbarHost = { snackbarHostState?.let { SnackbarHost(it) } },
        topBar = {
            SettingsTopBar(
                title = title,
                subtitle = if (showVersion) stringResource(R.string.up_version_format, BuildConfig.VERSION_NAME) else null,
                short = short,
                edges = edges,
                scrollBehavior = scrollBehavior,
                navigationIcon = {
                    ExpressiveBackButton(onClick = onBackClick, modifier = Modifier.padding(start = 8.dp))
                }
            )
        }
    ) { innerPadding ->
        val layoutDirection = LocalLayoutDirection.current
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(
                    start = innerPadding.calculateStartPadding(layoutDirection),
                    end = innerPadding.calculateEndPadding(layoutDirection),
                    top = innerPadding.calculateTopPadding()
                ),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            SettingsSearchField(
                query = query,
                onQueryChange = onQueryChange,
                onSearch = { focusManager.clearFocus() },
                modifier = Modifier
                    .widthIn(max = 720.dp)
                    .padding(top = if (short) 4.dp else 0.dp)
            )
            val listPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 12.dp,
                bottom = innerPadding.calculateBottomPadding() + 32.dp
            )
            if (query.isNotBlank()) {
                SearchResults(
                    query = query,
                    categories = categories,
                    contentPadding = listPadding,
                    onPick = onPickResult
                )
            } else {
                CategoryList(
                    categories = categories,
                    profile = profile,
                    onOpenProfiles = onOpenProfiles,
                    tiles = tiles,
                    selectedKey = selectedKey,
                    state = listState,
                    contentPadding = listPadding,
                    onOpen = onOpen
                )
            }
        }
    }
}

/** Whose settings these are, then the categories in their clusters. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun CategoryList(
    categories: List<SettingsCategory>,
    profile: Profile?,
    onOpenProfiles: () -> Unit,
    tiles: Boolean,
    selectedKey: String?,
    state: LazyListState,
    contentPadding: PaddingValues,
    onOpen: (String) -> Unit
) {
    val clusters = categories.groupBy { it.cluster }.toSortedMap()
    LazyColumn(
        state = state,
        modifier = Modifier
            .fillMaxSize()
            .widthIn(max = 720.dp),
        contentPadding = contentPadding
    ) {
        if (profile != null) item(key = "profile") { ProfileCard(profile, onOpenProfiles) }
        clusters.forEach { (number, cluster) ->
            item(key = "cluster:$number") {
                SettingsGroupLabel(stringResource(ClusterTitles[number]), modifier = Modifier.padding(top = 20.dp))
            }
            if (tiles) {
                items(cluster.chunked(2), key = { row -> row.first().key }) { row ->
                    // As tall as each other, whatever their words need.
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(bottom = 8.dp).height(IntrinsicSize.Min)
                    ) {
                        row.forEach { category ->
                            CategoryTile(category, flat = row.size == 1, onClick = { onOpen(category.key) }, Modifier.weight(1f).fillMaxHeight())
                        }
                    }
                }
            } else {
                itemsIndexed(cluster, key = { _, category -> category.key }) { index, category ->
                    Box(Modifier.padding(top = if (index > 0) ListItemDefaults.SegmentedGap else 0.dp)) {
                        CategoryRow(
                            category = category,
                            index = index,
                            count = cluster.size,
                            selected = category.key == selectedKey,
                            onClick = { onOpen(category.key) }
                        )
                    }
                }
            }
        }
        item(key = "version") {
            Text(
                text = stringResource(R.string.up_version_build, BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 24.dp)
            )
        }
    }
}

/** What each [SettingsCategory.cluster] is called. */
private val ClusterTitles = listOf(
    R.string.set_group_app,
    R.string.sheet_group_stream_playback,
    R.string.set_group_videos,
    R.string.set_group_you,
    R.string.set_group_rest
)

/** A category in the list beside an open one, which is shown selected. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun CategoryRow(
    category: SettingsCategory,
    index: Int,
    count: Int,
    selected: Boolean,
    onClick: () -> Unit
) {
    SegmentedListItem(
        selected = selected,
        onClick = onClick,
        shapes = ListItemDefaults.segmentedShapes(index = index, count = count),
        colors = ListItemDefaults.segmentedColors(
            containerColor = MaterialTheme.colorScheme.surfaceBright,
            selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer
        ),
        leadingContent = { CategoryIcon(category, selected) },
        supportingContent = { Text(category.status, maxLines = 1, overflow = TextOverflow.Ellipsis) }
    ) {
        Text(category.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
    }
}

/** Each cluster has a colour, on the first page and inside its categories. */
@Composable
private fun SettingsCategory.tint(): RowTint = with(MaterialTheme.colorScheme) {
    when (cluster % 3) {
        0 -> RowTint(primaryContainer, onPrimaryContainer)
        1 -> RowTint(tertiaryContainer, onTertiaryContainer)
        else -> RowTint(secondaryContainer, onSecondaryContainer)
    }
}

/** Every category keeps a shape of its own, so it can be found again without reading. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun CategoryIcon(category: SettingsCategory, selected: Boolean = false) {
    val scheme = MaterialTheme.colorScheme
    val tint = if (selected) RowTint(scheme.primary, scheme.onPrimary) else category.tint()
    val shapes = listOf(MaterialShapes.Cookie9Sided, MaterialShapes.Clover4Leaf, MaterialShapes.Sunny, MaterialShapes.Cookie6Sided, MaterialShapes.Flower)
    val shape = shapes[category.key.sumOf { it.code } % shapes.size]
    Surface(shape = shape.toShape(), color = tint.container, contentColor = tint.content) {
        Icon(category.icon, contentDescription = null, modifier = Modifier.padding(13.dp).size(24.dp))
    }
}

@Composable
private fun SettingsSearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    onSearch: () -> Unit,
    modifier: Modifier = Modifier
) {
    TextField(
        value = query,
        onValueChange = onQueryChange,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        placeholder = { Text(stringResource(R.string.st_search_hint)) },
        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
        trailingIcon = if (query.isNotEmpty()) {
            {
                IconButton(onClick = { onQueryChange("") }) {
                    Icon(Icons.Default.Close, contentDescription = stringResource(R.string.cd_clear_search))
                }
            }
        } else {
            null
        },
        singleLine = true,
        shape = CircleShape,
        colors = TextFieldDefaults.colors(
            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent
        ),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { onSearch() })
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SearchResults(
    query: String,
    categories: List<SettingsCategory>,
    contentPadding: PaddingValues,
    onPick: (String) -> Unit
) {
    val byKey = remember(categories) {
        categories.flatMap { category -> category.entries.map { it to category } }.associateBy { it.first.key }
    }
    val results = remember(query, categories) {
        val candidates = byKey.values.map { (entry, category) ->
            SettingsSearch.Candidate(
                key = entry.key,
                title = entry.title,
                summary = entry.summary,
                section = category.title,
                terms = entry.terms + listOfNotNull(entry.value)
            )
        }
        SettingsSearch.search(candidates, query).mapNotNull { byKey[it.key] }
    }
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .widthIn(max = 720.dp),
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)
    ) {
        item(key = "count") {
            // Read out as the results change, so a screen reader hears how many there are.
            Text(
                text = if (results.isEmpty()) {
                    stringResource(R.string.st_search_none, query.trim())
                } else {
                    pluralStringResource(R.plurals.st_search_results, results.size, results.size)
                },
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .padding(start = 16.dp, end = 16.dp, bottom = 8.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite }
            )
        }
        if (results.isEmpty()) {
            item(key = "empty") {
                LibraryEmptyState(
                    icon = Icons.Default.SearchOff,
                    title = stringResource(R.string.nothing_found_title),
                    body = stringResource(R.string.st_search_none_hint)
                )
            }
        }
        itemsIndexed(results, key = { _, (entry, _) -> entry.key }) { index, (entry, category) ->
            val where = listOfNotNull(category.title, entry.summary).joinToString(" · ")
            SegmentedListItem(
                onClick = { onPick(entry.key) },
                shapes = ListItemDefaults.segmentedShapes(index = index, count = results.size),
                colors = ListItemDefaults.segmentedColors(containerColor = MaterialTheme.colorScheme.surfaceBright),
                leadingContent = { RowIcon(entry.icon) },
                supportingContent = { Text(highlighted(where, query), maxLines = 3) },
                trailingContent = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        entry.value?.let {
                            Text(
                                text = it,
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(end = 4.dp)
                            )
                        }
                        Icon(
                            Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            ) {
                Text(highlighted(entry.title, query), fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

// endregion

// region Category page

/** One category's settings, in their groups. Scrolls to and pulses [pendingJump] when it is here. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun CategoryPane(
    category: SettingsCategory,
    showBack: Boolean,
    snackbarHostState: SnackbarHostState,
    pendingJump: String?,
    onJumpHandled: () -> Unit,
    onBackClick: () -> Unit,
    short: Boolean,
    edges: WindowInsetsSides
) {
    val scrollBehavior = settingsScrollBehavior(short)
    val listState = rememberLazyListState()
    val items = category.items()
    val focusRequesters = remember { mutableMapOf<String, FocusRequester>() }
    var pulsingKey by remember { mutableStateOf<String?>(null) }
    val pulse = remember { Animatable(0f) }
    val density = LocalDensity.current
    // Moving the first row in sight would otherwise take the list along with it.
    val drag = remember { RowDrag { listState.requestScrollToItem(listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset) } }
    val still = ExpressiveMotion.reducedMotion()
    val fade = ExpressiveMotion.finiteEffectsSpec()
    val glide = ExpressiveMotion.finiteSpatialSpec()

    LaunchedEffect(pendingJump) {
        val key = pendingJump ?: return@LaunchedEffect
        val index = items.indexOfFirst { it is CategoryItem.Row && it.entry.key == key }
        if (index < 0) return@LaunchedEffect
        try {
            // Let the page lay out (it may have just slid in) before scrolling it.
            withFrameNanos { }
            // Leave the row a little below the top so the group it belongs to is still in view.
            listState.animateScrollToItem(index, scrollOffset = -with(density) { 72.dp.roundToPx() })
            withFrameNanos { }
            runCatching { focusRequesters[key]?.requestFocus() }
            pulsingKey = key
            pulse.snapTo(0f)
            repeat(2) {
                pulse.animateTo(1f, tween(durationMillis = 260))
                pulse.animateTo(0f, tween(durationMillis = 520))
            }
        } finally {
            pulsingKey = null
            // Only now: clearing it earlier would restart this effect and cut the scroll short.
            onJumpHandled()
        }
    }

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection)
            .semantics { paneTitle = category.title },
        containerColor = groupedPageColor(),
        contentWindowInsets = paneInsets(edges),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            SettingsTopBar(
                title = category.title,
                subtitle = null,
                short = short,
                edges = edges,
                scrollBehavior = scrollBehavior,
                navigationIcon = {
                    if (showBack) {
                        ExpressiveBackButton(onClick = onBackClick, modifier = Modifier.padding(start = 8.dp))
                    }
                },
                actions = {
                    if (!short) Box(Modifier.padding(end = 16.dp)) { CategoryIcon(category) }
                    if (category.busy) {
                        androidx.compose.material3.LoadingIndicator(
                            modifier = Modifier
                                .padding(end = 16.dp)
                                .size(24.dp)
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        val layoutDirection = LocalLayoutDirection.current
        Box(
            Modifier
                .fillMaxSize()
                .padding(
                    start = innerPadding.calculateStartPadding(layoutDirection),
                    end = innerPadding.calculateEndPadding(layoutDirection)
                ),
            contentAlignment = Alignment.TopCenter
        ) {
            CompositionLocalProvider(LocalRowTint provides category.tint(), LocalRowDrag provides drag) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 720.dp),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = innerPadding.calculateTopPadding() + 8.dp,
                    bottom = innerPadding.calculateBottomPadding() + 32.dp
                )
            ) {
                items.forEachIndexed { position, item ->
                    item(key = item.key, contentType = item::class) {
                        when (item) {
                            is CategoryItem.GroupLabel -> SettingsGroupLabel(
                                title = item.title,
                                modifier = Modifier.padding(top = if (position == 0) 0.dp else 24.dp)
                            )
                            is CategoryItem.Row -> {
                                val requester = focusRequesters.getOrPut(item.entry.key) { FocusRequester() }
                                val top = when {
                                    item.index > 0 -> ListItemDefaults.SegmentedGap
                                    position == 0 -> 0.dp
                                    items[position - 1] is CategoryItem.GroupLabel -> 0.dp
                                    else -> 24.dp
                                }
                                val carried = drag.key == item.entry.key
                                Box(
                                    Modifier
                                        .zIndex(if (carried) 1f else 0f)
                                        // The one being carried follows the finger; the rest make room for it.
                                        .then(
                                            if (still) Modifier
                                            else Modifier.animateItem(fadeInSpec = fade, placementSpec = if (carried) null else glide, fadeOutSpec = fade)
                                        )
                                        .padding(top = top)
                                ) {
                                    item.entry.row(
                                        item.index,
                                        item.count,
                                        Modifier.focusRequester(requester),
                                        if (pulsingKey == item.entry.key) pulse.value else 0f
                                    )
                                }
                            }
                            is CategoryItem.Footer -> SettingsFooter(item.text)
                        }
                    }
                }
            }
            }
        }
    }
}

// endregion
