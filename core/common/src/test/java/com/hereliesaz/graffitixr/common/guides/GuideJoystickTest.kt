package com.hereliesaz.graffitixr.common.guides

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GuideJoystickTest {
    private fun guide(kind: GuideKind, f: DrawingGuide.() -> DrawingGuide = { this }) =
        DrawingGuide(id = "g", kind = kind.key).f()

    @Test fun `a resting thumb moves nothing`() {
        val v = GuideJoystick.velocity(3f, 2f, 100f)
        assertEquals(0f, v.x, 0f)
        assertEquals(0f, v.y, 0f)
    }

    @Test fun `a zero radius pad moves nothing`() {
        assertEquals(0f, GuideJoystick.velocity(50f, 50f, 0f).x, 0f)
    }

    @Test fun `speed grows with deflection and caps at the rim`() {
        val half = GuideJoystick.velocity(50f, 0f, 100f).x
        val rim = GuideJoystick.velocity(100f, 0f, 100f).x
        val past = GuideJoystick.velocity(400f, 0f, 100f).x
        assertTrue(half > 0f && half < rim)
        assertEquals(GuideJoystick.MAX_SPEED, rim, 0.01f)
        assertEquals(GuideJoystick.MAX_SPEED, past, 0.01f)
    }

    @Test fun `direction follows the thumb`() {
        val v = GuideJoystick.velocity(-80f, 80f, 100f)
        assertTrue(v.x < 0f && v.y > 0f)
        assertEquals(-v.x, v.y, 0.001f)
    }

    @Test fun `rotate turns an axis line and wraps`() {
        val g = guide(GuideKind.AXIS_LINE) { copy(angle = 350f) }
        assertEquals(10f, GuideEdit.rotate(g, 20f).angle, 0.001f)
        assertEquals(340f, GuideEdit.rotate(g, -10f).angle, 0.001f)
    }

    @Test fun `rotate turns a ruler about its midpoint`() {
        val g = guide(GuideKind.RULER) { copy(x = 0f, y = 0f, x2 = 100f, y2 = 0f) }
        val r = GuideEdit.rotate(g, 90f)
        assertEquals(50f, r.x, 0.01f)
        assertEquals(-50f, r.y, 0.01f)
        assertEquals(50f, r.x2, 0.01f)
        assertEquals(50f, r.y2, 0.01f)
    }

    @Test fun `rotate leaves an unoriented guide alone`() {
        val g = guide(GuideKind.ISOMETRIC) { copy(x = 5f, y = 6f) }
        assertEquals(g, GuideEdit.rotate(g, 30f))
        val unknown = DrawingGuide(id = "u", kind = "future")
        assertEquals(unknown, GuideEdit.rotate(unknown, 30f))
    }
}
