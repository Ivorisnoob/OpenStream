package com.ivor.openstream.presentation.player.components

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.positionChange
import kotlin.math.abs

/** Which way a [detectAxisDragGestures] drag runs. */
internal enum class DragAxis { HORIZONTAL, VERTICAL }

/**
 * A drag along one axis that is only claimed once the hand has clearly chosen that axis.
 *
 * Compose's own horizontal and vertical detectors each claim a gesture as soon as their own
 * component clears touch slop, whatever the other component did. On the player both run at once,
 * so a sideways scrub with a little vertical roll became a brightness swipe, and a pull down for
 * the notification shade that started slightly sideways scrubbed the timeline. Here a gesture is
 * claimed only when it has travelled the touch slop and its [axis] component beats the other by
 * [DOMINANCE]. A gesture that is still a toss-up after twice the slop is left alone: nothing is
 * consumed, so the tap detector, the other axis and the system keep it.
 *
 * Two instances on the same node with opposite axes can never both claim one gesture, because
 * they judge the same travel against mirrored rules.
 *
 * Once claimed every move is consumed, and [onDrag] gets the move plus its travel along [axis]
 * (the first call carries everything travelled while deciding, so no distance is lost). A second
 * finger cancels: that is a pinch.
 */
internal suspend fun PointerInputScope.detectAxisDragGestures(
    axis: DragAxis,
    onDragStart: (Offset) -> Unit = {},
    onDragEnd: () -> Unit = {},
    onDragCancel: () -> Unit = {},
    onDrag: (change: PointerInputChange, dragAmount: Float) -> Unit
) = awaitEachGesture {
    val down = awaitFirstDown(requireUnconsumed = false)
    val pointer = down.id
    val slop = viewConfiguration.touchSlop
    var travel = Offset.Zero

    // Phase one: watch without consuming until the direction is clear.
    var claimed: PointerInputChange? = null
    while (claimed == null) {
        val event = awaitPointerEvent()
        if (event.changes.count { it.pressed } > 1) return@awaitEachGesture
        val change = event.changes.firstOrNull { it.id == pointer } ?: return@awaitEachGesture
        if (!change.pressed || change.isConsumed) return@awaitEachGesture
        travel += change.positionChange()
        val along = abs(travel.along(axis))
        val across = abs(travel.across(axis))
        when {
            travel.getDistance() < slop -> Unit
            along > across * DOMINANCE -> claimed = change
            // The other axis has won: its detector claims this gesture on this very event, so
            // this one must never claim it later, however the hand turns afterwards.
            across > along * DOMINANCE -> return@awaitEachGesture
            travel.getDistance() > slop * UNDECIDED_LIMIT -> return@awaitEachGesture
        }
    }

    claimed.consume()
    onDragStart(down.position)
    onDrag(claimed, travel.along(axis))

    // Phase two: the drag owns the gesture.
    while (true) {
        val event = awaitPointerEvent()
        val change = event.changes.firstOrNull { it.id == pointer }
        if (change == null || event.changes.count { it.pressed } > 1) {
            onDragCancel()
            return@awaitEachGesture
        }
        if (!change.pressed) {
            change.consume()
            onDragEnd()
            return@awaitEachGesture
        }
        val delta = change.positionChange().along(axis)
        change.consume()
        if (delta != 0f) onDrag(change, delta)
    }
}

private fun Offset.along(axis: DragAxis) = if (axis == DragAxis.HORIZONTAL) x else y
private fun Offset.across(axis: DragAxis) = if (axis == DragAxis.HORIZONTAL) y else x

/** How much the chosen axis must beat the other, as a ratio of travel. */
private const val DOMINANCE = 1.5f

/** Travel, in touch slops, after which a gesture with no clear direction is given up. */
private const val UNDECIDED_LIMIT = 2.5f
