package com.hereliesaz.graffitixr.feature.editor

import com.hereliesaz.graffitixr.common.model.Layer
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LayerMappersScaleTest {
    @Test
    fun `per-axis scale survives the save mapping both ways`() {
        val layer = Layer(id = "a", name = "A", scale = 1.5f, scaleX = 2f, scaleY = 0.25f)
        val back = layer.toOverlayLayer().toLayer()
        assertEquals(2f, back.scaleX, 0f)
        assertEquals(0.25f, back.scaleY, 0f)
        assertEquals(1.5f, back.scale, 0f)
    }
}
