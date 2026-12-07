@file:Suppress("MagicNumber", "MaxLineLength")

package com.hereliesaz.graffitixr.common.scene

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SceneLightingTest {
    private val eps = 1e-3f

    @Test
    fun `the render pass is off by default`() {
        assertFalse(RenderSettings().enabled)
        assertFalse(RenderSettings().active)
    }

    @Test
    fun `toLight is a unit vector and follows azimuth and elevation`() {
        val overhead = SceneLighting.toLight(RenderSettings(lightAzimuthDeg = 0f, lightElevationDeg = 90f))
        assertArrayEquals(floatArrayOf(0f, -1f, 0f), overhead, eps)
        val horizon = SceneLighting.toLight(RenderSettings(lightAzimuthDeg = 0f, lightElevationDeg = 0f))
        assertArrayEquals(floatArrayOf(0f, 0f, -1f), horizon, eps)
        val right = SceneLighting.toLight(RenderSettings(lightAzimuthDeg = 90f, lightElevationDeg = 0f))
        assertArrayEquals(floatArrayOf(1f, 0f, 0f), right, eps)
        val any = SceneLighting.toLight(RenderSettings(lightAzimuthDeg = -35f, lightElevationDeg = 50f))
        assertEquals(1f, SceneMath.dot(any, any), eps)
        assertTrue("above the ground is -y", any[1] < 0f)
    }

    @Test
    fun `band snaps to flat steps, lowest 0 and highest 1`() {
        assertEquals(0f, SceneLighting.band(0f, 3), 0f)
        assertEquals(0f, SceneLighting.band(0.32f, 3), 0f)
        assertEquals(0.5f, SceneLighting.band(0.34f, 3), 0f)
        assertEquals(0.5f, SceneLighting.band(0.66f, 3), 0f)
        assertEquals(1f, SceneLighting.band(0.67f, 3), 0f)
        assertEquals(1f, SceneLighting.band(1f, 3), 0f)
        assertEquals(0.37f, SceneLighting.band(0.37f, 1), 0f)
    }

    @Test
    fun `shade keeps the ambient floor, is two-sided and bands under toon`() {
        val toon = RenderSettings(ambient = 0.4f, toon = true, toonBands = 3)
        assertEquals(0.4f, SceneLighting.shade(0f, toon), eps)
        assertEquals(1f, SceneLighting.shade(1f, toon), eps)
        assertEquals(1f, SceneLighting.shade(-1f, toon), eps)
        assertEquals(0.4f + 0.6f * 0.5f, SceneLighting.shade(0.5f, toon), eps)
        val smooth = toon.copy(toon = false)
        assertEquals(0.4f + 0.6f * 0.5f, SceneLighting.shade(0.5f, smooth), eps)
        assertEquals(0.4f + 0.6f * 0.3f, SceneLighting.shade(0.3f, smooth), eps)
    }

    @Test
    fun `shadowMap drops a point onto the ground along the light`() {
        val s = RenderSettings(lightAzimuthDeg = 0f, lightElevationDeg = 45f)
        val m = SceneLighting.shadowMap(s, groundY = 150f)!!
        // 100 above the ground, light 45 deg from the viewer: the shadow falls 100 away from the viewer (+z).
        assertArrayEquals(floatArrayOf(100f, 150f, 100f), m.apply(100f, 50f, 0f), 0.05f)
        // A point already on the ground stays.
        assertArrayEquals(floatArrayOf(7f, 150f, -3f), m.apply(7f, 150f, -3f), 0.05f)
        // From the right (azimuth 90) the shadow falls toward -x.
        val right = SceneLighting.shadowMap(RenderSettings(lightAzimuthDeg = 90f, lightElevationDeg = 45f), 150f)!!
        assertArrayEquals(floatArrayOf(0f, 150f, 0f), right.apply(100f, 50f, 0f), 0.05f)
    }

    @Test
    fun `every shadow point lies on the line through its point along the light`() {
        val s = RenderSettings(lightAzimuthDeg = -35f, lightElevationDeg = 50f)
        val m = SceneLighting.shadowMap(s, groundY = 400f)!!
        val l = SceneLighting.toLight(s)
        for (p in listOf(floatArrayOf(10f, 20f, 30f), floatArrayOf(-80f, 399f, 5f), floatArrayOf(300f, -50f, 120f))) {
            val q = m.apply(p[0], p[1], p[2])
            assertEquals(400f, q[1], eps)
            val d = floatArrayOf(q[0] - p[0], q[1] - p[1], q[2] - p[2])
            val c = SceneMath.cross(d, l)
            assertEquals(0f, SceneMath.dot(c, c), 0.5f)
            // Down the light, never toward it, for a point above the ground.
            if (p[1] < 400f) assertTrue(SceneMath.dot(d, l) < 0f)
        }
    }

    @Test
    fun `a light at the horizon casts no shadow`() {
        assertNull(SceneLighting.shadowMap(RenderSettings(lightElevationDeg = 1f), 100f))
        assertNotNull(SceneLighting.shadowMap(RenderSettings(lightElevationDeg = SceneLighting.MIN_SHADOW_ELEVATION_DEG), 100f))
    }

    @Test
    fun `ground is the override, else the lowest point`() {
        assertEquals(500f, SceneLighting.groundY(RenderSettings(groundY = 500f), sequenceOf(1f, 9f))!!, 0f)
        assertEquals(9f, SceneLighting.groundY(RenderSettings(), sequenceOf(1f, 9f, 4f))!!, 0f)
        assertNull(SceneLighting.groundY(RenderSettings(), emptySequence()))
    }

    @Test
    fun `boxCorners puts all eight corners through the placement`() {
        val id = Affine3.IDENTITY
        val c = SceneLighting.boxCorners(floatArrayOf(0f, 1f, 2f, 3f, 4f, 5f), id)
        assertEquals(8, c.size)
        assertTrue(c.any { it.contentEquals(floatArrayOf(0f, 1f, 2f)) })
        assertTrue(c.any { it.contentEquals(floatArrayOf(3f, 4f, 5f)) })
        assertEquals(4f, c.maxOf { it[1] }, 0f)
    }

    @Test
    fun `sanitized forces every field into range`() {
        val s = RenderSettings(lightAzimuthDeg = 999f, lightElevationDeg = -5f, ambient = 3f, toonBands = 99, shadowOpacity = -1f).sanitized()
        assertEquals(180f, s.lightAzimuthDeg, 0f)
        assertEquals(0f, s.lightElevationDeg, 0f)
        assertEquals(1f, s.ambient, 0f)
        assertEquals(8, s.toonBands)
        assertEquals(0f, s.shadowOpacity, 0f)
    }

    @Test
    fun `glMatrix is the placement, column-major`() {
        val m = Affine3(floatArrayOf(1f, 2f, 3f, 4f, 5f, 6f, 7f, 8f, 9f, 10f, 11f, 12f))
        val g = SceneLighting.glMatrix(m)
        // Column 0 is the placement's first column; the translation is the last four floats.
        assertArrayEquals(floatArrayOf(1f, 5f, 9f, 0f), g.copyOfRange(0, 4), 0f)
        assertArrayEquals(floatArrayOf(4f, 8f, 12f, 1f), g.copyOfRange(12, 16), 0f)
        // Applying it to a point matches Affine3.apply.
        val p = m.apply(2f, 3f, 5f)
        val x = g[0] * 2f + g[4] * 3f + g[8] * 5f + g[12]
        assertEquals(p[0], x, 1e-4f)
    }

    @Test
    fun `planeNormal faces out of the layer and ignores a stretch`() {
        assertArrayEquals(floatArrayOf(0f, 0f, 1f), SceneLighting.planeNormal(Affine3.IDENTITY), eps)
        val stretched = Affine3(floatArrayOf(3f, 0f, 0f, 0f, 0f, 0.5f, 0f, 0f, 0f, 0f, 1f, 0f))
        assertArrayEquals(floatArrayOf(0f, 0f, 1f), SceneLighting.planeNormal(stretched), eps)
        // Turned 90 degrees about y, the plane's normal lies along x.
        val turned = Affine3(floatArrayOf(0f, 0f, 1f, 0f, 0f, 1f, 0f, 0f, -1f, 0f, 0f, 0f))
        val n = SceneLighting.planeNormal(turned)
        assertEquals(1f, kotlin.math.abs(n[0]), eps)
    }
}
