package com.ivor.openstream.presentation.home

import android.text.format.DateFormat
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.calculateTargetValue
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.ivor.openstream.R
import com.ivor.openstream.presentation.components.ExpressiveMotion
import com.ivor.openstream.ui.theme.AppSansWide
import kotlinx.coroutines.launch
import java.util.Date
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * The time there is, in big figures on a shape that turns and grows while the ruler under it is
 * spun. The ruler can be thrown, and always stops on a mark.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun TimeDial(time: Int, onChange: (Int) -> Unit, badge: Dp, modifier: Modifier = Modifier) {
    val haptics = LocalHapticFeedback.current
    val still = ExpressiveMotion.reducedMotion()
    // Where the ruler stands, in marks from its beginning.
    val position = remember { Animatable((time - LEAST_MINUTES) / STEP_MINUTES.toFloat()).apply { updateBounds(0f, LAST_MARK.toFloat()) } }
    val mark by remember { derivedStateOf { position.value.roundToInt() } }
    val latestTime by rememberUpdatedState(time)
    val latestChange by rememberUpdatedState(onChange)
    LaunchedEffect(mark) {
        val next = LEAST_MINUTES + mark * STEP_MINUTES
        if (next != latestTime) {
            haptics.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
            latestChange(next)
        }
    }
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(badge), contentAlignment = Alignment.Center) {
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        if (!still) rotationZ = position.value * DEGREES_PER_MARK
                        val scale = lerp(0.9f, 1f, position.value / LAST_MARK)
                        scaleX = scale
                        scaleY = scale
                    }
                    .background(MaterialTheme.colorScheme.primaryContainer, MaterialShapes.Cookie12Sided.toShape())
            )
            TimeInFigures(time, badge, still)
        }
        Ruler(position, time, still, Modifier.padding(top = 8.dp))
    }
}

@Composable
private fun TimeInFigures(time: Int, badge: Dp, still: Boolean) {
    val context = LocalContext.current
    val ink = MaterialTheme.colorScheme.onPrimaryContainer
    val figures = when {
        time < 60 -> "$time"
        time % 60 == 0 -> "${time / 60}"
        else -> "${time / 60}:${(time % 60).toString().padStart(2, '0')}"
    }
    val unit = stringResource(if (time < 60) R.string.time_unit_minutes else if (time == 60) R.string.time_unit_hour else R.string.time_unit_hours)
    val doneBy = remember(time) { DateFormat.getTimeFormat(context).format(Date(System.currentTimeMillis() + time * 60_000L)) }
    // Sized by the shape they sit on, not by the font setting: they are far past readable already.
    val size = with(LocalDensity.current) { (badge * if (figures.length > 2) 0.29f else 0.38f).toSp() }
    val fade = ExpressiveMotion.finiteEffectsSpec()
    val roll = ExpressiveMotion.finiteSpatialSpec()
    // The ruler speaks for the dial.
    Column(Modifier.clearAndSetSemantics { }, horizontalAlignment = Alignment.CenterHorizontally) {
        Row {
            figures.forEachIndexed { index, figure ->
                // Counted from the end, so the minutes keep their place when the hours appear.
                key(figures.length - index) {
                    AnimatedContent(
                        targetState = figure,
                        transitionSpec = {
                            val up = targetState > initialState
                            val change = if (still) fadeIn(fade) togetherWith fadeOut(fade)
                            else (slideInVertically(roll) { if (up) it / 2 else -it / 2 } + fadeIn(fade)) togetherWith
                                (slideOutVertically(roll) { if (up) -it / 2 else it / 2 } + fadeOut(fade))
                            change using SizeTransform(clip = false) { _, _ -> if (still) snap() else spring(stiffness = 900f) }
                        },
                        label = "Figure"
                    ) {
                        Text("$it", fontFamily = AppSansWide, fontWeight = FontWeight.Black, fontSize = size, lineHeight = size, color = ink, maxLines = 1)
                    }
                }
            }
        }
        Text(unit, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = ink)
        Text(
            stringResource(R.string.time_done_by, doneBy),
            style = MaterialTheme.typography.labelLarge,
            color = ink.copy(alpha = 0.8f),
            modifier = Modifier.padding(top = 2.dp)
        )
    }
}

