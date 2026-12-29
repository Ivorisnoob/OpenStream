package com.ivor.openstream.presentation.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.carousel.CarouselItemScope
import androidx.compose.material3.carousel.HorizontalMultiBrowseCarousel
import androidx.compose.material3.carousel.HorizontalUncontainedCarousel
import androidx.compose.material3.carousel.rememberCarouselState
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import coil3.compose.AsyncImage
import com.ivor.openstream.R
import com.ivor.openstream.data.remote.model.AnimeDto
import com.ivor.openstream.data.remote.model.distinctTitles
import com.ivor.openstream.data.remote.model.listKey
import com.ivor.openstream.data.settings.HomeRows
import com.ivor.openstream.domain.model.Profile
import com.ivor.openstream.domain.model.WatchProgress
import com.ivor.openstream.presentation.components.ExpressiveMotion
import com.ivor.openstream.presentation.components.LibraryEmptyState
import com.ivor.openstream.presentation.components.OnReselect
import com.ivor.openstream.presentation.components.PosterCard
import com.ivor.openstream.presentation.components.ShareTint
import com.ivor.openstream.presentation.components.artworkOrigin
import com.ivor.openstream.presentation.components.overSharedArtwork
import com.ivor.openstream.presentation.components.rememberSharedArtwork
import com.ivor.openstream.presentation.components.ShelfHeader
import com.ivor.openstream.presentation.components.SkeletonBox
import com.ivor.openstream.presentation.components.TitlePreview
import com.ivor.openstream.presentation.components.TitlePreviews
import com.ivor.openstream.presentation.components.bottomContentPadding
import com.ivor.openstream.presentation.components.byWidth
import com.ivor.openstream.presentation.components.isCompactWidth
import com.ivor.openstream.presentation.components.rememberArtworkScheme
import com.ivor.openstream.presentation.components.rememberArtworkSeed
import com.ivor.openstream.ui.theme.ArtworkBehindStatusBar
import com.ivor.openstream.ui.theme.ExpressiveShapes
import com.ivor.openstream.ui.theme.LocalAmoledBlack
import com.ivor.openstream.ui.theme.onScrim
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun HomeScreen(
    onAnimeClick: (id: Int, mediaType: String) -> Unit,
    onResume: (WatchProgress) -> Unit,
    onPlay: (mediaType: String, id: Int) -> Unit,
    onOpenDetails: (mediaType: String, id: Int) -> Unit,
    onOpenDownloads: () -> Unit,
    onSettingsClick: () -> Unit,
    profile: Profile? = null,
    onSwitchProfile: () -> Unit = {},
    /** Told when the picker takes over the whole screen, and when it lets go. */
    onCover: (Boolean) -> Unit = {},
    somethingPlaying: Boolean = false,
    scrollToTop: Long = 0L,
    viewModel: HomeViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsState()
    val continueWatching by viewModel.continueWatching.collectAsState()
    val leftToWatch by viewModel.leftToWatch.collectAsState()
    val matches by viewModel.matches.collectAsState()
    val rowOrder by viewModel.rowOrder.collectAsState()
    val heroArt by viewModel.heroArt.collectAsState()
    val open: (AnimeDto) -> Unit = { onAnimeClick(it.id, it.kind) }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val listState = rememberLazyListState()
    var help by rememberSaveable { mutableStateOf<HomeHelp?>(null) }
    val latestCover by rememberUpdatedState(onCover)
    DisposableEffect(help != null) {
        latestCover(help != null)
        onDispose { latestCover(false) }
    }
    val overHero by remember { derivedStateOf { listState.firstVisibleItemIndex == 0 } }
    ArtworkBehindStatusBar(overHero && help == null && (uiState as? HomeUiState.Success)?.hero?.isNotEmpty() == true)
    OnReselect(scrollToTop) { listState.animateScrollToItem(0) }
    val undoLabel = stringResource(R.string.action_undo)
    val hide: (AnimeDto) -> Unit = { anime ->
        viewModel.hideTitle(anime)
        scope.launch {
            val result = snackbarHostState.showSnackbar(
                message = context.getString(R.string.home_hidden, anime.name),
                actionLabel = undoLabel,
                duration = SnackbarDuration.Short
            )
            if (result == SnackbarResult.ActionPerformed) viewModel.unhideTitle(anime)
        }
    }
    val onKidsTap: () -> Unit = {
        scope.launch { snackbarHostState.showSnackbar(context.getString(R.string.home_hold_avatar_kids)) }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        when (val state = uiState) {
            HomeUiState.Loading -> HomeSkeleton()

            is HomeUiState.Error -> HomeError(onRetry = { viewModel.loadData() }, onOpenDownloads = onOpenDownloads)

            is HomeUiState.Success -> {
                val pager = rememberPagerState { state.hero.size }
                val scrolled: () -> Float = {
                    if (listState.firstVisibleItemIndex == 0) listState.firstVisibleItemScrollOffset.toFloat() else HERO_GONE
                }
                val refresh = rememberPullToRefreshState()
                PullToRefreshBox(
                    isRefreshing = state.isRefreshing,
                    onRefresh = viewModel::refresh,
                    state = refresh,
                    indicator = {
                        PullToRefreshDefaults.LoadingIndicator(
                            state = refresh,
                            isRefreshing = state.isRefreshing,
                            modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding()
                        )
                    },
                    modifier = Modifier
                        .fillMaxSize()
                        .then(
                            if (state.hero.isEmpty()) {
                                Modifier
                            } else {
                                val glow = heroGlow(state.hero, pager, scrolled)
                                ShareTint(glow)
                                Modifier.drawBehind(glow)
                            }
                        )
                ) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        // Clears the dock.
                        contentPadding = PaddingValues(bottom = bottomContentPadding)
                    ) {
                        item(key = "hero") {
                            Box {
                                if (state.hero.isNotEmpty()) {
                                    HomeHero(
                                        items = state.hero,
                                        art = heroArt,
                                        pager = pager,
                                        progress = continueWatching,
                                        scrolled = scrolled,
                                        onOpen = open,
                                        onPlay = { item, progress -> if (progress != null) onResume(progress) else onPlay(item.kind, item.id) }
                                    )
                                }
                                HomeTopBar(profile, onSettingsClick, onSwitchProfile, onKidsTap)
                            }
                        }

                        // In the order chosen in Settings > Home screen, without the rows turned off there.
                        val railsByKey = state.rails.associateBy { it.key }
                        val shown = rowOrder.filter { key ->
                            when (key) {
                                HomeRows.CONTINUE_WATCHING -> continueWatching.isNotEmpty()
                                HomeRows.TOP_MATCHES -> matches.isNotEmpty()
                                else -> key in railsByKey
                            }
                        }
                        shown.forEachIndexed { index, key ->
                            when (key) {
                                HomeRows.CONTINUE_WATCHING -> item(key = key) {
                                    ShelfHeader(stringResource(R.string.home_pick_up), top = 24.dp)
                                    ContinueWatchingRail(
                                        items = continueWatching,
                                        left = leftToWatch,
                                        onResume = onResume,
                                        onOpenDetails = { onOpenDetails(it.mediaType, it.tmdbId) },
                                        onRemove = viewModel::removeFromContinueWatching
                                    )
                                }
                                HomeRows.TOP_MATCHES -> item(key = key) {
                                    ShelfHeader(stringResource(R.string.home_for_you))
                                    MatchRail(matches = matches, onOpen = open)
                                }
                                else -> railsByKey[key]?.let { rail ->
                                    item(key = rail.key) {
                                        ShelfHeader(rail.title)
                                        when (rail.style) {
                                            RailStyle.RANKED -> RankedRail(rail.key, rail.items, open, hide)
                                            RailStyle.LANDSCAPE -> LandscapeRail(rail.items, open, hide)
                                            RailStyle.POSTER -> PosterRail(rail.key, rail.items, open, hide)
                                        }
                                    }
                                }
                            }
                            // After the first row: early enough to be found, never above what is being watched.
                            if (index == 0) {
                                item(key = "choose-for-me") {
                                    ChooseForMe(onPick = { help = HomeHelp.PICK }, onTime = { help = HomeHelp.TIME }, modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 28.dp))
                                }
                            }
                        }
                    }
                }
                AnimatedVisibility(
                    visible = help == HomeHelp.PICK,
                    enter = fadeIn(ExpressiveMotion.finiteEffectsSpec()) + scaleIn(ExpressiveMotion.finiteEffectsSpec(), initialScale = 0.94f),
                    exit = fadeOut(ExpressiveMotion.finiteEffectsSpec())
                ) {
                    PickForMe(
                        pool = remember(state) { (state.hero + state.rails.flatMap { it.items }).distinctBy { it.titleKey } },
                        favourites = remember(matches) { matches.map { it.item } },
                        // On a tablet and on a phone alike, what is playing sits at the foot of the page.
                        clearance = if (somethingPlaying) 104.dp else 0.dp,
                        onPlay = { onPlay(it.kind, it.id) },
                        onOpen = open,
                        onClose = { help = null }
                    )
                }
                AnimatedVisibility(
                    visible = help == HomeHelp.TIME,
                    enter = fadeIn(ExpressiveMotion.finiteEffectsSpec()) + scaleIn(ExpressiveMotion.finiteEffectsSpec(), initialScale = 0.94f),
                    exit = fadeOut(ExpressiveMotion.finiteEffectsSpec())
                ) {
                    TimeToSpare(
                        started = continueWatching,
                        left = leftToWatch,
                        clearance = if (somethingPlaying) 104.dp else 0.dp,
                        onResume = onResume,
                        onOpen = open,
                        onClose = { help = null }
                    )
                }
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            // Above the dock.
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = bottomContentPadding)
        )
    }
}

