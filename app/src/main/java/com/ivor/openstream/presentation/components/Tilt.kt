package com.ivor.openstream.presentation.components

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.display.DisplayManager
import android.view.Display
import android.view.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlin.math.abs

/**
 * How the phone is being held, for artwork that moves with it: [x] and [y] run from -1 to 1. Level is
 * however the viewer is holding it, because the resting pose follows the hand. The sensor runs only
 * while something on screen uses it.
 */
@Stable
class Tilt private constructor(context: Context) : SensorEventListener {
    var x by mutableFloatStateOf(0f)
        private set
    var y by mutableFloatStateOf(0f)
        private set

    private val sensors = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    private val sensor = sensors?.getDefaultSensor(Sensor.TYPE_GRAVITY) ?: sensors?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private val display = (context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager)?.getDisplay(Display.DEFAULT_DISPLAY)
    private var users = 0
    private var resting = false
    private var restX = 0f
    private var restY = 0f

    val isAvailable: Boolean get() = sensor != null

    fun begin() {
        if (++users == 1 && sensor != null) sensors?.registerListener(this, sensor, SensorManager.SENSOR_DELAY_GAME)
    }

    fun end() {
        users = (users - 1).coerceAtLeast(0)
        if (users > 0) return
        sensors?.unregisterListener(this)
        resting = false
        x = 0f
        y = 0f
    }

    override fun onSensorChanged(event: SensorEvent) {
        val sideways = event.values[0] / SensorManager.GRAVITY_EARTH
        val upright = event.values[1] / SensorManager.GRAVITY_EARTH
        // The sensor speaks in the phone's own axes; these are the screen's, whichever way it is turned.
        val (across, down) = when (display?.rotation) {
            Surface.ROTATION_90 -> upright to -sideways
            Surface.ROTATION_180 -> sideways to upright
            Surface.ROTATION_270 -> -upright to sideways
            else -> -sideways to -upright
        }
        if (!resting) {
            resting = true
            restX = across
            restY = down
        }
        restX += (across - restX) * 0.02f
        restY += (down - restY) * 0.02f
        val nextX = ((across - restX) * 3f).coerceIn(-1f, 1f)
        val nextY = ((down - restY) * 3f).coerceIn(-1f, 1f)
        // Small tremors aren't worth redrawing for.
        if (abs(nextX - x) < 0.01f && abs(nextY - y) < 0.01f) return
        x += (nextX - x) * 0.16f
        y += (nextY - y) * 0.16f
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    companion object {
        @Volatile
        private var shared: Tilt? = null

        fun get(context: Context): Tilt = shared ?: synchronized(this) {
            shared ?: Tilt(context.applicationContext).also { shared = it }
        }
    }
}

/** The phone's tilt while this is on screen, or null with "Remove animations" on or no sensor. */
@Composable
fun rememberTilt(): Tilt? {
    val context = LocalContext.current
    val tilt = remember { Tilt.get(context) }
    if (ExpressiveMotion.reducedMotion() || !tilt.isAvailable) return null
    LifecycleResumeEffect(tilt) {
        tilt.begin()
        onPauseOrDispose { tilt.end() }
    }
    return tilt
}

/**
 * Lets a picture that fills its frame slide a little inside it as the phone moves, as if it were
 * further away than the words on top. It is drawn slightly larger, so its edges never show.
 */
fun Modifier.floating(tilt: Tilt?, travel: Dp = 14.dp): Modifier = if (tilt == null) this else graphicsLayer {
    scaleX = 1.09f
    scaleY = 1.09f
    translationX = -tilt.x * travel.toPx()
    translationY = -tilt.y * travel.toPx()
}

/** Leans a card with the phone and moves a soft shine across it, like a glossy print. */
fun Modifier.glossy(tilt: Tilt?, shape: Shape): Modifier = if (tilt == null) this else this
    .graphicsLayer {
        rotationY = tilt.x * 7f
        rotationX = -tilt.y * 6f
        cameraDistance = 14f * density
        this.shape = shape
        clip = true
    }
    .drawWithContent {
        drawContent()
        val x = tilt.x
        val y = tilt.y
        drawRect(
            Brush.linearGradient(
                0.25f to Color.Transparent, 0.5f to Color.White.copy(alpha = 0.22f), 0.75f to Color.Transparent,
                start = Offset((x - 0.4f) * size.width, (y - 0.4f) * size.height),
                end = Offset((x + 1.4f) * size.width, (y + 1.4f) * size.height)
            ),
            alpha = (abs(x) + abs(y)).coerceAtMost(1f),
            blendMode = BlendMode.Plus
        )
    }
