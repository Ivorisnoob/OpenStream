package com.ivor.openstream.presentation.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlinx.coroutines.launch

/** Which row is being carried on this page, so the list lets it move freely and keeps still itself. */
@Stable
internal class RowDrag(val holdStill: () -> Unit) {
    var key by mutableStateOf<String?>(null)
}

internal val LocalRowDrag = compositionLocalOf<RowDrag?> { null }

/** What a row that can be carried needs: [row] goes on the row itself, [handle] on the part to hold. */
@Stable
internal class RowCarry(val held: Boolean, val row: Modifier, val handle: Modifier)

/**
 * Lets a finger carry a row up and down among [count] equal ones, [gap] apart, asking [onMove] for
 * one place at a time as it passes them.
 */
@Composable
internal fun rememberRowCarry(entryKey: String, index: Int, count: Int, gap: Dp, onMove: (delta: Int) -> Unit): RowCarry {
    val drag = LocalRowDrag.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val still = ExpressiveMotion.reducedMotion()
    val settling = ExpressiveMotion.spatialSpec<Float>()
    val place by rememberUpdatedState(index)
    val last by rememberUpdatedState(count - 1)
    val move by rememberUpdatedState(onMove)
    val space = with(LocalDensity.current) { gap.toPx() }
    var height by remember { mutableIntStateOf(0) }
    var held by remember { mutableStateOf(false) }
    var from by remember { mutableIntStateOf(0) }
    var travelled by remember { mutableFloatStateOf(0f) }
    val rest = remember { Animatable(0f) }
    val lift by animateFloatAsState(if (held) 1f else 0f, ExpressiveMotion.effectsSpec(), label = "Lift")
    // The finger's way, less the places the row has already moved by.
    fun offset(at: Int) = if (held) travelled - (at - from) * (height + space) else rest.value

    return RowCarry(
        held = held,
        row = Modifier
            .onSizeChanged { height = it.height }
            .graphicsLayer {
                translationY = offset(index)
                scaleX = 1f + 0.02f * lift
                scaleY = 1f + 0.02f * lift
                shadowElevation = 10.dp.toPx() * lift
                shape = RoundedCornerShape(24.dp)
            },
        handle = Modifier.pointerInput(Unit) {
            var asked = 0
            fun letGo() {
                val left = offset(place)
                scope.launch {
                    rest.snapTo(left)
                    held = false
                    if (still) rest.snapTo(0f) else rest.animateTo(0f, settling)
                    if (!held) drag?.key = null
                }
            }
            detectVerticalDragGestures(
                onDragStart = {
                    haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
                    from = place
                    asked = place
                    travelled = 0f
                    held = true
                    drag?.key = entryKey
                },
                onDragEnd = ::letGo,
                onDragCancel = ::letGo
            ) { change, by ->
                change.consume()
                val step = height + space
                travelled = (travelled + by).coerceIn(-from * step, (last - from) * step)
                val target = from + (travelled / step).roundToInt()
                while (asked != target) {
                    val one = (target - asked).sign
                    haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                    drag?.holdStill()
                    move(one)
                    asked += one
                }
            }
        }
    )
}
