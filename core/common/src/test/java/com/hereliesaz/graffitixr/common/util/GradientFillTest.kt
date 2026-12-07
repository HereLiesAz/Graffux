package com.hereliesaz.graffitixr.common.util

import org.junit.Assert.assertEquals
import org.junit.Test

class GradientFillTest {
    private val black = 0xFF000000.toInt()
    private val white = 0xFFFFFFFF.toInt()
    private val bounds = intArrayOf(10, 20, 110, 220)

    @Test fun `top to bottom ramps with y`() {
        val g = GradientFill(black, white, 90f)
        assertEquals(0f, g.t(50, 20, bounds), 0.001f)
        assertEquals(0.5f, g.t(50, 120, bounds), 0.001f)
        assertEquals(1f, g.t(50, 220, bounds), 0.001f)
    }

    @Test fun `left to right ramps with x`() {
        val g = GradientFill(black, white, 0f)
        assertEquals(0f, g.t(10, 99, bounds), 0.001f)
        assertEquals(1f, g.t(110, 99, bounds), 0.001f)
    }

    @Test fun `a diagonal runs corner to corner`() {
        val g = GradientFill(black, white, 45f)
        assertEquals(0f, g.t(10, 20, bounds), 0.001f)
        assertEquals(1f, g.t(110, 220, bounds), 0.001f)
    }

    @Test fun `a one pixel region does not divide by zero`() {
        assertEquals(0f, GradientFill(black, white).t(5, 5, intArrayOf(5, 5, 5, 5)), 0f)
    }

    @Test fun `colours interpolate and clamp`() {
        val g = GradientFill(black, white)
        assertEquals(black, g.colorAt(0f))
        assertEquals(white, g.colorAt(1f))
        assertEquals(0xFF808080.toInt(), g.colorAt(0.5f))
        assertEquals(white, g.colorAt(7f))
        assertEquals(black, g.colorAt(-1f))
    }

    @Test fun `alpha ramps too`() {
        val g = GradientFill(0x00FF0000, 0xFFFF0000.toInt())
        assertEquals(0x80FF0000.toInt(), g.colorAt(0.5f))
    }
}
