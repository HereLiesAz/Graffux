@file:Suppress("MagicNumber", "MaxLineLength")

package com.hereliesaz.graffitixr.common.scene

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DepthOfFieldTest {
    @Test
    fun `depth of field is off by default`() {
        assertFalse(DofSettings().enabled)
        assertFalse(DofSettings().active)
        assertFalse(DofSettings(enabled = true, aperture = 0f).active)
        assertTrue(DofSettings(enabled = true).active)
    }

    @Test
    fun `linearDepth inverts the projection`() {
        val cam = SceneMath.frame(SceneCamera(), 1080f, 1920f)
        val near = SceneMath.nearPlane(cam.focal)
        val far = SceneMath.farPlane(cam.focal)
        assertEquals(near, DepthOfField.linearDepth(0f, near, far), near * 1e-3f)
        assertEquals(far, DepthOfField.linearDepth(1f, near, far), far * 1e-3f)
        // Through the real clip matrix: a point 2000 in front of the eye lands on depth buffer value d.
        val m = SceneMath.clipMatrix(Affine3.IDENTITY, cam)
        val p = floatArrayOf(cam.eye[0] + cam.forward[0] * 2000f, cam.eye[1] + cam.forward[1] * 2000f, cam.eye[2] + cam.forward[2] * 2000f)
        val clipZ = m[2] * p[0] + m[6] * p[1] + m[10] * p[2] + m[14]
        val clipW = m[3] * p[0] + m[7] * p[1] + m[11] * p[2] + m[15]
        val d = (clipZ / clipW) * 0.5f + 0.5f
        assertEquals(2000f, DepthOfField.linearDepth(d, near, far), 2f)
    }

    @Test
    fun `focus defaults to the distance to the camera target`() {
        val cam = SceneMath.frame(SceneCamera(yaw = 0.4f, pitch = 0.2f, distanceScale = 1.5f), 1080f, 1920f)
        assertEquals(cam.focal * 1.5f, DepthOfField.focus(DofSettings(), cam), 1f)
        assertEquals(700f, DepthOfField.focus(DofSettings(focusDepth = 700f), cam), 0f)
    }

    @Test
    fun `blur is zero at the focus plane and grows away from it`() {
        val s = DofSettings(enabled = true, aperture = 0.5f, maxBlurPx = 10f)
        assertEquals(0f, DepthOfField.blurRadius(1000f, 1000f, s), 1e-4f)
        val near = DepthOfField.blurRadius(500f, 1000f, s)
        val far = DepthOfField.blurRadius(2000f, 1000f, s)
        assertTrue(near > 0f && far > 0f)
        assertTrue("farther blurs more", DepthOfField.blurRadius(4000f, 1000f, s) > far)
        // |z-F|/z: 0.5 at z=2000, so 0.5 * 0.5 * 10.
        assertEquals(2.5f, far, 1e-3f)
        // Never beyond the maximum, in front or behind.
        assertEquals(5f, DepthOfField.blurRadius(1e9f, 1000f, s), 1e-2f)
        // Close in front the ratio runs past 1, so the foreground reaches the full radius.
        assertEquals(10f, DepthOfField.blurRadius(1f, 1000f, s), 1e-3f)
        assertEquals(0f, DepthOfField.blurRadius(-3f, 1000f, s), 0f)
    }

    @Test
    fun `a closed aperture blurs nothing`() {
        assertEquals(0f, DepthOfField.blurRadius(5000f, 1000f, DofSettings(aperture = 0f)), 0f)
    }

    @Test
    fun `sanitized clamps and drops a bad focus`() {
        val s = DofSettings(focusDepth = -4f, aperture = 3f, maxBlurPx = 99f).sanitized()
        assertNull(s.focusDepth)
        assertEquals(1f, s.aperture, 0f)
        assertEquals(32f, s.maxBlurPx, 0f)
        assertEquals(800f, DofSettings(focusDepth = 800f).sanitized().focusDepth!!, 0f)
    }
}
