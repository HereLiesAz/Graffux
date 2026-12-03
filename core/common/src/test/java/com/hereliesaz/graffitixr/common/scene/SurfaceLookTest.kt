package com.hereliesaz.graffitixr.common.scene

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/** How a 3D surface looks (spec/3d-space.md, "How the surface looks"): the mesh colour and near-plane clipping. */
class SurfaceLookTest {
    @Test
    fun `the mesh is the grid colour only while the grid is on`() {
        assertEquals(SurfaceLook.GRID_ARGB, SurfaceLook.meshArgb(true))
        assertNull(SurfaceLook.meshArgb(false))
    }

    @Test
    fun `clipping to the near plane keeps the part in front and drops one fully behind`() {
        val near = 10f
        fun pt(x: Float, z: Float) = floatArrayOf(x, 0f, z)
        val crossing = SurfaceMath.clipNear(listOf(pt(0f, 20f), pt(10f, 20f), pt(5f, 0f)), near)
        assertTrue(crossing.size >= 3)
        assertTrue(crossing.all { it[2] >= near - 1e-4f })
        // The apex is cut: the kept part is a quad from z = 20 down to z = near, at the right x.
        assertTrue(crossing.any { abs(it[2] - near) < 1e-3f })
        assertEquals(4, crossing.size)
        // Area (in the x-z plane) is the visible fraction: the apex at z = 0 is cut off below z = near,
        // leaving 75 of the triangle's 100.
        fun area(poly: List<FloatArray>) = abs(poly.indices.sumOf { i ->
            val a = poly[i]; val b = poly[(i + 1) % poly.size]
            (a[0] * b[2] - b[0] * a[2]).toDouble()
        }) / 2.0
        assertEquals(75.0, area(crossing), 1e-3)
        assertEquals(100.0, area(listOf(pt(0f, 20f), pt(10f, 20f), pt(5f, 0f))), 1e-3)
        val behind = SurfaceMath.clipNear(listOf(pt(0f, 1f), pt(10f, 2f), pt(5f, 3f)), near)
        assertTrue(behind.isEmpty())
        val front = SurfaceMath.clipNear(listOf(pt(0f, 20f), pt(10f, 20f), pt(5f, 30f)), near)
        assertEquals(3, front.size)
    }
}
