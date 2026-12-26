@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.ivor.openstream.presentation.profiles

import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.luminance
import androidx.graphics.shapes.RoundedPolygon
import com.ivor.openstream.domain.model.StreamFace
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin

/**
 * One colour a face comes in. These are the character's own, the same in every theme, because it is
 * somebody's picture. [accent] colours cheeks and clothes, and the pages about that person.
 */
internal class FaceColor(val fill: Color, val ink: Color, val accent: Color)

/** Saved by place: add to the end only. */
internal val FaceColors = listOf(
    FaceColor(Color(0xFFFFC59E), Color(0xFF5A2E1F), Color(0xFFFF7A4D)), // apricot
    FaceColor(Color(0xFFFF8F7F), Color(0xFF4A1512), Color(0xFFD93A3A)), // tomato
    FaceColor(Color(0xFFFFE07A), Color(0xFF5C4300), Color(0xFFF2932E)), // butter
    FaceColor(Color(0xFF9FD0FF), Color(0xFF12345C), Color(0xFF3F86E0)), // sky
    FaceColor(Color(0xFFC9B2FF), Color(0xFF33216B), Color(0xFF8A5CF0)), // grape
    FaceColor(Color(0xFFFFADD0), Color(0xFF5E1A3C), Color(0xFFF0508F)), // bubblegum
    FaceColor(Color(0xFFBFE08A), Color(0xFF2F4512), Color(0xFF6FA52E)), // apple
    FaceColor(Color(0xFF8FE3DC), Color(0xFF0C4446), Color(0xFF1FA39D)), // lagoon
    FaceColor(Color(0xFFEDB0F5), Color(0xFF51195C), Color(0xFFBF4CD4)), // orchid
    FaceColor(Color(0xFFFBEBD3), Color(0xFF4A3B2A), Color(0xFFE0A15C)), // cream
    FaceColor(Color(0xFF2B2F55), Color(0xFFEEF0FF), Color(0xFF7C83F5)), // midnight
    FaceColor(Color(0xFF3A343F), Color(0xFFF5EFFA), Color(0xFFE8697A)) // cinema dark
)

internal val StreamFace.colors: FaceColor get() = FaceColors[Math.floorMod(color, FaceColors.size)]

/** Saved by place: add to the end only. */
private val FaceShapes: List<() -> RoundedPolygon> = listOf(
    { MaterialShapes.Circle },
    { MaterialShapes.Cookie9Sided },
    { MaterialShapes.Sunny },
    { MaterialShapes.Clover4Leaf },
    { MaterialShapes.Pill },
    { MaterialShapes.Flower },
    { MaterialShapes.Gem },
    { MaterialShapes.Cookie6Sided },
    { MaterialShapes.SoftBurst },
    { MaterialShapes.Puffy },
    { MaterialShapes.Ghostish },
    { MaterialShapes.Heart },
    { MaterialShapes.Arch },
    { MaterialShapes.Cookie4Sided },
    { MaterialShapes.Bun }
)

/** The heart's place in [FaceShapes]. */
private const val HEART = 11

internal val StreamFace.polygon: RoundedPolygon get() = FaceShapes[Math.floorMod(shape, FaceShapes.size)]()

/** How much of the picture the body takes, and where it starts; the rest is room for ears and hats. */
internal const val BODY = 0.80f
internal const val BODY_LEFT = 0.10f
internal const val BODY_TOP = 0.20f

/** Where a shape's top edge is above a few places, so ears and hats sit on it whatever it is. */
internal class FaceHead(polygon: RoundedPolygon) {
    private val points = polygon.cubics.flatMap { c ->
        List(12) { step ->
            val t = step / 12f
            val u = 1 - t
            Offset(
                u * u * u * c.anchor0X + 3 * u * u * t * c.control0X + 3 * u * t * t * c.control1X + t * t * t * c.anchor1X,
                u * u * u * c.anchor0Y + 3 * u * u * t * c.control0Y + 3 * u * t * t * c.control1Y + t * t * t * c.anchor1Y
            )
        }
    }

    private fun topAt(x: Float): Float = points.indices.mapNotNull { i ->
        val a = points[i]
        val b = points[(i + 1) % points.size]
        if (a.x == b.x || (a.x - x) * (b.x - x) > 0) null else a.y + (b.y - a.y) * (x - a.x) / (b.x - a.x)
    }.minOrNull() ?: 0f

