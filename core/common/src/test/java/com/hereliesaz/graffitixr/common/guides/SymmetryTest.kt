package com.hereliesaz.graffitixr.common.guides

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SymmetryTest {
    private fun p(x: Float, y: Float) = GuidePoint(x, y)
    private fun s(mode: SymmetryMode, n: Int = 6) = SymmetrySettings(mode, n)
    private fun assertPt(x: Float, y: Float, a: GuidePoint) {
        assertEquals(x, a.x, 1e-3f)
        assertEquals(y, a.y, 1e-3f)
    }

    @Test
    fun `off repeats nothing`() {
        assertTrue(SymmetryMath.copies(s(SymmetryMode.OFF), p(1f, 2f), 0f, 0f, 0f).isEmpty())
    }

    @Test
    fun `a vertical mirror flips x about the centre and keeps y`() {
        val c = SymmetryMath.copies(s(SymmetryMode.MIRROR_VERTICAL), p(130f, 40f), 100f, 0f, 0f)
        assertEquals(1, c.size)
        assertPt(70f, 40f, c[0])
    }

    @Test
    fun `a horizontal mirror flips y about the centre and keeps x`() {
        val c = SymmetryMath.copies(s(SymmetryMode.MIRROR_HORIZONTAL), p(130f, 40f), 100f, 50f, 0f)
        assertPt(130f, 60f, c.single())
    }

    @Test
    fun `quadrant gives the two mirrors and the half turn`() {
        val c = SymmetryMath.copies(s(SymmetryMode.QUADRANT), p(10f, 5f), 0f, 0f, 0f)
        assertEquals(3, c.size)
        assertPt(-10f, 5f, c[0])
        assertPt(10f, -5f, c[1])
        assertPt(-10f, -5f, c[2])
    }

    @Test
    fun `radial gives n minus 1 copies at equal turns, all the same distance out`() {
        val c = SymmetryMath.copies(s(SymmetryMode.RADIAL, 4), p(10f, 0f), 0f, 0f, 0f)
        assertEquals(3, c.size)
        assertPt(0f, 10f, c[0])
        assertPt(-10f, 0f, c[1])
        assertPt(0f, -10f, c[2])
        val six = SymmetryMath.copies(s(SymmetryMode.RADIAL, 6), p(30f, 40f), 0f, 0f, 0f)
        for (q in six) assertEquals(50f, Math.hypot(q.x.toDouble(), q.y.toDouble()).toFloat(), 1e-3f)
    }

    @Test
    fun `the radial count is kept in range`() {
        assertEquals(1, SymmetryMath.copies(s(SymmetryMode.RADIAL, 0), p(1f, 0f), 0f, 0f, 0f).size)
        assertEquals(11, SymmetryMath.copies(s(SymmetryMode.RADIAL, 99), p(1f, 0f), 0f, 0f, 0f).size)
    }

    @Test
    fun `the axes follow the view's rotation`() {
        // Quarter-turned view: the world's vertical axis is the screen's horizontal, so a "vertical" mirror flips y.
        val c = SymmetryMath.copies(s(SymmetryMode.MIRROR_VERTICAL), p(130f, 40f), 100f, 0f, 90f)
        assertPt(130f, -40f, c.single())
    }

    @Test
    fun `a mirror is an involution`() {
        val a = p(17f, -23f)
        val once = SymmetryMath.reflect(a, p(5f, 9f), 37f)
        assertPt(a.x, a.y, SymmetryMath.reflect(once, p(5f, 9f), 37f))
    }

    @Test
    fun `tapping cycles through every mode and back to off`() {
        var m = SymmetryMode.OFF
        val seen = ArrayList<SymmetryMode>()
        repeat(SymmetryMode.entries.size) { m = m.next(); seen += m }
        assertEquals(SymmetryMode.OFF, m)
        assertEquals(SymmetryMode.entries.toSet(), seen.toSet())
    }
}
