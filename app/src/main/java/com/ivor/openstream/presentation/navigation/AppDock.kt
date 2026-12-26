package com.ivor.openstream.presentation.navigation

import android.content.Context
import android.view.accessibility.AccessibilityManager
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.ivor.openstream.R
import com.ivor.openstream.presentation.components.ArtworkTheme
import com.ivor.openstream.presentation.components.ExpressiveMotion

/** The three places the app is made of. */
enum class DockTab(val route: String, @StringRes val label: Int, val icon: ImageVector, val selectedIcon: ImageVector) {
    HOME("home", R.string.nav_home, Icons.Outlined.Home, Icons.Filled.Home),
    SEARCH("search", R.string.nav_search, Icons.Outlined.Search, Icons.Filled.Search),
    LIBRARY("library", R.string.nav_your_stuff, Icons.Outlined.VideoLibrary, Icons.Filled.VideoLibrary);

    companion object {
        /** The tab a screen belongs to; Saved, Downloads and History all live in Your stuff. */
        fun of(route: String?): DockTab? = when (route) {
            Screen.WatchLater.route, Screen.Downloads.route, Screen.History.route -> LIBRARY
            else -> entries.firstOrNull { it.route == route }
        }
    }
}

/** Whether the dock has folded out of the way of scrolling, and how far a finger is pulling it up. */
@Stable
class DockState(private val foldAfterPx: Float, private val unfoldAfterPx: Float, private val canFold: Boolean) {
    var folded by mutableStateOf(false)
        private set
    var lift by mutableFloatStateOf(0f)
    private var travel = 0f

    fun unfold() {
        folded = false
        travel = 0f
    }

    /** Watches lists scroll without taking any of it. Small corrections of the thumb don't count. */
    val connection = object : NestedScrollConnection {
        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
            if (!canFold || consumed.y == 0f) {
                // Pushing against the top of a list always brings the dock back.
                if (available.y > 0f) unfold()
                return Offset.Zero
            }
            if ((consumed.y > 0f) != (travel > 0f)) travel = 0f
            travel += consumed.y
            if (travel < -foldAfterPx) folded = true
            if (travel > unfoldAfterPx) folded = false
            return Offset.Zero
        }
    }
}

@Composable
fun rememberDockState(): DockState {
    val density = LocalDensity.current
    val context = LocalContext.current
    return remember(density) {
        // With a screen reader on, tabs that come and go would be hard to find again.
        val reader = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
        with(density) { DockState(56.dp.toPx(), 28.dp.toPx(), canFold = reader?.isTouchExplorationEnabled != true) }
    }
}

/**
 * The bar at the foot of the phone: the tabs, and whatever is playing on top of them, as one shape in
 * the colours of what is playing. Scrolling down folds it: the tabs tuck away under a playing video,
 * or lose their label when nothing is playing.
 */
