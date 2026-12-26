package com.ivor.openstream.presentation.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.drawscope.DrawScope

/** What the page on screen paints behind itself, so the side rail can carry the same colours on. */
@Stable
class PageTint {
    var paint by mutableStateOf<(DrawScope.() -> Unit)?>(null)
        internal set
}

val LocalPageTint = staticCompositionLocalOf { PageTint() }

/** Lends this page's background to the rail for as long as the page is there. */
@Composable
fun ShareTint(paint: DrawScope.() -> Unit) {
    val tint = LocalPageTint.current
    val latest by rememberUpdatedState(paint)
    DisposableEffect(tint) {
        val mine: DrawScope.() -> Unit = { latest() }
        tint.paint = mine
        // The next page may have lent its own by now.
        onDispose { if (tint.paint === mine) tint.paint = null }
    }
}
