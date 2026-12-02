package com.hereliesaz.graffitixr.design.theme

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TokensTest {
    @Test fun `spacing sits on the 4 and 8 grid`() {
        val steps = listOf(Gx.Space.s4, Gx.Space.s8, Gx.Space.s12, Gx.Space.s16, Gx.Space.s24)
        steps.forEach { assertEquals("$it", 0f, it.value % 4f, 0f) }
        assertEquals(steps, steps.sortedBy { it.value })
    }

    @Test fun `there are two radii`() {
        assertEquals(setOf(0.dp, 2.dp), setOf(Gx.Radius.r0, Gx.Radius.r2))
    }

    @Test fun `type is three sizes, body is not tracked and labels are`() {
        assertTrue(Gx.Type.Label.value < Gx.Type.Body.value && Gx.Type.Body.value < Gx.Type.Title.value)
        assertTrue(Gx.Type.Label.value >= 12f)
        assertEquals(0f, Gx.Type.BodyTracking.value, 0f)
        assertTrue(Gx.Type.LabelTracking.value > 0f)
    }

    @Test fun `typography draws from the tokens`() {
        assertEquals(Gx.Type.Body, Typography.bodyMedium.fontSize)
        assertEquals(Gx.Type.BodyTracking, Typography.bodyMedium.letterSpacing)
        assertEquals(Gx.Type.Label, Typography.labelMedium.fontSize)
        assertEquals(Gx.Type.LabelTracking, Typography.labelMedium.letterSpacing)
    }

    @Test fun `hit targets never fall below the accessible minimum and grow with font scale`() {
        assertTrue(Gx.Hit.Min >= 48.dp)
        assertEquals(Gx.Hit.Min, Gx.Hit.forScale(1f))
        assertEquals(Gx.Hit.Large, Gx.Hit.forScale(2f))
        assertEquals(Gx.Hit.Large, Gx.Hit.forScale(1f, bigControls = true))
    }
}
