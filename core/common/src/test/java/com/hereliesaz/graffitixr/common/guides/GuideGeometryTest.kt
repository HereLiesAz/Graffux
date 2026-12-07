package com.hereliesaz.graffitixr.common.guides

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

class GuideGeometryTest {

    private fun p(x: Float, y: Float) = GuidePoint(x, y)

    @Test
    fun `an angle of 90 points straight down the screen and 0 straight right`() {
        val down = GuideGeometry.unit(90f)
        assertEquals(0f, down.x, 1e-5f)
        assertEquals(1f, down.y, 1e-5f)
        val right = GuideGeometry.unit(0f)
        assertEquals(1f, right.x, 1e-5f)
        assertEquals(0f, right.y, 1e-5f)
    }

    @Test
    fun `nearest on a line is the foot of the perpendicular, on either side`() {
        val onLine = GuideGeometry.nearestOnLine(p(10f, 0f), GuideGeometry.unit(90f), p(40f, 77f))
        assertEquals(10f, onLine.x, 1e-4f)
        assertEquals(77f, onLine.y, 1e-4f)
        val other = GuideGeometry.nearestOnLine(p(10f, 0f), GuideGeometry.unit(90f), p(-25f, -5f))
        assertEquals(10f, other.x, 1e-4f)
        assertEquals(-5f, other.y, 1e-4f)
    }

    @Test
    fun `nearest on a segment clamps to its ends and survives a zero length`() {
        val a = p(0f, 0f)
        val b = p(100f, 0f)
        assertEquals(p(50f, 0f), GuideGeometry.nearestOnSegment(a, b, p(50f, 30f)))
        assertEquals(a, GuideGeometry.nearestOnSegment(a, b, p(-40f, 5f)))
        assertEquals(b, GuideGeometry.nearestOnSegment(a, b, p(900f, -5f)))
        assertEquals(a, GuideGeometry.nearestOnSegment(a, a, p(3f, 4f)))
    }

    /** The ellipse's nearest point found the slow way: dense sampling of the outline. */
    private fun bruteNearest(c: GuidePoint, rx: Float, ry: Float, rotDeg: Float, q: GuidePoint): Float {
        val rot = rotDeg * PI / 180.0
        var best = Float.MAX_VALUE
        val steps = 200_000
        for (i in 0 until steps) {
            val t = 2.0 * PI * i / steps
            val lx = rx * cos(t)
            val ly = ry * sin(t)
            val x = c.x + lx * cos(rot) - ly * sin(rot)
            val y = c.y + lx * sin(rot) + ly * cos(rot)
            val d = hypot(q.x - x, q.y - y).toFloat()
            if (d < best) best = d
        }
        return best
    }

    @Test
    fun `nearest on an ellipse is as close as dense sampling finds, in and out and rotated`() {
        val c = p(200f, 150f)
        val cases = listOf(
            Triple(120f, 60f, 0f), Triple(120f, 60f, 35f), Triple(40f, 90f, -70f), Triple(75f, 75f, 12f),
        )
        val queries = listOf(p(200f, 150f), p(330f, 150f), p(210f, 140f), p(100f, 260f), p(500f, -40f), p(200f, 400f))
        for ((rx, ry, rot) in cases) {
            for (q in queries) {
                val got = GuideGeometry.nearestOnEllipse(c, rx, ry, rot, q)
                // It lies on the ellipse.
                val rad = rot * PI / 180.0
                val dx = got.x - c.x
                val dy = got.y - c.y
                val lx = (dx * cos(rad) + dy * sin(rad)).toFloat()
                val ly = (-dx * sin(rad) + dy * cos(rad)).toFloat()
                val onOutline = (lx * lx) / (rx * rx) + (ly * ly) / (ry * ry)
                assertEquals("on the outline for $rx,$ry,$rot from $q", 1f, onOutline, 2e-3f)
                // And no sampled outline point beats it.
                val brute = bruteNearest(c, rx, ry, rot, q)
                assertEquals("distance for $rx,$ry,$rot from $q", brute, got.distanceTo(q), 0.05f)
            }
        }
    }

    @Test
    fun `a collapsed ellipse is a point, not a crash`() {
        val got = GuideGeometry.nearestOnEllipse(p(5f, 5f), 0f, 0f, 0f, p(50f, 50f))
        assertTrue(got.x.isFinite() && got.y.isFinite())
        assertEquals(5f, got.x, 0.01f)
        assertEquals(5f, got.y, 0.01f)
    }

    @Test
    fun `directions per kind, and none for the curve kinds or an unknown one`() {
        val at = p(0f, 0f)
        val one = DrawingGuide("a", GuideKind.PERSPECTIVE_1.key, x = 100f, y = 0f)
        val d1 = GuideGeometry.directionsAt(one, at)
        assertEquals(3, d1.size)
        assertEquals(1f, d1[0].x, 1e-5f) // the ray to a vanishing point straight right
        val two = DrawingGuide("b", GuideKind.PERSPECTIVE_2.key, x = -100f, y = 0f, x2 = 100f, y2 = 0f)
        assertEquals(3, GuideGeometry.directionsAt(two, at).size)
        val iso = DrawingGuide("c", GuideKind.ISOMETRIC.key)
        val di = GuideGeometry.directionsAt(iso, at)
        assertEquals(3, di.size)
        // The vertical and the two 30-degree axes: angles to the horizontal are 90, 30 and 30.
        val horizontal = p(1f, 0f)
        val angles = di.map { GuideGeometry.lineAngleBetween(it, horizontal) }.map { Math.round(it).toFloat() }
        assertEquals(listOf(90f, 30f, 30f), angles)
        assertTrue(GuideGeometry.directionsAt(DrawingGuide("d", GuideKind.RULER.key), at).isEmpty())
        assertTrue(GuideGeometry.directionsAt(DrawingGuide("e", "from-the-future"), at).isEmpty())
    }

    @Test
    fun `starting on a vanishing point gives no ray to it`() {
        val one = DrawingGuide("a", GuideKind.PERSPECTIVE_1.key, x = 10f, y = 10f)
        assertEquals(2, GuideGeometry.directionsAt(one, p(10f, 10f)).size)
    }

    @Test
    fun `line angle between is undirected and in 0 to 90`() {
        assertEquals(0f, GuideGeometry.lineAngleBetween(p(1f, 0f), p(-1f, 0f)), 1e-4f)
        assertEquals(90f, GuideGeometry.lineAngleBetween(p(1f, 0f), p(0f, -1f)), 1e-4f)
        assertEquals(45f, GuideGeometry.lineAngleBetween(p(1f, 0f), p(-1f, 1f)), 1e-3f)
    }
}
