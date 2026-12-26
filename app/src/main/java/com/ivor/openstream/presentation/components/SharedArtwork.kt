package com.ivor.openstream.presentation.components

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Shape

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
 * Lets a poster travel between a card and its title page. [origin] names the card; null leaves the
 * picture alone, as does "Remove animations".
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun Modifier.sharedArtwork(origin: String?, shape: Shape): Modifier {
    val shared = LocalSharedTransition.current ?: return this
    val screen = LocalScreenTransition.current ?: return this
    if (origin == null || ExpressiveMotion.reducedMotion()) return this
    val spec: FiniteAnimationSpec<Rect> = spring(dampingRatio = 0.86f, stiffness = 420f)
    return with(shared) {
        this@sharedArtwork.sharedElement(
            sharedContentState = rememberSharedContentState("artwork/$origin"),
            animatedVisibilityScope = screen,
            boundsTransform = { _, _ -> spec },
            clipInOverlayDuringTransition = OverlayClip(shape)
        )
    }
}
