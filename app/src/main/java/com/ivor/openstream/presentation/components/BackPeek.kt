package com.ivor.openstream.presentation.components

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * Back for a page laid over another one: holding the gesture lifts this page off the one behind it,
 * and letting go either closes it from there or settles it back. Goes before the page's background.
 */
@Composable
internal fun rememberBackPeek(enabled: Boolean = true, onBack: () -> Unit): Modifier {
    val still = ExpressiveMotion.reducedMotion()
    val settling = ExpressiveMotion.effectsSpec<Float>()
    val scope = rememberCoroutineScope()
    val leaving = remember { Animatable(0f) }
    PredictiveBackHandler(enabled) { progress ->
        try {
            progress.collect { if (!still) leaving.snapTo(it.progress) }
            onBack()
        } catch (cancelled: CancellationException) {
            // This coroutine is over, so the way back runs in the page's own.
            scope.launch { leaving.animateTo(0f, settling) }
            throw cancelled
        }
    }
    return Modifier.graphicsLayer {
        val away = leaving.value.coerceIn(0f, 1f)
        val shrink = 1f - 0.1f * away
        scaleX = shrink
        scaleY = shrink
        shape = RoundedCornerShape((40 * away).dp)
        clip = away > 0f
    }
}
