package com.hereliesaz.graffitixr.common.scene

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LayerExtentTest {
    @Test
    fun `usable means finite and positive`() {
        assertTrue(LayerExtent.of(10, 20).isUsable)
        assertFalse(LayerExtent(0f, 5f).isUsable)
        assertFalse(LayerExtent(Float.NaN, 5f).isUsable)
        assertFalse(SurfaceGuide.available(LayerExtent(Float.POSITIVE_INFINITY, 5f)))
    }

    @Test
    fun `the extent overloads agree with the bare-side ones`() {
        val e = LayerExtent(300f, 400f)
        assertEquals(DefaultSurface.rect(300f, 400f, 2f), DefaultSurface.rect(e, 2f))
        val pose = PlanePose(offsetX = 5f, offsetY = -3f, scale = 1.5f)
        assertEquals(
            SceneMath.model(pose, 300f, 400f).apply(7f, 9f, 0f).toList(),
            SceneMath.model(pose, e).apply(7f, 9f, 0f).toList(),
        )
        assertEquals(
            SceneMath.chainModel(listOf(pose), 300f, 400f).apply(7f, 9f, 0f).toList(),
            SceneMath.chainModel(listOf(pose), e).apply(7f, 9f, 0f).toList(),
        )
    }

    @Test
    fun `a default sheet fits the extent it is given, not a canvas`() {
        val rect = DefaultSurface.rect(LayerExtent(200f, 100f), 1f, 1000f, -500f)!!
        assertEquals(1000f, rect.x + rect.width / 2f, 1e-3f)
        assertEquals(-500f, rect.y + rect.height / 2f, 1e-3f)
        assertEquals(200f * DefaultSurface.LONG_FRACTION, rect.width, 1e-3f)
    }
}
