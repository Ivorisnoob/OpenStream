package com.ivor.openstream.presentation.home

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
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
import com.ivor.openstream.data.images.TmdbImages
import com.ivor.openstream.data.remote.model.AnimeDto
import com.ivor.openstream.domain.model.WatchProgress
import com.ivor.openstream.presentation.components.ArtworkTheme
import com.ivor.openstream.presentation.components.LibraryEmptyState
import com.ivor.openstream.presentation.components.PosterCard
import com.ivor.openstream.presentation.components.ShareTint
import com.ivor.openstream.presentation.components.ShelfHeader
import com.ivor.openstream.presentation.components.SkeletonBox
import com.ivor.openstream.presentation.components.byWidth
import com.ivor.openstream.presentation.components.rememberBackPeek
import com.ivor.openstream.presentation.components.squish

/**
 * "I have 40 minutes": what can be watched in the time there is. What is already begun comes first,
 * by what is left of it; under it films, and series by the length of one episode. The page wears the
 * colours of the first title that fits.
 */
@Composable
internal fun TimeToSpare(
    started: List<WatchProgress>,
    left: Map<String, LeftToWatch>,
    clearance: Dp,
    onResume: (WatchProgress) -> Unit,
    onOpen: (AnimeDto) -> Unit,
    onClose: () -> Unit,
    viewModel: TimeToSpareViewModel = hiltViewModel()
) {
    val peek = rememberBackPeek(onBack = onClose)
    var time by rememberSaveable { mutableIntStateOf(START_MINUTES) }
    LaunchedEffect(time) { viewModel.setTime(time) }
    val found by viewModel.picks.collectAsState()
    val fitting = started.filter { item -> left[item.key]?.minutes?.let { it <= time } == true }
    // Kept while the next titles are looked up, so the page does not lose its colours in between.
    val lead = fitting.firstOrNull()?.posterPath ?: found.picks.firstOrNull()?.item?.posterPath
    var mood by rememberSaveable { mutableStateOf(lead) }
    LaunchedEffect(lead, found.loading) { if (lead != null && !found.loading) mood = lead }

    ArtworkTheme(mood) {
        val top = MaterialTheme.colorScheme.secondaryContainer
        val foot = MaterialTheme.colorScheme.background
        val paint: DrawScope.() -> Unit = {
            drawRect(foot)
            drawRect(Brush.verticalGradient(0f to lerp(foot, top, 0.8f), 0.7f to foot))
        }
        ShareTint(paint)
        BoxWithConstraints(
            Modifier
                .fillMaxSize()
                .then(peek)
                .drawBehind(paint)
                // The page underneath must not feel these touches.
                .pointerInput(Unit) { detectTapGestures { } }
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(bottom = clearance)
        ) {
            val sideBySide = maxWidth >= 600.dp && maxWidth > maxHeight
            val height = maxHeight
            val dialWidth = (maxWidth * 0.4f).coerceIn(280.dp, 440.dp)
            Column(Modifier.fillMaxSize()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 8.dp, bottom = 4.dp)
                ) {
                    Text(
                        stringResource(R.string.time_question),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.weight(1f).semantics { heading() }
                    )
                    CloseButton(onClose)
                }
                if (sideBySide) {
                    Row(Modifier.weight(1f)) {
                        Box(Modifier.width(dialWidth).fillMaxHeight(), contentAlignment = Alignment.Center) {
                            TimeDial(time, { time = it }, badge = (height - 184.dp).coerceIn(132.dp, dialWidth - 48.dp))
                        }
                        LazyColumn(Modifier.weight(1f).fillMaxHeight(), contentPadding = PaddingValues(bottom = 28.dp)) {
                            shelves(fitting, left, time, found, viewModel::retry, onResume, onOpen)
                        }
                    }
                } else {
                    LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(bottom = 28.dp)) {
                        item(key = "dial") {
                            TimeDial(time, { time = it }, badge = byWidth(compact = 232.dp, medium = 288.dp), modifier = Modifier.fillMaxWidth().padding(top = 4.dp))
                        }
                        shelves(fitting, left, time, found, viewModel::retry, onResume, onOpen)
                    }
                }
            }
        }
    }
}

