package com.ivor.openstream.presentation.navigation

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.ui.unit.IntOffset
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideInVertically
import androidx.navigation.NavBackStackEntry

/**
 * Screen-level motion. Switching tabs is a lateral move between peers, so it uses a quick fade
 * through; opening a screen goes deeper, so it slides in from the end and back out on return. A
 * title page only fades, because its poster travels there from the card that was tapped.
 *
 * Durations track md.sys.motion.duration tokens (slide = medium3 350ms, fades = short4 200ms /
 * short2 100ms) with the emphasized easing. Pass animated = false when the user enabled
 * "Remove animations" (see ExpressiveMotion.reducedMotion): every transition becomes None.
 *
 * The player behaves like a sheet over the app: opened from the mini player it rises from the
 * bottom edge over a screen that stays put (emphasized decelerate, long1 450ms). Leaving it is
 * drawn by the page itself: its video flies into the dock (VideoFlight), so here the page is only
 * kept until that is over.
 *
 * A held back gesture scrubs through its own pair, [predictivePopEnter] and [predictivePopExit].
 * They have to be set: Navigation's default shrinks every page to 70%, without its poster or video.
 */
internal object NavTransitions {
    private val Emphasized = CubicBezierEasing(0.2f, 0f, 0f, 1f)
    private const val SLIDE_MS = 350 // md.sys.motion.duration.medium3
    private const val FADE_IN_MS = 200 // md.sys.motion.duration.short4
    private const val FADE_OUT_MS = 100 // md.sys.motion.duration.short2
    private val EmphasizedDecelerate = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)
    private const val SHEET_IN_MS = 450 // md.sys.motion.duration.long1

    const val PEEK_MS = 300 // md.sys.motion.duration.medium2
    private const val PEEK_FADE_AT_MS = 200

    private val tabRoutes = setOf(Screen.Home.route, Screen.Search.route, Screen.Library.route)

    /** Pages slide on a spring, so a page that is caught half way and sent back never stutters. */
    private val pageSpring = spring<IntOffset>(dampingRatio = 0.9f, stiffness = 500f)

    /** To or from a title page. Its poster makes the journey, so the pages only fade around it. */
    private fun AnimatedContentTransitionScope<NavBackStackEntry>.titlePage(): Boolean =
        targetState.destination.route == Screen.Details.route || initialState.destination.route == Screen.Details.route

    private fun AnimatedContentTransitionScope<NavBackStackEntry>.openingPlayer(): Boolean =
        targetState.destination.route == Screen.Player.route && initialState.destination.route != Screen.Player.route

    private fun AnimatedContentTransitionScope<NavBackStackEntry>.closingPlayer(): Boolean =
        initialState.destination.route == Screen.Player.route && targetState.destination.route != Screen.Player.route

    private fun AnimatedContentTransitionScope<NavBackStackEntry>.betweenTabs(): Boolean =
        initialState.destination.route in tabRoutes && targetState.destination.route in tabRoutes

    private val fadeThroughIn: EnterTransition =
        fadeIn(tween(FADE_IN_MS, delayMillis = FADE_OUT_MS)) +
            scaleIn(tween(FADE_IN_MS, delayMillis = FADE_OUT_MS), initialScale = 0.96f)
    private val fadeThroughOut: ExitTransition = fadeOut(tween(FADE_OUT_MS))

    fun AnimatedContentTransitionScope<NavBackStackEntry>.enter(
        animated: Boolean,
        playerFromMini: Boolean = false
    ): EnterTransition {
        if (!animated) return EnterTransition.None
        if (playerFromMini && openingPlayer()) {
            return slideInVertically(tween(SHEET_IN_MS, easing = EmphasizedDecelerate)) { it }
        }
        if (targetState.destination.route == Screen.Player.route) {
            return fadeIn(tween(FADE_IN_MS)) + scaleIn(tween(FADE_IN_MS, easing = Emphasized), initialScale = 0.98f)
        }
        return when {
            titlePage() -> fadeIn(tween(SLIDE_MS))
            betweenTabs() -> fadeThroughIn
            else -> slideInHorizontally(pageSpring) { it / 4 } + fadeIn(tween(FADE_IN_MS))
        }
    }

    fun AnimatedContentTransitionScope<NavBackStackEntry>.exit(
        animated: Boolean,
        playerFromMini: Boolean = false
    ): ExitTransition {
        if (!animated) return ExitTransition.None
        // Stays still under the rising player instead of fading to the window background.
        if (playerFromMini && openingPlayer()) return ExitTransition.KeepUntilTransitionsFinished
        if (targetState.destination.route == Screen.Player.route) {
            return fadeOut(tween(FADE_OUT_MS))
        }
        return when {
            titlePage() -> fadeOut(tween(SLIDE_MS))
            betweenTabs() -> fadeThroughOut
            else -> slideOutHorizontally(pageSpring) { -it / 10 } + fadeOut(tween(FADE_IN_MS))
        }
    }

    fun AnimatedContentTransitionScope<NavBackStackEntry>.popEnter(animated: Boolean): EnterTransition {
        if (!animated) return EnterTransition.None
        // Already in place under the player as it clears.
        if (closingPlayer()) return EnterTransition.None
        return when {
            titlePage() -> fadeIn(tween(SLIDE_MS))
            betweenTabs() -> fadeThroughIn
            else -> slideInHorizontally(pageSpring) { -it / 10 } + fadeIn(tween(FADE_IN_MS))
        }
    }

    fun AnimatedContentTransitionScope<NavBackStackEntry>.popExit(animated: Boolean): ExitTransition {
        if (!animated) return ExitTransition.None
        if (closingPlayer()) return ExitTransition.KeepUntilTransitionsFinished
        return when {
            titlePage() -> fadeOut(tween(SLIDE_MS))
            betweenTabs() -> fadeThroughOut
            else -> slideOutHorizontally(pageSpring) { it / 4 } + fadeOut(tween(FADE_IN_MS))
        }
    }

    /** The page below is simply there, and shows as the one above it lifts or clears. */
    fun predictivePopEnter(): EnterTransition = EnterTransition.None

    /** Even all the way, so the page keeps up with the finger. */
    fun AnimatedContentTransitionScope<NavBackStackEntry>.predictivePopExit(animated: Boolean): ExitTransition {
        if (!animated) return ExitTransition.None
        if (closingPlayer()) return ExitTransition.KeepUntilTransitionsFinished
        // Clears early, so the poster flies home over the page below and not over a hole in its own.
        if (initialState.destination.route == Screen.Details.route) {
            return fadeOut(tween(FADE_IN_MS, easing = LinearEasing))
        }
        return scaleOut(tween(PEEK_MS, easing = LinearEasing), targetScale = 0.9f) +
            fadeOut(tween(PEEK_MS - PEEK_FADE_AT_MS, delayMillis = PEEK_FADE_AT_MS, easing = LinearEasing))
    }

    /** Pages that lift off as a card, which the poster and the video do for the other two. */
    fun peeks(route: String?): Boolean = route != Screen.Details.route && route != Screen.Player.route
}
