package com.hereliesaz.graffitixr.design.components

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** A surface hangs from the press that opened it, not from one tapped long before (keyboard / TalkBack opens). */
class PressFreshnessTest {
    @Test
    fun `a press just before the open counts, one long before does not`() {
        assertTrue(pressIsFresh(1_000L, 1_400L))
        assertTrue(pressIsFresh(1_000L, 1_000L + PRESS_FRESH_MS))
        assertFalse(pressIsFresh(1_000L, 1_001L + PRESS_FRESH_MS))
    }

    @Test
    fun `no press yet, or a clock that went backwards, is never fresh`() {
        assertFalse(pressIsFresh(Long.MIN_VALUE, 5_000L))
        assertFalse(pressIsFresh(2_000L, 1_000L))
    }
}
