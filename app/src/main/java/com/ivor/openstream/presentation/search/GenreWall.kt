package com.ivor.openstream.presentation.search

import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.ivor.openstream.data.images.TmdbImages
import com.ivor.openstream.data.remote.model.AnimeDto
import com.ivor.openstream.domain.model.BrowseGenre
import com.ivor.openstream.presentation.components.SeedTheme
import com.ivor.openstream.presentation.components.byWidth
import com.ivor.openstream.presentation.components.squish

/**
 * Every genre as a block of colour with a current title melting into it. The first is full width and
 * tall; the rest pair up, one wider than the other, taking turns. Each name is lettered in its own way.
 */
@Composable
internal fun GenreWall(art: Map<BrowseGenre, AnimeDto>, icon: (BrowseGenre) -> ImageVector, onGenre: (BrowseGenre) -> Unit) {
    val perRow = byWidth(compact = 2, medium = 3, expanded = 4)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        GenreTile(BrowseGenre.entries.first(), art, icon, onGenre, height = 148.dp, big = true, Modifier.fillMaxWidth())
        BrowseGenre.entries.drop(1).chunked(perRow).forEachIndexed { row, genres ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                genres.forEachIndexed { column, genre ->
                    val wide = genres.size == perRow && column == row % perRow
                    GenreTile(genre, art, icon, onGenre, height = 116.dp, big = false, Modifier.weight(if (wide) 1.25f else 1f))
                }
            }
        }
    }
}

@Composable
private fun GenreTile(
    genre: BrowseGenre,
    art: Map<BrowseGenre, AnimeDto>,
    icon: (BrowseGenre) -> ImageVector,
    onGenre: (BrowseGenre) -> Unit,
    height: Dp,
    big: Boolean,
    modifier: Modifier
) {
    val title = art[genre]
    val name = rememberGenreName(genre)
    val interaction = remember { MutableInteractionSource() }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    // Each genre keeps a colour of its own. Posters are so often red that the wall would be too.
    SeedTheme(genre.seed) {
        val scheme = MaterialTheme.colorScheme
        val container = scheme.primaryContainer
        val content = scheme.onPrimaryContainer
        Surface(
            onClick = { onGenre(genre) },
            interactionSource = interaction,
            shape = RoundedCornerShape(if (big) 40.dp else 30.dp),
            color = container,
            contentColor = content,
            modifier = modifier.height(height).squish(interaction, 0.96f)
        ) {
            Box(Modifier.fillMaxSize()) {
                if (title?.backdropPath != null) {
                    AsyncImage(
                        model = TmdbImages.url(if (big) "w780" else "w500", title.backdropPath),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .fillMaxHeight()
                            .fillMaxWidth(0.82f)
                            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                            .drawWithContent {
                                drawContent()
                                val fade = arrayOf(0f to Color.Transparent, 0.75f to Color.Black)
                                drawRect(
                                    if (rtl) Brush.horizontalGradient(*fade, startX = size.width, endX = 0f) else Brush.horizontalGradient(*fade),
                                    blendMode = BlendMode.DstIn
                                )
                            }
                    )
                    // The name sits on this corner; it stays readable over any picture.
                    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.35f to Color.Transparent, 1f to container.copy(alpha = 0.88f))))
                }
                if (name != null) {
                    GenreLettering(
                        name,
                        Modifier
                            .align(Alignment.BottomStart)
                            .padding(horizontal = 16.dp, vertical = 14.dp)
                            .fillMaxWidth()
                            .height(if (big) 66.dp else 48.dp)
                    )
                } else {
                    Icon(icon(genre), contentDescription = null, modifier = Modifier.padding(16.dp).size(if (big) 30.dp else 24.dp))
                    Text(
                        text = stringResource(genre.labelRes),
                        style = if (big) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Black,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.align(Alignment.BottomStart).padding(horizontal = 16.dp, vertical = 12.dp)
                    )
                }
            }
        }
    }
}

/** Only the hue is used; the theme decides how light or dark it is. Neighbours on the wall are far apart. */
internal val BrowseGenre.seed: Color
    get() = when (this) {
        BrowseGenre.ANIME -> Color(0xFF9C4DE0)
        BrowseGenre.ACTION -> Color(0xFFE8590C)
        BrowseGenre.COMEDY -> Color(0xFFE0B000)
        BrowseGenre.DRAMA -> Color(0xFF4C6FE8)
        BrowseGenre.SCI_FI -> Color(0xFF00A5C4)
        BrowseGenre.ROMANCE -> Color(0xFFE64980)
        BrowseGenre.HORROR -> Color(0xFF2F9E44)
        BrowseGenre.MYSTERY -> Color(0xFF6741D9)
        BrowseGenre.CRIME -> Color(0xFFB08020)
        BrowseGenre.THRILLER -> Color(0xFFE03131)
        BrowseGenre.ANIMATION -> Color(0xFF74B816)
        BrowseGenre.FAMILY -> Color(0xFF1C8FE0)
        BrowseGenre.DOCUMENTARY -> Color(0xFF12A594)
    }
