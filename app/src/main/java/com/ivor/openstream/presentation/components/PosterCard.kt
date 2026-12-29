package com.ivor.openstream.presentation.components

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.ivor.openstream.R
import com.ivor.openstream.data.images.TmdbImages

/** Gives a little under the finger, the way a soft button does. */
@Composable
fun Modifier.squish(interaction: InteractionSource, amount: Float = 0.955f): Modifier {
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) amount else 1f, ExpressiveMotion.spatialSpec(), label = "Press")
    return graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/**
 * A poster that opens a title. It squeezes when pressed, its corners soften, and the picture itself
 * travels to the title page. [row] names where the card sits, since a title can be in many rows.
 * What lies on the poster goes in [overlay], or, from outside the card, uses the same [artwork].
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PosterCard(
    mediaType: String,
    id: Int,
    title: String,
    posterPath: String?,
    row: String,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
    backdropPath: String? = null,
    showTitle: Boolean = true,
    onLongPress: (() -> Unit)? = null,
    artwork: SharedArtwork? = rememberSharedArtwork(artworkOrigin(row, mediaType, id)),
    overlay: (@Composable BoxScope.() -> Unit)? = null
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val haptics = LocalHapticFeedback.current
    val corner by animateDpAsState(if (pressed) 32.dp else 22.dp, ExpressiveMotion.spatialSpec(), label = "Poster corner")
    val shape = RoundedCornerShape(corner.coerceAtLeast(0.dp))
    Column(
        modifier = modifier
            .squish(interaction)
            .combinedClickable(
                interactionSource = interaction,
                indication = null,
                onClickLabel = stringResource(R.string.misc_open_title, title),
                onLongClickLabel = onLongPress?.let { stringResource(R.string.misc_more_options) },
                onLongClick = onLongPress?.let {
                    {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        it()
                    }
                },
                onClick = {
                    TitlePreviews.remember(mediaType, id, TitlePreview(title, posterPath, backdropPath, artworkOrigin(row, mediaType, id)))
                    onOpen()
                }
            )
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(0.68f)
        ) {
            Box(
                Modifier
                    .fillMaxSize()
                    .sharedArtwork(artwork, shape)
                    .clip(shape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                contentAlignment = Alignment.Center
            ) {
                if (posterPath == null) {
                    Icon(
                        Icons.Default.Movie,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(32.dp)
                    )
                }
                AsyncImage(
                    model = TmdbImages.url("w342", posterPath),
                    // The name is written underneath, or read from here when it is not.
                    contentDescription = title.takeIf { !showTitle },
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
            if (overlay != null) Box(Modifier.fillMaxSize().overSharedArtwork(artwork), content = overlay)
        }
        if (showTitle) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                minLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 8.dp, start = 6.dp, end = 6.dp)
            )
        }
    }
}

/** The name of a shelf. With [onMore] the whole line opens the full list. */
@Composable
fun ShelfHeader(
    title: String,
    modifier: Modifier = Modifier,
    detail: String? = null,
    horizontal: Dp = 20.dp,
    top: Dp = 32.dp,
    onMore: (() -> Unit)? = null
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val nudge by animateDpAsState(if (pressed) 6.dp else 0.dp, ExpressiveMotion.spatialSpec(), label = "Shelf arrow")
    val seeAll = stringResource(R.string.shelf_see_all, title)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier
            .fillMaxWidth()
            .padding(top = top - 4.dp, bottom = 8.dp)
            .then(
                if (onMore != null) {
                    Modifier.clickable(interactionSource = interaction, indication = null, onClickLabel = seeAll, onClick = onMore)
                } else {
                    Modifier
                }
            )
            .heightIn(min = 48.dp)
            .padding(PaddingValues(horizontal = horizontal))
            .semantics { heading() }
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.ExtraBold,
                color = MaterialTheme.colorScheme.onBackground
            )
            if (detail != null) {
                Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (onMore != null) {
            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.secondaryContainer, contentColor = MaterialTheme.colorScheme.onSecondaryContainer) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowForward,
                    contentDescription = null,
                    modifier = Modifier
                        .padding(horizontal = 12.dp, vertical = 7.dp)
                        .graphicsLayer { translationX = nudge.toPx() }
                        .size(18.dp)
                )
            }
        }
    }
}
