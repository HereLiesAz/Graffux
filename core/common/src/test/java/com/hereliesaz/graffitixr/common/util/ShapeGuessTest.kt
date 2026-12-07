@file:Suppress("LongParameterList")

package com.hereliesaz.graffitixr.common.util

import com.hereliesaz.graffitixr.common.util.ShapeGuess.Kind
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Hold-to-shape recognizer (spec/hold-to-shape.md): each shape a hand draws badly must come back as itself. */
class ShapeGuessTest {
    private fun wobble(i: Int, amp: Float) = amp * sin(i * 2.3f)

    private fun line(ax: Float, ay: Float, bx: Float, by: Float, n: Int = 40, amp: Float = 2f) =
        (0..n).map {
            val t = it / n.toFloat()
            Pt(ax + (bx - ax) * t + wobble(it, amp), ay + (by - ay) * t + wobble(it + 3, amp))
        }

    private fun ellipse(cx: Float, cy: Float, rx: Float, ry: Float, tilt: Float = 0f, n: Int = 80, amp: Float = 2f) =
        (0..n).map {
            val t = 2f * PI.toFloat() * it / n
            val u = rx * cos(t) + wobble(it, amp)
            val v = ry * sin(t) + wobble(it + 5, amp)
            Pt(cx + u * cos(tilt) - v * sin(tilt), cy + u * sin(tilt) + v * cos(tilt))
        }

    private fun path(vararg c: Pt, perSide: Int = 20, amp: Float = 2f): List<Pt> {
        val out = ArrayList<Pt>()
        for (s in 1 until c.size) for (k in 0 until perSide) {
            val t = k / perSide.toFloat()
            out.add(Pt(c[s - 1].x + (c[s].x - c[s - 1].x) * t + wobble(out.size, amp),
                c[s - 1].y + (c[s].y - c[s - 1].y) * t + wobble(out.size + 2, amp)))
        }
        out.add(c.last())
        return out
    }

    @Test fun tooFewPointsGivesNothing() {
        assertNull(ShapeGuess.guess(line(0f, 0f, 100f, 0f, n = 3)))
    }

    @Test fun tinyStrokeGivesNothing() {
        assertNull(ShapeGuess.guess(line(0f, 0f, 5f, 0f, n = 20, amp = 0f)))
    }

    @Test fun wobblyLineIsALine() {
        val g = ShapeGuess.guess(line(10f, 10f, 300f, 120f))!!
        assertEquals(Kind.LINE, g.kind)
        assertEquals(10f, g.points.first().x, 3f)
        assertEquals(120f, g.points.last().y, 3f)
    }

    @Test fun lineIsDeadStraight() {
        val g = ShapeGuess.guess(line(0f, 0f, 200f, 50f))!!
        val a = g.points.first(); val b = g.points.last()
        for (p in g.points) {
            val d = kotlin.math.abs((b.y - a.y) * (p.x - a.x) - (b.x - a.x) * (p.y - a.y)) / hypot(b.x - a.x, b.y - a.y)
            assertTrue(d < 0.01f)
        }
    }

    @Test fun roundLoopIsACircle() {
        val g = ShapeGuess.guess(ellipse(200f, 200f, 80f, 80f))!!
        assertEquals(Kind.CIRCLE, g.kind)
        val cx = g.points.dropLast(1).map { it.x }.average().toFloat()
        val cy = g.points.dropLast(1).map { it.y }.average().toFloat()
        val r = g.points.map { hypot(it.x - cx, it.y - cy) }
        assertEquals(r.min(), r.max(), 0.5f)
    }

    @Test fun squashedLoopIsAnEllipseKeepingItsTilt() {
        val g = ShapeGuess.guess(ellipse(200f, 200f, 120f, 50f, tilt = 0.6f))!!
        assertEquals(Kind.ELLIPSE, g.kind)
        val far = g.points.maxBy { hypot(it.x - 200f, it.y - 200f) }
        val ang = kotlin.math.atan2(far.y - 200f, far.x - 200f)
        val folded = ((ang % PI.toFloat()) + PI.toFloat()) % PI.toFloat()
        assertEquals(0.6f, folded, 0.1f)
    }

    @Test fun closedLoopEndsWhereItStarted() {
        val src = ellipse(200f, 200f, 80f, 80f)
        val g = ShapeGuess.guess(src)!!
        assertEquals(g.points.first().x, g.points.last().x, 0.5f)
        assertEquals(g.points.first().y, g.points.last().y, 0.5f)
    }

