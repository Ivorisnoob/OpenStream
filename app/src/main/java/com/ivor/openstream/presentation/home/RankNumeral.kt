package com.ivor.openstream.presentation.home

import android.graphics.Typeface
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.res.ResourcesCompat
import com.ivor.openstream.R
import com.ivor.openstream.presentation.components.ExpressiveMotion
import com.ivor.openstream.presentation.components.Lettering
import com.ivor.openstream.presentation.components.lit
import com.ivor.openstream.presentation.components.rememberArtworkSeed

/** The outline of a number, with its top left corner at nought. */
internal class Numeral(val outline: Path, val width: Dp, val height: Dp)

/**
 * [number] in the lettering of old film posters (Shrikhand, trimmed to its digits; licence in
 * assets/licenses). Every number stands on the same line and is as tall as a nought of [height].
 */
@Composable
internal fun rememberNumeral(number: Int, height: Dp): Numeral {
    val context = LocalContext.current
    val density = LocalDensity.current
    return remember(number, height, density) {
        val lettering = Lettering(runCatching { ResourcesCompat.getFont(context, R.font.numerals) }.getOrNull() ?: Typeface.DEFAULT_BOLD)
        with(density) {
            val scale = height.toPx() / lettering.outline("0").getBounds().height
            val path = lettering.outline("$number").apply { transform(Matrix().apply { scale(scale, scale) }) }
            val bounds = path.getBounds()
            path.translate(-bounds.topLeft)
            Numeral(path, bounds.width.toDp(), bounds.height.toDp())
        }
    }
}

/**
 * Draws [numeral] like a sticker cut out around its edge, in the colours of the artwork at
 * [artwork]. The edge is cut from whatever lies under it, so the parent needs a layer of its own.
 * While the poster is [travelling] the number is drawn above the whole page, where a cut would go right
 * through it; the edge is then painted in the page's colour.
 */
@Composable
internal fun RankNumeral(numeral: Numeral, artwork: String?, travelling: () -> Boolean, modifier: Modifier = Modifier) {
    val seed = rememberArtworkSeed(artwork) ?: MaterialTheme.colorScheme.primary
    val page = MaterialTheme.colorScheme.background
    val dark = page.luminance() < 0.5f
    val top by animateColorAsState(seed.lit(if (dark) 0.84f else 0.46f), ExpressiveMotion.effectsSpec(), label = "Numeral top")
    val foot by animateColorAsState(seed.lit(if (dark) 0.52f else 0.28f), ExpressiveMotion.effectsSpec(), label = "Numeral foot")
    Canvas(modifier.size(numeral.width, numeral.height)) {
        val flying = travelling()
        drawPath(
            path = numeral.outline,
            color = if (flying) page else Color.Black,
            style = Stroke(width = 11.dp.toPx(), join = StrokeJoin.Round),
            blendMode = if (flying) BlendMode.SrcOver else BlendMode.Clear
        )
        drawPath(numeral.outline, Brush.verticalGradient(listOf(top, foot)))
    }
}