    val middle = topAt(0.5f)
    val catEars = floatArrayOf(topAt(0.25f), topAt(0.75f))
    val bearEars = floatArrayOf(topAt(0.21f), topAt(0.79f))
    val bow = topAt(0.70f)
}

/** Draws in body units: 0 to 1 is the body, and less than 0 is above it. */
private class Pen(val scope: DrawScope) {
    val unit = scope.size.minDimension * BODY
    private val left = scope.size.width * BODY_LEFT
    private val top = scope.size.height * BODY_TOP
    private var zoom = 1f
    private var pivotX = 0.5f
    private var pivotY = 0.5f

    /** Draws bigger from here on, around a point. */
    fun zoom(by: Float, x: Float = 0.5f, y: Float = 0.5f) {
        zoom = by
        pivotX = x
        pivotY = y
    }

    fun at(x: Float, y: Float) = Offset(left + (pivotX + (x - pivotX) * zoom) * unit, top + (pivotY + (y - pivotY) * zoom) * unit)
    fun length(value: Float) = value * zoom * unit
    private fun size(w: Float, h: Float) = Size(length(w), length(h))
    private fun stroke(width: Float) = Stroke(length(width), cap = StrokeCap.Round, join = StrokeJoin.Round)

    fun circle(x: Float, y: Float, radius: Float, color: Color) = scope.drawCircle(color, length(radius), at(x, y))
    fun ring(x: Float, y: Float, radius: Float, width: Float, color: Color) = scope.drawCircle(color, length(radius), at(x, y), style = stroke(width))
    fun oval(x: Float, y: Float, w: Float, h: Float, color: Color) = scope.drawOval(color, at(x, y), size(w, h))
    fun arc(x: Float, y: Float, w: Float, h: Float, start: Float, sweep: Float, color: Color, width: Float = 0.035f) =
        scope.drawArc(color, start, sweep, false, at(x, y), size(w, h), style = stroke(width))

    /** The lower half of an oval, filled. */
    fun bowl(x: Float, y: Float, w: Float, h: Float, color: Color) = scope.drawArc(color, 0f, 180f, true, at(x, y), size(w, h))
    fun box(x: Float, y: Float, w: Float, h: Float, corner: Float, color: Color) =
        scope.drawRoundRect(color, at(x, y), size(w, h), CornerRadius(length(corner)))

    private fun path(points: List<Offset>) = Path().apply {
        points.forEachIndexed { i, p -> at(p.x, p.y).let { if (i == 0) moveTo(it.x, it.y) else lineTo(it.x, it.y) } }
    }

    fun fill(color: Color, points: List<Offset>) = scope.drawPath(path(points).apply { close() }, color)
    fun line(color: Color, width: Float, points: List<Offset>) = scope.drawPath(path(points), color, style = stroke(width))
}

private fun points(vararg xy: Float) = List(xy.size / 2) { Offset(xy[it * 2], xy[it * 2 + 1]) }

private const val LEFT_EYE = 0.36f
private const val RIGHT_EYE = 0.64f
private const val EYE_LINE = 0.46f
private const val MOUTH_LINE = 0.61f

private const val CAT_EARS = 1
private const val BEAR_EARS = 2
private const val CINEMA_GLASSES = 3
private const val POPCORN = 4
private const val ANTENNAS = 5
private const val MASK = 6
private const val CROWN = 7
private const val BOW = 8
private const val SPROUT = 9
private const val HEADPHONES = 10
private const val GLASSES = 11
private const val BERET = 12

private val Red = Color(0xFFE5383B)
private val Blue = Color(0xFF1FA9E0)
private val Gold = Color(0xFFF7BE2C)
private val Butter = Color(0xFFFFF3CF)
private val MaskPupil = Color(0xFF26222C)

/**
 * Draws [face] into the whole of the scope.
 *
 * @param body the outline of its shape, already [BODY] of the picture's size.
 * @param edge drawn around a body that would vanish into the page; null when it stands out.
 */