@Composable
private fun Ruler(position: Animatable<Float, *>, time: Int, still: Boolean, modifier: Modifier) {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val gap = with(density) { 16.dp.toPx() }
    // Dragging pulls the ruler along, so the time goes the other way.
    val way = if (LocalLayoutDirection.current == LayoutDirection.Rtl) 1f else -1f
    val focus = remember { MutableInteractionSource() }
    val focused by focus.collectIsFocusedAsState()
    val colors = MaterialTheme.colorScheme
    val measurer = rememberTextMeasurer()
    val label = MaterialTheme.typography.labelLarge
    val question = stringResource(R.string.time_question)
    val words = lengthInWords(time)
    val names = (LEAST_MINUTES..MOST_MINUTES step STEP_MINUTES).map { if (it % LABEL_EVERY == 0) lengthInWords(it) else null }
    fun goTo(mark: Int, speed: Float = 0f) {
        val target = mark.coerceIn(0, LAST_MARK).toFloat()
        scope.launch {
            if (still) position.snapTo(target)
            else position.animateTo(target, spring(dampingRatio = 0.85f, stiffness = 160f), speed)
        }
    }
    Canvas(
        modifier
            .fillMaxWidth()
            .height(92.dp)
            .then(if (focused) Modifier.border(3.dp, colors.primary, RoundedCornerShape(28.dp)) else Modifier)
            .clearAndSetSemantics {
                contentDescription = question
                stateDescription = words
                progressBarRangeInfo = ProgressBarRangeInfo(time.toFloat(), LEAST_MINUTES.toFloat()..MOST_MINUTES.toFloat(), LAST_MARK - 1)
                setProgress { goTo(((it - LEAST_MINUTES) / STEP_MINUTES).roundToInt()); true }
            }
            .onKeyEvent { event ->
                val by = when (event.key) {
                    Key.DirectionLeft -> way.toInt()
                    Key.DirectionRight -> -way.toInt()
                    else -> return@onKeyEvent false
                }
                if (event.type == KeyEventType.KeyDown) goTo(position.targetValue.roundToInt() + by)
                true
            }
            .focusable(interactionSource = focus)
            .pointerInput(way, gap) {
                detectTapGestures { tap -> goTo((position.value - way * (tap.x - size.width / 2f) / gap).roundToInt()) }
            }
            .draggable(
                state = rememberDraggableState { moved -> scope.launch { position.snapTo(position.value + way * moved / gap) } },
                orientation = Orientation.Horizontal,
                startDragImmediately = position.isRunning,
                onDragStopped = { velocity ->
                    val speed = way * velocity / gap
                    goTo(exponentialDecay<Float>(frictionMultiplier = 0.8f).calculateTargetValue(position.value, speed).roundToInt(), speed)
                }
            )
    ) {
        val at = position.value
        val middle = size.width / 2f
        val foot = 60.dp.toPx()
        for (mark in 0..LAST_MARK) {
            val away = abs(mark - at)
            val x = middle - way * (mark - at) * gap
            if (x < 0f || x > size.width) continue
            // Marks stand up as they come to the middle and fade towards the edges.
            val near = (1f - away / 5f).coerceAtLeast(0f).let { it * it }
            val seen = 1f - (abs(x - middle) / middle).let { it * it }
            val name = names[mark]
            val tall = lerp(if (name != null) 24.dp.toPx() else 14.dp.toPx(), 56.dp.toPx(), near)
            val wide = lerp(4.dp.toPx(), 9.dp.toPx(), near)
            val spent = mark <= at + 0.5f
            drawRoundRect(
                color = if (spent) colors.primary else colors.onSurfaceVariant,
                topLeft = Offset(x - wide / 2f, foot - tall),
                size = Size(wide, tall),
                cornerRadius = CornerRadius(wide / 2f),
                alpha = seen * if (spent) 1f else 0.4f
            )
            if (name != null) {
                val text = measurer.measure(name, label)
                drawText(
                    text,
                    color = if (near > 0.6f) colors.primary else colors.onSurfaceVariant,
                    topLeft = Offset(x - text.size.width / 2f, foot + 8.dp.toPx()),
                    alpha = seen
                )
            }
        }
    }
}

@Composable
internal fun lengthInWords(minutes: Int): String =
    if (minutes >= 60 && minutes % 60 > 0) stringResource(R.string.duration_hours_minutes, minutes / 60, minutes % 60)
    else if (minutes >= 60) stringResource(R.string.duration_hours_only, minutes / 60)
    else stringResource(R.string.duration_minutes, minutes)

internal const val START_MINUTES = 40
private const val LEAST_MINUTES = 10
private const val MOST_MINUTES = 180
private const val STEP_MINUTES = 5
private const val LABEL_EVERY = 30
private const val LAST_MARK = (MOST_MINUTES - LEAST_MINUTES) / STEP_MINUTES
private const val DEGREES_PER_MARK = 10f
