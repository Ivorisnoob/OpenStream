package com.ivor.openstream.presentation.components

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.ivor.openstream.data.images.ArtworkColors
import com.ivor.openstream.data.images.TmdbImages
import com.ivor.openstream.data.repository.TitleArt
import kotlin.math.sqrt
import kotlinx.coroutines.delay

/** True while the page behind is dark, whichever scheme it wears. */
val isDarkPage: Boolean
    @Composable get() = MaterialTheme.colorScheme.background.luminance() < 0.5f

/**
 * Full-width artwork with room for a title at its foot. On a dark page the picture melts into
 * whatever colour is behind it. A light page can't take a white logo, so there the picture keeps a
 * dark foot and ends in a rounded edge instead.
 */
@Composable
fun MeltingArtwork(modifier: Modifier = Modifier, meltFrom: Float = 0.5f, content: @Composable BoxScope.() -> Unit) {
    val dark = isDarkPage
    val scrim = MaterialTheme.colorScheme.scrim
    Box(
        modifier = modifier
            .then(
                if (dark) {
                    Modifier
                        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                        .drawWithContent {
                            drawContent()
                            drawRect(
                                Brush.verticalGradient(meltFrom to Color.Black, 0.97f to Color.Transparent),
                                blendMode = BlendMode.DstIn
                            )
                        }
                } else {
                    Modifier
                        .clip(RoundedCornerShape(bottomStart = 40.dp, bottomEnd = 40.dp))
                        .drawWithContent {
                            drawContent()
                            drawRect(Brush.verticalGradient(meltFrom to Color.Transparent, 1f to scrim.copy(alpha = 0.86f)))
                        }
                }
            )
    ) {
        content()
        // Keeps the clock and the buttons at the top readable over a bright picture.
        Box(
            Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(0f to scrim.copy(alpha = 0.5f), 0.2f to Color.Transparent))
        )
    }
}

/** What text laid over a [MeltingArtwork] should be drawn in. */
val onArtwork: Color
    @Composable get() = if (isDarkPage) MaterialTheme.colorScheme.onBackground else Color.White

/**
 * The title in its own lettering, as on the poster. Wide and tall logos are given the same area, so
 * neither looks shrunken. [art] is null while it is still being fetched; the plain name steps in when
 * there is no logo, or when one takes too long.
 */
@Composable
fun TitleLogo(
    name: String,
    art: TitleArt?,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.displaySmall,
    maxWidth: Dp = 300.dp,
    centered: Boolean = true
) {
    val context = LocalContext.current
    var waited by remember(name) { mutableStateOf(false) }
    LaunchedEffect(name) {
        delay(900)
        waited = true
    }
    val logo = TmdbImages.url("w500", art?.logoPath)
    var failed by remember(logo) { mutableStateOf(false) }
    var isDark by remember(logo) { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(logo) { if (logo != null) isDark = ArtworkColors.isDarkLogo(context, logo) }
    val showLogo = logo != null && !failed && isDark != null
    val showName = !showLogo && (waited || failed || (art != null && logo == null))
    val alignment = if (centered) Alignment.BottomCenter else Alignment.BottomStart

    Crossfade(
        targetState = if (showLogo) 2 else if (showName) 1 else 0,
        animationSpec = ExpressiveMotion.finiteEffectsSpec(),
        label = "Title",
        modifier = modifier
            .heightIn(min = 72.dp)
            .semantics(mergeDescendants = true) {
                contentDescription = name
                heading()
            }
    ) { shown ->
        Box(contentAlignment = alignment, modifier = Modifier.fillMaxWidth()) {
            when (shown) {
                2 -> {
                    val aspect = art?.logoAspect?.coerceIn(0.4f, 12f) ?: 1f
                    val idealHeight = sqrt(LOGO_AREA / aspect)
                    val width = (idealHeight * aspect).coerceAtMost(maxWidth.value)
                    val height = (width / aspect).coerceAtMost(136f)
                    AsyncImage(
                        model = logo,
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        alignment = if (centered) Alignment.Center else Alignment.CenterStart,
                        colorFilter = if (isDark == true) ColorFilter.tint(Color.White) else null,
                        onError = { failed = true },
                        modifier = Modifier.size((height * aspect).dp, height.dp)
                    )
                }
                1 -> Text(
                    text = name,
                    style = style,
                    fontWeight = FontWeight.Black,
                    color = onArtwork,
                    textAlign = if (centered) TextAlign.Center else TextAlign.Start,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/** Square dp every logo fills. */
private const val LOGO_AREA = 21_000f
