package com.hereliesaz.graffitixr.common.guides

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class GuideOpsTest {

    private fun g(id: String, kind: GuideKind = GuideKind.AXIS_LINE) = DrawingGuide(id, kind.key)

    @Test
    fun `add appends, refuses a repeated id and stops at the cap`() {
        val one = GuideOps.add(emptyList(), g("a"))
        assertEquals(listOf("a"), one.map { it.id })
        assertSame(one, GuideOps.add(one, g("a")))
        var full = emptyList<DrawingGuide>()
        repeat(DrawingGuide.MAX_GUIDES + 5) { full = GuideOps.add(full, g("g$it")) }
        assertEquals(DrawingGuide.MAX_GUIDES, full.size)
    }

    @Test
    fun `update replaces by id and ignores an unknown one`() {
        val list = listOf(g("a"), g("b"))
        val changed = GuideOps.update(list, g("b").copy(x = 9f))
        assertEquals(9f, changed[1].x, 0f)
        assertEquals(0f, changed[0].x, 0f)
        assertSame(list, GuideOps.update(list, g("zzz")))
    }

    @Test
    fun `remove and toggle touch only their guide`() {
        val list = listOf(g("a"), g("b"))
        assertEquals(listOf("a"), GuideOps.remove(list, "b").map { it.id })
        assertEquals(2, GuideOps.remove(list, "nope").size)
        val t = GuideOps.toggleVisible(list, "a")
        assertFalse(t[0].visible)
        assertTrue(t[1].visible)
    }

    @Test
    fun `a project's guides are read bounded, unique and finite`() {
        val raw = listOf(
            g("a").copy(x = Float.NaN, angle = Float.POSITIVE_INFINITY, a = 5f),
            g("a").copy(x = 1f),
        ) + (0 until 40).map { g("n$it") }
        val clean = GuideOps.sanitized(raw)
        assertEquals(DrawingGuide.MAX_GUIDES, clean.size)
        assertEquals(1, clean.count { it.id == "a" })
        assertEquals(0f, clean[0].x, 0f)
        assertEquals(0f, clean[0].angle, 0f)
        assertEquals(5f, clean[0].a, 0f)
    }

    @Test
    fun `carrying a guide to the screen matches carrying its points`() {
        // screen = offset + zoom * R(rot) * world. A quarter turn: world (1,0) lands on (0, zoom) from the offset.
        val ruler = DrawingGuide("r", GuideKind.RULER.key, x = 0f, y = 0f, x2 = 10f, y2 = 0f)
        val s = GuideOps.toScreen(ruler, offsetX = 100f, offsetY = 50f, zoom = 2f, rotationDeg = 90f)
        assertEquals(100f, s.x, 1e-3f)
        assertEquals(50f, s.y, 1e-3f)
        assertEquals(100f, s.x2, 1e-3f)
        assertEquals(70f, s.y2, 1e-3f)
        val ellipse = DrawingGuide("e", GuideKind.ELLIPSE.key, x = 1f, y = 1f, a = 30f, b = 10f, angle = 10f)
        val se = GuideOps.toScreen(ellipse, 0f, 0f, 3f, 25f)
        assertEquals(90f, se.a, 1e-3f)
        assertEquals(30f, se.b, 1e-3f)
        assertEquals(35f, se.angle, 1e-3f)
        // The identity camera changes nothing.
        assertEquals(ellipse, GuideOps.toScreen(ellipse, 0f, 0f, 1f, 0f))
    }

    @Test
    fun `an axis line carried through a quarter turn follows the view`() {
        // A vertical world axis through the world origin, seen through a 90 degree view rotation, is horizontal.
        val axis = DrawingGuide("x", GuideKind.AXIS_LINE.key, x = 0f, y = 0f, angle = 90f)
        val s = GuideOps.toScreen(axis, 0f, 0f, 1f, 90f)
        val d = GuideGeometry.unit(s.angle)
        assertEquals(-1f, d.x, 1e-4f)
        assertEquals(0f, d.y, 1e-4f)
    }
}
