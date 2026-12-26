package com.ivor.openstream.presentation.details

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.verticalDrag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.ivor.openstream.R
import com.ivor.openstream.data.local.entity.DownloadEntity
import com.ivor.openstream.data.remote.model.EpisodeDto
import com.ivor.openstream.domain.model.WatchProgress
import com.ivor.openstream.presentation.components.ExpressiveMotion
import com.ivor.openstream.presentation.components.LibraryEmptyState
import com.ivor.openstream.presentation.components.LocalSearchField
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Every episode of a season too long for the title's page. It opens on the episode to watch next,
 * or the newest one out when all are seen, and always offers the way back to the next. A long list has a handle to drag, with the episode it is at in a
 * bubble, and the search box takes a number as well as a name.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun AllEpisodesSheet(
    state: DetailsUiState.Success,
    nextUp: Pair<Int, Int>?,
    progress: Map<Pair<Int, Int>, WatchProgress>,
    downloads: Map<Pair<Int, Int>, DownloadEntity>,
    viewModel: DetailsViewModel,
    onPlay: (season: Int, episode: Int) -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        val seasonNumber = state.failedSeason ?: state.selectedSeasonDetails?.seasonNumber
        val episodes = state.selectedSeasonDetails?.episodes.orEmpty()
        val seen: (EpisodeDto) -> Boolean = { progress[it.seasonNumber to it.episodeNumber]?.completed == true }
        val released = remember(episodes) { episodes.filter { it.isReleased() } }
        val next = nextEpisode(released, nextUp, seen)
        val newest = remember(episodes) { episodes.getOrNull(newestOut(episodes) { it.isReleased() }) }
        var query by rememberSaveable { mutableStateOf("") }
        var newestFirst by rememberSaveable { mutableStateOf(false) }
        val shown = remember(episodes, query, newestFirst) { findEpisodes(if (newestFirst) episodes.asReversed() else episodes, query) }

        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 16.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        stringResource(R.string.details_episodes),
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Black,
                        modifier = Modifier.semantics { heading() }
                    )
                    val watched = released.count(seen)
                    Text(
                        if (watched > 0) stringResource(R.string.season_some_watched, watched, released.size) else stringResource(R.string.season_episodes, episodes.size),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                ToggleButton(checked = newestFirst, onCheckedChange = { newestFirst = it }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Icon(Icons.Default.SwapVert, contentDescription = null, modifier = Modifier.size(20.dp))
                    Text(stringResource(R.string.episodes_newest_first), modifier = Modifier.padding(start = 6.dp))
                }
            }
            SeasonPicker(
                state.details,
                seasonNumber,
                onSelect = {
                    query = ""
                    viewModel.loadSeason(it)
                }
            )
            LocalSearchField(value = query, onValueChange = { query = it }, placeholder = stringResource(R.string.episodes_search))

            val failed = state.failedSeason
            Box(Modifier.weight(1f).fillMaxWidth().imePadding()) {
                when {
                    state.isLoadingEpisodes -> LoadingIndicator(Modifier.align(Alignment.Center).size(72.dp))
                    failed != null -> Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.align(Alignment.Center).padding(24.dp)
                    ) {
                        Text(stringResource(R.string.episodes_failed_body), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
                        FilledTonalButton(onClick = { viewModel.loadSeason(failed) }, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.action_try_again)) }
                    }
                    shown.isEmpty() -> LibraryEmptyState(
                        icon = Icons.Default.SearchOff,
                        title = stringResource(R.string.nothing_found_title),
                        body = stringResource(R.string.episodes_none_body)
                    )
                    else -> EpisodeScroller(
                        shown = shown,
                        next = next,
                        searching = query.isNotBlank(),
                        // A new season or order starts again from where it makes sense to.
                        startKey = "$seasonNumber/$newestFirst/${query.trim()}",
                        startAt = when {
                            query.isNotBlank() -> null
                            newestFirst -> newest
                            else -> next ?: newest
                        }
                    ) { episode ->
                        val key = episode.seasonNumber to episode.episodeNumber
                        EpisodeCard(
                            episode = episode,
                            progress = progress[key],
                            download = downloads[key],
                            featured = query.isBlank() && episode.id == next?.id,
                            showOverview = false,
                            onPlay = { onPlay(episode.seasonNumber, episode.episodeNumber) },
                            onDownload = { viewModel.downloadEpisodes(listOf(episode)) },
                            onDownloadLongPress = { viewModel.openDownloadOptions(listOf(episode)) },
                            onSetWatched = { viewModel.setWatched(episode, it) }
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun EpisodeScroller(
    shown: List<EpisodeDto>,
    next: EpisodeDto?,
    searching: Boolean,
    startKey: String,
    startAt: EpisodeDto?,
    card: @Composable (EpisodeDto) -> Unit
) {
    val nextIndex = shown.indexOfFirst { it.id == next?.id }
    val start = shown.indexOfFirst { it.id == startAt?.id }.coerceAtLeast(0)
    val list = rememberLazyListState(initialFirstVisibleItemIndex = start)
    var placed by rememberSaveable { mutableStateOf(startKey) }
    LaunchedEffect(startKey) {
        if (placed != startKey) list.scrollToItem(start)
        placed = startKey
    }
    val scope = rememberCoroutineScope()
    val long = shown.size > LONG_LIST
    var dragging by remember { mutableStateOf(false) }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            state = list,
            // The handle has a lane of its own, so it never covers a card's buttons.
            contentPadding = PaddingValues(start = 16.dp, end = if (long) HANDLE_LANE else 16.dp, top = 12.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            items(shown, key = { it.id }) { card(it) }
        }
        if (long) {
            ScrollHandle(list, shown, dragging, onDragging = { dragging = it }, modifier = Modifier.align(Alignment.CenterEnd).padding(top = 12.dp, bottom = 24.dp))
        }
        // Which way the episode to watch next lies, or 0 while it is in view.
        val away by remember(nextIndex) {
            derivedStateOf {
                val visible = list.layoutInfo.visibleItemsInfo
                when {
                    nextIndex < 0 || visible.isEmpty() -> 0
                    nextIndex < visible.first().index -> -1
                    nextIndex > visible.last().index -> 1
                    else -> 0
                }
            }
        }
        AnimatedVisibility(
            visible = away != 0 && !searching && !dragging,
            enter = fadeIn(ExpressiveMotion.finiteEffectsSpec()) + scaleIn(ExpressiveMotion.finiteEffectsSpec(), initialScale = 0.8f),
            exit = fadeOut(ExpressiveMotion.finiteEffectsSpec()) + scaleOut(ExpressiveMotion.finiteEffectsSpec(), targetScale = 0.8f),
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 20.dp)
        ) {
            Button(
                onClick = {
                    scope.launch {
                        // From far off, start close by: flying past hundreds of cards says nothing.
                        val from = list.firstVisibleItemIndex
                        if (from - nextIndex > NEARBY) list.scrollToItem(nextIndex + NEARBY)
                        if (nextIndex - from > NEARBY) list.scrollToItem(nextIndex - NEARBY)
                        list.animateScrollToItem(nextIndex)
                    }
                },
                shapes = ButtonDefaults.shapesFor(56.dp),
                elevation = ButtonDefaults.elevatedButtonElevation(),
                modifier = Modifier.heightIn(min = 56.dp)
            ) {
                Icon(if (away < 0) Icons.Default.ArrowUpward else Icons.Default.ArrowDownward, contentDescription = null)
                Text(
                    stringResource(R.string.episodes_back_to, next?.episodeNumber ?: 1),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(start = 8.dp)
                )
            }
        }
    }
}

