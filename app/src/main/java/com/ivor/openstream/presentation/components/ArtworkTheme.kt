package com.ivor.openstream.presentation.components

import androidx.compose.animation.core.Animatable
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import com.ivor.openstream.data.images.ArtworkColors
import com.ivor.openstream.ui.theme.LocalAmoledBlack
import com.ivor.openstream.ui.theme.artworkColorScheme
import com.ivor.openstream.ui.theme.lerpScheme
import com.ivor.openstream.ui.theme.withAmoledSurfaces

/** The poster's own colour, or null until it is known (and for black and white artwork). */
@Composable
fun rememberArtworkSeed(path: String?): Color? {
    val context = LocalContext.current
    var seed by remember(path) { mutableStateOf(ArtworkColors.known(context, path)) }
    LaunchedEffect(path) { if (seed == null) seed = ArtworkColors.find(context, path) }
    return seed?.let(::Color)
}

/** The scheme for the artwork at [path], or the app's own while there is none. */
@Composable
fun rememberArtworkScheme(path: String?, dark: Boolean? = null): ColorScheme {
    val base = MaterialTheme.colorScheme
    val seed = rememberArtworkSeed(path)
    val amoled = LocalAmoledBlack.current
    val isDark = dark ?: (base.background.luminance() < 0.5f)
    return remember(seed, base, isDark, amoled) {
        if (seed == null) base
        else artworkColorScheme(seed, isDark).let { if (isDark && amoled) it.withAmoledSurfaces() else it }
    }
}

/**
 * Puts [content] in the colours of a poster. Colours that are already known are there from the
 * first frame; ones worked out later fade in.
 */
@Composable
fun ArtworkTheme(path: String?, dark: Boolean? = null, content: @Composable () -> Unit) {
    val target = rememberArtworkScheme(path, dark)
    val spec = ExpressiveMotion.effectsSpec<Float>()
    val fade = remember { Animatable(1f) }
    var from by remember { mutableStateOf(target) }
    var to by remember { mutableStateOf(target) }
    LaunchedEffect(target) {
        if (target == to) return@LaunchedEffect
        from = lerpScheme(from, to, fade.value)
        fade.snapTo(0f)
        to = target
        fade.animateTo(1f, spec)
    }
    val scheme = lerpScheme(from, to, fade.value)
    MaterialTheme(colorScheme = scheme) {
        CompositionLocalProvider(LocalContentColor provides scheme.onSurface, content = content)
    }
}

/** Puts [content] in a scheme made from one [seed] colour, for things that have a colour of their own. */
@Composable
fun SeedTheme(seed: Color, content: @Composable () -> Unit) {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val scheme = remember(seed, dark) { artworkColorScheme(seed, dark) }
    MaterialTheme(colorScheme = scheme) {
        CompositionLocalProvider(LocalContentColor provides scheme.onSurface, content = content)
    }
}