/** The screens that help with choosing, which cover Home while they are open. */
private enum class HomeHelp { PICK, TIME }

/** Reported as the scroll distance once the hero has left the screen. */
private const val HERO_GONE = 100_000f

/**
 * Lights the page with the colours of the title in the hero. The light moves from one title's colour
 * to the next with the finger and scrolls away with the hero.
 */
@Composable
private fun heroGlow(items: List<AnimeDto>, pager: PagerState, scrolled: () -> Float): DrawScope.() -> Unit {
    val background = MaterialTheme.colorScheme.background
    val strength = if (LocalAmoledBlack.current) 0.3f else 0.62f
    val glows = items.map { item ->
        key(item.titleKey) {
            val scheme = rememberArtworkScheme(item.posterPath)
            // Black and white artwork has no colour of its own, and then the page stays as it is.
            val known = rememberArtworkSeed(item.posterPath) != null
            animateColorAsState(
                if (known) lerp(background, scheme.primaryContainer, strength) else background,
                ExpressiveMotion.effectsSpec(),
                label = "Glow"
            )
        }
    }
    val height = heroHeight
    return glow@{
        val hero = height.toPx()
        val end = hero + 420.dp.toPx()
        val top = -scrolled()
        if (top + end <= 0f) return@glow
        val at = (pager.currentPage + pager.currentPageOffsetFraction).coerceIn(0f, glows.lastIndex.toFloat())
        val from = at.toInt()
        val color = lerp(glows[from].value, glows[(from + 1).coerceAtMost(glows.lastIndex)].value, at - from)
        drawRect(Brush.verticalGradient(0f to color, hero / end to color, 1f to color.copy(alpha = 0f), startY = top, endY = top + end))
    }
}

