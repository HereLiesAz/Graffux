@file:Suppress("MagicNumber")

package com.hereliesaz.graffitixr.common.guides

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

/** A point in the guides' space (the editor's world space). A plain pair of floats: no Compose type. */
data class GuidePoint(val x: Float, val y: Float) {
    fun distanceTo(o: GuidePoint): Float = hypot(x - o.x, y - o.y)
}

/**
 * The geometry every guide rule is built from: nearest point on a guide's curve, and the straight directions a
 * directions-guide offers. Pure and JVM-tested.
 */
object GuideGeometry {
    private const val EPS = 1e-6f

    /** The unit vector of an angle in degrees measured from +x toward +y (the screen's y grows down). */
    fun unit(angleDeg: Float): GuidePoint {
        val r = angleDeg * (PI.toFloat() / 180f)
        return GuidePoint(cos(r), sin(r))
    }

    /** The point on an infinite line through [p] with unit direction [d] that is nearest to [q]. */
    fun nearestOnLine(p: GuidePoint, d: GuidePoint, q: GuidePoint): GuidePoint {
        val t = (q.x - p.x) * d.x + (q.y - p.y) * d.y
        return GuidePoint(p.x + d.x * t, p.y + d.y * t)
    }

    /** The point on the segment [a]..[b] nearest to [q]; a zero-length segment is its one point. */
    fun nearestOnSegment(a: GuidePoint, b: GuidePoint, q: GuidePoint): GuidePoint {
        val dx = b.x - a.x
        val dy = b.y - a.y
        val len2 = dx * dx + dy * dy
        if (len2 < EPS) return a
        val t = (((q.x - a.x) * dx + (q.y - a.y) * dy) / len2).coerceIn(0f, 1f)
        return GuidePoint(a.x + dx * t, a.y + dy * t)
    }

    /**
     * The point on the ellipse (centre [c], radii [rx] and [ry], rotated [rotationDeg]) nearest to [q]. Radii below a
     * hair are treated as a hair, so a collapsed ellipse is a (tiny) point, never a division by zero.
     */
    fun nearestOnEllipse(c: GuidePoint, rx: Float, ry: Float, rotationDeg: Float, q: GuidePoint): GuidePoint {
        val a = rx.coerceAtLeast(EPS)
        val b = ry.coerceAtLeast(EPS)
        val u = unit(rotationDeg)
        // Into the ellipse's own frame (x along its rx axis), where it is axis-aligned.
        val dx = q.x - c.x
        val dy = q.y - c.y
        val lx = dx * u.x + dy * u.y
        val ly = -dx * u.y + dy * u.x
        val (ex, ey) = nearestOnAxisAlignedEllipse(a, b, lx, ly)
        return GuidePoint(c.x + ex * u.x - ey * u.y, c.y + ex * u.y + ey * u.x)
    }

    /**
     * The closest point of the ellipse x^2/a^2 + y^2/b^2 = 1 to ([px], [py]). The standard fixed-point iteration on
     * the first quadrant (a handful of rounds converge to float precision), mirrored back by the signs of the point.
     */
    @Suppress("MagicNumber")
    private fun nearestOnAxisAlignedEllipse(a: Float, b: Float, px: Float, py: Float): Pair<Float, Float> {
        val x = abs(px).toDouble()
        val y = abs(py).toDouble()
        var tx = 0.70710678
        var ty = 0.70710678
        repeat(ITERATIONS) {
            val ex = (a * a - b * b) * tx * tx * tx / a
            val ey = (b * b - a * a) * ty * ty * ty / b
            val rx = a * tx - ex
            val ry = b * ty - ey
            val qx = x - ex
            val qy = y - ey
            val r = sqrt(rx * rx + ry * ry)
            val q = sqrt(qx * qx + qy * qy)
            if (q < 1e-12) return@repeat
            tx = ((qx * r / q + ex) / a).coerceIn(0.0, 1.0)
            ty = ((qy * r / q + ey) / b).coerceIn(0.0, 1.0)
            val t = sqrt(tx * tx + ty * ty)
            if (t > 0.0) { tx /= t; ty /= t }
        }
        val sx = if (px < 0f) -1.0 else 1.0
        val sy = if (py < 0f) -1.0 else 1.0
        return (sx * a * tx).toFloat() to (sy * b * ty).toFloat()
    }

    /**
     * The straight directions (unit vectors, each standing for a whole line) a DIRECTIONS guide offers a stroke that
     * starts at [at]. One-point perspective: the ray to its vanishing point, the vertical and the horizontal.
     * Two-point: the ray to each vanishing point and the vertical. Isometric: the vertical and the two 30-degree
     * axes. A vanishing point the stroke starts on gives no ray of its own. Any other kind: none.
     */
    fun directionsAt(guide: DrawingGuide, at: GuidePoint): List<GuidePoint> {
        val dirs = ArrayList<GuidePoint>(MAX_DIRECTIONS)
        fun ray(x: Float, y: Float) {
            val dx = x - at.x
            val dy = y - at.y
            val len = hypot(dx, dy)
            if (len > EPS) dirs += GuidePoint(dx / len, dy / len)
        }
        when (guide.type) {
            GuideKind.PERSPECTIVE_1 -> { ray(guide.x, guide.y); dirs += unit(VERTICAL); dirs += unit(HORIZONTAL) }
            GuideKind.PERSPECTIVE_2 -> { ray(guide.x, guide.y); ray(guide.x2, guide.y2); dirs += unit(VERTICAL) }
            GuideKind.ISOMETRIC -> { dirs += unit(VERTICAL); dirs += unit(ISO_RIGHT); dirs += unit(ISO_LEFT) }
            else -> Unit
        }
        return dirs
    }

    /** The smaller angle, in degrees (0..90), between two lines whose directions are [a] and [b]. */
    fun lineAngleBetween(a: GuidePoint, b: GuidePoint): Float {
        val cross = abs(a.x * b.y - a.y * b.x)
        val dot = abs(a.x * b.x + a.y * b.y)
        return atan2(cross, dot) * (180f / PI.toFloat())
    }

    /** The angle in degrees (from +x toward +y) of the vector ([dx], [dy]). */
    fun angleOf(dx: Float, dy: Float): Float = atan2(dy, dx) * (180f / PI.toFloat())

    const val VERTICAL = 90f
    const val HORIZONTAL = 0f

    /** Isometric axes lean 30 degrees off the horizontal: down-right and down-left in screen space. */
    const val ISO_RIGHT = 30f
    const val ISO_LEFT = 150f

    private const val ITERATIONS = 12
    private const val MAX_DIRECTIONS = 3
}
