package com.hereliesaz.graffitixr.common.guides

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

class GuideSnapperTest {

    private fun p(x: Float, y: Float) = GuidePoint(x, y)

    private fun assertPt(expected: GuidePoint, actual: GuidePoint) {
        assertEquals(expected.x, actual.x, 1e-3f)
        assertEquals(expected.y, actual.y, 1e-3f)
    }

    private val axis = DrawingGuide("axis", GuideKind.AXIS_LINE.key, x = 100f, y = 0f, angle = 90f)
    private val ruler = DrawingGuide("ruler", GuideKind.RULER.key, x = 0f, y = 200f, x2 = 300f, y2 = 200f)
    private val circle = DrawingGuide("circle", GuideKind.ELLIPSE.key, x = 500f, y = 500f, a = 100f, b = 100f)
    private val persp = DrawingGuide("persp", GuideKind.PERSPECTIVE_1.key, x = 1000f, y = 0f)
    private val iso = DrawingGuide("iso", GuideKind.ISOMETRIC.key)

    private fun snapper(vararg g: DrawingGuide) = GuideSnapper(g.toList(), captureRadius = 20f, decideDistance = 10f)

    @Test
    fun `no guides, or none near and no directions, leave every point alone`() {
        val none = GuideSnapper(emptyList(), 20f)
        assertPt(p(3f, 4f), none.start(p(3f, 4f)))
        assertPt(p(9f, 9f), none.move(p(9f, 9f)))
        assertFalse(none.engaged)
        val far = snapper(axis)
        assertPt(p(400f, 400f), far.start(p(400f, 400f)))
        assertPt(p(410f, 405f), far.move(p(410f, 405f)))
        assertFalse(far.engaged)
    }

    @Test
    fun `a stroke starting near an axis line rides it, however it wobbles`() {
        val s = snapper(axis)
        assertPt(p(100f, 5f), s.start(p(112f, 5f)))
        assertTrue(s.engaged)
        assertPt(p(100f, 80f), s.move(p(90f, 80f)))
        assertPt(p(100f, 160f), s.move(p(125f, 160f)))
    }

    @Test
    fun `straying past the release radius frees the stroke for good`() {
        val s = snapper(axis) // capture 20, release 60
        s.start(p(105f, 0f))
        assertPt(p(100f, 50f), s.move(p(150f, 50f))) // 50 away: still held
        assertPt(p(190f, 60f), s.move(p(190f, 60f))) // 90 away: released
        assertFalse(s.engaged)
        // Coming back near the line does not re-capture it.
        assertPt(p(101f, 70f), s.move(p(101f, 70f)))
    }

    @Test
    fun `a ruler clamps at its ends`() {
        val s = snapper(ruler)
        assertPt(p(10f, 200f), s.start(p(10f, 190f)))
        assertPt(p(150f, 200f), s.move(p(150f, 215f)))
        assertPt(p(300f, 200f), s.move(p(340f, 205f)))
    }

    @Test
    fun `an ellipse guide keeps a stroke at its radius`() {
        val s = snapper(circle)
        val first = s.start(p(612f, 500f))
        assertEquals(600f, first.x, 0.01f)
        val next = s.move(p(500f + 71f, 500f + 71f))
        assertEquals(100f, hypot(next.x - 500f, next.y - 500f), 0.05f)
    }

    @Test
    fun `the nearest captured guide wins, and a hidden guide is not a guide`() {
        val near = DrawingGuide("near", GuideKind.AXIS_LINE.key, x = 108f, y = 0f, angle = 90f)
        val s = snapper(axis, near)
        assertEquals(108f, s.start(p(107f, 0f)).x, 1e-4f)
        val hidden = snapper(axis.copy(visible = false))
        assertPt(p(101f, 0f), hidden.start(p(101f, 0f)))
        assertFalse(hidden.engaged)
    }

    @Test
    fun `a curve guide beats a directions guide`() {
        val s = snapper(persp, axis)
        assertEquals(100f, s.start(p(103f, 0f)).x, 1e-4f)
        // Captured to the vertical axis, not locked to a ray.
        assertPt(p(100f, 50f), s.move(p(120f, 50f)))
    }

    @Test
    fun `a direction guide holds the start until the pen has gone far enough, then locks`() {
        val s = snapper(iso) // decide at 10
        assertPt(p(50f, 50f), s.start(p(50f, 50f)))
        assertTrue(s.engaged)
        assertPt(p(50f, 50f), s.move(p(54f, 52f))) // 4.5 away: still held at the start
        // The pen heads mostly right, a little down: the 30-degree axis (down-right) is nearest.
        val locked = s.move(p(150f, 100f))
        // Projected onto the line through (50,50) at 30 degrees below +x.
        val ux = 0.8660254f
        val uy = 0.5f
        val t = (150f - 50f) * ux + (100f - 50f) * uy
        assertEquals(50f + ux * t, locked.x, 1e-3f)
        assertEquals(50f + uy * t, locked.y, 1e-3f)
        // Later points keep that line, however the pen turns.
        val later = s.move(p(120f, 400f))
        val t2 = (120f - 50f) * ux + (400f - 50f) * uy
        assertEquals(50f + ux * t2, later.x, 1e-3f)
        assertEquals(50f + uy * t2, later.y, 1e-3f)
    }

    @Test
    fun `an isometric stroke that heads straight down locks to the vertical`() {
        val s = snapper(iso)
        s.start(p(10f, 10f))
        val out = s.move(p(13f, 200f))
        assertEquals(10f, out.x, 1e-3f)
        assertEquals(200f, out.y, 1e-3f)
    }

    @Test
    fun `one-point perspective locks to the ray at the vanishing point, or the horizontal`() {
        val toward = snapper(persp)
        toward.start(p(0f, 100f))
        val out = toward.move(p(300f, 80f)) // the ray from (0,100) to (1000,0) points right and slightly up
        // On that ray: y = 100 - x/10.
        assertEquals(100f - out.x / 10f, out.y, 1e-2f)
        // Heading straight along the screen's horizontal from a start level with the vanishing point: the ray
        // and the horizontal coincide, so the stroke stays level with it.
        val level = snapper(persp)
        level.start(p(0f, 0f))
        assertEquals(0f, level.move(p(200f, 3f)).y, 1e-3f)
    }

    @Test
    fun `an unknown kind constrains nothing`() {
        val s = GuideSnapper(listOf(DrawingGuide("x", "from-the-future", x = 0f, y = 0f)), 20f)
        assertPt(p(1f, 1f), s.start(p(1f, 1f)))
        assertPt(p(7f, 3f), s.move(p(7f, 3f)))
    }

    @Test
    fun `a zero capture radius never divides by zero`() {
        val s = GuideSnapper(listOf(iso), captureRadius = 0f, decideDistance = 0f)
        s.start(p(5f, 5f))
        val out = s.move(p(5f, 5f))
        assertTrue(out.x.isFinite() && out.y.isFinite())
    }
}
