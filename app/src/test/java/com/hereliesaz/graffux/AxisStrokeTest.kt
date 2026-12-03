package com.hereliesaz.graffux

import com.hereliesaz.graffitixr.common.model.RotationAxis
import com.hereliesaz.graffitixr.design.theme.Gx
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class AxisStrokeTest {
    @Test fun `each axis has its own stroke pattern`() {
        val strokes = RotationAxis.entries.map { it.axisStroke() }
        assertEquals(RotationAxis.entries.size, strokes.toSet().size)
        assertEquals(Gx.Axis.X, RotationAxis.X.axisStroke())
        assertEquals(Gx.Axis.Y, RotationAxis.Y.axisStroke())
        assertEquals(Gx.Axis.Z, RotationAxis.Z.axisStroke())
    }

    @Test fun `only X is solid`() {
        assertNull(RotationAxis.X.axisStroke().intervals(1f))
        assertNotNull(RotationAxis.Y.axisStroke().intervals(1f))
        assertNotNull(RotationAxis.Z.axisStroke().intervals(1f))
    }

    @Test fun `the colour cue is still defined for every axis`() {
        RotationAxis.entries.forEach { assertNotNull(it.railColor()) }
        assertEquals(RotationAxis.entries.size, RotationAxis.entries.map { it.railColor() }.toSet().size)
    }

    @Test fun `badge reads nothing, the count, or 99 plus`() {
        assertNull(railBadgeLabel(0))
        assertNull(railBadgeLabel(-1))
        assertEquals("7", railBadgeLabel(7))
        assertEquals("99", railBadgeLabel(99))
        assertEquals("99+", railBadgeLabel(100))
        assertEquals("99+", railBadgeLabel(120))
    }
}
