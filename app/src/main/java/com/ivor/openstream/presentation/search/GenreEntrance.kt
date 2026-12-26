package com.ivor.openstream.presentation.search

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.ivor.openstream.domain.model.BrowseGenre
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin

/** How a genre's name arrives when its page opens, in the manner of its films. */
internal enum class GenreEntrance { SLASH, SLAM, WOBBLE, CURTAIN, WARP, WRITE, DRIP, SPOTLIGHT, TYPE, GLITCH, BOUNCE, SHUTTER }

internal const val ENTRANCE_MS = 850

internal val BrowseGenre.entrance: GenreEntrance
    get() = when (this) {
        BrowseGenre.ANIME -> GenreEntrance.SLASH
        BrowseGenre.ACTION -> GenreEntrance.SLAM
        BrowseGenre.COMEDY -> GenreEntrance.WOBBLE
        BrowseGenre.DRAMA -> GenreEntrance.CURTAIN
        BrowseGenre.SCI_FI -> GenreEntrance.WARP
        BrowseGenre.ROMANCE -> GenreEntrance.WRITE
        BrowseGenre.HORROR -> GenreEntrance.DRIP
        BrowseGenre.MYSTERY -> GenreEntrance.SPOTLIGHT
        BrowseGenre.CRIME -> GenreEntrance.TYPE
        BrowseGenre.THRILLER -> GenreEntrance.GLITCH
        BrowseGenre.ANIMATION, BrowseGenre.FAMILY -> GenreEntrance.BOUNCE
        BrowseGenre.DOCUMENTARY -> GenreEntrance.SHUTTER
    }

/**
 * Draws a name that fills [word], [t] of the way through its [entrance]: nothing at 0, at rest at 1.
 * [name] draws the name itself, see-through by the first value and in another colour by the second.
 */
internal fun DrawScope.arrive(entrance: GenreEntrance, t: Float, word: Rect, name: DrawScope.(Float, Color?) -> Unit) {
    if (t <= 0f || word.isEmpty) return
    if (t >= 1f) return name(1f, null)
    val foot = Offset(word.center.x, word.bottom)
    val soft = 1f - (1f - t) * (1f - t) * (1f - t)
    when (entrance) {
        // Falls towards the page, lands hard and shakes.
        GenreEntrance.SLAM -> {
            val landing = 0.3f
            if (t < landing) {
                val fall = t / landing
                scale(lerp(2.4f, 1f, fall * fall), word.center) { name(fall, null) }
            } else {
                val after = (t - landing) / (1f - landing)
                val shake = (1f - after) * (1f - after)
                translate(sin(after * 28f) * shake * 9.dp.toPx(), cos(after * 23f) * shake * 6.dp.toPx()) { name(1f, null) }
            }
        }
        // Wet paint: every strip runs down at its own speed.
        GenreEntrance.DRIP -> {
            val strips = 16
            val wide = word.width / strips
            val end = CornerRadius(wide / 2)
            val paint = Path()
            repeat(strips) { strip ->
                val wait = chance(strip, 3) * 0.4f
                val run = ((t - wait) / (1f - 0.4f)).coerceIn(0f, 1f)
                if (run > 0f) {
                    val left = word.left + strip * wide
                    val bottom = word.top + (word.height + wide) * run * run
                    paint.addRoundRect(RoundRect(Rect(left - 0.5f, word.top - wide, left + wide + 0.5f, bottom), end))
                }
            }
            clipPath(paint) { name(1f, null) }
        }
        // A bad signal: slices jump sideways and the colours come apart.
        GenreEntrance.GLITCH -> {
            val slices = 7
            val frame = (t * 13).toInt()
            val strength = 1f - t
            val tall = word.height / slices
            repeat(slices) { slice ->
                val jump = (chance(slice, frame) - 0.5f) * strength * word.height * 0.8f
                val top = word.top + slice * tall
                clipRect(0f, top, size.width, top + tall) {
                    if (t > 0.35f || chance(frame, slice + 40) > 0.4f) {
                        translate(jump - strength * 7.dp.toPx()) { name(0.75f, Color.Cyan) }
                        translate(jump + strength * 7.dp.toPx()) { name(0.75f, Color.Red) }
                        translate(jump) { name(1f, null) }
                    }
                }
            }
        }
        // Lights stretched into lines that snap back into letters.
        GenreEntrance.WARP -> scale(lerp(3.5f, 1f, soft), lerp(0.12f, 1f, soft), word.center) { name((t * 2f).coerceAtMost(1f), null) }
        // A torch finds it, then lights all of it.
        GenreEntrance.SPOTLIGHT -> {
            val centre = Offset(lerp(word.left, word.center.x, soft), word.center.y)
            val beam = Path().apply { addOval(Rect(centre, lerp(word.height * 0.35f, word.width * 0.6f + word.height, t * t))) }
            clipPath(beam) { name(1f, null) }
        }
        // One cut, from corner to corner.
        GenreEntrance.SLASH -> {
            val edge = word.left + (word.width + word.height) * soft
            val cut = Path().apply {
                moveTo(word.left - word.height, word.top)
                lineTo(edge, word.top)
                lineTo(edge - word.height, word.bottom)
                lineTo(word.left - word.height, word.bottom)
                close()
            }
            clipPath(cut) { translate((soft - 1f) * 24.dp.toPx()) { name(1f, null) } }
        }
        GenreEntrance.CURTAIN -> {
            val open = word.width / 2 * soft
            clipRect(word.center.x - open, 0f, word.center.x + open, size.height) { name(1f, null) }
        }
        GenreEntrance.SHUTTER -> {
            val open = word.height / 2 * soft
            clipRect(0f, word.center.y - open, size.width, word.center.y + open) { name(1f, null) }
        }
        GenreEntrance.WRITE -> clipRect(0f, 0f, word.left + word.width * t * (2f - t), size.height) { name(1f, null) }
        GenreEntrance.TYPE -> clipRect(0f, 0f, word.left + word.width * ceil(t * 8f) / 8f, size.height) { name(1f, null) }
        GenreEntrance.BOUNCE -> {
            val stretch = 1f - exp(-5f * t) * cos(13f * t)
            scale(1f + (1f - stretch) * 0.25f, stretch, foot) { name(1f, null) }
        }
        GenreEntrance.WOBBLE -> rotate(sin(t * 20f) * exp(-4f * t) * 9f, foot) {
            scale(1f - exp(-9f * t), foot) { name(1f, null) }
        }
    }
}

/** The same number between 0 and 1 for the same two, so a frame drawn twice looks the same. */
private fun chance(a: Int, b: Int): Float {
    val wave = sin(a * 12.9898f + b * 78.233f) * 437.58f
    return wave - kotlin.math.floor(wave)
}