// region Rails

/** 0 for a sliver at the carousel's edge, 1 for the focused card; used to fade text in. */
@OptIn(ExperimentalMaterial3Api::class)
private val CarouselItemScope.focus: Float
    get() {
        val info = carouselItemDrawInfo
        return if (info.maxSize > info.minSize) {
            ((info.size - info.minSize) / (info.maxSize - info.minSize)).coerceIn(0f, 1f)
        } else {
            1f
        }
    }

@Composable
private fun RankedRail(row: String, items: List<AnimeDto>, onOpen: (AnimeDto) -> Unit, onHide: (AnimeDto) -> Unit) {
    val posterWidth = byWidth(compact = 138.dp, medium = 160.dp, expanded = 176.dp)
    val posterHeight = posterWidth / 0.68f
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        itemsIndexed(items.distinctTitles(), key = { _, anime -> anime.listKey() }) { index, anime ->
            var menuOpen by remember { mutableStateOf(false) }
            val artwork = rememberSharedArtwork(artworkOrigin(row, anime.kind, anime.id))
            val numeral = rememberNumeral(index + 1, posterHeight * 0.46f)
            // The number leans on the corner of its poster and stands a little lower.
            Box(
                Modifier
                    .size(width = posterWidth + numeral.width * 0.55f, height = posterHeight + 9.dp)
                    // A layer of its own, for the edge the number cuts out of the poster.
                    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            ) {
                PosterCard(
                    mediaType = anime.kind,
                    id = anime.id,
                    title = stringResource(R.string.ranked_title, index + 1, anime.name),
                    posterPath = anime.posterPath,
                    backdropPath = anime.backdropPath,
                    row = row,
                    showTitle = false,
                    onOpen = { onOpen(anime) },
                    onLongPress = { menuOpen = true },
                    modifier = Modifier.align(Alignment.TopEnd).width(posterWidth),
                    artwork = artwork
                )
                // Nothing to read here: the title says the number.
                RankNumeral(
                    numeral = numeral,
                    artwork = anime.posterPath,
                    travelling = { artwork?.travelling == true },
                    modifier = Modifier.align(Alignment.BottomStart).overSharedArtwork(artwork)
                )
                NotInterestedMenu(menuOpen, onDismiss = { menuOpen = false }, onHide = { onHide(anime) })
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LandscapeRail(items: List<AnimeDto>, onOpen: (AnimeDto) -> Unit, onHide: (AnimeDto) -> Unit) {
    val card: @Composable CarouselItemScope.(Int) -> Unit = { index -> LandscapeCard(items[index], onOpen, onHide) }
    if (isCompactWidth) {
        // A phone is too narrow for cards of several widths: they'd all be slivers with half a name.
        HorizontalUncontainedCarousel(
            state = rememberCarouselState { items.size },
            itemWidth = 296.dp,
            itemSpacing = 8.dp,
            contentPadding = PaddingValues(horizontal = 16.dp),
            modifier = Modifier.fillMaxWidth().height(176.dp),
            content = card
        )
    } else {
        HorizontalMultiBrowseCarousel(
            state = rememberCarouselState { items.size },
            preferredItemWidth = byWidth(compact = 300.dp, medium = 380.dp, expanded = 420.dp),
            itemSpacing = 8.dp,
            contentPadding = PaddingValues(horizontal = 16.dp),
            modifier = Modifier.fillMaxWidth().height(byWidth(compact = 176.dp, medium = 220.dp, expanded = 240.dp)),
            content = card
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CarouselItemScope.LandscapeCard(anime: AnimeDto, onOpen: (AnimeDto) -> Unit, onHide: (AnimeDto) -> Unit) {
    var menuOpen by remember { mutableStateOf(false) }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .maskClip(ExpressiveShapes.extraLarge)
            .titleClickable(anime, onOpen) { menuOpen = true }
    ) {
        NotInterestedMenu(menuOpen, onDismiss = { menuOpen = false }, onHide = { onHide(anime) })
        AsyncImage(
            model = "https://image.tmdb.org/t/p/w780${anime.backdropPath}",
            contentDescription = anime.name,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(0.5f to Color.Transparent, 1f to MaterialTheme.colorScheme.scrim.copy(alpha = 0.8f)))
        )
        Text(
            text = anime.name,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.ExtraBold,
            color = MaterialTheme.colorScheme.onScrim,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(horizontal = 20.dp, vertical = 16.dp)
                .graphicsLayer { alpha = focus }
        )
    }
}

@Composable
private fun PosterRail(row: String, items: List<AnimeDto>, onOpen: (AnimeDto) -> Unit, onHide: (AnimeDto) -> Unit) {
    val posterWidth = byWidth(compact = 132.dp, medium = 152.dp, expanded = 164.dp)
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        items(items.distinctTitles(), key = { it.listKey() }) { anime ->
            var menuOpen by remember { mutableStateOf(false) }
            Box(Modifier.animateItem()) {
                PosterCard(
                    mediaType = anime.kind,
                    id = anime.id,
                    title = anime.name,
                    posterPath = anime.posterPath,
                    backdropPath = anime.backdropPath,
                    row = row,
                    onOpen = { onOpen(anime) },
                    onLongPress = { menuOpen = true },
                    modifier = Modifier.width(posterWidth)
                )
                NotInterestedMenu(menuOpen, onDismiss = { menuOpen = false }, onHide = { onHide(anime) })
            }
        }
    }
}

/** Titles close to the viewer's taste, each with the reason it is there. */
@Composable
private fun MatchRail(matches: List<MatchUi>, onOpen: (AnimeDto) -> Unit) {
    val posterWidth = byWidth(compact = 148.dp, medium = 164.dp, expanded = 176.dp)
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        items(matches, key = { it.key }) { match ->
            Column(modifier = Modifier.width(posterWidth).animateItem()) {
                PosterCard(
                    mediaType = match.item.kind,
                    id = match.item.id,
                    title = match.item.name,
                    posterPath = match.item.posterPath,
                    backdropPath = match.item.backdropPath,
                    row = "matches",
                    onOpen = { onOpen(match.item) },
                    overlay = {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.tertiary,
                            contentColor = MaterialTheme.colorScheme.onTertiary,
                            modifier = Modifier.align(Alignment.TopStart).padding(8.dp)
                        ) {
                            Text(
                                stringResource(R.string.match_percent, match.percent),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                            )
                        }
                    }
                )
                match.becauseName?.let { name ->
                    Text(
                        text = stringResource(R.string.match_because, name),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 2.dp, start = 6.dp, end = 6.dp)
                    )
                }
            }
        }
    }
}