internal fun DrawScope.drawStreamFace(face: StreamFace, body: Outline, head: FaceHead, life: FaceLife?, mood: FaceMood, edge: Color?) {
    val pen = Pen(this)
    val colors = face.colors
    val extra = Math.floorMod(face.extra, StreamFace.EXTRAS)
    // A heart is widest higher up.
    val lift = if (Math.floorMod(face.shape, StreamFace.SHAPES) == HEART) -0.03f else 0f
    val gazeX = life?.gazeX?.value ?: 0f
    val gazeY = life?.gazeY?.value ?: 0f

    pen.wornBehind(extra, head, colors)
    translate(size.width * BODY_LEFT, size.height * BODY_TOP) {
        drawOutline(body, colors.fill)
        if (edge != null) drawOutline(body, edge, style = Stroke(size.minDimension * 0.012f))
    }

    pen.zoom(1.16f, y = 0.53f + lift)
    if (face.blush) for (x in floatArrayOf(0.24f, 0.76f)) {
        pen.oval(x - 0.065f, MOUTH_LINE + lift - 0.075f, 0.13f, 0.095f, colors.accent.copy(alpha = 0.45f))
    }
    val eyeLine = EYE_LINE + lift
    if (extra == MASK) pen.mask(eyeLine, colors.accent)
    if (extra == CINEMA_GLASSES) pen.cinemaGlasses(eyeLine)
    else {
        val ink = if (extra == MASK) MaskPupil else colors.ink
        val shine = if (extra == MASK || ink.luminance() < 0.5f) Color.White else colors.fill
        // The mouth goes part of the way with the eyes, which reads as the head turning.
        translate(pen.length(0.04f) * gazeX, pen.length(0.03f) * gazeY) {
            when (mood) {
                FaceMood.Startled -> for (x in floatArrayOf(LEFT_EYE, RIGHT_EYE)) {
                    pen.circle(x, eyeLine - 0.01f, 0.078f, ink)
                    pen.circle(x + 0.026f, eyeLine - 0.04f, 0.028f, shine)
                }
                FaceMood.Dizzy -> pen.dizzyEyes(eyeLine, ink, (life?.spell?.value ?: 0f) * 1080f)
                FaceMood.EyesShut -> pen.eyes(4, eyeLine, ink, shine, 1f)
                FaceMood.Own -> pen.eyes(face.eyes, eyeLine, ink, shine, life?.lids?.value ?: 1f)
            }
        }
    }
    translate(pen.length(0.018f) * gazeX, pen.length(0.013f) * gazeY) {
        val mouthLine = MOUTH_LINE + lift
        when (mood) {
            FaceMood.Startled -> pen.mouth(4, mouthLine, colors)
            FaceMood.Dizzy -> pen.line(colors.ink, 0.032f, List(25) { Offset(0.41f + 0.0075f * it, mouthLine + 0.02f + 0.018f * sin(it / 24f * 6f * PI.toFloat())) })
            else -> pen.mouth(face.mouth, mouthLine, colors)
        }
    }
    if (extra == GLASSES) {
        for (x in floatArrayOf(LEFT_EYE, RIGHT_EYE)) pen.ring(x, eyeLine, 0.105f, 0.026f, colors.ink)
        pen.arc(0.465f, eyeLine - 0.03f, 0.07f, 0.05f, 180f, 180f, colors.ink, 0.026f)
    }
    pen.wornOnTop(extra, head, colors)
}

/** [lids] is how open they are. Eyes drawn as a line are shut already and don't blink. */
private fun Pen.eyes(kind: Int, y: Float, ink: Color, shine: Color, lids: Float) {
    val both = floatArrayOf(LEFT_EYE, RIGHT_EYE)
    fun lidded(draw: () -> Unit) = scope.scale(1f, lids.coerceIn(0.14f, 1f), at(0.5f, y)) { draw() }
    fun smile(x: Float) = arc(x - 0.06f, y - 0.035f, 0.12f, 0.095f, 200f, 140f, ink)
    when (Math.floorMod(kind, StreamFace.EYES)) {
        0 -> lidded { both.forEach { circle(it, y, 0.048f, ink) } }
        1 -> both.forEach(::smile)
        2 -> {
            lidded { circle(LEFT_EYE, y, 0.048f, ink) }
            smile(RIGHT_EYE)
        }
        3 -> lidded {
            both.forEach { x ->
                circle(x, y, 0.074f, ink)
                circle(x + 0.024f, y - 0.027f, 0.026f, shine)
                circle(x - 0.026f, y + 0.03f, 0.013f, shine)
            }
        }
        4 -> both.forEach { x -> arc(x - 0.055f, y - 0.05f, 0.11f, 0.09f, 20f, 140f, ink) }
        5 -> lidded { both.forEach { x -> oval(x - 0.036f, y - 0.065f, 0.072f, 0.13f, ink) } }
        else -> {
            line(ink, 0.035f, points(LEFT_EYE - 0.04f, y - 0.04f, LEFT_EYE + 0.035f, y, LEFT_EYE - 0.04f, y + 0.04f))
            line(ink, 0.035f, points(RIGHT_EYE + 0.04f, y - 0.04f, RIGHT_EYE - 0.035f, y, RIGHT_EYE + 0.04f, y + 0.04f))
        }
    }
}

