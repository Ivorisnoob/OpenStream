package com.ivor.openstream.presentation.components

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.ColorUtils

/** Turns words into shapes, for lettering that is sized by what it looks like and not by its font size. */
internal class Lettering(typeface: Typeface) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.typeface = typeface
        textSize = DRAWN_AT
    }

    /** Lettering fonts carry few letters; a word with one missing has to be written another way. */
    fun canWrite(text: String): Boolean = text.all { it.isWhitespace() || paint.hasGlyph("$it") }

    /** The outline of [text], standing on nought. It can be scaled to any size. */
    fun outline(text: String): Path =
        android.graphics.Path().also { paint.getTextPath(text, 0, text.length, 0f, 0f, it) }.asComposePath()

    private companion object {
        const val DRAWN_AT = 200f
    }
}

/** The same colour at another [lightness], lively enough to be told from its neighbours. */
internal fun Color.lit(lightness: Float): Color {
    val hsl = FloatArray(3)
    ColorUtils.colorToHSL(toArgb(), hsl)
    hsl[1] = hsl[1].coerceIn(0.45f, 0.8f)
    hsl[2] = lightness
    return Color(ColorUtils.HSLToColor(hsl))
}
