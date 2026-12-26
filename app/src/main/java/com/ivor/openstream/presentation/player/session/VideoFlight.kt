package com.ivor.openstream.presentation.player.session

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.neverEqualPolicy
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp

/**
 * Carries the playing video from the player page into its place in the dock.
 *
 * The page's own exit drives it ([CarryVideoAway]), so the back button, a swipe down and a back
 * gesture are the same motion, and a gesture that is let go of half way runs it backwards. The page
 * fades, the dock rises, and the live picture travels above both ([VideoFlightOverlay]). The mini
 * player takes the stream over only once the picture has [landed] on it: one player can draw into
 * one view at a time, and until the new view has a frame the old picture still covers it.
 */
@Stable
class VideoFlight internal constructor(internal val layer: GraphicsLayer) {
    private var source by mutableStateOf<State<Float>?>(null)

    /** Whether there is a picture to carry. Without one the page drops off the bottom instead. */
    var carries by mutableStateOf(false)
        internal set

    /** The player is the page the app is on, which it still is while a back gesture is held. */
    internal var onPlayer by mutableStateOf(false)

    /** 0 while the player is a page, 1 once the video lies in the dock. */
    val progress: Float
        get() = FlightEasing.transform(((source?.value ?: 0f) / LANDS_AT).coerceIn(0f, 1f))

    val active: Boolean by derivedStateOf { carries && progress > 0f }

    /** The picture is where the mini player shows it, so that may take the stream over. */
    var landed by mutableStateOf(false)
        internal set

    /** The dock came up with a flight, and stays down if that flight is called off. */
    internal var liftsDock by mutableStateOf(false)

    /** The size the picture is drawn at inside the player, which leaves out the black bars. */
    var pictureSize: () -> Size? = { null }

    // Never equal: the same coordinates object comes back with a new place in it.
    internal var slot by mutableStateOf<LayoutCoordinates?>(null, neverEqualPolicy())
    internal var video: LayoutCoordinates? = null
    internal var overlay: LayoutCoordinates? = null
    internal var dockFrame: LayoutCoordinates? = null
    internal var dock: LayoutCoordinates? = null

    internal fun follow(progress: State<Float>) {
        source = progress
    }

    internal fun leave(progress: State<Float>) {
        // The next episode's page may have taken over by now.
        if (source !== progress) return
        if (carries && !onPlayer) landed = true
        source = null
        liftsDock = false
        pictureSize = { null }
    }

    /** How far below its place the dock is, as a share of the way. */
    internal val dockDrop: Float
        get() = when {
            active -> 1f - progress
            onPlayer && liftsDock -> 1f
            else -> 0f
        }

    /** Where the video goes: its place in the dock once the dock has stopped rising. */
    private fun destination(root: LayoutCoordinates): Rect? {
        val slot = slot?.takeIf { it.isAttached } ?: return null
        val frame = dockFrame?.takeIf { it.isAttached } ?: return null
        val dock = dock?.takeIf { it.isAttached } ?: return null
        return dock.localBoundingBoxOf(slot, clipBounds = false).translate(root.localPositionOf(frame, Offset.Zero))
    }

    internal fun draw(scope: DrawScope) = with(scope) {
        if (!active) return@with
        val root = overlay?.takeIf { it.isAttached } ?: return@with
        val from = video?.takeIf { it.isAttached }?.let { root.localBoundingBoxOf(it, clipBounds = false) } ?: return@with
        if (from.width <= 0f || from.height <= 0f) return@with
        // The dock needs a frame to be laid out; until then the video waits where it is.
        val to = destination(root) ?: from
        val at = progress
        val picture = pictureSize()?.takeIf { it.width > 0f && it.height > 0f } ?: from.size
        // The mini player fills its frame with the picture, so the black bars are left behind on the way.
        val end = maxOf(
            maxOf(to.width / picture.width, to.height / picture.height),
            maxOf(to.width / from.width, to.height / from.height)
        )
        val zoom = if (to == from) 1f else lerp(1f, end, at)
        val shown = lerp(from, to, at)
        val window = Size(shown.width / zoom, shown.height / zoom)
        val corner = lerp(0f, MiniVideoCorner.toPx(), at) / zoom
        layer.apply {
            pivotOffset = Offset.Zero
            scaleX = zoom
            scaleY = zoom
            translationX = shown.center.x - from.width * zoom / 2f
            translationY = shown.center.y - from.height * zoom / 2f
            setRoundRectOutline(Offset((from.width - window.width) / 2f, (from.height - window.height) / 2f), window, corner)
            clip = true
        }
        drawLayer(layer)
    }