/**
 * The handle at the edge of a long list. Pressing it brings out a bubble with the episode number, whose
 * scalloped edge rolls along as it is dragged. Screen readers skip it: the search box does the same job.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ScrollHandle(list: LazyListState, shown: List<EpisodeDto>, dragging: Boolean, onDragging: (Boolean) -> Unit, modifier: Modifier) {
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val latestShown by rememberUpdatedState(shown)
    val latestDragging by rememberUpdatedState(onDragging)
    var dragged by remember { mutableFloatStateOf(0f) }
    var target by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(list) { snapshotFlow { target }.filterNotNull().collectLatest { list.scrollToItem(it) } }
    val scrolled by remember(list) {
        derivedStateOf {
            val info = list.layoutInfo
            val room = info.totalItemsCount - info.visibleItemsInfo.size
            if (room <= 0) 0f else (list.firstVisibleItemIndex / room.toFloat()).coerceIn(0f, 1f)
        }
    }
    val thick by animateDpAsState(if (dragging) 14.dp else 6.dp, ExpressiveMotion.spatialSpec(), label = "Handle width")
    val bubble by animateFloatAsState(if (dragging) 1f else 0f, ExpressiveMotion.spatialSpec(), label = "Bubble")

    BoxWithConstraints(
        modifier
            .fillMaxHeight()
            .width(HANDLE_LANE)
            .clearAndSetSemantics { }
            .pointerInput(Unit) {
                val handle = HANDLE_HEIGHT.toPx()
                fun moveTo(y: Float) {
                    dragged = ((y - handle / 2f) / (size.height - handle).coerceAtLeast(1f)).coerceIn(0f, 1f)
                    val index = (dragged * latestShown.lastIndex).roundToInt().coerceAtLeast(0)
                    if (index != target) {
                        target = index
                        haptics.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
                    }
                }
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    latestDragging(true)
                    try {
                        moveTo(down.position.y)
                        verticalDrag(down.id) { change ->
                            change.consume()
                            moveTo(change.position.y)
                        }
                    } finally {
                        latestDragging(false)
                        target = null
                    }
                }
            }
    ) {
        val travel = with(density) { (maxHeight - HANDLE_HEIGHT).toPx() }
        val at: () -> Float = { if (dragging) dragged else scrolled }
        Box(
            Modifier
                .align(Alignment.TopCenter)
                .offset { IntOffset(0, (at() * travel).roundToInt()) }
                .size(thick.coerceAtLeast(2.dp), HANDLE_HEIGHT)
                .background(if (dragging) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline, CircleShape)
        )
        if (bubble > 0.01f) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset { IntOffset(-HANDLE_LANE.roundToPx(), (at() * travel + (HANDLE_HEIGHT - BUBBLE).toPx() / 2f).roundToInt()) }
                    // Wider than the lane it hangs from.
                    .requiredSize(BUBBLE)
                    .graphicsLayer {
                        translationX = -(BUBBLE - HANDLE_LANE).toPx() / 2f
                        scaleX = bubble
                        scaleY = bubble
                        alpha = bubble.coerceIn(0f, 1f)
                    }
            ) {
                Box(Modifier.fillMaxSize().graphicsLayer { rotationZ = at() * 720f }.background(MaterialTheme.colorScheme.primary, MaterialShapes.Cookie9Sided.toShape()))
                val index = (at() * shown.lastIndex).roundToInt().coerceIn(0, shown.lastIndex.coerceAtLeast(0))
                Text(
                    "${shown.getOrNull(index)?.episodeNumber ?: ""}",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Black,
                    color = MaterialTheme.colorScheme.onPrimary,
                    maxLines = 1
                )
            }
        }
    }
}

/** Episodes from which the drag handle is worth its room. */
private const val LONG_LIST = 30
private const val NEARBY = 8
private val HANDLE_LANE = 36.dp
private val HANDLE_HEIGHT = 56.dp
private val BUBBLE = 96.dp
