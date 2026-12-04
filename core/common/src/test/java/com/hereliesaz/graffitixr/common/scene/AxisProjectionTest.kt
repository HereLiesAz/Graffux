package com.hereliesaz.graffitixr.common.scene

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin

class AxisProjectionTest {
    private val w = 1000f
    private val h = 1600f
    private val pivot = floatArrayOf(500f, 800f, 0f)

    private fun read(deg: Double, camera: SceneCamera = SceneCamera()): AxisReading {
        val a = Math.toRadians(deg)
        // deg is the angle from the view direction (+z at the default camera), in the x-z plane.
        val axis = floatArrayOf(sin(a).toFloat(), 0f, cos(a).toFloat())
        return AxisProjection.read(SceneMath.frame(camera, w, h), pivot, axis)
    }

    @Test
    fun `the threshold is sin of three degrees`() {
        assertEquals(Math.sin(Math.toRadians(3.0)).toFloat(), AxisProjection.edgeOnRatio, 1e-6f)
    }

    @Test
    fun `an axis square to the view is one to one at the default camera`() {
        val r = read(90.0)
        assertFalse(r.edgeOn)
        assertEquals(1f, r.unitsPerPx, 1e-3f)
        assertEquals(1f, r.screenDx, 1e-4f)
        assertEquals(5f, r.units(5f), 1e-2f)
    }

    @Test
    fun `within three degrees of the view direction is edge-on, beyond it is not`() {
        assertTrue(read(0.0).edgeOn)
        assertTrue(read(2.0).edgeOn)
        assertTrue(read(-2.0).edgeOn)
        assertFalse(read(4.0).edgeOn)
        assertEquals(0f, read(2.0).units(100f), 0f)
    }

    @Test
    fun `speed is capped at four times the square-on value`() {
        val capped = read(10.0)
        assertFalse(capped.edgeOn)
        assertEquals(AxisProjection.MAX_SPEEDUP, capped.unitsPerPx, 1e-3f)
        val uncapped = read(30.0)
        assertTrue(uncapped.unitsPerPx < AxisProjection.MAX_SPEEDUP)
        assertEquals(1f / sin(Math.toRadians(30.0)).toFloat(), uncapped.unitsPerPx, 0.02f)
    }

    @Test
    fun `the cap follows the pivot's depth, not a constant`() {
        val far = read(10.0, SceneCamera(distanceScale = 2f))
        assertEquals(AxisProjection.MAX_SPEEDUP * 2f, far.unitsPerPx, 0.02f)
    }

    @Test
    fun `a pivot behind the camera is unavailable`() {
        val camera = SceneMath.frame(SceneCamera(), w, h)
        val behind = AxisProjection.read(camera, floatArrayOf(500f, 800f, -5000f), floatArrayOf(1f, 0f, 0f))
        assertTrue(behind.edgeOn)
    }
}
