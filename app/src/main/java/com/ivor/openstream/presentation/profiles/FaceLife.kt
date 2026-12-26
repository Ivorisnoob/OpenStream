package com.ivor.openstream.presentation.profiles

import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.ivor.openstream.presentation.components.ExpressiveMotion
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The look on a face; [Own] is the one that was picked for it. */
internal enum class FaceMood { Own, Startled, Dizzy, EyesShut }

/**
 * What makes a face alive: it blinks, looks about and minds being poked. All of it is read while
 * drawing, so a blink redraws one face, and between blinks no frame runs.
 */
@Stable
class FaceLife internal constructor() {
    /** 1 open, 0 shut. */
    internal val lids = Animatable(1f)
    internal val gazeX = Animatable(0f)
    internal val gazeY = Animatable(0f)

    /** 1 pressed flat, 0 its own shape; springs through both. */
    internal val squash = Animatable(0f)

    /** 0 to 1 through a dizzy spell. */
    internal val spell = Animatable(0f)
    internal var mood by mutableStateOf(FaceMood.Own)
        private set

    private var pokes = 0
    private var lastPoke = 0L
    private var recovering: Job? = null

    /** How far the head rolls while dizzy, in degrees. */
    internal val roll: Float
        get() = if (mood == FaceMood.Dizzy) sin(spell.value * 6f * PI.toFloat()) * 14f * (1f - spell.value) else 0f

    /** Startles it; the fifth in a row makes it dizzy. */
    internal fun poke(scope: CoroutineScope, still: Boolean) {
        if (!still) scope.launch {
            squash.snapTo(1f)
            squash.animateTo(0f, spring(dampingRatio = 0.28f, stiffness = Spring.StiffnessMediumLow))
        }
        if (mood == FaceMood.Dizzy) return
        val now = SystemClock.uptimeMillis()
        pokes = if (now - lastPoke < 900) pokes + 1 else 1
        lastPoke = now
        val dizzy = pokes >= 5
        if (dizzy) pokes = 0
        recovering?.cancel()
        recovering = scope.launch {
            mood = if (dizzy) FaceMood.Dizzy else FaceMood.Startled
            if (dizzy && !still) {
                spell.snapTo(0f)
                spell.animateTo(1f, tween(2_800, easing = LinearEasing))
            } else delay(if (dizzy) 2_800 else 750)
            mood = FaceMood.Own
        }
    }

    internal suspend fun live() {
        while (true) {
            // Random, so a row of faces never blinks in step.
            delay(Random.nextLong(1_800, 5_200))
            if (Random.nextInt(3) == 0) glance() else blink()
            if (Random.nextInt(5) == 0) blink()
        }
    }

    private suspend fun blink() {
        lids.animateTo(0f, tween(70))
        lids.animateTo(1f, tween(130))
    }

    private suspend fun glance() {
        val look = spring<Float>(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMedium)
        suspend fun towards(x: Float, y: Float) = coroutineScope {
            launch { gazeX.animateTo(x, look) }
            launch { gazeY.animateTo(y, look) }
        }
        towards(if (Random.nextBoolean()) 1f else -1f, Random.nextInt(-1, 2) * 0.6f)
        delay(Random.nextLong(500, 1_300))
        towards(0f, 0f)
    }
}

/** A life of its own for one face. With animations off it holds still. */
@Composable
fun rememberFaceLife(): FaceLife {
    val life = remember { FaceLife() }
    val still = ExpressiveMotion.reducedMotion()
    LaunchedEffect(life, still) { if (!still) life.live() }
    return life
}
