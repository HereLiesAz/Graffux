package com.hereliesaz.graffitixr.common.scene

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Ring / loft authoring: [RingLoft] and the guide state's ring actions. */
class RingLoftTest {
    private fun front(closed: Boolean = true): SurfaceProfile {
        val open = listOf(0f to 0f, 40f to 0f, 40f to 100f, 0f to 100f)
        val corners = open + if (closed) listOf(0f to 0f) else emptyList()
        return SurfaceProfile(points = corners.flatMap { (x, y) -> listOf(x, y, 0f) })
    }

    private fun state() = SurfaceGuideState(GuideTarget.Group("g"))

    private fun withFront(closed: Boolean = true) = state().drawn(front(closed))

    @Test
    fun `depth is linear between rings and held beyond them`() {
        val rings = listOf(LoftRing(80f, 10f), LoftRing(20f, 30f))
        assertEquals(30f, RingLoft.halfDepthAt(rings, 0f), 1e-4f)
        assertEquals(30f, RingLoft.halfDepthAt(rings, 20f), 1e-4f)
        assertEquals(20f, RingLoft.halfDepthAt(rings, 50f), 1e-4f)
        assertEquals(10f, RingLoft.halfDepthAt(rings, 100f), 1e-4f)
        assertEquals(0f, RingLoft.halfDepthAt(emptyList(), 5f), 0f)
    }

    @Test
    fun `an oval makes a ring at its middle with half its height as depth, a flat one none`() {
        val r = LoftRing.fromOval(10f, 30f)!!
        assertEquals(20f, r.y, 1e-4f)
        assertEquals(10f, r.halfDepth, 1e-4f)
        assertNull(LoftRing.fromOval(5f, 5f))
        assertNull(LoftRing.fromOval(Float.NaN, 5f))
    }

    @Test
    fun `the side outline is closed, spans the front's height and is as deep as the rings say`() {
        val side = RingLoft.sideOutline(front(), listOf(LoftRing(50f, 15f)))!!
        assertTrue(SurfaceGuide.isClosed(side))
        assertEquals(listOf(1f, 0f, 0f), listOf(side.sweepX, side.sweepY, side.sweepZ))
        val ys = (0 until side.count).map { side.point(it)[1] }
        val zs = (0 until side.count).map { side.point(it)[2] }
        assertEquals(0f, ys.min(), 1e-3f)
        assertEquals(100f, ys.max(), 1e-3f)
        assertEquals(-15f, zs.min(), 1e-3f)
        assertEquals(15f, zs.max(), 1e-3f)
        // Placed at the front's middle x.
        assertEquals(setOf(20f), (0 until side.count).map { side.point(it)[0] }.toSet())
    }

    @Test
    fun `no side without rings, with only flat rings or from an open front`() {
        assertNull(RingLoft.sideOutline(front(), emptyList()))
        assertNull(RingLoft.sideOutline(front(), listOf(LoftRing(50f, 0f))))
        assertNull(RingLoft.sideOutline(front(closed = false), listOf(LoftRing(50f, 5f))))
    }

    @Test
    fun `rings can be drawn only across a closed front`() {
        assertFalse(state().canLoft)
        assertFalse(withFront(closed = false).canLoft)
        assertTrue(withFront().canLoft)
        assertEquals(withFront(closed = false), withFront(closed = false).beginRing())
        assertTrue(withFront().beginRing().capturingRing)
    }

    @Test
    fun `a ring stages a lofted side draft and removing the last one takes it away`() {
        var s = withFront().beginRing().ringDrawn(LoftRing(50f, 12f))
        assertFalse(s.capturingRing)
        assertEquals(1, s.rings.size)
        assertEquals(GuideMark.LOFTED, s.drafts[SurfaceView.SIDE]!!.mark)
        assertNotNull(s.drafts[SurfaceView.FRONT])
        s = s.ringDrawn(LoftRing(20f, 5f))
        assertEquals(2, s.rings.size)
        s = s.ringRemoved(0).ringRemoved(0)
        assertTrue(s.rings.isEmpty())
        assertNull(s.drafts[SurfaceView.SIDE])
        assertNotNull(s.drafts[SurfaceView.FRONT])
    }

    @Test
    fun `a flat oval draws no ring`() {
        val s = withFront().beginRing().ringDrawn(null)
        assertTrue(s.rings.isEmpty())
        assertFalse(s.capturingRing)
        assertNull(s.drafts[SurfaceView.SIDE])
    }

    @Test
    fun `a side the user draws replaces the loft and forgets the rings, and rings are then refused`() {
        val s0 = withFront().ringDrawn(LoftRing(50f, 12f)).keep().state
        assertEquals(SurfaceView.SIDE, s0.currentView)
        val drawn = RingLoft.sideOutline(front(), listOf(LoftRing(50f, 30f)))!!
        val s1 = s0.drawn(drawn)
        assertTrue(s1.rings.isEmpty())
        assertEquals(GuideMark.DRAWN, s1.drafts[SurfaceView.SIDE]!!.mark)
        assertFalse(s1.canLoft)
    }

    @Test
    fun `redrawing the front keeps the rings and the side follows`() {
        val s = withFront().ringDrawn(LoftRing(50f, 12f))
        val taller = SurfaceProfile(
            points = listOf(0f to 0f, 40f to 0f, 40f to 200f, 0f to 200f, 0f to 0f)
                .flatMap { (x, y) -> listOf(x, y, 0f) },
        )
        val again = s.drawn(taller)
        assertEquals(1, again.rings.size)
        val ys = again.drafts[SurfaceView.SIDE]!!.profile.let { p -> (0 until p.count).map { p.point(it)[1] } }
        assertEquals(200f, ys.max(), 1e-3f)
    }

    @Test
    fun `cancel forgets the rings and a lofted guide commits the front then the side`() {
        val s = withFront().ringDrawn(LoftRing(50f, 12f))
        val commits = s.finish().state.commits()
        assertEquals(2, commits.size)
        assertNotNull(commits.last().side)
        val c = s.cancel().state
        assertTrue(c.rings.isEmpty())
        assertTrue(c.drafts.isEmpty())
    }
}
