package dev.echo.ui.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp
import java.util.Locale
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/*
 * Echo's icon set. Every glyph sits on a 24 x 24 grid and is drawn with a 2 unit line that has
 * round caps and joins, so corners come out soft. Solid shapes (transport buttons, filled
 * hearts) are filled and outlined with the same round line, which rounds their corners too.
 * The signature details are the concentric "echo" arcs (album, radio, podcast, radar, search)
 * and the four-point sparkle from the launcher icon (mixes, Wrapped, sleep).
 *
 * The icons are extension properties on the same receivers and with the same names as the
 * Material icons they replace, so a screen switches by changing its import line only.
 */

private val Ink = SolidColor(Color.Black)

internal const val LINE = 2f

internal class Glyph(private val builder: ImageVector.Builder) {
    /** A stroked outline. */
    fun line(d: String, width: Float = LINE) {
        builder.addPath(
            addPathNodes(d),
            stroke = Ink,
            strokeLineWidth = width,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        )
    }

    /** A filled shape with crisp edges. [holes] cuts inner subpaths out of it. */
    fun solid(d: String, holes: Boolean = false) {
        builder.addPath(
            addPathNodes(d),
            pathFillType = if (holes) PathFillType.EvenOdd else PathFillType.NonZero,
            fill = Ink,
        )
    }

    /** A filled shape whose corners are rounded by a matching outline. */
    fun blob(d: String, width: Float = LINE) {
        builder.addPath(
            addPathNodes(d),
            fill = Ink,
            stroke = Ink,
            strokeLineWidth = width,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        )
    }
}

internal fun glyph(name: String, mirror: Boolean = false, draw: Glyph.() -> Unit): ImageVector =
    ImageVector.Builder("Echo.$name", 24.dp, 24.dp, 24f, 24f, autoMirror = mirror)
        .also { Glyph(it).draw() }
        .build()

private fun n(v: Float) = String.format(Locale.ROOT, "%.2f", v)

private fun pt(p: Pair<Float, Float>) = "${n(p.first)},${n(p.second)}"

/** A point at [deg] degrees, clockwise from three o'clock, as the screen draws angles. */
internal fun polar(cx: Float, cy: Float, r: Float, deg: Float): Pair<Float, Float> {
    val a = Math.toRadians(deg.toDouble())
    return cx + r * cos(a).toFloat() to cy + r * sin(a).toFloat()
}

internal fun circle(cx: Float, cy: Float, r: Float) =
    "M${n(cx - r)},${n(cy)} a${n(r)},${n(r)} 0 1,0 ${n(2 * r)},0 " +
        "a${n(r)},${n(r)} 0 1,0 ${n(-2 * r)},0 Z"

internal fun rect(x: Float, y: Float, w: Float, h: Float, r: Float): String {
    val q = "${n(r)},${n(r)} 0 0,1"
    return "M${n(x + r)},${n(y)} H${n(x + w - r)} a$q ${n(r)},${n(r)} V${n(y + h - r)} " +
        "a$q ${n(-r)},${n(r)} H${n(x + r)} a$q ${n(-r)},${n(-r)} V${n(y + r)} " +
        "a$q ${n(r)},${n(-r)} Z"
}

/** An open arc from [from] to [to] degrees; it runs clockwise when [to] is larger. */
internal fun arc(cx: Float, cy: Float, r: Float, from: Float, to: Float): String {
    val large = if (abs(to - from) > 180f) 1 else 0
    val sweep = if (to > from) 1 else 0
    return "M${pt(polar(cx, cy, r, from))} A${n(r)},${n(r)} 0 $large,$sweep " +
        pt(polar(cx, cy, r, to))
}

/** A chevron arrowhead whose tip sits at [x], [y] and points along [deg]. */
internal fun head(x: Float, y: Float, deg: Float, size: Float = 3.4f): String {
    val back = deg + 180f
    return "M${pt(polar(x, y, size, back - 45f))} L${n(x)},${n(y)} " +
        "L${pt(polar(x, y, size, back + 45f))}"
}

/** An arc that ends in an arrowhead pointing the way it travels. */
internal fun arrowArc(cx: Float, cy: Float, r: Float, from: Float, to: Float): List<String> {
    val (x, y) = polar(cx, cy, r, to)
    val travel = if (to > from) to + 90f else to - 90f
    // Turn the head back along the chord so both arms sit evenly about the curve.
    val bend = if (to > from) -14f else 14f
    return listOf(arc(cx, cy, r, from, to), head(x, y, travel + bend))
}

/** The four-point sparkle of the launcher icon. */
internal fun sparkle(cx: Float, cy: Float, r: Float): String {
    val k = r * .1f
    val top = "${n(cx)},${n(cy - r)}"
    return "M$top Q${n(cx + k)},${n(cy - k)} ${n(cx + r)},${n(cy)} " +
        "Q${n(cx + k)},${n(cy + k)} ${n(cx)},${n(cy + r)} " +
        "Q${n(cx - k)},${n(cy + k)} ${n(cx - r)},${n(cy)} " +
        "Q${n(cx - k)},${n(cy - k)} $top Z"
}

/** A gear outline with [teeth] rounded teeth. */
internal fun gear(cx: Float, cy: Float, outer: Float, inner: Float, teeth: Int): String {
    val step = 360f / teeth
    val sb = StringBuilder()
    for (i in 0 until teeth) {
        val a = i * step - 90f
        val baseA = polar(cx, cy, inner, a - step * .27f)
        val tipA = polar(cx, cy, outer, a - step * .16f)
        val tipB = polar(cx, cy, outer, a + step * .16f)
        val baseB = polar(cx, cy, inner, a + step * .27f)
        val next = polar(cx, cy, inner, a + step - step * .27f)
        sb.append(if (i == 0) "M${pt(baseA)} " else "L${pt(baseA)} ")
        sb.append("L${pt(tipA)} L${pt(tipB)} L${pt(baseB)} ")
        sb.append("A${n(inner)},${n(inner)} 0 0,1 ${pt(next)} ")
    }
    return sb.append("Z").toString()
}

/** Every icon in the set, for tests and the contact sheet. */
internal val allGlyphs: List<ImageVector>
    get() = playerGlyphs + libraryGlyphs + appGlyphs