    internal companion object {
        /**
         * The whole exit, and the share of it after which the picture has arrived. The rest is for the
         * mini player to get its first frame underneath.
         */
        const val FLIGHT_MS = 600
        const val LANDS_AT = 0.65f

        /** Close to even, so under a finger the video neither runs ahead nor lags behind. */
        val FlightEasing = CubicBezierEasing(0.4f, 0f, 0.35f, 1f)
    }
}

/** How round the video is in the dock. */
internal val MiniVideoCorner: Dp = 24.dp

/** The flight between the player and the dock; null where there is no dock, as on a TV. */
val LocalVideoFlight = staticCompositionLocalOf<VideoFlight?> { null }

@Composable
fun rememberVideoFlight(): VideoFlight {
    val layer = rememberGraphicsLayer()
    return remember(layer) { VideoFlight(layer) }
}

/**
 * Ties [flight] to the exit of the player page it is called in. [closes] tells a page that is being
 * left from one that only makes room for another episode.
 */
@Composable
fun AnimatedVisibilityScope.CarryVideoAway(flight: VideoFlight, closes: () -> Boolean) {
    val progress = transition.animateFloat(
        transitionSpec = {
            // Even: a back gesture scrubs through this, and the easing is applied to the way itself.
            if (targetState == EnterExitState.PostExit && closes()) tween(VideoFlight.FLIGHT_MS, easing = LinearEasing) else snap()
        },
        label = "Video flight"
    ) { state -> if (state == EnterExitState.PostExit && closes()) 1f else 0f }
    DisposableEffect(flight, progress) {
        flight.follow(progress)
        onDispose { flight.leave(progress) }
    }
}

/** The player page on its way out: it clears for the page below, or drops away with its video. */
fun Modifier.leavingPlayer(flight: VideoFlight?): Modifier = if (flight == null) this else graphicsLayer {
    val at = flight.progress
    if (flight.carries) alpha = (1f - at * 2f).coerceIn(0f, 1f) else translationY = at * size.height
}

/** The player's video, handed to the overlay while it is on its way. */
fun Modifier.carriedVideo(flight: VideoFlight?): Modifier = if (flight == null) this else this
    .onPlaced { flight.video = it }
    .drawWithContent {
        if (flight.active) flight.layer.record { this@drawWithContent.drawContent() } else drawContent()
    }

/** What lies over the video, gone before the video gets small. */
fun Modifier.leftBehind(flight: VideoFlight?): Modifier =
    if (flight == null) this else graphicsLayer { alpha = if (flight.active) (1f - flight.progress * 5f).coerceIn(0f, 1f) else 1f }

/** The place in the dock the video travels to. */
fun Modifier.videoSlot(flight: VideoFlight?): Modifier = if (flight == null) this else onPlaced { flight.slot = it }

/** Raises the dock along with the flight. The two boxes tell its resting place from where it is now. */
@Composable
fun RisingDock(flight: VideoFlight, content: @Composable () -> Unit) {
    Box(Modifier.onPlaced { flight.dockFrame = it }) {
        Box(
            Modifier
                .graphicsLayer { translationY = flight.dockDrop * (size.height + 96.dp.toPx()) }
                .onPlaced { flight.dock = it }
        ) { content() }
    }
}

/** Draws the video while it travels. Goes above the pages and the dock. */
@Composable
fun VideoFlightOverlay(flight: VideoFlight, modifier: Modifier = Modifier) {
    Box(
        modifier
            .fillMaxSize()
            .onPlaced { flight.overlay = it }
            .drawBehind { flight.draw(this) }
    )
}
