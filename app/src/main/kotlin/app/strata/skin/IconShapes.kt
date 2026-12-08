package app.strata.skin

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sign
import kotlin.math.sin

/** The outline of the badge behind a file icon. [corner] is the skin's own thumbnail corner, for [IconShape.SKIN]. */
fun IconShape.toShape(corner: Dp): Shape = when (this) {
    IconShape.SKIN -> RoundedCornerShape(corner)
    IconShape.CIRCLE -> CircleShape
    IconShape.SQUIRCLE -> Squircle
    IconShape.HEXAGON -> Hexagon
    IconShape.SCALLOP -> Scallop
    IconShape.DIAMOND -> Diamond
    IconShape.SHIELD -> Shield
}

/** A superellipse: rounder than a rounded square, squarer than a circle. */
private val Squircle = GenericShape { size, _ ->
    val rx = size.width / 2f
    val ry = size.height / 2f
    val steps = 72
    for (i in 0..steps) {
        val t = 2.0 * PI * i / steps
        val c = cos(t)
        val s = sin(t)
        val x = rx + rx * sign(c).toFloat() * abs(c).pow(0.5).toFloat()
        val y = ry + ry * sign(s).toFloat() * abs(s).pow(0.5).toFloat()
        if (i == 0) moveTo(x, y) else lineTo(x, y)
    }
    close()
}

/** Six sides, a point at the top and the bottom, with the corners eased off. */
private val Hexagon = GenericShape { size, _ ->
    val cx = size.width / 2f
    val cy = size.height / 2f
    val points = (0 until 6).map { i ->
        val a = PI / 3.0 * i - PI / 2.0
        (cx + cx * cos(a)).toFloat() to (cy + cy * sin(a)).toFloat()
    }
    roundedPolygon(points, 0.18f)
}

/** A square on its point, with the corners eased off. */
private val Diamond = GenericShape { size, _ ->
    val cx = size.width / 2f
    val cy = size.height / 2f
    roundedPolygon(listOf(cx to 0f, size.width to cy, cx to size.height, 0f to cy), 0.2f)
}

/** A round badge with eight soft bumps, like a cookie cutter. */
private val Scallop = GenericShape { size, _ ->
    val cx = size.width / 2f
    val cy = size.height / 2f
    val bumps = 8
    val steps = 96
    for (i in 0..steps) {
        val t = 2.0 * PI * i / steps
        val r = 0.92 + 0.08 * cos(bumps * t)
        val x = (cx + cx * r * cos(t)).toFloat()
        val y = (cy + cy * r * sin(t)).toFloat()
        if (i == 0) moveTo(x, y) else lineTo(x, y)
    }
    close()
}

/** Flat on top with rounded shoulders, coming to a point at the bottom. */
private val Shield = GenericShape { size, _ ->
    val w = size.width
    val h = size.height
    val r = w * 0.22f
    moveTo(r, 0f)
    lineTo(w - r, 0f)
    quadraticTo(w, 0f, w, r)
    lineTo(w, h * 0.5f)
    quadraticTo(w, h * 0.82f, w / 2f, h)
    quadraticTo(0f, h * 0.82f, 0f, h * 0.5f)
    lineTo(0f, r)
    quadraticTo(0f, 0f, r, 0f)
    close()
}

/** Joins [points] with straight sides, rounding each corner over [ease] of the side's length. */
private fun androidx.compose.ui.graphics.Path.roundedPolygon(points: List<Pair<Float, Float>>, ease: Float) {
    val n = points.size
    for (i in 0 until n) {
        val (px, py) = points[(i + n - 1) % n]
        val (x, y) = points[i]
        val (nx, ny) = points[(i + 1) % n]
        val inX = x + (px - x) * ease
        val inY = y + (py - y) * ease
        val outX = x + (nx - x) * ease
        val outY = y + (ny - y) * ease
        if (i == 0) moveTo(inX, inY) else lineTo(inX, inY)
        quadraticTo(x, y, outX, outY)
    }
    close()
}
