package com.hereliesaz.graffitixr.nativebridge

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class InkStrokePredictorEstimateTest {
    private val good = doubleArrayOf(1.0, 2.0, 3.0, 4.0, 5.0, 6.0, 7.0, 8.0, 900.0, 0.5)

    @Test
    fun aCompleteFiniteEstimateIsKept() {
        val e = assertNotNull(estimateOf(good))
        assertEquals(900L, e.uptimeMillis)
        assertEquals(0.5f, e.pressure, 0f)
    }

    @Test
    fun anyNonFiniteOrShortEstimateIsDropped() {
        // GLEE slice 2: equal timestamps make Ink divide by a zero mean spacing -> Inf/NaN state.
        for (i in good.indices) {
            for (bad in listOf(Double.NaN, Double.POSITIVE_INFINITY)) {
                assertNull(estimateOf(good.copyOf().also { it[i] = bad }))
            }
        }
        assertNull(estimateOf(good.copyOf(9)))
    }
}