private fun LazyListScope.shelves(
    fitting: List<WatchProgress>,
    left: Map<String, LeftToWatch>,
    time: Int,
    found: TimedPicks,
    onRetry: () -> Unit,
    onResume: (WatchProgress) -> Unit,
    onOpen: (AnimeDto) -> Unit
) {
    // While the dial turns, what was found for the last stop stays as long as it fits.
    val picks = found.picks.filter { it.fits(time, found.time) }
    val loading = found.loading || found.time != time
    if (fitting.isNotEmpty()) item(key = "begun") {
        Column(Modifier.animateItem()) {
            ShelfHeader(stringResource(R.string.home_pick_up), top = 20.dp)
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(fitting, key = { it.key }) { item ->
                    BegunCard(item, left[item.key], time, { onResume(item) }, Modifier.animateItem())
                }
            }
        }
    }
    picks.filter { it.item.isMovie }.takeIf { it.isNotEmpty() }?.let { films ->
        item(key = "films") { PickShelf("films", stringResource(R.string.time_films), films, large = true, onOpen, Modifier.animateItem()) }
    }
    picks.filter { !it.item.isMovie }.takeIf { it.isNotEmpty() }?.let { series ->
        item(key = "series") { PickShelf("series", stringResource(R.string.time_series), series, large = false, onOpen, Modifier.animateItem()) }
    }
    when {
        picks.isNotEmpty() -> Unit
        loading -> item(key = "loading") {
            Row(Modifier.padding(start = 16.dp, top = 28.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                repeat(2) { SkeletonBox(Modifier.weight(1f).aspectRatio(0.68f), shape = RoundedCornerShape(28.dp)) }
            }
        }
        found.failed -> item(key = "failed") {
            LibraryEmptyState(
                icon = Icons.Default.CloudOff,
                title = stringResource(R.string.home_error_title),
                body = stringResource(R.string.home_error_body),
                action = { Button(onClick = onRetry, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.action_try_again)) } }
            )
        }
        fitting.isEmpty() -> item(key = "none") {
            LibraryEmptyState(icon = Icons.Default.Timer, title = stringResource(R.string.time_none_title), body = stringResource(R.string.time_none_body))
        }
    }
}

/** Posters with their length written on them. Films are the evening's main act, so theirs are [large]. */
@Composable
private fun PickShelf(row: String, title: String, picks: List<TimedPick>, large: Boolean, onOpen: (AnimeDto) -> Unit, modifier: Modifier) {
    val width = if (large) byWidth(compact = 184.dp, medium = 204.dp, expanded = 220.dp) else byWidth(compact = 136.dp, medium = 152.dp, expanded = 164.dp)
    Column(modifier) {
        ShelfHeader(title, top = 24.dp)
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(picks, key = { it.item.titleKey }) { pick ->
                PosterCard(
                    mediaType = pick.item.kind,
                    id = pick.item.id,
                    title = pick.item.name,
                    posterPath = pick.item.posterPath,
                    backdropPath = pick.item.backdropPath,
                    row = "time/$row",
                    onOpen = { onOpen(pick.item) },
                    overlay = {
                        // The poster comes first, its length a moment later.
                        if (pick.minutes != null) Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.align(Alignment.BottomStart).padding(10.dp)
                        ) {
                            Text(
                                lengthInWords(pick.minutes),
                                style = if (large) MaterialTheme.typography.titleSmall else MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                    },
                    modifier = Modifier.width(width).animateItem()
                )
            }
        }
    }
}

/** Something already begun that can be finished in [time], with how many episodes that is. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun BegunCard(item: WatchProgress, left: LeftToWatch?, time: Int, onClick: () -> Unit, modifier: Modifier) {
    val interaction = remember { MutableInteractionSource() }
    val room = left?.episodesIn(time)?.takeIf { it > 1 }
    Surface(
        onClick = onClick,
        interactionSource = interaction,
        shape = RoundedCornerShape(32.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        contentColor = Color.White,
        modifier = modifier.width(byWidth(compact = 304.dp, medium = 340.dp)).aspectRatio(16f / 9f).squish(interaction, 0.975f)
    ) {
        Box {
            AsyncImage(
                model = TmdbImages.url("w780", item.stillPath ?: item.backdropPath ?: item.posterPath),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.25f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.85f))))
            Row(
                Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(start = 18.dp, end = 12.dp, bottom = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(item.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        text = if (room != null) stringResource(R.string.time_room, room) else item.whereYouAre(),
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (item.fraction > 0f) {
                        LinearWavyProgressIndicator(
                            progress = { item.fraction },
                            color = MaterialTheme.colorScheme.primaryContainer,
                            trackColor = Color.White.copy(alpha = 0.3f),
                            modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                        )
                    }
                }
                Surface(
                    shape = MaterialShapes.Cookie9Sided.toShape(),
                    color = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(56.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) { Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(30.dp)) }
                }
            }
        }
    }
}
