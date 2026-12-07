package com.hereliesaz.graffitixr.common.scene

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The scene camera's lens: [SceneCamera.fovY], [SceneCamera.focalMm] and what they do to the projection. */
class FocalLengthTest {
    private val json = Json { encodeDefaults = true }

    @Test
    fun `the default 45 degrees is about 29 mm and millimetres convert both ways`() {
        assertEquals(29f, SceneCamera().focalMm, 0.5f)
        for (mm in listOf(14f, 24f, 35f, 50f, 85f, 200f)) {
            assertEquals(mm, SceneCamera.fovToMm(SceneCamera.mmToFov(mm)), mm * 1e-4f)
        }
        assertTrue(SceneCamera.mmToFov(14f) > SceneCamera.mmToFov(200f))
    }

    @Test
    fun `a lens outside the range is clamped and a non-finite one changes nothing`() {
        assertEquals(SceneCamera.MIN_MM, SceneCamera().withFocalMm(1f).focalMm, 0.01f)
        assertEquals(SceneCamera.MAX_MM, SceneCamera().withFocalMm(9999f).focalMm, 0.5f)
        val c = SceneCamera()
        assertEquals(c, c.withFocalMm(Float.NaN))
    }

    @Test
    fun `a changed lens is not the default view and the default lens is`() {
        assertTrue(SceneCamera().isDefault)
        assertFalse(SceneCamera().withFocalMm(85f).isDefault)
        assertTrue(SceneCamera().copy(fovY = SceneCamera.FOV_Y_DEGREES).isDefault)
    }

    @Test
    fun `at the default view the canvas plane is still pixel for pixel whatever the lens`() {
        val w = 800f
        val h = 600f
        for (mm in listOf(14f, 29f, 85f, 200f)) {
            val cam = SceneMath.frame(SceneCamera().withFocalMm(mm), w, h)
            val hom = SceneMath.homography(SceneMath.model(PlanePose(), w, h), cam)
            val (x, y) = SceneMath.applyHomography(hom, 123f, 45f)!!
            assertEquals("x at $mm mm", 123f, x, 0.05f)
            assertEquals("y at $mm mm", 45f, y, 0.05f)
        }
    }

    @Test
    fun `a longer lens flattens depth perspective`() {
        val w = 800f
        val h = 600f
        fun shrink(mm: Float): Float {
            val cam = SceneMath.frame(SceneCamera().withFocalMm(mm), w, h)
            val back = PlanePose(positionZ = 400f)
            val hom = SceneMath.homography(SceneMath.model(back, w, h), cam)
            val (x, _) = SceneMath.applyHomography(hom, w, h / 2f)!!
            // How far the plane's right edge moved in from where it would be at depth 0 (the canvas edge).
            return w - x
        }
        assertTrue(shrink(14f) > shrink(29f))
        assertTrue(shrink(29f) > shrink(200f))
        assertNotNull(shrink(85f))
    }

    @Test
    fun `the lens is not written while it is the default, and survives when it is not`() {
        assertFalse(json.encodeToString(SceneCamera()).contains("fovY"))
        val tele = SceneCamera().withFocalMm(85f)
        val back = json.decodeFromString<SceneCamera>(json.encodeToString(tele))
        assertEquals(tele.fovY, back.fovY, 1e-4f)
        assertEquals(SceneCamera(), json.decodeFromString<SceneCamera>("{}"))
    }
}
