package com.ivor.openstream.presentation.details

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.ivor.openstream.R
import com.ivor.openstream.data.images.TmdbImages
import com.ivor.openstream.data.remote.model.AnimeDetailsDto
import com.ivor.openstream.data.repository.TitleArt
import com.ivor.openstream.domain.model.BrowseGenre
import com.ivor.openstream.presentation.components.ExpressiveMotion
import com.ivor.openstream.presentation.components.MeltingArtwork
import com.ivor.openstream.presentation.components.TitleLogo
import com.ivor.openstream.presentation.components.floating
import com.ivor.openstream.presentation.components.onArtwork
import com.ivor.openstream.presentation.components.rememberTilt
import com.ivor.openstream.presentation.components.overSharedArtwork
import com.ivor.openstream.presentation.components.SharedArtwork
import com.ivor.openstream.presentation.components.rememberTravellingShape
import com.ivor.openstream.presentation.components.sharedArtwork
import com.ivor.openstream.ui.theme.ExpressiveShapes
import java.util.Locale

/** Leaves the Play button and the actions on the first screen of a phone. */
internal val detailsHeroHeight: Dp
    @Composable get() {
        val config = LocalConfiguration.current
        val height = config.screenHeightDp.dp
        return if (config.screenWidthDp < 600) minOf(height * 0.64f, config.screenWidthDp.dp * 1.5f) else (height * 0.62f).coerceIn(320.dp, 580.dp)
    }

/**
 * The artwork with the title in its own lettering. It needs only what the tapped card knew, so it is
 * on screen from the first frame; [details] fills in the facts when they arrive.
 */
@Composable
internal fun DetailsHero(
    name: String,
    posterPath: String?,
    backdropPath: String?,
    art: TitleArt?,
    details: AnimeDetailsDto?,
    isMovie: Boolean,
    artwork: SharedArtwork?,
    toCard: Boolean,
    wide: Boolean,
    scrolled: () -> Float
) {
    val tilt = rememberTilt()
    val travelling = if (toCard) rememberTravellingShape(artwork) else RectangleShape
    Box(Modifier.fillMaxWidth().height(detailsHeroHeight)) {
        MeltingArtwork(
            modifier = Modifier.fillMaxSize().sharedArtwork(artwork, travelling),
            meltFrom = if (wide) 0.3f else 0.46f
        ) {
            val drift = Modifier.fillMaxSize().graphicsLayer { translationY = scrolled() * 0.4f }.floating(tilt)
            // The picture from the card is already in memory; the large one fades in over it.
            AsyncImage(
                model = TmdbImages.url("w342", posterPath ?: backdropPath),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                alignment = Alignment.TopCenter,
                modifier = drift
            )
            val large = if (wide) backdropPath ?: posterPath else art?.let { it.cleanPosterPath ?: posterPath ?: backdropPath }
            if (large != null) {
                AsyncImage(
                    model = TmdbImages.url(if (wide) "w1280" else "w780", large),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    alignment = Alignment.TopCenter,
                    modifier = drift
                )
            }
        }
        Column(
            horizontalAlignment = if (wide) Alignment.Start else Alignment.CenterHorizontally,
            modifier = Modifier
                .align(if (wide) Alignment.BottomStart else Alignment.BottomCenter)
                .padding(start = 20.dp, end = 20.dp, bottom = 16.dp)
                .widthIn(max = 520.dp)
                .overSharedArtwork(artwork)
        ) {
            TitleLogo(name = name, art = art, centered = !wide)
            if (details != null) {
                DetailsFacts(details, isMovie, Modifier.padding(top = 14.dp))
                details.tagline?.takeIf { it.isNotBlank() }?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodyLarge,
                        color = onArtwork.copy(alpha = 0.82f),
                        textAlign = if (wide) TextAlign.Start else TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                }
            } else {
                // Holds the line's place, so the logo doesn't jump when the facts land.
                Text("", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 14.dp))
            }
        }
    }
}