    @Test fun triangleIsAPolygonWithThreeCorners() {
        val a = Pt(100f, 300f); val b = Pt(300f, 300f); val c = Pt(200f, 120f)
        val g = ShapeGuess.guess(path(a, b, c, a))!!
        assertEquals(Kind.POLYGON, g.kind)
        assertEquals(3, g.corners.size)
    }

    @Test fun squareIsAPolygonWithFourCorners() {
        val g = ShapeGuess.guess(path(Pt(0f, 0f), Pt(200f, 0f), Pt(200f, 200f), Pt(0f, 200f), Pt(0f, 0f)))!!
        assertEquals(Kind.POLYGON, g.kind)
        assertEquals(4, g.corners.size)
    }

    @Test fun cornersLandOnTheRealCorners() {
        val g = ShapeGuess.guess(path(Pt(0f, 0f), Pt(200f, 0f), Pt(200f, 200f), Pt(0f, 200f), Pt(0f, 0f)))!!
        for (t in listOf(Pt(0f, 0f), Pt(200f, 0f), Pt(200f, 200f), Pt(0f, 200f))) {
            assertTrue(g.corners.any { hypot(it.x - t.x, it.y - t.y) < 12f })
        }
    }

    @Test fun openZigZagIsAPolyline() {
        val g = ShapeGuess.guess(path(Pt(0f, 0f), Pt(100f, 100f), Pt(200f, 0f), Pt(300f, 100f)))!!
        assertEquals(Kind.POLYLINE, g.kind)
        assertEquals(4, g.corners.size)
    }

    @Test fun halfCircleIsAnArc() {
        val pts = (0..40).map {
            val t = PI.toFloat() * it / 40
            Pt(200f + 100f * cos(t) + wobble(it, 1.5f), 200f + 100f * sin(t) + wobble(it + 1, 1.5f))
        }
        val g = ShapeGuess.guess(pts)!!
        assertEquals(Kind.ARC, g.kind)
        val r = g.points.map { hypot(it.x - 200f, it.y - 200f) }
        assertEquals(100f, r.average().toFloat(), 3f)
    }

    @Test fun arcKeepsItsDirection() {
        val ccw = (0..40).map { val t = PI.toFloat() * it / 40; Pt(200f + 100f * cos(t), 200f + 100f * sin(t)) }
        val cw = ccw.reversed()
        val a = ShapeGuess.guess(ccw)!!.points
        val b = ShapeGuess.guess(cw)!!.points
        assertEquals(ccw.first().x, a.first().x, 2f)
        assertEquals(cw.first().x, b.first().x, 2f)
    }

    @Test fun lazyCurveIsSmoothedNotSnapped() {
        val pts = (0..60).map {
            val x = it * 6f
            Pt(x, 150f + 60f * sin(x / 40f) + 4f * sin(it * 3.7f))
        }
        val g = ShapeGuess.guess(pts)!!
        assertEquals(Kind.SMOOTH, g.kind)
        assertEquals(pts.first().x, g.points.first().x, 0.5f)
        assertEquals(pts.last().x, g.points.last().x, 0.5f)
        // Rougher in, calmer out: the sum of turning drops.
        fun roughness(p: List<Pt>) = (2 until p.size).sumOf {
            val ux = p[it - 1].x - p[it - 2].x; val uy = p[it - 1].y - p[it - 2].y
            val vx = p[it].x - p[it - 1].x; val vy = p[it].y - p[it - 1].y
            kotlin.math.abs(kotlin.math.atan2(ux * vy - uy * vx, ux * vx + uy * vy)).toDouble()
        }
        assertTrue(roughness(g.points) < roughness(pts))
    }

    @Test fun deterministic() {
        val s = ellipse(200f, 200f, 90f, 60f)
        assertEquals(ShapeGuess.guess(s), ShapeGuess.guess(s))
    }

    @Test fun replacementIsDenseEnoughToPaintSolid() {
        val g = ShapeGuess.guess(line(0f, 0f, 400f, 0f))!!
        for (i in 1 until g.points.size) {
            val d = hypot(g.points[i].x - g.points[i - 1].x, g.points[i].y - g.points[i - 1].y)
            assertTrue(d <= ShapeGuess.SPACING + 0.01f)
        }
        assertNotNull(g)
    }
}
