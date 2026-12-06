package com.hereliesaz.graffitixr.common.util

import androidx.compose.ui.geometry.Offset
import com.hereliesaz.graffitixr.common.azphalt.BrushInputSmoothing
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StrokeStabilizerTest {

    @Test
    fun `imported preset chooses strongest position filter and independent pressure`() {
        val preset = BrushInputSmoothing(streamline = 60, stabilization = 30, motionFiltering = 40, pressure = 20)
        val imported = resolveStrokeSmoothing(preset, 0, StabilizerAlgorithm.STABILIZATION)
        assertEquals(StrokeSmoothing(60, StabilizerAlgorithm.STREAMLINE, 20), imported)
        assertEquals(
            StrokeSmoothing(25, StabilizerAlgorithm.MOTION_FILTERING, 0),
            resolveStrokeSmoothing(preset, 25, StabilizerAlgorithm.MOTION_FILTERING),
        )
        val plain = resolveStrokeSmoothing(null, 50, StabilizerAlgorithm.STREAMLINE)
        assertEquals(StrokeSmoothing(50, StabilizerAlgorithm.STREAMLINE, 50), plain)
    }

    @Test
    fun `level 0 passes every algorithm through unchanged`() {
        for (algo in StabilizerAlgorithm.entries) {
            val s = StrokeStabilizer()
            val raw = Offset(5f, 7f)
            assertEquals(raw, s.stabilize(raw, level = 0, algorithm = algo))
        }
    }

    @Test
    fun `a low Stabilization level still smooths`() {
        for (level in 1..9) {
            val s = StrokeStabilizer()
            s.stabilize(Offset(0f, 0f), level)
            val out = s.stabilize(Offset(10f, 0f), level)
            assertTrue("level $level returned the raw point", out.x < 10f)
        }
    }

    @Test
    fun `default algorithm argument is Stabilization, the original moving-average behaviour`() {
        val s = StrokeStabilizer()
        val raw = Offset(10f, 0f)
        // Two-arg call (no algorithm) must match an explicit STABILIZATION call, point for point.
        val a = s.stabilize(raw, level = 50)
        val s2 = StrokeStabilizer()
        val b = s2.stabilize(raw, level = 50, algorithm = StabilizerAlgorithm.STABILIZATION)
        assertEquals(a, b)
    }

    @Test
    fun `streamLine lags behind a sudden jump and converges toward it`() {
        val s = StrokeStabilizer()
        s.stabilize(Offset(0f, 0f), level = 80, algorithm = StabilizerAlgorithm.STREAMLINE)
        val afterJump = s.stabilize(Offset(100f, 0f), level = 80, algorithm = StabilizerAlgorithm.STREAMLINE)
        // Heavy damping (level 80): the output must still be well short of the raw target on the
        // very next sample — that lag IS the "ink trails the stylus" effect.
        assertTrue("expected lag, got x=${afterJump.x}", afterJump.x in 0f..80f)
        var last = afterJump
        repeat(200) { last = s.stabilize(Offset(100f, 0f), level = 80, algorithm = StabilizerAlgorithm.STREAMLINE) }
        assertEquals(100f, last.x, 0.5f) // it must eventually catch up, never freeze short forever
    }

    @Test
    fun `motionFiltering also lags and converges, independent of moving-average history`() {
        val s = StrokeStabilizer()
        s.stabilize(Offset(0f, 0f), level = 80, algorithm = StabilizerAlgorithm.MOTION_FILTERING)
        var last = Offset.Zero
        repeat(100) { last = s.stabilize(Offset(50f, 0f), level = 80, algorithm = StabilizerAlgorithm.MOTION_FILTERING) }
        assertEquals(50f, last.x, 1f)
    }

    @Test
    fun `only StreamLine damps pressure — the others pass it through unchanged`() {
        for (algo in StabilizerAlgorithm.entries) {
            val s = StrokeStabilizer()
            s.stabilizePressure(0f, level = 90, algorithm = algo)
            val next = s.stabilizePressure(1f, level = 90, algorithm = algo)
            if (algo == StabilizerAlgorithm.STREAMLINE) {
                assertTrue("expected damped pressure < 1, got $next", next < 1f)
            } else {
                assertEquals(1f, next, 0f)
            }
        }
    }

    @Test
    fun `StreamLine pressure starts at the stroke's own pressure, not full pressure`() {
        // The start-of-stroke blob: a constant light pen pressure must give a constant width from
        // the very first sample. The filter used to be seeded with 1f, so the first dab was drawn
        // at nearly full pressure and only eased down to 0.3 over the next dozens of samples.
        val s = StrokeStabilizer()
        repeat(3) { stroke ->
            s.reset()
            val first = s.stabilizePressure(0.3f, level = 90, algorithm = StabilizerAlgorithm.STREAMLINE)
            assertEquals("stroke $stroke first sample", 0.3f, first, 0f)
            repeat(20) {
                val steady = s.stabilizePressure(0.3f, level = 90, algorithm = StabilizerAlgorithm.STREAMLINE)
                assertEquals("stroke $stroke steady state", 0.3f, steady, 1e-6f)
            }
            // A heavy end to this stroke must not leak into the next one's start either.
            repeat(50) { s.stabilizePressure(1f, level = 90, algorithm = StabilizerAlgorithm.STREAMLINE) }
        }
    }

    @Test
    fun `reset clears lag state so a new stroke does not inherit the old one's position`() {
        val s = StrokeStabilizer()
        s.stabilize(Offset(1000f, 1000f), level = 90, algorithm = StabilizerAlgorithm.STREAMLINE)
        s.reset()
        // First point of a fresh stroke: no prior lag to pull away from, so it must land exactly on
        // the raw point, however far the old stroke's position was.
        val first = s.stabilize(Offset(0f, 0f), level = 90, algorithm = StabilizerAlgorithm.STREAMLINE)
        assertEquals(Offset(0f, 0f), first)
    }

    @Test
    fun `lowering the level mid-stroke shrinks the averaging window`() {
        val s = StrokeStabilizer()
        for (i in 0..29) {
            s.stabilize(Offset(i.toFloat(), 0f), level = 100, algorithm = StabilizerAlgorithm.STABILIZATION)
        }
        // Level 10 keeps two points: the weighted mean of x=29 (weight 1) and x=30 (weight 2).
        val out = s.stabilize(Offset(30f, 0f), level = 10, algorithm = StabilizerAlgorithm.STABILIZATION)
        assertEquals((29f + 2 * 30f) / 3f, out.x, 1e-4f)
    }

    @Test
    fun `a level above 100 does not widen the window past level 100`() {
        val a = StrokeStabilizer()
        val b = StrokeStabilizer()
        var outA = Offset.Zero
        var outB = Offset.Zero
        for (i in 0..39) {
            outA = a.stabilize(Offset(i.toFloat(), 0f), level = 100, algorithm = StabilizerAlgorithm.STABILIZATION)
            outB = b.stabilize(Offset(i.toFloat(), 0f), level = 500, algorithm = StabilizerAlgorithm.STABILIZATION)
        }
        assertEquals(outA, outB)
    }
}
