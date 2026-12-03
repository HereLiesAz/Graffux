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

    @Test fun `axis strokes are three distinct patterns of the same width`() {
        val axes = listOf(Gx.Axis.X, Gx.Axis.Y, Gx.Axis.Z)
        assertEquals(3, axes.toSet().size)
        assertEquals(1, axes.map { it.width }.toSet().size)
        assertEquals(2.dp, Gx.Axis.X.width)
        assertTrue(Gx.Axis.X.solid)
        assertEquals(listOf(6f, 4f), Gx.Axis.Y.intervals(1f)!!.toList())
        assertEquals(listOf(2f, 4f), Gx.Axis.Z.intervals(1f)!!.toList())
        assertEquals(listOf(12f, 8f), Gx.Axis.Y.intervals(2f)!!.toList())
        assertEquals(null, Gx.Axis.X.intervals(1f))
    }

    @Test fun `later stage tokens hold the spec values`() {
        assertEquals(Gx.Strokes.heavy, Gx.Mark.Selection.width)
        assertEquals(Gx.Space.s2, Gx.Mark.Selection.offset)
        assertEquals(16.dp, Gx.Mark.Badge.size)
        assertEquals(40.dp, Gx.Puck.Size)
        assertTrue(Gx.Puck.Size < Gx.Hit.Min)
        assertEquals(Gx.Space.s16, Gx.Puck.Inset)
        assertEquals(150, Gx.Puck.FadeMillis)
        assertEquals(1500, Gx.Puck.RecedeDelayMillis)
        assertEquals(0.97f, Gx.Surface.SummonedAlpha, 0f)
    }
}
