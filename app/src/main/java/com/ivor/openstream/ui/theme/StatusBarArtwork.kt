package com.ivor.openstream.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue

/**
 * How many screens have artwork behind the status bar right now. While any does, the clock and icons
 * are light, whatever the theme. A count, because two screens overlap during a transition.
 */
internal object StatusBarArtwork {
    var claims by mutableIntStateOf(0)
}

/** Call with true while a picture is under the status bar. */
@Composable
fun ArtworkBehindStatusBar(present: Boolean) {
    DisposableEffect(present) {
        if (present) StatusBarArtwork.claims++
        onDispose { if (present) StatusBarArtwork.claims-- }
    }
}
