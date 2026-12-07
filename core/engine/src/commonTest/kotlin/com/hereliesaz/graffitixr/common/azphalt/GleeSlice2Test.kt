package com.hereliesaz.graffitixr.common.azphalt

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Regressions for the GLEE slice 2 findings in the azphalt input/geometry helpers. */
class GleeSlice2Test {
    private fun slowing(spacingMs: Long): Float {
        val p = StrokeLengthPredictor()
        var dist = 0f
        for (i in 0 until 8) {
            val speed = 2f - 0.2f * i
            dist += speed * spacingMs
            p.record(
                BrushSample(x = dist, y = 0f, uptimeMillis = i * spacingMs, distancePx = dist, speedPxPerMs = speed),
            )
        }
        return p.predictedTotal - dist
    }

    @Test
    fun deceleration_uses_the_real_sample_spacing() {
        // Same speeds, four times the time between samples: a quarter of the deceleration, so a
        // longer remaining run. A fixed 80 ms window gave the two streams the same estimate.
        assertTrue(slowing(40) != slowing(10))
    }

    @Test
    fun nonFiniteSensorReadingsDoNotPoisonTheStroke() {
        val b = BrushSampleBuilder()
        b.add(0f, 0f, 0L)
        val bad = b.add(Float.NaN, Float.POSITIVE_INFINITY, 10L, pressure = Float.NaN, tiltRadians = Float.NaN)
        assertTrue(bad.x.isFinite() && bad.y.isFinite() && bad.pressure.isFinite() && bad.distancePx.isFinite())
        val next = b.add(5f, 0f, 20L, pressure = 0.5f)
        assertTrue(next.pressure.isFinite() && next.speedPxPerMs.isFinite() && next.distancePx.isFinite())
    }

    @Test
    fun dirtyRegionIgnoresNonFiniteDabs() {
        val good = Dab(x = 10f, y = 10f, radius = 4f, alpha = 1f)
        val nan = Dab(x = Float.NaN, y = 0f, radius = 3f, alpha = 1f)
        val region = assertNotNull(DirtyRegion.fromDabs(listOf(nan, good)))
        assertEquals(6, region.left)
        assertEquals(14, region.right)
        assertNull(DirtyRegion.fromDabs(listOf(nan)))
    }
}