@Composable
fun AppDock(
    state: DockState,
    showTabs: Boolean,
    selected: DockTab?,
    onTab: (DockTab) -> Unit,
    playingArtwork: String?,
    showPlayer: Boolean,
    modifier: Modifier = Modifier,
    player: @Composable () -> Unit
) {
    ArtworkTheme(path = playingArtwork.takeIf { showPlayer }) {
        val colors = MaterialTheme.colorScheme
        val container by animateColorAsState(
            if (showPlayer) colors.primaryContainer else colors.surfaceContainerHighest,
            ExpressiveMotion.effectsSpec(),
            label = "Dock colour"
        )
        val content by animateColorAsState(
            if (showPlayer) colors.onPrimaryContainer else colors.onSurface,
            ExpressiveMotion.effectsSpec(),
            label = "Dock content"
        )
        val compact = state.folded && !showPlayer
        val openTab = if (compact) FOLDED_TAB else openTabWidth()
        val closedTab = if (compact) FOLDED_TAB else CLOSED_TAB
        BoxWithConstraints(modifier.graphicsLayer { translationY = state.lift }, contentAlignment = Alignment.BottomCenter) {
            val playerWidth = minOf(maxWidth, 560.dp)
            // Under a video the tabs are as wide as the video is; on their own they sit close together.
            val tabsWidth = if (showPlayer) playerWidth - DOCK_PADDING * 2 else closedTab * (DockTab.entries.size - 1) + openTab
            val openWeight = if (showPlayer) OPEN_TAB_SHARE else openTab / closedTab
            val width by animateDpAsState(
                if (showPlayer) playerWidth else tabsWidth + DOCK_PADDING * 2,
                ExpressiveMotion.spatialSpec(),
                label = "Dock width"
            )
            val expand = ExpressiveMotion.reducedMotion().let { still ->
                if (still) snap() else spring<androidx.compose.ui.unit.IntSize>(dampingRatio = 0.82f, stiffness = 420f)
            }
            val fade = ExpressiveMotion.finiteEffectsSpec()
            Surface(
                shape = RoundedCornerShape(32.dp),
                color = container,
                contentColor = content,
                shadowElevation = 8.dp,
                modifier = Modifier
                    .widthIn(max = width.coerceAtLeast(0.dp))
                    .fillMaxWidth()
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    AnimatedVisibility(
                        visible = showPlayer,
                        enter = expandVertically(expand, expandFrom = Alignment.Top) + fadeIn(fade),
                        exit = shrinkVertically(expand, shrinkTowards = Alignment.Top) + fadeOut(fade)
                    ) {
                        // Held open while the video leaves, so the dock closes smoothly over it.
                        Box(Modifier.fillMaxWidth().heightIn(min = 76.dp)) { player() }
                    }
                    AnimatedVisibility(
                        visible = showTabs && !(state.folded && showPlayer),
                        enter = expandVertically(expand, expandFrom = Alignment.Bottom) + fadeIn(fade),
                        exit = shrinkVertically(expand, shrinkTowards = Alignment.Bottom) + fadeOut(fade)
                    ) {
                        DockTabs(selected = selected, compact = compact, width = tabsWidth, openWeight = openWeight, filled = showPlayer, onTab = onTab)
                    }
                }
            }
        }
    }
}

private val DOCK_PADDING = 6.dp
private val CLOSED_TAB = 58.dp
private val FOLDED_TAB = 54.dp

/** Under a video: how much wider the open tab is than the others, and the gap between them. */
private const val OPEN_TAB_SHARE = 1.6f
private val FILLED_GAP = 6.dp

/** Just enough for the longest tab name in this language, so the dock keeps one width on every tab. */
@Composable
private fun openTabWidth(): Dp {
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
    val names = DockTab.entries.map { stringResource(it.label) }
    val density = LocalDensity.current
    val longest = remember(names, style, density) {
        with(density) { names.maxOf { measurer.measure(it, style, maxLines = 1, softWrap = false).size.width }.toDp() }
    }
    // The icon, the gap, and room at both ends.
    return (longest + 24.dp + 8.dp + 34.dp).coerceIn(100.dp, 200.dp)
}