private fun Pen.dizzyEyes(y: Float, ink: Color, turn: Float) {
    for ((x, way) in listOf(LEFT_EYE to 1f, RIGHT_EYE to -1f)) line(ink, 0.024f, List(31) {
        val angle = (it / 30f * 2.25f * 2f * PI.toFloat() + turn / 180f * PI.toFloat()) * way
        Offset(x + cos(angle) * 0.085f * it / 30f, y + sin(angle) * 0.085f * it / 30f)
    })
}

private fun Pen.mouth(kind: Int, y: Float, colors: FaceColor) {
    val ink = colors.ink
    when (Math.floorMod(kind, StreamFace.MOUTHS)) {
        0 -> arc(0.42f, y - 0.06f, 0.16f, 0.11f, 20f, 140f, ink)
        1 -> {
            bowl(0.405f, y - 0.08f, 0.19f, 0.17f, ink)
            bowl(0.45f, y - 0.01f, 0.10f, 0.075f, colors.accent)
        }
        2 -> {
            arc(0.42f, y - 0.035f, 0.08f, 0.07f, 0f, 180f, ink)
            arc(0.50f, y - 0.035f, 0.08f, 0.07f, 0f, 180f, ink)
        }
        3 -> line(ink, 0.035f, points(0.45f, y + 0.01f, 0.55f, y + 0.01f))
        4 -> oval(0.465f, y - 0.025f, 0.07f, 0.08f, ink)
        5 -> {
            bowl(0.475f, y - 0.005f, 0.085f, 0.12f, colors.accent)
            arc(0.41f, y - 0.07f, 0.18f, 0.12f, 20f, 140f, ink)
        }
        else -> {
            arc(0.42f, y - 0.06f, 0.16f, 0.11f, 20f, 140f, ink)
            fill(if (ink.luminance() < 0.5f) Color.White else colors.accent, points(0.455f, y + 0.035f, 0.495f, y + 0.048f, 0.472f, y + 0.085f))
        }
    }
}

private fun Pen.mask(y: Float, color: Color) {
    val top = List(41) { Offset(0.17f + 0.66f * it / 40f, y - 0.085f - 0.02f * cos(it / 40f * 4f * PI.toFloat())) }
    val bottom = List(41) {
        val t = 1f - it / 40f
        Offset(0.17f + 0.66f * t, y + 0.10f - 0.055f * exp(-((t - 0.5f) / 0.1f).pow(2)) - 0.05f * abs(2 * t - 1).pow(3))
    }
    fill(color, top + bottom)
    for (x in floatArrayOf(LEFT_EYE, RIGHT_EYE)) oval(x - 0.085f, y - 0.075f, 0.17f, 0.15f, Color.White)
}

private fun Pen.cinemaGlasses(y: Float) {
    box(0.17f, y - 0.115f, 0.66f, 0.05f, 0.025f, Color.White)
    for ((x, lens) in listOf(LEFT_EYE to Red, RIGHT_EYE to Blue)) {
        box(x - 0.135f, y - 0.115f, 0.27f, 0.21f, 0.05f, Color.White)
        box(x - 0.105f, y - 0.085f, 0.21f, 0.15f, 0.03f, lens)
        line(Color.White.copy(alpha = 0.6f), 0.022f, points(x - 0.055f, y + 0.02f, x, y - 0.045f))
    }
}

private fun Pen.wornBehind(extra: Int, head: FaceHead, colors: FaceColor) {
    when (extra) {
        CAT_EARS -> for ((i, d) in floatArrayOf(-1f, 1f).withIndex()) {
            val x = 0.5f + d * 0.25f
            val y = head.catEars[i]
            fill(colors.fill, points(x - d * 0.13f, y + 0.07f, x + d * 0.01f, y - 0.17f, x + d * 0.045f, y - 0.19f, x + d * 0.07f, y - 0.17f, x + d * 0.15f, y + 0.16f))
            fill(colors.accent, points(x - d * 0.055f, y + 0.04f, x + d * 0.045f, y - 0.115f, x + d * 0.095f, y + 0.09f))
        }
        BEAR_EARS -> for ((i, d) in floatArrayOf(-1f, 1f).withIndex()) {
            circle(0.5f + d * 0.29f, head.bearEars[i] + 0.02f, 0.12f, colors.fill)
            circle(0.5f + d * 0.29f, head.bearEars[i] + 0.02f, 0.065f, colors.accent)
        }
        ANTENNAS -> for (d in floatArrayOf(-1f, 1f)) {
            line(colors.accent, 0.034f, points(0.5f + d * 0.03f, head.middle + 0.06f, 0.5f + d * 0.19f, head.middle - 0.15f))
            circle(0.5f + d * 0.19f, head.middle - 0.15f, 0.045f, colors.accent)
        }
        HEADPHONES -> arc(0.06f, head.middle - 0.075f, 0.88f, 0.9f, 195f, 150f, colors.accent, 0.055f)
    }
}

