package com.ivor.openstream.presentation.components

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

/** What a card already knows about a title, so its page has something to show before TMDB answers. */
data class TitlePreview(
    val title: String,
    val posterPath: String?,
    val backdropPath: String? = null,
    /** Which card was tapped: the same title can sit in several rows at once. */
    val origin: String? = null
)

/** The titles opened lately, by "type:id". In memory only: it is a head start, never the truth. */
object TitlePreviews {
    private const val MAX = 60
    private val entries = object : LinkedHashMap<String, TitlePreview>(MAX, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, TitlePreview>?) = size > MAX
    }

    @Synchronized
    fun remember(mediaType: String, id: Int, preview: TitlePreview) {
        entries["$mediaType:$id"] = preview
    }

    @Synchronized
    fun find(mediaType: String, id: Int): TitlePreview? = entries["$mediaType:$id"]
}

@OptIn(ExperimentalSharedTransitionApi::class)
val LocalSharedTransition = compositionLocalOf<SharedTransitionScope?> { null }

/** The screen's own enter and exit, which a shared poster travels along with. */
val LocalScreenTransition = compositionLocalOf<AnimatedVisibilityScope?> { null }

/**
 * A picture that travels between a card and its title page. The two ends rarely show the same one: the
 * card has the printed poster, the page a clean one under the title's logo. So one fades into the other
 * on the way, instead of the first frame swapping them.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Stable
class SharedArtwork internal constructor(
    internal val shared: SharedTransitionScope,
    internal val screen: AnimatedVisibilityScope,
    internal val state: SharedTransitionScope.SharedContentState
) {
    /** On its way between a card and a page, and so drawn above both. */
    internal val travelling: Boolean get() = shared.isTransitionActive && state.isMatchFound
}

/** Names a card's picture: which [row] it is in, and its title. */
fun artworkOrigin(row: String, mediaType: String, id: Int): String = "$row/$mediaType:$id"

/** [origin] names the card. Null leaves the picture alone, as does "Remove animations". */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun rememberSharedArtwork(origin: String?): SharedArtwork? {
    val shared = LocalSharedTransition.current ?: return null
    val screen = LocalScreenTransition.current ?: return null
    if (origin == null || ExpressiveMotion.reducedMotion()) return null
    val state = with(shared) { rememberSharedContentState("artwork/$origin") }
    return remember(shared, screen, state) { SharedArtwork(shared, screen, state) }
}

/** The picture itself. [shape] is what it is cut to while it travels. */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun Modifier.sharedArtwork(artwork: SharedArtwork?, shape: Shape): Modifier {
    if (artwork == null) return this
    val spec: FiniteAnimationSpec<Rect> = spring(dampingRatio = 0.86f, stiffness = 420f)
    val arriving = artwork.screen.transition.targetState == EnterExitState.Visible
    return with(artwork.shared) {
        this@sharedArtwork.sharedBounds(
            sharedContentState = artwork.state,
            animatedVisibilityScope = artwork.screen,
            // The new picture comes up over the old one, which only goes once it is covered: fading both
            // at the same time would let the page show through.
            enter = fadeIn(tween(BLEND_MS, easing = LinearEasing)),
            exit = fadeOut(tween(BLEND_MS / 2, delayMillis = BLEND_MS, easing = LinearEasing)),
            boundsTransform = { _, _ -> spec },
            resizeMode = SharedTransitionScope.ResizeMode.RemeasureToBounds,
            zIndexInOverlay = if (arriving) 1f else 0f,
            clipInOverlayDuringTransition = OverlayClip(shape)
        )
    }
}

/**
 * What lies on the picture. A travelling picture is drawn above both pages, so this is lifted above it
 * and fades, where it would otherwise be gone in one frame.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun Modifier.overSharedArtwork(artwork: SharedArtwork?): Modifier {
    if (artwork == null) return this
    val shown = artwork.screen.transition.animateFloat(
        transitionSpec = {
            if (targetState == EnterExitState.Visible) tween(BLEND_MS, delayMillis = BLEND_MS / 2, easing = LinearEasing)
            else tween(BLEND_MS / 2, easing = LinearEasing)
        },
        label = "Over the artwork"
    ) { state -> if (state == EnterExitState.Visible) 1f else 0f }
    return with(artwork.shared) {
        this@overSharedArtwork
            .renderInSharedTransitionScopeOverlay(
                zIndexInOverlay = 2f,
                renderInOverlay = { artwork.travelling }
            )
            .graphicsLayer { alpha = if (artwork.state.isMatchFound) shown.value else 1f }
    }
}

/** Square at rest and as round as a card on the way, for a page's picture that lands on one. */
@Composable
fun rememberTravellingShape(artwork: SharedArtwork?, corner: Dp = 22.dp): Shape {
    val round = artwork?.screen?.transition?.animateFloat(
        transitionSpec = { tween(BLEND_MS, easing = LinearEasing) },
        label = "Travelling corners"
    ) { state -> if (state == EnterExitState.Visible) 0f else 1f } ?: return RectangleShape
    return remember(round, corner) {
        object : Shape {
            override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
                RoundedCornerShape(corner * round.value).createOutline(size, layoutDirection, density)
        }
    }
}

private const val BLEND_MS = 200 // md.sys.motion.duration.short4