@Composable
private fun DockTabs(selected: DockTab?, compact: Boolean, width: Dp, openWeight: Float, filled: Boolean, onTab: (DockTab) -> Unit) {
    val haptics = LocalHapticFeedback.current
    val tabs = DockTab.entries
    val latestSelected by rememberUpdatedState(selected)
    val latestTab by rememberUpdatedState(onTab)
    // Dragging along the bar previews each tab and opens the one the finger lifts from.
    var scrub by remember { mutableStateOf<DockTab?>(null) }
    val shown = scrub ?: selected
    val index = tabs.indexOf(shown)
    val total = tabs.size - 1 + openWeight

    // The highlight's two edges, as shares of the bar. The one in front is quick and the other
    // follows, so it stretches from tab to tab and gathers itself on arrival.
    var previous by remember { mutableStateOf(index) }
    val forward = index >= previous
    if (index != previous) previous = index
    val still = ExpressiveMotion.reducedMotion()
    val quick = if (still) snap() else spring<Float>(dampingRatio = 0.75f, stiffness = 700f)
    val slow = if (still) snap() else spring<Float>(dampingRatio = 0.75f, stiffness = 260f)
    val left by animateFloatAsState(index.coerceAtLeast(0) / total, if (forward) slow else quick, label = "Highlight start")
    val right by animateFloatAsState((index.coerceAtLeast(0) + openWeight) / total, if (forward) quick else slow, label = "Highlight end")
    val highlight = MaterialTheme.colorScheme.primary
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    // Side by side as buttons under a video; bare icons with one highlight when the bar is small.
    val inset by animateDpAsState(if (filled) FILLED_GAP / 2 else 0.dp, ExpressiveMotion.effectsSpec(), label = "Tab gap")
    val button by animateFloatAsState(if (filled) 0.12f else 0f, ExpressiveMotion.effectsSpec(), label = "Tab button")
    val content = LocalContentColor.current
    val across by animateDpAsState(width, ExpressiveMotion.spatialSpec(), label = "Tabs width")
    val height by animateDpAsState(if (compact) 44.dp else 52.dp, ExpressiveMotion.spatialSpec(), label = "Dock height")

    Row(
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .padding(DOCK_PADDING)
            .width(across.coerceAtLeast(0.dp))
            .height(height.coerceAtLeast(40.dp))
            .drawBehind {
                if (index < 0) return@drawBehind
                val from = minOf(left, right) * size.width
                val to = maxOf(left, right) * size.width
                drawRoundRect(
                    color = highlight,
                    topLeft = Offset((if (rtl) size.width - to else from) + inset.toPx(), 0f),
                    size = Size((to - from - inset.toPx() * 2).coerceAtLeast(0f), size.height),
                    cornerRadius = CornerRadius(size.height / 2f)
                )
            }
            .pointerInput(Unit) {
                fun at(x: Float): DockTab {
                    val share = (if (rtl) size.width - x else x) / size.width
                    return tabs[(share * tabs.size).toInt().coerceIn(0, tabs.lastIndex)]
                }
                detectHorizontalDragGestures(
                    onDragStart = { scrub = latestSelected },
                    onDragEnd = {
                        val target = scrub
                        scrub = null
                        if (target != null && target != latestSelected) latestTab(target)
                    },
                    onDragCancel = { scrub = null }
                ) { change, _ ->
                    change.consume()
                    val next = at(change.position.x)
                    if (next != scrub) {
                        scrub = next
                        haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                    }
                }
            }
    ) {
        tabs.forEach { tab ->
            val open = tab == shown
            val weight by animateFloatAsState(if (open) openWeight else 1f, quick, label = "Tab width")
            val tint by animateColorAsState(
                if (open) MaterialTheme.colorScheme.onPrimary else LocalContentColor.current.copy(alpha = 0.8f),
                ExpressiveMotion.effectsSpec(),
                label = "Tab colour"
            )
            val fill by animateFloatAsState(if (open) 0f else button, ExpressiveMotion.effectsSpec(), label = "Tab fill")
            val name = stringResource(tab.label)
            Row(
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .weight(weight.coerceAtLeast(0.1f))
                    .height(52.dp)
                    .padding(horizontal = inset.coerceAtLeast(0.dp))
                    .clip(RoundedCornerShape(26.dp))
                    .drawBehind { drawRect(content, alpha = fill.coerceIn(0f, 1f)) }
                    .selectable(
                        selected = open,
                        interactionSource = remember { MutableInteractionSource() },
                        // The moving highlight is the press feedback; a ripple under it only muddies it.
                        indication = null,
                        role = Role.Tab
                    ) {
                        if (tab != latestSelected) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                        onTab(tab)
                    }
            ) {
                Icon(
                    if (open) tab.selectedIcon else tab.icon,
                    // The open tab's name is written beside it, except when the bar is folded.
                    contentDescription = name.takeIf { !open || compact },
                    tint = tint,
                    modifier = Modifier.size(24.dp)
                )
                AnimatedVisibility(
                    visible = open && !compact,
                    enter = expandHorizontally() + fadeIn(),
                    exit = shrinkHorizontally() + fadeOut()
                ) {
                    Text(
                        text = name,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = tint,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = 8.dp)
                    )
                }
            }
        }
    }
}