private fun Pen.wornOnTop(extra: Int, head: FaceHead, colors: FaceColor) {
    val top = head.middle
    zoom(1.22f, y = top + 0.05f)
    when (extra) {
        POPCORN -> {
            val base = top + 0.07f
            for ((x, y) in listOf(0.40f to 0.185f, 0.5f to 0.215f, 0.60f to 0.185f, 0.45f to 0.16f, 0.55f to 0.16f)) circle(x, base - y, 0.057f, Butter)
            for ((x, y) in listOf(0.42f to 0.2f, 0.52f to 0.235f, 0.6f to 0.2f)) circle(x, base - y, 0.02f, Gold)
            repeat(5) { stripe ->
                fun x(edge: Int, width: Float) = 0.5f + (edge / 5f - 0.5f) * width
                fill(
                    if (stripe % 2 == 0) Red else Color.White,
                    points(x(stripe, 0.28f), base - 0.15f, x(stripe + 1, 0.28f), base - 0.15f, x(stripe + 1, 0.21f), base + 0.02f, x(stripe, 0.21f), base + 0.02f)
                )
            }
        }
        CROWN -> {
            val base = top + 0.06f
            fill(Gold, points(0.36f, base, 0.335f, base - 0.17f, 0.425f, base - 0.095f, 0.5f, base - 0.21f, 0.575f, base - 0.095f, 0.665f, base - 0.17f, 0.64f, base))
            circle(0.335f, base - 0.17f, 0.024f, Gold)
            circle(0.5f, base - 0.21f, 0.024f, Gold)
            circle(0.665f, base - 0.17f, 0.024f, Gold)
            circle(0.43f, base - 0.04f, 0.018f, Red)
            circle(0.5f, base - 0.04f, 0.018f, Blue)
            circle(0.57f, base - 0.04f, 0.018f, Red)
        }
        BOW -> {
            val x = 0.66f
            val y = head.bow + 0.03f
            for (d in floatArrayOf(-1f, 1f)) fill(
                colors.accent,
                points(x + d * 0.01f, y - 0.025f, x + d * 0.10f, y - 0.09f, x + d * 0.145f, y - 0.07f, x + d * 0.145f, y + 0.07f, x + d * 0.10f, y + 0.09f, x + d * 0.01f, y + 0.025f)
            )
            circle(x, y, 0.036f, colors.ink)
        }
        SPROUT -> {
            line(Color(0xFF3F7D2C), 0.03f, points(0.5f, top + 0.03f, 0.5f, top - 0.09f))
            for (d in floatArrayOf(-1f, 1f)) fill(
                Color(0xFF6DBB45),
                List(34) {
                    val upper = it < 17
                    val t = if (upper) it / 16f else (33 - it) / 16f
                    val bend = sin(PI.toFloat() * t) * if (upper) -0.075f else 0.045f
                    Offset(0.5f + d * 0.17f * t, top - 0.09f - 0.05f * t + bend)
                }
            )
        }
        BERET -> {
            val base = top + 0.05f
            line(colors.accent, 0.03f, points(0.52f, base - 0.13f, 0.545f, base - 0.19f))
            fill(colors.accent, List(60) {
                val a = it / 30f * PI.toFloat()
                Offset(0.5f + 0.27f * cos(a) + 0.03f * sin(a), base - 0.05f + 0.095f * sin(a) - 0.02f * cos(a))
            })
        }
        HEADPHONES -> {
            zoom(1f)
            box(0f, 0.36f, 0.12f, 0.25f, 0.055f, colors.accent)
            box(0.88f, 0.36f, 0.12f, 0.25f, 0.055f, colors.accent)
        }
    }
}