/** Tap opens the title; long-press opens its menu. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Modifier.titleClickable(anime: AnimeDto, onOpen: (AnimeDto) -> Unit, onLongPress: () -> Unit): Modifier {
    val haptics = LocalHapticFeedback.current
    return combinedClickable(
        onClickLabel = stringResource(R.string.misc_open_title, anime.name),
        onLongClickLabel = stringResource(R.string.misc_more_options),
        onLongClick = {
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            onLongPress()
        },
        onClick = {
            TitlePreviews.remember(anime.kind, anime.id, TitlePreview(anime.name, anime.posterPath, anime.backdropPath))
            onOpen(anime)
        }
    )
}

@Composable
private fun NotInterestedMenu(expanded: Boolean, onDismiss: () -> Unit, onHide: () -> Unit) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        DropdownMenuItem(
            text = { Text(stringResource(R.string.home_not_interested)) },
            leadingIcon = { Icon(Icons.Default.VisibilityOff, contentDescription = null) },
            onClick = {
                onDismiss()
                onHide()
            }
        )
    }
}

// endregion

@Composable
fun SectionHeader(title: String, topPadding: Dp = 28.dp) {
    Text(
        text = title,
        style = MaterialTheme.typography.headlineSmall,
        fontWeight = FontWeight.Black,
        color = MaterialTheme.colorScheme.onBackground,
        modifier = Modifier
            .padding(start = 24.dp, end = 24.dp, top = topPadding, bottom = 14.dp)
            .semantics { heading() }
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun HomeError(onRetry: () -> Unit, onOpenDownloads: () -> Unit) {
    Box(Modifier.fillMaxSize().padding(bottom = 96.dp), contentAlignment = Alignment.Center) {
        LibraryEmptyState(
            icon = Icons.Default.CloudOff,
            title = stringResource(R.string.home_error_title),
            body = stringResource(R.string.home_error_body),
            action = {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = onRetry, shapes = ButtonDefaults.shapes(), modifier = Modifier.heightIn(min = 56.dp)) {
                        Text(stringResource(R.string.action_try_again), style = MaterialTheme.typography.titleMedium)
                    }
                    TextButton(onClick = onOpenDownloads) { Text(stringResource(R.string.home_error_downloads)) }
                }
            }
        )
    }
}

/** TMDB genre ids that anime titles use (the TV and movie lists share most of them). */
@Composable
internal fun genreName(id: Int): String? = when (id) {
    16 -> stringResource(R.string.genre_animation)
    10759 -> stringResource(R.string.genre_action_adventure)
    28 -> stringResource(R.string.genre_action)
    12 -> stringResource(R.string.genre_adventure)
    35 -> stringResource(R.string.genre_comedy)
    18 -> stringResource(R.string.genre_drama)
    10765 -> stringResource(R.string.genre_scifi_fantasy)
    14 -> stringResource(R.string.genre_fantasy)
    878 -> stringResource(R.string.genre_scifi)
    9648 -> stringResource(R.string.genre_mystery)
    10749 -> stringResource(R.string.genre_romance)
    80 -> stringResource(R.string.genre_crime)
    27 -> stringResource(R.string.genre_horror)
    53 -> stringResource(R.string.genre_thriller)
    10751 -> stringResource(R.string.genre_family)
    10762 -> stringResource(R.string.genre_kids)
    36 -> stringResource(R.string.genre_history)
    10402 -> stringResource(R.string.genre_music)
    else -> null
}

/** The shape of Home (artwork, title, buttons, a shelf) so nothing jumps when the real thing arrives. */
@Composable
private fun HomeSkeleton() {
    Column(modifier = Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxWidth().height(heroHeight)) {
            SkeletonBox(Modifier.fillMaxSize(), shape = RoundedCornerShape(bottomStart = 40.dp, bottomEnd = 40.dp))
            val quiet = MaterialTheme.colorScheme.surfaceContainer
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 34.dp)
            ) {
                Box(Modifier.size(width = 230.dp, height = 58.dp).clip(RoundedCornerShape(20.dp)).background(quiet))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.size(width = 148.dp, height = 56.dp).clip(CircleShape).background(quiet))
                    Box(Modifier.size(width = 112.dp, height = 56.dp).clip(CircleShape).background(quiet))
                }
            }
        }
        SkeletonBox(
            modifier = Modifier.padding(start = 20.dp, top = 32.dp, bottom = 16.dp).size(width = 200.dp, height = 26.dp),
            shape = ExpressiveShapes.small
        )
        Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            repeat(3) { SkeletonBox(modifier = Modifier.size(width = 132.dp, height = 194.dp), shape = RoundedCornerShape(22.dp)) }
        }
    }
}