/** "8.4 · 2024 · 3 seasons · New episodes coming". */
@Composable
private fun DetailsFacts(details: AnimeDetailsDto, isMovie: Boolean, modifier: Modifier = Modifier) {
    val parts = buildList {
        details.date.take(4).takeIf { it.length == 4 }?.let(::add)
        if (isMovie) {
            details.runtime?.takeIf { it > 0 }?.let { add(formatRuntime(it)) }
        } else {
            details.numberOfSeasons?.takeIf { it > 0 }?.let {
                add(if (it == 1) stringResource(R.string.season_count_one) else stringResource(R.string.season_count_other, it))
            }
            details.friendlyStatus()?.let { add(it) }
        }
    }
    val rating = details.voteAverage.takeIf { it > 0 }?.let { String.format(Locale.getDefault(), "%.1f", it) }
    val spoken = listOfNotNull(rating?.let { stringResource(R.string.cd_rated_format, it) }).plus(parts).joinToString(". ")
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.semantics(mergeDescendants = true) { contentDescription = spoken }
    ) {
        if (rating != null) {
            Icon(Icons.Default.Star, contentDescription = null, tint = onArtwork, modifier = Modifier.size(16.dp))
            Text(
                " $rating" + if (parts.isEmpty()) "" else "  ·  ",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = onArtwork
            )
        }
        Text(
            parts.joinToString("  ·  "),
            style = MaterialTheme.typography.labelLarge,
            color = onArtwork.copy(alpha = 0.88f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/** What TMDB's status means to someone deciding whether to start a series. */
@Composable
internal fun AnimeDetailsDto.friendlyStatus(): String? = when (status) {
    "Returning Series", "In Production", "Planned", "Pilot" -> stringResource(R.string.series_going)
    "Ended" -> stringResource(R.string.series_finished)
    "Canceled" -> stringResource(R.string.status_cancelled)
    else -> null
}

/** What it is about. A tap anywhere on the text opens the rest. */
@Composable
internal fun Overview(text: String, modifier: Modifier = Modifier, collapsedLines: Int = 4) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    var cut by remember { mutableStateOf(false) }
    val label = stringResource(if (expanded) R.string.action_show_less else R.string.action_read_more)
    Column(
        modifier = modifier
            .clickable(
                enabled = cut || expanded,
                interactionSource = null,
                indication = null,
                onClickLabel = label
            ) { expanded = !expanded }
            .animateContentSize(ExpressiveMotion.finiteSizeSpec())
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyLarge,
            maxLines = if (expanded) Int.MAX_VALUE else collapsedLines,
            overflow = TextOverflow.Ellipsis,
            onTextLayout = { if (!expanded) cut = it.hasVisualOverflow }
        )
        if (cut || expanded) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(top = 6.dp, bottom = 6.dp)
            )
        }
    }
}

/** Genres and the people behind it, each leading somewhere. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TitleLinks(
    details: AnimeDetailsDto,
    onOpenGenre: (BrowseGenre) -> Unit,
    onOpenPerson: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val genres = details.genres.orEmpty()
        .mapNotNull { dto -> BrowseGenre.entries.firstOrNull { !it.isAnime && (it.movieGenreId == dto.id || it.tvGenreId == dto.id) }?.let { it to dto.name } }
        .distinctBy { it.first }
    val makers = details.makers
    if (genres.isEmpty() && makers.isEmpty()) return
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = modifier) {
        genres.forEach { (genre, name) ->
            AssistChip(onClick = { onOpenGenre(genre) }, label = { Text(name) }, shape = ExpressiveShapes.large)
        }
        makers.take(2).forEach { person ->
            AssistChip(
                onClick = { onOpenPerson(person.id) },
                label = { Text(stringResource(R.string.details_by, person.name), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                shape = ExpressiveShapes.large
            )
        }
    }
}

/** Back and share, floating over the artwork; a solid bar with the name once it has scrolled away. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun DetailsTopBar(title: String, shown: () -> Float, onBack: () -> Unit, onShare: (() -> Unit)?, modifier: Modifier = Modifier) {
    val bar = MaterialTheme.colorScheme.surfaceContainer
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .drawBehind { drawRect(bar, alpha = shown()) }
            .statusBarsPadding()
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        BarButton(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.cd_back), onBack)
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.ExtraBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 12.dp)
                .graphicsLayer {
                    alpha = shown()
                    translationY = (1f - shown()) * 16.dp.toPx()
                }
        )
        if (onShare != null) BarButton(Icons.Default.Share, stringResource(R.string.cd_share), onShare)
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun BarButton(icon: ImageVector, label: String, onClick: () -> Unit) {
    FilledTonalIconButton(
        onClick = onClick,
        shapes = IconButtonDefaults.shapes(),
        colors = IconButtonDefaults.filledTonalIconButtonColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.82f),
            contentColor = MaterialTheme.colorScheme.onSurface
        ),
        modifier = Modifier.size(48.dp)
    ) {
        Icon(icon, contentDescription = label)
    }
}
