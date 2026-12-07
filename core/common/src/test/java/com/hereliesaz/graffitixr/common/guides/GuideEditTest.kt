package com.hereliesaz.graffitixr.common.guides

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class GuideEditTest {

    private fun p(x: Float, y: Float) = GuidePoint(x, y)

    @Test
    fun `every kind is created whole around the centre it is given`() {
        for (kind in GuideKind.entries) {
            val g = DrawingGuide.create("g", kind, 400f, 300f, 600f)
            assertEquals(kind, g.type)
            assertTrue(g.visible)
            val hs = GuideEdit.handles(g)
            assertTrue("$kind has a handle", hs.isNotEmpty())
            // The anchor of a freshly made guide is inside the view it was made for, never at the origin.
            assertTrue("$kind anchored near the centre", hs[0].distanceTo(p(400f, 300f)) <= 600f)
        }
        // A degenerate extent is raised to a usable size rather than collapsing the guide.
        val tiny = DrawingGuide.create("t", GuideKind.ELLIPSE, 0f, 0f, 0f)
        assertTrue(tiny.a > 0f && tiny.b > 0f)
    }

    @Test
    fun `dragging the anchor moves the whole guide`() {
        val ruler = DrawingGuide("r", GuideKind.RULER.key, x = 0f, y = 0f, x2 = 100f, y2 = 0f)
        val moved = GuideEdit.drag(ruler, 0, p(50f, 20f))
        assertEquals(50f, moved.x, 1e-4f)
        assertEquals(20f, moved.y, 1e-4f)
        assertEquals(150f, moved.x2, 1e-4f)
        assertEquals(20f, moved.y2, 1e-4f)
    }

    @Test
    fun `an axis line's second handle turns it`() {
        val axis = DrawingGuide("a", GuideKind.AXIS_LINE.key, x = 10f, y = 10f, angle = 90f)
        val turned = GuideEdit.drag(axis, 1, p(110f, 10f))
        assertEquals(0f, turned.angle, 1e-3f)
        assertEquals(10f, turned.x, 1e-6f)
    }

    @Test
    fun `an ellipse's handles set its radii and rotation`() {
        val e = DrawingGuide("e", GuideKind.ELLIPSE.key, x = 0f, y = 0f, a = 50f, b = 30f, angle = 0f)
        val wider = GuideEdit.drag(e, 1, p(80f, 0f))
        assertEquals(80f, wider.a, 1e-3f)
        assertEquals(0f, wider.angle, 1e-3f)
        val taller = GuideEdit.drag(e, 2, p(0f, 45f))
        assertEquals(45f, taller.b, 1e-3f)
        val turned = GuideEdit.drag(e, 1, p(0f, 50f))
        assertEquals(90f, turned.angle, 1e-3f)
        // The handles sit where the radii say, after a turn.
        val hs = GuideEdit.handles(turned)
        assertEquals(0f, hs[1].x, 1e-3f)
        assertEquals(50f, hs[1].y, 1e-3f)
        // A radius cannot be dragged to nothing.
        assertTrue(GuideEdit.drag(e, 1, p(0f, 0f)).a >= 4f)
    }

    @Test
    fun `an index the guide has no handle for changes nothing`() {
        val iso = DrawingGuide("i", GuideKind.ISOMETRIC.key, x = 1f, y = 2f)
        assertSame(iso, GuideEdit.drag(iso, 1, p(9f, 9f)))
        assertSame(iso, GuideEdit.drag(iso, -1, p(9f, 9f)))
        val unknown = DrawingGuide("u", "from-the-future")
        assertTrue(GuideEdit.handles(unknown).isEmpty())
        assertSame(unknown, GuideEdit.translate(unknown, 5f, 5f))
    }

    @Test
    fun `a handle is hit only inside its radius, the nearest one`() {
        val ruler = DrawingGuide("r", GuideKind.RULER.key, x = 0f, y = 0f, x2 = 30f, y2 = 0f)
        assertEquals(0, GuideEdit.hitHandle(ruler, p(4f, 0f), 20f))
        assertEquals(1, GuideEdit.hitHandle(ruler, p(24f, 0f), 20f))
        assertNull(GuideEdit.hitHandle(ruler, p(15f, 60f), 20f))
    }
}
