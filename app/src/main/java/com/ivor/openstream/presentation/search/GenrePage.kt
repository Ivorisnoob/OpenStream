@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.ivor.openstream.presentation.search

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.ivor.openstream.R
import com.ivor.openstream.data.images.TmdbImages
import com.ivor.openstream.data.remote.model.AnimeDto
import com.ivor.openstream.domain.model.BrowseGenre
import com.ivor.openstream.domain.model.GenreShelf
import com.ivor.openstream.presentation.components.ExpressiveBackButton
import com.ivor.openstream.presentation.components.ExpressiveMotion
import com.ivor.openstream.presentation.components.MeltingArtwork
import com.ivor.openstream.presentation.components.PosterCard
import com.ivor.openstream.presentation.components.SeedTheme
import com.ivor.openstream.presentation.components.SkeletonBox
import com.ivor.openstream.presentation.components.TitlePreview
import com.ivor.openstream.presentation.components.TitlePreviews
import com.ivor.openstream.presentation.components.byWidth
import com.ivor.openstream.presentation.components.floating
import com.ivor.openstream.presentation.components.isCompactWidth
import com.ivor.openstream.presentation.components.onArtwork
import com.ivor.openstream.presentation.components.rememberTilt
import com.ivor.openstream.presentation.components.squish
import com.ivor.openstream.ui.theme.ArtworkBehindStatusBar

/** Space on both sides of the page's grid, which artwork and shelves reach across. */
internal val PageEdge = 16.dp

/** Reaches past the grid's side padding to both edges of the page. */
internal fun Modifier.edgeToEdge(edge: Dp = PageEdge): Modifier = layout { measurable, constraints ->
    val extra = edge.roundToPx() * 2
    val wide = constraints.maxWidth + extra
    val placeable = measurable.measure(constraints.copy(minWidth = wide, maxWidth = wide))
    layout(constraints.maxWidth, placeable.height) { placeable.place(-extra / 2, 0) }
}

/** How far the name of the page is through its entrance. It arrives once, not on every return to the page. */
@Composable
internal fun rememberEntrance(genre: BrowseGenre?): () -> Float {
    var arrived by rememberSaveable(genre) { mutableStateOf(false) }
    val still = ExpressiveMotion.reducedMotion()
    val progress = remember(genre) { Animatable(if (arrived || still) 1f else 0f) }
    LaunchedEffect(genre) {
        if (genre == null) return@LaunchedEffect
        // Leaving halfway through must not leave it to play again.
        arrived = true
        progress.animateTo(1f, tween(ENTRANCE_MS, delayMillis = 120, easing = LinearEasing))
    }
    return { progress.value }
}

/** The top of a genre's page: its biggest title of the moment, with the name of the genre across it. */
@Composable
internal fun GenreCover(
    genre: BrowseGenre,
    title: AnimeDto?,
    entrance: () -> Float,
    scrolled: () -> Float,
    onBack: () -> Unit,
    onOpen: (AnimeDto) -> Unit
) {
    val config = LocalConfiguration.current
    val compact = isCompactWidth
    val screen = config.screenHeightDp.dp
    val height = if (compact) minOf(screen * 0.56f, config.screenWidthDp.dp * 1.12f) else (screen * 0.56f).coerceIn(300.dp, 480.dp)
    val tilt = rememberTilt()
    ArtworkBehindStatusBar(true)
    SeedTheme(genre.seed) {
        Box(Modifier.edgeToEdge().fillMaxWidth().height(height)) {
            MeltingArtwork(Modifier.fillMaxSize(), meltFrom = 0.3f) {
                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.primaryContainer))
                AsyncImage(
                    model = TmdbImages.url(if (compact) "w780" else "w1280", title?.backdropPath),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    alignment = Alignment.TopCenter,
                    modifier = Modifier.fillMaxSize().graphicsLayer { translationY = scrolled() * 0.4f }.floating(tilt)
                )
            }
            ExpressiveBackButton(
                onClick = onBack,
                modifier = Modifier.statusBarsPadding().padding(start = PageEdge, top = 8.dp).size(48.dp)
            )
            Column(
                Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 20.dp, end = 20.dp, bottom = 20.dp)
                    .widthIn(max = 640.dp)
                    .fillMaxWidth()
            ) {
                val name = rememberGenreName(genre)
                if (name != null) {
                    GenreLettering(
                        name,
                        Modifier
                            .fillMaxWidth()
                            .height(byWidth(compact = 92.dp, medium = 120.dp))
                            .semantics { heading() },
                        onPicture = true,
                        entrance = genre.entrance,
                        progress = entrance
                    )
                } else {
                    Text(
                        text = stringResource(genre.labelRes),
                        style = MaterialTheme.typography.displayMedium,
                        fontWeight = FontWeight.Black,
                        color = onArtwork,
                        modifier = Modifier.semantics { heading() }
                    )
                }
                // Its place is kept while the title is being fetched, so the name never moves.
                Box(Modifier.padding(top = 14.dp).heightIn(min = 48.dp), contentAlignment = Alignment.CenterStart) {
                    if (title != null) CoverTitle(title) { onOpen(title) }
                }
            }
        }
    }
}

/** Says whose picture it is, and opens it. */
@Composable
private fun CoverTitle(title: AnimeDto, onOpen: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val open = stringResource(R.string.genre_open_cover, title.name)
    Surface(
        onClick = {
            TitlePreviews.remember(if (title.isMovie) "movie" else "tv", title.id, TitlePreview(title.name, title.posterPath, title.backdropPath))
            onOpen()
        },
        interactionSource = interaction,
        shape = CircleShape,
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        modifier = Modifier.squish(interaction).semantics { contentDescription = open }
    ) {
        Row(
            Modifier.heightIn(min = 48.dp).padding(start = 20.dp, end = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                title.name,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
            Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, modifier = Modifier.size(20.dp))
        }
    }
}

/** One corner of the genre in a row. [titles] is null while they are on their way. */
@Composable
internal fun GenreShelfRow(shelf: GenreShelf, titles: List<AnimeDto>?, onOpen: (AnimeDto) -> Unit) {
    val card = Modifier.width(byWidth(compact = 124.dp, medium = 144.dp))
    Column {
        SectionLabel(stringResource(shelf.labelRes))
        LazyRow(
            modifier = Modifier.edgeToEdge(),
            contentPadding = PaddingValues(horizontal = PageEdge),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            userScrollEnabled = titles != null
        ) {
            if (titles == null) {
                items(8) {
                    Column(card) {
                        SkeletonBox(modifier = Modifier.fillMaxWidth().aspectRatio(0.68f), shape = RoundedCornerShape(22.dp))
                        SkeletonBox(modifier = Modifier.padding(top = 10.dp, start = 6.dp).fillMaxWidth(0.8f).height(12.dp), shape = CircleShape)
                    }
                }
            } else {
                items(titles, key = { "${it.mediaType}:${it.id}" }) { title ->
                    PosterCard(
                        mediaType = if (title.isMovie) "movie" else "tv",
                        id = title.id,
                        title = title.name,
                        posterPath = title.posterPath,
                        backdropPath = title.backdropPath,
                        row = "shelf-${shelf.labelRes}",
                        onOpen = { onOpen(title) },
                        modifier = card
                    )
                }
            }
        }
    }
}
