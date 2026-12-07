package com.hereliesaz.graffitixr.common.privacy

import org.junit.Assert.assertEquals
import org.junit.Test

class ReportConsentTest {
    private val never = Long.MAX_VALUE

    @Test
    fun `a fresh opt-in stamps now`() {
        assertEquals(500L, ReportConsent.sinceAfter(false, never, true, 500L))
    }

    @Test
    fun `a repeated opt-in keeps the original time`() {
        assertEquals(100L, ReportConsent.sinceAfter(true, 100L, true, 500L))
    }

    @Test
    fun `opting out clears the time`() {
        assertEquals(never, ReportConsent.sinceAfter(true, 100L, false, 500L))
    }
}
