package com.ivor.openstream.presentation.components

import android.os.Build
import android.view.Window
import android.view.WindowManager
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.core.graphics.Insets
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

/**
 * The "Ignore safe areas" setting, provided at the app root so screens that take the window over
 * for a while (the fullscreen player) hand it back the way the viewer chose.
 */
val LocalIgnoreSafeAreas = staticCompositionLocalOf { false }

/**
 * The app's resting window: edge-to-edge always; with [ignoreSafeAreas] the status and navigation
 * bars are also hidden (an edge swipe shows them for a moment) and the window may draw into the
 * camera cutout.
 *
 * Hiding the bars is what frees their space. Android then reports their insets as zero, so every
 * inset-aware layout moves into it on its own. Their insets are not rewritten by hand: where
 * Android will not hide the bars (split screen, a freeform or desktop window) they keep their
 * insets and nothing ends up drawn under a bar that is still there to take the touch.
 */
fun applyAppWindowChrome(window: Window, ignoreSafeAreas: Boolean) {
    WindowCompat.setDecorFitsSystemWindows(window, false)
    val controller = WindowInsetsControllerCompat(window, window.decorView)
    if (ignoreSafeAreas) {
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
    } else {
        controller.show(WindowInsetsCompat.Type.systemBars())
    }
    setCutoutMode(window, drawIntoCutout = ignoreSafeAreas)
}

/** Fullscreen video: bars hidden until an edge swipe, picture into the cutout. */
fun applyImmersiveWindowChrome(window: Window) {
    WindowCompat.setDecorFitsSystemWindows(window, false)
    val controller = WindowInsetsControllerCompat(window, window.decorView)
    controller.hide(WindowInsetsCompat.Type.systemBars())
    controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
    setCutoutMode(window, drawIntoCutout = true)
}

/**
 * Hides the bars again after something brought them back. Android shows them whenever another
 * window takes focus (a dialog, a sheet, the keyboard, the recents screen) and does not hide them
 * when focus returns, so without this the setting quietly undid itself after the first dialog.
 */
fun reassertHiddenBars(window: Window) {
    WindowInsetsControllerCompat(window, window.decorView).hide(WindowInsetsCompat.Type.systemBars())
}

/**
 * [this] with the camera cutout reported as no inset, so content can use the area beside a notch
 * or punch-hole. Only the cutout: the bars follow their own visibility (see
 * [applyAppWindowChrome]), and the keyboard and the system gesture areas are left alone so typing
 * still lifts content and edge gestures still reach the system.
 */
fun WindowInsetsCompat.withoutCutout(): WindowInsetsCompat =
    WindowInsetsCompat.Builder(this)
        .setInsets(WindowInsetsCompat.Type.displayCutout(), Insets.NONE)
        .build()

/**
 * Lets the window use the area beside a notch or punch-hole instead of letterboxing around it.
 * Android 15+ already draws there for edge-to-edge apps; this covers older versions. Off is the
 * theme's own `shortEdges`, not the platform default: the player used to reset it to default on
 * the way out, which letterboxed the rest of the app on Android 9 to 14 after the first video.
 */
private fun setCutoutMode(window: Window, drawIntoCutout: Boolean) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return
    val mode = when {
        !drawIntoCutout -> WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.R -> WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        else -> WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
    }
    if (window.attributes.layoutInDisplayCutoutMode != mode) {
        window.attributes = window.attributes.apply { layoutInDisplayCutoutMode = mode }
    }
}
