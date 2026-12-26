package com.ivor.openstream.presentation.search

import androidx.annotation.FontRes
import androidx.compose.foundation.layout.Spacer
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.content.res.ResourcesCompat
import com.ivor.openstream.R
import com.ivor.openstream.domain.model.BrowseGenre
import com.ivor.openstream.presentation.components.Lettering
import com.ivor.openstream.presentation.components.lit

/** The outlines of a genre's name: on one line, and on two when it has more than one word. */
internal class GenreName(val text: String, val layouts: List<List<Path>>)

/**
 * The name of [genre] in lettering of its own, like the title of a film of that kind. Null when its
 * font has not got the letters for this language, and the name has to be written plainly.
 */
@Composable
internal fun rememberGenreName(genre: BrowseGenre): GenreName? {
    val context = LocalContext.current
    val text = stringResource(genre.labelRes)
    return remember(genre, text) {
        val lettering = runCatching { ResourcesCompat.getFont(context, genre.font) }.getOrNull()?.let(::Lettering)
        if (lettering == null || !lettering.canWrite(text)) return@remember null
        val breaks = text.indices.filter { text[it] == ' ' }.map { listOf(text.take(it), text.drop(it + 1)) }
        GenreName(text, (listOf(listOf(text)) + breaks).map { lines -> lines.map(lettering::outline) })
    }
}

/**
 * Writes [name] as large as this space allows, on the line at its foot, in the colours of the theme's
 * seed. [onPicture] keeps it light on a light page too, where artwork has a dark foot. With an
 * [entrance] it is drawn as far as [progress] has come.
 */
@Composable
internal fun GenreLettering(
    name: GenreName,
    modifier: Modifier = Modifier,
    onPicture: Boolean = false,
    entrance: GenreEntrance? = null,
    progress: () -> Float = { 1f }
) {
    val scheme = MaterialTheme.colorScheme
    val dark = onPicture || scheme.background.luminance() < 0.5f
    val top = scheme.primary.lit(if (dark) 0.92f else 0.26f)
    val foot = scheme.primary.lit(if (dark) 0.68f else 0.42f)
    Spacer(
        modifier
            .semantics { contentDescription = name.text }
            .drawWithCache {
                val gap = 5.dp.toPx()
                val best = name.layouts.map { Fitted(it, size.width, size.height, gap) }.maxBy { it.scale }
                val rtl = layoutDirection == LayoutDirection.Rtl
                val brush = Brush.verticalGradient(listOf(top, foot), startY = size.height - best.height, endY = size.height)
                // One path for the whole name, so the colours run through both lines.
                val whole = Path()
                var line = size.height
                best.lines.asReversed().forEach { (path, bounds) ->
                    val left = if (rtl) size.width - bounds.width * best.scale else 0f
                    whole.addPath(path.scaled(best.scale, bounds), Offset(left, line - bounds.height * best.scale))
                    line -= bounds.height * best.scale + gap
                }
                val word = whole.getBounds()
                onDrawBehind {
                    if (entrance == null) return@onDrawBehind drawPath(whole, brush)
                    arrive(entrance, progress(), word) { alpha, color ->
                        if (color == null) drawPath(whole, brush, alpha) else drawPath(whole, color, alpha)
                    }
                }
            }
    )
}

private class Fitted(paths: List<Path>, width: Float, height: Float, gap: Float) {
    val lines = paths.map { it to it.getBounds() }
    private val gaps = gap * (lines.size - 1)
    private val tall = lines.sumOf { (_, bounds) -> bounds.height.toDouble() }.toFloat()
    val scale = minOf(width / lines.maxOf { (_, bounds) -> bounds.width }, (height - gaps) / tall).coerceAtLeast(0f)
    val height = tall * scale + gaps
}

/** A copy at [scale] with its top left corner at nought. */
private fun Path.scaled(scale: Float, bounds: Rect): Path = Path().also {
    it.addPath(this)
    it.transform(Matrix().apply {
        scale(scale, scale)
        translate(-bounds.left, -bounds.top)
    })
}

/**
 * Display fonts cut down to the letters in this genre's name in the languages the app speaks
 * (licences in assets/licenses). A new translation may need letters added to them.
 */
private val BrowseGenre.font: Int
    @FontRes get() = when (this) {
        BrowseGenre.ANIME -> R.font.genre_anime
        BrowseGenre.ACTION -> R.font.genre_action
        BrowseGenre.COMEDY -> R.font.genre_comedy
        BrowseGenre.DRAMA -> R.font.genre_drama
        BrowseGenre.SCI_FI -> R.font.genre_scifi_fantasy
        BrowseGenre.ROMANCE -> R.font.genre_romance
        BrowseGenre.HORROR -> R.font.genre_horror
        BrowseGenre.MYSTERY -> R.font.genre_mystery
        BrowseGenre.CRIME -> R.font.genre_crime
        BrowseGenre.THRILLER -> R.font.genre_thriller
        BrowseGenre.ANIMATION -> R.font.genre_animation
        BrowseGenre.FAMILY -> R.font.genre_family
        BrowseGenre.DOCUMENTARY -> R.font.genre_documentary
    }
